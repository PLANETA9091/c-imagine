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
import org.bukkit.Material;
import org.bukkit.entity.ItemFrame;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.MapMeta;
import org.bukkit.plugin.Plugin;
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
    private final Plugin plugin;
    private final NativeRenderPageSession pages;
    private final NativePackets nativePackets;
    private final UUID packId;
    private final NativeRenderCatalog catalog;
    private final Map<UUID, Map<String, String>> catalogBindings = new HashMap<>();
    private final Map<String, BoundPage> bound = new HashMap<>();
    private final Set<UUID> offered = new HashSet<>(), ready = new HashSet<>();

    private record BoundPage(World world, MapView map, Object savedData, byte[] colors, Set<UUID> viewers, Map<String, ItemFrame> carriers) { }

    NativeRenderRuntime(String packSha1, Logger log, Plugin plugin, NativeRenderCatalog catalog) throws ReflectiveOperationException {
        this.log = log;
        this.plugin = plugin;
        this.catalog = catalog;
        if (catalog != null && !packSha1.equals(catalog.packSha1())) throw new IllegalArgumentException("Native catalog pack mismatch");
        pages = new NativeRenderPageSession(packSha1);
        nativePackets = new NativePackets();
        packId = UUID.nameUUIDFromBytes(("cim-native-renderer:" + packSha1).getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    private static void thread() {
        if (!Bukkit.isPrimaryThread()) throw new IllegalStateException("Native renderer page ingress requires main thread");
    }

    UUID packId() { return packId; }

    /** Hide native raw carriers until this exact pack and page are subscribed. */
    void viewerJoined(Player player) {
        thread();
        for (BoundPage p : bound.values()) for (ItemFrame f : p.carriers.values()) player.hideEntity(plugin, f);
    }

    void offered(Player player) { thread(); offered.add(player.getUniqueId()); ready.remove(player.getUniqueId()); }

    void packStatus(Player player, UUID id, String status) {
        thread();
        if (!packId.equals(id)) return;
        UUID uuid = player.getUniqueId();
        if ("SUCCESSFULLY_LOADED".equals(status)) {
            if (offered.remove(uuid)) {
                ready.add(uuid);
                try { activateCatalog(player); }
                catch (Exception failure) {
                    removeViewer(uuid);
                    log.warning("Native renderer catalog activation refused: " + failure.getClass().getSimpleName());
                }
            }
        } else if (!"ACCEPTED".equals(status) && !"DOWNLOADED".equals(status)) {
            removeViewer(uuid);
        }
    }

    private void hideSubscriptions(UUID uuid) {
        Player player = Bukkit.getPlayer(uuid);
        for (BoundPage p : bound.values()) {
            p.viewers.remove(uuid);
            if (player != null) for (ItemFrame f : p.carriers.values()) player.hideEntity(plugin, f);
        }
    }

    void removeSubscriptions(UUID uuid) {
        thread(); hideSubscriptions(uuid);
        Map<String, String> previous = catalogBindings.remove(uuid);
        if (previous != null) for (String key : previous.values()) {
            if (key.startsWith("viewer:" + uuid + "/")) release(key);
        }
    }

    void removeViewer(UUID uuid) {
        thread(); ready.remove(uuid); offered.remove(uuid);
        removeSubscriptions(uuid);
    }

    /** Do not release a page inside an in-flight publish transaction. The
     * viewer is untrusted until re-ack, then full stable page snapshots sync. */
    private void suspendViewer(UUID uuid) {
        ready.remove(uuid); offered.remove(uuid); hideSubscriptions(uuid);
    }

    /** Exact compiler catalog initial pages; never replay precomputed visual
     * frames. Raw live updates come through the normal source layer bridge. */
    void activateCatalog(Player viewer) throws Exception {
        thread();
        if (catalog == null || !ready.contains(viewer.getUniqueId())) return;
        String id = viewer.getUniqueId().toString();
        List<String> created = new ArrayList<>();
        Map<String, String> bindings = new LinkedHashMap<>();
        try {
            for (NativeRenderCatalog.Page page : catalog.pages()) {
                if (!page.world().isEmpty() && !page.world().equals(viewer.getWorld().getName())) continue;
                String prefix = "world".equals(page.scope()) ? "world:" + viewer.getWorld().getUID()
                        : "viewer:" + id;
                String key = prefix + "/" + page.key();
                if (bound.containsKey(key)) subscribe(id, key);
                else {
                    register(id, key, page.raw(), page.mutableRanges());
                    created.add(key);
                    for (var c : page.carriers()) attachCarrier(key, c.key(), c.x(), c.y(), c.z(), c.face());
                }
                bindings.put(page.key(), key);
            }
            catalogBindings.put(viewer.getUniqueId(), Map.copyOf(bindings));
        } catch (Exception ex) {
            for (String key : created) release(key);
            removeSubscriptions(viewer.getUniqueId());
            throw ex;
        }
    }

    String catalogKey(String viewerId, String logicalKey) {
        thread(); UUID uuid = UUID.fromString(viewerId);
        return catalogBindings.getOrDefault(uuid, Map.of()).get(logicalKey);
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
            BoundPage p = new BoundPage(world, map, saved, colors, new HashSet<>(), new LinkedHashMap<>());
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
        for (ItemFrame f : p.carriers.values()) player.showEntity(plugin, f);
        return id;
    }

    /**
     * Attach one actual invisible fixed native world-frame carrier to a shared
     * raw page. Multiple carriers may reference exactly the same map ID.
     * Raw pages are not exposed to non-subscribed/pack-unready viewers.
     * This never alters blocks, Shulkers or collision state.
     */
    String attachCarrier(String pageKey, String carrierKey, int x, int y, int z, String face) throws Exception {
        thread();
        BoundPage p = require(pageKey);
        if (carrierKey == null || carrierKey.isEmpty() || p.carriers.containsKey(carrierKey)
                || p.carriers.size() >= 64 || Math.abs((long)x) > 30_000_000L || Math.abs((long)z) > 30_000_000L
                || y < p.world.getMinHeight() || y >= p.world.getMaxHeight()) {
            throw new IllegalArgumentException("Invalid or duplicate native renderer carrier");
        }
        // Native source shader carrier capabilities certify orientation; refuse
        // unsupported direction rather than silently rotate a model.
        if (!"SOUTH".equals(face)) throw new IllegalArgumentException("Native carrier orientation not certified");
        ItemStack stack = new ItemStack(Material.FILLED_MAP);
        MapMeta meta = (MapMeta) stack.getItemMeta();
        meta.setMapView(p.map);
        stack.setItemMeta(meta);
        ItemFrame frame = nativePackets.frame(p.world, x, y, z, face, stack);
        try {
            frame.setPersistent(false);
            frame.setInvulnerable(true);
            frame.setSilent(true);
            frame.addScoreboardTag("cim_native_renderer_carrier");
            for (Player online : Bukkit.getOnlinePlayers()) {
                UUID uuid = online.getUniqueId();
                if (ready.contains(uuid) && p.viewers.contains(uuid) && p.world.equals(online.getWorld())) {
                    online.showEntity(plugin, frame);
                } else online.hideEntity(plugin, frame);
            }
            p.carriers.put(carrierKey, frame);
            return frame.getUniqueId().toString();
        } catch (RuntimeException failure) {
            frame.remove();
            throw failure;
        }
    }

    void detachCarrier(String pageKey, String carrierKey) {
        thread(); ItemFrame frame = require(pageKey).carriers.remove(carrierKey);
        if (frame != null) frame.remove();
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

    long[] publishSparse(String packSha1, String[] keys, long[] expected,
                         int[][] rectangles, byte[][][] raw) throws Exception {
        thread();
        if (keys.length != expected.length || keys.length != raw.length || keys.length != rectangles.length
                || keys.length > MAX_COHORT) throw new IllegalArgumentException("Native sparse cohort extent");
        List<NativeRenderPageSession.SparseUpdate> updates = new ArrayList<>(keys.length);
        for (int i = 0; i < keys.length; i++) {
            require(keys[i]);
            if (rectangles[i].length != raw[i].length * 4 || raw[i].length > 128) {
                throw new IllegalArgumentException("Native sparse rectangles extent");
            }
            List<NativeRenderPageSession.Patch> patch = new ArrayList<>(raw[i].length);
            for (int j = 0; j < raw[i].length; j++) {
                int k = j * 4;
                patch.add(new NativeRenderPageSession.Patch(rectangles[i][k], rectangles[i][k+1],
                        rectangles[i][k+2], rectangles[i][k+3], raw[i][j]));
            }
            updates.add(new NativeRenderPageSession.SparseUpdate(keys[i], expected[i], patch));
        }
        pages.publishSparse(packSha1, updates, this::sendCohort);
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
                suspendViewer(uuid);
                log.warning("Native renderer viewer must resynchronize: " + ex.getClass().getSimpleName());
            }
        }
    }

    void release(String key) {
        thread(); BoundPage p = bound.remove(key);
        if (p != null) for (ItemFrame f : p.carriers.values()) f.remove();
        pages.remove(key);
    }
    void close() {
        thread();
        for (String key : List.copyOf(bound.keySet())) release(key);
        ready.clear(); offered.clear(); catalogBindings.clear();
    }

    /**
     * Exact 26.3 native packet ABI checked by reflection on startup. Paper API
     * only at compile time, so default/non-native versions are unaffected.
     */
    private static final class NativePackets {
        private final Constructor<?> mapId, patch, packet, bundle;
        private final Field colors;
        private final Method dirty, getMapData, send;
        private final Field connection, fixed;
        private final Constructor<?> blockPos, itemFrame;
        private final Class<?> direction;
        private final Method setInvisible, setItem, setRotation, addFreshEntity, getBukkitEntity, asNmsCopy;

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
            Class<?> levelBase = Class.forName("net.minecraft.world.level.Level");
            Class<?> pos = Class.forName("net.minecraft.core.BlockPos");
            direction = Class.forName("net.minecraft.core.Direction");
            Class<?> frame = Class.forName("net.minecraft.world.entity.decoration.ItemFrame");
            Class<?> entity = Class.forName("net.minecraft.world.entity.Entity");
            Class<?> stack = Class.forName("net.minecraft.world.item.ItemStack");
            Class<?> craftStack = Class.forName("org.bukkit.craftbukkit.inventory.CraftItemStack");
            blockPos = pos.getConstructor(int.class, int.class, int.class);
            itemFrame = frame.getConstructor(levelBase, pos, direction);
            fixed = frame.getField("fixed");
            setInvisible = frame.getMethod("setInvisible", boolean.class);
            setItem = frame.getMethod("setItem", stack, boolean.class);
            setRotation = frame.getMethod("setRotation", int.class);
            addFreshEntity = level.getMethod("addFreshEntity", entity);
            getBukkitEntity = frame.getMethod("getBukkitEntity");
            asNmsCopy = craftStack.getMethod("asNMSCopy", ItemStack.class);
        }

        @SuppressWarnings({"rawtypes", "unchecked"})
        ItemFrame frame(World world, int x, int y, int z, String face, ItemStack stack)
                throws ReflectiveOperationException {
            Object level = world.getClass().getMethod("getHandle").invoke(world);
            Object nativeFrame = itemFrame.newInstance(level, blockPos.newInstance(x, y, z),
                    Enum.valueOf((Class<? extends Enum>) direction.asSubclass(Enum.class), face));
            fixed.setBoolean(nativeFrame, true);
            setInvisible.invoke(nativeFrame, true);
            setItem.invoke(nativeFrame, asNmsCopy.invoke(null, stack), false);
            setRotation.invoke(nativeFrame, 0);
            if (!Boolean.TRUE.equals(addFreshEntity.invoke(level, nativeFrame))) {
                throw new IllegalStateException("Native renderer frame spawn rejected");
            }
            return (ItemFrame) getBukkitEntity.invoke(nativeFrame);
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
