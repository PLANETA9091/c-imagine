package dev.cim.hud;

/**
 * The decision for a Paper inventory click while a player has a live layer menu open: the layer owns every click
 * of that session (its menu is the one the server applies), so Paper's own swap is always cancelled. Pure, no Bukkit.
 */
public final class LayerClickRoute {

    /** What to do with a Paper click. */
    public enum Decision {
        /** No live layer session: Paper's own handling stands. */
        IGNORE,
        /** Cancel Paper's click and send it to the layer as a PICKUP at the menu index. */
        ROUTE,
        /** Cancel Paper's click and do nothing: a slot the layer has none for, or a click type it does not model. */
        DROP
    }

    private LayerClickRoute() {
    }

    /**
     * @param liveSession the player has a live layer menu open (the ownership test)
     * @param rawSlot     the clicked raw slot, negative outside the window
     * @param slotCount   the number of slots of the captured screen
     * @param clickType   the Bukkit click type's name (LEFT, RIGHT, SHIFT_LEFT, ...)
     */
    public static Decision decide(boolean liveSession, int rawSlot, int slotCount, String clickType) {
        if (!liveSession) {
            return Decision.IGNORE;
        }
        if (rawSlot < 0 || rawSlot >= slotCount || pickupButton(clickType) < 0) {
            return Decision.DROP;
        }
        return Decision.ROUTE;
    }

    /** The layer button for a click type: 0 left, 1 right, -1 for one the layer's PICKUP does not model. */
    public static int pickupButton(String clickType) {
        if (clickType == null) {
            return -1;
        }
        return switch (clickType) {
            case "LEFT" -> 0;
            case "RIGHT" -> 1;
            default -> -1;
        };
    }

    /** {@code LayerClickRoute --selftest}: exits non-zero on the first failed check. */
    public static void main(String[] args) {
        int checks = 0;
        check(decide(false, 3, 10, "LEFT") == Decision.IGNORE, "no session ignores");
        check(decide(true, 3, 10, "LEFT") == Decision.ROUTE, "left routes");
        check(decide(true, 3, 10, "RIGHT") == Decision.ROUTE, "right routes");
        check(decide(true, 60, 61, "LEFT") == Decision.ROUTE, "last slot routes");
        check(decide(true, 61, 61, "LEFT") == Decision.DROP, "slot past the screen drops");
        check(decide(true, -999, 61, "LEFT") == Decision.DROP, "outside the window drops");
        check(decide(true, 3, 10, "SHIFT_LEFT") == Decision.DROP, "shift click drops");
        check(decide(true, 3, 10, null) == Decision.DROP, "no type drops");
        check(decide(false, -999, 0, "SHIFT_LEFT") == Decision.IGNORE, "no session ignores everything");
        checks += 9;
        check(pickupButton("LEFT") == 0 && pickupButton("RIGHT") == 1, "buttons");
        check(pickupButton("MIDDLE") < 0 && pickupButton("DROP") < 0, "unmodelled types");
        checks += 2;
        System.out.println("LayerClickRoute selftest: " + checks + " checks passed");
    }

    private static void check(boolean ok, String what) {
        if (!ok) {
            System.err.println("LayerClickRoute selftest FAILED: " + what);
            System.exit(1);
        }
    }
}
