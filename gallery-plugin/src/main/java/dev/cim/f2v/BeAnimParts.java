package dev.cim.f2v;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 15-e91 THE BE-ANIM PARTS TABLE + THE ADOPT-SURFACE DRIVER LAW (the dig's
 * own contract, scripts/f2v/dig/adopt-surface-dig-e91.json).
 *
 * <p>The table ({@code scripts/cimscene/visual-gallery-beanim-parts.tsv}, the
 * dig's committed emit) names, per BE-animated state family and facing, the
 * FOUR displays the pack channel serves for the animated block entity:
 * the static centre (the fixed bars + frame), the two boards (the plank the
 * BER renders twice) and the leather (the accordion). Every quad index rides
 * the capture file's own row order; the axis is the fitted model-y column's
 * capture axis (the animated direction); the param is the captured pose's
 * leather scale s_class.
 *
 * <p>THE LAW (the jar's own, receipted in the dig): {@code period = 78 -
 * (power-1)*3} ticks, {@code height(t) = 0.0625*cos(2PI*((t-t0)/period mod 1))
 * - 0.0625} BLOCK units (dh_m = 16*dh rides [-2, 0] model units, the boards
 * close 2 units each), {@code leather scale s(t) = 1 + 3.2*dh} about the
 * capture centre — and the dig's self-consistency identity {@code 16/3.2 = 5}:
 * the boards' inner faces at {@code +/-5 + dh_m} always coincide with the
 * leather's edges, the leather fills to the boards for EVERY dh.
 *
 * <p>THE DRIVER LAW (the display-space contract, sigma-free — the bellows is
 * y-symmetric, the capture never resolves the model-y column's sign and does
 * not need to): the boards animate the entity TRANSLATION along the fitted
 * axis, board_low {@code delta_col(t) = (dh_m_class - dh_m(t))/16} blocks,
 * board_high the negation — the ABSOLUTE law minus the baked pose, zero at
 * arm time; the leather rides the entity SCALE {@code s(t)/s_class} on the
 * axis about the entity origin with the centre compensation {@code T' = T_rest
 * + R_left*((1 - s(t)/s_class) * 0.5)} on the axis (the leather's centre is
 * the capture centre (8,8,8) for EVERY facing — a map-free measured fact; the
 * model centre sits 0.5 blocks from the entity origin at GALLERY_SCALE 1.0).
 * The baked dh_class is the dump's own phase, the driver arms its own clock at
 * spawn — the truth's t0 is per-BE and unknowable, the phase difference is an
 * instrument-owned difference, the LAW is the contract.
 *
 * <p>THE VERDICT CONTRACT IS UNTOUCHED: this lane serves MOTION only — the
 * BE-ANIM rows stay BE-ANIM in the joins (the e90 demotion law), the tile
 * joins stay byte-shaped, nothing here moves a verdict.
 */
public final class BeAnimParts {

    private BeAnimParts() {
    }

    // ---- the law (the dig's own constants) ----
    /** CommonConfigs$Redstone base_period (the jar's own config). */
    public static final int BASE_PERIOD = 78;
    /** CommonConfigs$Redstone power_scaling. */
    public static final int POWER_SCALING = 3;
    /** The tick law's half-amplitude, BLOCK units. */
    public static final float HALF = 0.0625f;
    /** The height range [-0.125, 0], BLOCK units. */
    public static final float MAX_COMPRESSION = 0.125f;
    /** The BER's leather Y-scale factor. */
    public static final float LEATHER_SCALE_J = 3.2f;
    /** The second plank's translate, BLOCK units (= 13 model units). */
    public static final float TOP_DROP_BLOCKS = 0.8125f;
    /** The leather's centre: the capture centre (8,8,8) = 0.5 blocks. */
    public static final float LEATHER_CENTRE_BLOCKS = 0.5f;

    /** The tick law, BLOCK units: height = 0.0625*cos(2PI*(t/period)) - 0.0625. */
    public static float height(long phase, long period) {
        double t = (phase % period) / (double) period;
        return (float) (HALF * Math.cos(2 * Math.PI * t) - HALF);
    }

    /** The period law: 78 - (power-1)*3 ticks (power 1..15). */
    public static long periodForPower(int power) {
        return BASE_PERIOD - (power - 1) * (long) POWER_SCALING;
    }

    /** dh_m = 16*dh: the boards' travel, model units, rides [-2, 0]. */
    public static float dhModel(float dhBlocks) {
        return 16f * dhBlocks;
    }

    /** The leather scale law: s = 1 + 3.2*dh (the jar's own factor). */
    public static float leatherScale(float dhBlocks) {
        return 1f + LEATHER_SCALE_J * dhBlocks;
    }

    // ---- the table ----

    /** One display row of the parts table. */
    public record Part(String family, String facing, String display, String part,
                       int[] quads, String anim, String axis, double sClass) {
    }

    private static volatile Map<String, Map<String, List<Part>>> tables = Map.of();
    private static volatile List<String> loadWarnings = List.of();

    /** The families the table carries (the bare block ids, e.g. supplementaries:bellows). */
    public static List<String> families() {
        return List.copyOf(tables.keySet());
    }

    /** True when a parts table is loaded (the build pass's gate). */
    public static boolean hasTable() {
        return !tables.isEmpty();
    }

    /**
     * True when the state string (bare, no {@code #q...} suffix) belongs to a
     * BE-animated family: the family prefix matches and the facing parses.
     */
    public static boolean isBeAnimState(String bareState) {
        return facingOf(bareState) != null;
    }

    /** The state's facing, when it belongs to a BE-animated family. */
    public static String facingOf(String bareState) {
        if (bareState == null) {
            return null;
        }
        int br = bareState.indexOf('[');
        if (br < 0) {
            return null;
        }
        String family = bareState.substring(0, br);
        Map<String, List<Part>> byFacing = tables.get(family);
        if (byFacing == null) {
            return null;
        }
        for (String prop : bareState.substring(br + 1).replace("]", "").split(",")) {
            int eq = prop.indexOf('=');
            if (eq > 0 && "facing".equals(prop.substring(0, eq).trim())) {
                String facing = prop.substring(eq + 1).trim().toLowerCase(Locale.ROOT);
                return byFacing.containsKey(facing) ? facing : null;
            }
        }
        return null;
    }

    /** The facing's display rows (the table's own order: centre, boards, leather). */
    public static List<Part> parts(String facing) {
        Map<String, List<Part>> byFacing = tables.get("supplementaries:bellows");
        if (byFacing == null) {
            return List.of();
        }
        List<Part> ps = byFacing.get(facing);
        return ps == null ? List.of() : List.copyOf(ps);
    }

    /**
     * The table's load paths, in order: the repo checkout's scripts/cimscene/
     * (the CI's working directory) and the pack build's out dir copy. The
     * missing file = the empty law (the honest absent-input contract — the
     * lane stays off, nothing else changes).
     */
    public static List<String> load(Path repoScriptsDir, Path outDir) {
        List<String> tried = new ArrayList<>();
        for (Path p : new Path[]{repoScriptsDir, outDir}) {
            if (p == null) {
                continue;
            }
            Path tsv = p.resolve("visual-gallery-beanim-parts.tsv");
            tried.add(tsv.toString());
            if (Files.isRegularFile(tsv)) {
                try {
                    loadTable(tsv);
                    return tried;
                } catch (IOException e) {
                    loadWarnings = List.of("beanim: table read failed: " + tsv + ": " + e);
                    return tried;
                }
            }
        }
        loadWarnings = List.of();
        tables = Map.of();
        return tried;
    }

    /** The loader's own warnings (empty when the load was clean or absent). */
    public static List<String> warnings() {
        return loadWarnings;
    }

    /** The loaded table's copy into the pack dir (the boot's own load path). */
    public static void copyTable(Path target) throws IOException {
        Path src = loadedFrom;
        if (src == null || !Files.isRegularFile(src)) {
            return;
        }
        Files.copy(src, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }

    private static volatile Path loadedFrom;

    static void loadTable(Path tsv) throws IOException {
        Map<String, Map<String, List<Part>>> parsed = new LinkedHashMap<>();
        for (String line : Files.readAllLines(tsv, StandardCharsets.UTF_8)) {
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            String[] c = line.split("\t", -1);
            if (c.length < 8 || "family".equals(c[0])) {
                continue;
            }
            String[] idx = c[4].isEmpty() ? new String[0] : c[4].split(",");
            int[] quads = new int[idx.length];
            for (int i = 0; i < idx.length; i++) {
                quads[i] = Integer.parseInt(idx[i].trim());
            }
            Part p = new Part(c[0], c[1], c[2], c[3], quads, c[5], c[6],
                    Double.parseDouble(c[7]));
            parsed.computeIfAbsent(p.family(), k -> new LinkedHashMap<>())
                    .computeIfAbsent(p.facing(), k -> new ArrayList<>()).add(p);
        }
        tables = parsed;
        loadedFrom = tsv;
        loadWarnings = List.of();
    }

    /** Test hook: install a parsed table directly. */
    static void install(Map<String, Map<String, List<Part>>> t) {
        tables = t == null ? Map.of() : t;
    }

    // ---- the display registry (the pack build's own emit) ----

    /**
     * One registered BE-ANIM display set: the four cmds the pack serves for
     * one (family, facing) plus the leather centre (the capture centre, the
     * model-space constant the compensation law rides).
     */
    public record DisplaySet(float centreCmd, float lowCmd, float highCmd,
                             float leatherCmd, double leatherCx, double leatherCy,
                             double leatherCz, double sClass) {
    }

    private static volatile Map<String, DisplaySet> displays = Map.of();

    /** The pack build's registration (facing -> the four cmds + the centre). */
    public static void registerDisplays(String family, Map<String, DisplaySet> byFacing) {
        if (!"supplementaries:bellows".equals(family)) {
            throw new IllegalArgumentException("beanim: unregistered family " + family);
        }
        displays = Map.copyOf(byFacing);
    }

    /** The facing's registered display set, or null (the honest absence). */
    public static DisplaySet displaySet(String facing) {
        return displays.get(facing);
    }

    /** The whole registry (the displays manifest's own source). */
    public static Map<String, DisplaySet> allDisplays() {
        return displays;
    }

    /** Any registered set? (the replay's fast off-switch) */
    public static boolean hasDisplays() {
        return !displays.isEmpty();
    }

    /**
     * The fast boot's restore: the displays manifest the pre-boot build wrote
     * (visual-gallery-beanim.displays.tsv). Absent file = the empty registry
     * (the honest degradation — the BE-ANIM cells fall back to the static
     * per-cell display, named in the boot log).
     */
    public static List<String> restoreDisplays(Path tsv) {
        Map<String, DisplaySet> parsed = new LinkedHashMap<>();
        try {
            Map<String, Map<String, String>> rows = new LinkedHashMap<>();
            for (String line : Files.readAllLines(tsv, StandardCharsets.UTF_8)) {
                if (line.isEmpty() || line.startsWith("#")) {
                    continue;
                }
                String[] c = line.split("\t", -1);
                if (c.length < 3 || "facing".equals(c[0])) {
                    continue;
                }
                rows.computeIfAbsent(c[0], k -> new LinkedHashMap<>()).put(c[1], c[2]);
                if (c.length >= 8 && "centre".equals(c[1])) {
                    centres.put(c[0], new double[]{Double.parseDouble(c[3]),
                            Double.parseDouble(c[4]), Double.parseDouble(c[5])});
                    scales.put(c[0], Double.parseDouble(c[6]));
                }
            }
            for (Map.Entry<String, Map<String, String>> e : rows.entrySet()) {
                Map<String, String> d = e.getValue();
                String f = e.getKey();
                double[] c = centres.getOrDefault(f, new double[]{0.5, 0.5, 0.5});
                double sc = scales.getOrDefault(f, 1.0);
                parsed.put(f, new DisplaySet(Float.parseFloat(d.get("centre")),
                        Float.parseFloat(d.get("board_low")),
                        Float.parseFloat(d.get("board_high")),
                        Float.parseFloat(d.get("leather")), c[0], c[1], c[2], sc));
            }
            displays = parsed;
            return List.of();
        } catch (Exception e) {
            displays = Map.of();
            return List.of("beanim: displays restore failed: " + tsv + ": " + e);
        }
    }

    private static final Map<String, double[]> centres = new LinkedHashMap<>();
    private static final Map<String, Double> scales = new LinkedHashMap<>();

    /** Test hook. */
    static void resetDisplays() {
        displays = Map.of();
        centres.clear();
        scales.clear();
    }

    // ---- the selftest (the dig's own laws, re-asserted at runtime) ----

    /** Runs the law selftest; returns the failure list (empty = ALL OK). */
    public static List<String> selftest() {
        List<String> fails = new ArrayList<>();
        if (periodForPower(1) != 78 || periodForPower(15) != 36) {
            fails.add("period law: 78/(p1), 36/(p15)");
        }
        if (Math.abs(height(0, periodForPower(1))) > 1e-9) {
            fails.add("height(0) = 0");
        }
        if (Math.abs(height(periodForPower(1) / 2, periodForPower(1)) + MAX_COMPRESSION) > 1e-6) {
            fails.add("height(period/2) = -0.125 (the full compression)");
        }
        if (Math.abs(leatherScale(-MAX_COMPRESSION) - 0.6f) > 1e-6) {
            fails.add("leather scale range [0.6, 1.0]");
        }
        if (Math.abs(dhModel(-MAX_COMPRESSION) + 2f) > 1e-6) {
            fails.add("dh_m rides [-2, 0]");
        }
        if (Math.abs(TOP_DROP_BLOCKS * 16f - 13f) > 1e-6) {
            fails.add("the drop rides BLOCK units = 13 model units");
        }
        if (Math.abs(16f / LEATHER_SCALE_J - 5f) > 1e-6) {
            fails.add("the self-consistency identity 16/3.2 = 5");
        }
        return fails;
    }
}
