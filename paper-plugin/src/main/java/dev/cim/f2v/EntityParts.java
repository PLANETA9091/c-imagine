package dev.cim.f2v;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Rigid entity parts from a captured {@code entities.json}, structure first. A ModelPart's cubes are axis-aligned in
 * part space. The captured quads are in entity space after the part's cumulative transform (vanilla
 * {@code ModelPart.translateAndRotate}: translation (x, y, z) / 16, then Rz, Ry, Rx, chained from the root). Inverting
 * that transform gives the part-space quads, converted through {@link DrawPack} with the part's transform as its pose.
 *
 * <p>Texture: the entity texture is a whole PNG, so its normalized UV maps to element UV as {@code uv * 16}, referenced
 * as {@code c-imagine:item/_rig/<ns>/<entity>} (the texture EntityRigPack references). Only R (rigid) quads are
 * converted; S, P and D quads are counted. Verified on the Ecologics squirrel: all 156 rigid quads are axis-aligned in
 * part space under this convention (the same result is what the pose check in {@link DrawPack} reproduces).
 */
public final class EntityParts {

    /** Texture reference root, as EntityRigPack writes its entity textures. */
    static final String TEXTURE_ROOT = "c-imagine:item/_rig/";

    private EntityParts() {
    }

    /** Rotation matrix about an axis (0 = x, 1 = y, 2 = z) by an angle in radians. */
    static double[][] rot(int axis, double a) {
        double c = Math.cos(a);
        double s = Math.sin(a);
        switch (axis) {
            case 0:
                return new double[][] {{1, 0, 0}, {0, c, -s}, {0, s, c}};
            case 1:
                return new double[][] {{c, 0, s}, {0, 1, 0}, {-s, 0, c}};
            default:
                return new double[][] {{c, -s, 0}, {s, c, 0}, {0, 0, 1}};
        }
    }

    /** The rotation of one ModelPart: Rz * Ry * Rx for pose (xRot, yRot, zRot). */
    static double[][] localRot(double xRot, double yRot, double zRot) {
        return DisplayTransform.mul(DisplayTransform.mul(rot(2, zRot), rot(1, yRot)), rot(0, xRot));
    }

    /** A cumulative transform: rotation and translation in block units, entity space. */
    record Cum(double[][] rotation, double[] translation) {
    }

    /** Cumulative transforms of a hierarchy, memoised per path. */
    static final class Chain {
        private final Map<String, JsonObject> byPath = new HashMap<>();
        private final Map<String, Cum> memo = new HashMap<>();

        Chain(JsonArray hierarchy) {
            for (JsonElement e : hierarchy) {
                JsonObject h = e.getAsJsonObject();
                byPath.put(h.get("path").getAsString(), h);
            }
        }

        boolean has(String path) {
            return byPath.containsKey(path);
        }

        Cum of(String path) {
            Cum c = memo.get(path);
            if (c != null) {
                return c;
            }
            JsonArray a = byPath.get(path).getAsJsonArray("pose");
            double[][] r = localRot(a.get(3).getAsDouble(), a.get(4).getAsDouble(), a.get(5).getAsDouble());
            double[] t = {a.get(0).getAsDouble() / 16, a.get(1).getAsDouble() / 16, a.get(2).getAsDouble() / 16};
            int slash = path.lastIndexOf('/');
            if (slash > 0 && byPath.containsKey(path.substring(0, slash))) {
                Cum parent = of(path.substring(0, slash));
                double[] pt = DisplayTransform.mv(parent.rotation(), t);
                t = new double[] {pt[0] + parent.translation()[0], pt[1] + parent.translation()[1],
                    pt[2] + parent.translation()[2]};
                r = DisplayTransform.mul(parent.rotation(), r);
            }
            c = new Cum(r, t);
            memo.put(path, c);
            return c;
        }
    }

    /** The part's draws in part space, per hierarchy path, with the part's cumulative transform as the pose. */
    public static Map<String, List<DrawPack.Draw>> partDraws(JsonObject entity, String textureRef) {
        Chain chain = new Chain(entity.getAsJsonArray("hierarchy"));
        Map<String, List<DrawPack.Draw>> out = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> pe : entity.getAsJsonObject("parts").entrySet()) {
            String path = pe.getKey().replace(":", "");
            if (!chain.has(path)) {
                continue;
            }
            Cum cum = chain.of(path);
            double[][] r = cum.rotation();
            double[] t = cum.translation();
            float[] pose = new float[16];
            for (int row = 0; row < 3; row++) {
                for (int col = 0; col < 3; col++) {
                    pose[col * 4 + row] = (float) r[row][col];
                }
                pose[12 + row] = (float) t[row];
            }
            pose[15] = 1;
            double[][] rt = {{r[0][0], r[1][0], r[2][0]}, {r[0][1], r[1][1], r[2][1]}, {r[0][2], r[1][2], r[2][2]}};
            List<DrawPack.Draw> draws = new ArrayList<>();
            for (JsonElement ge : pe.getValue().getAsJsonObject().getAsJsonArray("quads")) {
                for (JsonElement qe : ge.getAsJsonObject().getAsJsonArray("quads")) {
                    JsonObject q = qe.getAsJsonObject();
                    if (!"R".equals(q.get("c").getAsString())) {
                        continue;
                    }
                    double[][] pos = new double[4][3];
                    double[][] uv = new double[4][2];
                    JsonArray v = q.getAsJsonArray("v");
                    for (int i = 0; i < 4; i++) {
                        JsonArray vi = v.get(i).getAsJsonArray();
                        double[] x = {vi.get(0).getAsDouble() - t[0], vi.get(1).getAsDouble() - t[1],
                            vi.get(2).getAsDouble() - t[2]};
                        pos[i] = DisplayTransform.mv(rt, x);
                        uv[i][0] = vi.get(3).getAsDouble();
                        uv[i][1] = vi.get(4).getAsDouble();
                    }
                    draws.add(new DrawPack.Draw(textureRef, new double[] {0, 0, 1, 1}, pose, pos, uv));
                }
            }
            out.put(path, draws);
        }
        return out;
    }

    /** The texture reference of an entity id ({@code ns:entity}). */
    public static String textureRef(String entityId) {
        int colon = entityId.indexOf(':');
        return TEXTURE_ROOT + entityId.substring(0, colon) + "/" + entityId.substring(colon + 1);
    }

    /** Converts every single-texture entity of {@code entities.json} and writes the part models under {@code outDir}. */
    public static void main(String[] args) throws Exception {
        if (args.length != 2) {
            System.err.println("usage: EntityParts <entities.json> <outDir>");
            System.exit(2);
        }
        JsonObject all = JsonParser.parseString(Files.readString(Path.of(args[0]), StandardCharsets.UTF_8)).getAsJsonObject();
        Path out = Path.of(args[1]);
        var gson = new GsonBuilder().setPrettyPrinting().create();
        int parts = 0, rQuads = 0, converted = 0, otherQuads = 0, reexp = 0, reexpFail = 0, tFail = 0;
        Map<String, Integer> outcomes = new java.util.TreeMap<>();
        StringBuilder tsv = new StringBuilder("entity\tpart\tr_quads\tconverted\treexpanded\treexpand_fail\ttransform_fail\n");
        for (Map.Entry<String, JsonElement> ee : all.entrySet()) {
            String id = ee.getKey();
            JsonObject entity = ee.getValue().getAsJsonObject();
            if (!entity.has("hierarchy") || !entity.has("parts")) {
                continue;
            }
            for (JsonElement pe : entity.getAsJsonObject("parts").entrySet().stream().map(Map.Entry::getValue).toList()) {
                for (JsonElement ge : pe.getAsJsonObject().getAsJsonArray("quads")) {
                    for (JsonElement qe : ge.getAsJsonObject().getAsJsonArray("quads")) {
                        if (!"R".equals(qe.getAsJsonObject().get("c").getAsString())) {
                            otherQuads++;
                        }
                    }
                }
            }
            if (entity.getAsJsonArray("render_groups").size() != 1) {
                System.out.println("skip " + id + ": not a single texture");
                continue;
            }
            String ns = id.substring(0, id.indexOf(':'));
            String name = id.substring(id.indexOf(':') + 1);
            Map<String, List<DrawPack.Draw>> per = partDraws(entity, textureRef(id));
            for (Map.Entry<String, List<DrawPack.Draw>> pe : per.entrySet()) {
                parts++;
                DrawPack.Result r = DrawPack.convert(id + ":" + pe.getKey(), pe.getValue(), 0);
                int rq = pe.getValue().size();
                rQuads += rq;
                converted += r.converted();
                reexp += r.reexpanded();
                reexpFail += r.reexpandFailed();
                tFail += r.transformFailed();
                for (Map.Entry<CatalogPack.Outcome, Integer> oc : r.byOutcome().entrySet()) {
                    outcomes.merge(oc.getKey().name(), oc.getValue(), Integer::sum);
                }
                String partName = pe.getKey().replace("model.", "").replace('/', '_');
                if (!r.groups().isEmpty() && r.groups().get(0).model() != null) {
                    Path model = out.resolve("assets/c-imagine/models/_rigcap/" + ns + "/" + name + "/" + partName + ".json");
                    Path item = out.resolve("assets/c-imagine/items/_rigcap/" + ns + "/" + name + "/" + partName + ".json");
                    Files.createDirectories(model.getParent());
                    Files.createDirectories(item.getParent());
                    Files.writeString(model, gson.toJson(r.groups().get(0).model()) + "\n", StandardCharsets.UTF_8);
                    Files.writeString(item, CatalogPack.itemDefinition("c-imagine:_rigcap/" + ns + "/" + name + "/" + partName),
                            StandardCharsets.UTF_8);
                }
                tsv.append(id).append('\t').append(pe.getKey()).append('\t').append(rq).append('\t')
                        .append(r.converted()).append('\t').append(r.reexpanded()).append('\t')
                        .append(r.reexpandFailed()).append('\t').append(r.transformFailed()).append('\n');
            }
        }
        Files.createDirectories(out);
        Files.writeString(out.resolve("conversion-entities.tsv"), tsv.toString(), StandardCharsets.UTF_8);
        System.out.println("parts: " + parts + "; rigid (R) quads: " + rQuads + "; converted: " + converted + " ("
                + (rQuads == 0 ? "n/a" : String.format("%.1f%%", 100.0 * converted / rQuads)) + ")");
        System.out.println("non-R quads (S/P/D, not converted): " + otherQuads);
        System.out.println("R quad outcomes: " + outcomes);
        System.out.println("element re-expansion failures: " + reexpFail + " of " + reexp + "; transform failures: " + tFail);
    }
}
