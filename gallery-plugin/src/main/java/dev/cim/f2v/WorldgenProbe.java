package dev.cim.f2v;

// 15-e85 THE WORLDGEN PROBE — extracted line-exact from c-neopaper 43ca41b^
// (ModWorldgen.probe + scanProbe, the 14-e253 async shape) after the owner's
// refactor deleted the probe. The named rewrites (the port's D12 ledger):
// the carrier rows are the LAB's own (the same rows, the same f2v files, the
// same lab readers — the lane passes its lookup at boot), the scheduler
// owner is the lab plugin, the plan check and the stats counters ride the
// ENGINE's own ModWorldgen across the PaperBridge boundary (the backfill is
// the engine's; its counters are its own receipt).

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;

final class WorldgenProbe {

    private final org.bukkit.plugin.Plugin plugin;
    private final Function<String, F2vPack.VisualBlock> rows;
    private final LoggerAdapter log;

    /** The one adapter the verbatim bodies need: the old log() consumer. */
    interface LoggerAdapter {
        void info(String line);

        void warning(String line);
    }

    WorldgenProbe(org.bukkit.plugin.Plugin plugin,
                  Function<String, F2vPack.VisualBlock> rows) {
        this.plugin = plugin;
        this.rows = rows;
        this.log = new LoggerAdapter() {
            @Override
            public void info(String line) {
                plugin.getLogger().info(line);
            }

            @Override
            public void warning(String line) {
                plugin.getLogger().warning(line);
            }
        };
    }

        /**
     * The harness probe (survival.yml): loads a square of chunks, generated now if they are new, and counts
     * the carriers of {@code carrierId} below {@code yCut}.
     *
     * <p>14-e253 THE ASYNC PROBE: the old shape ran on the main thread via
     * {@code callSync} and loaded the far chunks with sync {@code getChunkAt}
     * — the same wedge class the backfill's step loop hit (survival run
     * 45427818790: the server thread parked in syncLoad, the watchdog
     * thread-dumped, the harness never ran). The loads go through Paper's
     * async loader now; the scan runs on the main thread once every chunk of
     * the square is loaded, and the {@code [cim-worldgen] probe:} lines are
     * logged from here (the caller is fire-and-forget).
     */
    public void probe(World world, String carrierId, int chunkX, int chunkZ, int size, int yCut) {
        boolean planned = PaperBridge.worldgenPlanReady();
        if (!planned) {
            log.info("[cim-worldgen] probe: no worldgen plan (the layer did not answer)");
            return;
        }
        F2vPack.VisualBlock row = rows.apply(carrierId);
        if (row == null || row.isDisplay()) {
            log.info("[cim-worldgen] probe: no note carrier for " + carrierId);
            return;
        }
        List<java.util.concurrent.CompletableFuture<org.bukkit.Chunk>> loads = new ArrayList<>();
        for (int dx = 0; dx < size; dx++) {
            for (int dz = 0; dz < size; dz++) {
                loads.add(world.getChunkAtAsync(chunkX + dx, chunkZ + dz));
            }
        }
        java.util.concurrent.CompletableFuture
                .allOf(loads.toArray(new java.util.concurrent.CompletableFuture[0]))
                .thenAccept(v -> {
                    try {
                        org.bukkit.Bukkit.getScheduler().runTask(plugin,
                                () -> scanProbe(world, carrierId, chunkX, chunkZ, size, yCut));
                    } catch (RuntimeException e) {
                        // the plugin disabled before the square loaded: no scan, no crash
                        log.warning("[cim-worldgen] probe: scan dropped (plugin disabled): " + e);
                    }
                });
    }

    /** Main thread, every chunk of the probe square loaded: the old probe scan. */
        /** Main thread, every chunk of the probe square loaded: the old probe scan. */
    private void scanProbe(World world, String carrierId, int chunkX, int chunkZ, int size, int yCut) {
        F2vPack.VisualBlock row = rows.apply(carrierId);
        if (row == null || row.isDisplay()) {
            log.info("[cim-worldgen] probe: no note carrier for " + carrierId);
            return;
        }
        BlockData want = org.bukkit.Bukkit.createBlockData(F2vPack.carrierState(row));
        long found = 0;
        int loaded = 0;
        for (int dx = 0; dx < size; dx++) {
            for (int dz = 0; dz < size; dz++) {
                if (!world.isChunkLoaded(chunkX + dx, chunkZ + dz)) {
                    continue; // unloaded between the load and the scan: the chunk waits for its next load
                }
                loaded++;
                int bx = (chunkX + dx) << 4;
                int bz = (chunkZ + dz) << 4;
                for (int lx = 0; lx < 16; lx++) {
                    for (int lz = 0; lz < 16; lz++) {
                        for (int y = world.getMinHeight(); y < yCut; y++) {
                            if (world.getType(bx + lx, y, bz + lz) == Material.NOTE_BLOCK
                                    && world.getBlockData(bx + lx, y, bz + lz).equals(want)) {
                                found++;
                            }
                        }
                    }
                }
            }
        }
        log.info("[cim-worldgen] probe: " + carrierId + " carriers below y=" + yCut + " in " + loaded
                + " chunk(s): " + found);
        // 15-e87 THE DISPLAY SCAN (a new receipt, not the old shape): the same square, the
        // worldgen display-family route's own counters — the cim:disp_x_y_z PDC keys the
        // engine's flushDisplays wrote (and the adopt keeps), counted per loaded chunk with
        // the distinct mod ids. The honest zero names itself: the flat world's layer plan
        // places carrier-family ores only (the dig measured no_carrier=0), so a zero here is
        // the world's own truth, never a broken route — the route's health rides the
        // injection receipt and the census's display-family gap line.
        long displays = 0;
        java.util.Set<String> displayIdSet = new java.util.TreeSet<>();
        for (int dx = 0; dx < size; dx++) {
            for (int dz = 0; dz < size; dz++) {
                if (!world.isChunkLoaded(chunkX + dx, chunkZ + dz)) {
                    continue; // unloaded between the load and the scan: the chunk waits for its next load
                }
                org.bukkit.Chunk c = world.getChunkAt(chunkX + dx, chunkZ + dz);
                org.bukkit.persistence.PersistentDataContainer cpdc = c.getPersistentDataContainer();
                for (org.bukkit.NamespacedKey k : cpdc.getKeys()) {
                    if (!"cim".equals(k.getNamespace()) || !k.getKey().startsWith("disp_")) {
                        continue;
                    }
                    displays++;
                    String v = cpdc.get(k, org.bukkit.persistence.PersistentDataType.STRING);
                    if (v != null) {
                        displayIdSet.add(v.indexOf('|') >= 0 ? v.substring(0, v.indexOf('|')) : v);
                    }
                }
            }
        }
        log.info("[cim-worldgen] probe: display-family blocks from worldgen in " + loaded
                + " chunk(s): " + displays + (displayIdSet.isEmpty() ? "" : " ids=" + displayIdSet));
        log.info("[cim-worldgen] probe: " + PaperBridge.worldgenStats());
    }
}
