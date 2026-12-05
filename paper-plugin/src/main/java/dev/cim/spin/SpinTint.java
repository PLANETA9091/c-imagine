package dev.cim.spin;

/**
 * Per-quad tint that tells the spin shader how an element turns (universal render, spin runtime).
 *
 * One 32-bit ARGB value per element (the tint of every face of that element). Layout:
 * <pre>
 *   A[7:0]   0xE5                 marker, part 1
 *   R[7:4]   0xA                  marker, part 2 (12-bit marker in total)
 *   R[3:0]   halfP                half extent on the first perpendicular axis, 1/16 block (0..15)
 *   G[7:4]   halfQ                half extent on the second perpendicular axis, 1/16 block (0..15)
 *   G[3:2]   axis                 0 = X, 1 = Y, 2 = Z (3 is invalid)
 *   G[1:0]   speed[9:8]           signed RPM, 10-bit two's complement
 *   B[7:0]   speed[7:0]
 * </pre>
 * Speed is an integer RPM in -512..511, so every integer RPM in -256..256 (Create's controller range)
 * is exact. A fractional speed is rounded to the nearest integer; {@link #quantize} reports the error.
 */
public final class SpinTint {

    public static final int MARKER_A = 0xE5;
    public static final int MARKER_R_NIBBLE = 0xA;
    public static final int SPEED_MIN = -512;
    public static final int SPEED_MAX = 511;

    private SpinTint() {
    }

    /** A decoded marker. */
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
        if (halfP < 0 || halfP > 15 || halfQ < 0 || halfQ > 15) {
            throw new IllegalArgumentException("half extents must be 0..15 (1/16 block): " + halfP + ", " + halfQ);
        }
        int speed = rpm & 0x3FF;
        int a = MARKER_A;
        int r = (MARKER_R_NIBBLE << 4) | halfP;
        int g = (halfQ << 4) | (axis << 2) | (speed >> 8);
        int b = speed & 0xFF;
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    /** Decodes a tint, or null when it is not a spin marker (a vanilla tint or an invalid axis). */
    public static Tint decode(int argb) {
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >> 16) & 0xFF;
        int g = (argb >> 8) & 0xFF;
        int b = argb & 0xFF;
        if (a != MARKER_A || (r >> 4) != MARKER_R_NIBBLE) {
            return null;
        }
        int axis = (g >> 2) & 3;
        if (axis == 3) {
            return null;
        }
        int speed = ((g & 3) << 8) | b;
        if (speed >= 512) {
            speed -= 1024;
        }
        return new Tint(axis, speed, r & 15, g >> 4);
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
