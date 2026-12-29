package dev.cim.f2v;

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
 * six face-adjacent cells instead and takes the per-channel mean over the usable ones
 * (the cell's chunk is loaded and the cell bears light — a non-occluding block). A real
 * block's faces are shaded exactly by their adjacent air cells, so the neighbour mean is
 * the honest one-sample approximation of that per-face shading. No usable cell (a block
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
     * The mean law (pure, self-tested): {@code block}/{@code sky} carry the six neighbours'
     * light readings (0-15), {@code usable} marks a reading worth counting (the cell's chunk
     * is loaded and the cell bears light). Returns {block, sky} rounded to the nearest level;
     * no usable cell = {0, 0}.
     */
    static int[] mean(int[] block, int[] sky, boolean[] usable) {
        int b = 0, s = 0, n = 0;
        for (int i = 0; i < usable.length; i++) {
            if (usable[i]) {
                b += block[i];
                s += sky[i];
                n++;
            }
        }
        if (n == 0) {
            return new int[]{0, 0};
        }
        return new int[]{Math.round((float) b / n), Math.round((float) s / n)};
    }

    /** The live {block, sky} sample at {@code at} (the six face-adjacent cells' mean).
     *  Public since 15-e13: the gallery harness's live-pin route rides the SAME law. */
    public static int[] sample(Block at) {
        World world = at.getWorld();
        int[] block = new int[NEIGHBOURS.length];
        int[] sky = new int[NEIGHBOURS.length];
        boolean[] usable = new boolean[NEIGHBOURS.length];
        boolean sourceEnabled=NativeLightCoordinator.trialActive();
        int[] sourceBlock=sourceEnabled?new int[NEIGHBOURS.length]:null,sourceSky=sourceEnabled?new int[NEIGHBOURS.length]:null;
        boolean allSource=sourceEnabled;boolean[] originalUsable=sourceEnabled?new boolean[NEIGHBOURS.length]:null;
        for (int i = 0; i < NEIGHBOURS.length; i++) {
            int x = at.getX() + NEIGHBOURS[i][0];
            int y = at.getY() + NEIGHBOURS[i][1];
            int z = at.getZ() + NEIGHBOURS[i][2];
            // an unloaded neighbour chunk is skipped, never force-loaded
            if (!world.isChunkLoaded(x >> 4, z >> 4)) {
                allSource=false;continue;
            }
            Block n = world.getBlockAt(x, y, z);
            if(allSource){
                int[] original=NativeLightCoordinator.sourceNibble(world,x,y,z);
                if(original==null)allSource=false;
                else{sourceBlock[i]=original[0];sourceSky[i]=original[1];originalUsable[i]=original[2]==0;}
            }
            // a solid (occluding) cell holds no light; counting it would drag the mean down
            if (n.getType().isOccluding()) {
                continue;
            }
            usable[i] = true;
            block[i] = n.getLightFromBlocks();
            sky[i] = n.getLightFromSky();
        }
        // Preserve the established one-sample face mean. Source native
        // values replace target carrier light only as a complete set, never
        // mix stale source with target values. This is still a display
        // approximation, not arbitrary original per-vertex shading.
        if(allSource)return mean(sourceBlock,sourceSky,originalUsable);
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
        // the plain mean: three usable neighbours 13,12,14 -> 39/3 = 13; sky 4,2,3 -> 9/3 = 3
        int[] m = mean(new int[]{13, 0, 12, 0, 14, 0}, new int[]{4, 0, 2, 0, 3, 0},
                new boolean[]{true, false, true, false, true, false});
        check(fails, "mean over the usable cells", m[0] == 13 && m[1] == 3);
        // the rounding: 1+1+2 over 3 = 1.33 -> 1
        m = mean(new int[]{1, 1, 2, 0, 0, 0}, new int[]{0, 0, 0, 0, 0, 0},
                new boolean[]{true, true, true, false, false, false});
        check(fails, "mean rounds 1.33 down", m[0] == 1);
        // 1+2 over 2 = 1.5 -> 2 (half rounds up)
        m = mean(new int[]{1, 2, 0, 0, 0, 0}, new int[]{2, 2, 0, 0, 0, 0},
                new boolean[]{true, true, false, false, false, false});
        check(fails, "mean rounds 1.5 up", m[0] == 2 && m[1] == 2);
        // no usable cell: the buried block IS dark
        m = mean(new int[]{13, 13, 0, 0, 0, 0}, new int[]{15, 15, 0, 0, 0, 0},
                new boolean[]{false, false, false, false, false, false});
        check(fails, "no usable cell falls to 0/0", m[0] == 0 && m[1] == 0);
        // all six usable: 15+0+15+0+15+0 over 6 = 7.5 -> 8 (half rounds up)
        m = mean(new int[]{15, 0, 15, 0, 15, 0}, new int[]{15, 0, 15, 0, 15, 0},
                new boolean[]{true, true, true, true, true, true});
        check(fails, "all usable: the full mean rounds 7.5 to 8", m[0] == 8 && m[1] == 8);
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
