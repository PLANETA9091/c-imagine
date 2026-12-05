package dev.cim.spin;

import java.util.Random;

/** Self-test for {@link SpinChain}: pivot fixity, shortest-arc steps, continuity, rates. */
public final class SpinChainSelftest {

    private SpinChainSelftest() {
    }

    public static void main(String[] args) {
        int failures = run();
        System.out.println(failures == 0 ? "SpinChainSelftest: all checks pass" : "SpinChainSelftest: " + failures + " failures");
        if (failures != 0) {
            System.exit(1);
        }
    }

    public static int run() {
        int fail = 0;
        int checks = 0;
        Random rnd = new Random(7);
        // 1. The pivot is fixed under the transform, for random axes, angles and pivot offsets.
        for (int i = 0; i < 2000; i++) {
            double[] axis = unit(rnd);
            double ang = rnd.nextDouble() * 720 - 360;
            double[] d = {rnd.nextDouble() - 0.5, rnd.nextDouble() - 0.5, rnd.nextDouble() - 0.5};
            double[] q = SpinChain.quaternion(axis, ang);
            double[] t = SpinChain.translation(q, d);
            double[] rp = SpinChain.rotate(q, d);
            checks++;
            // The pivot (display coords d) maps to R d + t, which must equal d.
            if (maxDiff(new double[] {rp[0] + t[0], rp[1] + t[1], rp[2] + t[2]}, d) > 1e-9) {
                fail++;
                System.out.println("FAIL pivot not fixed");
                break;
            }
        }
        // 2. Rotation preserves lengths (a rigid turn).
        for (int i = 0; i < 500; i++) {
            double[] q = SpinChain.quaternion(unit(rnd), rnd.nextDouble() * 360);
            double[] v = {rnd.nextDouble(), rnd.nextDouble(), rnd.nextDouble()};
            double[] r = SpinChain.rotate(q, v);
            checks++;
            if (Math.abs(len(r) - len(v)) > 1e-9) {
                fail++;
                System.out.println("FAIL rotation changes length");
                break;
            }
        }
        // 3. Right-handed sense: +90 degrees about +Y takes +Z to +X (Create's sense for positive RPM).
        checks++;
        double[] z = SpinChain.rotate(SpinChain.quaternion(new double[] {0, 1, 0}, 90), new double[] {0, 0, 1});
        if (maxDiff(z, new double[] {1, 0, 0}) > 1e-9) {
            fail++;
            System.out.println("FAIL handedness");
        }
        // 4. Interval and step: the step per segment is at most 170 degrees, and no more than 10 ticks.
        for (double rpm = -256; rpm <= 256; rpm += 0.5) {
            int iv = SpinChain.intervalTicks(rpm);
            checks++;
            if (iv < 1 || iv > 10 || SpinChain.degreesPerTick(rpm) * iv > SpinChain.MAX_STEP_DEG + 1e-9) {
                fail++;
                System.out.println("FAIL interval for rpm " + rpm + " = " + iv);
                break;
            }
        }
        // 5. Rates the report uses: 32 RPM is 10 ticks (2 per second); 256 RPM is 2 ticks (10 per second).
        checks++;
        if (SpinChain.intervalTicks(32) != 10 || Math.abs(SpinChain.packetsPerSecond(32) - 2.0) > 1e-9) {
            fail++;
            System.out.println("FAIL rate at 32 RPM");
        }
        checks++;
        if (SpinChain.intervalTicks(256) != 2 || Math.abs(SpinChain.packetsPerSecond(256) - 10.0) > 1e-9) {
            fail++;
            System.out.println("FAIL rate at 256 RPM");
        }
        // 6. Continuity: successive segment end poses are one step apart, each step a short arc (dot >= 0).
        double rpm = -96;
        int iv = SpinChain.intervalTicks(rpm);
        double prevAng = SpinChain.angleDeg(30, rpm, 0);
        double[] prevQ = SpinChain.quaternion(new double[] {0, 1, 0}, prevAng);
        for (int k = 1; k <= 200; k++) {
            double ang = SpinChain.angleDeg(30, rpm, (long) k * iv);
            double[] q = SpinChain.quaternion(new double[] {0, 1, 0}, ang);
            double dot = prevQ[0] * q[0] + prevQ[1] * q[1] + prevQ[2] * q[2] + prevQ[3] * q[3];
            checks++;
            if (dot < 0 || Math.abs(Math.abs(ang - prevAng) - Math.abs(rpm) * 6.0 * iv / 20.0) > 1e-9) {
                fail++;
                System.out.println("FAIL segment " + k);
                break;
            }
            prevAng = ang;
            prevQ = q;
        }
        // 7. Create's formula: 32 RPM after 20 ticks (1 s) is 192 degrees more than the offset.
        checks++;
        if (Math.abs(SpinChain.angleDeg(22.5, 32, 20) - (22.5 + 192)) > 1e-9) {
            fail++;
            System.out.println("FAIL Create formula");
        }
        System.out.println("SpinChainSelftest checks: " + checks);
        return fail;
    }

    private static double[] unit(Random r) {
        double[] v = {r.nextGaussian(), r.nextGaussian(), r.nextGaussian()};
        double l = len(v);
        return new double[] {v[0] / l, v[1] / l, v[2] / l};
    }

    private static double len(double[] v) {
        return Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
    }

    private static double maxDiff(double[] a, double[] b) {
        double m = 0;
        for (int i = 0; i < a.length; i++) {
            m = Math.max(m, Math.abs(a[i] - b[i]));
        }
        return m;
    }
}
