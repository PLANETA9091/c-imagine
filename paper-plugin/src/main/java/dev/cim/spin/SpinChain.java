package dev.cim.spin;

/**
 * The general spin path (spin runtime, round 4): one ItemDisplay per rotating part, spun by a chain of
 * interpolated transformation updates instead of a shader. Pure math; no Bukkit types.
 *
 * Conventions (all checked by {@code SpinChainSelftest}):
 * <ul>
 *   <li>Angles follow Create's kinetic formula: {@code angle = offset + 6 * rpm * t / 20} degrees at t game ticks.
 *       Positive RPM is a right-handed turn about the positive axis.</li>
 *   <li>A display's transformation applies {@code x -> t + R(x - C)} to its model, where C is the model centre
 *       (the display's origin) and R the left rotation. For a rotation about an axis through the pivot
 *       P = C + d, the translation is {@code t = d - R d}, which keeps P fixed.</li>
 *   <li>Each update is a segment: the client interpolates from the transform it shows to the new one over
 *       {@link #intervalTicks} ticks. The step per update is kept at or below {@link #MAX_STEP_DEG} so the
 *       client's slerp takes the short arc. Each update starts from the previous end pose, so the chain is
 *       continuous while updates keep arriving.</li>
 * </ul>
 */
public final class SpinChain {

    /** Largest rotation per segment (degrees). Below 180, so the short arc is the segment. */
    public static final double MAX_STEP_DEG = 170.0;
    /** Longest segment in ticks (the update rate floor, 20 / 10 = 2 per second). */
    public static final int MAX_INTERVAL_TICKS = 10;

    private SpinChain() {
    }

    /** Degrees per game tick for a kinetic speed in RPM (6 degrees per second per RPM, 20 ticks per second). */
    public static double degreesPerTick(double rpm) {
        return Math.abs(rpm) * 6.0 / 20.0;
    }

    /** Ticks per segment: the largest interval whose step stays within {@link #MAX_STEP_DEG}, capped at 10, at least 1. */
    public static int intervalTicks(double rpm) {
        double perTick = degreesPerTick(rpm);
        if (perTick == 0.0) {
            return MAX_INTERVAL_TICKS;
        }
        int t = (int) Math.floor(MAX_STEP_DEG / perTick);
        return Math.max(1, Math.min(MAX_INTERVAL_TICKS, t));
    }

    /** Transform updates per second for a speed (one per segment). */
    public static double packetsPerSecond(double rpm) {
        return 20.0 / intervalTicks(rpm);
    }

    /** Create's angle after {@code ticks} game ticks from the offset (degrees). */
    public static double angleDeg(double offsetDeg, double rpm, long ticks) {
        return offsetDeg + 6.0 * rpm * ticks / 20.0;
    }

    /**
     * The left-rotation quaternion (x, y, z, w) for a right-handed rotation of {@code angleDeg} about the unit
     * {@code axis}.
     */
    public static double[] quaternion(double[] axis, double angleDeg) {
        double h = Math.toRadians(angleDeg) * 0.5;
        double s = Math.sin(h);
        return new double[] {axis[0] * s, axis[1] * s, axis[2] * s, Math.cos(h)};
    }

    /**
     * The display translation (block units) that keeps the pivot P = C + {@code d} fixed under the rotation
     * {@code q}: t = d - R d. {@code d} is the pivot offset from the model centre, in block units.
     */
    public static double[] translation(double[] q, double[] d) {
        double[] rd = rotate(q, d);
        return new double[] {d[0] - rd[0], d[1] - rd[1], d[2] - rd[2]};
    }

    /** Rotates a vector by the unit quaternion q = (x, y, z, w). */
    public static double[] rotate(double[] q, double[] v) {
        double x = q[0];
        double y = q[1];
        double z = q[2];
        double w = q[3];
        // v' = v + 2w (u x v) + 2 u x (u x v), u = (x, y, z)
        double cx = y * v[2] - z * v[1];
        double cy = z * v[0] - x * v[2];
        double cz = x * v[1] - y * v[0];
        double dx = y * cz - z * cy;
        double dy = z * cx - x * cz;
        double dz = x * cy - y * cx;
        return new double[] {v[0] + 2 * w * cx + 2 * dx, v[1] + 2 * w * cy + 2 * dy, v[2] + 2 * w * cz + 2 * dz};
    }

    /**
     * The model's entity location for a pivot at {@code worldPivot} (block coordinates): the display origin sits at
     * the world pivot minus d, so the pivot lands on the world pivot.
     */
    public static double[] entityLocation(double[] worldPivot, double[] d) {
        return new double[] {worldPivot[0] - d[0], worldPivot[1] - d[1], worldPivot[2] - d[2]};
    }
}
