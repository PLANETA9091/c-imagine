package dev.cim.hud;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Display entities by block position, per chunk (pure: no Paper types, so it is self-tested without a server).
 *
 * <p>Chunk key -> block position text ({@code x,y,z}) -> the displays' uuids. A chunk is indexed once (a scan on
 * first use or on load, {@link #clearChunk} then {@link #put}); after that spawns and removes keep it current.
 * A uuid can go stale (an entity removed outside the display family): callers verify each uuid against the world.
 */
final class DisplayIndex {
    private final Map<String, Map<String, Set<UUID>>> byChunk = new ConcurrentHashMap<>();

    /** True when the chunk has been indexed (even when it holds no displays). */
    boolean hasChunk(String chunk) {
        return byChunk.containsKey(chunk);
    }

    /** Marks a chunk as indexed with nothing in it yet (a chunk with no displays must not rescan forever). */
    void markChunk(String chunk) {
        byChunk.computeIfAbsent(chunk, k -> new ConcurrentHashMap<>());
    }

    void put(String chunk, String where, UUID uuid) {
        byChunk.computeIfAbsent(chunk, k -> new ConcurrentHashMap<>())
                .computeIfAbsent(where, k -> ConcurrentHashMap.newKeySet()).add(uuid);
    }

    /** The uuids indexed at {@code where} in {@code chunk} (a copy; empty when none). */
    List<UUID> get(String chunk, String where) {
        Map<String, Set<UUID>> at = byChunk.get(chunk);
        if (at == null) {
            return List.of();
        }
        Set<UUID> set = at.get(where);
        return set == null ? List.of() : new ArrayList<>(set);
    }

    /** Forgets one uuid in {@code chunk} (wherever it is indexed). */
    void drop(String chunk, UUID uuid) {
        Map<String, Set<UUID>> at = byChunk.get(chunk);
        if (at == null) {
            return;
        }
        for (Set<UUID> set : at.values()) {
            set.remove(uuid);
        }
    }

    /** Forgets a whole chunk: called when the chunk is rebuilt on load or unloads. */
    void clearChunk(String chunk) {
        byChunk.remove(chunk);
    }

    /** The indexed chunk keys (a copy; the live-brightness loop walks them). */
    java.util.Set<String> chunks() {
        return new java.util.HashSet<>(byChunk.keySet());
    }

    /** Every uuid indexed in {@code chunk} (a copy; empty when the chunk is unknown). */
    List<UUID> all(String chunk) {
        Map<String, Set<UUID>> at = byChunk.get(chunk);
        if (at == null) {
            return List.of();
        }
        List<UUID> out = new ArrayList<>();
        for (Set<UUID> set : at.values()) {
            out.addAll(set);
        }
        return out;
    }

    /** The number of uuids indexed in {@code chunk} (selftest and diagnostics). */
    int size(String chunk) {
        Map<String, Set<UUID>> at = byChunk.get(chunk);
        if (at == null) {
            return 0;
        }
        int n = 0;
        for (Set<UUID> set : at.values()) {
            n += set.size();
        }
        return n;
    }

    // ---------------------------------------------------------------- selftest

    public static void main(String[] args) {
        if (args.length == 1 && args[0].equals("--selftest")) {
            System.exit(selftest() ? 0 : 1);
        }
        System.err.println("usage: DisplayIndex --selftest");
        System.exit(2);
    }

    static boolean selftest() {
        List<String> fails = new ArrayList<>();
        DisplayIndex idx = new DisplayIndex();
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        check(fails, "unindexed chunk", !idx.hasChunk("w:0:0") && idx.get("w:0:0", "1,2,3").isEmpty());
        idx.clearChunk("w:0:0");
        idx.put("w:0:0", "1,2,3", a);
        idx.put("w:0:0", "1,2,3", b);
        idx.put("w:0:0", "4,5,6", a);
        check(fails, "two displays at one position", idx.get("w:0:0", "1,2,3").size() == 2);
        check(fails, "chunk is indexed after a put", idx.hasChunk("w:0:0") && idx.size("w:0:0") == 3);
        check(fails, "other chunk untouched", idx.get("w:1:0", "1,2,3").isEmpty() && !idx.hasChunk("w:1:0"));
        idx.drop("w:0:0", b);
        check(fails, "drop removes one uuid", idx.get("w:0:0", "1,2,3").equals(List.of(a)));
        idx.put("w:0:0", "1,2,3", a); // a set: a duplicate put adds nothing
        check(fails, "duplicate put is a no-op", idx.get("w:0:0", "1,2,3").size() == 1);
        // the live-brightness loop's enumeration accessors
        check(fails, "chunks() lists the indexed chunks", idx.chunks().equals(java.util.Set.of("w:0:0")));
        check(fails, "all() lists every uuid of a chunk", idx.all("w:0:0").size() == 2 && idx.all("w:0:0").contains(a));
        check(fails, "all() on an unknown chunk is empty", idx.all("w:9:9").isEmpty());
        idx.clearChunk("w:0:0");
        check(fails, "clearChunk forgets the chunk", !idx.hasChunk("w:0:0") && idx.size("w:0:0") == 0);
        check(fails, "clearChunk leaves chunks() too", !idx.chunks().contains("w:0:0"));
        System.out.println(fails.isEmpty() ? "DisplayIndex selftest ALL OK" : "DisplayIndex selftest FAILED: " + fails);
        return fails.isEmpty();
    }

    private static void check(List<String> fails, String what, boolean ok) {
        if (!ok) {
            fails.add(what);
        }
    }

}
