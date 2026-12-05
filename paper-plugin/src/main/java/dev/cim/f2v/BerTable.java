package dev.cim.f2v;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The block-entity display table: for each host block, the item models of its captured draw groups and their display
 * transforms (the output of {@link DrawPackBuild}, {@code groups.json}). Pure: no Paper types.
 *
 * <p>A companion is one group: one ItemDisplay per group, shown at the block centre. Its transform is the group's
 * decomposed pose ({@link DisplayTransform}) with the counter-yaw of PI that {@code DisplayCarriers.rig} applies to
 * the primary display, on the left rotation and on the translation. Pre-multiplying the left rotation by a yaw of PI and
 * the translation by the same yaw is the inverse of an outer yaw of PI; that reading of the renderer is the one the
 * existing rig assumes, and it is not verified in game.
 */
public final class BerTable {

    /** The table file in the pack's f2v directory (written by DrawPackBuild, copied into the pack). */
    public static final String FILE = "block-entity-groups.json";

    /** Prefix of a companion's part signature; the part index is {@code ber:<index>}. */
    public static final String SIG_PREFIX = "ber:";

    private BerTable() {
    }

    /** One companion display: its group index, item model, and display transform (Bukkit order: T, L, S, R). */
    public record Companion(int index, String model, double[] translation, double[] left, double[] scale, double[] right,
                            boolean mirrored) {
    }

    /** Yaw of PI about Y as a quaternion (x, y, z, w). */
    static final double[] YAW_PI = {0, 1, 0, 0};

    /** The Hamilton product a * b of quaternions (x, y, z, w). */
    static double[] qmul(double[] a, double[] b) {
        double ax = a[0], ay = a[1], az = a[2], aw = a[3];
        double bx = b[0], by = b[1], bz = b[2], bw = b[3];
        return new double[] {
            aw * bx + ax * bw + ay * bz - az * by,
            aw * by - ax * bz + ay * bw + az * bx,
            aw * bz + ax * by - ay * bx + az * bw,
            aw * bw - ax * bx - ay * by - az * bz
        };
    }

    /** Rotates a vector by a unit quaternion (x, y, z, w). */
    static double[] qrot(double[] q, double[] v) {
        double[][] m = DisplayTransform.matOf(q);
        return DisplayTransform.mv(m, v);
    }

    /**
     * The companion's transform with the counter-yaw: left' = yaw * left, translation' = yaw(translation). Scale and
     * right rotation are unchanged.
     */
    public static Companion withCounterYaw(int index, String model, DisplayTransform.Transform tr) {
        double[] t = qrot(YAW_PI, tr.translation());
        double[] l = qmul(YAW_PI, tr.leftRotation());
        return new Companion(index, model, t, l, tr.scale().clone(), tr.rightRotation().clone(), tr.mirrored());
    }

    /** The part signature of a companion: {@code ber:<index>|<model>|<digest of the transform>}. */
    public static String sig(Companion c) {
        StringBuilder sb = new StringBuilder(SIG_PREFIX).append(c.index()).append('|').append(c.model()).append('|');
        for (double x : c.translation()) {
            sb.append(Math.round(x * 1e6)).append(',');
        }
        for (double x : c.left()) {
            sb.append(Math.round(x * 1e6)).append(',');
        }
        for (double x : c.scale()) {
            sb.append(Math.round(x * 1e6)).append(',');
        }
        for (double x : c.right()) {
            sb.append(Math.round(x * 1e6)).append(',');
        }
        return sb.toString();
    }

    /** True when a display signature belongs to a companion (not a multipart part). */
    public static boolean isCompanionSig(String sig) {
        return sig != null && sig.startsWith(SIG_PREFIX);
    }

    /** Parses {@code groups.json} (keyed by host block id) into the table, in group order. */
    public static Map<String, List<Companion>> parse(String json) {
        Map<String, List<Companion>> out = new LinkedHashMap<>();
        JsonObject root = JsonParser.parseString(json).getAsJsonObject();
        for (Map.Entry<String, JsonElement> e : root.entrySet()) {
            JsonObject entry = e.getValue().getAsJsonObject();
            List<Companion> list = new ArrayList<>();
            for (JsonElement ge : entry.getAsJsonArray("groups")) {
                JsonObject g = ge.getAsJsonObject();
                DisplayTransform.Transform tr = new DisplayTransform.Transform(
                        doubles(g.getAsJsonArray("translation"), 3), doubles(g.getAsJsonArray("left_rotation"), 4),
                        doubles(g.getAsJsonArray("scale"), 3), doubles(g.getAsJsonArray("right_rotation"), 4),
                        g.get("mirrored").getAsBoolean());
                list.add(withCounterYaw(list.size(), g.get("model").getAsString(), tr));
            }
            out.put(e.getKey(), list);
        }
        return out;
    }

    /** The table from {@code dir/FILE}; an empty table when the file is absent (no companions, no change in behaviour). */
    public static Map<String, List<Companion>> loadOrEmpty(Path dir) throws IOException {
        Path f = dir.resolve(FILE);
        return Files.isRegularFile(f) ? load(f) : Map.of();
    }

    /** Loads the table from a {@code groups.json} file. */
    public static Map<String, List<Companion>> load(Path groups) throws IOException {
        return parse(Files.readString(groups, StandardCharsets.UTF_8));
    }

    private static double[] doubles(JsonArray a, int n) {
        double[] out = new double[n];
        for (int i = 0; i < n; i++) {
            out[i] = a.get(i).getAsDouble();
        }
        return out;
    }
}
