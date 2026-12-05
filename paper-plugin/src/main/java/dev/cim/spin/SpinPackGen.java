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

/**
 * Offline generator for the spin pack, from the capture catalog and the instance data (spin runtime).
 *
 * Usage: SpinPackGen CATALOG_BLOCK_ENTITIES_JSON BLOCK_ENTITY_ID DISPLAY_DATA_CSV MODEL_ID OUT_DIR MODEL_JSON
 * <ul>
 *   <li>BLOCK_ENTITY_ID is the catalog key (for example create:simple_kinetic); the part is its host block.</li>
 *   <li>DISPLAY_DATA_CSV is the instance data (model,axis_x..,pivot_x..,...): the natural axis is the
 *       axis of its rotation axis vector, and the pivot relative to the block is the fractional part of the
 *       pivot position in 1/16 units (the instance origin is the block corner plus the pivot).</li>
 *   <li>MODEL_JSON is the mod's own model file (the instance's model, for example
 *       assets/create/models/block/shaft.json): its element faces give the texture of each face. The catalog holds
 *       UVs and an atlas, not sprite names, so the faces are taken from here.</li>
 * </ul>
 * Writes the files of {@link SpinPack#files} under OUT_DIR, keyed by their pack paths.
 */
public final class SpinPackGen {

    private SpinPackGen() {
    }

    public static void main(String[] args) throws IOException {
        if (args.length != 6) {
            System.err.println("usage: SpinPackGen CATALOG BE_ID DISPLAY_CSV MODEL OUT_DIR MODEL_JSON");
            System.exit(2);
        }
        String host = hostBlock(Path.of(args[0]), args[1]);
        List<double[][]> quads = quadsOf(Path.of(args[0]), args[1]);
        SpinPack.Box box = SpinPack.boxFromQuads(quads);
        String[] row = dataRow(Path.of(args[2]), args[3]);
        int naturalAxis = axisOf(row);
        int[] pivot = pivotOf(row);
        String[] faces = faceTextures(Path.of(args[5]));
        Map<String, byte[]> files = SpinPack.files(SpinManager.partOf(host), box, naturalAxis, pivot, faces,
                -256, 256);
        Path out = Path.of(args[4]);
        for (Map.Entry<String, byte[]> e : files.entrySet()) {
            Path target = out.resolve(e.getKey());
            Files.createDirectories(target.getParent());
            Files.write(target, e.getValue());
        }
        System.out.println("part " + SpinManager.partOf(host) + " box from=" + java.util.Arrays.toString(box.from())
                + " to=" + java.util.Arrays.toString(box.to()) + " natural axis=" + naturalAxis
                + " pivot=" + java.util.Arrays.toString(pivot) + " files=" + files.size());
    }

    /** Per-face texture ids (down, up, north, south, west, east) from the first element of a model JSON. */
    static String[] faceTextures(Path modelJson) throws IOException {
        JsonObject model = JsonParser.parseString(Files.readString(modelJson, StandardCharsets.UTF_8)).getAsJsonObject();
        JsonObject textures = model.has("textures") ? model.getAsJsonObject("textures") : new JsonObject();
        JsonObject faces = model.getAsJsonArray("elements").get(0).getAsJsonObject().getAsJsonObject("faces");
        String[] names = {"down", "up", "north", "south", "west", "east"};
        String[] out = new String[6];
        for (int f = 0; f < 6; f++) {
            String ref = faces.getAsJsonObject(names[f]).get("texture").getAsString();
            out[f] = resolve(textures, ref);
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

    static String hostBlock(Path catalog, String beId) throws IOException {
        return entry(catalog, beId).get("host_block").getAsString();
    }

    static List<double[][]> quadsOf(Path catalog, String beId) throws IOException {
        List<double[][]> out = new ArrayList<>();
        JsonArray groups = entry(catalog, beId).getAsJsonArray("groups");
        for (JsonElement g : groups) {
            for (JsonElement qe : g.getAsJsonObject().getAsJsonArray("quads")) {
                JsonArray vs = qe.getAsJsonObject().getAsJsonArray("v");
                double[][] q = new double[4][3];
                for (int i = 0; i < 4; i++) {
                    for (int k = 0; k < 3; k++) {
                        q[i][k] = vs.get(i).getAsJsonArray().get(k).getAsDouble();
                    }
                }
                out.add(q);
            }
        }
        return out;
    }

    private static JsonObject entry(Path catalog, String beId) throws IOException {
        JsonObject root = JsonParser.parseString(Files.readString(catalog, StandardCharsets.UTF_8)).getAsJsonObject();
        return root.getAsJsonObject(beId);
    }

    /** The first data row whose model is {@code model}. */
    static String[] dataRow(Path csv, String model) throws IOException {
        for (String line : Files.readAllLines(csv, StandardCharsets.UTF_8)) {
            String[] p = line.split(",");
            if (p.length > 0 && p[0].equals(model)) {
                return p;
            }
        }
        throw new IllegalArgumentException("no instance data row for " + model);
    }

    /** The natural axis: the index of the rotation axis component equal to 1 (columns 1..3 of the row). */
    static int axisOf(String[] row) {
        double[] a = {Double.parseDouble(row[1]), Double.parseDouble(row[2]), Double.parseDouble(row[3])};
        for (int i = 0; i < 3; i++) {
            if (Math.abs(Math.abs(a[i]) - 1.0) < 1e-9) {
                return i;
            }
        }
        throw new IllegalArgumentException("rotation axis is not a unit axis: " + row[1] + "," + row[2] + "," + row[3]);
    }

    /** The pivot in 1/16 block units from the fractional part of the instance pivot (columns 4..6). */
    static int[] pivotOf(String[] row) {
        int[] out = new int[3];
        for (int i = 0; i < 3; i++) {
            double v = Double.parseDouble(row[4 + i]);
            double frac = v - Math.floor(v);
            double s = frac * 16.0;
            if (Math.abs(s - Math.rint(s)) > 1e-6) {
                throw new IllegalArgumentException("pivot is not a 1/16 multiple on axis " + i);
            }
            out[i] = (int) Math.rint(s);
        }
        return out;
    }
}
