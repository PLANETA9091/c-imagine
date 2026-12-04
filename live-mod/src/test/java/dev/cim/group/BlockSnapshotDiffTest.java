package dev.cim.group;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The snapshot diff: added, changed, removed (as air) and unchanged cells. */
final class BlockSnapshotDiffTest {

    private record Emitted(int x, int y, int z, String state) {
    }

    private static List<Emitted> diff(Map<Long, String> prev, Map<Long, String> cur, int[] count) {
        List<Emitted> out = new ArrayList<>();
        count[0] = BlockSnapshotDiff.diff(prev, cur, (x, y, z, s) -> out.add(new Emitted(x, y, z, s)));
        return out;
    }

    private static Map<Long, String> snap(Object... kv) {
        Map<Long, String> m = new HashMap<>();
        for (int i = 0; i < kv.length; i += 4) {
            m.put(GroupWire.cellKey((Integer) kv[i], (Integer) kv[i + 1], (Integer) kv[i + 2]), (String) kv[i + 3]);
        }
        return m;
    }

    @Test
    void newGroupEmitsEveryCell() {
        int[] n = new int[1];
        List<Emitted> out = diff(Map.of(), snap(0, 0, 0, "minecraft:stone", 1, 0, 0, "minecraft:dirt"), n);
        assertEquals(2, n[0]);
        assertEquals(2, out.size());
        assertTrue(out.contains(new Emitted(0, 0, 0, "minecraft:stone")));
        assertTrue(out.contains(new Emitted(1, 0, 0, "minecraft:dirt")));
    }

    @Test
    void unchangedCellsAreNotEmitted() {
        int[] n = new int[1];
        Map<Long, String> s = snap(0, 0, 0, "minecraft:stone", -5, 9, 2, "minecraft:glass");
        List<Emitted> out = diff(s, snap(0, 0, 0, "minecraft:stone", -5, 9, 2, "minecraft:glass"), n);
        assertEquals(0, n[0]);
        assertTrue(out.isEmpty());
    }

    @Test
    void changedStateIsEmittedWithTheNewState() {
        int[] n = new int[1];
        List<Emitted> out = diff(snap(3, 3, 3, "minecraft:stone"), snap(3, 3, 3, "minecraft:cobblestone"), n);
        assertEquals(List.of(new Emitted(3, 3, 3, "minecraft:cobblestone")), out);
    }

    @Test
    void vanishedCellIsEmittedAsAir() {
        int[] n = new int[1];
        List<Emitted> out = diff(snap(1, 2, 3, "minecraft:stone", 4, 5, 6, "minecraft:dirt"),
                snap(4, 5, 6, "minecraft:dirt"), n);
        assertEquals(List.of(new Emitted(1, 2, 3, GroupWire.AIR)), out);
        assertEquals(1, n[0]);
    }

    @Test
    void addChangeAndRemoveInOneDiff() {
        int[] n = new int[1];
        List<Emitted> out = diff(
                snap(0, 0, 0, "a", 1, 1, 1, "b", 2, 2, 2, "c"),
                snap(0, 0, 0, "a", 1, 1, 1, "B", 9, 9, 9, "z"), n);
        assertEquals(3, n[0]);
        assertTrue(out.contains(new Emitted(1, 1, 1, "B")));
        assertTrue(out.contains(new Emitted(9, 9, 9, "z")));
        assertTrue(out.contains(new Emitted(2, 2, 2, GroupWire.AIR)));
    }
}
