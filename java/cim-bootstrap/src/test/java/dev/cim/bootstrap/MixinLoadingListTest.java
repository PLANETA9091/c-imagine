package dev.cim.bootstrap;

import java.nio.file.Files;
import java.nio.file.Path;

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
        System.out.println("MixinLoadingListTest: ALL OK");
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
