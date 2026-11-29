package dev.cim.layer;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Config-tracker sanity for the layer (fix/layer-configs).
 *
 * <p>Every class the layer runs, including the NeoForge runtime and the mod jars
 * (mod references are refs-only relocated by {@code NativeReloc.relocateMod}),
 * resolves {@code net.neoforged.fml.config.ConfigTracker} to the shadow name
 * {@link #TRACKER}. There is therefore exactly one {@code INSTANCE} in the layer.
 * The native {@code ServerLifecycleHooks.handleServerAboutToStart} already loads
 * SERVER configs on that instance inside {@code initServer()}. This helper only
 * confirms that after {@code initServer()} and loads SERVER configs itself if
 * (and only if) the tracker still has tracked SERVER configs with nothing loaded.
 * The load is guarded to run at most once, and is undone on stop only when
 * this helper did the load.
 */
final class LayerConfigs {
    static final String TRACKER = "cim.shadow.neoforge.net.neoforged.fml.config.ConfigTracker";
    static final String TYPE = "cim.shadow.neoforge.net.neoforged.fml.config.ModConfig$Type";
    static final String FML_PATHS = "cim.shadow.neoforge.net.neoforged.fml.loading.FMLPaths";
    private static final String LOG = "[cimlive]";

    private static final AtomicBoolean LOADED_BY_LAYER = new AtomicBoolean();
    private static volatile Object TRACKER_INSTANCE;
    private static volatile Object SERVER_TYPE;
    private static volatile Class<?> TYPE_CLASS;

    private LayerConfigs() {
    }

    /**
     * Probe the layer's tracker after {@code initServer()} and before the first tick.
     *
     * @param loader        the shadow class loader (the layer's server class loader)
     * @param serverConfig  {@code <world>/serverconfig}, as the native hook derives it
     */
    static void ensureServerConfigs(ClassLoader loader, Path serverConfig) {
        // Unconditional boot line: every boot must say whether the SERVER configs were
        // checked, so a missing probe in server.log can never be silent again.
        System.out.println(LOG + " configs: boot check begin (before first tick) serverconfig="
                + serverConfig);
        try {
            Class<?> tracker = Class.forName(TRACKER, true, loader);
            Class<?> type = Class.forName(TYPE, true, loader);
            TYPE_CLASS = type;
            Object inst = tracker.getField("INSTANCE").get(null);
            TRACKER_INSTANCE = inst;
            SERVER_TYPE = type.getField("SERVER").get(null);

            int[] server = probe(tracker, inst, type);
            if (server[0] > 0 && server[1] == 0) {
                if (!LOADED_BY_LAYER.compareAndSet(false, true)) {
                    System.out.println(LOG + " configs: skipped: already loaded by layer");
                    return;
                }
                Path configDir = configDir(loader);
                tracker.getMethod("loadConfigs", type, Path.class, Path.class)
                        .invoke(inst, SERVER_TYPE, configDir, serverConfig);
                int[] after = probe(tracker, inst, type);
                System.out.println(LOG + " configs loaded type=SERVER tracker=shadow count=" + after[1]);
            } else {
                String reason = server[0] == 0 ? "no tracked SERVER configs"
                        : "native SERVER load present";
                System.out.println(LOG + " configs: skipped: " + reason
                        + " type=SERVER tracker=shadow tracked=" + server[0] + " loaded=" + server[1]);
            }
        } catch (Throwable t) {
            System.out.println(LOG + " configs: FAILED (layer continues without layer-side load): " + t);
            t.printStackTrace(System.out);
        }
    }

    /** Undo only the SERVER load this helper performed; the native stop path unloads its own. */
    static void unloadServerConfigs() {
        if (!LOADED_BY_LAYER.compareAndSet(true, false)) {
            return;
        }
        try {
            Object inst = TRACKER_INSTANCE;
            inst.getClass().getMethod("unloadConfigs", TYPE_CLASS).invoke(inst, SERVER_TYPE);
            System.out.println(LOG + " configs unloaded type=SERVER tracker=shadow");
        } catch (Throwable t) {
            System.out.println(LOG + " configs unload FAILED: " + t);
        }
    }

    /**
     * Per-type census of the tracker: {@code [tracked, loaded]} for SERVER, and one log
     * line per type (COMMON, CLIENT, SERVER, STARTUP) with the same two counts.
     */
    private static int[] probe(Class<?> tracker, Object inst, Class<?> type) throws Exception {
        Field f = tracker.getDeclaredField("configSets");
        f.setAccessible(true);
        Map<?, ?> sets = (Map<?, ?>) f.get(inst);
        int[] server = {0, 0};
        for (Object t : type.getEnumConstants()) {
            Object raw = sets == null ? null : sets.get(t);
            Set<?> configs = raw == null ? Set.of() : (Set<?>) raw;
            int tracked = configs.size();
            int loaded = 0;
            for (Object c : configs) {
                Method m = c.getClass().getMethod("getLoadedConfig");
                if (m.invoke(c) != null) {
                    loaded++;
                }
            }
            System.out.println(LOG + " configs probe type=" + t + " tracked=" + tracked
                    + " loaded=" + loaded + " tracker=shadow");
            if (String.valueOf(t).equals("SERVER")) {
                server[0] = tracked;
                server[1] = loaded;
            }
        }
        return server;
    }

    private static Path configDir(ClassLoader loader) throws Exception {
        Class<?> paths = Class.forName(FML_PATHS, true, loader);
        return (Path) paths.getMethod("get").invoke(paths.getField("CONFIGDIR").get(null));
    }
}
