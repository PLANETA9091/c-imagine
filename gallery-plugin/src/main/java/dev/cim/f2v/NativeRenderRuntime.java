package dev.cim.f2v;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.map.MapView;

/**
 * Opt-in native renderer ingress for the actual live Paper plugin. Resource
 * programs are loaded once via the normal served pack; runtime traffic is
 * stable native map data only. The caller creates/owns visible map carriers;
 * collision entities and ordinary display carriers are deliberately untouched.
 * No raw player/world data is exposed to unready or wrong-dimension viewers.
 */
final class NativeRenderRuntime {
    private static final int MAX_PAGES = 4096;
    private static final int MAX_COHORT = 256;
    private final Logger log;
    private final NativeRenderPageSession pages;
    private final NativePackets nativePackets;
    private final UUID packId;
    private final Map<String, BoundPage> bound = new HashMap<>();
    private final Set<UUID> offered = new HashSet<>(), ready = new HashSet<>();

    private record BoundPage(World world, Object savedData, byte[] colors, Set<UUID> viewers) { }

    NativeRenderRuntime(String packSha1, Logger log) throws ReflectiveOperationException {
        this.log = log;
        pages = new NativeRenderPageSession(packSha1);
        nativePackets = new NativePackets();
        packId = UUID.nameUUIDFromBytes(("cim-native-renderer:" + packSha1).getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    private static void thread() {
        if (!Bukkit.isPrimaryThread()) throw new IllegalStateException("Native renderer page ingress requires main thread");
    }

    UUID packId() { return packId; }

    void offered(Player player) { thread(); offered.add(player.getUniqueId()); ready.remove(player.getUniqueId()); }

    void packStatus(Player player, UUID id, String status) {
        thread();
        if (!packId.equals(id)) return;
        UUID uuid = player.getUniqueId();
        if ("SUCCESSFULLY_LOADED".equals(status)) {
            if (offered.remove(uuid)) ready.add(uuid);
        } else if (!"ACCEPTED".equals(status) && !"DOWNLOADED".equals(status)) {
            removeViewer(uuid);
        }
    }

    void removeSubscriptions(UUID uuid) {
        thread();
        for (BoundPage p : bound.values()) p.viewers.remove(uuid);
    }

    void removeViewer(UUID uuid) {
        thread(); ready.remove(uuid); offered.remove(uuid);
        removeSubscriptions(uuid);
    }

    private Player viewer(String id) {
        Player p = Bukkit.getPlayer(UUID.fromString(id));
        if (p == null || !p.isOnline() || !ready.contains(p.getUniqueId())) {
            throw new IllegalStateException("Exact native renderer pack not acknowledged by viewer");
        }
        return p;
    }

    private BoundPage require(String key) {
        BoundPage p = bound.get(key);
        if (p == null) throw new IllegalArgumentException("Unknown native renderer page");
        return p;
    }

    /** Allocate a real locked native map once, then return its stable native ID. */
    int register(String viewerId, String key, byte[] raw, int[] mutableRanges) throws Exception {
        thread();
        Player viewer = viewer(viewerId);
        if (bound.containsKey(key)) throw new IllegalArgumentException("Native renderer page is already registered");
        if (bound.size() >= MAX_PAGES) throw new IllegalStateException("Native renderer page capacity");
        if (raw.length != NativeRenderPageSession.PAGE_BYTES) throw new IllegalArgumentException("Native page size");
        World world = viewer.getWorld();
        MapView map = Bukkit.createMap(world);
        map.setLocked(true);
        map.setTrackingPosition(false);
        map.setUnlimitedTracking(false);
        for (var renderer : List.copyOf(map.getRenderers())) map.removeRenderer(renderer);
        int id = map.getId();
        Object saved = nativePackets.mapData(world, id);
        byte[] colors = nativePackets.colors(saved);
        if (colors.length != NativeRenderPageSession.PAGE_BYTES) throw new IllegalStateException("Native map ABI size");
        pages.register(key, id, raw, mutableRanges);
        try {
            System.arraycopy(raw, 0, colors, 0, raw.length);
            nativePackets.dirty(saved);
            BoundPage p = new BoundPage(world, saved, colors, new HashSet<>());
            bound.put(key, p);
            subscribe(viewerId, key);
            return id;
        } catch (Exception ex) {
            pages.remove(key); bound.remove(key);
            throw ex;
        }
    }

    /** Join an existing shared raw page. Never allocate/adopt an unrelated map. */
    int subscribe(String viewerId, String key) throws Exception {
        thread();
        Player player = viewer(viewerId);
        BoundPage p = require(key);
        if (!p.world.equals(player.getWorld())) throw new IllegalStateException("Native page dimension mismatch");
        int id = pages.mapId(key);
        nativePackets.send(player, nativePackets.bundle(List.of(nativePackets.packet(id, pages.snapshot(key)))));
        p.viewers.add(player.getUniqueId());
        return id;
    }

    long[] publish(String packSha1, String[] keys, long[] expected, byte[][] raw) throws Exception {
        thread();
        if (keys.length != expected.length || keys.length != raw.length || keys.length > MAX_COHORT) {
            throw new IllegalArgumentException("Native raw cohort extent");
        }
        List<NativeRenderPageSession.Update> updates = new ArrayList<>(keys.length);
        for (int i = 0; i < keys.length; i++) {
            require(keys[i]);
            updates.add(new NativeRenderPageSession.Update(keys[i], expected[i], raw[i]));
        }
        pages.publish(packSha1, updates, this::sendCohort);
        long[] revisions = new long[keys.length];
        for (int i = 0; i < keys.length; i++) revisions[i] = pages.revision(keys[i]);
        return revisions;
    }

    private void sendCohort(List<NativeRenderPageSession.Delta> deltas) throws Exception {
        // Validate every real map and construct bundles before touching native data.
        Map<UUID, List<Object>> outbound = new LinkedHashMap<>();
        Map<String, byte[]> backups = new HashMap<>();
        for (var delta : deltas) {
            BoundPage p = require(delta.key());
            byte[] baseline = pages.snapshot(delta.key()).colors();
            if (!Arrays.equals(p.colors, baseline)) {
                throw new IllegalStateException("Native map changed outside renderer authority; refuse patch");
            }
            backups.put(delta.key(), baseline);
            List<Object> packets = new ArrayList<>(delta.patches().size());
            for (var patch : delta.patches()) packets.add(nativePackets.packet(delta.mapId(), patch));
            for (UUID uuid : List.copyOf(p.viewers)) {
                Player view = Bukkit.getPlayer(uuid);
                if (view == null || !view.isOnline() || !ready.contains(uuid) || !p.world.equals(view.getWorld())) {
                    p.viewers.remove(uuid);
                    continue;
                }
                outbound.computeIfAbsent(uuid, ignored -> new ArrayList<>()).addAll(packets);
            }
        }
        Map<UUID, Object> bundles = new LinkedHashMap<>();
        for (var e : outbound.entrySet()) bundles.put(e.getKey(), nativePackets.bundle(e.getValue()));

        try {
            for (var delta : deltas) {
                BoundPage p = require(delta.key());
                for (var patch : delta.patches()) {
                    byte[] data = patch.colors();
                    for (int y = 0; y < patch.height(); y++) {
                        System.arraycopy(data, y * patch.width(), p.colors,
                                (patch.y() + y) * NativeRenderPageSession.WIDTH + patch.x(), patch.width());
                    }
                }
                nativePackets.dirty(p.savedData);
            }
        } catch (Exception ex) {
            for (var e : backups.entrySet()) {
                BoundPage p = require(e.getKey());
                System.arraycopy(e.getValue(), 0, p.colors, 0, p.colors.length);
                nativePackets.dirty(p.savedData);
            }
            throw ex;
        }

        // Native bundle is coherent per viewer. A disconnected/failed viewer
        // is removed from subscribers, never assumed synchronized. Other
        // viewers and authoritative raw saved maps remain coherent.
        for (var e : bundles.entrySet()) {
            UUID uuid = e.getKey();
            Player player = Bukkit.getPlayer(uuid);
            try {
                if (player == null || !player.isOnline()) throw new IllegalStateException("viewer left");
                nativePackets.send(player, e.getValue());
            } catch (Exception ex) {
                removeViewer(uuid);
                log.warning("Native renderer viewer must resynchronize: " + ex.getClass().getSimpleName());
            }
        }
    }

    void release(String key) { thread(); bound.remove(key); pages.remove(key); }
    void close() { thread(); bound.clear(); ready.clear(); offered.clear(); }

    /**
     * Exact 26.3 native packet ABI checked by reflection on startup. Paper API
     * only at compile time, so default/non-native versions are unaffected.
     */
    private static final class NativePackets {
        private final Constructor<?> mapId, patch, packet, bundle;
        private final Field colors;
        private final Method dirty, getMapData, send;
        private final Field connection;

        NativePackets() throws ReflectiveOperationException {
            Class<?> mid = Class.forName("net.minecraft.world.level.saveddata.maps.MapId");
            Class<?> md = Class.forName("net.minecraft.world.level.saveddata.maps.MapItemSavedData");
            Class<?> mp = Class.forName("net.minecraft.world.level.saveddata.maps.MapItemSavedData$MapPatch");
            Class<?> pp = Class.forName("net.minecraft.network.protocol.game.ClientboundMapItemDataPacket");
            Class<?> bp = Class.forName("net.minecraft.network.protocol.game.ClientboundBundlePacket");
            Class<?> level = Class.forName("net.minecraft.server.level.ServerLevel");
            Class<?> sp = Class.forName("net.minecraft.server.level.ServerPlayer");
            Class<?> basePacket = Class.forName("net.minecraft.network.protocol.Packet");
            mapId = mid.getConstructor(int.class);
            patch = mp.getConstructor(int.class, int.class, int.class, int.class, byte[].class);
            packet = pp.getConstructor(mid, byte.class, boolean.class, Optional.class, Optional.class);
            bundle = bp.getConstructor(Iterable.class);
            colors = md.getField("colors");
            dirty = md.getMethod("setDirty");
            getMapData = level.getMethod("getMapData", mid);
            connection = sp.getField("connection");
            send = connection.getType().getMethod("send", basePacket);
        }

        Object mapData(World world, int id) throws ReflectiveOperationException {
            Object handle = world.getClass().getMethod("getHandle").invoke(world);
            Object result = getMapData.invoke(handle, mapId.newInstance(id));
            if (result == null) throw new IllegalStateException("Native locked map data not allocated");
            return result;
        }
        byte[] colors(Object saved) throws IllegalAccessException { return (byte[]) colors.get(saved); }
        void dirty(Object saved) throws ReflectiveOperationException { dirty.invoke(saved); }
        Object packet(int id, NativeRenderPageSession.Patch p) throws ReflectiveOperationException {
            Object body = patch.newInstance(p.x(), p.y(), p.width(), p.height(), p.colors());
            return packet.newInstance(mapId.newInstance(id), (byte) 0, true, Optional.empty(), Optional.of(body));
        }
        Object bundle(List<Object> packets) throws ReflectiveOperationException { return bundle.newInstance(packets); }
        void send(Player viewer, Object packet) throws ReflectiveOperationException {
            Object p = viewer.getClass().getMethod("getHandle").invoke(viewer);
            send.invoke(connection.get(p), packet);
        }
    }
}
