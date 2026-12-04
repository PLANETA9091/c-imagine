package dev.cim.group;

import java.util.Random;

/**
 * Self-test of the pure parts of moving groups: line parsing, quaternion composition, and that the display
 * transformations place every model point where the group pose puts it. Plain {@code main} (no test framework in
 * paper-plugin; same convention as {@code dev.cim.rig.RigSelftest}). Exit status 1 on any failure.
 *
 * <pre>
 * java -cp paper-plugin-classes dev.cim.group.GroupSelftest
 * </pre>
 */
public final class GroupSelftest {

    private static final double TOL = 1e-4;
    private static int checks;
    private static int failures;

    private GroupSelftest() {
    }

    public static void main(String[] args) {
        parsing();
        quaternions();
        blockDisplayIdentityAndQuarterTurn();
        blockDisplayMatchesPoseEverywhere();
        itemDisplayMatchesPoseEverywhere();
        nonUniformScaleRejectsCarriers();
        System.out.println("[cim.group.selftest] " + (checks - failures) + "/" + checks + " checks passed");
        if (failures > 0) {
            System.exit(1);
        }
    }

    private static void check(boolean ok, String what) {
        checks++;
        if (!ok) {
            failures++;
            System.out.println("[cim.group.selftest] FAILED: " + what);
        }
    }

    private static void near(double want, double got, String what) {
        check(Math.abs(want - got) <= TOL, what + " want " + want + " got " + got);
    }

    private static void nearVec(double[] want, double[] got, String what) {
        for (int i = 0; i < want.length; i++) {
            near(want[i], got[i], what + "[" + i + "]");
        }
    }

    private static void parsing() {
        String pose = "group\tid-1\tsable\toverworld\t10.0\t64.5\t-3.25\t0.0\t0.5\t0.0\t0.8660254037844387"
                + "\t1.5\t0.0\t-2.0\t1.0\t1.0\t1.0\t0";
        GroupLine.Pose p = GroupLine.pose(pose);
        check(p != null, "pose line parses");
        if (p != null) {
            check("id-1".equals(p.id()) && "sable".equals(p.kind()) && "overworld".equals(p.dim()), "pose names");
            near(10.0, p.px(), "pose px");
            near(-3.25, p.pz(), "pose pz");
            near(0.5, p.qy(), "pose qy");
            near(-2.0, p.pivZ(), "pose pivZ");
            check(!p.removed(), "pose not removed");
        }
        GroupLine.Pose gone = GroupLine.pose(pose.substring(0, pose.length() - 1) + "1");
        check(gone != null && gone.removed(), "removed flag");
        check(GroupLine.pose("group\tid\tsable") == null, "short pose line rejected");
        check(GroupLine.pose("group\tid\tsable\toverworld\tx\t0\t0\t0\t0\t0\t0\t0\t0\t1\t1\t1\t0") == null,
                "non-numeric pose rejected");

        GroupLine.Cell c = GroupLine.cell("groupblock\tid-1\t-4\t70\t12\tminecraft:oak_stairs[facing=north]");
        check(c != null && c.x() == -4 && c.y() == 70 && c.z() == 12, "cell coords");
        check(c != null && "minecraft:oak_stairs[facing=north]".equals(c.state()), "cell state keeps brackets");
        check(GroupLine.cell("groupblock\tid\t1\t2") == null, "short cell line rejected");
        check(!GroupLine.cell("groupblock\tid\t0\t0\t0\tminecraft:air").state().isEmpty(), "air cell parses");
        check(GroupLine.key(-4, 70, 12) != GroupLine.key(4, 70, -12), "keys differ for different cells");
    }

    private static void quaternions() {
        Random r = new Random(7);
        for (int i = 0; i < 50; i++) {
            double[] a = randomUnit(r);
            double[] b = randomUnit(r);
            double[] v = {r.nextGaussian(), r.nextGaussian(), r.nextGaussian()};
            double[] composed = GroupTransform.rotate(GroupTransform.quatMul(a, b), v[0], v[1], v[2]);
            double[] inner = GroupTransform.rotate(b, v[0], v[1], v[2]);
            double[] stepwise = GroupTransform.rotate(a, inner[0], inner[1], inner[2]);
            nearVec(stepwise, composed, "rotate(a*b) == rotate(a, rotate(b))");
        }
    }

    private static void blockDisplayIdentityAndQuarterTurn() {
        GroupLine.Pose id = pose(0, 0, 0, 0, 0, 0, 1, 0, 0, 0, 1, 1, 1);
        float[] a = GroupTransform.blockDisplay(id, 2, 3, 4);
        nearVec(new double[]{2, 3, 4}, new double[]{a[0], a[1], a[2]}, "identity translation");
        nearVec(new double[]{0, 0, 0, 1}, new double[]{a[3], a[4], a[5], a[6]}, "identity left rotation");

        // a quarter turn about +Y (right-handed): the +X cell lands on -Z
        double s = Math.sqrt(0.5);
        GroupLine.Pose turn = pose(10, 0, 0, 0, s, 0, s, 0, 0, 0, 1, 1, 1);
        double[] w = GroupTransform.toWorld(turn, 1, 0, 0);
        nearVec(new double[]{10, 0, -1}, w, "quarter turn maps +X to -Z");
        float[] b = GroupTransform.blockDisplay(turn, 1, 0, 0);
        nearVec(new double[]{0, 0, -1}, new double[]{b[0], b[1], b[2]}, "quarter turn translation");
    }

    /** The block display's corners land where the pose puts them (model point u in [0,1]^3, origin at the pose). */
    private static void blockDisplayMatchesPoseEverywhere() {
        Random r = new Random(11);
        for (int i = 0; i < 200; i++) {
            GroupLine.Pose p = randomPose(r, false);
            int cx = r.nextInt(41) - 20;
            int cy = r.nextInt(41) - 20;
            int cz = r.nextInt(41) - 20;
            float[] t = GroupTransform.blockDisplay(p, cx, cy, cz);
            for (int corner = 0; corner < 8; corner++) {
                double ux = corner & 1;
                double uy = (corner >> 1) & 1;
                double uz = (corner >> 2) & 1;
                double[] want = GroupTransform.toWorld(p, cx + ux, cy + uy, cz + uz);
                double[] got = displayPoint(t, ux, uy, uz, p);
                nearVec(want, got, "block display corner");
            }
        }
    }

    /** Item (carrier) displays: the carrier's own rotations are composed before the group's. */
    private static void itemDisplayMatchesPoseEverywhere() {
        Random r = new Random(23);
        for (int i = 0; i < 200; i++) {
            GroupLine.Pose p = randomPose(r, true);
            double[] left = randomUnit(r);
            double[] right = randomUnit(r);
            int cx = r.nextInt(41) - 20;
            int cy = r.nextInt(41) - 20;
            int cz = r.nextInt(41) - 20;
            float[] t = GroupTransform.itemDisplay(p, cx, cy, cz, left, right);
            check(t != null, "uniform scale gives a carrier transform");
            if (t == null) {
                continue;
            }
            for (int corner = 0; corner < 8; corner++) {
                // model point m in [-0.5, 0.5]^3, as the carrier's item model is centred on its origin
                double mx = (corner & 1) - 0.5;
                double my = ((corner >> 1) & 1) - 0.5;
                double mz = ((corner >> 2) & 1) - 0.5;
                // carrier-frame point: the carrier's own transformation applied before the group's
                double[] carrierPoint = GroupTransform.rotate(left,
                        p.sx() * GroupTransform.rotate(right, mx, my, mz)[0],
                        p.sx() * GroupTransform.rotate(right, mx, my, mz)[1],
                        p.sx() * GroupTransform.rotate(right, mx, my, mz)[2]);
                double[] inGroup = new double[]{
                        p.sx() * (cx + 0.5 - p.pivX()) + carrierPoint[0],
                        p.sy() * (cy + 0.5 - p.pivY()) + carrierPoint[1],
                        p.sz() * (cz + 0.5 - p.pivZ()) + carrierPoint[2]};
                double[] want = GroupTransform.rotate(new double[]{p.qx(), p.qy(), p.qz(), p.qw()},
                        inGroup[0], inGroup[1], inGroup[2]);
                want = new double[]{p.px() + want[0], p.py() + want[1], p.pz() + want[2]};
                double[] got = displayPoint(t, mx, my, mz, p);
                nearVec(want, got, "item display corner");
            }
        }
    }

    private static void nonUniformScaleRejectsCarriers() {
        GroupLine.Pose p = pose(0, 0, 0, 0, 0, 0, 1, 0, 0, 0, 2, 1, 1);
        check(GroupTransform.itemDisplay(p, 0, 0, 0, new double[]{0, 0, 0, 1}, new double[]{0, 0, 0, 1}) == null,
                "non-uniform scale is not drawn with a carrier");
        check(GroupTransform.blockDisplay(p, 0, 0, 0)[7] == 2f, "block display keeps the per-axis scale");
    }

    /**
     * Where a display with transformation {@code t} puts model point {@code (ux, uy, uz)}, the display sitting at the
     * group's position: {@code pos + t + L * (S * (R * u))} for translation t, left L, scale S, right R.
     */
    private static double[] displayPoint(float[] t, double ux, double uy, double uz, GroupLine.Pose p) {
        double[] right = {t[10], t[11], t[12], t[13]};
        double[] left = {t[3], t[4], t[5], t[6]};
        double[] r = GroupTransform.rotate(right, ux, uy, uz);
        double[] rot = GroupTransform.rotate(left, t[7] * r[0], t[8] * r[1], t[9] * r[2]);
        return new double[]{p.px() + t[0] + rot[0], p.py() + t[1] + rot[1], p.pz() + t[2] + rot[2]};
    }

    /** A pose with a random unit orientation, pivot and scale (uniform when {@code uniform}). */
    private static GroupLine.Pose randomPose(Random r, boolean uniform) {
        double[] q = randomUnit(r);
        double s = 0.5 + r.nextDouble();
        double sy = uniform ? s : 0.5 + r.nextDouble();
        double sz = uniform ? s : 0.5 + r.nextDouble();
        return new GroupLine.Pose("t", "sable", "overworld",
                r.nextGaussian() * 50, r.nextGaussian() * 50, r.nextGaussian() * 50,
                q[0], q[1], q[2], q[3],
                r.nextGaussian() * 5, r.nextGaussian() * 5, r.nextGaussian() * 5,
                s, sy, sz, false);
    }

    private static GroupLine.Pose pose(double px, double py, double pz, double qx, double qy, double qz, double qw,
                                       double pivX, double pivY, double pivZ, double sx, double sy, double sz) {
        return new GroupLine.Pose("t", "sable", "overworld", px, py, pz, qx, qy, qz, qw,
                pivX, pivY, pivZ, sx, sy, sz, false);
    }

    private static double[] randomUnit(Random r) {
        double[] q = {r.nextGaussian(), r.nextGaussian(), r.nextGaussian(), r.nextGaussian()};
        double n = Math.sqrt(q[0] * q[0] + q[1] * q[1] + q[2] * q[2] + q[3] * q[3]);
        for (int i = 0; i < 4; i++) {
            q[i] /= n;
        }
        return q;
    }
}
