package dev.cim.spin;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Builds the per-axis spin models of a kinetic part from its captured geometry (spin runtime).
 *
 * Input is the part's captured quads (block units, 4 corners each, as in the capture catalog). The
 * quads must form one closed axis-aligned box; anything else is refused. The box is written in 1/16
 * units and turned by quarter turns about the model centre (8,8,8) so that the captured natural spin
 * axis (from the instance data, e.g. Flywheel's rotation axis) maps onto each requested axis. Output
 * paths, all under the namespace {@link #NAMESPACE}:
 * <pre>
 *   assets/c-imagine/models/item/_spin/&lt;ns&gt;/&lt;part&gt;/&lt;axis&gt;.json        geometry, tintindex = element index
 *   assets/c-imagine/items/_spin/&lt;ns&gt;/&lt;part&gt;/&lt;axis&gt;/&lt;rpm&gt;.json    one item definition per integer RPM, with the tints
 * </pre>
 * The item id is {@code c-imagine:_spin/<ns>/<part>/<axis>/<rpm>}. The pivot of every element is the
 * model centre, so all elements of one part must share the spin line through (8,8) on the two
 * perpendicular axes; the generator checks this.
 */
public final class SpinPack {

    public static final String NAMESPACE = "c-imagine";
    public static final String[] AXES = {"x", "y", "z"};

    private SpinPack() {
    }

    /** One box in 1/16 block units, from (inclusive) to (exclusive) corner. */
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
    }

    /**
     * The box that a closed set of axis-aligned quads bounds. Each side of the bounding box must be
     * covered by exactly one quad lying flat on it, and no quad may lie off the sides. Coordinates must
     * be multiples of 1/16 block.
     */
    public static Box boxFromQuads(List<double[][]> quads) {
        if (quads.size() != 6) {
            throw new IllegalArgumentException("a box is 6 quads, got " + quads.size());
        }
        double[] lo = {Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE};
        double[] hi = {-Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
        for (double[][] q : quads) {
            if (q.length != 4) {
                throw new IllegalArgumentException("a quad has 4 corners");
            }
            for (double[] v : q) {
                for (int i = 0; i < 3; i++) {
                    lo[i] = Math.min(lo[i], v[i]);
                    hi[i] = Math.max(hi[i], v[i]);
                }
            }
        }
        boolean[][] covered = new boolean[3][2];
        for (double[][] q : quads) {
            int flatAxis = -1;
            int side = 0;
            for (int i = 0; i < 3 && flatAxis < 0; i++) {
                boolean flat = true;
                for (double[] v : q) {
                    if (v[i] != q[0][i]) {
                        flat = false;
                        break;
                    }
                }
                if (flat) {
                    flatAxis = i;
                    if (q[0][i] == lo[i]) {
                        side = 0;
                    } else if (q[0][i] == hi[i]) {
                        side = 1;
                    } else {
                        throw new IllegalArgumentException("quad is flat inside the box");
                    }
                }
            }
            if (flatAxis < 0) {
                throw new IllegalArgumentException("quad is not axis-aligned");
            }
            if (covered[flatAxis][side]) {
                throw new IllegalArgumentException("two quads on the same side");
            }
            covered[flatAxis][side] = true;
        }
        for (boolean[] c : covered) {
            if (!c[0] || !c[1]) {
                throw new IllegalArgumentException("the quads do not close a box");
            }
        }
        int[] from = new int[3];
        int[] to = new int[3];
        for (int i = 0; i < 3; i++) {
            from[i] = toSixteenths(lo[i]);
            to[i] = toSixteenths(hi[i]);
        }
        return new Box(from, to);
    }

    private static int toSixteenths(double v) {
        double s = v * 16.0;
        if (Math.abs(s - Math.rint(s)) > 1e-6) {
            throw new IllegalArgumentException("coordinate " + v + " is not a multiple of 1/16 block");
        }
        return (int) Math.rint(s);
    }

    /**
     * Turns the box so that axis {@code from} maps onto axis {@code to} (both 0..2), with a proper
     * rotation of 90 degrees about the model centre (8,8,8). Same-axis is the identity.
     */
    public static Box rotateAxis(Box b, int from, int to) {
        if (from == to) {
            return b;
        }
        int[][] m = quarterTurn(from, to);
        int[] lo = new int[3];
        int[] hi = new int[3];
        for (int r = 0; r < 3; r++) {
            int sLo = 8;
            int sHi = 8;
            for (int c = 0; c < 3; c++) {
                int k = m[r][c];
                if (k > 0) {
                    sLo += b.from()[c] - 8;
                    sHi += b.to()[c] - 8;
                } else if (k < 0) {
                    sLo += 8 - b.to()[c];
                    sHi += 8 - b.from()[c];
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
        // Columns: image of e_from is s * e_to, image of e_to is -s * e_from, image of e_w is e_w.
        m[to][from] = s;
        m[from][to] = -s;
        m[w][w] = 1;
        return m;
    }

    /** The item id of one spin item. {@code part} is "namespace/path" (for example "create/shaft"). */
    public static String itemId(String part, int axis, int rpm) {
        return NAMESPACE + ":_spin/" + part + "/" + AXES[axis] + "/" + rpm;
    }

    /** The model id of one part and axis (no namespace prefix on the path, as the item definitions use it). */
    public static String modelId(String part, int axis) {
        return NAMESPACE + ":item/_spin/" + part + "/" + AXES[axis];
    }

    /**
     * The files of one part: the geometry model for each axis, and an item definition for each integer
     * RPM in {@code rpmMin..rpmMax}, carrying that speed in the tints. {@code pivot} is the captured
     * rotation centre in 1/16 block (the instance data's pivot minus the block origin); the box centre
     * on the two perpendicular axes must equal it, or the part is refused. {@code texture} is supplied by
     * the caller (from the mod's model JSON); {@code faceTextures} has one id per face in the order down,
     * up, north, south, west, east.
     */
    public static Map<String, byte[]> files(String part, Box box, int naturalAxis, int[] pivot,
            String[] faceTextures, int rpmMin, int rpmMax) {
        TreeMap<String, byte[]> out = new TreeMap<>();
        for (int axis = 0; axis < 3; axis++) {
            Box b = rotateAxis(box, naturalAxis, axis);
            int[] perp = perpendicular(axis);
            for (int a : perp) {
                if (b.from()[a] + b.to()[a] != 2 * pivot[a]) {
                    throw new IllegalArgumentException("box centre is not the pivot on axis " + AXES[a]);
                }
            }
            int p = b.to()[perp[0]] - b.from()[perp[0]];
            int q = b.to()[perp[1]] - b.from()[perp[1]];
            if (p % 2 != 0 || q % 2 != 0) {
                throw new IllegalArgumentException("perpendicular sizes must be even (1/16 units)");
            }
            if (p / 2 > 15 || q / 2 > 15) {
                throw new IllegalArgumentException("half extent above 15/16 block is not representable");
            }
            String modelPath = "assets/" + NAMESPACE + "/models/item/_spin/" + part + "/" + AXES[axis] + ".json";
            out.put(modelPath, modelJson(b, faceTextures).getBytes(StandardCharsets.UTF_8));
            for (int rpm = rpmMin; rpm <= rpmMax; rpm++) {
                int tint = SpinTint.encode(axis, rpm, p / 2, q / 2);
                String itemPath = "assets/" + NAMESPACE + "/items/_spin/" + part + "/" + AXES[axis] + "/" + rpm + ".json";
                out.put(itemPath, itemJson(modelId(part, axis), tint).getBytes(StandardCharsets.UTF_8));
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

    static String modelJson(Box b, String[] faceTextures) {
        if (faceTextures.length != 6) {
            throw new IllegalArgumentException("need six face textures");
        }
        StringBuilder sb = new StringBuilder();
        sb.append("{\n  \"elements\": [\n    {\"from\": [")
                .append(b.from()[0]).append(", ").append(b.from()[1]).append(", ").append(b.from()[2])
                .append("], \"to\": [").append(b.to()[0]).append(", ").append(b.to()[1]).append(", ")
                .append(b.to()[2]).append("], \"faces\": {");
        String[] faces = {"down", "up", "north", "south", "west", "east"};
        for (int f = 0; f < faces.length; f++) {
            sb.append('"').append(faces[f]).append("\": {\"texture\": \"").append(faceTextures[f])
                    .append("\", \"tintindex\": 0}");
            if (f < faces.length - 1) {
                sb.append(", ");
            }
        }
        sb.append("}}\n  ]\n}\n");
        return sb.toString();
    }

    static String itemJson(String model, int tint) {
        return "{\n  \"model\": {\n    \"type\": \"minecraft:model\",\n    \"model\": \"" + model
                + "\",\n    \"tints\": [\n      {\"type\": \"minecraft:constant\", \"value\": " + tint
                + "}\n    ]\n  }\n}\n";
    }
}
