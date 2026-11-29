package dev.cim.live;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Loud misses for loot tables. A break whose table the layer's registries do not hold (the real
 * server's LOOT_TABLE lookup returns LootTable.EMPTY on a miss, silently) warns once per key, so a
 * missing mod table shows in the layer's log instead of as a quiet empty drop. MC-free for the selftest.
 */
final class LootMiss {

    private static final Set<String> WARNED = ConcurrentHashMap.newKeySet();

    private LootMiss() {
    }

    /** True the first time a key misses in this process; false after, so the log is not spammed. */
    static boolean firstMiss(String key) {
        return WARNED.add(key);
    }

    /** The warning text for a missing table. */
    static String message(String key) {
        return "[cimlive] loot table " + key + " is MISSING from the layer's registries: the break drops nothing"
                + " from its table (a mod's data pack is not loaded, or the key is wrong)";
    }

    /** Test hook: forget every key so a test sees a fresh first miss. */
    static void resetForTest() {
        WARNED.clear();
    }
}
