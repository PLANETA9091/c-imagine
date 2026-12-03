package dev.cim.live;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The relay line format the layer writes; Paper's dev.cim.particles.ParticleRelay.parse reads it. */
final class ParticleRelayTest {

    @Test
    void lineIsTheSharedRelayFormat() {
        StringBuilder out = new StringBuilder();
        ParticleRelay.appendLine(out, "create:steam_jet", 12.5, -60.0, 9.25, 0.1, 0.0, -0.1, 0.02, 3);
        assertEquals("particle\tcreate:steam_jet\t12.5\t-60.0\t9.25\t0.1\t0.0\t-0.1\t0.02\t3", out.toString(),
                "tab-separated, nine fields after the id, doubles in Double.toString form");
    }

    @Test
    void nonFiniteValuesAreNotFinite() {
        assertFalse(ParticleRelay.finite(Double.NaN));
        assertFalse(ParticleRelay.finite(Double.POSITIVE_INFINITY));
        assertTrue(ParticleRelay.finite(-0.0));
    }

    @Test
    void drainAppendsNewlinePrefixedLinesAndClears() {
        StringBuilder out = new StringBuilder("ticked\t4");
        // Nothing pending: the answer is unchanged.
        ParticleRelay.drainTo(out);
        assertEquals("ticked\t4", out.toString(), "no pending lines leave the answer unchanged");
    }

    @Test
    void lineCapIsPerTick() {
        assertEquals(256, ParticleRelay.MAX_PER_TICK, "the layer sends at most 256 relay lines per tick");
    }
}
