package dev.cim.f2v;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.stream.JsonReader;

import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * First universal-render slice: the captured STATIC block-entity geometry (catalog classification S) turned
 * into vanilla item models. Pure: no Bukkit, no server, no file IO beyond the streaming reader.
 *
 * <p>Inputs. A block-entity entry of {@code block_entities.json} (per mod): its {@code groups}, each with a
 * {@code texture} and {@code quads} of {@code {c, v}} where {@code v} is four {@code [x,y,z,u,v]} vertices in
 * block space and absolute atlas UV. The sprite index is built from the baked block quads of
 * {@code blocks.json} ({@link SpriteIndex}), because the block-entity capture stores only atlas UV.
 *
 * <p>Conversion. An item model element is an axis-aligned box, so only quads that are axis-aligned rectangles
 * are representable. Each such quad becomes one zero-thickness element (from == to on the quad's plane axis)
 * with the two faces on that plane, so it shows from both sides. Element units are 16 per block. A quad that
 * is rotated, not a rectangle, or whose UV is not an axis-aligned rectangle mapping is NOT converted and is
 * counted by reason; the model is then flagged partial. Nothing is approximated silently.
 *
 * <p>Face UV convention used by this class (explicit, one definition in {@link #corner}): element corner k of
 * a zero-thickness element is at (B,C) = K[k], where B and C are the two in-plane axes in ascending order and
 * K = [(Bmin,Cmin), (Bmin,Cmax), (Bmax,Cmax), (Bmax,Cmin)]. A face with uv {@code [u1,v1,u2,v2]} and rotation r
 * gives corner k the texture coordinate C[(k + r/90) mod 4], where C = [(u1,v1), (u1,v2), (u2,v2), (u2,v1)].
 * The mapping of this convention to vanilla FaceBakery is NOT verified here; see {@link CatalogPackSelftest}
 * and the design doc. A mismatch would show as a mirrored or rotated texture in game, not as lost geometry.
 *
 * <p>Sprite rule. Atlas width is ASSUMED to be {@link #ATLAS_TEXELS} = 2048, and sprites are 16 texels square. The
 * evidence is indirect: ecologics azalea_planks has 16-texel full faces at whole texels, and 1048 of 1085 sprite
 * origins in create, ecologics and biomesoplenty lie on even texels at 2048 (tolerance 0.02 texel), consistent with
 * a 2048 atlas aligned to 2 texels. The atlas size is not recorded in the catalog and is not verified in-game. A
 * sprite's origin is the minimum UV corner over its baked quads (an estimate: a sprite used only away from its
 * corner gets a larger origin). A block-entity quad resolves to a sprite by an exact UV-box match against a baked
 * quad, else by the sprite whose origin is within 16 texels of the quad's minimum corner. Its element UV is the
 * texel offset from that origin.
 */
public final class CatalogPack {

    /** Namespace of the generated models and items (the pack's own namespace). */
    public static final String NS = "c-imagine";
    /** Directory of the captured block-entity models under the namespace. */
    public static final String BER_PATH = "_ber";
    /** The atlas the block-entity quads sample; other atlases (signs, ...) are not resolvable from blocks.json. */
    public static final String BLOCKS_ATLAS = "minecraft:textures/atlas/blocks.png";
    /** Inferred atlas width in texels (see the class comment). */
    public static final int ATLAS_TEXELS = 2048;
    /** A block sprite is 16 texels square. */
    public static final int SPRITE_TEXELS = 16;
    /** Element coordinates are block coordinates times this (vanilla model units). */
    public static final double UNITS = 16.0;
    /** Tolerance in block units for positions. */
    static final double POS_EPS = 1e-4;
    /** Tolerance in texels for UV. */
    static final double UV_EPS = 1e-3;

    /** Vanilla element bounds in model units; a block-space coordinate outside [-1, 2] cannot be an element. */
    static final double ELEMENT_MIN = -16.0;
    static final double ELEMENT_MAX = 32.0;

    /** Face names by axis and sign: index 2*axis + (0 for negative, 1 for positive). */
    static final String[] FACE = {"west", "east", "down", "up", "north", "south"};

    private CatalogPack() {
    }

    /** The model id of a block entity: {@code c-imagine:_ber/<mod>/<be_type>}. */
    public static String modelId(String beId) {
        int colon = beId.indexOf(':');
        return NS + ":" + BER_PATH + "/" + beId.substring(0, colon) + "/" + beId.substring(colon + 1);
    }

    /** The pack path of the model file of a block entity. */
    public static String modelPath(String beId) {
        return "assets/" + NS + "/models/" + BER_PATH + "/" + beId.replace(':', '/') + ".json";
    }

    /** The pack path of the items/ definition that names the model. */
    public static String itemPath(String beId) {
        return "assets/" + NS + "/items/" + BER_PATH + "/" + beId.replace(':', '/') + ".json";
    }

    /** The items/ definition text for a model id (the item_model key of the display item). */
    public static String itemDefinition(String modelId) {
        JsonObject model = new JsonObject();
        model.addProperty("type", "minecraft:model");
        model.addProperty("model", modelId);
        JsonObject root = new JsonObject();
        root.add("model", model);
        return root + "\n";
    }

    // ------------------------------------------------------------------ sprite index

    /** A block sprite: its name and its origin (minimum corner) in atlas UV. */
    public record Sprite(String name, double u0, double v0) {
    }

    /** The sprite a block-entity quad resolved to, and whether the origin matched a baked box exactly. */
    public record Resolved(String name, double ou, double ov, boolean exactBox) {
    }

    /** Sprite origins and the baked UV boxes, built from baked block quads. */
    public static final class SpriteIndex {
        private final Map<String, double[]> origins;
        private final Map<String, String> boxes;
        private final Map<String, String> byOrigin;

        private SpriteIndex(Map<String, double[]> origins, Map<String, String> boxes, Map<String, String> byOrigin) {
            this.origins = origins;
            this.boxes = boxes;
            this.byOrigin = byOrigin;
        }

        /** Number of sprites with an origin. */
        public int size() {
            return origins.size();
        }

        /** The origin of a sprite in atlas UV, or null. */
        public double[] origin(String sprite) {
            return origins.get(sprite);
        }

        /** Builds an index from a blocks.json object (fixtures and small inputs); large files stream through {@link #reader}. */
        public static SpriteIndex fromBlocks(JsonObject blocks) {
            Builder b = new Builder();
            for (Map.Entry<String, JsonElement> e : blocks.entrySet()) {
                JsonObject entry = e.getValue().getAsJsonObject();
                JsonArray states = entry.has("states") ? entry.getAsJsonArray("states") : new JsonArray();
                for (JsonElement s : states) {
                    JsonArray quads = s.getAsJsonObject().has("quads") ? s.getAsJsonObject().getAsJsonArray("quads") : new JsonArray();
                    for (JsonElement q : quads) {
                        JsonObject qo = q.getAsJsonObject();
                        JsonArray uv = qo.getAsJsonArray("uv");
                        b.addQuad(qo.get("sprite").getAsString(), uv.get(0).getAsDouble(), uv.get(1).getAsDouble(),
                                uv.get(2).getAsDouble(), uv.get(3).getAsDouble());
                    }
                }
            }
            return b.build();
        }

        /** Streams a blocks.json reader into a builder (a 200 MB file is never held as a tree). */
        public static Builder readBlocks(Reader in, Builder into) throws IOException {
            try (JsonReader r = new JsonReader(in)) {
                r.beginObject();
                while (r.hasNext()) {
                    r.nextName();
                    readBlockEntry(r, into);
                }
                r.endObject();
            }
            return into;
        }

        private static void readBlockEntry(JsonReader r, Builder into) throws IOException {
            r.beginObject();
            while (r.hasNext()) {
                if ("states".equals(r.nextName())) {
                    r.beginArray();
                    while (r.hasNext()) {
                        r.beginObject();
                        while (r.hasNext()) {
                            if ("quads".equals(r.nextName())) {
                                readQuads(r, into);
                            } else {
                                r.skipValue();
                            }
                        }
                        r.endObject();
                    }
                    r.endArray();
                } else {
                    r.skipValue();
                }
            }
            r.endObject();
        }

        private static void readQuads(JsonReader r, Builder into) throws IOException {
            r.beginArray();
            while (r.hasNext()) {
                r.beginObject();
                String sprite = null;
                double[] uv = null;
                while (r.hasNext()) {
                    String name = r.nextName();
                    if ("sprite".equals(name)) {
                        sprite = r.nextString();
                    } else if ("uv".equals(name)) {
                        r.beginArray();
                        uv = new double[4];
                        for (int i = 0; i < 4; i++) {
                            uv[i] = r.nextDouble();
                        }
                        r.endArray();
                    } else {
                        r.skipValue();
                    }
                }
                r.endObject();
                if (sprite != null && uv != null) {
                    into.addQuad(sprite, uv[0], uv[1], uv[2], uv[3]);
                }
            }
            r.endArray();
        }

        /** Accumulates baked quads: origins as minimum corners, and exact UV boxes (first name wins). */
        public static final class Builder {
            private final Map<String, double[]> min = new LinkedHashMap<>();
            private final Map<String, String> boxes = new HashMap<>();

            public Builder addQuad(String sprite, double umin, double vmin, double umax, double vmax) {
                double[] m = min.get(sprite);
                if (m == null) {
                    min.put(sprite, new double[] {umin, vmin});
                } else {
                    m[0] = Math.min(m[0], umin);
                    m[1] = Math.min(m[1], vmin);
                }
                boxes.putIfAbsent(boxKey(umin, vmin, umax, vmax), sprite);
                return this;
            }

            public SpriteIndex build() {
                Map<String, double[]> origins = new LinkedHashMap<>();
                Map<String, String> byOrigin = new HashMap<>();
                for (Map.Entry<String, double[]> e : min.entrySet()) {
                    origins.put(e.getKey(), e.getValue().clone());
                    byOrigin.putIfAbsent(originKey(e.getValue()[0] * ATLAS_TEXELS, e.getValue()[1] * ATLAS_TEXELS), e.getKey());
                }
                return new SpriteIndex(origins, new HashMap<>(boxes), byOrigin);
            }
        }

        /**
         * Resolves a block-entity quad's UV box (absolute atlas UV) to a sprite, or null. Exact box first, then the
         * sprite whose 16x16 texel square contains the box's minimum corner.
         */
        public Resolved resolve(double umin, double vmin, double umax, double vmax) {
            String exact = boxes.get(boxKey(umin, vmin, umax, vmax));
            if (exact != null) {
                double[] o = origins.get(exact);
                return new Resolved(exact, Math.round(o[0] * ATLAS_TEXELS), Math.round(o[1] * ATLAS_TEXELS), true);
            }
            double tu = umin * ATLAS_TEXELS;
            double tv = vmin * ATLAS_TEXELS;
            long fu = (long) Math.floor(tu + UV_EPS);
            long fv = (long) Math.floor(tv + UV_EPS);
            for (long ou = fu - (SPRITE_TEXELS - 1); ou <= fu; ou++) {
                for (long ov = fv - (SPRITE_TEXELS - 1); ov <= fv; ov++) {
                    String name = byOrigin.get(ou + "," + ov);
                    if (name != null && tu - ou >= -UV_EPS && tu - ou < SPRITE_TEXELS + UV_EPS
                            && tv - ov >= -UV_EPS && tv - ov < SPRITE_TEXELS + UV_EPS) {
                        return new Resolved(name, ou, ov, false);
                    }
                }
            }
            return null;
        }

        /** The origin texel key used by the index: integer texels, rounded. */
        static String originKey(double tu, double tv) {
            return Math.round(tu) + "," + Math.round(tv);
        }

        static String boxKey(double umin, double vmin, double umax, double vmax) {
            return Math.round(umin * ATLAS_TEXELS * 64) + "," + Math.round(vmin * ATLAS_TEXELS * 64) + ","
                    + Math.round(umax * ATLAS_TEXELS * 64) + "," + Math.round(vmax * ATLAS_TEXELS * 64);
        }
    }

    // ------------------------------------------------------------------ quad conversion

    /** Why a quad converted or did not. */
    public enum Outcome {
        /** Converted; the UV stays inside its sprite. */
        EXACT,
        /** Converted; some UV leaves the 16x16 sprite, where vanilla samples neighbouring atlas texels. */
        UV_OUTSIDE_SPRITE,
        /** Not converted: the plane is not an axis plane (rotated quad). */
        ROTATED,
        /**
         * Not converted: the quad lies in an axis plane and is a rectangle rotated inside that plane (its edges are
         * not along the block axes). Vanilla can express this with an element rotation about the plane normal, whose
         * angle convention is not verified here, so it is counted and not emitted.
         */
        IN_PLANE_ROTATED,
        /** Not converted: the quad is an axis plane but not a rectangle (trapezoid, parallelogram, or worse). */
        NOT_RECTANGLE,
        /** Not converted: the UV is not an axis-aligned rectangle mapping of the quad. */
        UV_NOT_AFFINE,
        /** Not converted: the texture is not on the blocks atlas (signs and others are not in blocks.json). */
        NON_BLOCK_ATLAS,
        /** Not converted: no sprite of the blocks atlas contains the quad's UV box. */
        NO_SPRITE,
        /** Not converted: the element would leave the vanilla element bounds. */
        OUT_OF_RANGE,
        /** Not converted: zero area. */
        DEGENERATE;

        public boolean converted() {
            return this == EXACT || this == UV_OUTSIDE_SPRITE;
        }
    }

    /** One zero-thickness element: from/to in model units, the plane axis, texture key and face uv. */
    public record Element(int axis, double[] from, double[] to, String sprite, double[] uv, int rotation) {
    }

    /** A quad and its outcome; {@code element} is non-null only when converted. */
    public record Converted(Outcome outcome, Element element, Resolved resolved) {
    }

    /**
     * Converts one quad. {@code pos} is four block-space positions, {@code uv} four absolute atlas UVs,
     * {@code atlas} the group's texture.
     */
    public static Converted convertQuad(double[][] pos, double[][] uv, String atlas, SpriteIndex index) {
        if (!atlas.equals(BLOCKS_ATLAS)) {
            return new Converted(Outcome.NON_BLOCK_ATLAS, null, null);
        }
        Plane pl = new Plane();
        Outcome fail = planeOf(pos, pl);
        if (fail != null) {
            return new Converted(fail, null, null);
        }
        double umin = Double.MAX_VALUE, umax = -Double.MAX_VALUE, vmin = Double.MAX_VALUE, vmax = -Double.MAX_VALUE;
        for (double[] t : uv) {
            umin = Math.min(umin, t[0]);
            umax = Math.max(umax, t[0]);
            vmin = Math.min(vmin, t[1]);
            vmax = Math.max(vmax, t[1]);
        }
        Resolved r = index.resolve(umin, vmin, umax, vmax);
        if (r == null) {
            return new Converted(Outcome.NO_SPRITE, null, null);
        }
        // sprite-local texel coordinates of each vertex: the texel offset from the resolved origin
        double[][] local = new double[4][2];
        for (int i = 0; i < 4; i++) {
            local[i][0] = uv[i][0] * ATLAS_TEXELS - r.ou();
            local[i][1] = uv[i][1] * ATLAS_TEXELS - r.ov();
        }
        Converted c = elementOf(pos, pl, local, r.name());
        return c.element() == null ? c : new Converted(c.outcome(), c.element(), r);
    }

    /** An axis-plane rectangle: its axis, the in-plane axes b < c, the bounds, and the corner index of each vertex. */
    static final class Plane {
        int axis;
        int b;
        int c;
        double bMin;
        double bMax;
        double cMin;
        double cMax;
        int[] vk = new int[4];
    }

    /**
     * Geometry of a quad, shared by both conversion paths: null when it is an axis-aligned rectangle in an axis plane
     * (filled into {@code out}), else the reason it is not.
     */
    static Outcome planeOf(double[][] pos, Plane out) {
        int axis = planeAxis(pos);
        if (axis < 0) {
            return degenerateOrRotated(pos);
        }
        int b = (axis + 1) % 3;
        int c = (axis + 2) % 3;
        if (b > c) {
            int t = b;
            b = c;
            c = t;
        }
        double bMin = Double.MAX_VALUE, bMax = -Double.MAX_VALUE, cMin = Double.MAX_VALUE, cMax = -Double.MAX_VALUE;
        for (double[] p : pos) {
            bMin = Math.min(bMin, p[b]);
            bMax = Math.max(bMax, p[b]);
            cMin = Math.min(cMin, p[c]);
            cMax = Math.max(cMax, p[c]);
        }
        if (bMax - bMin < POS_EPS || cMax - cMin < POS_EPS) {
            return Outcome.DEGENERATE;
        }
        boolean[] seen = new boolean[4];
        for (int i = 0; i < 4; i++) {
            int k = cornerOf(pos[i][b], pos[i][c], bMin, bMax, cMin, cMax);
            if (k < 0 || seen[k]) {
                return isInPlaneRectangle(pos, b, c) ? Outcome.IN_PLANE_ROTATED : Outcome.NOT_RECTANGLE;
            }
            seen[k] = true;
            out.vk[i] = k;
        }
        out.axis = axis;
        out.b = b;
        out.c = c;
        out.bMin = bMin;
        out.bMax = bMax;
        out.cMin = cMin;
        out.cMax = cMax;
        return null;
    }

    /**
     * The element of a planed quad whose vertices carry sprite-local UV (units 0..16 per sprite side). Null outcome
     * fields are not used: the result is EXACT or UV_OUTSIDE_SPRITE with an element, or a reason without one.
     */
    static Converted elementOf(double[][] pos, Plane pl, double[][] local, String sprite) {
        // local texture coordinates of each element corner (k), from the vertex that sits on it
        double[][] target = new double[4][2];
        for (int i = 0; i < 4; i++) {
            target[pl.vk[i]][0] = local[i][0];
            target[pl.vk[i]][1] = local[i][1];
        }
        double[] face = matchFace(target);
        if (face == null) {
            return new Converted(Outcome.UV_NOT_AFFINE, null, null);
        }
        double[] from = new double[3];
        double[] to = new double[3];
        from[pl.axis] = to[pl.axis] = pos[0][pl.axis] * UNITS;
        from[pl.b] = pl.bMin * UNITS;
        to[pl.b] = pl.bMax * UNITS;
        from[pl.c] = pl.cMin * UNITS;
        to[pl.c] = pl.cMax * UNITS;
        for (int a = 0; a < 3; a++) {
            if (from[a] < ELEMENT_MIN - POS_EPS || to[a] > ELEMENT_MAX + POS_EPS) {
                return new Converted(Outcome.OUT_OF_RANGE, null, null);
            }
        }
        boolean inside = true;
        for (int i = 0; i < 4; i++) {
            if (target[i][0] < -UV_EPS || target[i][0] > SPRITE_TEXELS + UV_EPS
                    || target[i][1] < -UV_EPS || target[i][1] > SPRITE_TEXELS + UV_EPS) {
                inside = false;
            }
        }
        Outcome out = inside ? Outcome.EXACT : Outcome.UV_OUTSIDE_SPRITE;
        double[] uvOut = {face[0], face[1], face[2], face[3]};
        Element el = new Element(pl.axis, from, to, sprite, uvOut, (int) face[4]);
        return new Converted(out, el, null);
    }

    /** True when the four (B,C) points form a rectangle that is not axis-aligned (parallelogram with a right angle). */
    static boolean isInPlaneRectangle(double[][] pos, int b, int c) {
        double[][] p = new double[4][2];
        for (int i = 0; i < 4; i++) {
            p[i][0] = pos[i][b];
            p[i][1] = pos[i][c];
        }
        boolean parallelogram = Math.abs(p[0][0] + p[2][0] - p[1][0] - p[3][0]) < POS_EPS
                && Math.abs(p[0][1] + p[2][1] - p[1][1] - p[3][1]) < POS_EPS;
        double e1x = p[1][0] - p[0][0], e1y = p[1][1] - p[0][1];
        double e3x = p[3][0] - p[0][0], e3y = p[3][1] - p[0][1];
        double l1 = Math.hypot(e1x, e1y), l3 = Math.hypot(e3x, e3y);
        if (!parallelogram || l1 < POS_EPS || l3 < POS_EPS) {
            return false;
        }
        return Math.abs(e1x * e3x + e1y * e3y) / (l1 * l3) < 1e-3;
    }

    /** The corner index of an element whose (B,C) is the given point, or -1. K = [(bMin,cMin),(bMin,cMax),(bMax,cMax),(bMax,cMin)]. */
    static int cornerOf(double b, double c, double bMin, double bMax, double cMin, double cMax) {
        boolean bLo = Math.abs(b - bMin) < POS_EPS;
        boolean bHi = Math.abs(b - bMax) < POS_EPS;
        boolean cLo = Math.abs(c - cMin) < POS_EPS;
        boolean cHi = Math.abs(c - cMax) < POS_EPS;
        if (bLo && cLo) {
            return 0;
        }
        if (bLo && cHi) {
            return 1;
        }
        if (bHi && cHi) {
            return 2;
        }
        if (bHi && cLo) {
            return 3;
        }
        return -1;
    }

    /** The in-plane texture coordinates of element corner k: C[(k + r) mod 4]; the single definition used everywhere. */
    static double[] corner(double u1, double v1, double u2, double v2, int quarterTurns, int k) {
        double[][] cs = {{u1, v1}, {u1, v2}, {u2, v2}, {u2, v1}};
        return cs[(k + quarterTurns) & 3];
    }

    /**
     * Finds face uv and rotation so that corner k gets target[k] for all k. Returns {u1,v1,u2,v2,quarterTurns}
     * (rotation as quarter turns), or null when no axis-aligned rectangle mapping fits.
     */
    static double[] matchFace(double[][] target) {
        double umin = Math.min(Math.min(target[0][0], target[1][0]), Math.min(target[2][0], target[3][0]));
        double umax = Math.max(Math.max(target[0][0], target[1][0]), Math.max(target[2][0], target[3][0]));
        double vmin = Math.min(Math.min(target[0][1], target[1][1]), Math.min(target[2][1], target[3][1]));
        double vmax = Math.max(Math.max(target[0][1], target[1][1]), Math.max(target[2][1], target[3][1]));
        if (umax - umin < UV_EPS || vmax - vmin < UV_EPS) {
            return null;
        }
        double[] us = {umin, umax};
        double[] vs = {vmin, vmax};
        for (int uo = 0; uo < 2; uo++) {
            for (int vo = 0; vo < 2; vo++) {
                double u1 = us[uo], u2 = us[1 - uo], v1 = vs[vo], v2 = vs[1 - vo];
                for (int r = 0; r < 4; r++) {
                    boolean ok = true;
                    for (int k = 0; k < 4 && ok; k++) {
                        double[] tc = corner(u1, v1, u2, v2, r, k);
                        ok = Math.abs(tc[0] - target[k][0]) < UV_EPS && Math.abs(tc[1] - target[k][1]) < UV_EPS;
                    }
                    if (ok) {
                        return new double[] {u1, v1, u2, v2, r};
                    }
                }
            }
        }
        return null;
    }

    /** The axis whose coordinate is constant over the four points, or -1 (a rotated or degenerate quad). */
    static int planeAxis(double[][] pos) {
        for (int a = 0; a < 3; a++) {
            boolean same = true;
            for (int i = 1; i < 4 && same; i++) {
                same = Math.abs(pos[i][a] - pos[0][a]) < POS_EPS;
            }
            if (same) {
                return a;
            }
        }
        return -1;
    }

    private static Outcome degenerateOrRotated(double[][] pos) {
        double span = 0;
        for (int a = 0; a < 3; a++) {
            double lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE;
            for (double[] p : pos) {
                lo = Math.min(lo, p[a]);
                hi = Math.max(hi, p[a]);
            }
            span = Math.max(span, hi - lo);
        }
        return span < POS_EPS ? Outcome.DEGENERATE : Outcome.ROTATED;
    }

    // ------------------------------------------------------------------ model emission

    /** Face names of a zero-thickness element on an axis: both sides. */
    static String[] facesOf(int axis) {
        return new String[] {FACE[2 * axis], FACE[2 * axis + 1]};
    }

    /** Builds the item model JSON for a list of converted elements (texture keys assigned in first-use order). */
    public static JsonObject model(List<Element> elements) {
        Map<String, String> keyOf = new LinkedHashMap<>();
        JsonArray arr = new JsonArray();
        for (Element e : elements) {
            String key = keyOf.computeIfAbsent(e.sprite(), s -> "s" + keyOf.size());
            JsonObject el = new JsonObject();
            el.add("from", vec(e.from()));
            el.add("to", vec(e.to()));
            JsonObject faces = new JsonObject();
            for (String face : facesOf(e.axis())) {
                JsonObject f = new JsonObject();
                JsonArray uv = new JsonArray();
                for (double x : e.uv()) {
                    uv.add(num(x));
                }
                f.add("uv", uv);
                f.addProperty("texture", "#" + key);
                if (e.rotation() != 0) {
                    f.addProperty("rotation", e.rotation() * 90);
                }
                faces.add(face, f);
            }
            el.add("faces", faces);
            arr.add(el);
        }
        JsonObject textures = new JsonObject();
        for (Map.Entry<String, String> en : keyOf.entrySet()) {
            textures.addProperty(en.getValue(), en.getKey());
        }
        JsonObject root = new JsonObject();
        root.add("textures", textures);
        root.add("elements", arr);
        return root;
    }

    private static JsonArray vec(double[] v) {
        JsonArray a = new JsonArray();
        for (double x : v) {
            a.add(num(x));
        }
        return a;
    }

    /** Six decimals, trailing zeros trimmed: the model files stay readable and reproducible. */
    static double num(double x) {
        return Math.round(x * 1e6) / 1e6 + 0.0;
    }

    // ------------------------------------------------------------------ block entity

    /** Quad counts for one block entity or the whole set. */
    public static final class Counts {
        public int total;
        public final Map<Outcome, Integer> byOutcome = new LinkedHashMap<>();

        public void add(Outcome o) {
            total++;
            byOutcome.merge(o, 1, Integer::sum);
        }

        public int count(Outcome o) {
            return byOutcome.getOrDefault(o, 0);
        }

        public int converted() {
            return count(Outcome.EXACT) + count(Outcome.UV_OUTSIDE_SPRITE);
        }

        public int exact() {
            return count(Outcome.EXACT);
        }

        public void merge(Counts other) {
            total += other.total;
            for (Map.Entry<Outcome, Integer> e : other.byOutcome.entrySet()) {
                byOutcome.merge(e.getKey(), e.getValue(), Integer::sum);
            }
        }
    }

    /** A static source quad as captured: block-space positions, absolute atlas UV, and its texture. */
    public record Source(double[][] pos, double[][] uv, String atlas) {
    }

    /**
     * One block entity converted: its model (null when nothing converted), counts, and per source quad its
     * outcome; {@code converted.get(i)} and {@code sources.get(i)} describe the same quad.
     */
    public record BlockEntityModel(String beId, String modelId, JsonObject model, Counts counts,
                                   List<Converted> converted, List<Source> sources) {
        /** True when some static quad did not convert: the model shows only part of the block entity. */
        public boolean partial() {
            return counts.converted() < counts.total;
        }
    }

    /** Converts every static (class S) quad group of one block-entity entry. */
    public static BlockEntityModel blockEntity(String beId, JsonObject entry, SpriteIndex index) {
        Counts counts = new Counts();
        List<Element> elements = new ArrayList<>();
        List<Converted> converted = new ArrayList<>();
        List<Source> sources = new ArrayList<>();
        if (entry.has("groups")) {
            for (JsonElement ge : entry.getAsJsonArray("groups")) {
                JsonObject g = ge.getAsJsonObject();
                String atlas = g.has("texture") && !g.get("texture").isJsonNull() ? g.get("texture").getAsString() : "";
                for (JsonElement qe : g.getAsJsonArray("quads")) {
                    JsonObject q = qe.getAsJsonObject();
                    if (!"S".equals(q.get("c").getAsString())) {
                        continue;
                    }
                    double[][] pos = new double[4][3];
                    double[][] uv = new double[4][2];
                    JsonArray v = q.getAsJsonArray("v");
                    for (int i = 0; i < 4; i++) {
                        JsonArray vi = v.get(i).getAsJsonArray();
                        pos[i][0] = vi.get(0).getAsDouble();
                        pos[i][1] = vi.get(1).getAsDouble();
                        pos[i][2] = vi.get(2).getAsDouble();
                        uv[i][0] = vi.get(3).getAsDouble();
                        uv[i][1] = vi.get(4).getAsDouble();
                    }
                    Converted c = convertQuad(pos, uv, atlas, index);
                    counts.add(c.outcome());
                    if (c.outcome().converted()) {
                        elements.add(c.element());
                    }
                    converted.add(c);
                    sources.add(new Source(pos, uv, atlas));
                }
            }
        }
        String modelId = modelId(beId);
        JsonObject model = elements.isEmpty() ? null : model(elements);
        return new BlockEntityModel(beId, modelId, model, counts, converted, sources);
    }

    // ------------------------------------------------------------------ re-expansion check

    /**
     * Expands one face of an element from its JSON alone (from/to, face uv, rotation), and returns the four
     * corners in order k = 0..3: {@code [0]} block-space positions and {@code [1]} absolute atlas UVs, where the
     * texture origin is given in texels ({@code ouTexel}, {@code ovTexel}).
     */
    public static double[][][] expandFace(JsonObject element, String faceName, double ouTexel, double ovTexel) {
        double[][][] local = expandLocal(element, faceName);
        double[][] tex = new double[4][2];
        for (int k = 0; k < 4; k++) {
            tex[k][0] = (ouTexel + local[1][k][0]) / ATLAS_TEXELS;
            tex[k][1] = (ovTexel + local[1][k][1]) / ATLAS_TEXELS;
        }
        return new double[][][] {local[0], tex};
    }

    /**
     * Expands one face of an element from its JSON: {@code [0]} block-space positions and {@code [1]} sprite-local
     * UV (units 0..16 per sprite side), corners in order k = 0..3.
     */
    public static double[][][] expandLocal(JsonObject element, String faceName) {
        double[] from = toArr(element.getAsJsonArray("from"));
        double[] to = toArr(element.getAsJsonArray("to"));
        JsonObject face = element.getAsJsonObject("faces").getAsJsonObject(faceName);
        double[] uv = toArr(face.getAsJsonArray("uv"));
        int rot = face.has("rotation") ? face.get("rotation").getAsInt() / 90 : 0;
        int axis = -1;
        for (int a = 0; a < 3; a++) {
            if (from[a] == to[a]) {
                axis = a;
            }
        }
        int b = axis == 0 ? 1 : 0;
        int c = axis == 2 ? 1 : 2;
        double[][] pos = new double[4][3];
        double[][] tex = new double[4][2];
        double[][] kk = {{from[b], from[c]}, {from[b], to[c]}, {to[b], to[c]}, {to[b], from[c]}};
        for (int k = 0; k < 4; k++) {
            pos[k][axis] = from[axis] / UNITS;
            pos[k][b] = kk[k][0] / UNITS;
            pos[k][c] = kk[k][1] / UNITS;
            double[] t = corner(uv[0], uv[1], uv[2], uv[3], rot, k);
            tex[k][0] = t[0];
            tex[k][1] = t[1];
        }
        return new double[][][] {pos, tex};
    }

    static double[] toArr(JsonArray a) {
        double[] out = new double[a.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = a.get(i).getAsDouble();
        }
        return out;
    }

    /**
     * True when every face of the element, expanded from its JSON, reproduces the captured quad: each of the four
     * captured vertices matches a corner in position (within {@link #POS_EPS}) and in absolute atlas UV (within
     * {@link #UV_EPS} texels).
     */
    public static boolean reexpands(JsonObject element, Source src, Resolved r) {
        List<String> faces = faceNames(element);
        if (faces.isEmpty()) {
            return false;
        }
        for (String face : faces) {
            double[][][] ex = expandFace(element, face, r.ou(), r.ov());
            for (int i = 0; i < 4; i++) {
                boolean found = false;
                for (int k = 0; k < 4 && !found; k++) {
                    found = close(src.pos()[i], ex[0][k], POS_EPS)
                            && close(src.uv()[i], ex[1][k], UV_EPS / ATLAS_TEXELS);
                }
                if (!found) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean close(double[] a, double[] b, double eps) {
        for (int i = 0; i < a.length; i++) {
            if (Math.abs(a[i] - b[i]) > eps) {
                return false;
            }
        }
        return true;
    }

    /** Face names of an element in the JSON, for the check. */
    public static List<String> faceNames(JsonObject element) {
        List<String> names = new ArrayList<>();
        for (Map.Entry<String, JsonElement> e : element.getAsJsonObject("faces").entrySet()) {
            names.add(e.getKey());
        }
        return names;
    }
}
