package dev.cim.rendercapture;

import net.minecraft.client.model.geom.ModelPart;

/**
 * Rigid part poses as display transforms: a translation in blocks and a unit quaternion.
 *
 * <p>The local transform of a ModelPart is what vanilla {@code ModelPart.translateAndRotate} does
 * (1.21.1 merged jar, checked with javap): translate (x, y, z) / 16, then one rotation
 * {@code Quaternionf.rotationZYX(zRot, yRot, xRot)}, i.e. q = qz * qy * qx. The world transform of
 * a part is the product of its ancestors' locals, composed as (t, q) pairs:
 * {@code t = tp + rotate(qp, tl)} and {@code q = qp * ql}. Scale is not represented; callers must
 * check that the part scales are 1.
 *
 * <p>Layout of a transform array: {@code [tx, ty, tz, qx, qy, qz, qw]} (7 doubles). The methods
 * take output arrays and allocate nothing, so the benchmark measures the arithmetic.
 */
public final class PoseMath {

    public static final int STRIDE = 7;

    private PoseMath() {}

    /** Scratch needed by {@link #local}: 12 doubles. */
    public static double[] newScratch() {
        return new double[12];
    }

    /** Local transform of one part, from its own fields only. out has STRIDE slots. */
    public static void local(ModelPart p, double[] out, double[] s) {
        // s layout: qz [0..3], qy [4..7], qx [8..11]
        halfAxis(p.zRot, 2, s, 0);
        halfAxis(p.yRot, 1, s, 4);
        halfAxis(p.xRot, 0, s, 8);
        mul(s, 4, s, 8, out, 3);   // out.q = qy * qx (temporarily)
        mul(s, 0, out, 3, out, 3); // out.q = qz * (qy * qx); reads out.q before it writes
        out[0] = p.x / 16.0;
        out[1] = p.y / 16.0;
        out[2] = p.z / 16.0;
    }

    /**
     * World transform: {@code out = parent * local}, as (t, q) pairs. out must not alias the inputs.
     */
    public static void compose(double[] parent, double[] local, double[] out) {
        double px = parent[3], py = parent[4], pz = parent[5], pw = parent[6];
        double lx = local[0], ly = local[1], lz = local[2];
        // rotate(qp, tl) = tl + 2w(u x tl) + 2u x (u x tl), u = (px, py, pz)
        double cx = py * lz - pz * ly;
        double cy = pz * lx - px * lz;
        double cz = px * ly - py * lx;
        double dx = py * cz - pz * cy;
        double dy = pz * cx - px * cz;
        double dz = px * cy - py * cx;
        out[0] = parent[0] + lx + 2.0 * (pw * cx + dx);
        out[1] = parent[1] + ly + 2.0 * (pw * cy + dy);
        out[2] = parent[2] + lz + 2.0 * (pw * cz + dz);
        mul(parent, 3, local, 3, out, 3);
    }

    /** Column-major 4x4 (JOML / Matrix4f.get layout) of a rigid transform. */
    public static void toMatrix(double[] tq, float[] m16) {
        double x = tq[3], y = tq[4], z = tq[5], w = tq[6];
        m16[0] = (float) (1 - 2 * (y * y + z * z));
        m16[1] = (float) (2 * (x * y + z * w));
        m16[2] = (float) (2 * (x * z - y * w));
        m16[3] = 0f;
        m16[4] = (float) (2 * (x * y - z * w));
        m16[5] = (float) (1 - 2 * (x * x + z * z));
        m16[6] = (float) (2 * (y * z + x * w));
        m16[7] = 0f;
        m16[8] = (float) (2 * (x * z + y * w));
        m16[9] = (float) (2 * (y * z - x * w));
        m16[10] = (float) (1 - 2 * (x * x + y * y));
        m16[11] = 0f;
        m16[12] = (float) tq[0];
        m16[13] = (float) tq[1];
        m16[14] = (float) tq[2];
        m16[15] = 1f;
    }

    /** Hamilton product of quaternions a[ao..ao+3] and b[bo..bo+3], written to out[oo..oo+3]. */
    static void mul(double[] a, int ao, double[] b, int bo, double[] out, int oo) {
        double ax = a[ao], ay = a[ao + 1], az = a[ao + 2], aw = a[ao + 3];
        double bx = b[bo], by = b[bo + 1], bz = b[bo + 2], bw = b[bo + 3];
        double x = aw * bx + ax * bw + ay * bz - az * by;
        double y = aw * by - ax * bz + ay * bw + az * bx;
        double z = aw * bz + ax * by - ay * bx + az * bw;
        double w = aw * bw - ax * bx - ay * by - az * bz;
        out[oo] = x;
        out[oo + 1] = y;
        out[oo + 2] = z;
        out[oo + 3] = w;
    }

    /** Quaternion of a rotation of {@code angle} radians about axis 0 (X), 1 (Y) or 2 (Z). */
    static void halfAxis(float angle, int axis, double[] q, int off) {
        double h = angle * 0.5;
        double s = Math.sin(h);
        q[off] = axis == 0 ? s : 0.0;
        q[off + 1] = axis == 1 ? s : 0.0;
        q[off + 2] = axis == 2 ? s : 0.0;
        q[off + 3] = Math.cos(h);
    }
}
