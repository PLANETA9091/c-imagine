package dev.cim.spin;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Builds the spin models of a kinetic part from its captured geometry (spin runtime).
 *
 * The captured quads are partitioned into closed axis-aligned boxes ({@link #partition}); the boxes of
 * one part must all sit on one spin line (their centres on the two perpendicular axes equal the
 * captured pivot). Each box is one element with its own tint, so elements may differ in half extents.
 * The boxes are turned by quarter turns about the model centre (8,8,8) so the captured natural axis maps
 * onto each requested axis. Pack paths, under the namespace {@link #NAMESPACE}:
 * <pre>
 *   assets/c-imagine/models/item/_spin/&lt;ns&gt;/&lt;part&gt;/&lt;axis&gt;.json      geometry, tintindex = element index
 *   assets/c-imagine/items/_spin/&lt;ns&gt;/&lt;part&gt;/&lt;axis&gt;/&lt;rpm&gt;.json  one item definition per integer RPM, tints per element
 * </pre>
 */
public final class SpinPack {

    public static final String NAMESPACE = "c-imagine";
    public static final String[] AXES = {"x", "y", "z"};
    /** Units per block (1/64). The model centre is CENTRE on each axis. */
    public static final int UNITS_PER_BLOCK = 64;
    public static final int CENTRE = 32;
    public static final String[] FACES = {"down", "up", "north", "south", "west", "east"};

    private SpinPack() {
    }

    /** One box in 1/64 block units, from (inclusive) to (exclusive) corner. */
    public record Box(int[] from, int[] to) {
        public Box {
            if (from.length != 3 || to.length != 3) {
                throw new IllegalArgumentException("a box needs 3 coordinates");
            }
            for (int i = 0; i < 3; i++) {
                if (to[i] <= from[i]) {
                    throw new IllegalArgumentException("empty box on axis " + i);
                }
            }
        }

        /** Stable text key, for comparing box sets. */
        public String key() {
            return Arrays.toString(from) + Arrays.toString(to);
        }
    }

    /** Boxes found in a quad set, and the reason the set is not fully boxes (null when it is). */
    public record Partition(List<Box> boxes, String refusal) {
    }

    /** Partitions quads (block units, 4 corners each) into closed axis-aligned boxes, or says why not. */
    public static Partition partition(List<double[][]> quads) {
        int n = quads.size();
        List<String> keys = new ArrayList<>(n);
        List<Flat> flats = new ArrayList<>(n);
        try {
            for (double[][] q : quads) {
                Flat f = flatOf(q);
                flats.add(f);
                keys.add(f.key());
            }
        } catch (IllegalArgumentException e) {
            return new Partition(List.of(), e.getMessage());
        }
        boolean[] used = new boolean[n];
        List<Box> boxes = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            if (used[i]) {
                continue;
            }
            Flat a = flats.get(i);
            int partner = -1;
            for (int j = 0; j < n && partner < 0; j++) {
                Flat b = flats.get(j);
                if (j != i && !used[j] && b.axis == a.axis && b.coord != a.coord
                        && Arrays.equals(b.lo, a.lo) && Arrays.equals(b.hi, a.hi)) {
                    partner = j;
                }
            }
            if (partner < 0) {
                return new Partition(boxes, "quad " + i + " has no opposite face of equal size");
            }
            Box box = boxOf(a, flats.get(partner));
            // The six faces of the box, each matched to a distinct unused quad.
            boolean[] claimed = new boolean[n];
            int[] members = new int[6];
            int m = 0;
            for (int ax = 0; ax < 3; ax++) {
                for (int side = 0; side < 2; side++) {
                    String want = faceKey(box, ax, side);
                    int found = -1;
                    for (int j = 0; j < n && found < 0; j++) {
                        if (!used[j] && !claimed[j] && keys.get(j).equals(want)) {
                            found = j;
                        }
                    }
                    if (found < 0) {
                        return new Partition(boxes, "box at " + box.key() + " lacks a face on axis " + AXES[ax]);
                    }
                    claimed[found] = true;
                    members[m++] = found;
                }
            }
            for (int j : members) {
                used[j] = true;
            }
            boxes.add(box);
        }
        return new Partition(boxes, null);
    }

    /** The single box of a closed set of exactly six quads, or IllegalArgumentException. */
    public static Box boxFromQuads(List<double[][]> quads) {
        Partition p = partition(quads);
        if (p.refusal() != null || p.boxes().size() != 1 || quads.size() != 6) {
            throw new IllegalArgumentException(p.refusal() != null ? p.refusal() : "not a single box");
        }
        return p.boxes().get(0);
    }

    /** One axis-aligned quad: flat on {@code axis} at {@code coord}, spanning lo..hi on the other two axes (sorted). */
    private record Flat(int axis, int coord, int[] lo, int[] hi) {
        String key() {
            return axis + "|" + coord + "|" + Arrays.toString(lo) + Arrays.toString(hi);
        }
    }

    private static Flat flatOf(double[][] q) {
        if (q.length != 4) {
            throw new IllegalArgumentException("a quad has 4 corners");
        }
        int flat = -1;
        for (int ax = 0; ax < 3; ax++) {
            boolean same = true;
            for (double[] v : q) {
                same &= units(v[ax]) == units(q[0][ax]);
            }
            if (same) {
                if (flat >= 0) {
                    throw new IllegalArgumentException("degenerate quad");
                }
                flat = ax;
            }
        }
        if (flat < 0) {
            throw new IllegalArgumentException("quad is not axis-aligned");
        }
        int[] others = others(flat);
        int[] lo = new int[2];
        int[] hi = new int[2];
        for (int k = 0; k < 2; k++) {
            int mn = Integer.MAX_VALUE;
            int mx = Integer.MIN_VALUE;
            for (double[] v : q) {
                int c = units(v[others[k]]);
                mn = Math.min(mn, c);
                mx = Math.max(mx, c);
            }
            lo[k] = mn;
            hi[k] = mx;
        }
        // The four corners must be the four corners of that rectangle.
        java.util.Set<String> corners = new java.util.HashSet<>();
        for (double[] v : q) {
            corners.add(units(v[others[0]]) + "," + units(v[others[1]]));
        }
        if (corners.size() != 4 || lo[0] == hi[0] || lo[1] == hi[1]) {
            throw new IllegalArgumentException("quad is not a rectangle");
        }
        return new Flat(flat, units(q[0][flat]), lo, hi);
    }

    /** The box two opposite flat quads bound. */
    private static Box boxOf(Flat a, Flat b) {
        int[] from = new int[3];
        int[] to = new int[3];
        int[] others = others(a.axis);
        from[a.axis] = Math.min(a.coord, b.coord);
        to[a.axis] = Math.max(a.coord, b.coord);
        for (int k = 0; k < 2; k++) {
            from[others[k]] = a.lo[k];
            to[others[k]] = a.hi[k];
        }
        return new Box(from, to);
    }

    /** The key of a box face (axis, side 0 = min or 1 = max) as a flat quad would carry it. */
    private static String faceKey(Box b, int ax, int side) {
        int[] others = others(ax);
        int[] lo = {b.from()[others[0]], b.from()[others[1]]};
        int[] hi = {b.to()[others[0]], b.to()[others[1]]};
        int coord = side == 0 ? b.from()[ax] : b.to()[ax];
        return ax + "|" + coord + "|" + Arrays.toString(lo) + Arrays.toString(hi);
    }

    static int[] others(int axis) {
        return perpendicular(axis);
    }

    /** Coordinates are kept in 1/64 block units (CENTRE is the model centre, 32). Float noise snaps; 1/128 does not. */
    private static int units(double v) {
        double s = v * UNITS_PER_BLOCK;
        if (Math.abs(s - Math.rint(s)) > 1e-3) {
            throw new IllegalArgumentException("coordinate " + v + " is not on the 1/64 block grid");
        }
        return (int) Math.rint(s);
    }

    /**
     * Turns the boxes so that axis {@code from} maps onto axis {@code to}, by a proper 90-degree rotation about
     * the model centre (8,8,8). Same axis is the identity.
     */
    public static Box rotateAxis(Box b, int from, int to) {
        if (from == to) {
            return b;
        }
        int[][] m = quarterTurn(from, to);
        int[] lo = new int[3];
        int[] hi = new int[3];
        for (int r = 0; r < 3; r++) {
            int sLo = CENTRE;
            int sHi = CENTRE;
            for (int c = 0; c < 3; c++) {
                int k = m[r][c];
                if (k > 0) {
                    sLo += b.from()[c] - CENTRE;
                    sHi += b.to()[c] - CENTRE;
                } else if (k < 0) {
                    sLo += CENTRE - b.to()[c];
                    sHi += CENTRE - b.from()[c];
                }
            }
            lo[r] = Math.min(sLo, sHi);
            hi[r] = Math.max(sLo, sHi);
        }
        return new Box(lo, hi);
    }

    /** Signed permutation matrix of a proper 90-degree rotation taking unit axis {@code from} to {@code to}. */
    public static int[][] quarterTurn(int from, int to) {
        if (from == to) {
            int[][] id = new int[3][3];
            id[0][0] = 1;
            id[1][1] = 1;
            id[2][2] = 1;
            return id;
        }
        // Rotation about the third axis w; the sign makes (from, to, w) a right-handed turn.
        int w = 3 - from - to;
        int[][] m = new int[3][3];
        int s = ((to - from + 3) % 3 == 1) ? 1 : -1;
        m[to][from] = s;
        m[from][to] = -s;
        m[w][w] = 1;
        return m;
    }

    /** The item id of one spin item. {@code part} is "namespace/path" (for example "create/shaft"). */
    public static String itemId(String part, int axis, int rpm) {
        return NAMESPACE + ":_spin/" + part + "/" + AXES[axis] + "/" + rpm;
    }

    /** The model id of one part and axis. */
    public static String modelId(String part, int axis) {
        return NAMESPACE + ":item/_spin/" + part + "/" + AXES[axis];
    }

    /**
     * The files of one part. {@code boxes} are its elements, {@code faceTextures[i]} the six face textures
     * of element i (down, up, north, south, west, east). {@code pivot} is the captured rotation centre in
     * 1/16 block; every element's centre on the two perpendicular axes must equal it, or the part is refused.
     * One item definition per integer RPM in {@code rpmMin..rpmMax} carries each element's tint.
     */
    public static Map<String, byte[]> files(String part, List<Box> boxes, List<String[]> faceTextures,
            int naturalAxis, int[] pivot, int rpmMin, int rpmMax) {
        if (boxes.isEmpty() || boxes.size() != faceTextures.size()) {
            throw new IllegalArgumentException("one face texture set per box");
        }
        TreeMap<String, byte[]> out = new TreeMap<>();
        for (int axis = 0; axis < 3; axis++) {
            List<Box> rotated = new ArrayList<>();
            int[][] halves = new int[boxes.size()][2];
            for (int i = 0; i < boxes.size(); i++) {
                Box b = rotateAxis(boxes.get(i), naturalAxis, axis);
                int[] perp = perpendicular(axis);
                for (int a : perp) {
                    if (b.from()[a] + b.to()[a] != 2 * pivot[a]) {
                        throw new IllegalArgumentException("element " + i + " centre is not the pivot on axis " + AXES[a]);
                    }
                }
                int p = b.to()[perp[0]] - b.from()[perp[0]];
                int q = b.to()[perp[1]] - b.from()[perp[1]];
                if (p % 2 != 0 || q % 2 != 0) {
                    throw new IllegalArgumentException("element " + i + " perpendicular sizes must be even (1/64 units)");
                }
                if (p / 2 > SpinTint.EXTENT_MAX || q / 2 > SpinTint.EXTENT_MAX) {
                    throw new IllegalArgumentException("element " + i + " half extent above 63/64 block");
                }
                halves[i] = new int[] {p / 2, q / 2};
                rotated.add(b);
            }
            String modelPath = "assets/" + NAMESPACE + "/models/item/_spin/" + part + "/" + AXES[axis] + ".json";
            out.put(modelPath, modelJson(rotated, faceTextures).getBytes(StandardCharsets.UTF_8));
            for (int rpm = rpmMin; rpm <= rpmMax; rpm++) {
                List<Integer> tints = new ArrayList<>();
                for (int[] h : halves) {
                    tints.add(SpinTint.encode(axis, rpm, h[0], h[1]));
                }
                String itemPath = "assets/" + NAMESPACE + "/items/_spin/" + part + "/" + AXES[axis] + "/" + rpm + ".json";
                out.put(itemPath, itemJson(modelId(part, axis), tints).getBytes(StandardCharsets.UTF_8));
            }
        }
        return out;
    }

    static int[] perpendicular(int axis) {
        return switch (axis) {
            case 0 -> new int[] {1, 2};
            case 1 -> new int[] {0, 2};
            default -> new int[] {0, 1};
        };
    }

    /**
     * The model JSON. Textures go through per-element, per-face variables ("e0_down" and so on), as vanilla models
     * do: direct texture paths on faces were reported as missing by the 26.3 loader (live check, 2026-12-05).
     */
    static String modelJson(List<Box> boxes, List<String[]> faceTextures) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\n  \"textures\": {\n");
        for (int i = 0; i < boxes.size(); i++) {
            String[] tex = faceTextures.get(i);
            if (tex.length != 6) {
                throw new IllegalArgumentException("need six face textures");
            }
            for (int f = 0; f < FACES.length; f++) {
                sb.append("    \"e").append(i).append('_').append(FACES[f]).append("\": \"").append(tex[f]).append("\",\n");
            }
        }
        // "particle" is required by the 26.3 loader (a model without it reports every texture as missing).
        sb.append("    \"particle\": \"").append(faceTextures.get(0)[2]).append("\"\n  },\n  \"elements\": [\n");
        for (int i = 0; i < boxes.size(); i++) {
            Box b = boxes.get(i);
            sb.append("    {\"from\": [").append(model(b.from()[0])).append(", ").append(model(b.from()[1])).append(", ")
                    .append(model(b.from()[2])).append("], \"to\": [").append(model(b.to()[0])).append(", ")
                    .append(model(b.to()[1])).append(", ").append(model(b.to()[2])).append("], \"faces\": {");
            for (int f = 0; f < FACES.length; f++) {
                sb.append('"').append(FACES[f]).append("\": {\"texture\": \"#e").append(i).append('_').append(FACES[f])
                        .append("\", \"tintindex\": ").append(i).append('}');
                if (f < FACES.length - 1) {
                    sb.append(", ");
                }
            }
            sb.append("}}");
            sb.append(i < boxes.size() - 1 ? ",\n" : "\n");
        }
        sb.append("  ]\n}\n");
        return sb.toString();
    }

    /** A coordinate in model units (1/16 block) from 1/64-block units; exact, as a decimal. */
    static String model(int units) {
        return Double.toString(units / 4.0);
    }

    static String itemJson(String model, List<Integer> tints) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\n  \"model\": {\n    \"type\": \"minecraft:model\",\n    \"model\": \"").append(model)
                .append("\",\n    \"tints\": [\n");
        for (int i = 0; i < tints.size(); i++) {
            sb.append("      {\"type\": \"minecraft:constant\", \"value\": ").append(tints.get(i)).append('}');
            sb.append(i < tints.size() - 1 ? ",\n" : "\n");
        }
        sb.append("    ]\n  }\n}\n");
        return sb.toString();
    }
}
