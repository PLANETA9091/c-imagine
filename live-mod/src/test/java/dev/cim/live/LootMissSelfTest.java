package dev.cim.live;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** A missing loot table warns once per key; the fallback never fires on a loaded table. */
final class LootMissSelfTest {

    @BeforeEach
    void fresh() {
        LootMiss.resetForTest();
    }

    @Test
    void missWarnsOncePerKey() {
        assertTrue(LootMiss.firstMiss("biomesoplenty:blocks/fir_log"));
        assertFalse(LootMiss.firstMiss("biomesoplenty:blocks/fir_log"), "second miss of the same key is silent");
        assertTrue(LootMiss.firstMiss("create:blocks/andesite_casing"), "another key warns on its own");
    }

    @Test
    void messageNamesTheKeyAndTheGap() {
        String m = LootMiss.message("biomesoplenty:blocks/fir_log");
        assertTrue(m.contains("biomesoplenty:blocks/fir_log") && m.contains("MISSING"));
    }

    @Test
    void loadedTableNeverFallsBack() {
        assertFalse(BreakFallback.fallback(true, BreakFallback.modded("biomesoplenty"), 0));
    }
}
