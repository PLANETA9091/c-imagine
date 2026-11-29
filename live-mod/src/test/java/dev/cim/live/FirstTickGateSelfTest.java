package dev.cim.live;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The first tick of a block entity instance is handed out once; a replacement gets its own. */
final class FirstTickGateSelfTest {

    /** A stand-in for a block entity that sets itself up lazily on its first tick. */
    private static final class LazyBlockEntity {
        Object player;

        void tick() {
            if (player == null) {
                player = new Object();
            }
        }
    }

    @Test
    void firstTickIsClaimedOncePerInstance() {
        FirstTickGate gate = new FirstTickGate();
        LazyBlockEntity be = new LazyBlockEntity();
        assertTrue(gate.claim(be), "first claim runs the first tick");
        assertFalse(gate.claim(be), "second claim does not");
    }

    @Test
    void replacementInstanceGetsItsOwnFirstTick() {
        FirstTickGate gate = new FirstTickGate();
        LazyBlockEntity first = new LazyBlockEntity();
        assertTrue(gate.claim(first));
        LazyBlockEntity replaced = new LazyBlockEntity();
        assertTrue(gate.claim(replaced), "a new instance at the same position is ticked first too");
    }

    @Test
    void useAfterFirstTickFindsTheLazySetupDone() {
        FirstTickGate gate = new FirstTickGate();
        LazyBlockEntity be = new LazyBlockEntity();
        assertTrue(gate.claim(be));
        be.tick();
        assertTrue(be.player != null, "the first tick sets the player up before the interaction");
    }
}
