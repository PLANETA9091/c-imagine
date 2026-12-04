import java.io.IOException;
import java.util.Arrays;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Unit checks for SpinModelGen. No dependencies. Run with assertions enabled:
 *   java -XX:-UsePerfData -ea SpinModelGenTest.java <path to core/item.vsh>
 * The shader path is optional; without it the shader cross-check is skipped.
 */
public final class SpinModelGenTest {

    private static int checks = 0;

    private static void check(boolean ok, String what) {
        checks++;
        if (!ok) {
            throw new AssertionError("FAILED: " + what);
        }
    }

    private static void expectThrows(Runnable r, String what) {
        try {
            r.run();
        } catch (IllegalArgumentException expected) {
            checks++;
            return;
        }
        throw new AssertionError("FAILED (no exception): " + what);
    }

    private static SpinModelGen.Element box(int x0, int y0, int z0, int x1, int y1, int z1) {
        return new SpinModelGen.Element(new int[]{x0, y0, z0}, new int[]{x1, y1, z1},
                new String[6]);
    }

    public static void main(String[] args) throws IOException {
        // 1. Round trip over every valid combination.
        for (boolean neg : new boolean[]{false, true}) {
            for (int axis = 0; axis < 3; axis++) {
                for (int rpm = 0; rpm < 4; rpm++) {
                    for (int p = 0; p < 16; p++) {
                        for (int q = 0; q < 16; q++) {
                            int rgb = SpinModelGen.encodeTint(neg, axis, rpm, p, q);
                            check(rgb >= 0 && rgb <= 0xFFFFFF, "24-bit range");
                            SpinModelGen.Tint t = SpinModelGen.decodeTint(rgb);
                            check(t != null && t.negativeControl() == neg && t.axis() == axis
                                    && t.rpmIndex() == rpm && t.halfP() == p && t.halfQ() == q, "round trip");
                        }
                    }
                }
            }
        }

        // 2. Exact bit layout: R=E5, G=A (marker) axis=Y(1) rpm=0, B=(6,2).
        check(SpinModelGen.encodeTint(false, 1, 0, 6, 2) == 0xE5A462, "layout 0xE5A462");
        check(SpinModelGen.encodeTint(true, 0, 3, 2, 2) == 0xE6A322, "layout negative 0xE6A322");

        // 3. Non-marker colours decode to null.
        check(SpinModelGen.decodeTint(0xFFFFFF) == null, "white is not a marker");
        check(SpinModelGen.decodeTint(0x7F7F7F) == null, "grey is not a marker");
        check(SpinModelGen.decodeTint(0xE7A462) == null, "wrong R is not a marker");
        check(SpinModelGen.decodeTint(0xE50062) == null, "wrong G nibble is not a marker");
        check(SpinModelGen.decodeTint(0xE5AC62) == null, "axis field 3 is not a marker");
        check(SpinModelGen.decodeTint(0xFE0102) == null, "old test marker is not a marker");

        // 4. Invalid encodings are rejected.
        expectThrows(() -> SpinModelGen.encodeTint(false, 3, 0, 0, 0), "axis 3");
        expectThrows(() -> SpinModelGen.encodeTint(false, 0, 4, 0, 0), "rpm index 4");
        expectThrows(() -> SpinModelGen.encodeTint(false, 0, 0, 16, 0), "half 16");
        expectThrows(() -> SpinModelGen.encodeTint(false, 0, 0, 0, -1), "half -1");

        // 5. FaceInfo table: fixed axis equals the face normal sign; the other two axes take all four
        //    sign pairs over the four corners (the four corners of the face are distinct).
        int[][] normal = {{1, -1}, {1, 1}, {2, -1}, {2, 1}, {0, -1}, {0, 1}}; // {axis, sign} per face
        for (int f = 0; f < 6; f++) {
            int ax = normal[f][0];
            int sg = normal[f][1];
            java.util.Set<String> seen = new java.util.HashSet<>();
            for (int k = 0; k < 4; k++) {
                int[] s = SpinModelGen.FACE_INFO[f][k];
                check(s[ax] == sg, "fixed axis of face " + f + " corner " + k);
                seen.add(s[0] + "," + s[1] + "," + s[2]);
            }
            check(seen.size() == 4, "four distinct corners on face " + f);
        }

        // 6. Single boxes: the perpendicular half extents come out as expected.
        List<Integer> one = SpinModelGen.tintsFor(List.of(box(2, 0, 6, 14, 16, 10)), 1, 0, false);
        SpinModelGen.Tint t1 = SpinModelGen.decodeTint(one.get(0));
        check(t1.halfP() == 6 && t1.halfQ() == 2 && t1.axis() == 1, "Y-axis box 12x16x4 gives (6,2)");
        List<Integer> rod = SpinModelGen.tintsFor(List.of(box(0, 6, 6, 16, 10, 10)), 0, 3, false);
        SpinModelGen.Tint t2 = SpinModelGen.decodeTint(rod.get(0));
        check(t2.halfP() == 2 && t2.halfQ() == 2 && t2.axis() == 0 && t2.rpmIndex() == 3,
                "X-axis rod 16x4x4 gives (2,2) on Y and Z");

        // 7. Constraints: shared spin line, even sizes, representable half extents.
        expectThrows(() -> SpinModelGen.tintsFor(List.of(box(2, 0, 6, 14, 16, 10), box(0, 0, 0, 10, 16, 10)),
                1, 0, false), "different centres on the spin line");
        List<Integer> concentric = SpinModelGen.tintsFor(
                List.of(box(2, 0, 6, 14, 16, 10), box(4, 4, 7, 12, 12, 9)), 1, 1, false);
        check(concentric.size() == 2, "two concentric boxes share one spin line");
        expectThrows(() -> SpinModelGen.tintsFor(List.of(box(2, 0, 6, 13, 16, 10)), 1, 0, false), "odd size");
        expectThrows(() -> SpinModelGen.tintsFor(List.of(box(-16, 0, -16, 16, 16, 16)), 1, 0, false),
                "half 16 is not representable");

        // 7b. Display rule: orientation and size are baked into the geometry (no display transform).
        SpinModelGen.Element base = box(2, 0, 6, 14, 16, 10);
        SpinModelGen.Element r1 = SpinModelGen.rotateY(base, 1);
        check(Arrays.equals(r1.from(), new int[]{6, 0, 2}) && Arrays.equals(r1.to(), new int[]{10, 16, 14}),
                "rotate 90 about Y through (8,8,8)");
        check(Arrays.equals(SpinModelGen.rotateY(base, 2).from(), new int[]{2, 0, 6})
                && Arrays.equals(SpinModelGen.rotateY(base, 2).to(), new int[]{14, 16, 10}), "rotate 180 keeps this box");
        check(SpinModelGen.rotateY(base, 4) == base, "rotate 360 is the identity");
        check(Arrays.equals(SpinModelGen.rotateY(base, -3).from(), r1.from()), "negative quarter turns wrap");
        SpinModelGen.Tint rot = SpinModelGen.decodeTint(SpinModelGen.tintsFor(List.of(r1), 1, 0, false).get(0));
        check(rot.halfP() == 2 && rot.halfQ() == 6, "rotated box: X half 2, Z half 6 (1/16)");
        SpinModelGen.Element half = SpinModelGen.scale(base, 0.5);
        check(Arrays.equals(half.from(), new int[]{5, 4, 7}) && Arrays.equals(half.to(), new int[]{11, 12, 9}),
                "scale 0.5 about the model centre (8,8,8)");
        SpinModelGen.Tint sc = SpinModelGen.decodeTint(SpinModelGen.tintsFor(List.of(half), 1, 0, false).get(0));
        check(sc.halfP() == 3 && sc.halfQ() == 1, "scaled box: X half 3, Z half 1 (1/16)");
        expectThrows(() -> SpinModelGen.scale(base, 0.3), "scale that leaves whole 1/16 units is rejected");

        // 8. Model JSON: six tinted faces per element when marked, none when unmarked.
        List<SpinModelGen.Element> two = List.of(box(2, 0, 6, 14, 16, 10), box(4, 4, 7, 12, 12, 9));
        String marked = SpinModelGen.modelJson(two, true);
        String unmarked = SpinModelGen.modelJson(two, false);
        check(count(marked, "\"tintindex\"") == 12, "12 tinted faces for two elements");
        check(count(unmarked, "\"tintindex\"") == 0, "no tints when unmarked");
        check(count(marked, "\"from\"") == 2, "two elements");
        check(marked.contains("\"from\": [2, 0, 6], \"to\": [14, 16, 10]"), "first element coordinates");

        // 9. Item JSON: one constant tint per element, decoding back to the same parameters.
        String itemJson = SpinModelGen.itemJson("cimtest:item/x", concentric);
        check(count(itemJson, "minecraft:constant") == 2, "two constant tints");
        check(itemJson.contains("\"model\": \"cimtest:item/x\""), "model id");
        check(!SpinModelGen.itemJson("cimtest:item/x", null).contains("tints"), "unmarked item has no tints");

        // 10. The sign table and RPM table in the shader match the generator.
        check(SpinModelGen.RPM_TABLE.length == 4 && SpinModelGen.RPM_TABLE[0] == 32.0
                && SpinModelGen.RPM_TABLE[1] == -32.0 && SpinModelGen.RPM_TABLE[2] == 64.0
                && SpinModelGen.RPM_TABLE[3] == 16.0, "RPM table values");
        if (args.length > 0) {
            String shader = Files.readString(Path.of(args[0]));
            check(shader.contains(SpinModelGen.glslSignTable()), "shader contains the generator sign table");
            check(shader.contains("float[4](32.0, -32.0, 64.0, 16.0)"), "shader contains the RPM table");
        }

        System.out.println("SpinModelGenTest: " + checks + " checks passed");
    }

    private static int count(String s, String needle) {
        Matcher m = Pattern.compile(Pattern.quote(needle)).matcher(s);
        int n = 0;
        while (m.find()) {
            n++;
        }
        return n;
    }
}
