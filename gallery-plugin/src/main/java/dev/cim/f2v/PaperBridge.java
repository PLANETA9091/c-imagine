package dev.cim.f2v;

// 15-e81 THE PLUGIN-BOUNDARY BRIDGE — the only writer of the lab <-> engine
// boundary. The live lane rides the LAB's jar; the engine's bridge surfaces
// stayed in c-neopaper's thin plugin (dev.cim.paper.*). Every call resolves
// the engine plugin ("c-imagine") through Bukkit and invokes the surface
// REFLECTIVELY, so the lab jar compiles standalone (the e80 buttons job
// builds it without the engine checkout) and the behavior is the ENGINE's
// own — no copy, no fork, nothing faked. A surface the old lane could only
// reach behind a live `plugin instanceof CimPlugin` answers the old
// instanceof-false value when the engine is absent (empty/false). The
// enchant surface is the exception: the old lane always had it (same
// plugin), so with the engine absent the bridge throws — fail loudly, never
// silently fake (the path is unreachable by construction: without the
// engine plugin there is no module, no cim.live property, no live bridge,
// and the enchant path only runs under a live bridge).

public final class PaperBridge {

    private PaperBridge() {
    }

    /** The engine plugin, or null when it is not installed. */
    private static org.bukkit.plugin.Plugin engine() {
        return org.bukkit.Bukkit.getPluginManager().getPlugin("c-imagine");
    }

    /**
     * dev.cim.paper.CimPlugin.commandItems() across the boundary: the mod
     * item id -> carrier host map. Empty without the engine — the same
     * answer the old `plugin instanceof CimPlugin` false path produced.
     */
    @SuppressWarnings("unchecked")
    public static java.util.Map<String, String> commandItems(org.bukkit.plugin.Plugin self) {
        org.bukkit.plugin.Plugin p = engine();
        if (p == null || p == self) {
            return java.util.Map.of();
        }
        try {
            Object m = Class.forName("dev.cim.paper.CimPlugin", true, p.getClass().getClassLoader())
                    .getMethod("commandItems").invoke(p);
            return (java.util.Map<String, String>) m;
        } catch (Exception e) {
            throw new IllegalStateException("engine bridge surface drift: CimPlugin.commandItems", e);
        }
    }

    /**
     * dev.cim.paper.CimPlugin.usesBlockDisplay(String) across the boundary.
     * False without the engine — the same answer the old instanceof-false
     * path produced.
     */
    public static boolean usesBlockDisplay(org.bukkit.plugin.Plugin self, String id) {
        org.bukkit.plugin.Plugin p = engine();
        if (p == null || p == self) {
            return false;
        }
        try {
            return (Boolean) Class.forName("dev.cim.paper.CimPlugin", true, p.getClass().getClassLoader())
                    .getMethod("usesBlockDisplay", String.class).invoke(p, id);
        } catch (Exception e) {
            throw new IllegalStateException("engine bridge surface drift: CimPlugin.usesBlockDisplay", e);
        }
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
}
