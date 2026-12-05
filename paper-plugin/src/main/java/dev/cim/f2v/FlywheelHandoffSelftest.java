package dev.cim.f2v;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.HashMap;
import java.util.Map;

/**
 * Selftest for {@link FlywheelHandoff}: quaternion and matrix text (comma decimals), the centred rotation transform,
 * the pivoted layout, the pose layout with a degenerate zero matrix, speed-capable classification, and the unnamed and
 * missing-model counts. Pure fixtures; no client, no jars.
 */
public final class FlywheelHandoffSelftest {

    private FlywheelHandoffSelftest() {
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

    private static boolean close(double a, double b) {
        return Math.abs(a - b) < 1e-6;
    }

    static final String LINKS = "{\"create:fixture\":{\"visual_class\":\"V\",\"block_pos\":[10,64,20],"
            + "\"instancers\":["
            + "{\"model\":{\"partial_model\":\"create:block/a\",\"model_class\":\"M\",\"mesh_count\":1},\"instance_count\":2,"
            + " \"instances\":["
            + "  {\"x\":\"10,5\",\"y\":\"64,0\",\"z\":\"20,5\",\"rotation\":\"( 0,000E+0  0,000E+0  0,000E+0  1,000E+0)\","
            + "   \"rotationAxisY\":\"127\",\"rotationalSpeed\":\"0,0\",\"rotationOffset\":\"0,0\"},"
            + "  {\"pose\":\" 1,000E+0  0,000E+0  0,000E+0  3,000E+0\\n 0,000E+0  1,000E+0  0,000E+0  0,000E+0\\n"
            + "   0,000E+0  0,000E+0  1,000E+0  0,000E+0\\n 0,000E+0  0,000E+0  0,000E+0  1,000E+0\"}"
            + "]},"
            + "{\"model\":{\"model_class\":\"SimpleModel\",\"mesh_count\":1},\"instance_count\":1,"
            + " \"instances\":[{\"x\":\"1\",\"y\":\"1\",\"z\":\"1\",\"rotation\":\"( 0,0 0,0 0,0 1,0)\"}]},"
            + "{\"model\":{\"partial_model\":\"create:block/missing\",\"model_class\":\"M\",\"mesh_count\":1},\"instance_count\":1,"
            + " \"instances\":[{\"posX\":\"10,5\",\"posY\":\"64,0\",\"posZ\":\"20,5\",\"pivotX\":\"10,5\",\"pivotY\":\"64,5\","
            + "   \"pivotZ\":\"20,5\",\"rotation\":\"( 0,0 0,0 0,0 1,0)\"}]},"
            + "{\"model\":{\"partial_model\":\"create:block/zero\",\"model_class\":\"M\",\"mesh_count\":1},\"instance_count\":1,"
            + " \"instances\":[{\"pose\":\"0,0 0,0 0,0 0,0\\n0,0 0,0 0,0 0,0\\n0,0 0,0 0,0 0,0\\n0,0 0,0 0,0 0,0\"}]}"
            + "]}}";

    public static void main(String[] args) {
        quaternionAndMatrix();
        build();
        System.out.println(bad == 0 ? "FlywheelHandoffSelftest: ALL PASS (" + checks + " checks)"
                : "FlywheelHandoffSelftest: " + bad + " of " + checks + " FAILED");
        System.exit(bad == 0 ? 0 : 1);
    }

    static void quaternionAndMatrix() {
        double[] q = FlywheelHandoff.parseQuaternion("( 0,000E+0  0,000E+0  0,000E+0  1,000E+0)");
        check(q[3] == 1 && q[0] == 0, "identity quaternion text parses");
        double[] h = FlywheelHandoff.parseQuaternion("(0,70710678 0 0 0,70710678)");
        check(close(h[0], 0.70710678) && close(h[3], 0.70710678), "half-turn text parses with comma decimals");
        double[] m = FlywheelHandoff.matrixText(" 1,000E+0  0,000E+0  0,000E+0  3,000E+0\n 0,0 1,0 0,0 0,0\n"
                + " 0,0 0,0 1,0 0,0\n 0,0 0,0 0,0 1,0");
        check(m.length == 16 && close(m[3], 3), "matrix text is row-major, translation in the last column");
        try {
            FlywheelHandoff.matrixText("1 2 3");
            check(false, "a short matrix throws");
        } catch (IllegalArgumentException expected) {
            check(true, "a short matrix throws");
        }
        // rotation about the centre: W(p) = Q (p - c) + c, checked against the direct formula on a point
        double[] qy = {0, Math.sin(Math.PI / 4), 0, Math.cos(Math.PI / 4)}; // 90 degrees about Y
        DisplayTransform.Transform tr = FlywheelHandoff.transformOf(qy, new double[3]);
        double[] p = {1.0, 0.25, 0.75};
        double[] c = FlywheelHandoff.CENTRE;
        double[][] a = DisplayTransform.matOf(qy);
        double[] want = new double[3];
        for (int r = 0; r < 3; r++) {
            want[r] = c[r];
            for (int k = 0; k < 3; k++) {
                want[r] += a[r][k] * (p[k] - c[k]);
            }
        }
        double[] centred = {p[0] - 0.5, p[1] - 0.5, p[2] - 0.5};
        double[] got = DisplayTransform.apply(tr, centred);
        boolean ok = true;
        for (int r = 0; r < 3; r++) {
            ok &= close(got[r], want[r] - 0.5);
        }
        check(ok, "display transform of a centred rotation matches W(p) - 0.5");
    }

    static void build() {
        JsonObject links = JsonParser.parseString(LINKS).getAsJsonObject();
        Map<String, Integer> counts = new HashMap<>();
        JsonObject out = FlywheelHandoff.build(links, id -> id.equals("create:block/a"), counts);
        JsonObject be = out.getAsJsonObject("create:fixture");
        check(be != null, "block entity present");
        check(counts.get("instancers") == 4, "four instancers");
        check(counts.getOrDefault("instancers_model_found", 0) == 1, "one named model has a JSON (create:block/a)");
        check(counts.getOrDefault("instancers_unnamed", 0) == 1, "one unnamed instancer");
        check(counts.getOrDefault("instancers_model_missing", 0) == 2, "two named models have no JSON (missing, zero)");
        check(counts.getOrDefault("instances_degenerate", 0) == 1, "a zero pose is degenerate");
        check(counts.getOrDefault("instances_speed_driven", 0) == 1 && counts.getOrDefault("instances_static", 0) == 2,
                "speed-capable by field: one speed-capable, two static");
        // the first instance is at block-relative (0.5, 0, 0.5) with block_pos (10,64,20) subtracted
        JsonObject first = be.getAsJsonArray("instancers").get(0).getAsJsonObject().getAsJsonArray("instances").get(0)
                .getAsJsonObject();
        double[] piv = {first.getAsJsonArray("pivot").get(0).getAsDouble(), first.getAsJsonArray("pivot").get(1).getAsDouble(),
            first.getAsJsonArray("pivot").get(2).getAsDouble()};
        check(close(piv[0], 0.5 + 0.5) && close(piv[1], 0.5 + 0.0), "pivot is the centre plus the block-relative position");
        check(first.get("speed_driven").getAsBoolean() && first.get("axis") != null, "axis recorded for a speed-capable instance");
        // the pose instance translation is block-relative: 3 - 10 = -7 in x
        JsonObject pose = be.getAsJsonArray("instancers").get(0).getAsJsonObject().getAsJsonArray("instances").get(1)
                .getAsJsonObject();
        check(close(pose.getAsJsonArray("translation").get(0).getAsDouble(), -7.0), "pose translation is block-relative (3 - 10)");
        JsonObject pivoted = be.getAsJsonArray("instancers").get(2).getAsJsonObject();
        check(pivoted.get("status").getAsString().equals("model_missing"), "a named model without a JSON is flagged missing");
        check(be.getAsJsonArray("instancers").get(1).getAsJsonObject().get("status").getAsString().equals("unnamed"),
                "a SimpleModel without a partial id is unnamed");
    }
}
