package dev.cim.bootstrap;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/**
 * Regression: the mod list must exist before the mixin gate's first
 * transform. Sable's mixin plugin reaches Veil's static init, which asks
 * FMLLoader.getLoadingModList() (Veil.isModLoaded). When the list was built
 * only in FmlHost.runLoad (after the gate activated and the layer booted),
 * that init threw an NPE, LayerMain.boot never ran, and the registries were
 * never bootstrapped (the mod load then died with "Not bootstrapped").
 *
 * <p>Needs the real layer and the Sable manifest, so it runs only with args
 * (otherwise it prints SKIPPED and passes):
 * <pre>
 *   MixinLoadingListTest &lt;libimagine.so&gt; &lt;layerDir&gt; &lt;modsDir&gt; &lt;manifest.json&gt;
 * </pre>
 */
public final class MixinLoadingListTest {
    private MixinLoadingListTest() {
    }

    public static void main(String[] args) throws Exception {
        if (args.length < 4) {
            System.out.println("MixinLoadingListTest: SKIPPED (needs libimagine.so layerDir modsDir manifest.json)");
            return;
        }
        String lib = args[0];
        String layerDir = args[1];
        String modsDir = args[2];
        String manifest = Files.readString(Path.of(args[3]));
        String jarPath = Path.of(Bootstrap.class.getProtectionDomain()
                .getCodeSource().getLocation().toURI()).toString();

        NativeReloc.setup(lib);
        String init = Bootstrap.init("{\"jar\":\"" + esc(jarPath)
                + "\",\"mods\":\"" + esc(modsDir)
                + "\",\"kernel\":\"\",\"layerDir\":\"" + esc(layerDir)
                + "\",\"moduleLib\":\"" + esc(lib) + "\"}", manifest);
        System.out.println("MixinLoadingListTest: init -> " + init);

        expect(init.startsWith("{\"state\":\"ok\""), "init (mixin gate, layer boot) succeeds");
        expect(init.contains("\"layer\":{\"state\":\"ok\""), "vanilla layer boot (registries bootstrap) succeeds");

        Object list = Class.forName(
                "cim.shadow.neoforge.net.neoforged.fml.loading.FMLLoader", false, ShadowClassLoader.get())
                .getMethod("getLoadingModList").invoke(null);
        expect(list != null, "FMLLoader loading mod list exists before the mixin plugins run");
        // The ModList accessors Veil and Sable reach must not NPE at gate time: the
        // pre-built list carries an empty (non-null) sortedContainers until runLoad.
        Class<?> modListCls = Class.forName(
                "cim.shadow.neoforge.net.neoforged.fml.ModList", false, ShadowClassLoader.get());
        Object modList = modListCls.getMethod("get").invoke(null);
        expect(modList != null, "ModList.get() exists before the mixin plugins run");
        Object sorted = modListCls.getMethod("getSortedMods").invoke(modList);
        expect(sorted instanceof java.util.List, "ModList.getSortedMods() is non-null at gate time");
        modListCls.getMethod("forEachModInOrder", java.util.function.Consumer.class)
                .invoke(modList, (java.util.function.Consumer<Object>) c -> { });
        modListCls.getMethod("forEachModContainer", java.util.function.BiConsumer.class)
                .invoke(modList, (java.util.function.BiConsumer<Object, Object>) (id, c) -> { });
        // jdk.unsupported classes (sun.misc.Unsafe) resolve through the shadow
        // space, and mixin can read their bytes (the joml/Veil patch needs both).
        expect(Class.forName("sun.misc.Unsafe", false, ShadowClassLoader.get()) != null,
                "sun.misc.Unsafe resolves through the shadow loader");
        expect(ShadowClassLoader.get().classBytesFor("sun.misc.Unsafe").length > 0,
                "mixin can read sun.misc.Unsafe bytes");
        // Sable-specific checks run only when the manifest ships Sable (the no-Sable production
        // set has neither its mixin config nor Create's sticker mixin).
        boolean sableInManifest = java.util.regex.Pattern.compile("\"file\"\\s*:\\s*\"sable-neoforge")
                .matcher(manifest).find();
        if (!sableInManifest) {
            System.out.println("MixinLoadingListTest: no Sable in the manifest; Sable checks skipped");
        } else {
            // Mixin configs carry their owning mod ("fabric-modId"): handleMixinError looks
            // the owner up in the ModList, and "(unknown)" NPEs there.
            ClassLoader shadow = ShadowClassLoader.get();
            Object decorated = Class.forName("dev.cim.layer.MixinGate", false, shadow)
                    .getMethod("decoratedOwners").invoke(null);
            String sableOwner = String.valueOf(((Map<?, ?>) decorated).get("sable-neoforge.mixins.json"));
            expect("sable".equals(sableOwner), "sable-neoforge.mixins.json is decorated with its mod id (was: " + sableOwner + ")");
            System.out.println("MixinLoadingListTest: sable owner = " + sableOwner);

            // Create's StickerBlockEntity carries Sable's mixin: the merged @Unique method is
            // in the defined bytes, and the mixin-read view still has the CLIENT member that
            // the @Shadow playSound(Z)V resolves against (dist strip runs AFTER mixin).
            String sticker = "com.simibubi.create.content.contraptions.chassis.StickerBlockEntity";
            byte[] defined = ShadowClassLoader.get().classBytesFor(sticker);
            expect(contains(defined, "sable$tickConstraint"), "Sable's sticker mixin is merged into Create's class");
            byte[] mixinRead = ShadowClassLoader.get().classBytesForMixinRead(sticker);
            expect(contains(mixinRead, "playSound"), "mixin reads the CLIENT shadow target before the dist strip");
            System.out.println("MixinLoadingListTest: sticker mixin merged, playSound shadow resolvable");
        }
        // Mod load over the same manifest (the harness path): the pre-built mod list must
        // yield the same containers as the post-boot build. A raw descriptor on the early
        // scan data left GlitchCore's @EventBusSubscriber unregistered, so Biomes O' Plenty
        // never registered its blocks (NULL_BLOCK at common setup), and NeoForge's mod
        // (dropped by the dist filter) left NewRegistryEvent registries unregistered.
        String mods = Bootstrap.loadMods(manifest);
        expect(mods.startsWith("{\"state\":\"ok\""), "mod load succeeds over the pre-built mod list: " + mods);
        System.out.println("MixinLoadingListTest: mod load ok");
        System.out.println("MixinLoadingListTest: ALL OK");
    }

    private static boolean contains(byte[] hay, String needle) {
        byte[] n = needle.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        outer:
        for (int i = 0; i + n.length <= hay.length; i++) {
            for (int j = 0; j < n.length; j++) {
                if (hay[i + j] != n[j]) {
                    continue outer;
                }
            }
            return true;
        }
        return false;
    }

    private static void expect(boolean condition, String label) {
        if (!condition) {
            throw new AssertionError(label);
        }
    }

    private static String esc(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
