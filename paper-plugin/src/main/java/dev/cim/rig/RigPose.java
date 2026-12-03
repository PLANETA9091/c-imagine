package dev.cim.rig;

import java.util.List;
import java.util.Map;

/**
 * The display transformation of one rig part, from its rest matrix and the entity's body yaw. Pure matrix
 * math on column-major float[16] (element (row r, column c) at {@code m[c * 4 + r]}).
 *
 * <p>Chain, applied to a part-local point (model blocks, origin at the part pivot):
 * {@code D = Ry(180 - bodyYaw) * S(-1,-1,1) * T(0, feetOffset, 0) * [R | t/16]}. The rest matrix is the part's
 * pivot chain in pixels, so its translation is divided by 16. The mob renderer's vanilla chain is
 * {@code rotate(180 - yBodyRot)}, {@code scale(-1,-1,1)}, {@code translate(0,-1.501,0)} in model blocks;
 * the feet offset defaults to that and is checked in the gallery, not here [recalled].
 *
 * <p>An ItemDisplay centres its item model on its origin, so a point at element coordinate e lands at
 * (e - 8) / 16 blocks from the display origin. With the part's own box coordinates taken as element
 * coordinates plus 8 (see {@code EntityRigGeometry.DISPLAY_PIVOT}), that offset is the part-local point / 16,
 * which is why D applies to the part-local space directly.
 */
public final class RigPose {

    /** The mob renderer's feet offset, in model blocks (vanilla LivingEntityRenderer) [recalled]. */
    public static final float MOB_FEET_OFFSET = -1.501f;

    private RigPose() {
    }

    /**
     * The display matrix of one part (column-major, blocks), for a rest matrix in model pixels and a body
     * yaw in degrees.
     */
    public static float[] displayMatrix(float[] rest, float bodyYawDeg, float feetOffset) {
        float[] m = rest.clone();
        m[12] /= 16f;
        m[13] /= 16f;
        m[14] /= 16f;
        float[] feet = translation(0f, feetOffset, 0f);
        float[] flip = scale(-1f, -1f, 1f);
        float[] yaw = rotY((float) Math.toRadians(180.0 - bodyYawDeg));
        return mul(yaw, mul(flip, mul(feet, m)));
    }

    /**
     * The display matrix with its translation moved by {@code -offset} (blocks): the display sits at the entity
     * plus the offset the server gave a riding passenger, so the model is pulled back to the entity origin.
     */
    public static float[] compensate(float[] display, double[] offset) {
        float[] out = display.clone();
        out[12] -= (float) offset[0];
        out[13] -= (float) offset[1];
        out[14] -= (float) offset[2];
        return out;
    }

    /** Whether two column-major matrices agree within {@code eps} on every element. */
    public static boolean same(float[] a, float[] b, float eps) {
        if (a == null || b == null || a.length != b.length) {
            return false;
        }
        for (int i = 0; i < a.length; i++) {
            if (Math.abs(a[i] - b[i]) > eps) {
                return false;
            }
        }
        return true;
    }

    static float[] translation(float x, float y, float z) {
        return new float[] {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, x, y, z, 1};
    }

    static float[] scale(float x, float y, float z) {
        return new float[] {x, 0, 0, 0, 0, y, 0, 0, 0, 0, z, 0, 0, 0, 0, 1};
    }

    static float[] rotX(float a) {
        float c = (float) Math.cos(a);
        float s = (float) Math.sin(a);
        return new float[] {1, 0, 0, 0, 0, c, s, 0, 0, -s, c, 0, 0, 0, 0, 1};
    }

    static float[] rotZ(float a) {
        float c = (float) Math.cos(a);
        float s = (float) Math.sin(a);
        return new float[] {c, s, 0, 0, -s, c, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};
    }

    /**
     * The model-root matrix of a part from its chain, in pixels: for each link, translate(pivot) then rotate Z, Y,
     * X (vanilla {@code ModelPart.translateAndRotate}). A link whose name is in {@code overrides} uses its animated
     * rotation; NaN elements keep the rest value.
     */
    public static float[] chainMatrix(List<RigTable.Link> chain, Map<String, float[]> overrides) {
        float[] m = new float[] {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};
        for (RigTable.Link link : chain) {
            float rx = link.rx();
            float ry = link.ry();
            float rz = link.rz();
            float[] animated = overrides == null ? null : overrides.get(link.name());
            if (animated != null) {
                rx = Float.isNaN(animated[0]) ? rx : animated[0];
                ry = Float.isNaN(animated[1]) ? ry : animated[1];
                rz = Float.isNaN(animated[2]) ? rz : animated[2];
            }
            float[] local = mul(translation(link.px(), link.py(), link.pz()), mul(rotZ(rz), mul(rotY(ry), rotX(rx))));
            m = mul(m, local);
        }
        return m;
    }

    /** The matrix with its rotation columns multiplied by the shrink scale (translation unchanged). */
    public static float[] scaledLinear(float[] m, int scale) {
        float[] out = m.clone();
        for (int c = 0; c < 3; c++) {
            for (int r = 0; r < 3; r++) {
                out[c * 4 + r] *= scale;
            }
        }
        return out;
    }

    static float[] rotY(float a) {
        float c = (float) Math.cos(a);
        float s = (float) Math.sin(a);
        return new float[] {c, 0, -s, 0, 0, 1, 0, 0, s, 0, c, 0, 0, 0, 0, 1};
    }

    /** a * b for column-major 4x4 matrices. */
    static float[] mul(float[] a, float[] b) {
        float[] out = new float[16];
        for (int c = 0; c < 4; c++) {
            for (int r = 0; r < 4; r++) {
                float sum = 0;
                for (int k = 0; k < 4; k++) {
                    sum += a[k * 4 + r] * b[c * 4 + k];
                }
                out[c * 4 + r] = sum;
            }
        }
        return out;
    }
}
