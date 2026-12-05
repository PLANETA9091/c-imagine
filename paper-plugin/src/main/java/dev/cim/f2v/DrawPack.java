package dev.cim.f2v;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Structure-first conversion of captured block-entity draws. Each draw is one baked-quad draw as the block-entity
 * renderer issued it: the model-space quad (the vertices the bake produced, in block units) with the sprite it samples
 * and the pose matrix at that moment. The pose is not baked into the quad, so the model-space quad is axis-aligned
 * whenever the model is, and the rotation of a spinning gear or a turned bogey lives in the display transform, not
 * in the elements. Draws that share a pose form one display group: one item model plus one display transform.
 *
 * <p>Sprite-local UV comes from the sprite rectangle the client reports with the draw ({@code u0, v0, u1, v1}), so
 * the element UV is {@code (uv - origin) / size * 16} per axis. No sprite index is inferred.
 *
 * <p>Checks, for every converted quad, against the captured data alone: (1) the element, expanded from its JSON,
 * reproduces the captured model-space positions and absolute UV; (2) the display transform applied to the expanded
 * element reproduces the captured world offset {@code M(p) - 0.5} of each corner, where M is the captured pose.
 */
public final class DrawPack {

    /** Tolerances for the checks: block units for positions, atlas UV for UV. */
    static final double POS_TOL = 1e-4;
    static final double UV_TOL = 1e-5;

    private DrawPack() {
    }

    /** One captured draw: sprite, client sprite rectangle, pose (16 floats, JOML column-major), model-space quad, UV. */
    public record Draw(String sprite, double[] rect, float[] pose, double[][] pos, double[][] uv) {
    }

    /** The sprite frame of a draw: absolute UV = origin + size * local / 16 per axis. */
    public record Frame(String sprite, double u0, double v0, double su, double sv) {
    }

    /** One draw quad: its outcome, the element when converted, and the captured data it must reproduce. */
    public record Quad(CatalogPack.Outcome outcome, CatalogPack.Element element, Draw draw) {
    }

    /** One display group: the draws that share a pose, their quads, and the transform of that pose. */
    public record Group(int index, float[] pose, DisplayTransform.Transform transform, List<Quad> quads,
                        JsonObject model) {
        /** Quads of this group that converted. */
        public int converted() {
            int n = 0;
            for (Quad q : quads) {
                if (q.outcome().converted()) {
                    n++;
                }
            }
            return n;
        }
    }

    /** Result for one block entity: groups, counts, and the check outcomes. */
    public record Result(String beId, List<Group> groups, int draws, int drawQuads, int converted,
                         Map<CatalogPack.Outcome, Integer> byOutcome, int reexpanded, int reexpandFailed,
                         int transformChecked, int transformFailed, boolean mirrored) {
    }

    // ------------------------------------------------------------------ input

    /** Parses the {@code draws} array of a block-entity entry. */
    public static List<Draw> parse(JsonArray draws) {
        List<Draw> out = new ArrayList<>();
        for (JsonElement e : draws) {
            JsonObject o = e.getAsJsonObject();
            double[] rect = doubles(o.getAsJsonArray("rect"));
            float[] pose = floats(o.getAsJsonArray("pose"));
            double[][] pos = new double[4][3];
            double[][] uv = new double[4][2];
            JsonArray v = o.getAsJsonArray("v");
            for (int i = 0; i < 4; i++) {
                JsonArray vi = v.get(i).getAsJsonArray();
                for (int k = 0; k < 3; k++) {
                    pos[i][k] = vi.get(k).getAsDouble();
                }
                uv[i][0] = vi.get(3).getAsDouble();
                uv[i][1] = vi.get(4).getAsDouble();
            }
            out.add(new Draw(o.get("sprite").getAsString(), rect, pose, pos, uv));
        }
        return out;
    }

    // ------------------------------------------------------------------ conversion

    /** The sprite frame from the client's rectangle, or null when the rectangle is empty. */
    public static Frame frameOf(Draw d) {
        double su = (d.rect()[2] - d.rect()[0]) / CatalogPack.SPRITE_TEXELS;
        double sv = (d.rect()[3] - d.rect()[1]) / CatalogPack.SPRITE_TEXELS;
        if (!(su > 0) || !(sv > 0)) {
            return null;
        }
        return new Frame(d.sprite(), d.rect()[0], d.rect()[1], su, sv);
    }

    /**
     * A draw without a client sprite rectangle (the addVertex path) takes one from the sprite index, resolved by its UV
     * box (the origin rule of {@link CatalogPack.SpriteIndex}); a draw that already has one, or that resolves to no
     * sprite, is returned unchanged.
     */
    public static Draw withSprite(Draw d, CatalogPack.SpriteIndex index) {
        if (frameOf(d) != null || index == null) {
            return d;
        }
        double umin = Double.MAX_VALUE, umax = -Double.MAX_VALUE, vmin = Double.MAX_VALUE, vmax = -Double.MAX_VALUE;
        for (double[] t : d.uv()) {
            umin = Math.min(umin, t[0]);
            umax = Math.max(umax, t[0]);
            vmin = Math.min(vmin, t[1]);
            vmax = Math.max(vmax, t[1]);
        }
        CatalogPack.Resolved r = index.resolve(umin, vmin, umax, vmax);
        if (r == null) {
            return d;
        }
        double[] rect = {r.ou() / CatalogPack.ATLAS_TEXELS, r.ov() / CatalogPack.ATLAS_TEXELS,
            (r.ou() + CatalogPack.SPRITE_TEXELS) / CatalogPack.ATLAS_TEXELS,
            (r.ov() + CatalogPack.SPRITE_TEXELS) / CatalogPack.ATLAS_TEXELS};
        return new Draw(r.name(), rect, d.pose(), d.pos(), d.uv());
    }

    /** Converts one draw quad with its frame. */
    public static Quad convertDraw(Draw d) {
        Frame f = frameOf(d);
        if (f == null) {
            return new Quad(CatalogPack.Outcome.NO_SPRITE, null, d);
        }
        CatalogPack.Plane pl = new CatalogPack.Plane();
        CatalogPack.Outcome fail = CatalogPack.planeOf(d.pos(), pl);
        if (fail != null) {
            return new Quad(fail, null, d);
        }
        double[][] local = new double[4][2];
        for (int i = 0; i < 4; i++) {
            local[i][0] = (d.uv()[i][0] - f.u0()) / f.su();
            local[i][1] = (d.uv()[i][1] - f.v0()) / f.sv();
        }
        CatalogPack.Converted c = CatalogPack.elementOf(d.pos(), pl, local, f.sprite());
        return new Quad(c.outcome(), c.element(), d);
    }

    /** Groups the draws by pose (exact float equality, in first-use order) and converts every quad. */
    public static Result convert(String beId, List<Draw> draws, int rawQuads) {
        Map<String, List<Quad>> byPose = new LinkedHashMap<>();
        Map<String, float[]> poses = new LinkedHashMap<>();
        Map<CatalogPack.Outcome, Integer> counts = new LinkedHashMap<>();
        int drawQuads = 0;
        for (Draw d : draws) {
            String key = poseKey(d.pose());
            poses.putIfAbsent(key, d.pose());
            Quad q = convertDraw(d);
            byPose.computeIfAbsent(key, k -> new ArrayList<>()).add(q);
            counts.merge(q.outcome(), 1, Integer::sum);
            drawQuads++;
        }
        List<Group> groups = new ArrayList<>();
        int converted = 0, reexp = 0, reexpFail = 0, tChecked = 0, tFail = 0;
        boolean mirrored = false;
        for (Map.Entry<String, List<Quad>> en : byPose.entrySet()) {
            float[] pose = poses.get(en.getKey());
            DisplayTransform.Transform tr = DisplayTransform.fromPose(pose);
            mirrored |= tr.mirrored();
            List<CatalogPack.Element> elements = new ArrayList<>();
            for (Quad q : en.getValue()) {
                if (q.element() != null) {
                    elements.add(q.element());
                }
            }
            JsonObject model = elements.isEmpty() ? null : CatalogPack.model(elements);
            Group g = new Group(groups.size(), pose, tr, en.getValue(), model);
            groups.add(g);
            converted += g.converted();
            // checks: element re-expansion from its JSON, and the transform against the captured pose
            if (model != null) {
                int ei = 0;
                for (Quad q : g.quads()) {
                    if (q.element() == null) {
                        continue;
                    }
                    JsonObject el = model.getAsJsonArray("elements").get(ei++).getAsJsonObject();
                    int[] r = checkElement(el, q, tr);
                    reexp += r[0];
                    reexpFail += r[1];
                    tChecked += r[2];
                    tFail += r[3];
                }
            }
        }
        return new Result(beId, groups, draws.size(), drawQuads, converted, counts, reexp, reexpFail, tChecked,
                tFail, mirrored);
    }

    /**
     * Checks one converted quad against its captured draw. Returns {reexpanded, reexpandFailed, transformChecked,
     * transformFailed} for this quad: each face is expanded from the JSON, compared with the captured model-space
     * positions and absolute UV, and then the display transform is applied to the expanded corners and compared with
     * {@code M(p) - 0.5} from the captured pose.
     */
    static int[] checkElement(JsonObject element, Quad q, DisplayTransform.Transform tr) {
        Draw d = q.draw();
        Frame f = frameOf(d);
        int[] out = new int[4];
        boolean ok = true;
        boolean tOk = true;
        for (String face : CatalogPack.faceNames(element)) {
            double[][][] ex = CatalogPack.expandLocal(element, face);
            double[][] pos = ex[0];
            double[][] local = ex[1];
            for (int i = 0; i < 4; i++) {
                boolean found = false;
                for (int k = 0; k < 4 && !found; k++) {
                    double au = f.u0() + f.su() * local[k][0];
                    double av = f.v0() + f.sv() * local[k][1];
                    found = close(d.pos()[i], pos[k], POS_TOL)
                            && Math.abs(d.uv()[i][0] - au) < UV_TOL && Math.abs(d.uv()[i][1] - av) < UV_TOL;
                }
                ok &= found;
            }
            // transform: display point c = expanded block position - 0.5, must map to M(p) - 0.5 of the captured
            // vertex that the expanded corner sits on (matched by position, since the corner orders differ)
            for (int k = 0; k < 4; k++) {
                int match = -1;
                for (int i = 0; i < 4 && match < 0; i++) {
                    if (close(d.pos()[i], pos[k], POS_TOL)) {
                        match = i;
                    }
                }
                if (match < 0) {
                    tOk = false;
                    continue;
                }
                double[] c = {pos[k][0] - 0.5, pos[k][1] - 0.5, pos[k][2] - 0.5};
                double[] got = DisplayTransform.apply(tr, c);
                double[] want = transformPoint(d.pose(), d.pos()[match]);
                for (int a = 0; a < 3; a++) {
                    want[a] -= 0.5;
                }
                tOk &= close(got, want, POS_TOL);
            }
        }
        out[0] = ok ? 1 : 0;
        out[1] = ok ? 0 : 1;
        out[2] = 1;
        out[3] = tOk ? 0 : 1;
        return out;
    }

    /** M(p) for a pose of 16 floats, JOML column-major: M(p) = A p + b. */
    static double[] transformPoint(float[] m, double[] p) {
        double[] out = new double[3];
        for (int r = 0; r < 3; r++) {
            out[r] = m[r] * p[0] + m[4 + r] * p[1] + m[8 + r] * p[2] + m[12 + r];
        }
        return out;
    }

    static String poseKey(float[] m) {
        StringBuilder sb = new StringBuilder();
        for (float x : m) {
            sb.append(Float.floatToIntBits(x)).append(',');
        }
        return sb.toString();
    }

    private static boolean close(double[] a, double[] b, double eps) {
        for (int i = 0; i < a.length; i++) {
            if (Math.abs(a[i] - b[i]) > eps) {
                return false;
            }
        }
        return true;
    }

    private static double[] doubles(JsonArray a) {
        double[] out = new double[a.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = a.get(i).getAsDouble();
        }
        return out;
    }

    private static float[] floats(JsonArray a) {
        float[] out = new float[a.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = a.get(i).getAsFloat();
        }
        return out;
    }
}
