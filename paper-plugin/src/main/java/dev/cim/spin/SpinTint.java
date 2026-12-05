package dev.cim.spin;

/**
 * Per-quad tint that tells the spin shader how an element turns (universal render, spin runtime).
 *
 * One 32-bit ARGB value per element (the tint of every face of that element). Layout, all 32 bits used:
 * <pre>
 *   A[7:2]   0x39                 marker, part 1 (6 bits)
 *   A[1:0]   axis                 0 = X, 1 = Y, 2 = Z (3 is invalid)
 *   R[7:2]   halfP                half extent on the first perpendicular axis, 1/64 block (0..63)
 *   R[1:0]   0b10                 marker, part 2 (2 bits; marker is 8 bits in total)
 *   G[7:2]   halfQ                half extent on the second perpendicular axis, 1/64 block (0..63)
 *   G[1:0]   speed[9:8]           signed RPM, 10-bit two's complement
 *   B[7:0]   speed[7:0]
 * </pre>
 * The elements of one part share one spin line, so the shader pivots every element about the line through the
 * part's pivot. An element whose centre is off that line has no field for its offset: the generator refuses it
 * (see SpinPack), because a 32-bit tint holds axis (2), extents (6 + 6), speed (10) and an 8-bit marker, and
 * no room is left for two offsets.
 *
 * Speed is an integer RPM in -512..511; every integer RPM in -256..256 is exact. A fractional speed is rounded
 * to the nearest integer; {@link #quantize} reports the error.
 */
public final class SpinTint {

    public static final int MARKER_A_HIGH = 0x39;
    public static final int MARKER_R_LOW = 0x2;
    public static final int EXTENT_MAX = 63;
    public static final int SPEED_MIN = -512;
    public static final int SPEED_MAX = 511;

    private SpinTint() {
    }

    /** A decoded marker. Extents are in 1/64 block. */
    public record Tint(int axis, int rpm, int halfP, int halfQ) {
    }

    /** A speed quantized to the tint: the integer RPM and the absolute error in RPM. */
    public record Quantized(int rpm, double error) {
    }

    /** Packs one element's spin parameters into a 32-bit ARGB value. */
    public static int encode(int axis, int rpm, int halfP, int halfQ) {
        if (axis < 0 || axis > 2) {
            throw new IllegalArgumentException("axis must be 0..2: " + axis);
        }
        if (rpm < SPEED_MIN || rpm > SPEED_MAX) {
            throw new IllegalArgumentException("rpm must be " + SPEED_MIN + ".." + SPEED_MAX + ": " + rpm);
        }
        if (halfP < 0 || halfP > EXTENT_MAX || halfQ < 0 || halfQ > EXTENT_MAX) {
            throw new IllegalArgumentException("half extents must be 0..63 (1/64 block): " + halfP + ", " + halfQ);
        }
        int speed = rpm & 0x3FF;
        int a = (MARKER_A_HIGH << 2) | axis;
        int r = (halfP << 2) | MARKER_R_LOW;
        int g = (halfQ << 2) | (speed >> 8);
        int b = speed & 0xFF;
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    /** Decodes a tint, or null when it is not a spin marker (a vanilla tint or an invalid axis). */
    public static Tint decode(int argb) {
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >> 16) & 0xFF;
        int g = (argb >> 8) & 0xFF;
        int b = argb & 0xFF;
        if ((a >> 2) != MARKER_A_HIGH || (r & 3) != MARKER_R_LOW) {
            return null;
        }
        int axis = a & 3;
        if (axis == 3) {
            return null;
        }
        int speed = ((g & 3) << 8) | b;
        if (speed >= 512) {
            speed -= 1024;
        }
        return new Tint(axis, speed, r >> 2, g >> 2);
    }

    /** The integer RPM nearest to {@code speed}, clamped to the tint range, and the error it introduces. */
    public static Quantized quantize(double speed) {
        if (Double.isNaN(speed)) {
            throw new IllegalArgumentException("speed is NaN");
        }
        long rounded = Math.round(speed);
        int rpm = (int) Math.max(SPEED_MIN, Math.min(SPEED_MAX, rounded));
        return new Quantized(rpm, Math.abs(speed - rpm));
    }
}
