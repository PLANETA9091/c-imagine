package dev.cim.renderflywheel;

import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.neoforged.fml.loading.LoadingModList;

/**
 * Brings vanilla registries up in a plain JVM, as in tools/render-capture (same three steps,
 * verified there on NeoForge 21.1.265). No window, no GL context.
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
