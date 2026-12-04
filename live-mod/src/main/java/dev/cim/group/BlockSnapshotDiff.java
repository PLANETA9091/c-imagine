package dev.cim.group;

import java.util.Map;

/**
 * Diff of two block snapshots of one group (keys from {@link GroupWire#cellKey}, values are state strings).
 * Emits the cells that appeared or changed with their new state, and the cells that vanished as air. Equal
 * cells are not emitted.
 */
public final class BlockSnapshotDiff {

    /** Receives one changed cell. */
    public interface Sink {
        void cell(int x, int y, int z, String state);
    }

    private BlockSnapshotDiff() {
    }

    /** Emits the difference from {@code prev} to {@code cur}; returns how many cells were emitted. */
    public static int diff(Map<Long, String> prev, Map<Long, String> cur, Sink sink) {
        int n = 0;
        for (Map.Entry<Long, String> e : cur.entrySet()) {
            String before = prev.get(e.getKey());
            if (!e.getValue().equals(before)) {
                long k = e.getKey();
                sink.cell(GroupWire.cellX(k), GroupWire.cellY(k), GroupWire.cellZ(k), e.getValue());
                n++;
            }
        }
        for (Long k : prev.keySet()) {
            if (!cur.containsKey(k)) {
                sink.cell(GroupWire.cellX(k), GroupWire.cellY(k), GroupWire.cellZ(k), GroupWire.AIR);
                n++;
            }
        }
        return n;
    }
}
