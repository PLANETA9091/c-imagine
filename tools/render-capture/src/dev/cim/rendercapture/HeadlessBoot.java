package dev.cim.rendercapture;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.LoadingModList;

/**
 * Brings vanilla registries up in a plain JVM, the way the dedicated server does.
 *
 * <p>Steps, all verified by running them on NeoForge 21.1.265: seed FML's LoadingModList with an
 * empty mod set (NeoForge's FeatureFlagLoader reads it), seed ModList the same way (ClientHooks posts
 * FML events through it, e.g. from BlockColors.createDefault), detect the game version, then call
 * Bootstrap.bootStrap(). No window, no GL context.
 */
public final class HeadlessBoot {

    private static boolean booted;

    private HeadlessBoot() {}

    /** ModList.sortedContainers is only set by setLoadedMods (package-private), so call it with no mods. */
    private static void seedLoadedMods() {
        try {
            Method m = ModList.class.getDeclaredMethod("setLoadedMods", List.class);
            m.setAccessible(true);
            m.invoke(ModList.get(), List.of());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("cannot seed ModList", e);
        }
    }

    public static synchronized void boot() {
        if (booted) {
            return;
        }
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        // ClientHooks (BlockColors.createDefault and other client init) posts FML events through ModList.get().
        ModList.of(List.of(), List.of());
        seedLoadedMods();
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        booted = true;
    }
}
