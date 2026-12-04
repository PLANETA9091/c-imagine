package dev.cim.group;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.server.MinecraftServer;
import org.junit.jupiter.api.Test;

/**
 * The engine's per-tick lines for one source: a pose on new groups and on moves, cells on new groups and on scan
 * ticks, and a removed pose when a group stops being reported. The source is a fake; no server is started.
 */
final class MovingGroupsTest {

    /** A fake source whose groups the test sets per tick. */
    private static final class Fake implements MovingGroupSource {
        private static final java.util.concurrent.atomic.AtomicInteger SEQ = new java.util.concurrent.atomic.AtomicInteger();
        /** Unique per instance: the engine keeps state per kind, so tests must not share one. */
        private final String kind = "k" + SEQ.incrementAndGet();
        final Map<String, MovingGroupSource.Group> live = new HashMap<>();

        @Override
        public String kind() {
            return kind;
        }

        @Override
        public void groups(MinecraftServer server, Consumer<MovingGroupSource.Group> sink) {
            for (MovingGroupSource.Group g : live.values()) {
                sink.accept(g);
            }
        }
    }

    private static GroupWire.Pose pose(double px) {
        return new GroupWire.Pose("overworld", px, 64, 0, 0, 0, 0, 1, 0, 0, 0, 1, 1, 1);
    }

    /** A group whose cells are the given map (the supplier returns it on scan ticks). */
    private static MovingGroupSource.Group group(String id, GroupWire.Pose p, Map<Long, String> cells) {
        return new MovingGroupSource.Group(id, p, () -> cells);
    }

    private static Map<Long, String> cells(Object... kv) {
        Map<Long, String> m = new HashMap<>();
        for (int i = 0; i < kv.length; i += 4) {
            m.put(GroupWire.cellKey((Integer) kv[i], (Integer) kv[i + 1], (Integer) kv[i + 2]), (String) kv[i + 3]);
        }
        return m;
    }

    private static List<String> run(MovingGroupSource source, long tick) {
        StringBuilder out = new StringBuilder();
        MovingGroups.appendSource(out, source, null, tick);
        List<String> lines = new ArrayList<>();
        for (String s : out.toString().split("\n")) {
            if (!s.isEmpty()) {
                lines.add(s);
            }
        }
        return lines;
    }

    private static long count(List<String> lines, String prefix) {
        return lines.stream().filter(s -> s.startsWith(prefix)).count();
    }

    @Test
    void newGroupSendsPoseAndAllCells() {
        Fake f = new Fake();
        f.live.put("g-new", group("g-new", pose(1), cells(0, 0, 0, "minecraft:stone", 1, 0, 0, "minecraft:dirt")));
        List<String> lines = run(f, 100);
        assertEquals(1, count(lines, GroupWire.POSE_PREFIX), "one pose line for a new group");
        assertEquals(2, count(lines, GroupWire.CELL_PREFIX), "every cell of a new group");
        assertTrue(lines.get(0).startsWith(GroupWire.POSE_PREFIX), "the pose comes before the cells");
    }

    @Test
    void unchangedTickSendsNothing() {
        Fake f = new Fake();
        f.live.put("g-still", group("g-still", pose(2), cells(0, 0, 0, "minecraft:stone")));
        run(f, 200);
        List<String> lines = run(f, 201);
        assertTrue(lines.isEmpty(), "no pose change and no scan due: no lines");
    }

    @Test
    void movingGroupSendsOnlyThePose() {
        Fake f = new Fake();
        f.live.put("g-move", group("g-move", pose(3), cells(0, 0, 0, "minecraft:stone")));
        run(f, 300);
        f.live.put("g-move", group("g-move", pose(3.5), cells(0, 0, 0, "minecraft:stone")));
        List<String> lines = run(f, 301);
        assertEquals(1, lines.size(), "a move between scans is one pose line");
        assertTrue(lines.get(0).startsWith(GroupWire.POSE_PREFIX));
    }

    @Test
    void scanTickSendsOnlyTheChangedCells() {
        Fake f = new Fake();
        f.live.put("g-scan", group("g-scan", pose(4), cells(0, 0, 0, "minecraft:stone", 1, 1, 1, "minecraft:glass")));
        run(f, 400);
        // the next scan (tick 410, SCAN_EVERY = 10): one cell changed, one vanished, one added
        f.live.put("g-scan", group("g-scan", pose(4), cells(0, 0, 0, "minecraft:cobblestone", 5, 5, 5, "minecraft:oak_log")));
        List<String> lines = run(f, 410);
        assertEquals(0, count(lines, GroupWire.POSE_PREFIX), "pose did not move");
        assertEquals(3, count(lines, GroupWire.CELL_PREFIX), "changed, vanished and added cells");
        assertTrue(lines.contains("groupblock\tg-scan\t1\t1\t1\tminecraft:air"), "the vanished cell is air");
        assertTrue(lines.contains("groupblock\tg-scan\t0\t0\t0\tminecraft:cobblestone"), "the changed cell");
    }

    @Test
    void goneGroupGetsARemovedPoseAndIsForgotten() {
        Fake f = new Fake();
        f.live.put("g-gone", group("g-gone", pose(5), cells(0, 0, 0, "minecraft:stone")));
        run(f, 500);
        f.live.remove("g-gone");
        List<String> lines = run(f, 501);
        assertEquals(1, lines.size());
        assertTrue(lines.get(0).endsWith("\t1"), "removed flag set");
        assertTrue(lines.get(0).startsWith("group\tg-gone\t" + f.kind() + "\t"));
        assertTrue(run(f, 502).isEmpty(), "a removed group is not sent again");
    }

    @Test
    void sourceWithoutGroupsSendsNothing() {
        assertFalse(run(new Fake(), 600).iterator().hasNext());
    }
}
