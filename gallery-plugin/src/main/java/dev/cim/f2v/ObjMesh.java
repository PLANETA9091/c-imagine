package dev.cim.f2v;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.imageio.ImageIO;

/**
 * The {@code neoforge:obj} loader for a client that has no such loader: an OBJ
 * mesh becomes vanilla cuboid elements.
 *
 * <p>Each mesh quad is one single-face element, positioned by the 26.3 Euler
 * element rotation ({@code CuboidRotation$EulerXYZRotation}: Matrix4f
 * .rotationZYX, so R = Rz * Ry * Rx, about an arbitrary origin). A rectangle
 * with axis-aligned UVs maps exactly onto the source sprite. Triangulated
 * rectangles are merged back first. Any other polygon rides a rectangle
 * covering it, textured from a generated cutout sprite that holds the polygon's
 * pixels and is transparent elsewhere.
 *
 * <p>All coordinates here are model units (16 per block), UVs 0..16.
 */
final class ObjMesh {

    /** Element marker for a polygon awaiting its cutout sprite. */
    static final String POLY = "_cimPoly";

    /** The face plane's offset from the element's back: a zero-depth box bakes fat on 26.3. */
    private static final double DEPTH = 0.02;

    /** The element coordinate limits enforced by the 26.3 model deserializer. */
    private static final double MIN = -16.0;
    private static final double MAX = 32.0;

    /** 15-e49: the uv-window texel-alignment epsilon — the capture's
     * 1/64-texel anti-bleed inset snaps to the texel lattice (1/32 covers
     * it twice over; a genuine sub-window at 1/32+ off keeps the legacy
     * screen-grid raster). */
    private static final double TEXEL_SNAP_EPS = 1.0 / 32.0;

    private static final int ATLAS_WIDTH = 256;

    private ObjMesh() {
    }

    record Vert(double[] p, double[] uv, int pi, int ti) {
    }

    /** Per-vertex RGB or RGBA multipliers (ambient occlusion x tint, optional opacity). */
    record Face(List<Vert> verts, String tex, float[][] colors) {
        Face(List<Vert> verts, String tex) {
            this(verts, tex, null);
        }

        boolean colored() {
            if (colors != null) {
                for (float[] c : colors) {
                    for (float v : c) {
                        if (v < 0.995f) {
                            return true;
                        }
                    }
                }
            }
            return false;
        }
    }

    /** {@code newmtl} name -> texture ref ({@code map_Kd #3} -> {@code #3}). */
    static Map<String, String> parseMtl(String mtl) {
        Map<String, String> out = new HashMap<>();
        String cur = null;
        for (String raw : mtl.split("\n")) {
            String[] p = raw.trim().split("\\s+");
            if (p.length >= 2 && p[0].equals("newmtl")) {
                cur = p[1];
            } else if (p.length >= 2 && p[0].equals("map_Kd") && cur != null) {
                out.put(cur, p[1]);
            }
        }
        return out;
    }

    static List<Face> parse(String obj, Map<String, String> materials, boolean flipV) {
        List<double[]> pos = new ArrayList<>();
        List<double[]> uvs = new ArrayList<>();
        List<Face> faces = new ArrayList<>();
        String tex = null;
        for (String raw : obj.split("\n")) {
            String[] p = raw.trim().split("\\s+");
            switch (p[0]) {
                case "v" -> pos.add(new double[]{Double.parseDouble(p[1]) * 16,
                        Double.parseDouble(p[2]) * 16, Double.parseDouble(p[3]) * 16});
                case "vt" -> {
                    double v = Double.parseDouble(p[2]);
                    uvs.add(new double[]{Double.parseDouble(p[1]) * 16, (flipV ? 1 - v : v) * 16});
                }
                case "usemtl" -> tex = materials.get(p[1]);
                case "f" -> {
                    List<Vert> vs = new ArrayList<>();
                    for (int i = 1; i < p.length; i++) {
                        String[] idx = p[i].split("/");
                        int pi = index(idx[0], pos.size());
                        int ti = idx.length > 1 && !idx[1].isEmpty() ? index(idx[1], uvs.size()) : -1;
                        vs.add(new Vert(pos.get(pi), ti >= 0 ? uvs.get(ti) : new double[]{0, 0}, pi, ti));
                    }
                    if (tex != null) {
                        faces.add(new Face(vs, tex));
                    }
                }
                default -> {
                }
            }
        }
        return faces;
    }

    private static int index(String s, int size) {
        int i = Integer.parseInt(s);
        return i < 0 ? size + i : i - 1;
    }

    /** The smallest power-of-two shrink that fits the mesh in the element limits. */
    static double fitScale(List<Face> faces) {
        double k = 1;
        for (Face f : faces) {
            for (Vert v : f.verts()) {
                for (double c : v.p()) {
                    while (8 + (c - 8) / k < MIN || 8 + (c - 8) / k > MAX) {
                        k *= 2;
                    }
                }
            }
        }
        return k;
    }

    /**
     * The shrink the emitted elements need. from/to are limited BEFORE the
     * rotation, so a long diagonal face overflows even when every vertex fits.
     */
    static double fitElements(List<Face> faces) {
        double k = fitScale(faces);
        while (!inLimits(toElements(faces, k))) {
            k *= 2;
        }
        return k;
    }

    private static boolean inLimits(JsonArray elements) {
        for (int i = 0; i < elements.size(); i++) {
            JsonObject el = elements.get(i).getAsJsonObject();
            if (el.has(POLY)) {
                if (!polyInLimits(el.getAsJsonObject(POLY).getAsJsonArray("p"))) {
                    return false;
                }
                continue;
            }
            for (String key : List.of("from", "to")) {
                JsonArray v = el.getAsJsonArray(key);
                for (int c = 0; c < 3; c++) {
                    double d = v.get(c).getAsDouble();
                    if (d < MIN || d > MAX) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    /** The rectangle's box stays within its bounding sphere about the centroid, plus the rect margin. */
    private static boolean polyInLimits(JsonArray pts) {
        double[][] p = new double[pts.size()][3];
        double[] c = new double[3];
        for (int i = 0; i < p.length; i++) {
            for (int k = 0; k < 3; k++) {
                p[i][k] = pts.get(i).getAsJsonArray().get(k).getAsDouble();
            }
            c = add(c, scale(p[i], 1.0 / p.length));
        }
        double r = 0;
        for (double[] q : p) {
            r = Math.max(r, len(sub(q, c)));
        }
        for (double d : c) {
            if (d - r < MIN || d + r > MAX) {
                return false;
            }
        }
        return true;
    }

    /** Elements for the mesh, shrunk about the block centre by {@code k}. */
    static JsonArray toElements(List<Face> source, double k) {
        List<Face> faces = new ArrayList<>();
        for (Face f : source) {
            List<Vert> vs = new ArrayList<>();
            for (Vert v : f.verts()) {
                double[] p = {8 + (v.p()[0] - 8) / k, 8 + (v.p()[1] - 8) / k, 8 + (v.p()[2] - 8) / k};
                vs.add(new Vert(p, v.uv(), v.pi(), v.ti()));
            }
            faces.add(new Face(vs, f.tex(), f.colors()));
        }
        JsonArray out = new JsonArray();
        List<Face> tris = new ArrayList<>();
        for (Face f : faces) {
            if (f.colored()) {
                out.add(polyElement(f.verts(), f.tex(), f.colors()));
            } else if (f.verts().size() == 3) {
                tris.add(f);
            } else {
                emit(out, f.verts(), f.tex());
            }
        }
        mergeTriangles(out, tris);
        return out;
    }

    private static void emit(JsonArray out, List<Vert> q, String tex) {
        if (q.size() == 4 && isRect(q)) {
            out.add(rectElement(q, tex));
        } else if (planar(q)) {
            out.add(polyElement(q, tex));
        } else {
            for (int i = 1; i + 1 < q.size(); i++) {
                out.add(polyElement(List.of(q.get(0), q.get(i), q.get(i + 1)), tex));
            }
        }
    }

    /** Rejoin triangle pairs that form a mappable rectangle. */
    private static void mergeTriangles(JsonArray out, List<Face> tris) {
        Map<Long, List<Integer>> byEdge = new HashMap<>();
        for (int n = 0; n < tris.size(); n++) {
            List<Vert> t = tris.get(n).verts();
            for (int e = 0; e < 3; e++) {
                byEdge.computeIfAbsent(edgeKey(t.get(e), t.get((e + 1) % 3)), x -> new ArrayList<>()).add(n);
            }
        }
        Set<Integer> used = new HashSet<>();
        for (int n = 0; n < tris.size(); n++) {
            if (used.contains(n)) {
                continue;
            }
            used.add(n);
            Face f = tris.get(n);
            List<Vert> t = f.verts();
            List<Vert> merged = null;
            for (int e = 0; e < 3 && merged == null; e++) {
                Vert a = t.get(e);
                Vert b = t.get((e + 1) % 3);
                Vert c = t.get((e + 2) % 3);
                for (int m : byEdge.get(edgeKey(a, b))) {
                    if (used.contains(m) || !tris.get(m).tex().equals(f.tex())) {
                        continue;
                    }
                    Vert d = opposite(tris.get(m).verts(), a, b);
                    // keep the winding: a -> d -> b -> c walks the shared
                    // diagonal's two triangles the way t is wound
                    List<Vert> q = d == null ? null : List.of(a, d, b, c);
                    if (q != null && sameUvOnEdge(tris.get(m).verts(), a, b) && isRect(q)) {
                        used.add(m);
                        merged = q;
                        break;
                    }
                }
            }
            if (merged != null) {
                out.add(rectElement(merged, f.tex()));
            } else {
                out.add(polyElement(t, f.tex()));
            }
        }
    }

    private static long edgeKey(Vert a, Vert b) {
        return ((long) Math.min(a.pi(), b.pi()) << 32) | Math.max(a.pi(), b.pi());
    }

    private static Vert opposite(List<Vert> t, Vert a, Vert b) {
        for (Vert v : t) {
            if (v.pi() != a.pi() && v.pi() != b.pi()) {
                return v;
            }
        }
        return null;
    }

    private static boolean sameUvOnEdge(List<Vert> t, Vert a, Vert b) {
        for (Vert v : t) {
            if (v.pi() == a.pi() && len(sub2(v.uv(), a.uv())) > 1e-3) {
                return false;
            }
            if (v.pi() == b.pi() && len(sub2(v.uv(), b.uv())) > 1e-3) {
                return false;
            }
        }
        return true;
    }

    static boolean isRect(List<Vert> q) {
        double[] e0 = sub(q.get(1).p(), q.get(0).p());
        double[] e1 = sub(q.get(3).p(), q.get(0).p());
        double[] d = sub(sub(sub(q.get(2).p(), q.get(0).p()), e0), e1);
        double l0 = len(e0);
        double l1 = len(e1);
        if (l0 < 1e-5 || l1 < 1e-5 || len(d) > 1e-3 * Math.max(l0, l1) + 1e-4
                || Math.abs(dot(e0, e1)) / (l0 * l1) > 1e-3) {
            return false;
        }
        double[] u0 = sub2(q.get(1).uv(), q.get(0).uv());
        double[] u1 = sub2(q.get(3).uv(), q.get(0).uv());
        boolean axisAligned = (Math.abs(u0[0]) < 1e-3 || Math.abs(u0[1]) < 1e-3)
                && (Math.abs(u1[0]) < 1e-3 || Math.abs(u1[1]) < 1e-3);
        double[] far = sub2(q.get(2).uv(), q.get(0).uv());
        return axisAligned && Math.abs(far[0] - u0[0] - u1[0]) < 1e-3
                && Math.abs(far[1] - u0[1] - u1[1]) < 1e-3;
    }

    private static boolean planar(List<Vert> q) {
        double[] n = normal(q);
        if (len(n) < 1e-9) {
            return false;
        }
        for (Vert v : q) {
            if (Math.abs(dot(sub(v.p(), q.get(0).p()), n)) > 1e-3) {
                return false;
            }
        }
        return true;
    }

    /** Newell normal, unit length (zero for a degenerate polygon). */
    static double[] normal(List<Vert> q) {
        double[] n = new double[3];
        for (int i = 0; i < q.size(); i++) {
            double[] a = q.get(i).p();
            double[] b = q.get((i + 1) % q.size()).p();
            n[0] += (a[1] - b[1]) * (a[2] + b[2]);
            n[1] += (a[2] - b[2]) * (a[0] + b[0]);
            n[2] += (a[0] - b[0]) * (a[1] + b[1]);
        }
        double l = len(n);
        return l < 1e-12 ? new double[3] : scale(n, 1 / l);
    }

    /**
     * 14-e330 THE ZERO-AREA LAW: a polygon whose Newell normal is the zero
     * vector (the points collapse to a line or a point) carries no drawable
     * area — its materialized rect is a dead {@code from == to} element the
     * client bakes but never renders (the measured sign/BER class: 20 dead
     * rects per standing hanging-sign wrapper, 4 per wall wrapper, the e330
     * census 15,968 of 755,286 seed rows). The same 1e-9 threshold
     * {@link #planar(List)} rides.
     */
    static boolean zeroArea(List<Vert> q) {
        return len(normal(q)) < 1e-9;
    }

    static JsonObject rectElement(List<Vert> q, String tex) {
        double[] e0 = sub(q.get(1).p(), q.get(0).p());
        double[] e1 = sub(q.get(3).p(), q.get(0).p());
        double[] n = normal(q);
        double[] du = sub2(q.get(1).uv(), q.get(0).uv());
        double[] dv = sub2(q.get(3).uv(), q.get(0).uv());
        // the world directions of +u and +v
        double[] eu = null;
        double[] ev = null;
        if (Math.abs(du[0]) > 1e-3) {
            eu = scale(e0, Math.signum(du[0]) / len(e0));
        } else if (Math.abs(dv[0]) > 1e-3) {
            eu = scale(e1, Math.signum(dv[0]) / len(e1));
        }
        if (Math.abs(du[1]) > 1e-3) {
            ev = scale(e0, Math.signum(du[1]) / len(e0));
        } else if (Math.abs(dv[1]) > 1e-3) {
            ev = scale(e1, Math.signum(dv[1]) / len(e1));
        }
        if (eu == null && ev == null) {
            eu = scale(e0, 1 / len(e0));
        }
        if (eu == null) {
            eu = cross(ev, n);
        }
        if (ev == null) {
            ev = cross(n, eu);
        }
        double[] ex = eu;
        double[] ey = scale(ev, -1); // v grows downwards
        boolean mirrored = dot(cross(ex, ey), n) < 0;
        if (mirrored) {
            ex = scale(ex, -1);
        }
        double w = Math.abs(dot(e0, ex)) + Math.abs(dot(e1, ex));
        double h = Math.abs(dot(e0, ey)) + Math.abs(dot(e1, ey));
        double uMin = Double.MAX_VALUE;
        double uMax = -Double.MAX_VALUE;
        double vMin = Double.MAX_VALUE;
        double vMax = -Double.MAX_VALUE;
        double[] c = new double[3];
        for (Vert v : q) {
            uMin = Math.min(uMin, v.uv()[0]);
            uMax = Math.max(uMax, v.uv()[0]);
            vMin = Math.min(vMin, v.uv()[1]);
            vMax = Math.max(vMax, v.uv()[1]);
            c = add(c, scale(v.p(), 0.25));
        }
        double[] uv = mirrored ? new double[]{uMax, vMin, uMin, vMax}
                : new double[]{uMin, vMin, uMax, vMax};
        return element(c, ex, ey, n, w, h, tex, uv);
    }

    /** One south-faced element whose face is the given rectangle in model space. */
    private static JsonObject element(double[] c, double[] ex, double[] ey, double[] n,
                                      double w, double h, String tex, double[] uv) {
        JsonObject el = new JsonObject();
        // The 26.3 element deserializer hard-rejects from/to outside [-16, 32]
        // (CuboidModelElement.getPosition -> 'from'/'to' specifier exceeds the
        // allowed boundaries), and ONE rejected model fails the whole carrier
        // bake: the paper.json range_dispatch references every gallery model,
        // so a single boundary graze unbaked ALL 72k cells into missing cubes
        // (#141: 'to' x=32.02 / 'from' x=-16.02 — the materialize-replaced
        // rects were never re-checked; fitElements only validates the
        // pre-replace poly geometry). Clamp at the single emission point: the
        // clamp moves the offending edge by <= 0.02 units = 0.076 px at the
        // contract scale, far under any gate-visible threshold.
        el.add("from", vec(clampLimit(c[0] - w / 2), clampLimit(c[1] - h / 2), clampLimit(c[2] - DEPTH)));
        el.add("to", vec(clampLimit(c[0] + w / 2), clampLimit(c[1] + h / 2), clampLimit(c[2])));
        double[] e = eulerOf(new double[][]{ex, ey, n});
        JsonObject rot = new JsonObject();
        rot.add("origin", vec(c[0], c[1], c[2]));
        rot.addProperty("x", round(e[0]));
        rot.addProperty("y", round(e[1]));
        rot.addProperty("z", round(e[2]));
        el.add("rotation", rot);
        JsonObject face = new JsonObject();
        JsonArray uvs = new JsonArray();
        for (double d : uv) {
            uvs.add(round(d));
        }
        face.add("uv", uvs);
        face.addProperty("texture", tex);
        JsonObject faces = new JsonObject();
        faces.add("south", face);
        el.add("faces", faces);
        return el;
    }

    private static JsonObject polyElement(List<Vert> q, String tex) {
        return polyElement(q, tex, null);
    }

    private static JsonObject polyElement(List<Vert> q, String tex, float[][] colors) {
        JsonObject el = new JsonObject();
        JsonObject poly = new JsonObject();
        poly.addProperty("tex", tex);
        JsonArray pts = new JsonArray();
        JsonArray uvs = new JsonArray();
        for (Vert v : q) {
            pts.add(vec(v.p()[0], v.p()[1], v.p()[2]));
            JsonArray uv = new JsonArray();
            uv.add(v.uv()[0]);
            uv.add(v.uv()[1]);
            uvs.add(uv);
        }
        poly.add("p", pts);
        poly.add("uv", uvs);
        if (colors != null) {
            JsonArray cs = new JsonArray();
            for (float[] c : colors) {
                JsonArray rgb = new JsonArray();
                for (float v : c) {
                    rgb.add(v);
                }
                cs.add(rgb);
            }
            poly.add("c", cs);
        }
        el.add(POLY, poly);
        return el;
    }

    /** Reads a sprite's PNG by id; null when it is missing. */
    interface SpriteReader {
        byte[] read(String sprite) throws IOException;
    }

    /**
     * Replace every polygon marker with a rectangle on a shared baked sheet:
     * the polygon's pixels, multiplied by its per-vertex colour, transparent
     * outside the shape. Identical tiles are stored once across the whole pack.
     */
    static void materialize(JsonArray elements, Map<String, String> textures, SpriteReader reader,
                            String spriteNs, Map<String, byte[]> entries,
                            List<String> warnings) throws IOException {
        materialize(elements, textures, reader, spriteNs, entries, warnings, false, false);
    }

    static void materialize(JsonArray elements, Map<String, String> textures, SpriteReader reader,
                            String spriteNs, Map<String, byte[]> entries,
                            List<String> warnings, boolean wallChannel) throws IOException {
        materialize(elements, textures, reader, spriteNs, entries, warnings, wallChannel, false);
    }

    /**
     * 14-e281: {@code wallChannel} = the gallery block channel's mesh replay
     * (the wall rig's screen-grid tile snap fires there; the caller gates it
     * on the wrapper shrink k == 1 — a shrunk frame breaks the depth map).
     * The item/gui and non-wall lanes keep the legacy output-density path.
     *
     * <p>14-e330 THE ZERO-AREA CELL SKIP (the slice-24 P3 hygiene, measured
     * in the e330 census): the captured zero-thickness boxes' top/bottom/side
     * faces arrive as DEGENERATE polygons (the four points collapse to a
     * line — the Newell normal is the zero vector, the e330 census counted
     * 15,968 of the 755,286 seed rows, 2.114%). A degenerate POLY marker
     * materializes into a ZERO-HEIGHT rect (from == to — 20 dead rects per
     * standing hanging-sign wrapper, 4 per wall wrapper) that bakes as a
     * dead quad and renders nothing. The cell is skipped at construction:
     * the POLY element is REMOVED from the array (the OBJ/composite callers
     * carry no positional per-element state) and the wrapper stops carrying
     * the dead rects. The quad-path caller (GalleryPack.synthesizeQuadModel)
     * filters its own capture rows at the parse loop — its positional tint
     * lists never desync, and the e330 census measured ZERO degenerate fan
     * triangles in the captures, so this removal is unreachable there.
     */
    static void materialize(JsonArray elements, Map<String, String> textures, SpriteReader reader,
                            String spriteNs, Map<String, byte[]> entries,
                            List<String> warnings, boolean wallChannel, boolean texelRect) throws IOException {
        int droppedZeroArea = 0;
        for (java.util.Iterator<com.google.gson.JsonElement> it = elements.iterator(); it.hasNext();) {
            JsonObject el = it.next().getAsJsonObject();
            if (!el.has(POLY)) {
                continue;
            }
            JsonObject poly = el.getAsJsonObject(POLY);
            String ref = poly.get("tex").getAsString();
            String sprite = textures.get(ref.startsWith("#") ? ref.substring(1) : ref);
            BufferedImage src = BAKER.image(sprite, reader, warnings);
            Cell cell = new Cell(el, poly, src, wallChannel, texelRect);
            if (cell.zeroArea) {
                droppedZeroArea++;
                it.remove();
                continue;
            }
            int[] at = BAKER.place(cell.render(), cell.pw, cell.ph);
            String key = "cimcut" + at[0];
            textures.put(key, spriteNs + ":block/" + Baker.SHEET + at[0]);
            cell.x = at[1];
            cell.y = at[2];
            cell.replace(key, Baker.SIZE, Baker.SIZE);
        }
        if (droppedZeroArea > 0) {
            warnings.add("obj: dropped " + droppedZeroArea
                    + " zero-area capture quads (degenerate polygons render nothing)");
        }
    }

    private static final Baker BAKER = new Baker();

    static void resetBaker() {
        BAKER.reset();
    }

    static int tileHashCollisions() {
        return BAKER.hashCollisions;
    }

    /**
     * 14-bs: an exact-pixel tile for a rect face's sprite window. The
     * near-miss statics sample the direct sprites through each leg's atlas;
     * the atlas layouts and mip chains differ (1.21.1 vs 26.3) and the
     * minified wall sampling blends neighbours differently. Baking the face's
     * own window as a tile (the shared sheets carry 2px gutters — wider than
     * the mip radius) makes the face sample ITS OWN pixels 1:1 and the atlas
     * layout stops mattering. Returns {sheet, x, y} like {@link Baker#place}.
     */
    static int[] placeExactTile(java.awt.image.BufferedImage img) {
        int w = img.getWidth();
        int h = img.getHeight();
        int[] argb = img.getRGB(0, 0, w, h, null, 0, w);
        return BAKER.place(argb, w, h);
    }

    /** Model UV units of a pixel coordinate on a shared baked sheet. */
    static double sheetUv(double pixel) {
        return pixel / Baker.SIZE * 16;
    }

    /** Writes the baked sheets into the pack; call once, after every model is emitted. */
    static void flushBaker(String spriteNs, Map<String, byte[]> entries) throws IOException {
        BAKER.flush(spriteNs, entries);
    }

    /** Shared tile sheets with exact-tile dedupe. */
    private static final class Baker {
        static final int SIZE = 1024;
        static final String SHEET = "objcut/sheet";
        private final List<BufferedImage> sheets = new ArrayList<>();
        private final Map<String, List<int[]>> tiles = new HashMap<>();
        private final Map<String, BufferedImage> images = new HashMap<>();
        private int x;
        private int y;
        private int shelf;
        private int hashCollisions;

        void reset() {
            sheets.clear();
            tiles.clear();
            images.clear();
            x = 0;
            y = 0;
            shelf = 0;
            hashCollisions = 0;
        }

        BufferedImage image(String sprite, SpriteReader reader, List<String> warnings) throws IOException {
            if (sprite == null) {
                return null;
            }
            if (!images.containsKey(sprite)) {
                byte[] png = reader.read(sprite);
                if (png == null) {
                    warnings.add("obj: sprite missing: " + sprite);
                }
                images.put(sprite, png == null ? null : ImageIO.read(new java.io.ByteArrayInputStream(png)));
            }
            return images.get(sprite);
        }

        /** {sheet, x, y} of the tile, storing it when new. */
        int[] place(int[] argb, int w, int h) {
            String key = w + "x" + h + ":" + java.util.Arrays.hashCode(argb) + ":"
                    + java.util.Arrays.hashCode(java.util.Arrays.copyOf(argb, argb.length / 2));
            List<int[]> hits = tiles.get(key);
            if (hits != null) {
                for (int[] hit : hits) {
                    if (samePixels(hit, argb, w, h)) return hit;
                }
                hashCollisions++;
            }
            if (sheets.isEmpty() || x + w + 2 > SIZE) {
                x = 0;
                y += shelf;
                shelf = 0;
            }
            if (sheets.isEmpty() || y + h + 2 > SIZE) {
                sheets.add(new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB));
                x = 0;
                y = 0;
                shelf = 0;
            }
            int sheet = sheets.size() - 1;
            int[] at = {sheet, x + 1, y + 1};
            sheets.get(sheet).setRGB(at[1], at[2], w, h, argb, 0, w);
            x += w + 2;
            shelf = Math.max(shelf, h + 2);
            tiles.computeIfAbsent(key, ignored -> new ArrayList<>()).add(at);
            return at;
        }

        /** Hashes select candidates; the sheet's actual ARGB pixels prove identity. */
        private boolean samePixels(int[] at, int[] argb, int w, int h) {
            BufferedImage sheet = sheets.get(at[0]);
            for (int row = 0; row < h; row++) {
                for (int col = 0; col < w; col++) {
                    if (sheet.getRGB(at[1] + col, at[2] + row) != argb[row * w + col]) return false;
                }
            }
            return true;
        }

        void flush(String spriteNs, Map<String, byte[]> entries) throws IOException {
            for (int i = 0; i < sheets.size(); i++) {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                ImageIO.write(sheets.get(i), "png", bytes);
                entries.put("assets/" + spriteNs + "/textures/block/" + SHEET + i + ".png", bytes.toByteArray());
            }
        }
    }

    // ---- 14-e281 THE WALL RIG (the e91j/e278 measured constants) ------------
    // The gallery block channel's camera contract: 70-degree vertical FOV at
    // 1280x720 -> F = 514.1333 px (CimPlugin GALLERY_F_PX). The ours content
    // plane renders at z = 8.993 world (the e91j GALLERY_DZ fit residual, the
    // e278 split-half-validated phase law's DIST-EPS = 8.493 distance); the
    // capture frame's mz = 16 plane IS that content plane (the capture is the
    // world-aligned cell frame, z mirrored: capture mz 16 = the truth's face
    // plane), and deeper capture planes sit farther (world z grows toward +z).
    // The projection sign law (the 14-t receipt): sx = W/2 - F*(x-0.5)/d —
    // screen px DECREASE as the world/model coordinate grows on both axes.
    static final double WALL_FRAME_H = 720.0;
    static final double WALL_VFOV_DEG = 70.0;
    static final double WALL_F_PX = (WALL_FRAME_H / 2.0)
            / Math.tan(Math.toRadians(WALL_VFOV_DEG / 2.0)); // 514.1333
    static final double WALL_CONTENT_Z = 8.993;
    static final double WALL_CAM_Z = 0.5;

    /** Experimental camera-independent atlas: chart native sprite texels
     * per model-plane unit, not pixel footprint at one camera distance.
     * Each triangle contributes its actual UV Jacobian so skewed faces and
     * non-square source sprites retain appropriate density in both axes.
     * The caller uses the unexpanded, original polygon bounds. */
    static int[] modelSpaceTileSize(double[][] plane, double[][] uv,
                                    int spriteW, int spriteH, boolean varyingTint) {
        double minA = Double.POSITIVE_INFINITY, maxA = Double.NEGATIVE_INFINITY;
        double minB = Double.POSITIVE_INFINITY, maxB = Double.NEGATIVE_INFINITY;
        for (double[] p : plane) {
            minA = Math.min(minA, p[0]); maxA = Math.max(maxA, p[0]);
            minB = Math.min(minB, p[1]); maxB = Math.max(maxB, p[1]);
        }
        double densityA = 0, densityB = 0;
        for (int i = 1; i + 1 < plane.length; i++) {
            double da = plane[i][0] - plane[0][0], db = plane[i][1] - plane[0][1];
            double ea = plane[i+1][0] - plane[0][0], eb = plane[i+1][1] - plane[0][1];
            double det = da * eb - db * ea;
            if (Math.abs(det) < 1e-10) continue;
            double du = (uv[i][0] - uv[0][0]) * spriteW / 16.0;
            double dv = (uv[i][1] - uv[0][1]) * spriteH / 16.0;
            double eu = (uv[i+1][0] - uv[0][0]) * spriteW / 16.0;
            double ev = (uv[i+1][1] - uv[0][1]) * spriteH / 16.0;
            double ua = (du * eb - eu * db) / det;
            double va = (dv * eb - ev * db) / det;
            double ub = (eu * da - du * ea) / det;
            double vb = (ev * da - dv * ea) / det;
            densityA = Math.max(densityA, Math.hypot(ua, va));
            densityB = Math.max(densityB, Math.hypot(ub, vb));
        }
        // A constant UV still needs a nondegenerate alpha/chart rectangle.
        // For varying vertex tint, an integer 2x source lattice represents
        // the continuous ramp better while retaining source texel boundaries.
        int oversample = varyingTint ? 2 : 1;
        int w = Math.max(2, (int) Math.ceil((maxA-minA) * densityA - 1e-6)) * oversample;
        int h = Math.max(2, (int) Math.ceil((maxB-minB) * densityB - 1e-6)) * oversample;
        if (w > 512 || h > 512) {
            throw new IllegalArgumentException("model-space atlas tile exceeds 512px: " + w + "x" + h);
        }
        return new int[]{w,h};
    }

    /** One polygon's rectangle in its own plane, and its place in the atlas. */
    private static final class Cell {
        final JsonObject el;
        final BufferedImage src;
        final double[][] pts;
        final double[][] uvs;
        final double[] ex;
        final double[] ey;
        final double[] n;
        // 14-e330 THE ZERO-AREA CELL SKIP: true when the polygon's Newell
        // normal is the zero vector — the cell renders nothing and its rect
        // is a dead from == to element; materialize() removes the marker.
        final boolean zeroArea;
        final double a0;
        final double a1;
        final double b0;
        final double b1;
        final int pw;
        final int ph;
        final String tex;
        final float[][] colors;
        int x;
        int y;

        Cell(JsonObject el, JsonObject poly, BufferedImage src, boolean wallChannel, boolean texelGrid) {
            this.el = el;
            this.src = src;
            tex = poly.get("tex").getAsString();
            JsonArray p = poly.getAsJsonArray("p");
            JsonArray u = poly.getAsJsonArray("uv");
            colors = poly.has("c") ? readColors(poly.getAsJsonArray("c")) : null;
            pts = new double[p.size()][3];
            uvs = new double[p.size()][2];
            List<Vert> vs = new ArrayList<>();
            for (int i = 0; i < p.size(); i++) {
                for (int k = 0; k < 3; k++) {
                    pts[i][k] = p.get(i).getAsJsonArray().get(k).getAsDouble();
                }
                uvs[i][0] = u.get(i).getAsJsonArray().get(0).getAsDouble();
                uvs[i][1] = u.get(i).getAsJsonArray().get(1).getAsDouble();
                vs.add(new Vert(pts[i], uvs[i], i, i));
            }
            n = normal(vs);
            zeroArea = len(n) < 1e-9;
            double[] e = sub(pts[1], pts[0]);
            ex = scale(e, 1 / Math.max(len(e), 1e-9));
            ey = cross(n, ex);
            double aMin = Double.MAX_VALUE;
            double aMax = -Double.MAX_VALUE;
            double bMin = Double.MAX_VALUE;
            double bMax = -Double.MAX_VALUE;
            for (double[] q : pts) {
                aMin = Math.min(aMin, dot(q, ex));
                aMax = Math.max(aMax, dot(q, ex));
                bMin = Math.min(bMin, dot(q, ey));
                bMax = Math.max(bMax, dot(q, ey));
            }
            if (wallChannel && Boolean.getBoolean("cim.f2v.modelSpaceAtlas")) {
                a0 = aMin; a1 = aMax; b0 = bMin; b1 = bMax;
                double[][] flat = new double[pts.length][2];
                for (int j = 0; j < pts.length; j++) {
                    flat[j][0] = dot(pts[j], ex);
                    flat[j][1] = dot(pts[j], ey);
                }
                boolean varying = false;
                if (colors != null) {
                    for (int j = 1; j < colors.length; j++) {
                        if (!java.util.Arrays.equals(colors[0], colors[j])) varying = true;
                    }
                }
                int sw = src == null ? 16 : src.getWidth();
                int sh = src == null ? 16 : src.getHeight();
                // Same actual frame-zero convention as render().
                if (sh > sw && sh % sw == 0) sh = sw;
                int[] size = modelSpaceTileSize(flat, uvs, sw, sh, varying);
                pw = size[0]; ph = size[1];
                return;
            }
            // 14-e281 THE TILE-FIDELITY LAW (the screen-grid snap;
            // proposals/tile-fidelity-law.md, the A1/A2b forensics):
            // the e273 output-density tile still lands edges 1-4 px off
            // because the per-polygon round() makes the tile grid
            // non-commensurate with the screen grid (the tile grid step on
            // screen = span*G/pw = 0.98-1.05 px, never exactly 1): every
            // silhouette corner and sprite-texel boundary re-quantizes at an
            // arbitrarily-phased grid — the measured cage ±1-3 px bar-width
            // scatter, the diagonal enrichment 1.48-2.44x, the interior texel
            // drift (barnacles corr 0.605-0.675). THE SNAP: size the tile to
            // the screen pixels the polygon actually spans (X0 = floor of the
            // projected span, pw = ceil - floor), snap the element rect to the
            // same grid (the bounds = X/J — the rect's projected span is then
            // EXACTLY pw px), and raster at the screen pixel centres mapped
            // into the plane — texel == pixel 1:1, the mask = the native
            // pixel-centre rule, the sprite sampling = the native per-screen-px
            // NEAREST. The ordered bounds absorb the sign of J (the mirrored
            // mapping renders tile column i at screen px X1-1-i, sampled at
            // its own centre — exact for both signs). The interior sampling is
            // exact in ANY frame (both legs sample uv(absolute px)); the G
            // calibration error only bends the rect scale second-order.
            // GATES (everything else = the legacy path byte-identical):
            // wall channel only, |n_z| > 0.999 (wall-facing), the basis
            // screen-axis-aligned (|ex_x|,|ey_y| > 0.999 with the cross terms
            // < 1e-3 — rotated rects keep the legacy path), spans within the
            // 184 cap after the snap growth (worst case 183). The e278 per-cell
            // phase snap stays the origin anchor (residual <= 0.047 px); the
            // per-cell absolute-phase remainder (<= 1 px, uniform per cell) is
            // the honest residual this law cannot touch — it is the phase
            // lottery the join's shift search already absorbs the integer part
            // of.
            // 15-e49 THE TEXEL-GRID CELL (the timber_brace pivot's leg): a
            // polygon whose uv window is TEXEL-ALIGNED (every window bound
            // within 1/32 texel of an integer — the capture's 1/64-texel
            // anti-bleed inset snaps) rasterizes at its OWN texel grid (1
            // tile px = 1 sprite texel) instead of the screen grid. THE
            // MEASURED LAW (the e49 dissection, the flight 49007324956's
            // crops): the screen-grid tile (the 61px full-cell slot =
            // 3.8125 px/texel, non-commensurate) pre-quantizes every sprite
            // texel boundary to the tile's integer lattice, while the truth
            // samples the native 16-texel sprite live at 3.783 px/texel —
            // the per-boundary drift accumulates to the measured +1px
            // median frame-opening offset (top/left; bottom/right 0 — the
            // anisotropic stretch), the ae riding EVERY texel boundary
            // (the brace's whole diagonal staircase). The texel-grid tile
            // carries the sprite's native lattice; the client's live
            // upscale (16 texels -> the face's projected span) runs THE
            // SAME SAMPLING the truth's atlas runs, and the rect rides the
            // polygon's TRUE bounds (no floor/ceil widening — the snapped
            // path's 61px rect renders 0.5px wider than the truth's 60.5px
            // projection). The interpolated vertex colour (the captured
            // shade gradient) samples at the texel centres — a linear ramp
            // is exact at any point, the residual = the NEAREST layer's own
            // per-fragment law (the 14-cc receipt).
            boolean texelAligned = false;
            int twTex = 0;
            int thTex = 0;
            if (texelGrid) {
                double uMin = Double.MAX_VALUE;
                double uMax = -Double.MAX_VALUE;
                double vMin = Double.MAX_VALUE;
                double vMax = -Double.MAX_VALUE;
                for (double[] q : uvs) {
                    uMin = Math.min(uMin, q[0]);
                    uMax = Math.max(uMax, q[0]);
                    vMin = Math.min(vMin, q[1]);
                    vMax = Math.max(vMax, q[1]);
                }
                boolean aligned = true;
                for (double[] q : uvs) {
                    if (Math.abs(q[0] - Math.round(q[0])) > TEXEL_SNAP_EPS
                            || Math.abs(q[1] - Math.round(q[1])) > TEXEL_SNAP_EPS) {
                        aligned = false;
                        break;
                    }
                }
                if (aligned) {
                    int tw2 = (int) Math.round(uMax) - (int) Math.round(uMin);
                    int th2 = (int) Math.round(vMax) - (int) Math.round(vMin);
                    if (tw2 >= 1 && th2 >= 1 && tw2 <= 512 && th2 <= 512) {
                        texelAligned = true;
                        twTex = tw2;
                        thTex = th2;
                    }
                }
            }
            if (texelAligned) {
                a0 = aMin;
                a1 = aMax;
                b0 = bMin;
                b1 = bMax;
                pw = twTex;
                ph = thTex;
            } else {
            double aLo = aMin;
            double aHi = aMax;
            double bLo = bMin;
            double bHi = bMax;
            int pwSnap = 0;
            int phSnap = 0;
            boolean snapped = false;
            if (wallChannel && Math.abs(n[2]) > 0.999
                    && Math.abs(ex[0]) > 0.999 && Math.abs(ey[1]) > 0.999
                    && Math.abs(ex[1]) < 1e-3 && Math.abs(ey[0]) < 1e-3) {
                final double mzPlane = n[2] * dot(pts[0], n);
                final double zw = WALL_CONTENT_Z + (16.0 - mzPlane) / 16.0;
                if (zw - WALL_CAM_Z > 1.0) {
                    final double g = WALL_F_PX / ((zw - WALL_CAM_Z) * 16.0);
                    final double jx = -g;
                    final double jy = -g;
                    final int x0 = (int) Math.floor(Math.min(jx * aMin, jx * aMax));
                    final int x1 = (int) Math.ceil(Math.max(jx * aMin, jx * aMax));
                    final int y0 = (int) Math.floor(Math.min(jy * bMin, jy * bMax));
                    final int y1 = (int) Math.ceil(Math.max(jy * bMin, jy * bMax));
                    final int wSpan = x1 - x0;
                    final int hSpan = y1 - y0;
                    if (wSpan >= 2 && wSpan <= 184 && hSpan >= 2 && hSpan <= 184) {
                        aLo = Math.min(x0 / jx, x1 / jx);
                        aHi = Math.max(x0 / jx, x1 / jx);
                        bLo = Math.min(y0 / jy, y1 / jy);
                        bHi = Math.max(y0 / jy, y1 / jy);
                        pwSnap = wSpan;
                        phSnap = hSpan;
                        snapped = true;
                    }
                }
            }
            a0 = aLo;
            a1 = aHi;
            b0 = bLo;
            b1 = bHi;
            if (snapped) {
                pw = pwSnap;
                ph = phSnap;
            } else {
            // 3-f-retry: the tile is sized to the element's OUTPUT pixel
            // footprint, so each tile pixel IS one screen pixel and render()
            // runs the native per-pixel UV math (pixel centre -> fan
            // barycentric -> interpolated UV -> NEAREST texel x vertex
            // colour) at the output density with NO intermediate grid. The
            // old tile rasterized the polygon at texels*4 px/model-unit — an
            // edge-dependent, usually non-integer px/source-texel density —
            // and the client then minified it ~0.94x onto the ~60.5px cell:
            // every sprite texel boundary drawn at tile px m*texels*4 carries
            // sub-pixel phase (m*texels*4 mod 1) that drifts step to step,
            // the client's bilinear resample turns every boundary into a
            // ~1px ramp whose centre wanders with that phase, and on the
            // CUTOUT layer the ramp's alpha-blend px render OPAQUE (the
            // alpha<0.1 discard only drops the nearly-empty ones — the 14-cc
            // receipt below). Straight edges keep ONE constant phase ->
            // nearly clean; a diagonal edge quantizes every staircase corner
            // independently -> bright 1-3px outlines on every diagonal (run
            // 45865564587 wall shots: timber_brace/cage/cross_brace ~114 red
            // cells, content identical between legs). At output density the
            // client resample is 1:1 (texel centres hit texel centres) and
            // the per-step phases vanish. PPU = the wall-shot cell scale:
            // 60.5px per 16 model units (the ~3.75-3.78 px/texel the 14-bj
            // receipt measured on 16px sprites).
            final double ppu = 60.5 / 16;
            // cap: polyInLimits bounds a poly's span under 48 model units
            // (the bounding sphere about the centroid stays inside
            // [-16,32]), so 48*ppu = 181.5 -> 182 is the exact bound; 184
            // keeps the 2px gutter regime (5x5 tiles per 1024-sheet, the
            // budget shape the old 120 cap gave). The old 120 CLIPPED long
            // braces (a 48-unit diagonal wants 181px) and silently
            // reintroduced the minify.
            pw = Math.max(2, Math.min(184, (int) Math.round((a1 - a0) * ppu)));
            ph = Math.max(2, Math.min(184, (int) Math.round((b1 - b0) * ppu)));
            }
            }
        }

        private static float[][] readColors(JsonArray cs) {
            int channels = cs.get(0).getAsJsonArray().size();
            float[][] out = new float[cs.size()][channels];
            for (int i = 0; i < out.length; i++) {
                for (int k = 0; k < channels; k++) {
                    out[i][k] = cs.get(i).getAsJsonArray().get(k).getAsFloat();
                }
            }
            return out;
        }

        /** The tile: the polygon's texels times its interpolated colour, split as the GPU splits a quad. */
        int[] render() {
            int[] out = new int[pw * ph];
            if (src == null) {
                return out;
            }
            int w = src.getWidth();
            int h = src.getHeight();
            double[][] flat = new double[pts.length][];
            for (int i = 0; i < pts.length; i++) {
                flat[i] = new double[]{dot(pts[i], ex), dot(pts[i], ey)};
            }
            for (int j = 0; j < ph; j++) {
                double b = b1 - (j + 0.5) / ph * (b1 - b0);
                for (int i = 0; i < pw; i++) {
                    double a = a0 + (i + 0.5) / pw * (a1 - a0);
                    for (int t = 1; t + 1 < pts.length; t++) {
                        double[] l = bary(a, b, flat[0], flat[t], flat[t + 1]);
                        if (l == null) {
                            continue;
                        }
                        double u = l[0] * uvs[0][0] + l[1] * uvs[t][0] + l[2] * uvs[t + 1][0];
                        double v = l[0] * uvs[0][1] + l[1] * uvs[t][1] + l[2] * uvs[t + 1][1];
                        // 14-cc THE PURE TEXEL: the truth's chunk pipeline samples
                        // the sprite NEAREST — one fragment, one texel. The 14-bm
                        // bilerp bake evaluated the sprite at the 4px/texel sample
                        // phases (0.125/0.375/0.625/0.875 of a texel) where NO
                        // output pixel carries a pure texel (max weight 87.5%):
                        // every texel boundary smeared over 2 bake px, and on the
                        // CUTOUT layer those alpha-blend px render OPAQUE (the
                        // alpha<0.1 discard only drops the nearly-empty ones) —
                        // the leaf/vine/grass sprites' hole edges baked
                        // alpha-blended dark halos and the high-frequency faces
                        // lost their pixel-level contrast. Measured on the #231
                        // crops (42359045079): 126 BOP block REDs, ONE blur class
                        // (willow_leaves/vine, pine/mahogany leaves, high_grass
                        // ages, bramble, the open-trapdoor faces; ae 60-151K,
                        // ours defocused where the truth is crisp blocky texels;
                        // sheet forensics: the objcut tiles themselves are
                        // pre-blurred). 3-f-retry: the tile itself now carries
                        // the OUTPUT density (pw/ph = the element's own screen
                        // footprint — see the Cell constructor receipt) so the
                        // client's resample is 1:1 and only the sampling stays
                        // pure: the tile pixel = the sprite texel x the
                        // interpolated vertex colour the native screen pixel
                        // samples.
                        // nearest sampler draws. The 14-bm door-panel finding
                        // rode the era when the door faces baked through THIS
                        // path; since 14-bs they route to exact-pixel tiles
                        // (DOOR_SPRITE) and the poly bake's consumer set is the
                        // coloured/cutout families the truth renders NEAREST.
                        double sx = u / 16 * w;
                        // frame 0 of an animation: the strip's frame height is w
                        // (h = frames*w, h > w) — but a PLAIN sprite taller-or-wider
                        // than square maps v over its full height h; multiplying by
                        // w on a wide sprite (w > h) sent sy past h-1 and the bake
                        // died on getRGB (measured: the 14-dq run's seed, the
                        // supplementaries/farmersdelight sprites — AIOOBE at
                        // ByteInterleavedRaster). The shape rule: h a multiple of
                        // w with h > w = the animation strip (frame height w);
                        // anything else maps over h.
                        double fh = (h > w && h % w == 0) ? w : h;
                        double sy = v / 16 * fh;
                        int px = (int) Math.floor(sx);
                        int py = (int) Math.floor(sy);
                        // vanilla atlas pads sprites by extending their edge texels
                        // (the stitcher's border pass) — clamp, never repeat, to the
                        // ACTUAL bounds of each axis
                        int tx0 = Math.min(w - 1, Math.max(0, px));
                        int ty0 = Math.min(h - 1, Math.max(0, py));
                        int argb = src.getRGB(tx0, ty0);
                        if (colors != null) {
                            int rgb = 0;
                            for (int c = 0; c < 3; c++) {
                                double m = l[0] * colors[0][c] + l[1] * colors[t][c] + l[2] * colors[t + 1][c];
                                int shift = 16 - 8 * c;
                                int value = (int) Math.round(((argb >> shift) & 255) * m);
                                rgb |= Math.min(255, value) << shift;
                            }
                            argb = (argb & 0xFF000000) | rgb;
                            if (colors[0].length >= 4) {
                                double alpha = l[0] * colors[0][3] + l[1] * colors[t][3]
                                        + l[2] * colors[t + 1][3];
                                int opacity = (int) Math.round((argb >>> 24) * alpha);
                                argb = (argb & 0xFFFFFF) | Math.clamp(opacity, 0, 255) << 24;
                            }
                        }
                        out[j * pw + i] = argb;
                        break;
                    }
                }
            }
            return out;
        }

        void replace(String key, int atlasW, int atlasH) {
            double[] c = add(add(scale(ex, (a0 + a1) / 2), scale(ey, (b0 + b1) / 2)),
                    scale(n, dot(pts[0], n)));
            double[] uv = {(double) x / atlasW * 16, (double) y / atlasH * 16,
                    (double) (x + pw) / atlasW * 16, (double) (y + ph) / atlasH * 16};
            JsonObject r = element(c, ex, ey, n, a1 - a0, b1 - b0, "#" + key, uv);
            el.remove(POLY);
            for (String k : List.of("from", "to", "rotation", "faces")) {
                el.add(k, r.get(k));
            }
        }
    }

    private static double[] bary(double a, double b, double[] p0, double[] p1, double[] p2) {
        double d = (p1[1] - p2[1]) * (p0[0] - p2[0]) + (p2[0] - p1[0]) * (p0[1] - p2[1]);
        if (Math.abs(d) < 1e-12) {
            return null;
        }
        double l0 = ((p1[1] - p2[1]) * (a - p2[0]) + (p2[0] - p1[0]) * (b - p2[1])) / d;
        double l1 = ((p2[1] - p0[1]) * (a - p2[0]) + (p0[0] - p2[0]) * (b - p2[1])) / d;
        double l2 = 1 - l0 - l1;
        return l0 < -1e-9 || l1 < -1e-9 || l2 < -1e-9 ? null : new double[]{l0, l1, l2};
    }

    /** Columns {ex, ey, n} of R = Rz(z) Ry(y) Rx(x) -> {x, y, z} in degrees. */
    static double[] eulerOf(double[][] c) {
        double r00 = c[0][0];
        double r10 = c[0][1];
        double r20 = c[0][2];
        double r11 = c[1][1];
        double r21 = c[1][2];
        double r12 = c[2][1];
        double r22 = c[2][2];
        double y = Math.asin(Math.max(-1, Math.min(1, -r20)));
        double x;
        double z;
        if (Math.abs(r20) < 1 - 1e-9) {
            x = Math.atan2(r21, r22);
            z = Math.atan2(r10, r00);
        } else {
            x = Math.atan2(-r12, r11);
            z = 0;
        }
        return new double[]{Math.toDegrees(x), Math.toDegrees(y), Math.toDegrees(z)};
    }

    /** {x, y, z} degrees -> the columns of R = Rz(z) Ry(y) Rx(x). */
    static double[][] columnsOf(double xDeg, double yDeg, double zDeg) {
        double sx = Math.sin(Math.toRadians(xDeg));
        double cx = Math.cos(Math.toRadians(xDeg));
        double sy = Math.sin(Math.toRadians(yDeg));
        double cy = Math.cos(Math.toRadians(yDeg));
        double sz = Math.sin(Math.toRadians(zDeg));
        double cz = Math.cos(Math.toRadians(zDeg));
        return new double[][]{
                {cz * cy, sz * cy, -sy},
                {cz * sy * sx - sz * cx, sz * sy * sx + cz * cx, cy * sx},
                {cz * sy * cx + sz * sx, sz * sy * cx - cz * sx, cy * cx}};
    }

    private static double round(double d) {
        return Math.round(d * 100000.0) / 100000.0;
    }

    /** The 26.3 element boundary: from/to outside [-16, 32] kill the whole model. */
    private static double clampLimit(double d) {
        return d < MIN ? MIN : d > MAX ? MAX : d;
    }

    private static JsonArray vec(double a, double b, double c) {
        JsonArray v = new JsonArray();
        v.add(round(a));
        v.add(round(b));
        v.add(round(c));
        return v;
    }

    private static double[] add(double[] a, double[] b) {
        return new double[]{a[0] + b[0], a[1] + b[1], a[2] + b[2]};
    }

    private static double[] sub(double[] a, double[] b) {
        return new double[]{a[0] - b[0], a[1] - b[1], a[2] - b[2]};
    }

    private static double[] sub2(double[] a, double[] b) {
        return new double[]{a[0] - b[0], a[1] - b[1], 0};
    }

    private static double[] scale(double[] a, double k) {
        return new double[]{a[0] * k, a[1] * k, a[2] * k};
    }

    private static double dot(double[] a, double[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }

    private static double[] cross(double[] a, double[] b) {
        return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2],
                a[0] * b[1] - a[1] * b[0]};
    }

    private static double len(double[] a) {
        return Math.sqrt(dot(a, a));
    }
}
