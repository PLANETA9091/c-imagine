package dev.cim.group;

/**
 * The rigid transform of a moving group, applied to its display entities. Pure math (no Bukkit types).
 *
 * <p>A group pose maps a local point to the world: {@code world(p) = pos + Q * (S * (p - pivot))}. The
 * root sits at {@code pos}; every display is a passenger of the root, so a display's own transformation is
 * relative to {@code pos}. The transformation of a Bukkit display is {@code T(t) * L * S * R} applied to the
 * model: translation {@code t}, left rotation {@code L}, scale {@code S}, right rotation {@code R}. Arrays are
 * {@code float[14]}: {@code t x y z}, {@code L x y z w}, {@code S x y z}, {@code R x y z w}.
 */
public final class GroupTransform {

    /** Length of a transformation array. */
    public static final int LENGTH = 14;

    private GroupTransform() {
    }

    /**
     * The transformation of a {@code BlockDisplay} for the cell whose minimum corner is {@code (cx, cy, cz)}. The
     * block model spans {@code [0,1]^3} from the display origin, so the translation is {@code Q * S * (c - pivot)}
     * and the left rotation is {@code Q}. Works for non-uniform scale.
     */
    public static float[] blockDisplay(GroupLine.Pose p, double cx, double cy, double cz) {
        double[] q = unit(p.qx(), p.qy(), p.qz(), p.qw());
        double[] t = rotate(q,
                p.sx() * (cx - p.pivX()),
                p.sy() * (cy - p.pivY()),
                p.sz() * (cz - p.pivZ()));
        return pack(t, q, new double[]{p.sx(), p.sy(), p.sz()}, new double[]{0, 0, 0, 1});
    }

    /**
     * The transformation of an {@code ItemDisplay} carrying a mod block, centred on the cell. The carrier's own
     * rotations (its left rotation {@code leftCarrier}, its right rotation {@code rightCarrier}, both x y z w) are
     * composed with the group's: left {@code = Q * leftCarrier}, right {@code = rightCarrier}, translation
     * {@code Q * S * (c + 0.5 - pivot)}. The group scale must be uniform, because the carrier scale is applied
     * before the group rotation; returns null otherwise.
     */
    public static float[] itemDisplay(GroupLine.Pose p, double cx, double cy, double cz,
                                      double[] leftCarrier, double[] rightCarrier) {
        if (Math.abs(p.sx() - p.sy()) > 1e-9 || Math.abs(p.sx() - p.sz()) > 1e-9) {
            return null;
        }
        double[] q = unit(p.qx(), p.qy(), p.qz(), p.qw());
        double s = p.sx();
        double[] t = rotate(q,
                s * (cx + 0.5 - p.pivX()),
                s * (cy + 0.5 - p.pivY()),
                s * (cz + 0.5 - p.pivZ()));
        double[] left = unit(quatMul(q, leftCarrier));
        return pack(t, left, new double[]{s, s, s}, unit(rightCarrier));
    }

    /** The world position of local point (x, y, z): {@code pos + Q * (S * (p - pivot))}. */
    public static double[] toWorld(GroupLine.Pose p, double x, double y, double z) {
        double[] q = unit(p.qx(), p.qy(), p.qz(), p.qw());
        double[] r = rotate(q, p.sx() * (x - p.pivX()), p.sy() * (y - p.pivY()), p.sz() * (z - p.pivZ()));
        return new double[]{p.px() + r[0], p.py() + r[1], p.pz() + r[2]};
    }

    /** Rotates the vector (x, y, z) by the unit quaternion {@code q} (x, y, z, w). */
    public static double[] rotate(double[] q, double x, double y, double z) {
        double qx = q[0];
        double qy = q[1];
        double qz = q[2];
        double qw = q[3];
        // t = 2 * (u x v); v' = v + w * t + u x t, with u the vector part of q
        double tx = 2 * (qy * z - qz * y);
        double ty = 2 * (qz * x - qx * z);
        double tz = 2 * (qx * y - qy * x);
        return new double[]{
                x + qw * tx + (qy * tz - qz * ty),
                y + qw * ty + (qz * tx - qx * tz),
                z + qw * tz + (qx * ty - qy * tx)};
    }

    /** Hamilton product {@code a * b} of quaternions (x, y, z, w); {@code rotate(a*b, v) == rotate(a, rotate(b, v))}. */
    public static double[] quatMul(double[] a, double[] b) {
        double ax = a[0];
        double ay = a[1];
        double az = a[2];
        double aw = a[3];
        double bx = b[0];
        double by = b[1];
        double bz = b[2];
        double bw = b[3];
        return new double[]{
                aw * bx + ax * bw + ay * bz - az * by,
                aw * by - ax * bz + ay * bw + az * bx,
                aw * bz + ax * by - ay * bx + az * bw,
                aw * bw - ax * bx - ay * by - az * bz};
    }

    /** The quaternion normalised to unit length. */
    static double[] unit(double x, double y, double z, double w) {
        double n = Math.sqrt(x * x + y * y + z * z + w * w);
        if (n == 0) {
            return new double[]{0, 0, 0, 1};
        }
        return new double[]{x / n, y / n, z / n, w / n};
    }

    private static double[] unit(double[] q) {
        return unit(q[0], q[1], q[2], q[3]);
    }

    private static float[] pack(double[] t, double[] left, double[] scale, double[] right) {
        return new float[]{
                (float) t[0], (float) t[1], (float) t[2],
                (float) left[0], (float) left[1], (float) left[2], (float) left[3],
                (float) scale[0], (float) scale[1], (float) scale[2],
                (float) right[0], (float) right[1], (float) right[2], (float) right[3]};
    }
}
