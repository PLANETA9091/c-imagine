package dev.cim.live;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** The kinetic reply lines (spin runtime): format only; the reflection path needs a live level. */
class KineticLinesTest {

    @Test
    void kineticLineCarriesPositionIdSpeedAndAxis() {
        assertEquals("kinetic\t4\t64\t-2\tcreate:shaft\t32.0\ty",
                KineticLines.kineticLine(4, 64, -2, "create:shaft", 32f, "y"));
    }

    @Test
    void negativeSpeedKeepsItsSign() {
        assertEquals("kinetic\t0\t1\t0\tcreate:shaft\t-256.0\tx",
                KineticLines.kineticLine(0, 1, 0, "create:shaft", -256f, "x"));
    }

    @Test
    void goneLineNamesThePosition() {
        assertEquals("kinetic-gone\t4\t64\t-2", KineticLines.goneLine(4, 64, -2));
    }
}
