package dev.cim.hud;

/**
 * The slot order of the layer's player inventory against Paper's. The layer keeps the selected hotbar slot at
 * index 0 when it is written with {@code heldFirst}; the swap of 0 and the selected slot is its own inverse, so
 * the same function maps a layer slot back to Paper's. Stateless, no Bukkit or layer dependency.
 */
public final class HeldSlotMap {

    private HeldSlotMap() {
    }

    /** The swap of slot 0 and the selected slot {@code held}. Applying it twice is the identity. */
    public static int swap(int i, int held) {
        return i == 0 ? held : i == held ? 0 : i;
    }

    /** The layer's index for Paper's slot {@code i}, when the layer is written {@code heldFirst} or in Paper's order. */
    public static int toLayer(int i, int held, boolean heldFirst) {
        return heldFirst ? swap(i, held) : i;
    }

    /** Paper's index for the layer's slot {@code i} when it is read back (the held swap undone). */
    public static int toPaper(int i, int held) {
        return swap(i, held);
    }

    /** {@code HeldSlotMap --selftest}: exits non-zero on the first failed check. */
    public static void main(String[] args) {
        int checks = 0;
        for (int held = 0; held < 9; held++) {
            for (int i = 0; i < 36; i++) {
                check(swap(swap(i, held), held) == i, "involution i=" + i + " held=" + held);
                check(toLayer(i, held, false) == i, "unswapped i=" + i + " held=" + held);
                check(toLayer(i, held, true) == swap(i, held), "heldFirst i=" + i + " held=" + held);
                check(toPaper(toLayer(i, held, true), held) == i, "round trip i=" + i + " held=" + held);
                checks += 4;
            }
            check(swap(0, held) == held && swap(held, held) == 0, "pair held=" + held);
            checks++;
        }
        check(swap(0, 0) == 0 && swap(5, 0) == 5, "held 0 is the identity");
        checks += 2;
        System.out.println("HeldSlotMap selftest: " + checks + " checks passed");
    }

    private static void check(boolean ok, String what) {
        if (!ok) {
            System.err.println("HeldSlotMap selftest FAILED: " + what);
            System.exit(1);
        }
    }
}
