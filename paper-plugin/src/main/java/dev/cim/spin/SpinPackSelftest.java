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
        if (!java.util.Arrays.equals(shaft.from(), new int[] {24, 0, 24}) || !java.util.Arrays.equals(shaft.to(), new int[] {40, 64, 40})) {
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
        if (!java.util.Arrays.equals(x.from(), new int[] {0, 24, 24}) || !java.util.Arrays.equals(x.to(), new int[] {64, 40, 40})) {
            fail++;
            System.out.println("FAIL rotate Y->X " + java.util.Arrays.toString(x.from()) + java.util.Arrays.toString(x.to()));
        }
        SpinPack.Box z = SpinPack.rotateAxis(shaft, 1, 2);
        checks++;
        if (!java.util.Arrays.equals(z.from(), new int[] {24, 24, 0}) || !java.util.Arrays.equals(z.to(), new int[] {40, 40, 64})) {
            fail++;
            System.out.println("FAIL rotate Y->Z");
        }
        // Files: 3 models and 3 * (rpmMax - rpmMin + 1) item definitions; tints decode back.
        Map<String, byte[]> files = SpinPack.files("create/shaft", List.of(shaft), List.<String[]>of(new String[] {"t", "t", "t", "t", "t", "t"}), 1, new int[] {32, 32, 32}, -256, 256);
        checks++;
        if (files.size() != 3 + 3 * 513) {
            fail++;
            System.out.println("FAIL file count " + files.size());
        }
        String item = new String(files.get("assets/c-imagine/items/_spin/create/shaft/y/32.json"), java.nio.charset.StandardCharsets.UTF_8);
        int value = parseTint(item);
        SpinTint.Tint t = SpinTint.decode(value);
        checks++;
        if (t == null || t.axis() != 1 || t.rpm() != 32 || t.halfP() != 8 || t.halfQ() != 8) {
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
        if (!refused(() -> SpinPack.files("create/shaft", List.of(shaft), List.<String[]>of(new String[] {"t", "t", "t", "t", "t", "t"}), 1, new int[] {31, 32, 32}, 0, 0))) {
            fail++;
            System.out.println("FAIL accepted off-centre pivot");
        }
        checks++;
        if (!refused(() -> SpinPack.boxFromQuads(quads(0.375, 0, 0.375, 0.6, 1, 0.625)))) {
            fail++;
            System.out.println("FAIL accepted non-1/16 coordinate");
        }
        // Two boxes on one spin line (a shaft and a wider disc, both centred on (8,8)): partition finds both,
        // and files() gives two elements with their own tints.
        List<double[][]> two = new ArrayList<>(quads(0.375, 0, 0.375, 0.625, 1, 0.625));
        two.addAll(quads(0.25, 0.4375, 0.25, 0.75, 0.5625, 0.75));
        SpinPack.Partition pt = SpinPack.partition(two);
        checks++;
        if (pt.refusal() != null || pt.boxes().size() != 2) {
            fail++;
            System.out.println("FAIL two-box partition " + pt.refusal());
        } else {
            Map<String, byte[]> multi = SpinPack.files("create/disc", pt.boxes(),
                    List.<String[]>of(new String[] {"t", "t", "t", "t", "t", "t"}, new String[] {"t", "t", "t", "t", "t", "t"}),
                    1, new int[] {32, 32, 32}, 8, 8);
            String disc = new String(multi.get("assets/c-imagine/items/_spin/create/disc/y/8.json"), java.nio.charset.StandardCharsets.UTF_8);
            checks++;
            if (countOf(disc, "\"minecraft:constant\"") != 2) {
                fail++;
                System.out.println("FAIL two elements need two tints");
            }
            checks++;
            String model = new String(multi.get("assets/c-imagine/models/item/_spin/create/disc/y.json"), java.nio.charset.StandardCharsets.UTF_8);
            if (countOf(model, "\"tintindex\": 1") != 6) {
                fail++;
                System.out.println("FAIL second element tintindex");
            }
        }
        // A quad with no opposite face is refused as a partition, not a box.
        checks++;
        List<double[][]> lone = new ArrayList<>(quads(0.375, 0, 0.375, 0.625, 1, 0.625).subList(0, 1));
        if (SpinPack.partition(lone).refusal() == null) {
            fail++;
            System.out.println("FAIL lone quad accepted");
        }
        // Chain items: an item definition per model, referencing the mod's model; the model copied when found.
        checks++;
        Map<String, byte[]> chain = SpinPackBuild.chainFiles(List.of("create:block/shaft", "ns:block/gone"),
                id -> id.equals("create:block/shaft") ? "{\"elements\":[]}".getBytes(java.nio.charset.StandardCharsets.UTF_8) : null);
        String ci = new String(chain.get("assets/c-imagine/items/_chain/create/block/shaft.json"), java.nio.charset.StandardCharsets.UTF_8);
        if (chain.size() != 3 || !ci.contains("\"model\": \"create:block/shaft\"") || !chain.containsKey("assets/create/models/block/shaft.json")
                || chain.containsKey("assets/ns/models/block/gone.json") || !chain.containsKey("assets/c-imagine/items/_chain/ns/block/gone.json")) {
            fail++;
            System.out.println("FAIL chain files " + chain.keySet());
        }
        System.out.println("SpinPackSelftest checks: " + checks);
        return fail;
    }

    private static int countOf(String text, String needle) {
        int n = 0;
        for (int i = text.indexOf(needle); i >= 0; i = text.indexOf(needle, i + 1)) {
            n++;
        }
        return n;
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
