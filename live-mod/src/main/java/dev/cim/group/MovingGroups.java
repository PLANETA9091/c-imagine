package dev.cim.group;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The layer's engine for moving block groups, run once per Paper tick from {@code LiveProtocol.tick}. For each
 * group a source reports it writes, on the tick answer:
 *
 * <ul>
 *   <li>one {@code group} pose line when the group is new or its pose moved ({@link GroupWire#poseLine});</li>
 *   <li>one {@code groupblock} line per changed cell, on new groups and every {@link #SCAN_EVERY} ticks
 *       ({@link BlockSnapshotDiff});</li>
 *   <li>a removed pose line when a group stops being reported.</li>
 * </ul>
 *
 * <p>Sources are registered at mod setup ({@link #register()}): Sable's adapter only when its mod is loaded
 * and {@code -Dcim.sable.mirror} is not false. Runs on Paper's main thread, the layer's tick thread.
 */
public final class MovingGroups {

    private static final Logger LOG = LoggerFactory.getLogger("cimlive");
    /** Pose components closer than this are the same pose (no line). */
    static final double POSE_EPS = 1e-9;
    /** Ticks between block scans of a group (a new group is scanned at once). */
    static final int SCAN_EVERY = Integer.getInteger("cim.group.scanEvery", 10);

    private static final List<MovingGroupSource> SOURCES = new ArrayList<>();
    private static final Map<String, State> STATES = new HashMap<>();
    private static final Set<String> FAILED_ONCE = new HashSet<>();

    private MovingGroups() {
    }

    /** What was last sent for one group. */
    static final class State {
        final String kind;
        GroupWire.Pose pose;
        Map<Long, String> cells = Map.of();
        long lastScan = Long.MIN_VALUE / 2;

        State(String kind) {
            this.kind = kind;
        }
    }

    /** Registers the sources this layer has. Called once from the mod's common setup. */
    public static synchronized void register() {
        if (SableGroups.available()) {
            try {
                SOURCES.add(new SableGroups());
                LOG.info("[cimlive] moving groups: sable mirror on");
            } catch (ReflectiveOperationException | LinkageError e) {
                LOG.warn("[cimlive] moving groups: sable mirror off ({})", e.toString());
            }
        }
    }

    /** Whether any source is registered (the tick writes group lines only then). */
    public static boolean enabled() {
        return !SOURCES.isEmpty();
    }

    /** Adds the group lines of this tick to {@code out} (each line starts with a newline). */
    public static void appendTick(StringBuilder out, long tick) {
        if (SOURCES.isEmpty()) {
            return;
        }
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) {
            return;
        }
        for (MovingGroupSource source : SOURCES) {
            appendSource(out, source, server, tick);
        }
    }

    /** One source's lines for one tick (package-private for the engine test). */
    static void appendSource(StringBuilder out, MovingGroupSource source, MinecraftServer server, long tick) {
        String kind = source.kind();
        Set<String> seen = new HashSet<>();
        try {
            source.groups(server, group -> {
                seen.add(group.id());
                State st = STATES.get(group.id());
                boolean fresh = st == null;
                if (fresh) {
                    st = new State(kind);
                    STATES.put(group.id(), st);
                }
                if (fresh || !group.pose().same(st.pose, POSE_EPS)) {
                    out.append('\n').append(GroupWire.poseLine(group.id(), kind, group.pose(), false));
                    st.pose = group.pose();
                }
                if (fresh || tick - st.lastScan >= SCAN_EVERY) {
                    Map<Long, String> cur = group.cells().get();
                    String id = group.id();
                    BlockSnapshotDiff.diff(st.cells, cur, (x, y, z, state) ->
                            out.append('\n').append(GroupWire.cellLine(id, x, y, z, state)));
                    st.cells = cur;
                    st.lastScan = tick;
                }
            });
        } catch (RuntimeException | LinkageError e) {
            if (FAILED_ONCE.add(kind)) {
                LOG.error("[cimlive] moving groups ({}) failed; its groups hold this tick: {}", kind, e.toString(), e);
            }
            return;
        }
        Iterator<Map.Entry<String, State>> it = STATES.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, State> e = it.next();
            State st = e.getValue();
            if (kind.equals(st.kind) && !seen.contains(e.getKey())) {
                out.append('\n').append(GroupWire.poseLine(e.getKey(), kind, st.pose, true));
                it.remove();
            }
        }
    }
}
