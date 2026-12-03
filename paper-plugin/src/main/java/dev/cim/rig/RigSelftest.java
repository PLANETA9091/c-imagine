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
        bad += animation();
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
        String chain = "head,0.0,15.0,0.0,0.0,0.0,0.0";
        String text = RigTable.HEADER
                + "samebutdifferent:penguin\thead\t\tc-imagine:_rig/samebutdifferent/penguin/head\t1\t" + chain + "\n"
                + "samebutdifferent:penguin\tleftfoot\tbody\tc-imagine:_rig/samebutdifferent/penguin/leftfoot\t2\t"
                + "body,0.0,17.0,0.0,0.0,0.0,0.0;leftFoot,2.0,7.0,-3.0,0.0,0.0,0.0\n"
                + "samebutdifferent:penguin\tbroken\t\tc-imagine:_rig/x\t3\t" + chain + "\n"
                + "samebutdifferent:penguin\tbad\t\tc-imagine:_rig/x\t1\tnope\n"
                + "other:mob\tarm\thead\tc-imagine:_rig/other/mob/arm\t1\t" + chain + "\n";
        Map<String, List<RigTable.Part>> t = RigTable.parse(text);
        bad += check(t.keySet().equals(java.util.Set.of("samebutdifferent:penguin", "other:mob")),
                "two entity types; the scale-3 and malformed-chain rows dropped");
        List<RigTable.Part> penguin = t.get("samebutdifferent:penguin");
        bad += check(penguin != null && penguin.size() == 2 && penguin.get(0).name().equals("head")
                && penguin.get(1).name().equals("leftfoot"), "parts keep table order");
        bad += check(penguin != null && penguin.get(1).scale() == 2 && penguin.get(1).chain().size() == 2
                && penguin.get(1).chain().get(1).px() == 2f, "scale and two-link chain are read");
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

        // Chain: a body pivot (0,17,0) then a foot pivot (2,7,-3) puts the foot at (2,24,-3) at rest.
        List<RigTable.Link> chain = List.of(new RigTable.Link("body", 0, 17, 0, 0, 0, 0),
                new RigTable.Link("leftFoot", 2, 7, -3, 0, 0, 0));
        float[] foot = RigPose.chainMatrix(chain, Map.of());
        bad += check(near(foot[12], 2) && near(foot[13], 24) && near(foot[14], -3),
                "chain composes pivots parent-first: foot at (2,24,-3)");
        // A Z quarter turn of the body moves the foot's pivot: (0,17,0) + Rz(90)*(2,7,-3) = (-7,19,-3).
        float[] turnedBody = RigPose.chainMatrix(chain, Map.of("body", new float[] {Float.NaN, Float.NaN,
                (float) (Math.PI / 2)}));
        bad += check(near(turnedBody[12], -7) && near(turnedBody[13], 19) && near(turnedBody[14], -3),
                "a body turn about Z moves the foot to (-7,19,-3)");
        float[] legSwing = RigPose.chainMatrix(List.of(new RigTable.Link("leg0", 0, 0, 0, 0, 0, 0)),
                Map.of("leg0", new float[] {0.5f, Float.NaN, Float.NaN}));
        bad += check(legSwing[0] == 1f && near(legSwing[5], (float) Math.cos(0.5)),
                "an x override on a link rotates it about X (NaN keeps the rest)");

        System.out.println("pose checks: " + (bad == 0 ? "ok" : bad + " failed"));
        return bad;
    }

    private static int animation() {
        int bad = 0;
        // Walk position 0, speed 1: front legs at cos(0) * 1.4, back legs at cos(pi) * 1.4.
        Map<String, float[]> a = RigAnimation.overrides(java.util.Set.of("leg0", "leg1", "leg2", "leg3",
                "right_leg", "left_leg", "right_arm", "left_arm", "head", "tail", "wing0"), 0f, 1f, 30f, -10f);
        bad += check(near(a.get("leg0")[0], 1.4f) && near(a.get("leg3")[0], 1.4f), "leg0 and leg3 swing forward at rest");
        bad += check(near(a.get("leg1")[0], -1.4f) && near(a.get("leg2")[0], -1.4f), "leg1 and leg2 swing back");
        bad += check(near(a.get("right_leg")[0], 1.4f) && near(a.get("left_leg")[0], -1.4f),
                "humanoid legs use the same pair");
        bad += check(near(a.get("right_arm")[0], -1f) && near(a.get("left_arm")[0], 1f),
                "arms swing opposite to their legs (2 * speed * 0.5)");
        bad += check(near(a.get("head")[1], 30f * 0.017453292f) && near(a.get("head")[0], -10f * 0.017453292f)
                        && Float.isNaN(a.get("head")[2]), "head: yaw and pitch in radians, roll kept");
        bad += check(!a.containsKey("tail") && !a.containsKey("wing0"), "tails and wings are not animated");
        float[] standing = RigAnimation.overrides(java.util.Set.of("leg0"), 2f, 0f, 0f, 0f).get("leg0");
        bad += check(near(standing[0], 0f), "a standing entity (speed 0) keeps its legs at rest");
        bad += check(near(RigAnimation.wrapDegrees(190f), -170f) && near(RigAnimation.wrapDegrees(-190f), 170f)
                        && near(RigAnimation.wrapDegrees(45f), 45f), "head yaw wraps into (-180, 180]");
        System.out.println("animation checks: " + (bad == 0 ? "ok" : bad + " failed"));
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
