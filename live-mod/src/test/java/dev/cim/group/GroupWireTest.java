package dev.cim.group;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The group wire format: exact line shapes and the cell key round trip. */
final class GroupWireTest {

    private static GroupWire.Pose pose(double px) {
        return new GroupWire.Pose("overworld", px, 64.5, -3.25, 0, 0.5, 0, 0.8660254037844387,
                1.5, 0, -2, 1, 1, 1);
    }

    @Test
    void poseLineHasFixedFieldOrder() {
        String line = GroupWire.poseLine("id-1", "sable", pose(10.0), false);
        String[] f = line.split("\t", -1);
        assertEquals(18, f.length, "18 tab-separated fields");
        assertEquals("group", f[0]);
        assertEquals("id-1", f[1]);
        assertEquals("sable", f[2]);
        assertEquals("overworld", f[3]);
        assertEquals("10.0", f[4]);
        assertEquals("64.5", f[5]);
        assertEquals("-3.25", f[6]);
        assertEquals("0.0", f[7]);
        assertEquals("0.5", f[8]);
        assertEquals("1.5", f[11]);
        assertEquals("-2.0", f[13]);
        assertEquals("1.0", f[14]);
        assertEquals("0", f[17], "not removed");
    }

    @Test
    void removedPoseLineSetsTheFlag() {
        String[] f = GroupWire.poseLine("id-1", "sable", pose(0), true).split("\t", -1);
        assertEquals("1", f[17]);
    }

    @Test
    void cellLineShape() {
        assertEquals("groupblock\tid-1\t-4\t70\t12\tminecraft:oak_stairs[facing=north]",
                GroupWire.cellLine("id-1", -4, 70, 12, "minecraft:oak_stairs[facing=north]"));
        assertTrue(GroupWire.CELL_PREFIX.startsWith("groupblock"));
        assertFalse(GroupWire.cellLine("a", 0, 0, 0, "x").startsWith(GroupWire.POSE_PREFIX),
                "a cell line does not match the pose prefix");
    }

    @Test
    void cellKeyRoundTripsNegativeAndLargeCoordinates() {
        int[][] samples = {{0, 0, 0}, {-1, -1, -1}, {1, 2, 3}, {-500000, 2047, -2000}, {1000000, -1000000, 42}};
        for (int[] c : samples) {
            long k = GroupWire.cellKey(c[0], c[1], c[2]);
            assertEquals(c[0], GroupWire.cellX(k));
            assertEquals(c[1], GroupWire.cellY(k));
            assertEquals(c[2], GroupWire.cellZ(k));
        }
    }

    @Test
    void samePoseUsesTheEpsilon() {
        GroupWire.Pose a = pose(10.0);
        GroupWire.Pose b = pose(10.0 + 1e-12);
        GroupWire.Pose c = pose(10.5);
        assertTrue(a.same(b, 1e-9));
        assertFalse(a.same(c, 1e-9));
        GroupWire.Pose other = new GroupWire.Pose("the_nether", 10.0, 64.5, -3.25, 0, 0.5, 0, 0.8660254037844387,
                1.5, 0, -2, 1, 1, 1);
        assertFalse(a.same(other, 1e-9), "a different dimension is a different pose");
    }
}
