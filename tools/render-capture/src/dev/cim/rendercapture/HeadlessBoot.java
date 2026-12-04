package dev.cim.rendercapture;

import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.neoforged.fml.loading.LoadingModList;

/**
 * Brings vanilla registries up in a plain JVM, the way the dedicated server does.
 *
 * <p>Three steps, all required on NeoForge 21.1.265 (verified by running them):
 * seed FML's LoadingModList with an empty mod set (NeoForge's FeatureFlagLoader reads it),
 * detect the game version, then call Bootstrap.bootStrap(). No window, no GL context.
 */
public final class HeadlessBoot {

    private static boolean booted;

    private HeadlessBoot() {}

    public static synchronized void boot() {
        if (booted) {
            return;
        }
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        booted = true;
    }
}
