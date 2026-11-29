package dev.cim.live;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The break fallback: a modded block with no loaded loot table drops its own item (Create, BOP, any mod). */
final class BreakLootSelfTest {

    @Test
    void biomesOPlentyFirLogDropsItselfWhenItsTableIsMissing() {
        assertTrue(BreakFallback.modded("biomesoplenty"));
        assertTrue(BreakFallback.fallback(false, BreakFallback.modded("biomesoplenty"), 0));
    }

    @Test
    void createAndesiteCasingDropsItselfWhenItsTableIsMissing() {
        assertTrue(BreakFallback.fallback(false, BreakFallback.modded("create"), 0));
    }

    @Test
    void loadedTableIsTheTruthEvenWhenItYieldsNothing() {
        assertFalse(BreakFallback.fallback(true, true, 0), "a loaded table that yields nothing stays nothing");
    }

    @Test
    void spilledDropsSuppressTheFallback() {
        assertFalse(BreakFallback.fallback(false, true, 1), "a break that spilled its drop needs no fallback");
    }

    @Test
    void aLeftoverSpillFromEarlierDoesNotSuppressThisBreaksFallback() {
        // the spill list held one untaken stack before the break; the break spilled nothing of its own
        int spilled = BreakFallback.spilledBy(1, 1);
        assertEquals(0, spilled);
        assertTrue(BreakFallback.fallback(false, BreakFallback.modded("biomesoplenty"), spilled));
    }

    @Test
    void thisBreaksOwnSpillCountsAgainstTheFallback() {
        int spilled = BreakFallback.spilledBy(1, 2);
        assertEquals(1, spilled);
        assertFalse(BreakFallback.fallback(false, BreakFallback.modded("biomesoplenty"), spilled));
    }

    @Test
    void anIntentionallyEmptyLoadedTableIsNotMissing() {
        // a table that loaded and yields no stacks is the truth: no fallback item for a loaded table
        assertFalse(BreakFallback.fallback(true, BreakFallback.modded("create"), 0));
    }

    @Test
    void vanillaBlocksNeverFallBack() {
        assertFalse(BreakFallback.modded("minecraft"));
        assertFalse(BreakFallback.fallback(false, BreakFallback.modded("minecraft"), 0));
    }
}
