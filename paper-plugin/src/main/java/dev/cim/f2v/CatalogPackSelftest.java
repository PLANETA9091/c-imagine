package dev.cim.f2v;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.cim.f2v.CatalogPack.SpriteIndex;

import java.io.StringReader;
import java.util.List;

/**
 * Selftest for {@link CatalogPack}: the naming, the single face-corner convention, each conversion outcome on
 * fixtures with known answers, the sprite index (DOM and streaming readers agree), and the independent re-expansion
 * check, with a negative control. Pure: runs without a server or a client.
 */
public final class CatalogPackSelftest {

    private CatalogPackSelftest() {
    }

    private static int bad;
    private static int checks;

    private static void check(boolean ok, String what) {
        checks++;
        if (!ok) {
            bad++;
            System.out.println("FAIL: " + what);
        }
    }

    /** Fixture blocks.json: three full 16x16 sprites, and a half-width sub-rect of the first. */
    static final String BLOCKS = """
            {"test:block_a":{"states":[{"quads":[
              {"sprite":"test:block/a","uv":[0.25,0.5,0.2578125,0.5078125]},
              {"sprite":"test:block/a","uv":[0.25,0.5,0.2539062,0.5078125]}]}]},
             "test:block_b":{"states":[{"quads":[
              {"sprite":"test:block/b","uv":[0.75,0.5,0.7578125,0.5078125]}]}]},
             "test:block_c":{"states":[{"quads":[
              {"sprite":"test:block/c","uv":[0.0,0.0,0.0078125,0.0078125]}]}]}}
            """;

    public static void main(String[] args) throws Exception {
        names();
        corner();
        index();
        outcomes();
        reexpansion();
        System.out.println(bad == 0
                ? "CatalogPackSelftest: ALL PASS (" + checks + " checks)"
                : "CatalogPackSelftest: " + bad + " of " + checks + " FAILED");
        System.exit(bad == 0 ? 0 : 1);
    }

    static void names() {
        check("c-imagine:_ber/create/cuckoo_clock".equals(CatalogPack.modelId("create:cuckoo_clock")), "modelId");
        check("assets/c-imagine/models/_ber/create/cuckoo_clock.json".equals(CatalogPack.modelPath("create:cuckoo_clock")),
                "modelPath");
        check("assets/c-imagine/items/_ber/create/cuckoo_clock.json".equals(CatalogPack.itemPath("create:cuckoo_clock")),
                "itemPath");
        String def = CatalogPack.itemDefinition("c-imagine:_ber/create/cuckoo_clock");
        check(def.contains("\"minecraft:model\"") && def.contains("c-imagine:_ber/create/cuckoo_clock"), "item definition");
    }

    /** The corner table is the one definition: K order, and C[(k + r) mod 4]. */
    static void corner() {
        double[][] expect = {{0, 1}, {0, 2}, {2, 2}, {2, 1}};
        // u1=0, v1=1, u2=2, v2=2 (quarter turns 0)
        for (int k = 0; k < 4; k++) {
            double[] t = CatalogPack.corner(0, 1, 2, 2, 0, k);
            check(t[0] == expect[k][0] && t[1] == expect[k][1], "corner table k=" + k);
        }
        double[] r1 = CatalogPack.corner(0, 1, 2, 2, 1, 0);
        check(r1[0] == 0 && r1[1] == 2, "quarter turn shifts the corner list");
    }

    static SpriteIndex index() throws Exception {
        JsonObject blocks = JsonParser.parseString(BLOCKS).getAsJsonObject();
        SpriteIndex dom = SpriteIndex.fromBlocks(blocks);
        check(dom.size() == 3, "three sprites indexed, got " + dom.size());
        double[] a = dom.origin("test:block/a");
        check(a != null && a[0] == 0.25 && a[1] == 0.5, "origin is the minimum corner of the sprite's quads");
        SpriteIndex.Builder sb = SpriteIndex.readBlocks(new StringReader(BLOCKS), new SpriteIndex.Builder());
        SpriteIndex str = sb.build();
        check(str.size() == dom.size() && str.origin("test:block/b")[0] == dom.origin("test:block/b")[0],
                "streaming reader agrees with the DOM reader");
        CatalogPack.Resolved exact = dom.resolve(0.25, 0.5, 0.2578125, 0.5078125);
        check(exact != null && exact.name().equals("test:block/a") && exact.exactBox(), "exact UV box resolves");
        CatalogPack.Resolved sub = dom.resolve(0.2519531, 0.5, 0.2539062, 0.5078125);
        check(sub != null && sub.name().equals("test:block/a") && !sub.exactBox(), "sub-rect resolves by origin");
        check(dom.resolve(0.9, 0.9, 0.91, 0.91) == null, "no sprite contains a far UV");
        return dom;
    }

    static double[][] rect(double[] x, double[] y, double z) {
        double[][] p = new double[4][3];
        for (int i = 0; i < 4; i++) {
            p[i][0] = x[i];
            p[i][1] = y[i];
            p[i][2] = z;
        }
        return p;
    }

    static double[][] uvs(double... flat) {
        double[][] t = new double[4][2];
        for (int i = 0; i < 4; i++) {
            t[i][0] = flat[2 * i];
            t[i][1] = flat[2 * i + 1];
        }
        return t;
    }

    /** The reference quad: a plane z = 0.5, x in [0.25, 0.75], y in [0, 1], uv the sprite a rectangle. */
    static final double[] X = {0.25, 0.75, 0.75, 0.25};
    static final double[] Y = {0, 0, 1, 1};
    static final double[] UV_A = {0.25, 0.5078125, 0.2578125, 0.5078125, 0.2578125, 0.5, 0.25, 0.5};

    static void outcomes() throws Exception {
        SpriteIndex idx = index();
        String blocks = "minecraft:textures/atlas/blocks.png";
        CatalogPack.Converted ok = CatalogPack.convertQuad(rect(X, Y, 0.5), uvs(UV_A), blocks, idx);
        check(ok.outcome() == CatalogPack.Outcome.EXACT, "reference quad is EXACT, got " + ok.outcome());
        CatalogPack.Element el = ok.element();
        check(el != null && el.axis() == 2, "plane axis is z");
        check(el.from()[0] == 4 && el.from()[1] == 0 && el.from()[2] == 8, "from in model units");
        check(el.to()[0] == 12 && el.to()[1] == 16 && el.to()[2] == 8, "to in model units (zero thickness on z)");
        check(el.rotation() == 0 && el.sprite().equals("test:block/a"), "rotation 0 and the sprite");
        double[] uvArr = el.uv();
        check(Math.min(uvArr[0], uvArr[2]) == 0 && Math.max(uvArr[0], uvArr[2]) == 16
                && Math.min(uvArr[1], uvArr[3]) == 0 && Math.max(uvArr[1], uvArr[3]) == 16,
                "face uv spans the sprite's 16 texels");

        // Mirrored and transposed UV are the same rectangle, still EXACT (dihedral variants)
        double[] mirrored = {0.2578125, 0.5078125, 0.25, 0.5078125, 0.25, 0.5, 0.2578125, 0.5};
        check(CatalogPack.convertQuad(rect(X, Y, 0.5), uvs(mirrored), blocks, idx).outcome()
                == CatalogPack.Outcome.EXACT, "mirrored uv is EXACT");
        double[] transposed = {0.25, 0.5, 0.25, 0.5078125, 0.2578125, 0.5078125, 0.2578125, 0.5};
        check(CatalogPack.convertQuad(rect(X, Y, 0.5), uvs(transposed), blocks, idx).outcome()
                == CatalogPack.Outcome.EXACT, "transposed uv is EXACT");

        // Outcome classes with known answers
        double[] tilt = {0, 1, 1, 0};
        double[][] tilted = new double[4][3];
        double[] tz = {0, 0.5, 0.5, 0};
        for (int i = 0; i < 4; i++) {
            tilted[i][0] = tilt[i];
            tilted[i][1] = Y[i];
            tilted[i][2] = tz[i];
        }
        check(CatalogPack.convertQuad(tilted, uvs(UV_A), blocks, idx).outcome() == CatalogPack.Outcome.ROTATED,
                "tilted quad is ROTATED");
        // A rectangle rotated 30 degrees inside the plane x = 0.5 (edges not along y or z)
        double cs = Math.cos(Math.PI / 6), sn = Math.sin(Math.PI / 6);
        double[][] inPlane = new double[4][3];
        double[][] corners2 = {{-0.25, -0.1}, {0.25, -0.1}, {0.25, 0.1}, {-0.25, 0.1}};
        for (int i = 0; i < 4; i++) {
            inPlane[i][0] = 0.5;
            inPlane[i][1] = 0.5 + corners2[i][0] * cs - corners2[i][1] * sn;
            inPlane[i][2] = 0.5 + corners2[i][0] * sn + corners2[i][1] * cs;
        }
        check(CatalogPack.convertQuad(inPlane, uvs(UV_A), blocks, idx).outcome()
                == CatalogPack.Outcome.IN_PLANE_ROTATED, "rectangle rotated inside its axis plane is IN_PLANE_ROTATED");
        double[] tx = {0, 1, 0.8, 0.2};
        double[] ty = {0, 0, 1, 1};
        check(CatalogPack.convertQuad(rect(tx, ty, 0.5), uvs(UV_A), blocks, idx).outcome()
                == CatalogPack.Outcome.NOT_RECTANGLE, "trapezoid is NOT_RECTANGLE");
        double[] skew = {0.25, 0.5, 0.2578125, 0.5, 0.2578125, 0.5078125, 0.2539062, 0.5078125};
        check(CatalogPack.convertQuad(rect(X, Y, 0.5), uvs(skew), blocks, idx).outcome()
                == CatalogPack.Outcome.UV_NOT_AFFINE, "uv with a midpoint corner is UV_NOT_AFFINE");
        check(CatalogPack.convertQuad(rect(X, Y, 0.5), uvs(UV_A), "minecraft:textures/atlas/signs.png", idx).outcome()
                == CatalogPack.Outcome.NON_BLOCK_ATLAS, "signs atlas is NON_BLOCK_ATLAS");
        double[] far = {0.9, 0.9, 0.91, 0.9, 0.91, 0.91, 0.9, 0.91};
        check(CatalogPack.convertQuad(rect(X, Y, 0.5), uvs(far), blocks, idx).outcome()
                == CatalogPack.Outcome.NO_SPRITE, "far uv is NO_SPRITE");
        double[] bigX = {0.25, 3.0, 3.0, 0.25};
        check(CatalogPack.convertQuad(rect(bigX, Y, 0.5), uvs(UV_A), blocks, idx).outcome()
                == CatalogPack.Outcome.OUT_OF_RANGE, "x beyond 2 blocks is OUT_OF_RANGE");
        double[] same = {0.5, 0.5, 0.5, 0.5};
        check(CatalogPack.convertQuad(rect(same, same, 0.5), uvs(UV_A), blocks, idx).outcome()
                == CatalogPack.Outcome.DEGENERATE, "zero-area quad is DEGENERATE");
        double[] wide = {0.25, 0.5, 0.2578125 + 0.0019531, 0.5, 0.2578125 + 0.0019531, 0.5078125, 0.25, 0.5078125};
        CatalogPack.Converted spill = CatalogPack.convertQuad(rect(X, Y, 0.5), uvs(wide), blocks, idx);
        check(spill.outcome() == CatalogPack.Outcome.UV_OUTSIDE_SPRITE && spill.element() != null,
                "uv beyond the sprite converts with UV_OUTSIDE_SPRITE, got " + spill.outcome());
    }

    /** The independent check: expansion from JSON reproduces the captured quad; a rotated JSON does not. */
    static void reexpansion() throws Exception {
        SpriteIndex idx = index();
        String blocks = "minecraft:textures/atlas/blocks.png";
        double[][] pos = rect(X, Y, 0.5);
        double[][] uv = uvs(UV_A);
        CatalogPack.Converted c = CatalogPack.convertQuad(pos, uv, blocks, idx);
        CatalogPack.Source src = new CatalogPack.Source(pos, uv, blocks);
        JsonObject model = CatalogPack.model(List.of(c.element()));
        JsonObject element = model.getAsJsonArray("elements").get(0).getAsJsonObject();
        check(CatalogPack.reexpands(element, src, c.resolved()), "re-expansion reproduces the reference quad");
        check(model.getAsJsonObject("textures").get("s0").getAsString().equals("test:block/a"),
                "texture key maps to the sprite name");

        // Negative control: the same element with face rotation 90 must not reproduce the quad
        JsonObject bad = element.deepCopy();
        for (String f : CatalogPack.faceNames(bad)) {
            bad.getAsJsonObject("faces").getAsJsonObject(f).addProperty("rotation", 90);
        }
        check(!CatalogPack.reexpands(bad, src, c.resolved()), "negative control: rotated faces fail the check");

        // Negative control: shifted element must not reproduce the quad
        JsonObject moved = element.deepCopy();
        JsonArray to = moved.getAsJsonArray("to");
        to.set(0, new com.google.gson.JsonPrimitive(13.0));
        check(!CatalogPack.reexpands(moved, src, c.resolved()), "negative control: moved element fails the check");

        // Whole block entity path: a block entity with the reference quad plus one rotated quad is partial
        JsonObject entry = new JsonObject();
        JsonArray groups = new JsonArray();
        JsonObject g = new JsonObject();
        g.addProperty("texture", blocks);
        JsonArray quads = new JsonArray();
        quads.add(quadJson("S", pos, uv));
        double[][] tilted = new double[4][3];
        for (int i = 0; i < 4; i++) {
            tilted[i][0] = pos[i][0];
            tilted[i][1] = pos[i][1] + 0.1 * pos[i][0];
            tilted[i][2] = pos[i][2] + 0.1 * pos[i][1];
        }
        quads.add(quadJson("S", tilted, uv));
        quads.add(quadJson("R", pos, uv));
        g.add("quads", quads);
        groups.add(g);
        entry.add("groups", groups);
        CatalogPack.BlockEntityModel bem = CatalogPack.blockEntity("test:entity", entry, idx);
        check(bem.counts().total == 2, "only S quads count, got " + bem.counts().total);
        check(bem.counts().converted() == 1 && bem.partial(), "one converted, one rotated: partial");
        check(bem.model() != null && bem.model().getAsJsonArray("elements").size() == 1, "one element in the model");
        check("c-imagine:_ber/test/entity".equals(bem.modelId()), "model id of the block entity");
    }

    static JsonObject quadJson(String cls, double[][] pos, double[][] uv) {
        JsonObject q = new JsonObject();
        q.addProperty("c", cls);
        JsonArray v = new JsonArray();
        for (int i = 0; i < 4; i++) {
            JsonArray vi = new JsonArray();
            vi.add(pos[i][0]);
            vi.add(pos[i][1]);
            vi.add(pos[i][2]);
            vi.add(uv[i][0]);
            vi.add(uv[i][1]);
            v.add(vi);
        }
        q.add("v", v);
        return q;
    }
}
