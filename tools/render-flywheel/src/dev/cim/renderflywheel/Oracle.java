package dev.cim.renderflywheel;

/**
 * Independent oracle for the rotation of a Create kinetic instance. Plain doubles, no Minecraft,
 * no Flywheel, no Create code.
 *
 * Physical definition: a kinetic speed of S RPM is 360 * S / 60 degrees per second. Game time runs
 * at 20 ticks per second. Create's stored instance speed is 6.0f * S (javap, RotatingInstance.setup).
 *
 * Shader side (Flywheel 1.0.6 frame.glsl, FrameUniforms.writeTime, and Create rotating.vert):
 * flw_renderSeconds = (ticks + partialTick) / 20, degrees = offset + flw_renderSeconds * speed.
 */
public final class Oracle {

    private Oracle() {}

    /** Degrees per second for a kinetic speed in RPM, from the physical definition. */
    public static double degPerSecond(double rpm) {
        return 360.0 * rpm / 60.0;
    }

    /** Expected angle in degrees after {@code ticks} game ticks (may be fractional), from the physical definition. */
    public static double expectedAngleDeg(double rpm, double offsetDeg, double ticks) {
        return offsetDeg + degPerSecond(rpm) * (ticks / 20.0);
    }

    /** Rodrigues' rotation formula: v rotated about unit axis k by angleDeg (right-handed). */
    public static double[] rodrigues(double[] v, double[] k, double angleDeg) {
        double a = Math.toRadians(angleDeg);
        double c = Math.cos(a);
        double s = Math.sin(a);
        double kv = dot(k, v);
        double[] kxv = cross(k, v);
        double[] out = new double[3];
        for (int i = 0; i < 3; i++) {
            out[i] = v[i] * c + kxv[i] * s + k[i] * kv * (1 - c);
        }
        return out;
    }

    /**
     * Port of Flywheel quaternion.glsl: quaternionDegrees(axis, angle) then rotateByQuaternion.
     * Compared against rodrigues() and JOML to check the port.
     */
    public static double[] glslKinetic(double[] v, double[] axis, double angleDeg) {
        double half = Math.toRadians(angleDeg) * 0.5;
        double sh = Math.sin(half);
        double w = Math.cos(half);
        double[] i = {axis[0] * sh, axis[1] * sh, axis[2] * sh};
        return rotateByQuaternion(v, i, w);
    }

    /** rotateByQuaternion from quaternion.glsl: v + 2 * cross(i, cross(i, v) + w * v). */
    public static double[] rotateByQuaternion(double[] v, double[] qxyz, double qw) {
        double[] iv = cross(qxyz, v);
        double[] t = {iv[0] + qw * v[0], iv[1] + qw * v[1], iv[2] + qw * v[2]};
        double[] c = cross(qxyz, t);
        return new double[] {v[0] + 2 * c[0], v[1] + 2 * c[1], v[2] + 2 * c[2]};
    }

    public static double dot(double[] a, double[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }

    public static double[] cross(double[] a, double[] b) {
        return new double[] {
            a[1] * b[2] - a[2] * b[1],
            a[2] * b[0] - a[0] * b[2],
            a[0] * b[1] - a[1] * b[0]
        };
    }

    public static double maxAbsDiff(double[] a, double[] b) {
        double m = 0;
        for (int i = 0; i < a.length; i++) {
            m = Math.max(m, Math.abs(a[i] - b[i]));
        }
        return m;
    }
}
