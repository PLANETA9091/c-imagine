package dev.cim.hud;

/**
 * The decision for a Paper inventory click while a player has a live layer menu open. Pure, no Bukkit: the caller
 * passes the Bukkit click's name and the hotbar number, and gets the vanilla {@code ClickType} name and button the
 * layer's {@code AbstractContainerMenu.clicked} takes.
 */
public final class LayerClickRoute {

    /** What to do with a Paper click. */
    public enum Decision {
        /** Not a layer-owned click: Paper's own handling stands. */
        IGNORE,
        /** Cancel Paper's click and send the vanilla click to the layer's menu. */
        ROUTE,
        /** Cancel Paper's click and do nothing: a click with no layer equivalent here (logged by the caller). */
        DROP
    }

    /** A decided route: the decision and, for ROUTE, the vanilla ClickType name and button. */
    public record Route(Decision decision, String vanillaType, int button) {
        static final Route IGNORE = new Route(Decision.IGNORE, null, 0);
        static final Route DROP = new Route(Decision.DROP, null, 0);
    }

    private LayerClickRoute() {
    }

    /**
     * Ownership: only a live layer session, whose open window is the player's own window (the HUD draws the layer's
     * menu over it; a vanilla chest, crafting table or furnace has its own window type and is never routed).
     *
     * @param liveSession  the player has a live layer menu open
     * @param playerWindow the open Paper view's top inventory is the player's own window
     * @param rawSlot      the clicked raw slot, negative outside the window
     * @param slotCount    the number of slots of the captured screen
     * @param click        the Bukkit ClickType name (LEFT, SHIFT_LEFT, NUMBER_KEY, ...), or null
     * @param hotbar       the hotbar number for NUMBER_KEY (0-8), else -1
     */
    public static Route route(boolean liveSession, boolean playerWindow, int rawSlot, int slotCount, String click,
                              int hotbar) {
        if (!liveSession || !playerWindow) {
            return Route.IGNORE;
        }
        if (rawSlot < 0 || rawSlot >= slotCount || click == null) {
            return Route.DROP;
        }
        return switch (click) {
            case "LEFT" -> new Route(Decision.ROUTE, "PICKUP", 0);
            case "RIGHT" -> new Route(Decision.ROUTE, "PICKUP", 1);
            case "SHIFT_LEFT" -> new Route(Decision.ROUTE, "QUICK_MOVE", 0);
            case "SHIFT_RIGHT" -> new Route(Decision.ROUTE, "QUICK_MOVE", 1);
            case "NUMBER_KEY" -> hotbar >= 0 && hotbar <= 8 ? new Route(Decision.ROUTE, "SWAP", hotbar) : Route.DROP;
            case "DOUBLE_CLICK" -> new Route(Decision.ROUTE, "PICKUP_ALL", 0);
            case "MIDDLE" -> new Route(Decision.ROUTE, "CLONE", 2);
            case "DROP" -> new Route(Decision.ROUTE, "THROW", 0);
            case "CONTROL_DROP" -> new Route(Decision.ROUTE, "THROW", 1);
            case "SWAP_OFFHAND" -> new Route(Decision.ROUTE, "SWAP", 40);
            // Outside the window, the creative menu, the border clicks: no layer slot to send these to here.
            default -> Route.DROP;
        };
    }

    /** {@code LayerClickRoute --selftest}: exits non-zero on the first failed check. */
    public static void main(String[] args) {
        int checks = 0;
        // Every Bukkit ClickType name, on a player window with a live session and a valid slot.
        String[][] expect = {
            {"LEFT", "ROUTE", "PICKUP", "0"}, {"RIGHT", "ROUTE", "PICKUP", "1"},
            {"SHIFT_LEFT", "ROUTE", "QUICK_MOVE", "0"}, {"SHIFT_RIGHT", "ROUTE", "QUICK_MOVE", "1"},
            {"DOUBLE_CLICK", "ROUTE", "PICKUP_ALL", "0"}, {"MIDDLE", "ROUTE", "CLONE", "2"},
            {"DROP", "ROUTE", "THROW", "0"}, {"CONTROL_DROP", "ROUTE", "THROW", "1"},
            {"SWAP_OFFHAND", "ROUTE", "SWAP", "40"},
            {"WINDOW_BORDER_LEFT", "DROP", "null", "0"}, {"WINDOW_BORDER_RIGHT", "DROP", "null", "0"},
            {"CREATIVE", "DROP", "null", "0"},
        };
        for (String[] e : expect) {
            Route r = route(true, true, 3, 10, e[0], -1);
            check(r.decision().name().equals(e[1]), e[0] + " decision " + r.decision());
            check(e[2].equals("null") ? r.vanillaType() == null : e[2].equals(r.vanillaType()), e[0] + " type");
            check(r.button() == Integer.parseInt(e[3]), e[0] + " button " + r.button());
            checks += 3;
        }
        for (int h = 0; h < 9; h++) {
            Route r = route(true, true, 3, 10, "NUMBER_KEY", h);
            check(r.decision() == Decision.ROUTE && "SWAP".equals(r.vanillaType()) && r.button() == h, "hotbar " + h);
            checks++;
        }
        check(route(true, true, 3, 10, "NUMBER_KEY", 9).decision() == Decision.DROP, "hotbar 9 drops");
        checks++;
        // Ownership: no session, or a window that is not the player's own (a chest, a crafting table, a furnace).
        check(route(false, true, 3, 10, "LEFT", -1).decision() == Decision.IGNORE, "no session ignores");
        check(route(false, true, 3, 10, "SHIFT_LEFT", -1).decision() == Decision.IGNORE, "no session ignores shift");
        check(route(true, false, 3, 10, "LEFT", -1).decision() == Decision.IGNORE, "vanilla chest ignores");
        check(route(true, false, 3, 10, "NUMBER_KEY", 2).decision() == Decision.IGNORE, "vanilla number key ignores");
        check(route(false, false, -999, 0, "LEFT", -1).decision() == Decision.IGNORE, "nothing open ignores");
        checks += 5;
        // A slot the captured screen does not have.
        check(route(true, true, 10, 10, "LEFT", -1).decision() == Decision.DROP, "slot past the screen drops");
        check(route(true, true, -999, 10, "LEFT", -1).decision() == Decision.DROP, "outside the window drops");
        check(route(true, true, 9, 10, "LEFT", -1).decision() == Decision.ROUTE, "last slot routes");
        check(route(true, true, 0, 10, "LEFT", -1).decision() == Decision.ROUTE, "first slot routes");
        check(route(true, true, 3, 10, null, -1).decision() == Decision.DROP, "no click name drops");
        checks += 5;
        System.out.println("LayerClickRoute selftest: " + checks + " checks passed");
    }

    private static void check(boolean ok, String what) {
        if (!ok) {
            System.err.println("LayerClickRoute selftest FAILED: " + what);
            System.exit(1);
        }
    }
}
