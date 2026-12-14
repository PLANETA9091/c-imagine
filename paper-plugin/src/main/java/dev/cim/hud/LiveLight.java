package dev.cim.hud;

import org.bukkit.World;
import org.bukkit.block.Block;

import java.util.ArrayList;
import java.util.List;

/**
 * The display family's LIVE world brightness (docs/bugs.md #5: the custom blocks glowed
 * "neoning" in the dark — the pack's display composites rode the captured-colors identity
 * law's {@code light_emission=15} floor, so the client's own lightmap never darkened them).
 *
 * <p>With the pack's world-lit display composites (no forced emission, the F2vPack
 * {@code worldLit} route) the client multiplies the model by the display entity's
 * Brightness override — the override carries the LIVE world light this class samples.
 *
 * <p>THE SAMPLING LAW (the 14-e10 front-air law generalized to gameplay): a display entity
 * stands INSIDE the barrier cell, and a solid block holds no light — the sample reads the
 * six face-adjacent cells instead and takes, over the usable ones (the cell's chunk is
 * loaded and the cell bears light — a non-occluding block), the <b>maximum</b> block light
 * and the <b>mean</b> sky light. Block light is directional (a torch/lava neighbour lights
 * one face), so a mean would dilute it with the dark neighbours; sky light is ~uniform
 * around a cell, so its mean is the honest one-sample value. No usable cell (a block
 * buried in solids, every neighbour unloaded) falls back to {0, 0} — the buried block IS
 * dark. Unloaded chunks are skipped, never force-loaded.
 *
 * <p>The sky channel rides the raw sky-light value; the client's lightmap texture applies
 * the day/night factor, so an outdoor block darkens at night exactly like a real one.
 *
 * <p>15-e13 THE LIVE-PIN LAW: {@link #sample} is public — the gallery harness's torch
 * leg re-pins its displays from the SAME sampling law through
 * {@code CimPlugin gallerypin live} (the static day-field pin cannot know the torch
 * ring the leg just placed; the measured torch diag rode the luma_scale 1.6 clamp on
 * 30/61 rows because the torch's block light never reached the displays' pins).
 */
public final class LiveLight {
    /** The six face offsets of a block: dx, dy, dz. */
    private static final int[][] NEIGHBOURS = {
            {1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

    private LiveLight() {
    }

    /**
     * The sampling law (pure, self-tested): {@code block}/{@code sky} carry the six neighbours'
     * light readings (0-15), {@code usable} marks a reading worth counting (the cell's chunk
     * is loaded and the cell bears light). The block channel is the MAXIMUM over usable
     * neighbours (directional torch/lava light must not be diluted by the dark neighbours);
     * the sky channel stays the mean, rounded to the nearest level. No usable cell = {0, 0}.
     */
    static int[] mean(int[] block, int[] sky, boolean[] usable) {
        int b = 0, s = 0, n = 0;
        for (int i = 0; i < usable.length; i++) {
            if (usable[i]) {
                b = Math.max(b, block[i]);
                s += sky[i];
                n++;
            }
        }
        if (n == 0) {
            return new int[]{0, 0};
        }
        return new int[]{b, Math.round((float) s / n)};
    }

    /** The live {block, sky} sample at {@code at} (block = max over usable neighbours,
     *  sky = their mean).
     *  Public since 15-e13: the gallery harness's live-pin route rides the SAME law. */
    public static int[] sample(Block at) {
        World world = at.getWorld();
        int[] block = new int[NEIGHBOURS.length];
        int[] sky = new int[NEIGHBOURS.length];
        boolean[] usable = new boolean[NEIGHBOURS.length];
        for (int i = 0; i < NEIGHBOURS.length; i++) {
            int x = at.getX() + NEIGHBOURS[i][0];
            int y = at.getY() + NEIGHBOURS[i][1];
            int z = at.getZ() + NEIGHBOURS[i][2];
            // an unloaded neighbour chunk is skipped, never force-loaded
            if (!world.isChunkLoaded(x >> 4, z >> 4)) {
                continue;
            }
            Block n = world.getBlockAt(x, y, z);
            // a solid (occluding) cell holds no light; counting it would drag the sample down
            if (n.getType().isOccluding()) {
                continue;
            }
            usable[i] = true;
            block[i] = n.getLightFromBlocks();
            sky[i] = n.getLightFromSky();
        }
        return mean(block, sky, usable);
    }

    // ---------------------------------------------------------------- selftest

    public static void main(String[] args) {
        if (args.length == 1 && args[0].equals("--selftest")) {
            System.exit(selftest() ? 0 : 1);
        }
        System.err.println("usage: LiveLight --selftest");
        System.exit(2);
    }

    static boolean selftest() {
        List<String> fails = new ArrayList<>();
        // discriminating (agent-77/agent-02): three usable neighbours block 13,12,14 -> MAX 14
        // (the old per-channel mean asserted 13); sky 4,2,3 -> mean 9/3 = 3 (unchanged)
        int[] m = mean(new int[]{13, 0, 12, 0, 14, 0}, new int[]{4, 0, 2, 0, 3, 0},
                new boolean[]{true, false, true, false, true, false});
        check(fails, "block is max 14 over usable, sky is mean 3", m[0] == 14 && m[1] == 3);
        // the rounding asserts ride the sky channel now (block is a max, nothing to round):
        // sky 1+1+2 over 3 = 1.33 -> 1
        m = mean(new int[]{0, 0, 0, 0, 0, 0}, new int[]{1, 1, 2, 0, 0, 0},
                new boolean[]{true, true, true, false, false, false});
        check(fails, "sky mean rounds 1.33 down", m[1] == 1);
        // sky 1+2 over 2 = 1.5 -> 2 (half rounds up)
        m = mean(new int[]{0, 0, 0, 0, 0, 0}, new int[]{1, 2, 0, 0, 0, 0},
                new boolean[]{true, true, false, false, false, false});
        check(fails, "sky mean rounds 1.5 up", m[1] == 2);
        // no usable cell: the buried block IS dark
        m = mean(new int[]{13, 13, 0, 0, 0, 0}, new int[]{15, 15, 0, 0, 0, 0},
                new boolean[]{false, false, false, false, false, false});
        check(fails, "no usable cell falls to 0/0", m[0] == 0 && m[1] == 0);
        // all six usable (discriminating, agent-77/agent-02): block MAX = 15 (the old mean
        // asserted 8); sky 15+0+15+0+15+0 over 6 = 7.5 -> 8 (half rounds up, unchanged)
        m = mean(new int[]{15, 0, 15, 0, 15, 0}, new int[]{15, 0, 15, 0, 15, 0},
                new boolean[]{true, true, true, true, true, true});
        check(fails, "all usable: block max 15, sky mean rounds 7.5 to 8", m[0] == 15 && m[1] == 8);
        // the lengths contract: six neighbours each
        m = mean(new int[6], new int[6], new boolean[6]);
        check(fails, "zero readings = 0/0", m[0] == 0 && m[1] == 0);
        System.out.println(fails.isEmpty() ? "LiveLight selftest ALL OK"
                : "LiveLight selftest FAILED: " + fails);
        return fails.isEmpty();
    }

    private static void check(List<String> fails, String what, boolean ok) {
        if (!ok) {
            fails.add(what);
        }
    }
}
