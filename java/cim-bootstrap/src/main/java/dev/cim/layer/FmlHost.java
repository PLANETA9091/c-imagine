package dev.cim.layer;

import dev.cim.bootstrap.MiniJson;
import dev.cim.bootstrap.ShadowClassLoader;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * M2 mini-FML host: drives the <b>real</b> FML 1.21.1 pipeline inside the
 * shadow space on top of the embedded 1.21.1 layer.
 *
 * <p>Design (docs/worklog.md Task 3.1): instead of re-implementing FML, this
 * class seeds the few statics FML expects from its own launcher environment
 * (dist, game layer, bindings), builds a real JPMS {@link ModuleLayer} whose
 * modules are backed by the {@code ShadowClassLoader}, then runs the same
 * building blocks a real NeoForge dedicated server runs:
 *
 * <ol>
 *   <li>{@code ModFile(SecureJar.from(jar), parser, attrs)} — real mods.toml
 *       parsing (NightConfig) → real {@code ModFileInfo}/{@code ModInfo};</li>
 *   <li>{@code ModList.of(...)} + {@code LoadingModList.of(...)} — real state;</li>
 *   <li>{@code FMLModContainer(info, entrypoints, scanData, layer)} — the real
 *       container: mod class loading with the real constructor-injection rule
 *       (IEventBus / ModContainer / FMLModContainer / Dist), real per-mod event
 *       bus, and {@code AutomaticEventSubscriber.inject} for
 *       {@code @EventBusSubscriber} classes (driven by scan data assembled
 *       from the native scan);</li>
 *   <li>{@code RegistryManager.postNewRegistryEvent()} →
 *       {@code GameData.unfreezeData()} → {@code postRegisterEvents()} →
 *       {@code freezeData()} — the real RegisterEvent flow, per registry in
 *       the real order, posted to mod buses in mod order;</li>
 *   <li>native {@code CommonModLoader.load/finish}: common/sided setup,
 *       registration hooks, IMC/load-complete, network registry lock;
 *       then {@code NeoForge.EVENT_BUS.start()}.</li>
 * </ol>
 *
 * <p>Everything reaches the relocated stack reflectively with the
 * <b>relocated</b> binary names ({@code cim.shadow.*}); compiling against the
 * layer is impossible by design. The manifest handed to {@link #run} is
 * pre-relocated by the bootstrap: entrypoint names, annotation descriptors
 * and class names already point into the shadow namespace.
 *
 * <p>Marker lines (CI greps them):
 *
 * <pre>
 * [c-imagine] mod &lt;id&gt;: constructed (v&lt;version&gt;)
 * [c-imagine] mod execution ok (mods=N, ...)
 * </pre>
 */
public final class FmlHost {

    // ---- relocated binary names (shadow space) --------------------------------
    private static final String FML_LOADER =
            "cim.shadow.neoforge.net.neoforged.fml.loading.FMLLoader";
    private static final String DIST =
            "cim.shadow.neoforge.net.neoforged.api.distmarker.Dist";
    private static final String I_BINDINGS =
            "cim.shadow.neoforge.net.neoforged.fml.IBindingsProvider";
    private static final String NEOFORGE =
            "cim.shadow.neoforge.net.neoforged.neoforge.common.NeoForge";
    private static final String EVENT =
            "cim.shadow.neoforge.net.neoforged.bus.api.Event";
    private static final String SECURE_JAR =
            "cpw.mods.jarhandling.SecureJar"; // cpw.mods.** is deliberately unrelocated
    private static final String MOD_FILE =
            "cim.shadow.neoforge.net.neoforged.fml.loading.moddiscovery.ModFile";
    private static final String MOD_FILE_PARSER =
            "cim.shadow.neoforge.net.neoforged.fml.loading.moddiscovery.ModFileParser";
    private static final String MOD_FILE_INFO_PARSER =
            "cim.shadow.neoforge.net.neoforged.neoforgespi.locating.ModFileInfoParser";
    private static final String I_MOD_FILE =
            "cim.shadow.neoforge.net.neoforged.neoforgespi.locating.IModFile";
    private static final String DISCOVERY_ATTRS =
            "cim.shadow.neoforge.net.neoforged.neoforgespi.locating.ModFileDiscoveryAttributes";
    private static final String I_MOD_INFO =
            "cim.shadow.neoforge.net.neoforged.neoforgespi.language.IModInfo";
    private static final String MOD_LIST =
            "cim.shadow.neoforge.net.neoforged.fml.ModList";
    private static final String LOADING_MOD_LIST =
            "cim.shadow.neoforge.net.neoforged.fml.loading.LoadingModList";
    private static final String MOD_CONTAINER =
            "cim.shadow.neoforge.net.neoforged.fml.ModContainer";
    private static final String FML_MOD_CONTAINER =
            "cim.shadow.neoforge.net.neoforged.fml.javafmlmod.FMLModContainer";
    private static final String SCAN_DATA =
            "cim.shadow.neoforge.net.neoforged.neoforgespi.language.ModFileScanData";
    private static final String ASM_TYPE = "org.objectweb.asm.Type";
    private static final String ENUM_HOLDER =
            "cim.shadow.neoforge.net.neoforged.fml.loading.modscan.ModAnnotation$EnumHolder";
    private static final String REGISTRY_MANAGER =
            "cim.shadow.neoforge.net.neoforged.neoforge.registries.RegistryManager";
    private static final String GAME_DATA =
            "cim.shadow.neoforge.net.neoforged.neoforge.registries.GameData";
    private static final String MOD_LOADING_CONTEXT =
            "cim.shadow.neoforge.net.neoforged.fml.ModLoadingContext";
    private static final String DEFERRED_QUEUE =
            "cim.shadow.neoforge.net.neoforged.fml.DeferredWorkQueue";
    private static final String BUILT_IN_REGISTRIES =
            "cim.shadow.mc1211.net.minecraft.core.registries.BuiltInRegistries";

    private static final String LOG = "[c-imagine]";

    private FmlHost() {
    }

    // ---- manifest model (pre-relocated by the bootstrap) ----------------------

    record ModSpec(
            String id,
            String jar,
            String version,
            List<String> entrypoints,
            Set<String> modulePackages,
            List<ServiceEntry> services,
            List<ScanAnn> annotations) {
    }

    record ServiceEntry(String service, List<String> providers) {
    }

    record ScanAnn(String descriptor, String clazz, String member, Map<String, Object> data) {
    }

    /**
     * Run the mini-FML pipeline over the (pre-relocated) layer manifest.
     *
     * @return JSON status: {"state":"ok",...} or {"state":"error","error":...}
     */
    /** Set once the mod load has ended, either way: the layer server starts only after it. */
    private static volatile boolean loadEnded;

    /** No mod load will run (no manifest): the server need not wait for one. */
    public static void markLoadEnded() {
        loadEnded = true;
    }

    /** Whether the mod load has ended (successfully or not). */
    public static boolean loadEnded() {
        return loadEnded;
    }

    /** Set when a mod load begins: a slow load is waited for, never raced. */
    private static volatile boolean loadStarted;

    /** Whether a mod load has begun (it may still be running). */
    public static boolean loadStarted() {
        return loadStarted;
    }

    public static String run(Map<String, Object> manifest) {
        loadStarted = true;
        try {
            return runLoad(manifest);
        } finally {
            loadEnded = true;
        }
    }

    private static String runLoad(Map<String, Object> manifest) {
        long started = System.nanoTime();
        try {
            List<ModSpec> mods = parseManifest(manifest);
            System.out.println(LOG + " fml host: " + mods.size() + " mod(s) in manifest");
            if (mods.isEmpty()) {
                return "{\"state\":\"ok\",\"mods\":0}";
            }

            // 1) seed FML environment statics before anything touches FML classes
            seedEnvironment();

            // 2) real JPMS layer over the shadow loader (modules named by mod id)
            Object layer = defineLayer(mods);

            // 3) + 4) real ModFile / ModList / LoadingModList. Normally built
            // pre-boot by defineLayerEarly (see buildLoadedMods): the mixin
            // plugins run during the gate's first transform and query
            // FMLLoader.getLoadingModList() (Veil's isModLoaded), so the list
            // must exist before that.
            LoadedMods loaded = prebuiltMods;
            prebuiltMods = null;
            if (loaded == null) {
                loaded = buildLoadedMods(mods);
            }
            List<Object> modFiles = loaded.modFiles;
            Map<String, Object> scanByJar = loaded.scanByJar;
            List<Object> modInfos = loaded.modInfos;
            List<ModSpec> containerSpecs = loaded.containerSpecs;
            Map<ModSpec, Object> infoBySpec = loaded.infoBySpec;
            Object modList = loaded.modList;
            Class<?> modListCls = Class.forName(MOD_LIST);

            // 5) real containers (class loading only — mod constructors do NOT
            // run here; real FML constructs all containers first so that
            // ModList.isLoaded works during mod <init>)
            Class<?> containerCls = Class.forName(FML_MOD_CONTAINER);
            Constructor<?> containerCtor = containerCls.getConstructor(
                    Class.forName(I_MOD_INFO),
                    List.class, Class.forName(SCAN_DATA), java.lang.ModuleLayer.class);
            Method construct = containerCls.getDeclaredMethod("constructMod");
            construct.setAccessible(true);
            List<Object> containers = new ArrayList<>();
            List<ModSpec> containerMods = new ArrayList<>();
            try {
                // Paired with containers index-by-index: mods skipped by the dist
                // filter are excluded here too, so downstream (mod, container)
                // parallel loops stay aligned.
                for (ModSpec mod : containerSpecs) {
                    Object scanData = java.util.Objects.requireNonNull(scanByJar.get(mod.jar()),
                            "missing scan data for " + mod.jar());
                    Object info = infoBySpec.get(mod);
                    if (info == null) {
                        throw new IllegalStateException("no ModInfo for " + mod.id());
                    }
                    List<String> entrypoints = distFilteredEntrypoints(mod);
                    if (entrypoints.isEmpty()) {
                        System.out.println(LOG + " mod " + mod.id()
                                + ": no server-side entrypoints (dist filter) — skipping");
                        continue;
                    }
                    containers.add(containerCtor.newInstance(
                            info, entrypoints, scanData, layer));
                    containerMods.add(mod);
                }
            } finally {
                // Real FML installs the containers after construction. A container that
                // fails to construct (ModLoadingException) must not leave the ModList with a
                // null sortedContainers: later ModLoader.postEvent walks would NPE. Install
                // whatever was built so far.
                installContainers(modList, containers);
            }
            try {
                setStatic(Class.forName(
                        "cim.shadow.neoforge.net.neoforged.fml.ModLoader"), "modList", modList);
            } catch (Throwable ignore) {
                // optional static; mods read ModList.get() which is already set
            }

            if (Boolean.getBoolean("cim.debug.services")) {
                try {
                    Class<?> slIf = Class.forName("cim.shadow.mojang.net.mezzdev.config.api.Configs$IConfigProvider", false, shadowLoader());
                    System.out.println("[c-imagine][dbg] IConfigProvider (relocated lookup) -> " + slIf);
                } catch (Throwable t) {
                    System.out.println("[c-imagine][dbg] relocated lookup failed (expected): " + t);
                }
                try {
                    Class<?> slIf = Class.forName("net.mezzdev.config.api.Configs$IConfigProvider", false, shadowLoader());
                    System.out.println("[c-imagine][dbg] IConfigProvider (original) -> " + slIf
                            + " loader=" + slIf.getClassLoader());
                    java.util.Enumeration<java.net.URL> res = shadowLoader()
                            .getResources("META-INF/services/net.mezzdev.config.api.Configs$IConfigProvider");
                    int rc = 0;
                    while (res.hasMoreElements()) {
                        System.out.println("[c-imagine][dbg] service url[" + (rc++) + "] = " + res.nextElement());
                    }
                    System.out.println("[c-imagine][dbg] service resources: " + rc);
                    Object sl = java.util.ServiceLoader.load(slIf, shadowLoader());
                    java.util.Iterator<?> it = ((Iterable<?>) sl).iterator();
                    int n = 0;
                    while (it.hasNext()) {
                        System.out.println("[c-imagine][dbg] provider[" + (n++) + "] = " + it.next());
                    }
                    System.out.println("[c-imagine][dbg] providers found: " + n);
                    Object mzMod = layer.getClass().getMethod("findModule", String.class).invoke(layer, "mezz_config");
                    Object mz = ((java.util.Optional<?>) mzMod).orElse(null);
                    if (mz != null) {
                        Object desc = mz.getClass().getMethod("getDescriptor").invoke(mz);
                        Object provides = desc.getClass().getMethod("provides").invoke(desc);
                        System.out.println("[c-imagine][dbg] mezz_config provides = " + provides);
                    }
                } catch (Throwable t) {
                    System.out.println("[c-imagine][dbg] service probe failed: " + t);
                }
            }

            // 5a-pre) P0 Create contract witness — the REAL server's measured
            // contract (cimscene probe-class on the truth leg, run 49c1013):
            //   Renderable  → ClassNotFoundException (no .java.patch → not
            //                 even in the patched delta);
            //   Screen      → RuntimeException "Attempted to load class ...
            //                 for invalid dist DEDICATED_SERVER" (patched → in
            //                 the delta, but the dist checker refuses it);
            //   BakedModel  → same invalid-dist rejection (client package).
            // The layer must reproduce all three, and the @OnlyIn(CLIENT)
            // member strip in the relocator must keep Create's construct from
            // ever reaching these resolutions.
            try {
                Object probe = shadowLoader()
                        .getResource("net/minecraft/client/gui/components/Renderable.class");
                System.out.println(LOG + " probe: Renderable.class in index = " + probe);
            } catch (Throwable t) {
                System.out.println(LOG + " probe: original-name lookup failed: " + t);
            }
            try {
                Class<?> rend = Class.forName(
                        "cim.shadow.mc1211.net.minecraft.client.gui.components.Renderable",
                        false, shadowLoader());
                System.out.println(LOG + " probe: Renderable loadable = " + rend.getName());
            } catch (Throwable t) {
                System.out.println(LOG + " probe: Renderable NOT loadable: " + t);
            }
            try {
                Class<?> baked = Class.forName(
                        "cim.shadow.mc1211.net.minecraft.client.resources.model.BakedModel",
                        false, shadowLoader());
                System.out.println(LOG + " probe: BakedModel loadable = " + baked.getName());
            } catch (Throwable t) {
                System.out.println(LOG + " probe: BakedModel NOT loadable: " + t);
            }

            // §8 point 5 acceptance: the accessor mixin applied to the target.
            // BlockBehaviour loaded during the vanilla boot (after the mixin
            // gate initialized, before this point) — the interface it now
            // carries is the gate's verdict. This is the exact cast site the
            // run b0960b9 CCE named (LeverBlock → BlockBehaviourAccessor);
            // the probe is shape-universal (any target/accessor pair).
            boolean accessorOk = MixinGate.accessorApplied(
                    "cim.shadow.mc1211.net.minecraft.world.level.block.state.BlockBehaviour",
                    "com.simibubi.create.foundation.mixin.accessor.BlockBehaviourAccessor");
            System.out.println(LOG + " probe: BlockBehaviour accessor "
                    + (accessorOk ? "APPLIED (mixin gate §8 acceptance)" : "NOT APPLIED (mixin gate failed)"));

            // Dist-strip telemetry: the relocator prints one
            // "[cim-reloc] dist-strip: <class> removed N ..." line per
            // affected class (native side — visible in this log); the CI
            // gate greps those. The process-global counter read is available
            // too under the single-definition contract, but the per-class
            // lines remain the gate contract (they name the classes).)

            // 5a) P0 Create: custom registry CREATION during mod construction.
            // Registrate-driven mods (create) instantiate their own registries
            // and register them into the ROOT registry inside <clinit>
            // (CreateBuiltInRegistries.register → BuiltInRegistries.REGISTRY
            // .register(...)). On real NeoForge the construct phase runs with
            // the ROOT registry WRITABLE — GameData.freezeData() later freezes
            // only the CONTENT registries, never the root. Replicate that
            // here: unfreeze the root registry itself before constructing
            // mods. Content registries stay in their post-bootstrap state;
            // GameData.unfreezeData() below still runs at the real NeoForge
            // position (after NewRegistryEvent).
            try {
                Object rootRegistry = getStatic(
                        Class.forName(BUILT_IN_REGISTRIES), "REGISTRY");
                rootRegistry.getClass()
                        .getMethod("unfreeze")
                        .invoke(rootRegistry);
                System.out.println(LOG
                        + " root registry unfrozen for mod construction (real-NeoForge construct-phase contract)");
            } catch (NoSuchMethodException e) {
                System.out.println(LOG
                        + " root registry has no unfreeze() — root state unchanged: " + e);
            }

            // 5b) construct mods in order (real FML: constructMod + ConstructMod
            // event per container, AFTER ModList is fully populated), then run
            // the shared work queue.
            Class<?> constructModEventCls = Class.forName(
                    "cim.shadow.neoforge.net.neoforged.fml.event.lifecycle.FMLConstructModEvent");
            Method acceptEvent = Class.forName(MOD_CONTAINER)
                    .getMethod("acceptEvent", Class.forName(EVENT));
            Object queue = Class.forName(DEFERRED_QUEUE)
                    .getConstructor(String.class).newInstance("Mod Construction");
            for (int i = 0; i < containerMods.size(); i++) {
                ModSpec mod = containerMods.get(i);
                Object container = containers.get(i);
                // TCCL = the aggregating shadow loader for the construct phase.
                // Real FML runs construct with the TCCL pointed at its GAME
                // classloader (which aggregates every mod jar's resources);
                // mod code that does ServiceLoader.load(Class) — the TCCL
                // variant (catnip's CatnipServices does exactly that for
                // PlatformHelper) — then resolves the providers through it.
                // Our per-mod MODULE loaders isolate resources, so without
                // this the service file inside the ponder jar (which shades
                // catnip) is invisible and construct dies on a missing
                // provider. The shadow loader carries every mod jar in its
                // jar set and enumerates them in getResources.
                Thread tcclThread = Thread.currentThread();
                ClassLoader oldTccl = tcclThread.getContextClassLoader();
                tcclThread.setContextClassLoader(shadowLoader());
                // FML constructs each mod as its active container: a constructor that asks
                // ModLoadingContext for its own container or event bus finds it (moonlight
                // does; without it: "Where is minecraft???!").
                Object loadingContext = Class.forName(MOD_LOADING_CONTEXT).getMethod("get").invoke(null);
                java.lang.reflect.Method setActive = Class.forName(MOD_LOADING_CONTEXT)
                        .getDeclaredMethod("setActiveContainer", Class.forName(MOD_CONTAINER));
                setActive.setAccessible(true);
                setActive.invoke(loadingContext, container);
                try {
                    construct.invoke(container);
                    System.out.println(LOG + " mod " + mod.id()
                            + ": constructed (v" + mod.version() + ")");
                } catch (InvocationTargetException e) {
                    Throwable cause = e.getCause() == null ? e : e.getCause();
                    throw new RuntimeException("construct " + mod.id() + ": " + cause, cause);
                } finally {
                    tcclThread.setContextClassLoader(oldTccl);
                }
                try {
                    Object event = constructModEventCls
                            .getConstructor(Class.forName(MOD_CONTAINER), Class.forName(DEFERRED_QUEUE))
                            .newInstance(container, queue);
                    acceptEvent.invoke(container, event);
                } finally {
                    setActive.invoke(loadingContext, (Object) null);
                }
            }
            Class.forName(DEFERRED_QUEUE).getMethod("runTasks").invoke(queue);

            if (Boolean.getBoolean("cim.diag")) {
                diagRegisterProbe(containers);
            }

            // 6) real registration flow (per-registry RegisterEvent, mod order)
            Class.forName(REGISTRY_MANAGER).getMethod("postNewRegistryEvent").invoke(null);
            Class<?> gameData = Class.forName(GAME_DATA);
            gameData.getMethod("unfreezeData").invoke(null);
            Map<String, Integer> registered = postRegisterEvents(gameData);
            gameData.getMethod("freezeData").invoke(null);

            // CommonModLoader.begin loads COMMON configs after registration
            // and before common/sided setup. SERVER configs belong to the
            // native ServerLifecycleHooks once the actual server exists.
            Class<?> configTracker = Class.forName(
                    "cim.shadow.neoforge.net.neoforged.fml.config.ConfigTracker");
            Class<?> configType = Class.forName(
                    "cim.shadow.neoforge.net.neoforged.fml.config.ModConfig$Type");
            Class<?> paths = Class.forName(
                    "cim.shadow.neoforge.net.neoforged.fml.loading.FMLPaths");
            Object configDir = paths.getMethod("get").invoke(paths.getField("CONFIGDIR").get(null));
            configTracker.getMethod("loadConfigs", configType, Path.class)
                    .invoke(configTracker.getField("INSTANCE").get(null),
                            configType.getField("COMMON").get(null), configDir);

            // Native load orders all common setup before sided setup, drains
            // phase work, then initializes capabilities/data maps. Finish
            // delivers IMC/load-complete and locks payload registration.
            Class<?> commonLoader = Class.forName(
                    "cim.shadow.neoforge.net.neoforged.neoforge.internal.CommonModLoader");
            java.util.concurrent.Executor inline = Runnable::run;
            for (String phase : new String[] {"load", "finish"}) {
                Method dispatch = commonLoader.getDeclaredMethod(phase,
                        java.util.concurrent.Executor.class, java.util.concurrent.Executor.class);
                dispatch.setAccessible(true);
                dispatch.invoke(null, inline, inline);
            }

            // 8) start the game bus (mirrors ServerModLoader: after registration)
            Object gameBus = getStatic(Class.forName(NEOFORGE), "EVENT_BUS");
            gameBus.getClass().getMethod("start").invoke(gameBus);

            // 9) census of modded entries + status
            Map<String, Object> modded = census(containerSpecs);
            long ms = (System.nanoTime() - started) / 1_000_000L;
            System.out.println(LOG + " mod execution ok (mods=" + containers.size()
                    + ", registered=" + registered + ", moddedEntries=" + modded
                    + ", " + ms + " ms)");
            return "{\"state\":\"ok\",\"mods\":" + containers.size()
                    + ",\"registered\":" + MiniJson.json(registered)
                    + ",\"moddedEntries\":" + MiniJson.json(modded)
                    + ",\"tookMs\":" + ms + "}";
        } catch (Throwable t) {
            while (t instanceof InvocationTargetException && t.getCause() != null) {
                t = t.getCause();
            }
            System.out.println(LOG + " mod execution FAILED: " + t);
            t.printStackTrace();
            String msg = String.valueOf(t).replace("\\", "\\\\").replace("\"", "\\\"")
                    .replace("\n", " ").replace("\r", " ");
            return "{\"state\":\"error\",\"error\":\"" + msg + "\"}";
        }
    }

    // ---- environment seeding ---------------------------------------------------

    /**
     * Seed the FMLLoader statics the shadow-space FML code expects from its
     * own launcher: {@code dist}, {@code bindings} (game bus provider) and,
     * later, {@code gameLayer}. Must run before FMLEnvironment's &lt;clinit&gt;
     * reads {@code FMLLoader.getDist()}.
     */
    private static void seedEnvironment() throws Exception {
        @SuppressWarnings("unchecked")
        Class<? extends Enum<?>> distCls =
                (Class<? extends Enum<?>>) Class.forName(DIST).asSubclass(Enum.class);
        Object dedicatedServer = Enum.valueOf(
                (Class<? extends Enum>) distCls.asSubclass(Enum.class), "DEDICATED_SERVER");
        setStatic(Class.forName(FML_LOADER), "dist", dedicatedServer);

        // game bus = NeoForge.EVENT_BUS (created shut-down; started after registration)
        Object gameBus = getStatic(Class.forName(NEOFORGE), "EVENT_BUS");

        // IBindingsProvider proxy handing out the game bus (FMLLoader.bindings)
        Class<?> bindingsCls = Class.forName(I_BINDINGS);
        Object bindings = Proxy.newProxyInstance(shadowLoader(), new Class<?>[] {bindingsCls},
                (proxy, method, args) -> {
                    if ("getGameBus".equals(method.getName())) {
                        return gameBus;
                    }
                    Class<?> rt = method.getReturnType();
                    if (rt == boolean.class) {
                        return false;
                    }
                    if (rt.isPrimitive()) {
                        return 0;
                    }
                    return null;
                });
        setStatic(Class.forName(FML_LOADER), "bindings", bindings);
    }

    // ---- JPMS layer over the shadow loader --------------------------------------

    /** The JPMS layer built during {@code Bootstrap.init} (pre-boot). */
    private static volatile Object prebuiltLayer;

    /**
     * Define the module layer BEFORE the M1 layer boot (called from
     * {@code Bootstrap.init}). Once the shadow loader's unnamed module owns
     * {@code cim.shadow.neoforge.**} packages, {@code defineModules} can no
     * longer claim them for the neoforge module.
     */
    public static void defineLayerEarly(Map<String, Object> manifest) {
        List<ModSpec> mods = parseManifest(manifest);
        prebuiltLayer = defineLayerInternal(mods);
        // Real FML builds the mod list before any mixin plugin runs. Sable's
        // plugin reaches Veil, whose static init asks FMLLoader for the
        // LoadingModList; without it the layer boot dies with an NPE in that
        // clinit and the registries are never bootstrapped. A failure here is
        // not fatal: runLoad builds the list again and reports it there.
        try {
            prebuiltMods = buildLoadedMods(mods);
        } catch (Throwable t) {
            prebuiltMods = null;
            System.out.println(LOG + " loading mod list deferred to the mod load: " + t);
        }
    }

    /** Mod files, scan data and the (Loading)ModList built from them. */
    private static final class LoadedMods {
        final List<Object> modFiles = new ArrayList<>();
        final Map<String, Object> scanByJar = new HashMap<>();
        final List<Object> modInfos = new ArrayList<>();
        final List<ModSpec> containerSpecs = new ArrayList<>();
        final Map<ModSpec, Object> infoBySpec = new HashMap<>();
        Object modList;
    }

    /** Set by defineLayerEarly; consumed (and cleared) by runLoad. */
    private static volatile LoadedMods prebuiltMods;

    /**
     * {@code ModList.setLoadedMods(List<ModContainer>)}: fills mods, indexedMods
     * and sortedContainers. Safe to call more than once; the last call wins.
     */
    private static void installContainers(Object modList, List<?> containers) {
        try {
            Method setLoaded = Class.forName(MOD_LIST).getDeclaredMethod("setLoadedMods", List.class);
            setLoaded.setAccessible(true);
            setLoaded.invoke(modList, containers);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("ModList.setLoadedMods failed", e);
        }
    }

    /**
     * Entrypoint binary names as the container constructor needs them (dotted).
     * The raw scan manifest carries slash-form names; {@code Bootstrap.loadMods}
     * dots them before {@code run}, but {@code defineLayerEarly} gets the raw
     * manifest, so the pre-built containers used slash names and the shadow
     * loader's define failed with IllegalName. Layer-flavoured mods get the
     * relocated names (see mapInternalName).
     */
    static List<String> entrypointNames(Map<String, Object> mod) {
        boolean layer = Boolean.TRUE.equals(mod.get("layer"));
        List<String> out = new ArrayList<>();
        for (String e : strings(mod.get("entrypoints"))) {
            String name = e;
            if (layer) {
                // Same rule as Bootstrap.relocateName: a layer-flavoured mod's classes
                // live under their relocated names, so the entrypoint must too.
                // (internalNameMapper keeps the scanned name when the space is not armed.)
                name = internalNameMapper.apply(e);
            }
            out.add(name.replace('/', '.'));
        }
        return out;
    }

    /**
     * Real ModFile / ModFileInfo / ModInfo per jar (real toml parsing), then the
     * real ModList and LoadingModList, which become FMLLoader's loading list.
     */
    private static LoadedMods buildLoadedMods(List<ModSpec> mods) throws Exception {
        LoadedMods out = new LoadedMods();
        for (ModSpec mod : mods) {
            Object file = buildModFile(mod);
            Object fileScan = buildScanData(mod);
            file.getClass().getMethod("setScanResult", Class.forName(SCAN_DATA), Throwable.class)
                    .invoke(file, fileScan, null);
            Object fileInfo = call(file, "getModFileInfo");
            if (fileInfo == null) {
                // FML makes no container for a jar with no mod description it reads (a
                // library); its classes stay on the loader. One such jar must not cost
                // every other mod its load.
                System.out.println(LOG + " no mod description for " + mod.id() + " (" + mod.jar()
                        + "): loaded as a library");
                continue;
            }
            out.scanByJar.put(mod.jar(), fileScan);
            out.modFiles.add(file);
            List<?> infos = (List<?>) call(fileInfo, "getMods");
            for (Object info : infos) {
                out.modInfos.add(info);
                String id = (String) call(info, "getModId");
                ModSpec spec = forModId(mod, id);
                out.containerSpecs.add(spec);
                out.infoBySpec.put(spec, info);
            }
        }

        Class<?> modListCls = Class.forName(MOD_LIST);
        Method of = modListCls.getDeclaredMethod("of", List.class, List.class);
        of.setAccessible(true);
        out.modList = of.invoke(null, out.modFiles, out.modInfos);
        // ModList.of leaves sortedContainers null until the containers exist.
        // Mixin plugins (and the mod list accessors Veil and Sable reach during
        // the gate) run before runLoad, so install an empty placeholder now.
        installContainers(out.modList, List.of());
        Class<?> loadingModListCls = Class.forName(LOADING_MOD_LIST);
        Method lof = loadingModListCls.getDeclaredMethod("of",
                List.class, List.class, List.class, List.class, Map.class);
        lof.setAccessible(true);
        Object loadingModList = lof.invoke(null, out.modFiles, out.modFiles, out.modInfos,
                List.of(), Map.of());
        setStatic(Class.forName(FML_LOADER), "loadingModList", loadingModList);
        return out;
    }

    /**
     * Real FML honors {@code @Mod(dist = ...)}: client-only entrypoints are
     * skipped on a dedicated server (the neoforge universal jar ships
     * {@code ClientNeoForgeMod} with {@code dist = Dist.CLIENT} next to the
     * server entrypoint). Only entrypoints whose {@code @Mod} target has no
     * dist or a DEDICATED_SERVER/ANY dist survive.
     */
    static List<String> distFilteredEntrypoints(ModSpec mod) {
        List<String> out = new ArrayList<>();
        if (Boolean.getBoolean("cim.debug.modulelayer")) {
            for (ScanAnn ann : mod.annotations()) {
                System.out.println("[c-imagine][dbg] ann " + ann.descriptor() + " clazz=" + ann.clazz()
                        + " data=" + ann.data().keySet() + " dist=" + ann.data().get("dist"));
            }
        }
        for (String entry : mod.entrypoints()) {
            String dist = null;
            for (ScanAnn ann : mod.annotations()) {
                if (!ann.descriptor().contains("/fml/common/Mod;")) {
                    continue;
                }
                if (!entry.replace('.', '/').equals(ann.clazz())) {
                    continue;
                }
                Object d = ann.data().get("dist");
                if (d != null) {
                    dist = String.valueOf(invokeValue(d));
                }
            }
            if (dist == null || servesDedicatedServer(dist)) {
                out.add(entry);
            } else {
                System.out.println(LOG + " entrypoint " + entry
                        + " skipped (dist=" + dist + ")");
            }
        }
        return out;
    }

    /**
     * {@code @Mod(dist = ...)} is an array: the scan hands it over as a list of enum holders
     * ({@code [EnumHolder[desc=..., value=DEDICATED_SERVER]]}), not as one name. An entrypoint
     * runs on a dedicated server when any listed side is DEDICATED_SERVER (measured: AE2's
     * {@code AppEngServer} was skipped, so AE2 never loaded in the layer).
     */
    static boolean servesDedicatedServer(String dist) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\b(DEDICATED_SERVER|ANY|CLIENT)\\b").matcher(dist);
        boolean any = false;
        while (m.find()) {
            any = true;
            if (!m.group(1).equals("CLIENT")) {
                return true;
            }
        }
        return !any;
    }

    /** One FML container per declared mod, sharing its jar's module and scan data. */
    static ModSpec forModId(ModSpec file, String id) {
        List<String> entries = new ArrayList<>();
        for (String entry : file.entrypoints()) {
            for (ScanAnn ann : file.annotations()) {
                if (ann.descriptor().contains("/fml/common/Mod;")
                        && entry.replace('.', '/').equals(ann.clazz())
                        && id.equals(ann.data().get("value"))) {
                    entries.add(entry);
                    break;
                }
            }
        }
        return new ModSpec(id, file.jar(), file.version(), entries,
                file.modulePackages(), file.services(), file.annotations());
    }

    private static Object invokeValue(Object enumHolder) {
        try {
            return enumHolder.getClass().getMethod("value").invoke(enumHolder);
        } catch (Exception e) {
            return enumHolder;
        }
    }

    private static Object defineLayer(List<ModSpec> mods) {
        if (prebuiltLayer != null) {
            return prebuiltLayer;
        }
        return defineLayerInternal(mods);
    }

    private static Object defineLayerInternal(List<ModSpec> mods) {
        List<String> names = new ArrayList<>();
        Map<String, Set<String>> packagesBy = new HashMap<>();
        Map<String, String> jarsBy = new HashMap<>();
        for (ModSpec mod : mods) {
            names.add(mod.id());
            packagesBy.put(mod.id(), mod.modulePackages());
            jarsBy.put(mod.id(), mod.jar());
        }
        Map<String, Map<String, List<String>>> servicesBy = new HashMap<>();
        for (ModSpec mod : mods) {
            if (!mod.services().isEmpty()) {
                Map<String, List<String>> byService = new HashMap<>();
                for (ServiceEntry se : mod.services()) {
                    byService.put(se.service(), se.providers());
                }
                servicesBy.put(mod.id(), byService);
            }
        }
        ClassLoader shadow = shadowLoader();
        Object layer = ShadowModuleRef.defineLayer(names, packagesBy, jarsBy, servicesBy, name -> shadow);
        try {
            setStatic(Class.forName(FML_LOADER), "gameLayer", layer);
        } catch (Exception e) {
            throw new IllegalStateException("seed gameLayer: " + e, e);
        }
        System.out.println(LOG + " fml host: module layer over " + mods.size()
                + " mod module(s)");
        return layer;
    }

    private static ClassLoader shadowLoader() {
        // Single-definition contract (12-u): the bootstrap classes are
        // defined ONCE on the host loader (ShadowClassLoader delegates
        // dev.cim.** to it), so FmlHost.class.getClassLoader() would be the
        // HOST — which cannot see the relocated cim.shadow.** classes. The
        // shadow loader instance (its statics armed by Bootstrap.prepare)
        // is the one authority for the layer/mod class space.
        return ShadowClassLoader.get();
    }

    // ---- ModFile / scan data -----------------------------------------------------

    private static Object buildModFile(ModSpec mod) throws Exception {
        Object secureJar = proxySecureJar(mod);

        Class<?> parserIf = Class.forName(MOD_FILE_INFO_PARSER);
        Method modsToml = Class.forName(MOD_FILE_PARSER)
                .getMethod("modsTomlParser", Class.forName(I_MOD_FILE));
        final String dbgId = mod.id();
        Object parser = Proxy.newProxyInstance(shadowLoader(), new Class<?>[] {parserIf},
                (proxy, method, args) -> {
                    System.out.println("[c-imagine][dbg] parser." + method.getName() + " for " + dbgId);
                    return modsToml.invoke(null, args[0]);
                });

        Class<?> attrsCls = Class.forName(DISCOVERY_ATTRS);
        Object attrs = getStatic(attrsCls, "DEFAULT");
        Class<?> mfCls = Class.forName(MOD_FILE);
        Constructor<?> ctor = mfCls.getConstructor(Class.forName(SECURE_JAR), parserIf, attrsCls);
        return ctor.newInstance(secureJar, parser, attrs);
    }

    /**
     * SecureJar metadata over a JDK ZIP filesystem. Native PathPackResources
     * requires a directory root with working traversal, not an archive filename
     * or individually extracted metadata files. No boot-installed union provider
     * is needed for this single-archive resource tree.
     */
    private static Object proxySecureJar(ModSpec mod) throws Exception {
        Class<?> sjIf = Class.forName(SECURE_JAR);
        Class<?> mdpIf = Class.forName(SECURE_JAR + "$ModuleDataProvider");
        Path jarPath = Path.of(mod.jar());
        java.util.jar.Manifest manifest = readManifest(jarPath);
        Object moduleDescriptor = java.lang.module.ModuleDescriptor
                .newOpenModule(mod.id()).build();
        java.nio.file.FileSystem resources = java.nio.file.FileSystems.newFileSystem(jarPath);
        Path resourceRoot = resources.getPath("/");

        Object mdp = Proxy.newProxyInstance(shadowLoader(), new Class<?>[] {mdpIf},
                (proxy, method, args) -> switch (method.getName()) {
                    case "name" -> mod.id();
                    case "descriptor" -> moduleDescriptor;
                    case "uri" -> jarPath.toUri();
                    case "findFile" -> {
                        Path resource = resourceRoot.resolve((String) args[0]);
                        yield java.nio.file.Files.exists(resource)
                                ? java.util.Optional.of(resource.toUri()) : java.util.Optional.empty();
                    }
                    case "open" -> {
                        Path resource = resourceRoot.resolve((String) args[0]);
                        yield java.nio.file.Files.isRegularFile(resource)
                                ? java.util.Optional.of(java.nio.file.Files.newInputStream(resource))
                                : java.util.Optional.empty();
                    }
                    case "getManifest" -> manifest;
                    case "verifyAndGetSigners" -> null;
                    default -> defaultValue(method);
                });

        return Proxy.newProxyInstance(shadowLoader(), new Class<?>[] {sjIf},
                (proxy, method, args) -> switch (method.getName()) {
                    case "moduleDataProvider" -> mdp;
                    case "name" -> mod.id();
                    case "getPrimaryPath" -> jarPath;
                    case "getRootPath" -> resourceRoot;
                    case "getPath" -> resourceRoot.resolve(joinPaths(args));

                    case "getManifestSigners", "getTrustedManifestEntries" -> null;
                    case "verifyAndGetSigners" -> null;
                    case "hasSecurityData" -> false;
                    case "verifyPath", "getFileStatus" -> defaultValue(method);
                    case "close" -> {
                        resources.close();
                        yield null;
                    }
                    default -> defaultValue(method);
                });
    }

    private static java.util.jar.Manifest readManifest(Path jar) {
        try (java.util.jar.JarFile jf = new java.util.jar.JarFile(jar.toFile())) {
            java.util.jar.Manifest m = jf.getManifest();
            return m != null ? m : new java.util.jar.Manifest();
        } catch (Exception e) {
            return new java.util.jar.Manifest();
        }
    }

    private static String joinPaths(Object[] args) {
        StringBuilder sb = new StringBuilder(String.valueOf(args[0]));
        for (int i = 1; i < args.length; i++) {
            Object a = args[i];
            if (a instanceof String[] rest) {
                for (String r : rest) {
                    sb.append('/').append(r);
                }
            } else if (a != null) {
                sb.append('/').append(a);
            }
        }
        return sb.toString();
    }

    private static final Map<String, Path> EXTRACT_ROOT = new HashMap<>();

    private static Path extractEntry(Path jar, String entryPath, Map<String, Path> cache) {
        return cache.computeIfAbsent(entryPath, k -> {
            String safe = k.replace('/', '_').replace("..", "__");
            Path out = stdTempDir().resolve("cim-securejar")
                    .resolve(String.valueOf(jar.getFileName()))
                    .resolve(safe);
            try (java.util.jar.JarFile jf = new java.util.jar.JarFile(jar.toFile())) {
                java.util.jar.JarEntry entry = jf.getJarEntry(k);
                if (entry == null) {
                    // Distinguishable missing path: exists() stays false.
                    System.out.println("[c-imagine][dbg] getPath miss: jar=" + jar + " entry=" + k);
                    return out.resolve("__missing__");
                }
                System.out.println("[c-imagine][dbg] getPath hit: " + k);
                try (var in = jf.getInputStream(entry)) {
                    java.nio.file.Files.createDirectories(out.getParent());
                    java.nio.file.Files.copy(in, out, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                }
                return out;
            } catch (Exception e) {
                System.out.println("[c-imagine][dbg] getPath EXTRACT ERROR: jar=" + jar
                        + " entry=" + k + " -> " + e);
                return out.resolve("__error__");
            }
        });
    }

    private static Path stdTempDir() {
        return Path.of(System.getProperty("java.io.tmpdir", "/tmp"));
    }

    /** Sensible defaults for proxy methods we never expect to be called. */
    private static Object defaultValue(Method method) {
        Class<?> rt = method.getReturnType();
        if (rt == boolean.class) {
            return false;
        }
        if (rt.isPrimitive()) {
            return 0;
        }
        if (rt.isEnum()) {
            @SuppressWarnings("unchecked")
            Object[] constants = ((Class<? extends Enum>) rt.asSubclass(Enum.class)).getEnumConstants();
            return constants != null && constants.length > 0 ? constants[0] : null;
        }
        return null;
    }

    /** Build a real ModFileScanData from the manifest's annotation hits. */
    private static Object buildScanData(ModSpec mod) throws Exception {
        Class<?> sdCls = Class.forName(SCAN_DATA);
        Object scanData = sdCls.getConstructor().newInstance();
        Class<?> adCls = Class.forName(SCAN_DATA + "$AnnotationData");
        Constructor<?> adCtor = adCtor(adCls);
        Class<?> typeCls = Class.forName(ASM_TYPE);
        Method getType = typeCls.getMethod("getType", String.class);
        // clazz is an INTERNAL name — getObjectType, not getType (descriptors).
        Method getObjectType = typeCls.getMethod("getObjectType", String.class);
        @SuppressWarnings("unchecked")
        Set<Object> annotations = (Set<Object>) sdCls.getMethod("getAnnotations").invoke(scanData);

        for (ScanAnn ann : mod.annotations()) {
            Object annType = getType.invoke(null, ann.descriptor());
            Object targetType = Enum.valueOf(
                    (Class<? extends Enum>) Class.forName("java.lang.annotation.ElementType")
                            .asSubclass(Enum.class),
                    ann.member() != null ? "METHOD" : "TYPE");
            Object clazz = getObjectType.invoke(null, ann.clazz());
            annotations.add(adCtor.newInstance(annType, targetType, clazz,
                    ann.member(), ann.data()));
        }
        return scanData;
    }

    private static Constructor<?> adCtor(Class<?> adCls) throws Exception {
        Class<?> typeCls = Class.forName(ASM_TYPE);
        Class<?> elementType = Class.forName("java.lang.annotation.ElementType");
        for (Constructor<?> c : adCls.getConstructors()) {
            Class<?>[] p = c.getParameterTypes();
            if (p.length == 5 && p[0] == typeCls && p[1] == elementType
                    && p[2] == typeCls && p[3] == String.class && p[4] == Map.class) {
                return c;
            }
        }
        throw new NoSuchMethodException("ModFileScanData$AnnotationData record ctor");
    }

    // ---- registration + lifecycle --------------------------------------------------

    /** Run GameData.postRegisterEvents() and diff the registry census. */
    private static Map<String, Integer> postRegisterEvents(Class<?> gameData) throws Exception {
        Map<String, Integer> before = registryCensus();
        gameData.getMethod("postRegisterEvents").invoke(null);
        Map<String, Integer> after = registryCensus();
        Map<String, Integer> delta = new HashMap<>();
        for (String k : after.keySet()) {
            int d = after.get(k) - before.getOrDefault(k, 0);
            if (d != 0) {
                delta.put(k, d);
            }
        }
        return delta;
    }




    // ---- census -------------------------------------------------------------------

    private static Map<String, Integer> registryCensus() throws Exception {
        Map<String, Integer> out = new HashMap<>();
        Class<?> bir = Class.forName(BUILT_IN_REGISTRIES);
        for (String field : new String[] {"BLOCK", "ITEM", "BLOCK_ENTITY_TYPE", "ENTITY_TYPE"}) {
            try {
                Object registry = getStatic(bir, field);
                Set<?> keys = (Set<?>) registry.getClass().getMethod("keySet").invoke(registry);
                out.put(field, keys.size());
            } catch (Throwable t) {
                out.put(field, -1);
            }
        }
        return out;
    }

    /** List entries registered under the loaded mods' namespaces. */
    private static Map<String, Object> census(List<ModSpec> mods) throws Exception {
        Set<String> prefixes = new LinkedHashSet<>();
        for (ModSpec mod : mods) {
            prefixes.add(mod.id() + ":");
        }
        Map<String, Object> out = new HashMap<>();
        Class<?> bir = Class.forName(BUILT_IN_REGISTRIES);
        for (String field : new String[] {"BLOCK", "ITEM", "BLOCK_ENTITY_TYPE", "ENTITY_TYPE"}) {
            try {
                Object registry = getStatic(bir, field);
                Set<?> keys = (Set<?>) registry.getClass().getMethod("keySet").invoke(registry);
                List<String> names = new ArrayList<>();
                for (Object k : keys) {
                    String s = String.valueOf(k);
                    for (String p : prefixes) {
                        if (s.startsWith(p)) {
                            names.add(s);
                        }
                    }
                }
                out.put(field, names);
            } catch (Throwable t) {
                out.put(field, List.of());
            }
        }
        return out;
    }

    // ---- manifest parsing -----------------------------------------------------------

    @SuppressWarnings("unchecked")
    static List<ModSpec> parseManifest(Map<String, Object> manifest) {
        List<Object> modsArr = (List<Object>) manifest.get("mods");
        List<ModSpec> mods = new ArrayList<>();
        if (modsArr == null) {
            return mods;
        }
        Set<String> order = new LinkedHashSet<>();
        List<Object> loadOrder = (List<Object>) manifest.get("loadOrder");
        if (loadOrder != null) {
            for (Object o : loadOrder) {
                order.add(String.valueOf(o));
            }
        }
        Map<String, Map<String, Object>> byId = new HashMap<>();
        for (Object o : modsArr) {
            Map<String, Object> m = (Map<String, Object>) o;
            byId.put(String.valueOf(m.get("id")), m);
        }
        // iterate in load order; manifest order for anything unlisted
        List<String> ids = new ArrayList<>();
        for (String id : order) {
            if (byId.containsKey(id)) {
                ids.add(id);
            }
        }
        for (Object mo : modsArr) {
            Map<String, Object> m = (Map<String, Object>) mo;
            String id = String.valueOf(m.get("id"));
            if (!ids.contains(id)) {
                ids.add(id);
            }
        }
        for (String id : ids) {
            Map<String, Object> m = byId.get(id);
            if (m == null) {
                continue;
            }
            Set<String> modulePackages = new LinkedHashSet<>(strings(m.get("modulePackages")));
            boolean layer = Boolean.TRUE.equals(m.get("layer"));
            List<ServiceEntry> services = new ArrayList<>();
            List<Object> svcArr = (List<Object>) m.get("services");
            if (svcArr != null) {
                for (Object so : svcArr) {
                    Map<String, Object> sv = (Map<String, Object>) so;
                    services.add(new ServiceEntry(
                            String.valueOf(sv.get("service")),
                            strings(sv.get("providers"))));
                }
            }
            mods.add(new ModSpec(
                    id,
                    String.valueOf(m.get("jar")),
                    String.valueOf(m.get("version")),
                    entrypointNames(m),
                    modulePackages,
                    services,
                    parseAnnotations(m, layer)));
        }
        return mods;
    }

    /**
     * Maps an original internal name to its relocated one, or returns it unchanged when the
     * relocation space does not know it. Test seam: production uses the native mapping.
     */
    static java.util.function.UnaryOperator<String> internalNameMapper = name -> {
        try {
            String mapped = ShadowClassLoader.mapInternalName(name);
            return mapped != null ? mapped : name;
        } catch (RuntimeException unavailable) {
            return name;
        }
    };

    /**
     * Annotations are rewritten the way Bootstrap.relocateManifest rewrites them after the
     * layer boot, so the ScanAnn data the early pre-boot build (defineLayerEarly) sees matches
     * the post-boot manifest the containers are built from:
     * <ul>
     *   <li>every mod: the {@code L...;} annotation TYPE descriptor is relocated (FML's
     *       AutomaticEventSubscriber compares it with the relocated EventBusSubscriber/Mod
     *       types; a raw descriptor left GlitchCore's bus subscriber unregistered, so BOP's
     *       block registration never ran: NULL_BLOCK at common setup);</li>
     *   <li>layer-flavoured mods only: the annotation class moves too, so {@link #forModId} and
     *       {@link #distFilteredEntrypoints} (which compare entrypoints with {@code ann.clazz()})
     *       match the relocated entrypoints (NeoForgeMod was dropped as "no server-side
     *       entrypoints": the NewRegistryEvent failure).</li>
     * </ul>
     */
    static String relocatedInternal(String internal, boolean layer) {
        return layer ? internalNameMapper.apply(internal) : internal;
    }

    static String relocatedDescriptor(String descriptor) {
        if (!descriptor.startsWith("L") || !descriptor.endsWith(";")) {
            return descriptor;
        }
        return "L" + internalNameMapper.apply(descriptor.substring(1, descriptor.length() - 1)) + ";";
    }

    @SuppressWarnings("unchecked")
    private static List<ScanAnn> parseAnnotations(Map<String, Object> m, boolean layer) {
        List<ScanAnn> annotations = new ArrayList<>();
        List<Object> annArr = (List<Object>) m.get("annotations");
        if (annArr == null) {
            return annotations;
        }
        for (Object ao : annArr) {
            Map<String, Object> a = (Map<String, Object>) ao;
            Map<String, Object> data = new HashMap<>();
            List<Object> values = (List<Object>) a.get("values");
            if (values != null) {
                for (Object vo : values) {
                    Map<String, Object> pair = (Map<String, Object>) vo;
                    data.put(String.valueOf(pair.get("name")),
                            convertAnnValue(pair.get("value")));
                }
            }
            String member = null;
            Map<String, Object> mem = (Map<String, Object>) a.get("member");
            if (mem != null) {
                member = String.valueOf(mem.get("method"));
            }
            annotations.add(new ScanAnn(
                    relocatedDescriptor(String.valueOf(a.get("descriptor"))),
                    relocatedInternal(String.valueOf(a.get("class")), layer),
                    member,
                    data));
        }
        return annotations;
    }

    /** Convert a tagged annotation value (manifest JSON) into its Java form. */
    @SuppressWarnings("unchecked")
    private static Object convertAnnValue(Object raw) {
        if (!(raw instanceof Map)) {
            return raw;
        }
        Map<String, Object> v = (Map<String, Object>) raw;
        String t = String.valueOf(v.get("t"));
        Object val = v.get("v");
        switch (t) {
            case "Bool":
                return val instanceof Boolean b ? b : Boolean.parseBoolean(String.valueOf(val));
            case "Int":
                return val instanceof Number n ? n.longValue() : Long.parseLong(String.valueOf(val));
            case "Float":
                return val instanceof Number n ? n.doubleValue() : Double.parseDouble(String.valueOf(val));
            case "Str":
                return String.valueOf(val);
            case "Enum": {
                try {
                    Map<String, Object> ev = (Map<String, Object>) val;
                    return Class.forName(ENUM_HOLDER)
                            .getConstructor(String.class, String.class)
                            .newInstance(String.valueOf(ev.get("desc")),
                                    String.valueOf(ev.get("constant")));
                } catch (Exception e) {
                    return String.valueOf(val);
                }
            }
            case "Class":
                // already relocated by the bootstrap (descriptor rewritten)
                try {
                    return Class.forName(ASM_TYPE).getMethod("getType", String.class)
                            .invoke(null, String.valueOf(val));
                } catch (Exception e) {
                    return String.valueOf(val);
                }
            case "List": {
                List<Object> out = new ArrayList<>();
                for (Object item : (List<Object>) val) {
                    out.add(convertAnnValue(item));
                }
                return out;
            }
            default:
                return String.valueOf(val);
        }
    }

    // ---- helpers -----------------------------------------------------------------

    static List<String> strings(Object o) {
        List<String> out = new ArrayList<>();
        if (o instanceof List<?> list) {
            for (Object x : list) {
                out.add(String.valueOf(x));
            }
        }
        return out;
    }

    private static void setStatic(Class<?> cls, String field, Object value) throws Exception {
        Field f = cls.getDeclaredField(field);
        f.setAccessible(true);
        f.set(null, value);
    }

    /**
     * Diagnostics for the registration pipeline (enabled with
     * {@code -Dcim.diag=1}).
     *
     * <ol>
     *   <li>Verifies the shadow-space {@code ModList.get()} identity and
     *       container count — {@code GameData.postRegisterEvents()} posts
     *       through {@code ModList.get()}; a detached instance silently
     *       drops every event.</li>
     *   <li>Verifies every container's event bus is non-null (acceptEvent
     *       returns silently on null).</li>
     *   <li>Manually posts a {@code RegisterEvent} for the ITEM registry on
     *       every container and measures the registry delta — isolates
     *       "events not posted" from "listeners not attached".</li>
     * </ol>
     */
    private static void diagRegisterProbe(List<Object> containers) {
        try {
            Object modList = getStatic(Class.forName(MOD_LIST), "INSTANCE");
            Object ids = call(modList, "getMods"); // returns List<ModInfo>
            int idCount = ids instanceof List<?> l ? l.size() : -1;
            System.out.println(LOG + "[diag] ModList.get() = " + modList
                    + " modInfoCount=" + idCount);

            Class<?> modContainer = Class.forName(MOD_CONTAINER);
            Class<?> regEventCls = Class.forName(
                    "cim.shadow.neoforge.net.neoforged.neoforge.registries.RegisterEvent");
            Class<?> bir = Class.forName(BUILT_IN_REGISTRIES);
            Object itemRegistry = getStatic(bir, "ITEM");
            Method acceptEvent = modContainer.getMethod("acceptEvent", Class.forName(EVENT));
            Object itemKey = itemRegistry.getClass().getMethod("key").invoke(itemRegistry);
            Constructor<?> regEventCtor = regEventCls.getDeclaredConstructor(Class.forName(
                    "cim.shadow.mc1211.net.minecraft.resources.ResourceKey"),
                    Class.forName("cim.shadow.mc1211.net.minecraft.core.Registry"));
            regEventCtor.setAccessible(true);
            Object regEvent = regEventCtor.newInstance(itemKey, itemRegistry);

            int before = registryCensus().getOrDefault("ITEM", -1);
            for (Object c : containers) {
                Object bus = call(c, "getEventBus");
                String modId = String.valueOf(call(c, "getModId"));
                System.out.println(LOG + "[diag] container " + modId
                        + " bus=" + (bus != null ? "ok" : "NULL"));
                try {
                    acceptEvent.invoke(c, regEvent);
                } catch (Throwable t) {
                    Throwable cause = t instanceof InvocationTargetException && t.getCause() != null
                            ? t.getCause() : t;
                    System.out.println(LOG + "[diag] manual RegisterEvent post on " + modId
                            + " FAILED: " + cause);
                }
            }
            int after = registryCensus().getOrDefault("ITEM", -1);
            System.out.println(LOG + "[diag] manual RegisterEvent(ITEM) post delta: "
                    + before + " -> " + after);
        } catch (Throwable t) {
            Throwable cause = t instanceof InvocationTargetException && t.getCause() != null
                    ? t.getCause() : t;
            System.out.println(LOG + "[diag] register probe failed: " + cause);
        }
    }

    private static Object getStatic(Class<?> cls, String field) throws Exception {
        Field f = cls.getDeclaredField(field);
        f.setAccessible(true);
        return f.get(null);
    }

    private static Object call(Object target, String method) throws Exception {
        Method m = target.getClass().getMethod(method);
        m.setAccessible(true);
        return m.invoke(target);
    }
}
