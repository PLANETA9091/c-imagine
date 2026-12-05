package dev.cim.spin;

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
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Pack-build step for the spin runtime (spin runtime). Data-driven: nothing here names a mod or a part.
 *
 * Inputs, all configured by system property so the pack is unchanged when none is set:
 * <ul>
 *   <li>{@code cim.spin.catalog}: the capture catalog's block_entities.json (captured quads per block entity).</li>
 *   <li>{@code cim.spin.instances}: the instance data CSV (model, rotation axis, pivot, speed, offset), one row per
 *       rotating Flywheel model.</li>
 *   <li>{@code cim.spin.rpm}: the integer RPM range to generate, {@code min:max} (default {@code -256:256}).</li>
 *   <li>{@code cim.spin.maxBytes}: size cap for the generated spin files (default 1 MiB); a part above it is refused.</li>
 * </ul>
 * A part converts when a captured block entity's quads partition into closed boxes AND the instance row's mod model
 * (its JSON, read from the mods' jars) has exactly the same boxes. That equality is the evidence that the captured
 * geometry is the rotating model, not the casing around it. Everything else is listed as refused with the reason.
 */
public final class SpinPackBuild {

    /** The parts file written beside the pack: one namespace/path per line. Read at startup. */
    public static final String PARTS_FILE = "spin-parts.txt";

    /** Result: the generated parts, file count and bytes, and the converted/refused notes. */
    public record Result(List<String> parts, int files, long bytes, List<String> notes) {
        static final Result NONE = new Result(List.of(), 0, 0, List.of());
    }

    private SpinPackBuild() {
    }

    /** Runs the step with the configuration from system properties; a no-op when no catalog is configured. */
    public static Result fromProperties(Path modsDir, Path outDir, Map<String, byte[]> entries) throws IOException {
        // General path: the item definitions for the handoff table's speed-driven models (gated by cim.spin.handoff).
        String handoffProp = System.getProperty("cim.spin.handoff", "");
        int chainFiles = 0;
        if (!handoffProp.isBlank()) {
            Path handoff = Path.of(handoffProp);
            java.util.Set<String> models = new java.util.TreeSet<>();
            for (java.util.List<HandoffTable.Instance> list : HandoffTable.read(handoff, new HandoffTable.Counts()).values()) {
                for (HandoffTable.Instance in : list) {
                    if (in.speedDriven()) {
                        models.add(in.model());
                    }
                }
            }
            Map<String, byte[]> chain = chainFiles(models, id -> {
                try {
                    return findModelJson(modsDir, id);
                } catch (IOException e) {
                    return null;
                }
            });
            entries.putAll(chain);
            chainFiles = chain.size();
        }
        String catalog = System.getProperty("cim.spin.catalog", "");
        String instances = System.getProperty("cim.spin.instances", "");
        if (catalog.isBlank() || instances.isBlank()) {
            Files.writeString(outDir.resolve(PARTS_FILE), "", StandardCharsets.UTF_8);
            return chainFiles == 0 ? Result.NONE : new Result(List.of(), chainFiles, 0, List.of("chain items: " + chainFiles));
        }
        int[] range = parseRange(System.getProperty("cim.spin.rpm", "-256:256"));
        long cap = Long.parseLong(System.getProperty("cim.spin.maxBytes", "1048576"));
        Result r = build(modsDir, Path.of(catalog), Path.of(instances), range[0], range[1], cap, entries);
        Files.writeString(outDir.resolve(PARTS_FILE), String.join("\n", r.parts()) + "\n", StandardCharsets.UTF_8);
        Files.writeString(outDir.resolve("spin-report.txt"), String.join("\n", r.notes()) + "\n", StandardCharsets.UTF_8);
        return r;
    }

    /**
     * The pack files for the general path's models: an item definition per model at
     * {@code assets/c-imagine/items/_chain/<ns>/<path>.json} that uses the mod's model, and the model JSON itself at
     * {@code assets/<ns>/models/<path>.json} when {@code modelJson} finds it (a model it does not find gets no file and
     * the item definition is still written, so the report can show it). Textures are not copied.
     */
    public static Map<String, byte[]> chainFiles(java.util.Collection<String> modelIds,
            java.util.function.Function<String, byte[]> modelJson) {
        TreeMap<String, byte[]> out = new TreeMap<>();
        for (String id : modelIds) {
            int colon = id.indexOf(':');
            if (colon <= 0 || colon == id.length() - 1) {
                throw new IllegalArgumentException("model id needs a namespace: " + id);
            }
            String ns = id.substring(0, colon);
            String path = id.substring(colon + 1);
            String item = "{\n  \"model\": {\"type\": \"minecraft:model\", \"model\": \"" + id + "\"}\n}\n";
            out.put("assets/" + SpinPack.NAMESPACE + "/items/_chain/" + ns + "/" + path + ".json",
                    item.getBytes(StandardCharsets.UTF_8));
            byte[] json = modelJson.apply(id);
            if (json != null) {
                out.put("assets/" + ns + "/models/" + path + ".json", json);
            }
        }
        return out;
    }

    static int[] parseRange(String s) {
        String[] p = s.split(":");
        int lo = Integer.parseInt(p[0].trim());
        int hi = Integer.parseInt(p[1].trim());
        if (lo > hi || lo < SpinTint.SPEED_MIN || hi > SpinTint.SPEED_MAX) {
            throw new IllegalArgumentException("cim.spin.rpm must be within " + SpinTint.SPEED_MIN + ".." + SpinTint.SPEED_MAX);
        }
        return new int[] {lo, hi};
    }

    /** The step itself: writes the spin files into {@code entries}. */
    public static Result build(Path modsDir, Path catalog, Path instances, int rpmMin, int rpmMax, long maxBytes,
            Map<String, byte[]> entries) throws IOException {
        List<String> notes = new ArrayList<>();
        List<Candidate> candidates = candidates(catalog, notes);
        List<String[]> rows = instanceRows(instances);
        List<String> parts = new ArrayList<>();
        int files = 0;
        long bytes = 0;
        for (String[] row : rows) {
            String model = row[0];
            byte[] modelJson = findModelJson(modsDir, model);
            if (modelJson == null) {
                notes.add("refused " + model + ": no model json in the mods");
                continue;
            }
            ModelElems me;
            try {
                me = modelElements(modelJson);
            } catch (IllegalArgumentException e) {
                notes.add("refused " + model + ": " + e.getMessage());
                continue;
            }
            Candidate match = null;
            for (Candidate c : candidates) {
                if (c.keys.equals(me.keys)) {
                    match = c;
                    break;
                }
            }
            if (match == null) {
                notes.add("refused " + model + ": no captured block entity has the model's " + me.boxes.size() + " boxes");
                continue;
            }
            String part = SpinManager.partOf(match.host);
            try {
                int naturalAxis = axisOf(row);
                int[] pivot = pivotOf(row);
                Map<String, byte[]> generated = SpinPack.files(part, me.boxes, me.faces, naturalAxis, pivot, rpmMin, rpmMax);
                long size = 0;
                for (byte[] b : generated.values()) {
                    size += b.length;
                }
                if (size > maxBytes) {
                    notes.add("refused " + part + ": " + size + " bytes exceeds cap " + maxBytes);
                    continue;
                }
                entries.putAll(generated);
                parts.add(part);
                files += generated.size();
                bytes += size;
                notes.add("converted " + part + " from " + model + " (" + me.boxes.size() + " element(s), natural axis "
                        + naturalAxis + ", pivot " + java.util.Arrays.toString(pivot) + ", " + generated.size()
                        + " files, " + size + " bytes)");
            } catch (IllegalArgumentException e) {
                notes.add("refused " + part + " (" + model + "): " + e.getMessage());
            }
        }
        return new Result(parts, files, bytes, notes);
    }

    /** A captured block entity whose quads partition into boxes. */
    record Candidate(String beId, String host, TreeSet<String> keys) {
    }

    static List<Candidate> candidates(Path catalog, List<String> notes) throws IOException {
        JsonObject root = JsonParser.parseString(Files.readString(catalog, StandardCharsets.UTF_8)).getAsJsonObject();
        List<Candidate> out = new ArrayList<>();
        for (Map.Entry<String, JsonElement> e : root.entrySet()) {
            JsonObject be = e.getValue().getAsJsonObject();
            if (!be.has("host_block") || !be.has("groups")) {
                continue;
            }
            List<double[][]> quads = new ArrayList<>();
            for (JsonElement g : be.getAsJsonArray("groups")) {
                for (JsonElement q : g.getAsJsonObject().getAsJsonArray("quads")) {
                    quads.add(corners(q.getAsJsonObject().getAsJsonArray("v")));
                }
            }
            if (quads.isEmpty()) {
                continue;
            }
            SpinPack.Partition p;
            try {
                p = SpinPack.partition(quads);
            } catch (IllegalArgumentException ex) {
                notes.add("refused " + e.getKey() + ": " + ex.getMessage());
                continue;
            }
            if (p.refusal() != null) {
                notes.add("not boxes " + e.getKey() + ": " + p.refusal());
                continue;
            }
            TreeSet<String> keys = new TreeSet<>();
            for (SpinPack.Box b : p.boxes()) {
                keys.add(b.key());
            }
            out.add(new Candidate(e.getKey(), be.get("host_block").getAsString(), keys));
        }
        return out;
    }

    private static double[][] corners(JsonArray vs) {
        double[][] q = new double[4][3];
        for (int i = 0; i < 4; i++) {
            for (int k = 0; k < 3; k++) {
                q[i][k] = vs.get(i).getAsJsonArray().get(k).getAsDouble();
            }
        }
        return q;
    }

    /** The instance rows (header skipped): model, axis x,y,z, pivot x,y,z, rot xyzw, speed, offset. */
    static List<String[]> instanceRows(Path csv) throws IOException {
        List<String[]> out = new ArrayList<>();
        for (String line : Files.readAllLines(csv, StandardCharsets.UTF_8)) {
            String[] p = line.trim().split(",");
            if (p.length >= 7 && p[0].contains(":")) {
                out.add(p);
            }
        }
        return out;
    }

    /** The boxes of a model JSON (1/16 units), their per-face textures, and their sorted box keys. */
    record ModelElems(List<SpinPack.Box> boxes, List<String[]> faces, TreeSet<String> keys) {
    }

    static ModelElems modelElements(byte[] json) {
        JsonObject model = JsonParser.parseString(new String(json, StandardCharsets.UTF_8)).getAsJsonObject();
        if (!model.has("elements")) {
            throw new IllegalArgumentException("model has no elements");
        }
        JsonObject textures = model.has("textures") ? model.getAsJsonObject("textures") : new JsonObject();
        List<SpinPack.Box> boxes = new ArrayList<>();
        List<String[]> faces = new ArrayList<>();
        TreeSet<String> keys = new TreeSet<>();
        for (JsonElement el : model.getAsJsonArray("elements")) {
            JsonObject e = el.getAsJsonObject();
            if (e.has("rotation")) {
                throw new IllegalArgumentException("rotated element");
            }
            int[] from = ints(e.getAsJsonArray("from"));
            int[] to = ints(e.getAsJsonArray("to"));
            SpinPack.Box box = new SpinPack.Box(from, to);
            boxes.add(box);
            keys.add(box.key());
            JsonObject fs = e.getAsJsonObject("faces");
            String[] tex = new String[6];
            for (int f = 0; f < 6; f++) {
                if (!fs.has(SpinPack.FACES[f])) {
                    throw new IllegalArgumentException("element without a " + SpinPack.FACES[f] + " face");
                }
                tex[f] = resolve(textures, fs.getAsJsonObject(SpinPack.FACES[f]).get("texture").getAsString());
            }
            faces.add(tex);
        }
        return new ModelElems(boxes, faces, keys);
    }

    private static int[] ints(JsonArray a) {
        int[] out = new int[3];
        for (int i = 0; i < 3; i++) {
            // model coordinates are 1/16 block; the boxes are kept in 1/64 block (x4), exact or refused
            double v = a.get(i).getAsDouble() * 4.0;
            if (Math.abs(v - Math.rint(v)) > 1e-6) {
                throw new IllegalArgumentException("model coordinate is not on the 1/64 block grid");
            }
            out[i] = (int) Math.rint(v);
        }
        return out;
    }

    private static String resolve(JsonObject textures, String ref) {
        String r = ref;
        for (int hops = 0; r.startsWith("#") && hops < 8; hops++) {
            if (!textures.has(r.substring(1))) {
                throw new IllegalArgumentException("unresolved texture " + ref);
            }
            r = textures.get(r.substring(1)).getAsString();
        }
        if (r.startsWith("#")) {
            throw new IllegalArgumentException("texture reference loop for " + ref);
        }
        return r;
    }

    /** The model JSON of an id "ns:path" from the first mod jar that has it, or null. */
    static byte[] findModelJson(Path modsDir, String modelId) throws IOException {
        int colon = modelId.indexOf(':');
        String entry = "assets/" + modelId.substring(0, colon) + "/models/" + modelId.substring(colon + 1) + ".json";
        List<Path> jars = new ArrayList<>();
        try (var stream = Files.list(modsDir)) {
            stream.filter(p -> p.getFileName().toString().endsWith(".jar")).sorted().forEach(jars::add);
        }
        for (Path jar : jars) {
            try (ZipFile zf = new ZipFile(jar.toFile())) {
                ZipEntry ze = zf.getEntry(entry);
                if (ze != null) {
                    return zf.getInputStream(ze).readAllBytes();
                }
            }
        }
        return null;
    }

    static int axisOf(String[] row) {
        double[] a = {Double.parseDouble(row[1]), Double.parseDouble(row[2]), Double.parseDouble(row[3])};
        for (int i = 0; i < 3; i++) {
            if (Math.abs(Math.abs(a[i]) - 1.0) < 1e-9) {
                return i;
            }
        }
        throw new IllegalArgumentException("rotation axis is not a unit axis");
    }

    /** The pivot relative to the block corner, in 1/16 block, from the fractional part of the instance pivot. */
    static int[] pivotOf(String[] row) {
        int[] out = new int[3];
        for (int i = 0; i < 3; i++) {
            double v = Double.parseDouble(row[4 + i]);
            double s = (v - Math.floor(v)) * SpinPack.UNITS_PER_BLOCK;
            if (Math.abs(s - Math.rint(s)) > 1e-3) {
                throw new IllegalArgumentException("pivot is not on the 1/64 block grid");
            }
            out[i] = (int) Math.rint(s);
        }
        return out;
    }

    /** Command-line run over real data: catalog, instances, mods directory, output directory. */
    public static void main(String[] args) throws IOException {
        if (args.length != 4) {
            System.err.println("usage: SpinPackBuild CATALOG INSTANCES_CSV MODS_DIR OUT_DIR");
            System.exit(2);
        }
        Map<String, byte[]> entries = new TreeMap<>();
        Result r = build(Path.of(args[2]), Path.of(args[0]), Path.of(args[1]), -256, 256, 1 << 20, entries);
        Path out = Path.of(args[3]);
        for (Map.Entry<String, byte[]> e : entries.entrySet()) {
            Path target = out.resolve(e.getKey());
            Files.createDirectories(target.getParent());
            Files.write(target, e.getValue());
        }
        Files.writeString(out.resolve(PARTS_FILE), String.join("\n", r.parts()) + "\n", StandardCharsets.UTF_8);
        for (String n : r.notes()) {
            System.out.println(n);
        }
        System.out.println("parts=" + r.parts() + " files=" + r.files() + " bytes=" + r.bytes());
    }
}
