package dev.cim.f2v;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.stream.Stream;
import java.util.zip.ZipFile;

/**
 * Handoff data for Flywheel-driven block entities, from the captured {@code flywheel_links.json} (one per mod).
 *
 * <p>Each named instancer (a registered PartialModel) becomes a model reference: the mod's own model JSON, reused
 * as-is, with no quad conversion. Each instance becomes a display transform: the captured rotation quaternion about
 * the model centre {@code c = (0.5, 0.5, 0.5)} and the instance position {@code t} (block units) give the affine
 * {@code W(p) = Q (p - c) + c + t}, which {@link DisplayTransform#fromAffine} decomposes. An instance with a speed is
 * marked speed-driven and carries its axis, speed and offset for the spin runtime; a static one just spawns.
 *
 * <p>Instancers that are not a registered PartialModel (procedural or transformed models) are listed as unnamed and not
 * converted. Positions are the recorded instance positions; they are block-relative only when the recorder stored the
 * block position ({@code block_pos}), and the generator subtracts it when present.
 */
public final class FlywheelHandoff {

    /** Rotation centre of a model in block units. */
    static final double[] CENTRE = {0.5, 0.5, 0.5};

    private FlywheelHandoff() {
    }

    /** Parses a Flywheel quaternion's text ({@code "( 0,000E+0 ... )"}, comma decimals) into x, y, z, w. */
    public static double[] parseQuaternion(String text) {
        String t = text.replace("(", " ").replace(")", " ").replace(',', '.').trim();
        String[] p = t.split("\\s+");
        if (p.length != 4) {
            throw new IllegalArgumentException("not a quaternion: " + text);
        }
        double[] q = new double[4];
        for (int i = 0; i < 4; i++) {
            q[i] = Double.parseDouble(p[i]);
        }
        return q;
    }

    /** Parses a 4x4 matrix text (16 numbers, row-major, comma decimals) into a 16-element array. */
    public static double[] matrixText(String text) {
        String t = text.replace("(", " ").replace(")", " ").replace(',', '.').trim();
        String[] p = t.split("\\s+");
        if (p.length != 16) {
            throw new IllegalArgumentException("not a 4x4 matrix: " + text);
        }
        double[] m = new double[16];
        for (int i = 0; i < 16; i++) {
            m[i] = Double.parseDouble(p[i]);
        }
        return m;
    }

    /** Parses a number that may carry a comma decimal separator. */
    static double parseNumber(String s) {
        return Double.parseDouble(s.replace(',', '.'));
    }

    /** Rotation matrix of a unit quaternion (x, y, z, w). */
    static double[][] matOf(double[] q) {
        return DisplayTransform.matOf(q);
    }

    /**
     * The display transform of one instance: {@code W(p) = Q (p - c) + c + t}. {@code q} is the instance rotation,
     * {@code t} its position offset in block units.
     */
    public static DisplayTransform.Transform transformOf(double[] q, double[] t) {
        double[][] a = matOf(q);
        double[] b = new double[3];
        for (int r = 0; r < 3; r++) {
            double qc = 0;
            for (int k = 0; k < 3; k++) {
                qc += a[r][k] * CENTRE[k];
            }
            b[r] = CENTRE[r] + t[r] - qc;
        }
        return DisplayTransform.fromAffine(a, b);
    }

    /** The display transform of W(p) = Q (p - c) + c + t, for a rotation about pivot c. */
    public static DisplayTransform.Transform transformAbout(double[] q, double[] c, double[] t) {
        double[][] a = matOf(q);
        double[] b = new double[3];
        for (int r = 0; r < 3; r++) {
            double qc = 0;
            for (int k = 0; k < 3; k++) {
                qc += a[r][k] * c[k];
            }
            b[r] = c[r] + t[r] - qc;
        }
        return DisplayTransform.fromAffine(a, b);
    }

    /** The handoff table for one mod's links. {@code exists} tells whether a model id has a model JSON. */
    public static JsonObject build(JsonObject links, Predicate<String> exists, Map<String, Integer> counts) {
        JsonObject out = new JsonObject();
        for (Map.Entry<String, JsonElement> e : links.entrySet()) {
            JsonObject rec = e.getValue().getAsJsonObject();
            double[] base = rec.has("block_pos") ? doubles(rec.getAsJsonArray("block_pos")) : new double[3];
            JsonArray instancers = new JsonArray();
            JsonObject entry = new JsonObject();
            entry.addProperty("visual_class", rec.has("visual_class") ? rec.get("visual_class").getAsString() : "");
            entry.addProperty("block_state", rec.has("block_state") ? rec.get("block_state").getAsString() : "");
            JsonArray list = new JsonArray();
            for (JsonElement ie : rec.getAsJsonArray("instancers")) {
                JsonObject ins = ie.getAsJsonObject();
                JsonObject model = ins.getAsJsonObject("model");
                counts.merge("instancers", 1, Integer::sum);
                if (!model.has("partial_model")) {
                    counts.merge("instancers_unnamed", 1, Integer::sum);
                    counts.merge("instances_unnamed", ins.get("instance_count").getAsInt(), Integer::sum);
                    JsonObject u = new JsonObject();
                    u.addProperty("status", "unnamed");
                    u.addProperty("model_class", model.get("model_class").getAsString());
                    u.addProperty("mesh_count", model.get("mesh_count").getAsInt());
                    u.addProperty("instances", ins.get("instance_count").getAsInt());
                    instancers.add(u);
                    continue;
                }
                String id = model.get("partial_model").getAsString();
                boolean found = exists.test(id);
                counts.merge(found ? "instancers_model_found" : "instancers_model_missing", 1, Integer::sum);
                JsonObject ref = new JsonObject();
                ref.addProperty("status", found ? "model" : "model_missing");
                ref.addProperty("model", id);
                JsonArray insts = new JsonArray();
                for (JsonElement fe : ins.getAsJsonArray("instances")) {
                    JsonObject f = fe.getAsJsonObject();
                    counts.merge("instances", 1, Integer::sum);
                    if (found) {
                        counts.merge("instances_model_found", 1, Integer::sum);
                    }
                    DisplayTransform.Transform tr;
                    double[] pos;
                    if (f.has("pose")) {
                        // TransformedInstance: a 4x4 pose (row-major text, translation in the last column), used as is
                        double[] m = matrixText(f.get("pose").getAsString());
                        double[][] a = {{m[0], m[1], m[2]}, {m[4], m[5], m[6]}, {m[8], m[9], m[10]}};
                        double[] b = {m[3] - base[0], m[7] - base[1], m[11] - base[2]};
                        counts.merge("instances_pose", 1, Integer::sum);
                        try {
                            tr = DisplayTransform.fromAffine(a, b);
                        } catch (IllegalArgumentException degenerate) {
                            counts.merge("instances_degenerate", 1, Integer::sum); // zero pose: nothing drawn
                            continue;
                        }
                        pos = b;
                    } else {
                        double[] q = parseQuaternion(f.get("rotation").getAsString());
                        if (f.has("posX")) {
                            // pivoted instance (BearingVisual): Q (p - pivot) + pivot + pos, in block units
                            pos = new double[] {parseNumber(f.get("posX").getAsString()) - base[0],
                                parseNumber(f.get("posY").getAsString()) - base[1],
                                parseNumber(f.get("posZ").getAsString()) - base[2]};
                            double[] c = {parseNumber(f.get("pivotX").getAsString()) - base[0],
                                parseNumber(f.get("pivotY").getAsString()) - base[1],
                                parseNumber(f.get("pivotZ").getAsString()) - base[2]};
                            tr = transformAbout(q, c, pos);
                        } else {
                            pos = new double[] {parseNumber(f.get("x").getAsString()) - base[0],
                                parseNumber(f.get("y").getAsString()) - base[1],
                                parseNumber(f.get("z").getAsString()) - base[2]};
                            tr = transformOf(q, pos);
                        }
                    }
                    double speed = f.has("rotationalSpeed") ? parseNumber(f.get("rotationalSpeed").getAsString()) : 0;
                    JsonObject i = new JsonObject();
                    i.add("translation", vec(tr.translation()));
                    i.add("left_rotation", vec(tr.leftRotation()));
                    i.add("scale", vec(tr.scale()));
                    i.add("right_rotation", vec(tr.rightRotation()));
                    i.addProperty("mirrored", tr.mirrored());
                    double ax = f.has("rotationAxisX") ? parseNumber(f.get("rotationAxisX").getAsString()) / 127 : 0;
                    double ay = f.has("rotationAxisY") ? parseNumber(f.get("rotationAxisY").getAsString()) / 127 : 0;
                    double az = f.has("rotationAxisZ") ? parseNumber(f.get("rotationAxisZ").getAsString()) / 127 : 0;
                    i.add("pivot", vec(new double[] {CENTRE[0] + pos[0], CENTRE[1] + pos[1], CENTRE[2] + pos[2]}));
                    if (f.has("posX")) {
                        i.add("pivot", vec(new double[] {parseNumber(f.get("pivotX").getAsString()) - base[0],
                            parseNumber(f.get("pivotY").getAsString()) - base[1],
                            parseNumber(f.get("pivotZ").getAsString()) - base[2]}));
                    }
                    i.add("axis", vec(new double[] {ax, ay, az}));
                    // The captured speed is the value at visual creation (zero for a block entity not yet running), so
                    // speed-capable is decided by the instance's speed field: its speed is supplied at runtime.
                    boolean capable = f.has("rotationalSpeed");
                    i.addProperty("speed_driven", capable);
                    if (capable) {
                        counts.merge("instances_speed_driven", 1, Integer::sum);
                        i.addProperty("speed_at_capture", speed);
                        i.addProperty("offset", f.has("rotationOffset") ? parseNumber(f.get("rotationOffset").getAsString()) : 0);
                    } else {
                        counts.merge("instances_static", 1, Integer::sum);
                    }
                    insts.add(i);
                }
                ref.add("instances", insts);
                instancers.add(ref);
            }
            entry.add("instancers", instancers);
            out.add(e.getKey(), entry);
        }
        return out;
    }

    /** Model ids that have a model JSON in any jar of {@code modsDir} (namespace:path, resolved as assets/ns/models/path.json). */
    public static Predicate<String> modelIndex(Path modsDir) throws IOException {
        Set<String> entries = new TreeSet<>();
        try (Stream<Path> s = Files.list(modsDir)) {
            for (Path jar : s.filter(p -> p.toString().endsWith(".jar")).toList()) {
                try (ZipFile z = new ZipFile(jar.toFile())) {
                    z.stream().filter(e -> e.getName().startsWith("assets/") && e.getName().contains("/models/")
                            && e.getName().endsWith(".json")).forEach(e -> entries.add(e.getName()));
                }
            }
        }
        return id -> {
            int colon = id.indexOf(':');
            return entries.contains("assets/" + id.substring(0, colon) + "/models/" + id.substring(colon + 1) + ".json");
        };
    }

    private static double[] doubles(JsonArray a) {
        double[] out = new double[a.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = a.get(i).getAsDouble();
        }
        return out;
    }

    private static JsonArray vec(double[] v) {
        JsonArray a = new JsonArray();
        for (double x : v) {
            a.add(Math.round(x * 1e9) / 1e9);
        }
        return a;
    }

    /** The handoff table for every mod directory of a catalog (each mod's {@code flywheel_links.json}). */
    public static JsonObject buildAll(Path catalog, Predicate<String> exists, Map<String, Integer> counts) throws IOException {
        JsonObject all = new JsonObject();
        try (Stream<Path> s = Files.list(catalog)) {
            for (Path mod : s.filter(Files::isDirectory).sorted().toList()) {
                Path f = mod.resolve("flywheel_links.json");
                if (!Files.isRegularFile(f)) {
                    continue;
                }
                JsonObject links = JsonParser.parseString(Files.readString(f, StandardCharsets.UTF_8)).getAsJsonObject();
                for (Map.Entry<String, JsonElement> e : build(links, exists, counts).entrySet()) {
                    all.add(e.getKey(), e.getValue());
                }
            }
        }
        return all;
    }

    /** Builds {@code flywheel_handoff.json} for every mod directory of a catalog and prints the coverage. */
    public static void main(String[] args) throws Exception {
        if (args.length != 3) {
            System.err.println("usage: FlywheelHandoff <catalogDir> <modsDir> <outFile>");
            System.exit(2);
        }
        Predicate<String> exists = modelIndex(Path.of(args[1]));
        Map<String, Integer> counts = new TreeMap<>();
        JsonObject all = buildAll(Path.of(args[0]), exists, counts);
        Files.writeString(Path.of(args[2]), new GsonBuilder().setPrettyPrinting().create().toJson(all) + "\n",
                StandardCharsets.UTF_8);
        System.out.println("block entities: " + all.size());
        System.out.println(counts);
    }
}
