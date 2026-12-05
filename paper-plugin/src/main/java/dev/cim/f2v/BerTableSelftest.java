package dev.cim.f2v;

import java.util.List;
import java.util.Map;

/**
 * Selftest for {@link BerTable}: the counter-yaw composition (an outer yaw of PI applied after the companion's transform
 * returns the captured transform, checked on random points), quaternion product consistency, parsing of groups.json, and
 * the signature. The algebra is checked here; the renderer's yaw convention is not (that is an in-game check).
 */
public final class BerTableSelftest {

    private BerTableSelftest() {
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

    /** Deterministic pseudo-random number in [-1, 1). */
    private static double rnd(long[] st) {
        st[0] = st[0] * 6364136223846793005L + 1442695040888963407L;
        return ((st[0] >>> 11) * 0x1.0p-53) * 2 - 1;
    }

    private static double[] unitQuat(long[] st) {
        double[] q = {rnd(st), rnd(st), rnd(st), rnd(st)};
        double n = Math.sqrt(q[0] * q[0] + q[1] * q[1] + q[2] * q[2] + q[3] * q[3]);
        for (int i = 0; i < 4; i++) {
            q[i] /= n;
        }
        return q;
    }

    public static void main(String[] args) {
        long[] st = {987654321L};
        for (int trial = 0; trial < 200; trial++) {
            double[][] a = new double[3][3];
            for (int r = 0; r < 3; r++) {
                for (int c = 0; c < 3; c++) {
                    a[r][c] = rnd(st) * 2;
                }
            }
            if (Math.abs(DisplayTransform.det3(a)) < 1e-3) {
                continue;
            }
            double[] b = {rnd(st), rnd(st), rnd(st)};
            DisplayTransform.Transform tr = DisplayTransform.fromAffine(a, b);
            BerTable.Companion comp = BerTable.withCounterYaw(0, "m", tr);
            double[] p = {rnd(st), rnd(st), rnd(st)};
            // the captured transform on p
            double[] want = DisplayTransform.apply(tr, p);
            // the companion transform, then the outer yaw of PI (the renderer convention the rig assumes)
            double[] inner = comp.translation().clone();
            double[] lin = DisplayTransform.mv(DisplayTransform.linearOf(new DisplayTransform.Transform(
                    new double[3], comp.left(), comp.scale(), comp.right(), comp.mirrored())), p);
            for (int k = 0; k < 3; k++) {
                inner[k] += lin[k];
            }
            double[] got = BerTable.qrot(BerTable.YAW_PI, inner);
            boolean ok = true;
            for (int k = 0; k < 3; k++) {
                ok &= Math.abs(got[k] - want[k]) < 1e-9;
            }
            check(ok, "trial " + trial + ": yaw(companion(p)) equals the captured transform");
        }
        // quaternion product matches rotation composition: qrot(q1*q2, v) == qrot(q1, qrot(q2, v))
        for (int trial = 0; trial < 100; trial++) {
            double[] q1 = unitQuat(st), q2 = unitQuat(st);
            double[] v = {rnd(st), rnd(st), rnd(st)};
            double[] lhs = BerTable.qrot(BerTable.qmul(q1, q2), v);
            double[] rhs = BerTable.qrot(q1, BerTable.qrot(q2, v));
            boolean ok = true;
            for (int k = 0; k < 3; k++) {
                ok &= Math.abs(lhs[k] - rhs[k]) < 1e-9;
            }
            check(ok, "trial " + trial + ": quaternion product composes rotations");
        }
        // parsing groups.json (the DrawPackBuild format)
        String json = "{\"create:shaft\":{\"block_entity\":\"create:shaft\",\"groups\":[{\"model\":\"c-imagine:_ber/create/shaft/0\","
                + "\"translation\":[0.25,0.5,0.0],\"left_rotation\":[0,0,0,1],\"scale\":[1,1,1],\"right_rotation\":[0,0,0,1],"
                + "\"mirrored\":false,\"quads\":4,\"converted\":4}]}}";
        Map<String, List<BerTable.Companion>> table = BerTable.parse(json);
        check(table.containsKey("create:shaft") && table.get("create:shaft").size() == 1, "one companion for the host block");
        BerTable.Companion c = table.get("create:shaft").get(0);
        check("c-imagine:_ber/create/shaft/0".equals(c.model()), "model id carried");
        // counter-yaw on the translation (0.25, 0.5, 0) gives (-0.25, 0.5, 0)
        check(Math.abs(c.translation()[0] + 0.25) < 1e-9 && Math.abs(c.translation()[2]) < 1e-9, "translation is yawed by PI");
        String sig = BerTable.sig(c);
        check(sig.startsWith("ber:0|c-imagine:_ber/create/shaft/0|"), "signature prefix is ber:<index>|<model>|");
        check(BerTable.isCompanionSig(sig) && !BerTable.isCompanionSig("default") && !BerTable.isCompanionSig("0|x|y"),
                "companion signatures are recognised, multipart ones are not");
        BerTable.Companion other = BerTable.withCounterYaw(0, "c-imagine:_ber/create/shaft/0",
                new DisplayTransform.Transform(new double[] {0.3, 0.5, 0}, new double[] {0, 0, 0, 1}, new double[] {1, 1, 1},
                        new double[] {0, 0, 0, 1}, false));
        check(!sig.equals(BerTable.sig(other)), "a different transform gives a different signature");
        check(sig.equals(BerTable.sig(c)), "the same transform gives the same signature");
        // loadOrEmpty: the table file in a pack directory, and an empty table when there is no file
        try {
            java.nio.file.Path dir = java.nio.file.Files.createTempDirectory("ber");
            java.nio.file.Files.writeString(dir.resolve(BerTable.FILE), json);
            check(BerTable.loadOrEmpty(dir).containsKey("create:shaft"), "loadOrEmpty reads the table file");
            java.nio.file.Path none = java.nio.file.Files.createTempDirectory("ber-none");
            check(BerTable.loadOrEmpty(none).isEmpty(), "loadOrEmpty is empty when the file is absent");
        } catch (java.io.IOException io) {
            check(false, "loadOrEmpty io: " + io);
        }
        System.out.println(bad == 0 ? "BerTableSelftest: ALL PASS (" + checks + " checks)"
                : "BerTableSelftest: " + bad + " of " + checks + " FAILED");
        System.exit(bad == 0 ? 0 : 1);
    }
}
