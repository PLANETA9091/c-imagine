package dev.cim.spin;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Self-test for {@link SpinPack}: quads to box, axis rotations, file generation and refusals. */
public final class SpinPackSelftest {

    private SpinPackSelftest() {
    }

    public static void main(String[] args) {
        int failures = run();
        System.out.println(failures == 0 ? "SpinPackSelftest: all checks pass" : "SpinPackSelftest: " + failures + " failures");
        if (failures != 0) {
            System.exit(1);
        }
    }

    /** The six quads of a box given in block units (x0,y0,z0)-(x1,y1,z1). */
    static List<double[][]> quads(double x0, double y0, double z0, double x1, double y1, double z1) {
        List<double[][]> q = new ArrayList<>();
        q.add(new double[][] {{x0, y0, z0}, {x1, y0, z0}, {x1, y0, z1}, {x0, y0, z1}});
        q.add(new double[][] {{x0, y1, z0}, {x1, y1, z0}, {x1, y1, z1}, {x0, y1, z1}});
        q.add(new double[][] {{x0, y0, z0}, {x1, y0, z0}, {x1, y1, z0}, {x0, y1, z0}});
        q.add(new double[][] {{x0, y0, z1}, {x1, y0, z1}, {x1, y1, z1}, {x0, y1, z1}});
        q.add(new double[][] {{x0, y0, z0}, {x0, y0, z1}, {x0, y1, z1}, {x0, y1, z0}});
        q.add(new double[][] {{x1, y0, z0}, {x1, y0, z1}, {x1, y1, z1}, {x1, y1, z0}});
        return q;
    }

    public static int run() {
        int fail = 0;
        int checks = 0;
        // The captured shaft: x 0.375..0.625, y 0..1, z 0.375..0.625 (block units), natural axis Y.
        SpinPack.Box shaft = SpinPack.boxFromQuads(quads(0.375, 0, 0.375, 0.625, 1, 0.625));
        checks++;
        if (!java.util.Arrays.equals(shaft.from(), new int[] {6, 0, 6}) || !java.util.Arrays.equals(shaft.to(), new int[] {10, 16, 10})) {
            fail++;
            System.out.println("FAIL box from quads");
        }
        // Rotations: each is a proper rotation (det +1) mapping the natural axis onto the target.
        for (int from = 0; from < 3; from++) {
            for (int to = 0; to < 3; to++) {
                int[][] m = SpinPack.quarterTurn(from, to);
                checks++;
                if (det(m) != 1) {
                    fail++;
                    System.out.println("FAIL det " + from + "->" + to);
                }
                checks++;
                if (m[to][from] == 0) {
                    fail++;
                    System.out.println("FAIL mapping " + from + "->" + to);
                }
            }
        }
        SpinPack.Box x = SpinPack.rotateAxis(shaft, 1, 0);
        checks++;
        if (!java.util.Arrays.equals(x.from(), new int[] {0, 6, 6}) || !java.util.Arrays.equals(x.to(), new int[] {16, 10, 10})) {
            fail++;
            System.out.println("FAIL rotate Y->X " + java.util.Arrays.toString(x.from()) + java.util.Arrays.toString(x.to()));
        }
        SpinPack.Box z = SpinPack.rotateAxis(shaft, 1, 2);
        checks++;
        if (!java.util.Arrays.equals(z.from(), new int[] {6, 6, 0}) || !java.util.Arrays.equals(z.to(), new int[] {10, 10, 16})) {
            fail++;
            System.out.println("FAIL rotate Y->Z");
        }
        // Files: 3 models and 3 * (rpmMax - rpmMin + 1) item definitions; tints decode back.
        Map<String, byte[]> files = SpinPack.files("create/shaft", shaft, 1, new int[] {8, 8, 8}, new String[] {"t", "t", "t", "t", "t", "t"}, -256, 256);
        checks++;
        if (files.size() != 3 + 3 * 513) {
            fail++;
            System.out.println("FAIL file count " + files.size());
        }
        String item = new String(files.get("assets/c-imagine/items/_spin/create/shaft/y/32.json"), java.nio.charset.StandardCharsets.UTF_8);
        int value = parseTint(item);
        SpinTint.Tint t = SpinTint.decode(value);
        checks++;
        if (t == null || t.axis() != 1 || t.rpm() != 32 || t.halfP() != 2 || t.halfQ() != 2) {
            fail++;
            System.out.println("FAIL item tint decode " + value);
        }
        checks++;
        if (!SpinPack.itemId("create/shaft", 0, -64).equals("c-imagine:_spin/create/shaft/x/-64")) {
            fail++;
            System.out.println("FAIL item id");
        }
        // Refusals: five quads, a skewed quad, an off-centre pivot, an uneven size.
        checks++;
        if (!refused(() -> SpinPack.boxFromQuads(quads(0.375, 0, 0.375, 0.625, 1, 0.625).subList(0, 5)))) {
            fail++;
            System.out.println("FAIL accepted 5 quads");
        }
        checks++;
        List<double[][]> skew = quads(0.375, 0, 0.375, 0.625, 1, 0.625);
        skew.set(0, new double[][] {{0.375, 0, 0.375}, {0.625, 0, 0.375}, {0.625, 0, 0.625}, {0.5, 0, 0.7}});
        if (!refused(() -> SpinPack.boxFromQuads(skew))) {
            fail++;
            System.out.println("FAIL accepted a skewed quad");
        }
        checks++;
        if (!refused(() -> SpinPack.files("create/shaft", shaft, 1, new int[] {7, 8, 8}, new String[] {"t", "t", "t", "t", "t", "t"}, 0, 0))) {
            fail++;
            System.out.println("FAIL accepted off-centre pivot");
        }
        checks++;
        if (!refused(() -> SpinPack.boxFromQuads(quads(0.375, 0, 0.375, 0.6, 1, 0.625)))) {
            fail++;
            System.out.println("FAIL accepted non-1/16 coordinate");
        }
        System.out.println("SpinPackSelftest checks: " + checks);
        return fail;
    }

    private static int det(int[][] m) {
        return m[0][0] * (m[1][1] * m[2][2] - m[1][2] * m[2][1])
                - m[0][1] * (m[1][0] * m[2][2] - m[1][2] * m[2][0])
                + m[0][2] * (m[1][0] * m[2][1] - m[1][1] * m[2][0]);
    }

    private static boolean refused(Runnable r) {
        try {
            r.run();
            return false;
        } catch (IllegalArgumentException expected) {
            return true;
        }
    }

    /** The integer after "value": in an item definition. */
    private static int parseTint(String json) {
        int i = json.indexOf("\"value\": ") + "\"value\": ".length();
        int j = i;
        while (j < json.length() && (json.charAt(j) == '-' || Character.isDigit(json.charAt(j)))) {
            j++;
        }
        return Integer.parseInt(json.substring(i, j));
    }
}
