package dev.cim.rig;

import java.util.List;
import java.util.Map;

/**
 * Selftest for the pure rig pieces: the layer's {@code entity} line, the rig table text, and the display
 * pose chain. No server needed. Exit 0 on success.
 */
public final class RigSelftest {

    private static final float EPS = 1e-4f;
    /** The vanilla -1.501 feet offset leaves the ground 0.001 blocks off; ground-level checks allow it. */
    private static final float GROUND = 0.0015f;

    private RigSelftest() {
    }

    public static void main(String[] args) {
        int bad = 0;
        bad += states();
        bad += table();
        bad += pose();
        System.out.println(bad == 0 ? "RigSelftest: ALL PASS" : "RigSelftest: " + bad + " FAILED");
        System.exit(bad == 0 ? 0 : 1);
    }

    private static int states() {
        int bad = 0;
        String uuid = "123e4567-e89b-12d3-a456-426614174000";
        String line = "entity\t" + uuid + "\tsamebutdifferent:penguin\t1.5\t64.0\t-2.25\t90.0\t-10.0\t85.0\t80.0"
                + "\t0.5\t0.25\t18.0\t0.6\t0.7\t0";
        RigState ok = RigState.parse(line + "\tBob");
        bad += check(ok != null && ok.uuid().toString().equals(uuid) && ok.type().equals("samebutdifferent:penguin")
                && ok.x() == 1.5 && ok.z() == -2.25 && ok.bodyYaw() == 80f && ok.walkSpeed() == 0.25f
                && !ok.removed() && ok.name().equals("Bob"), "a full entity line parses");
        RigState gone = RigState.parse(line.substring(0, line.length() - 1) + "1\t");
        bad += check(gone != null && gone.removed() && gone.name().isEmpty(), "removed=1 with no name parses");
        bad += check(RigState.parse("ticked\t3") == null, "a non-entity line is not a state");
        bad += check(RigState.parse(line) == null, "a line without the name column is rejected");
        bad += check(RigState.parse(line.replace(uuid, "not-a-uuid") + "\tX") == null, "a bad uuid is rejected");
        bad += check(RigState.parse(line.replace("1.5", "x") + "\tX") == null, "a bad number is rejected");
        System.out.println("state checks: " + (bad == 0 ? "ok" : bad + " failed"));
        return bad;
    }

    private static int table() {
        int bad = 0;
        StringBuilder rest = new StringBuilder();
        for (int i = 0; i < 16; i++) {
            rest.append(i == 12 ? "8" : "0").append(i < 15 ? "\t" : "");
        }
        String text = RigTable.HEADER
                + "samebutdifferent:penguin\thead\t\tc-imagine:_rig/samebutdifferent/penguin/head\t" + rest + "\n"
                + "samebutdifferent:penguin\tbody\t\tc-imagine:_rig/samebutdifferent/penguin/body\t" + rest + "\n"
                + "samebutdifferent:penguin\tbroken\t\tc-imagine:_rig/x\t1\t2\n"
                + "other:mob\tarm\thead\tc-imagine:_rig/other/mob/arm\t" + rest.toString().replace("0", "0.5") + "\n";
        Map<String, List<RigTable.Part>> t = RigTable.parse(text);
        bad += check(t.keySet().equals(java.util.Set.of("samebutdifferent:penguin", "other:mob")),
                "two entity types, the short row dropped");
        List<RigTable.Part> penguin = t.get("samebutdifferent:penguin");
        bad += check(penguin != null && penguin.size() == 2 && penguin.get(0).name().equals("head")
                && penguin.get(1).name().equals("body"), "parts keep table order");
        bad += check(penguin != null && penguin.get(0).rest()[12] == 8f && penguin.get(0).rest().length == 16,
                "rest matrix read column-major, 16 values");
        bad += check(t.get("other:mob") != null && t.get("other:mob").get(0).parent().equals("head"),
                "a parent name is kept");
        bad += check(RigTable.parse("").isEmpty(), "empty text gives an empty table");
        System.out.println("table checks: " + (bad == 0 ? "ok" : bad + " failed"));
        return bad;
    }

    private static int pose() {
        int bad = 0;
        float[] identity = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};

        // Feet: a point at model pixel y = 24 (the ground) lands on the ground (0) for any body yaw.
        float[] d = RigPose.displayMatrix(identity, 37f, RigPose.MOB_FEET_OFFSET);
        float[] feet = apply(d, 0f, 1.5f, 0f);
        bad += check(near(feet[0], 0) && near(feet[1], 0, GROUND) && near(feet[2], 0),
                "feet at model y=24 land on the ground (within the vanilla 0.001 feet residue)");

        // Front: the beak sits at model z = -5 px (front is -z in the model). At body yaw 0 the entity faces +z.
        float[] front = apply(RigPose.displayMatrix(identity, 0f, RigPose.MOB_FEET_OFFSET), 0f, 1.5f, -5f / 16f);
        bad += check(near(front[2], 5f / 16f) && near(front[0], 0), "at body yaw 0 the model front ends on +z");

        // A part raised 16 px above the rest (y = 16 px, i.e. 8 px above the ground) sits 0.5 blocks up.
        float[] raised = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 16, 0, 1};
        float[] up = apply(RigPose.displayMatrix(raised, 0f, RigPose.MOB_FEET_OFFSET), 0f, 0f, 0f);
        bad += check(near(up[1], 0.5f, GROUND), "a part at model y=16 sits 0.5 blocks above the ground");

        // Body yaw 90: the front (+z after yaw 0) turns to the -x or +x side (a 90 degree rotation), never stays.
        float[] turned = apply(RigPose.displayMatrix(identity, 90f, RigPose.MOB_FEET_OFFSET), 0f, 1.5f, -5f / 16f);
        bad += check(near(turned[1], 0, GROUND) && near(Math.abs(turned[0]), 5f / 16f) && near(turned[2], 0),
                "body yaw 90 turns the front onto the x axis");

        // Passenger calibration: a display that sits 1.5 blocks above its entity is pulled back by -1.5.
        float[] raw = RigPose.displayMatrix(identity, 0f, RigPose.MOB_FEET_OFFSET);
        float[] fixed = RigPose.compensate(raw, new double[] {0.25, 1.5, 0.0});
        bad += check(near(fixed[12], raw[12] - 0.25f) && near(fixed[13], raw[13] - 1.5f) && near(fixed[14], raw[14]),
                "compensation moves the translation by -offset and nothing else");
        bad += check(RigPose.same(raw, raw.clone(), EPS) && !RigPose.same(raw, fixed, EPS),
                "same() tells equal matrices from moved ones");

        System.out.println("pose checks: " + (bad == 0 ? "ok" : bad + " failed"));
        return bad;
    }

    /** The column-major matrix applied to (x, y, z, 1), returned as (x, y, z). */
    private static float[] apply(float[] m, float x, float y, float z) {
        return new float[] {
                m[0] * x + m[4] * y + m[8] * z + m[12],
                m[1] * x + m[5] * y + m[9] * z + m[13],
                m[2] * x + m[6] * y + m[10] * z + m[14]};
    }

    private static boolean near(float a, float b) {
        return near(a, b, EPS);
    }

    private static boolean near(float a, float b, float tol) {
        return Math.abs(a - b) < tol;
    }

    private static int check(boolean ok, String what) {
        System.out.println((ok ? "  PASS " : "  FAIL ") + what);
        return ok ? 0 : 1;
    }
}
