package dev.cim.f2v;

// THE PLUGIN-BOUNDARY BRIDGE — the only writer of the lab <-> engine
// boundary. The live lane rides the LAB's jar; the engine's bridge surfaces
// stayed in c-neopaper's thin plugin (dev.cim.paper.*). The surfaces the
// thin HEAD plugin still carries (EnchantGate.layerJson/enchantsOf —
// measured at 74c3da0) are invoked REFLECTIVELY, so the lab jar compiles
// standalone (the e80 buttons job builds it without the engine) and the
// behavior is the ENGINE's own — no copy, no fork, nothing faked. The
// surfaces the refactor deleted (CimPlugin.commandItems/usesBlockDisplay)
// are answered with the old lane's own MEASURED packless values — the
// flight receipt in their javadoc. The enchant surface throws when the
// engine is absent — fail loudly, never silently fake (the path is
// unreachable by construction: without the engine plugin there is no
// module, no cim.live property, no live bridge, and the enchant path only
// runs under a live bridge).

public final class PaperBridge {

    private PaperBridge() {
    }

    /** The engine plugin, or null when it is not installed. */
    private static org.bukkit.plugin.Plugin engine() {
        return org.bukkit.Bukkit.getPluginManager().getPlugin("c-imagine");
    }

    /**
     * THE MEASURED HEAD REALITY (the 15-e81 flight 51552107491's own red,
     * named and fixed, never faked): the old carrier()'s
     * `plugin instanceof CimPlugin cim -> cim.commandItems()` branch rode a
     * surface the owner's refactor 43ca41b DELETED — the thin HEAD plugin
     * (c-neopaper 74c3da0 measured) carries neither CimPlugin.commandItems
     * nor CimPlugin.usesBlockDisplay; the whole command-items concept died
     * with the pack/HUD world. The old lane's own packless CI flights
     * measured what this branch answered there: an EMPTY map (no pack ->
     * loadCommandItems never ran -> Map.of()), and the flight rode
     * LiveBridge.toPaper's stand-in path. This bridge answers exactly that
     * measured value. If the owner ever reintroduces command items, the
     * lane rides them again across this boundary — the method is the seam.
     */
    // The gallery now owns the served pack ledger. Packless tests still see the empty map.
    public static java.util.Map<String, String> commandItems(org.bukkit.plugin.Plugin self) {
        return self instanceof GalleryPlugin gallery ? gallery.commandItems() : java.util.Map.of();
    }

    /**
     * THE SAME MEASURED HEAD REALITY as {@link #commandItems}: the old
     * `cim.usesBlockDisplay(moddedId)` read the pack's block-display set
     * (loaded from the pack's door projections) — packless, the set was
     * empty and the old lane measured FALSE on every id. This bridge
     * answers exactly that measured value.
     */
    public static boolean usesBlockDisplay(org.bukkit.plugin.Plugin self, String id) {
        return self instanceof GalleryPlugin gallery && gallery.usesBlockDisplay(id);
    }

    /**
     * dev.cim.paper.EnchantGate.layerJson(String, Map<String,Integer>)
     * across the boundary — the engine's own pure translation. Throws when
     * the engine is absent: the old lane always had the surface (same
     * plugin); a missing engine here is a broken install, never a case for
     * a silent fake.
     */
    public static String layerJson(String json, java.util.Map<String, Integer> levels) {
        org.bukkit.plugin.Plugin p = engine();
        if (p == null) {
            throw new IllegalStateException(
                    "the engine plugin (c-imagine) is not installed: the live lane cannot run its enchant surface");
        }
        try {
            return (String) Class.forName("dev.cim.paper.EnchantGate", true, p.getClass().getClassLoader())
                    .getMethod("layerJson", String.class, java.util.Map.class).invoke(null, json, levels);
        } catch (Exception e) {
            throw new IllegalStateException("engine bridge surface drift: EnchantGate.layerJson", e);
        }
    }

    /**
     * dev.cim.paper.EnchantGate.enchantsOf(ItemStack) across the boundary —
     * the same loud-absence law as {@link #layerJson}.
     */
    @SuppressWarnings("unchecked")
    public static java.util.Map<org.bukkit.enchantments.Enchantment, Integer> enchantsOf(
            org.bukkit.inventory.ItemStack stack) {
        org.bukkit.plugin.Plugin p = engine();
        if (p == null) {
            throw new IllegalStateException(
                    "the engine plugin (c-imagine) is not installed: the live lane cannot run its enchant surface");
        }
        try {
            return (java.util.Map<org.bukkit.enchantments.Enchantment, Integer>) Class
                    .forName("dev.cim.paper.EnchantGate", true, p.getClass().getClassLoader())
                    .getMethod("enchantsOf", org.bukkit.inventory.ItemStack.class).invoke(null, stack);
        } catch (Exception e) {
            throw new IllegalStateException("engine bridge surface drift: EnchantGate.enchantsOf", e);
        }
    }
    // ---- 15-e85 THE WORLDGEN SURFACES (D12/D13) — the same boundary law as
    // above: the engine's own counters, invoked reflectively, loud when absent.

    /**
     * dev.cim.worldgen.ModWorldgen.awaitReady(long) across the boundary —
     * measured alive at engine HEAD (a148f81:177). False when the layer's
     * worldgen plan never answered (the old probe's "no worldgen plan" path).
     */
    public static boolean worldgenAwaitReady(long ms) {
        org.bukkit.plugin.Plugin p = engine();
        if (p == null) {
            throw new IllegalStateException(
                    "the engine plugin (c-imagine) is not installed: the lane cannot read the worldgen plan");
        }
        try {
            return (Boolean) Class
                    .forName("dev.cim.worldgen.ModWorldgen", true, p.getClass().getClassLoader())
                    .getMethod("awaitReady", long.class).invoke(null, ms);
        } catch (Exception e) {
            throw new IllegalStateException("engine bridge surface drift: ModWorldgen.awaitReady", e);
        }
    }

    /** dev.cim.worldgen.ModWorldgen.awaitBackfill(long) across the boundary (HEAD a148f81:194). */
    public static boolean worldgenAwaitBackfill(long ms) {
        org.bukkit.plugin.Plugin p = engine();
        if (p == null) {
            throw new IllegalStateException(
                    "the engine plugin (c-imagine) is not installed: the lane cannot await the backfill");
        }
        try {
            return (Boolean) Class
                    .forName("dev.cim.worldgen.ModWorldgen", true, p.getClass().getClassLoader())
                    .getMethod("awaitBackfill", long.class).invoke(null, ms);
        } catch (Exception e) {
            throw new IllegalStateException("engine bridge surface drift: ModWorldgen.awaitBackfill", e);
        }
    }

    /** dev.cim.worldgen.ModWorldgen.stats() across the boundary (HEAD a148f81:818) — the backfill's own counters. */
    public static String worldgenStats() {
        org.bukkit.plugin.Plugin p = engine();
        if (p == null) {
            throw new IllegalStateException(
                    "the engine plugin (c-imagine) is not installed: the lane cannot read the worldgen stats");
        }
        try {
            return (String) Class
                    .forName("dev.cim.worldgen.ModWorldgen", true, p.getClass().getClassLoader())
                    .getMethod("stats").invoke(null);
        } catch (Exception e) {
            throw new IllegalStateException("engine bridge surface drift: ModWorldgen.stats", e);
        }
    }

    /** The old probe's plan check: the engine's awaitReady(0) (ready now, no wait). */
    public static boolean worldgenPlanReady() {
        return worldgenAwaitReady(0L);
    }

    /**
     * dev.cim.worldgen.ModWorldgen.setCarrierStates(Map&lt;String,String&gt;) across the
     * boundary (the engine's 300ba75, 15-e86): hands the populator the carrier-state table
     * (modded id -> the note-block/mushroom state text its ledger row names). The rows are
     * the LAB's own (the F2V ledger lives here since the repo split); the display-family
     * rows stay out (a populator cannot spawn entities — they ride
     * {@link #worldgenSetDisplayIds} below, the restored recordDisplay route, 15-e87).
     * Loud when the engine is absent: the worldgen carrier translation is
     * the engine's own behavior, never a silent fake.
     */
    public static void worldgenSetCarrierStates(java.util.Map<String, String> byModdedId) {
        org.bukkit.plugin.Plugin p = engine();
        if (p == null) {
            throw new IllegalStateException(
                    "the engine plugin (c-imagine) is not installed: the lane cannot inject the worldgen carrier states");
        }
        try {
            Class.forName("dev.cim.worldgen.ModWorldgen", true, p.getClass().getClassLoader())
                    .getMethod("setCarrierStates", java.util.Map.class).invoke(null, byModdedId);
        } catch (Exception e) {
            throw new IllegalStateException("engine bridge surface drift: ModWorldgen.setCarrierStates", e);
        }
    }

    /**
     * dev.cim.worldgen.ModWorldgen.setDisplayIds(Collection&lt;String&gt;) across the
     * boundary (15-e87): hands the populator the display-family id set (modded ids whose
     * ledger row renders as a barrier + ItemDisplay). The rows are the LAB's own (the F2V
     * ledger lives here since the repo split); a populator cannot spawn entities, so the
     * populator records the positions for their chunk's load (the old recordDisplay route,
     * restored in the engine at 663a1cf). Loud when the engine is absent: the display
     * route is the engine's own behavior, never a silent fake.
     */
    public static void worldgenSetDisplayIds(java.util.Collection<String> ids) {
        org.bukkit.plugin.Plugin p = engine();
        if (p == null) {
            throw new IllegalStateException(
                    "the engine plugin (c-imagine) is not installed: the lane cannot inject the display ids");
        }
        try {
            Class.forName("dev.cim.worldgen.ModWorldgen", true, p.getClass().getClassLoader())
                    .getMethod("setDisplayIds", java.util.Collection.class).invoke(null, ids);
        } catch (Exception e) {
            throw new IllegalStateException("engine bridge surface drift: ModWorldgen.setDisplayIds", e);
        }
    }

    /**
     * dev.cim.worldgen.ModWorldgen.flushDisplays(Chunk) across the boundary (15-e87): the
     * chunk-load route writes the recorded display-family positions into the chunk's PDC
     * ({@code cim:disp_x_y_z = <mod id>}) before DisplayCarriers adopts them. Returns the
     * written count. Loud when the engine is absent.
     */
    public static int worldgenFlushDisplays(org.bukkit.Chunk chunk) {
        org.bukkit.plugin.Plugin p = engine();
        if (p == null) {
            throw new IllegalStateException(
                    "the engine plugin (c-imagine) is not installed: the lane cannot flush the display queue");
        }
        try {
            return (Integer) Class
                    .forName("dev.cim.worldgen.ModWorldgen", true, p.getClass().getClassLoader())
                    .getMethod("flushDisplays", org.bukkit.Chunk.class).invoke(null, chunk);
        } catch (Exception e) {
            throw new IllegalStateException("engine bridge surface drift: ModWorldgen.flushDisplays", e);
        }
    }
}
