import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Writes a cimtest item model and item definition for one or more axis-aligned boxes that spin
 * about a shared axis (stage 3, live check 3). Pure Java, no dependencies.
 *
 * Tint encoding. Each element (box) gets its own tint, and its faces use tintindex = element index,
 * so the item definition needs one "minecraft:constant" tint per element. The 24-bit RGB value is:
 *
 *   R[7:0]  marker byte: 0xE5 = spin (production shader). 0xE6 = negative control: the production
 *           shader does not decode it; only the test pack (negctl-pack, gen-negctl-pack.sh) does.
 *   G[7:4]  0xA, the second half of the 12-bit marker (R and G[7:4] together)
 *   G[3:2]  spin axis: 0 = X, 1 = Y, 2 = Z (3 is invalid, treated as unmarked)
 *   G[1:0]  RPM index into RPM_TABLE (the shader holds the same table)
 *   B[7:4]  half extent along the first axis perpendicular to the spin axis, in 1/16 block (0..15)
 *   B[3:0]  half extent along the second perpendicular axis, in 1/16 block (0..15)
 *
 * The first perpendicular axis is the lower-indexed one (X before Y before Z). The pivot of each
 * element is its own centre, so all elements of one item must share the same spin line (equal
 * centre on both perpendicular axes). Element sizes along those axes must be even in 1/16 units.
 *
 * Display rule. A spin item must be shown by a display with identity rotation and scale (translation
 * only); the shader assumes the pose is translation plus the PI flip about Y, nothing else. Facing
 * and size are therefore baked into the model with --rot-y (quarter turns about the model centre
 * (8,8,8), applied first) and --scale (factor about the model centre, applied second; the result
 * must be whole 1/16 units). Each variant is a separate generated model.
 *
 * Usage:
 *   java SpinModelGen.java --pack DIR --name NAME --axis x|y|z --rpm INDEX [--variant spin|negative]
 *        [--rot-y 0..3] [--scale F] --box x0,y0,z0,x1,y1,z1 [--tex north=minecraft:block/red_wool,...]
 *        [--box ...]
 *   java SpinModelGen.java --pack DIR --name NAME --unmarked --box ... [--tex ...]
 *   java SpinModelGen.java --print-glsl-sign-table
 * Coordinates are in 1/16 block (model units). --tex applies to the box given just before it;
 * faces without a --tex use minecraft:block/oak_planks.
 */
public final class SpinModelGen {

    public static final int MARKER_SPIN = 0xE5;
    public static final int MARKER_NEGATIVE = 0xE6;
    public static final int MARKER_NIBBLE = 0xA;
    public static final double[] RPM_TABLE = {32.0, -32.0, 64.0, 16.0};
    public static final String[] AXIS_NAMES = {"x", "y", "z"};
    public static final String[] FACE_NAMES = {"down", "up", "north", "south", "west", "east"};
    public static final String DEFAULT_TEXTURE = "minecraft:block/oak_planks";

    /**
     * Vanilla FaceInfo corner table (26.3, FaceInfo.<clinit>). For each Direction ordinal (down, up,
     * north, south, west, east) and stream corner k, the sign of each element coordinate relative to
     * the element centre: -1 = MIN, +1 = MAX, in x, y, z order.
     */
    public static final int[][][] FACE_INFO = {
            {{-1, -1, +1}, {-1, -1, -1}, {+1, -1, -1}, {+1, -1, +1}},  // down
            {{-1, +1, -1}, {-1, +1, +1}, {+1, +1, +1}, {+1, +1, -1}},  // up
            {{+1, +1, -1}, {+1, -1, -1}, {-1, -1, -1}, {-1, +1, -1}},  // north
            {{-1, +1, +1}, {-1, -1, +1}, {+1, -1, +1}, {+1, +1, +1}},  // south
            {{-1, +1, -1}, {-1, -1, -1}, {-1, -1, +1}, {-1, +1, +1}},  // west
            {{+1, +1, +1}, {+1, -1, +1}, {+1, -1, -1}, {+1, +1, -1}},  // east
    };

    private SpinModelGen() {
    }

    /** Returns the packed 24-bit tint value for one element. */
    public static int encodeTint(boolean negativeControl, int axis, int rpmIndex, int halfP, int halfQ) {
        if (axis < 0 || axis > 2) {
            throw new IllegalArgumentException("axis must be 0..2: " + axis);
        }
        if (rpmIndex < 0 || rpmIndex > 3) {
            throw new IllegalArgumentException("rpm index must be 0..3: " + rpmIndex);
        }
        if (halfP < 0 || halfP > 15 || halfQ < 0 || halfQ > 15) {
            throw new IllegalArgumentException("half extents must be 0..15 (1/16 block): " + halfP + ", " + halfQ);
        }
        int r = negativeControl ? MARKER_NEGATIVE : MARKER_SPIN;
        int g = (MARKER_NIBBLE << 4) | (axis << 2) | rpmIndex;
        int b = (halfP << 4) | halfQ;
        return (r << 16) | (g << 8) | b;
    }

    /** Decoded tint, or null when the colour is not a spin marker. */
    public record Tint(boolean negativeControl, int axis, int rpmIndex, int halfP, int halfQ) {
    }

    public static Tint decodeTint(int rgb) {
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        if ((g >> 4) != MARKER_NIBBLE) {
            return null;
        }
        if (r != MARKER_SPIN && r != MARKER_NEGATIVE) {
            return null;
        }
        int axis = (g >> 2) & 3;
        if (axis == 3) {
            return null;
        }
        return new Tint(r == MARKER_NEGATIVE, axis, g & 3, b >> 4, b & 15);
    }

    /**
     * Rotates a box by quarter turns about Y through the model centre (8,8,8), with the same
     * right-handed sense as the spin. Faces keep their names (a face is named by its new side).
     */
    public static Element rotateY(Element e, int quarterTurns) {
        int q = ((quarterTurns % 4) + 4) % 4;
        if (q == 0) {
            return e;
        }
        int[] mn = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE};
        int[] mx = {Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        for (int cx : new int[]{e.from()[0], e.to()[0]}) {
            for (int cy : new int[]{e.from()[1], e.to()[1]}) {
                for (int cz : new int[]{e.from()[2], e.to()[2]}) {
                    int x = cx - 8;
                    int z = cz - 8;
                    int xr;
                    int zr;
                    switch (q) {
                        case 1 -> {
                            xr = z;
                            zr = -x;
                        }
                        case 2 -> {
                            xr = -x;
                            zr = -z;
                        }
                        default -> {
                            xr = -z;
                            zr = x;
                        }
                    }
                    int[] p = {xr + 8, cy, zr + 8};
                    for (int i = 0; i < 3; i++) {
                        mn[i] = Math.min(mn[i], p[i]);
                        mx[i] = Math.max(mx[i], p[i]);
                    }
                }
            }
        }
        return new Element(mn, mx, e.faceTextures());
    }

    /**
     * Scales a box by a factor about the model centre (8,8,8), the point the display centres on, so
     * the scaled item stays centred like the original. The result must be whole 1/16 units, so the
     * factor has to fit the geometry (for example 0.5 for coordinates that are even about 8).
     */
    public static Element scale(Element e, double factor) {
        int[] from = new int[3];
        int[] to = new int[3];
        for (int i = 0; i < 3; i++) {
            double a = 8 + (e.from()[i] - 8) * factor;
            double b = 8 + (e.to()[i] - 8) * factor;
            if (a != Math.rint(a) || b != Math.rint(b)) {
                throw new IllegalArgumentException("scale " + factor + " gives non-integer 1/16 coordinates");
            }
            from[i] = (int) a;
            to[i] = (int) b;
        }
        return new Element(from, to, e.faceTextures());
    }

    /** The two axes perpendicular to the spin axis, lower index first. */
    public static int[] perpendicularAxes(int axis) {
        switch (axis) {
            case 0:
                return new int[]{1, 2};
            case 1:
                return new int[]{0, 2};
            case 2:
                return new int[]{0, 1};
            default:
                throw new IllegalArgumentException("axis must be 0..2: " + axis);
        }
    }

    /** One box in 1/16 block units. faceTextures has one entry per FACE_NAMES index. */
    public record Element(int[] from, int[] to, String[] faceTextures) {
        public Element {
            if (from.length != 3 || to.length != 3) {
                throw new IllegalArgumentException("from and to need 3 coordinates");
            }
            for (int i = 0; i < 3; i++) {
                if (to[i] <= from[i]) {
                    throw new IllegalArgumentException("to must be greater than from on axis " + i);
                }
            }
            if (faceTextures.length != 6) {
                throw new IllegalArgumentException("need 6 face textures");
            }
        }

        public int[] centre2() {
            return new int[]{from[0] + to[0], from[1] + to[1], from[2] + to[2]};
        }
    }

    /** Builds the spin tints for the elements of one item and checks the constraints. */
    public static List<Integer> tintsFor(List<Element> elements, int axis, int rpmIndex, boolean negativeControl) {
        int[] perp = perpendicularAxes(axis);
        List<Integer> tints = new ArrayList<>();
        int[] refCentre = null;
        for (Element e : elements) {
            int[] c = e.centre2();
            int[] pc = {c[perp[0]], c[perp[1]]};
            if (refCentre == null) {
                refCentre = pc;
            } else if (refCentre[0] != pc[0] || refCentre[1] != pc[1]) {
                throw new IllegalArgumentException("elements must share the spin line: centre " + refCentre[0]
                        + "," + refCentre[1] + " vs " + pc[0] + "," + pc[1]);
            }
            int sizeP = e.to()[perp[0]] - e.from()[perp[0]];
            int sizeQ = e.to()[perp[1]] - e.from()[perp[1]];
            if (sizeP % 2 != 0 || sizeQ % 2 != 0) {
                throw new IllegalArgumentException("sizes along the perpendicular axes must be even (1/16 units)");
            }
            if (sizeP / 2 > 15 || sizeQ / 2 > 15) {
                throw new IllegalArgumentException("half extent above 15/16 block is not representable");
            }
            tints.add(encodeTint(negativeControl, axis, rpmIndex, sizeP / 2, sizeQ / 2));
        }
        return tints;
    }

    /** The model JSON for the elements. Marked items tint each element by its index. */
    public static String modelJson(List<Element> elements, boolean marked) {
        StringBuilder sb = new StringBuilder();
        // Textures go through per-element, per-face variables (#e<i>_<face>), as the vanilla models
        // do. Direct paths on faces were reported as missing by the 26.3 loader.
        sb.append("{\n  \"textures\": {\n");
        for (int i = 0; i < elements.size(); i++) {
            for (int f = 0; f < FACE_NAMES.length; f++) {
                String tex = elements.get(i).faceTextures()[f] == null ? DEFAULT_TEXTURE
                        : elements.get(i).faceTextures()[f];
                sb.append("    \"e").append(i).append("_").append(FACE_NAMES[f]).append("\": \"").append(tex)
                        .append("\",\n");
            }
        }
        sb.append("    \"particle\": \"").append(DEFAULT_TEXTURE).append("\"\n  },\n");
        sb.append("  \"elements\": [\n");
        for (int i = 0; i < elements.size(); i++) {
            Element e = elements.get(i);
            sb.append("    {\"from\": [").append(e.from()[0]).append(", ").append(e.from()[1]).append(", ")
                    .append(e.from()[2]).append("], \"to\": [").append(e.to()[0]).append(", ")
                    .append(e.to()[1]).append(", ").append(e.to()[2]).append("], \"faces\": {");
            for (int f = 0; f < FACE_NAMES.length; f++) {
                sb.append("\"").append(FACE_NAMES[f]).append("\": {\"texture\": \"#e").append(i).append("_")
                        .append(FACE_NAMES[f]).append("\"");
                if (marked) {
                    sb.append(", \"tintindex\": ").append(i);
                }
                sb.append("}");
                if (f < FACE_NAMES.length - 1) {
                    sb.append(", ");
                }
            }
            sb.append("}}");
            if (i < elements.size() - 1) {
                sb.append(",");
            }
            sb.append("\n");
        }
        sb.append("  ]\n}\n");
        return sb.toString();
    }

    /** The item definition JSON. The tints list is in element order. */
    public static String itemJson(String modelId, List<Integer> tints) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\n  \"model\": {\n    \"type\": \"minecraft:model\",\n    \"model\": \"").append(modelId).append("\"");
        if (tints != null) {
            sb.append(",\n    \"tints\": [\n");
            for (int i = 0; i < tints.size(); i++) {
                sb.append("      {\"type\": \"minecraft:constant\", \"value\": ").append(tints.get(i)).append("}");
                if (i < tints.size() - 1) {
                    sb.append(",");
                }
                sb.append("\n");
            }
            sb.append("    ]");
        }
        sb.append("\n  }\n}\n");
        return sb.toString();
    }

    /** GLSL lines for the corner sign table, indexed face * 4 + corner (ivec3 of -1 or +1). */
    public static String glslSignTable() {
        StringBuilder sb = new StringBuilder();
        for (int f = 0; f < 6; f++) {
            sb.append("    ");
            for (int k = 0; k < 4; k++) {
                int[] s = FACE_INFO[f][k];
                sb.append(String.format("ivec3(%2d, %2d, %2d)", s[0], s[1], s[2]));
                if (f < 5 || k < 3) {
                    sb.append(", ");
                }
            }
            sb.append("  // ").append(FACE_NAMES[f]).append("\n");
        }
        return sb.toString();
    }

    private static Element parseBox(String spec, String texSpec) {
        String[] p = spec.split(",");
        if (p.length != 6) {
            throw new IllegalArgumentException("box needs x0,y0,z0,x1,y1,z1: " + spec);
        }
        int[] from = new int[3];
        int[] to = new int[3];
        for (int i = 0; i < 3; i++) {
            from[i] = Integer.parseInt(p[i].trim());
            to[i] = Integer.parseInt(p[i + 3].trim());
        }
        String[] tex = new String[6];
        if (texSpec != null && !texSpec.isEmpty()) {
            for (String kv : texSpec.split(",")) {
                int eq = kv.indexOf('=');
                if (eq < 0) {
                    throw new IllegalArgumentException("--tex needs face=texture pairs: " + kv);
                }
                String face = kv.substring(0, eq).trim();
                int idx = -1;
                for (int f = 0; f < FACE_NAMES.length; f++) {
                    if (FACE_NAMES[f].equals(face)) {
                        idx = f;
                    }
                }
                if (idx < 0) {
                    throw new IllegalArgumentException("unknown face: " + face);
                }
                tex[idx] = kv.substring(eq + 1).trim();
            }
        }
        return new Element(from, to, tex);
    }

    public static void main(String[] args) throws IOException {
        if (args.length == 1 && args[0].equals("--print-glsl-sign-table")) {
            System.out.print(glslSignTable());
            return;
        }
        String pack = null;
        String name = null;
        int axis = 1;
        int rpm = 0;
        boolean negative = false;
        boolean unmarked = false;
        int rotQuarters = 0;
        double scaleFactor = 1.0;
        List<String[]> boxes = new ArrayList<>();
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--pack" -> pack = args[++i];
                case "--name" -> name = args[++i];
                case "--axis" -> axis = indexOfAxis(args[++i]);
                case "--rpm" -> rpm = Integer.parseInt(args[++i]);
                case "--variant" -> {
                    String v = args[++i];
                    if (!v.equals("spin") && !v.equals("negative")) {
                        throw new IllegalArgumentException("variant must be spin or negative");
                    }
                    negative = v.equals("negative");
                }
                case "--unmarked" -> unmarked = true;
                case "--rot-y" -> rotQuarters = Integer.parseInt(args[++i]);
                case "--scale" -> scaleFactor = Double.parseDouble(args[++i]);
                case "--box" -> boxes.add(new String[]{args[++i], null});
                case "--tex" -> {
                    if (boxes.isEmpty()) {
                        throw new IllegalArgumentException("--tex must follow a --box");
                    }
                    boxes.get(boxes.size() - 1)[1] = args[++i];
                }
                default -> throw new IllegalArgumentException("unknown argument: " + args[i]);
            }
        }
        if (pack == null || name == null || boxes.isEmpty()) {
            throw new IllegalArgumentException("need --pack, --name and at least one --box");
        }
        List<Element> elements = new ArrayList<>();
        for (String[] b : boxes) {
            // Display rule: orientation and size are baked into the model (rotation first, then scale).
            Element e = rotateY(parseBox(b[0], b[1]), rotQuarters);
            elements.add(scale(e, scaleFactor));
        }
        List<Integer> tints = unmarked ? null : tintsFor(elements, axis, rpm, negative);
        Path root = Path.of(pack);
        Path model = root.resolve("assets/cimtest/models/item/" + name + ".json");
        Path item = root.resolve("assets/cimtest/items/" + name + ".json");
        Files.createDirectories(model.getParent());
        Files.createDirectories(item.getParent());
        Files.writeString(model, modelJson(elements, !unmarked), StandardCharsets.UTF_8);
        Files.writeString(item, itemJson("cimtest:item/" + name, tints), StandardCharsets.UTF_8);
        System.out.println("wrote " + model + " and " + item + (tints == null ? " (unmarked)" : " tints=" + tints));
    }

    private static int indexOfAxis(String a) {
        for (int i = 0; i < AXIS_NAMES.length; i++) {
            if (AXIS_NAMES[i].equals(a)) {
                return i;
            }
        }
        throw new IllegalArgumentException("axis must be x, y or z: " + a);
    }
}
