package dev.cim.live;

/**
 * LAST RESORT, not the loot path. The pure decision of a layer break's fallback drop, kept free of
 * Minecraft types so the selftest runs without the game on the classpath. It fires only when the
 * block's loot table is missing from the layer's registries and the break spilled nothing; a loaded
 * table is always the truth. A fired fallback means a registry gap, which LootMiss reports loudly.
 */
final class BreakFallback {

    private BreakFallback() {
    }

    /** A block of a mod's namespace (its item is the mod's, not vanilla's). */
    static boolean modded(String namespace) {
        return namespace != null && !namespace.isEmpty() && !"minecraft".equals(namespace);
    }

    /**
     * The fallback drop: a modded block whose table is not loaded, and whose break spilled nothing,
     * drops its own item. A loaded table is the truth, even when it yields nothing.
     */
    static boolean fallback(boolean tableFound, boolean modded, int spilled) {
        return !tableFound && modded && spilled == 0;
    }

    /**
     * The stacks ONE break spilled: the spill list's size after the break minus its size before it. The list keeps
     * entries from earlier that were never taken, so its raw size would suppress this break's fallback.
     */
    static int spilledBy(int before, int after) {
        return Math.max(0, after - before);
    }
}
