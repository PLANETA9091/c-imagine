package dev.cim.spin;

/** Self-test for {@link SpinTint}: every axis, every half extent pattern, every speed in the tint range. */
public final class SpinTintSelftest {

    private SpinTintSelftest() {
    }

    public static void main(String[] args) {
        int failures = run();
        System.out.println(failures == 0 ? "SpinTintSelftest: all checks pass" : "SpinTintSelftest: " + failures + " failures");
        if (failures != 0) {
            System.exit(1);
        }
    }

    /** Runs all checks and returns the number of failures. */
    public static int run() {
        int fail = 0;
        int checks = 0;
        for (int axis = 0; axis < 3; axis++) {
            for (int rpm = SpinTint.SPEED_MIN; rpm <= SpinTint.SPEED_MAX; rpm++) {
                for (int p = 0; p <= 15; p += 5) {
                    int q = 15 - p;
                    int argb = SpinTint.encode(axis, rpm, p, q);
                    SpinTint.Tint t = SpinTint.decode(argb);
                    checks++;
                    if (t == null || t.axis() != axis || t.rpm() != rpm || t.halfP() != p || t.halfQ() != q) {
                        fail++;
                        System.out.println("FAIL roundtrip axis=" + axis + " rpm=" + rpm + " p=" + p + " q=" + q);
                    }
                }
            }
        }
        // Vanilla-looking tints are not markers.
        int[] vanilla = {0xFFFFFFFF, 0xFF8B4513, 0xFFE5A0C0, 0x00E5A000, 0xFFE5A000, 0xFFA5A5A5};
        for (int v : vanilla) {
            checks++;
            if (SpinTint.decode(v) != null) {
                fail++;
                System.out.println("FAIL vanilla decoded as marker: " + Integer.toHexString(v));
            }
        }
        // Axis 3 is invalid.
        checks++;
        if (SpinTint.decode((0xE5 << 24) | (0xA0 << 16) | (3 << 2) << 8) != null) {
            fail++;
            System.out.println("FAIL axis 3 accepted");
        }
        // Quantization: integers exact, fractions round with error <= 0.5.
        checks++;
        SpinTint.Quantized exact = SpinTint.quantize(-256.0);
        if (exact.rpm() != -256 || exact.error() != 0.0) {
            fail++;
            System.out.println("FAIL quantize -256");
        }
        checks++;
        SpinTint.Quantized frac = SpinTint.quantize(32.4);
        if (frac.rpm() != 32 || Math.abs(frac.error() - 0.4) > 1e-9) {
            fail++;
            System.out.println("FAIL quantize 32.4");
        }
        checks++;
        if (SpinTint.quantize(300.0).rpm() != 300 || SpinTint.quantize(900.0).rpm() != SpinTint.SPEED_MAX) {
            fail++;
            System.out.println("FAIL quantize clamp");
        }
        // Out-of-range encode is rejected.
        checks++;
        try {
            SpinTint.encode(0, 512, 0, 0);
            fail++;
            System.out.println("FAIL encode accepted rpm 512");
        } catch (IllegalArgumentException expected) {
            // ok
        }
        System.out.println("SpinTintSelftest checks: " + checks);
        return fail;
    }
}
