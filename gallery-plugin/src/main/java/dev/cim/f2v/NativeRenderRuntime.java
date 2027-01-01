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
    private final Map<UUID, net.kyori.adventure.key.Key> ownedGuiEffects = new HashMap<>();
    private final Map<String, BoundPage> bound = new HashMap<>();
    private final Map<String,NativeCompactIndexedBank.Kind> compactBanks=new HashMap<>();
    private record CompactActorBinding(String world,String pack,NativeCompactActorCohort cohort,List<String> pages){}
    private final Map<String,CompactActorBinding> compactActors=new HashMap<>();
    private final Map<String,String> compactActorPageGroups=new HashMap<>();
    private final Map<String, NativeRawTileEncoder> rawTiles = new HashMap<>();
    private final NativeRenderDirtyJournal dirty = new NativeRenderDirtyJournal();
    private final NativeLiveRawNeighborEventIngress liveRawNeighborEvents;
    private final java.util.Map<UUID,NativeBehaviorIngress> behaviorSources = new java.util.HashMap<>();
    private final java.util.Map<UUID,NativeBehaviorSourcePump> behaviorPumps=new java.util.HashMap<>();
    private record PrivateMenuKey(UUID targetWorld,UUID viewer){}
    private final java.util.Map<PrivateMenuKey,dev.cim.hud.NativeMenuCohortProjection> privateMenus=new java.util.HashMap<>();
    private final java.util.Map<PrivateMenuKey,dev.cim.hud.NativeMenuAsyncActor> privateActors=new java.util.HashMap<>();
    private final java.util.concurrent.ThreadPoolExecutor privateMenuIO=new java.util.concurrent.ThreadPoolExecutor(2,4,30,
        java.util.concurrent.TimeUnit.SECONDS,new java.util.concurrent.ArrayBlockingQueue<>(128),r->{Thread t=new Thread(r,"cim-private-native-menu");t.setDaemon(true);return t;},
        new java.util.concurrent.ThreadPoolExecutor.AbortPolicy());
    private final NativeMovingSceneLifecycle movingScenes = new NativeMovingSceneLifecycle();
    private final Map<UUID,Map<Long,Set<String>>> activeRawTileChunks=new HashMap<>();
    private final Map<String,List<Long>> tileChunkKeys=new HashMap<>();

    private final Set<UUID> offered = new HashSet<>(), ready = new HashSet<>();

    private record BoundPage(World world, MapView map, Object savedData, byte[] colors, Set<UUID> viewers, Map<String, ItemFrame> carriers) { }

    NativeRenderRuntime(String packSha1, Logger log, Plugin plugin, NativeRenderCatalog catalog) throws ReflectiveOperationException {
        this.log = log;
        this.plugin = plugin;
        this.liveRawNeighborEvents = new NativeLiveRawNeighborEventIngress(plugin);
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

    void offered(Player player) {
        thread(); UUID uuid=player.getUniqueId(); hideSubscriptions(uuid); releaseGuiEffectIfOwned(uuid);
        offered.add(uuid); ready.remove(uuid);
    }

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
        liveRawNeighborEvents.releaseViewer(uuid);
        Player player = Bukkit.getPlayer(uuid);
        for (BoundPage p : bound.values()) {
            p.viewers.remove(uuid);
            if (player != null) for (ItemFrame f : p.carriers.values()) player.hideEntity(plugin, f);
        }
    }

    void removeSubscriptions(UUID uuid) {
        thread(); hideSubscriptions(uuid);
        privateMenus.entrySet().removeIf(e->{if(!e.getKey().viewer().equals(uuid))return false;closePrivateActor(e.getKey());e.getValue().close();return true;});
        Map<String, String> previous = catalogBindings.remove(uuid);
        if (previous != null) for (String key : previous.values()) {
            if (key.startsWith("viewer:" + uuid + "/")) release(key);
        }
    }

    void removeViewer(UUID uuid) {
        thread(); ready.remove(uuid); offered.remove(uuid);
        removeSubscriptions(uuid); releaseGuiEffectIfOwned(uuid);
        privateMenus.entrySet().removeIf(e->{if(!e.getKey().viewer().equals(uuid))return false;closePrivateActor(e.getKey());e.getValue().close();return true;});
    }

    /** Do not release a page inside an in-flight publish transaction. The
     * viewer is untrusted until re-ack, then full stable page snapshots sync. */
    private void suspendViewer(UUID uuid) {
        ready.remove(uuid); offered.remove(uuid); hideSubscriptions(uuid); releaseGuiEffectIfOwned(uuid);
    }

    /** Exact viewer-scoped native post-effect ownership, never removes another plugin's effects. */
    boolean acquireGuiEffect(String viewerId, String effect) {
        thread(); Player p=viewer(viewerId); UUID uuid=p.getUniqueId();
        if (!Set.of("c-imagine:gui/raw_panel", "c-imagine:gui/blur_raw_panel").contains(effect)) {
            throw new IllegalArgumentException("Unqualified native GUI effect");
        }
        var key=net.kyori.adventure.key.Key.key(effect);
        if(ownedGuiEffects.containsKey(uuid) || p.postEffects().values().stream().anyMatch(k ->
                k.asString().equals("c-imagine:gui/raw_panel") || k.asString().equals("c-imagine:gui/blur_raw_panel"))) {
            return false;
        }
        if(!p.postEffects().add(key))return false;
        try {
            ownedGuiEffects.put(uuid,key);
            p.postEffects().update();
            return true;
        } catch(RuntimeException failure) {
            releaseGuiEffectIfOwned(uuid); throw failure;
        }
    }

    void releaseGuiEffect(String viewerId, String effect) {
        thread(); UUID uuid=UUID.fromString(viewerId);
        var key=ownedGuiEffects.get(uuid);
        if(key!=null && key.asString().equals(effect))releaseGuiEffectIfOwned(uuid);
    }

    private void releaseGuiEffectIfOwned(UUID uuid) {
        var key=ownedGuiEffects.remove(uuid);
        if(key==null)return;
        Player p=Bukkit.getPlayer(uuid);
        if(p==null)return;
        try {
            if(p.postEffects().values().contains(key))p.postEffects().remove(key);
            if(p.isOnline())p.postEffects().update();
        } catch(RuntimeException failure) {
            log.warning("Owned native GUI effect removal failed: "+failure.getClass().getSimpleName());
        }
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

    private static long chunkKey(int x,int z){return ((long)x<<32)|(z&0xffffffffL);}
    private Set<String> interested(World world,int x,int z){
        var m=activeRawTileChunks.get(world.getUID());
        if(m==null)return Set.of();
        return m.getOrDefault(chunkKey(x>>4,z>>4),Set.of());
    }
    private void indexTile(String key,World world,NativeRawTileEncoder.Extent e){
        var m=activeRawTileChunks.computeIfAbsent(world.getUID(),ignored->new HashMap<>());
        var list=new ArrayList<Long>();
        int minX=e.origin().x()>>4,maxX=(e.origin().x()+e.width()-1)>>4;
        int minZ=e.origin().z()>>4,maxZ=(e.origin().z()+e.depth()-1)>>4;
        for(int x=minX;x<=maxX;x++)for(int z=minZ;z<=maxZ;z++){
            long k=chunkKey(x,z);m.computeIfAbsent(k,ignored->new HashSet<>()).add(key);list.add(k);
        }
        tileChunkKeys.put(key,List.copyOf(list));
    }
    private void unindexTile(String key,World world){
        var keys=tileChunkKeys.remove(key);var m=activeRawTileChunks.get(world.getUID());
        if(keys==null||m==null)return;
        for(long k:keys){var set=m.get(k);if(set!=null){set.remove(key);if(set.isEmpty())m.remove(k);}}
        if(m.isEmpty())activeRawTileChunks.remove(world.getUID());
    }

    /** Explicit actual source layer event; includes source creations outside a loaded tile. */
    void markDirty(World world,int x,int y,int z,String originalCanonical) {
        thread();dirty.mark(world.getUID(),x,y,z,originalCanonical);liveRawNeighborEvents.changed(world,x,y,z);
    }
    /** Broad host physics events only invalidate active raw tile chunks; do not scan the world. */
    void markHostDirty(World world,int x,int y,int z){
        thread();if(!interested(world,x,z).isEmpty())dirty.mark(world.getUID(),x,y,z,null);
        if(liveRawNeighborEvents.interested(world,x,y,z))liveRawNeighborEvents.changed(world,x,y,z);
    }
    NativeLiveRawNeighborEventIngress liveRawNeighborEvents(){thread();return liveRawNeighborEvents;}
    int dirtyCount(String worldId) {thread();return dirty.count(UUID.fromString(worldId));}
    void bindBehaviorSource(String targetWorld,String sourceWorld,String lifetime,String registry,String resource,long snapshotCursor){bindBehaviorSource(targetWorld,sourceWorld,lifetime,registry,resource,snapshotCursor,null);}
    void bindBehaviorSource(String targetWorld,String sourceWorld,String lifetime,String registry,String resource,long snapshotCursor,String completeSourceSnapshot){
        thread();UUID target=UUID.fromString(targetWorld);if(Bukkit.getWorld(target)==null)throw new IllegalArgumentException("Unknown target world");
        if(behaviorSources.containsKey(target))throw new IllegalStateException("Authoritative behavior source already bound");
        if(completeSourceSnapshot!=null&&completeSourceSnapshot.length()>16*1024*1024)throw new IllegalArgumentException("Original source snapshot extent");
        behaviorSources.put(target,new NativeBehaviorIngress(new NativeBehaviorIngress.Scope(UUID.fromString(sourceWorld),lifetime,registry,resource),snapshotCursor,completeSourceSnapshot==null?null:com.google.gson.JsonParser.parseString(completeSourceSnapshot).getAsJsonArray()));
    }
    private NativeBehaviorIngress behavior(String targetWorld){
        thread();var source=behaviorSources.get(UUID.fromString(targetWorld));if(source==null)throw new IllegalStateException("No verified native behavior source bound");return source;
    }
    private PrivateMenuKey privateKey(String targetWorld,String viewerId){
        thread();UUID world=UUID.fromString(targetWorld),viewer=UUID.fromString(viewerId);
        Player player=Bukkit.getPlayer(viewer);
        if(player==null||!player.isOnline()||!player.getWorld().getUID().equals(world))throw new IllegalArgumentException("Unverified current private source actor viewer");
        return new PrivateMenuKey(world,viewer);
    }
    void bindBehaviorPrivateMenu(String targetWorld,String viewerId,String authenticatedChannel){
        var key=privateKey(targetWorld,viewerId);
        if(privateMenus.containsKey(key))throw new IllegalStateException("Native private actor already bound");
        privateMenus.put(key,behavior(targetWorld).bindPrivateMenu(key.viewer(),UUID.fromString(authenticatedChannel)));
    }
    java.util.concurrent.CompletableFuture<Void> bindBehaviorPrivateMenuTransport(String targetWorld,String viewerId,String authenticatedChannel,java.nio.file.Path ownerPrivateEndpoint){
        var key=privateKey(targetWorld,viewerId);bindBehaviorPrivateMenu(targetWorld,viewerId,authenticatedChannel);
        try{
            var actor=new dev.cim.hud.NativeMenuAsyncActor(key.viewer(),privateMenu(key),ownerPrivateEndpoint,privateMenuIO);
            privateActors.put(key,actor);return actor.ready();
        }catch(RuntimeException refused){releaseBehaviorPrivateMenu(targetWorld,viewerId);throw refused;}
    }
    private void closePrivateActor(PrivateMenuKey key){var actor=privateActors.remove(key);if(actor!=null)actor.close();}
    private dev.cim.hud.NativeMenuAsyncActor privateActor(PrivateMenuKey key){
        var actor=privateActors.get(key);if(actor==null)throw new IllegalStateException("No authenticated native private actor transport");return actor;
    }
    java.util.concurrent.CompletableFuture<com.google.gson.JsonObject> pollBehaviorPrivateMenu(String targetWorld,String viewerId){
        var key=privateKey(targetWorld,viewerId);return privateActor(key).poll(privateMenu(key).cursor());
    }
    java.util.concurrent.CompletableFuture<Void> ackBehaviorPrivateMenu(String targetWorld,String viewerId){
        var key=privateKey(targetWorld,viewerId);return privateActor(key).acknowledge(privateMenu(key).cursor());
    }
    java.util.concurrent.CompletableFuture<com.google.gson.JsonObject> clickBehaviorPrivateMenu(String targetWorld,String viewerId,long sourceInputSequence,dev.cim.hud.NativeStockMenuProjection projection,Object actualNativePacket){
        var key=privateKey(targetWorld,viewerId);var current=privateMenu(key).authoritativeInputSnapshot(key.viewer());
        try{var intent=projection.mapClick(key.viewer(),current.lease(),dev.cim.hud.NativeStockMenuProjection.decode26_3Click(actualNativePacket));
            return privateActor(key).click(sourceInputSequence,intent);
        }catch(ReflectiveOperationException refused){throw new IllegalArgumentException("Unqualified exact stock native menu packet",refused);}
    }
    java.util.concurrent.CompletableFuture<com.google.gson.JsonObject> buttonBehaviorPrivateMenu(String targetWorld,String viewerId,long sourceInputSequence,dev.cim.hud.NativeStockMenuProjection projection,Object actualNativePacket){
        var key=privateKey(targetWorld,viewerId);var current=privateMenu(key).authoritativeInputSnapshot(key.viewer());
        try{var intent=projection.mapButton(key.viewer(),current.lease(),dev.cim.hud.NativeStockMenuProjection.decode26_3Button(actualNativePacket));
            return privateActor(key).button(sourceInputSequence,intent);
        }catch(ReflectiveOperationException refused){throw new IllegalArgumentException("Unqualified exact stock native menu packet",refused);}
    }
    java.util.concurrent.CompletableFuture<com.google.gson.JsonObject> closeBehaviorPrivateMenu(String targetWorld,String viewerId,long sourceInputSequence,dev.cim.hud.NativeStockMenuProjection projection,Object actualNativePacket){
        var key=privateKey(targetWorld,viewerId);var current=privateMenu(key).authoritativeInputSnapshot(key.viewer());
        try{var intent=projection.mapClose(key.viewer(),current.lease(),dev.cim.hud.NativeStockMenuProjection.decode26_3Close(actualNativePacket));
            return privateActor(key).closeMenu(sourceInputSequence,intent);
        }catch(ReflectiveOperationException refused){throw new IllegalArgumentException("Unqualified exact stock native menu packet",refused);}
    }
    private dev.cim.hud.NativeMenuCohortProjection privateMenu(PrivateMenuKey key){
        var menu=privateMenus.get(key);if(menu==null)throw new IllegalStateException("No authenticated native private actor channel");return menu;
    }
    dev.cim.hud.NativeMenuCohortProjection.Plan prepareBehaviorPrivateMenu(String targetWorld,String viewerId,String actorPrivatePoll,boolean alreadyAppliedTick){
        var key=privateKey(targetWorld,viewerId);var menu=privateMenu(key);var source=behavior(targetWorld);
        if(actorPrivatePoll==null||actorPrivatePoll.length()>3*1024*1024)throw new IllegalArgumentException("Native private menu extent");
        var poll=com.google.gson.JsonParser.parseString(actorPrivatePoll).getAsJsonObject();
        return alreadyAppliedTick?source.preparePrivateMenuForAppliedTick(menu,key.viewer(),poll):source.preparePrivateMenu(menu,key.viewer(),poll);
    }
    long appliedBehaviorPrivateMenu(String targetWorld,String viewerId,dev.cim.hud.NativeMenuCohortProjection.Plan plan){
        var key=privateKey(targetWorld,viewerId);return behavior(targetWorld).appliedPrivateMenu(privateMenu(key),plan);
    }
    void abortBehaviorPrivateMenu(String targetWorld,String viewerId,dev.cim.hud.NativeMenuCohortProjection.Plan plan){privateMenu(privateKey(targetWorld,viewerId)).abort(plan);}
    dev.cim.hud.NativeMenuCohortProjection.Snapshot committedBehaviorPrivateMenu(String targetWorld,String viewerId){var key=privateKey(targetWorld,viewerId);return privateMenu(key).authoritativeInputSnapshot(key.viewer());}
    void releaseBehaviorPrivateMenu(String targetWorld,String viewerId){
        thread();var key=new PrivateMenuKey(UUID.fromString(targetWorld),UUID.fromString(viewerId));closePrivateActor(key);var menu=privateMenus.remove(key);if(menu!=null)menu.close();
    }
    String behaviorRenderFieldTuple(String targetWorld,String subscription){return behavior(targetWorld).pendingRenderFieldTuple(subscription);}
    void bindBehaviorRenderFieldCatalog(String targetWorld,NativeBehaviorRenderFieldCatalog catalog){behavior(targetWorld).bindRenderFieldCatalog(catalog);}
    void bindBehaviorRegistry(String targetWorld,NativeBehaviorSourceRegistry registry){behavior(targetWorld).bindRegistry(registry);}
    void installBehaviorWorldSection(String targetWorld,String originalSection){behavior(targetWorld).installWorldSection(originalSection);}
    void releaseBehaviorWorldSection(String targetWorld,String dimension,int sx,int sy,int sz){behavior(targetWorld).releaseWorldSection(new NativeBehaviorWorldMirrorIndex.SectionKey(dimension,sx,sy,sz));}
    long behaviorCursor(String targetWorld){return behavior(targetWorld).cursor();}
    String admitBehavior(String targetWorld,String originalBatch){return behavior(targetWorld).admit(originalBatch);}
    void acknowledgeBehavior(String targetWorld,long committedThrough){behavior(targetWorld).applied(committedThrough);}
    void releaseBehaviorSource(String targetWorld){thread();UUID id=UUID.fromString(targetWorld);var pump=behaviorPumps.remove(id);if(pump!=null)pump.close();behaviorSources.remove(id);
        privateMenus.entrySet().removeIf(e->{if(!e.getKey().targetWorld().equals(id))return false;closePrivateActor(e.getKey());e.getValue().close();return true;});}
    void startBehaviorPump(String targetWorld,java.util.function.Function<String,String> authenticatedTransport,
                           java.util.function.Consumer<String> atomicSourceCompiler,java.util.function.Consumer<Throwable> onFailure){
        thread();UUID id=UUID.fromString(targetWorld);if(behaviorPumps.containsKey(id))throw new IllegalStateException("Native source pump already active");
        var ingress=behavior(targetWorld);if(!ingress.registryBound())throw new IllegalStateException("Verify complete authentic source registry before live polling");
        var pump=new NativeBehaviorSourcePump(task->Bukkit.getScheduler().runTask(plugin,task),authenticatedTransport,ingress::cursor,ingress::admit,atomicSourceCompiler,ingress::applied,onFailure,ingress::authorizeLiveProtocol);
        behaviorPumps.put(id,pump);pump.start();
    }

    String drainDirty(String worldId,int budget) {
        thread();UUID world=UUID.fromString(worldId);var changes=dirty.drain(world,budget);
        var out=new com.google.gson.JsonObject();out.addProperty("schema","cim-native-source-dirty-v1");
        out.addProperty("world",world.toString());out.addProperty("highWatermark",changes.highWatermark());
        out.addProperty("resyncRequired",changes.resyncRequired());
        var cells=new com.google.gson.JsonArray();
        for(var c:changes.changes()){
            var row=new com.google.gson.JsonObject();row.addProperty("x",c.at().x());row.addProperty("y",c.at().y());row.addProperty("z",c.at().z());
            row.addProperty("revision",c.revision());
            if(c.originalCanonical()==null)row.add("originalCanonical",com.google.gson.JsonNull.INSTANCE);
            else row.addProperty("originalCanonical",c.originalCanonical());
            var active=new com.google.gson.JsonArray();World w=Bukkit.getWorld(world);
            if(w!=null)for(String key:interested(w,c.at().x(),c.at().z())){
                var encoder=rawTiles.get(key);
                if(encoder==null)continue;var extent=encoder.extent();
                if(c.at().x()>=extent.origin().x()&&c.at().x()<extent.origin().x()+extent.width()
                    &&c.at().y()>=extent.origin().y()&&c.at().y()<extent.origin().y()+extent.height()
                    &&c.at().z()>=extent.origin().z()&&c.at().z()<extent.origin().z()+extent.depth())active.add(key);
            }
            row.add("activeRawTiles",active);cells.add(row);
        }
        out.add("cells",cells);return out.toString();
    }
    void acknowledgeDirty(String worldId,long revision){thread();dirty.acknowledge(UUID.fromString(worldId),revision);}
    void acknowledgeDirtyResync(String worldId,long revision){thread();dirty.acknowledgeResync(UUID.fromString(worldId),revision);}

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
    int register(String viewerId,String key,byte[] raw,int[] mutableRanges)throws Exception{
        return registerInitialized(viewerId,key,raw,mutableRanges,true);
    }
    private int registerInitialized(String viewerId,String key,byte[] raw,int[] mutableRanges,boolean deliver)throws Exception{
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
            if(deliver)subscribe(viewerId,key);
            return id;
        } catch (Exception ex) {
            pages.remove(key); bound.remove(key);
            throw ex;
        }
    }

    /** Register compiler-authenticated compact banks atomically for a viewer
     * that acknowledged the exact pack. This is separate from the legacy
     * carrier renderer: data-only banks have no visible carrier, and private
     * material QA is never enabled in an ordinary owner server session. */
    Map<String,Integer> registerCompactBanks(String targetWorld,String viewerId,String packSha1,
                    String[] keys,List<NativeCompactIndexedBank.Admission> admissions)throws Exception{
        thread();Player viewer=viewer(viewerId);
        if(!viewer.getWorld().getUID().toString().equals(targetWorld)||!pages.packSha1().equals(packSha1)||
            keys.length==0||keys.length!=admissions.size()||keys.length>MAX_COHORT||bound.size()+keys.length>MAX_PAGES)
            throw new IllegalArgumentException("Compact native page group scope");
        Set<String> unique=new HashSet<>();
        for(int i=0;i<keys.length;i++){
            String k=keys[i];var a=admissions.get(i);
            if(k==null||k.isEmpty()||k.startsWith("viewer:")||!unique.add(k)||bound.containsKey(k)||a==null||
                a.kind()==NativeCompactIndexedBank.Kind.PRIVATE_RAW_MATERIAL&&!Boolean.getBoolean("cim.nativeCompactDiagnostic"))
                throw new IllegalArgumentException("Unqualified/duplicate compact source bank or diagnostic not enabled");
        }
        var ids=new LinkedHashMap<String,Integer>();
        try{
            for(int i=0;i<keys.length;i++){
                var a=admissions.get(i);String k=keys[i];
                ids.put(k,registerInitialized(viewerId,k,a.nativeMap(),a.mutableRanges(),false));
                compactBanks.put(k,a.kind());
            }
            List<Object> packets=new ArrayList<>();
            for(var e:ids.entrySet())packets.add(nativePackets.packet(e.getValue(),pages.snapshot(e.getKey())));
            nativePackets.send(viewer,nativePackets.bundle(packets));
            for(String k:ids.keySet())require(k).viewers.add(viewer.getUniqueId());
            return Map.copyOf(ids);
        }catch(Exception e){for(String k:ids.keySet())release(k);throw e;}
    }

    /** Material-only, independently authenticated private actor fixture.
     * Original source pose/VM data lives in the map; no solved transforms,
     * no entity/spawn simulation and no production visual claim. */
    Map<String,Integer> registerCompactActorCohort(String targetWorld,String viewerId,String pack,String group,
            List<NativeCompactActorCohort.Input> original)throws Exception{
        thread();Player viewer=viewer(viewerId);
        if(!Boolean.getBoolean("cim.nativeCompactDiagnostic")||group==null||group.isEmpty()||compactActors.containsKey(group)||
            !viewer.getWorld().getUID().toString().equals(targetWorld)||!pages.packSha1().equals(pack)||
            original.isEmpty()||original.size()>MAX_COHORT||bound.size()+original.size()>MAX_PAGES)
            throw new IllegalArgumentException("Compact original actor group scope; private diagnostic only");
        var cohort=new NativeCompactActorCohort(pack,original);
        for(var i:original)if(i.key().startsWith("viewer:")||bound.containsKey(i.key()))throw new IllegalArgumentException("Compact original actor page already bound");
        var ids=new LinkedHashMap<String,Integer>();
        try{
            for(var i:original){
                ids.put(i.key(),registerInitialized(viewerId,i.key(),i.frame().snapshot(),i.frame().mutableRanges(),false));
                compactBanks.put(i.key(),NativeCompactIndexedBank.Kind.PRIVATE_RAW_MATERIAL);
            }
            List<Object> packets=new ArrayList<>();
            for(var e:ids.entrySet())packets.add(nativePackets.packet(e.getValue(),pages.snapshot(e.getKey())));
            nativePackets.send(viewer,nativePackets.bundle(packets));
            for(String k:ids.keySet())require(k).viewers.add(viewer.getUniqueId());
            var keys=List.copyOf(ids.keySet());compactActors.put(group,new CompactActorBinding(targetWorld,pack,cohort,keys));
            for(String k:keys)compactActorPageGroups.put(k,group);
            return Map.copyOf(ids);
        }catch(Exception e){for(String k:ids.keySet())release(k);throw e;}
    }
    NativeCompactActorCohort.Result publishCompactActorCohort(String targetWorld,String pack,String group,
            List<NativeCompactActorCohort.Input> updates)throws Exception{
        thread();var b=compactActors.get(group);
        if(!Boolean.getBoolean("cim.nativeCompactDiagnostic")||b==null||!b.world.equals(targetWorld)||!b.pack.equals(pack))
            throw new IllegalArgumentException("Unbound or unqualified original compact actor group");
        return b.cohort.publish(updates,this::publishSparseInternal);
    }
    void releaseCompactActorCohort(String group){
        thread();var b=compactActors.remove(group);if(b==null)return;
        b.cohort.retire();for(String k:b.pages)compactActorPageGroups.remove(k);for(String k:b.pages)release(k);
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
        var compact=compactBanks.get(pageKey);
        if(compact==NativeCompactIndexedBank.Kind.DATA_ONLY||compact==NativeCompactIndexedBank.Kind.PRIVATE_RAW_MATERIAL&&!Boolean.getBoolean("cim.nativeCompactDiagnostic"))
            throw new IllegalArgumentException("Unadmitted compact native bank presentation");
        if (carrierKey == null || carrierKey.isEmpty() || p.carriers.containsKey(carrierKey)
                || p.carriers.size() >= 64 || Math.abs((long)x) > 30_000_000L || Math.abs((long)z) > 30_000_000L
                || y < p.world.getMinHeight() || y >= p.world.getMaxHeight()) {
            throw new IllegalArgumentException("Invalid or duplicate native renderer carrier");
        }
        // The compiler must qualify its shader's visual orientation. Transport
        // accepts actual native cardinal Direction values without rotating data.
        if (!Set.of("DOWN", "UP", "NORTH", "SOUTH", "WEST", "EAST").contains(face)) {
            throw new IllegalArgumentException("Invalid native carrier direction");
        }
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
            if (rawTiles.containsKey(keys[i])) throw new IllegalStateException("Use authenticated native raw tile encoder");
            if(compactActorPageGroups.containsKey(keys[i]))throw new IllegalStateException("Use authenticated original compact actor cohort");
            if (movingScenes.ownsPage(keys[i])) throw new IllegalStateException("Use original native moving scene cohort");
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
        for(String key:keys) {
            if(rawTiles.containsKey(key)) throw new IllegalStateException("Use authenticated native raw tile encoder");
            if(compactActorPageGroups.containsKey(key))throw new IllegalStateException("Use authenticated original compact actor cohort");
            if(movingScenes.ownsPage(key)) throw new IllegalStateException("Use original native moving scene cohort");
        }
        return publishSparseInternal(packSha1, keys, expected, rectangles, raw);
    }

    private long[] publishSparseInternal(String packSha1, String[] keys, long[] expected,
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

    private NativeMovingSceneLifecycle.Identity sceneIdentity(String worldUuid,String dimension,String sourceLifetime,
                String registrySha,String resourceGeneration,String scene,String parent){
        UUID world=UUID.fromString(worldUuid);
        World actual=Bukkit.getWorld(world);
        if(actual==null||!actual.getKey().toString().equals(dimension))throw new IllegalArgumentException("Native moving scene world");
        return new NativeMovingSceneLifecycle.Identity(world,dimension,sourceLifetime,registrySha,resourceGeneration,scene,parent);
    }
    private void verifyScenePages(NativeMovingSceneLifecycle.Identity identity,String[] keys){
        for(String key:keys){
            BoundPage page=require(key);
            if(!page.world.getUID().equals(identity.world())||key.startsWith("viewer:")||rawTiles.containsKey(key))
                throw new IllegalArgumentException("Native moving scene page must be a shared world original source pose page");
        }
    }

    /** Apply exact geometry for the explicitly compiler-projected host cells
     * from the current authenticated source tick, in one Shulker cohort.
     * Vanilla cells and unrepresentable source shapes are not guessed. */
    void applyBehaviorCollisionCohort(String targetWorld,String dimension,int[][] projectedCells){
        thread();World actual=Bukkit.getWorld(UUID.fromString(targetWorld));
        if(actual==null||!actual.getKey().toString().equals(dimension)||projectedCells.length>2048)throw new IllegalArgumentException("Unverified source collision host scope");
        var requested=new java.util.HashSet<NativeBehaviorWorldCommit.Position>();
        for(int[] at:projectedCells){if(at.length!=3||!requested.add(new NativeBehaviorWorldCommit.Position(dimension,at[0],at[1],at[2])))throw new IllegalArgumentException("Duplicate/malformed projected native collision coordinate");}
        var plans=new java.util.LinkedHashMap<org.bukkit.block.Block,NativeSourceCollisionPlan.Plan>();
        for(var change:behavior(targetWorld).pendingNativeWorldChanges()){
            var pos=change.position();if(!requested.remove(pos))continue;
            if(!actual.isChunkLoaded(pos.x()>>4,pos.z()>>4)||pos.y()<actual.getMinHeight()||pos.y()>=actual.getMaxHeight())
                throw new IllegalArgumentException("Native source collision target cell is not loaded");
            plans.put(actual.getBlockAt(pos.x(),pos.y(),pos.z()),NativeSourceCollisionPlan.prepare(change));
        }
        if(!requested.isEmpty())throw new IllegalArgumentException("Requested collision cells are not in complete original source commit");
        CarrierCollision.applyNativeBatch(plans);
    }
    NativeBehaviorMovingPageBridge.Registered registerBehaviorMovingPages(String targetWorld,String viewerId,String packSha1,
                            NativeMovingSceneCohort.Identity original,byte[] actualNativePalette,
                            List<NativeRawTileEncoder> originalPages,long originalSequence)throws Exception{
        thread();behavior(targetWorld).requireMovingSource(original);Player player=viewer(viewerId);
        if(!player.getWorld().getUID().toString().equals(targetWorld)||!pages.packSha1().equals(packSha1)||originalPages.isEmpty()||originalPages.size()>MAX_COHORT
            ||originalSequence<0)throw new IllegalArgumentException("Unverified generic native moving registration scope");
        for(var e:originalPages){
            if(!e.wideOptical()||e.genericScope()==null||e.transportRevision()!=0||e.identity().logicalKey().startsWith("viewer:")||bound.containsKey(e.identity().logicalKey()))
                throw new IllegalArgumentException("Generic moving pages must be new shared source-authorized ABI6 pages");
        }
        // Validate common raw source cells/poses and original scope BEFORE
        // allocating or publishing any native map IDs.
        var cohort=new NativeMovingSceneCohort(original,packSha1,actualNativePalette,originalPages);
        var ids=new java.util.LinkedHashMap<String,Integer>();boolean leased=false;
        try{
            for(var e:originalPages){String k=e.identity().logicalKey();ids.put(k,registerInitialized(viewerId,k,e.rawSnapshot(),e.mutableRanges(),false));}
            registerBehaviorMovingScene(targetWorld,original,"",cohort.poseTick(),originalSequence,ids.keySet().toArray(String[]::new));leased=true;
            var packets=new ArrayList<Object>();for(var e:ids.entrySet())packets.add(nativePackets.packet(e.getValue(),pages.snapshot(e.getKey())));
            nativePackets.send(player,nativePackets.bundle(packets));
            for(String k:ids.keySet())require(k).viewers.add(player.getUniqueId());
            return new NativeBehaviorMovingPageBridge.Registered(cohort,ids);
        }catch(Exception failure){
            if(leased)releaseMovingScene(targetWorld,original.dimension(),original.sourceLifetime(),original.registrySha256(),original.resourceGenerationSha256(),original.sceneUuid().toString(),"",originalSequence);
            else for(String k:ids.keySet())release(k);
            throw failure;
        }
    }
    void registerBehaviorMovingScene(String targetWorld,NativeMovingSceneCohort.Identity original,String parent,long sourceTick,long sequence,String[] keys){
        behavior(targetWorld).requireMovingSource(original);
        registerMovingScene(targetWorld,original.dimension(),original.sourceLifetime(),original.registrySha256(),original.resourceGenerationSha256(),original.sceneUuid().toString(),parent,sourceTick,sequence,keys);
    }
    long[] publishBehaviorMovingScene(String targetWorld,NativeMovingSceneCohort.Identity original,String parent,
                                      String pack,long priorSequence,long nextSequence,long sourceTick,String[] keys,long[] pageRevisions,int[][] rectangles,byte[][][] bytes)throws Exception{
        behavior(targetWorld).requireMovingSource(original);
        return publishMovingScenes(pack,targetWorld,original.dimension(),original.sourceLifetime(),original.registrySha256(),original.resourceGenerationSha256(),
            new String[]{original.sceneUuid().toString()},new String[]{parent},new long[]{priorSequence},new long[]{nextSequence},
            new long[]{sourceTick},keys,new int[keys.length],pageRevisions,rectangles,bytes);
    }
    long[] publishBehaviorMovingSceneGroup(String targetWorld,String pack,NativeMovingSceneCohort.Identity[] originals,
            long[] prior,long[] next,long[] ticks,String[] keys,int[] slots,long[] revisions,int[][] rectangles,byte[][][] bytes)throws Exception{
        thread();int n=originals.length;
        if(n==0||n>MAX_COHORT||prior.length!=n||next.length!=n||ticks.length!=n)throw new IllegalArgumentException("Original source group extent");
        var first=originals[0];String[] scenes=new String[n],parents=new String[n];
        for(int i=0;i<n;i++){
            var id=originals[i];behavior(targetWorld).requireMovingSource(id);
            if(!first.worldUuid().equals(id.worldUuid())||!first.dimension().equals(id.dimension())||
                !first.sourceLifetime().equals(id.sourceLifetime())||!first.registrySha256().equals(id.registrySha256())||
                first.sourceRegistryStateCount()!=id.sourceRegistryStateCount()||!first.resourceGenerationSha256().equals(id.resourceGenerationSha256())||
                ticks[i]!=ticks[0])throw new IllegalArgumentException("Mixed original scene group source scope/tick");
            scenes[i]=id.sceneUuid().toString();parents[i]="";
        }
        return publishMovingScenes(pack,targetWorld,first.dimension(),first.sourceLifetime(),first.registrySha256(),
            first.resourceGenerationSha256(),scenes,parents,prior,next,ticks,keys,slots,revisions,rectangles,bytes);
    }
    void registerMovingScene(String worldUuid,String dimension,String sourceLifetime,String registrySha,String resourceGeneration,
                             String scene,String parent,long sourceTick,long sequence,String[] keys){
        thread();var id=sceneIdentity(worldUuid,dimension,sourceLifetime,registrySha,resourceGeneration,scene,parent);
        verifyScenePages(id,keys);movingScenes.register(id,List.of(keys),sourceTick,sequence);
    }
    void attachMovingScenePages(String worldUuid,String dimension,String sourceLifetime,String registrySha,String resourceGeneration,
                                String scene,String parent,long sequence,String[] keys){
        thread();var id=sceneIdentity(worldUuid,dimension,sourceLifetime,registrySha,resourceGeneration,scene,parent);
        verifyScenePages(id,keys);movingScenes.attachPages(id,sequence,List.of(keys));
    }

    /**
     * Atomically send original source independent root/sublevel pose page
     * updates. A client renderer may compute hierarchical transforms later;
     * this bridge just validates original source scene membership/time and
     * native page revisions. No geometry or collision is simulated here.
     */
    long[] publishMovingScenes(String packSha1,String worldUuid,String dimension,String sourceLifetime,String registrySha,
                               String resourceGeneration,String[] scenes,String[] parents,long[] priorSequence,long[] nextSequence,
                               long[] sourceTick,String[] keys,int[] pageSceneSlots,long[] pageRevisions,
                               int[][] rectangles,byte[][][] bytes)throws Exception{
        thread();int n=scenes.length;
        if(!pages.packSha1().equals(packSha1)||n==0||n>MAX_COHORT||parents.length!=n||priorSequence.length!=n||
                nextSequence.length!=n||sourceTick.length!=n||pageSceneSlots.length!=keys.length||
                keys.length!=pageRevisions.length||keys.length!=rectangles.length||keys.length!=bytes.length)
            throw new IllegalArgumentException("Original source scene cohort extent/pack");
        List<List<String>> pageKeys=new ArrayList<>(n);for(int i=0;i<n;i++)pageKeys.add(new ArrayList<>());
        for(int i=0;i<keys.length;i++){
            int slot=pageSceneSlots[i];if(slot<0||slot>=n)throw new IllegalArgumentException("Native source scene slot");
            pageKeys.get(slot).add(keys[i]);
        }
        List<NativeMovingSceneLifecycle.Frame> frames=new ArrayList<>(n);
        for(int i=0;i<n;i++){
            var id=sceneIdentity(worldUuid,dimension,sourceLifetime,registrySha,resourceGeneration,scenes[i],parents[i]);
            verifyScenePages(id,pageKeys.get(i).toArray(String[]::new));
            frames.add(new NativeMovingSceneLifecycle.Frame(id,priorSequence[i],nextSequence[i],sourceTick[i],pageKeys.get(i)));
        }
        var plan=movingScenes.prepare(frames);
        try{
            long[] ack=publishSparseInternal(packSha1,keys,pageRevisions,rectangles,bytes);
            movingScenes.commit(plan);return ack;
        }catch(Exception failure){movingScenes.abort(plan);throw failure;}
    }
    void reparentMovingScene(String worldUuid,String dimension,String sourceLifetime,String registrySha,String resourceGeneration,
                             String scene,String parent,String nextParent,long expectedSequence,long nextSequence,long tick){
        thread();var id=sceneIdentity(worldUuid,dimension,sourceLifetime,registrySha,resourceGeneration,scene,parent);
        movingScenes.reparent(id,nextParent,expectedSequence,nextSequence,tick);
    }
    void releaseMovingScene(String worldUuid,String dimension,String sourceLifetime,String registrySha,String resourceGeneration,
                            String scene,String parent,long sequence){
        thread();var id=sceneIdentity(worldUuid,dimension,sourceLifetime,registrySha,resourceGeneration,scene,parent);
        for(String key:movingScenes.release(id,sequence))release(key);
    }

    /** Bind an actual compiler-authorized original raw source tile to its existing stable map. */
    void bindRawTile(String key, String worldUuid, String dimension, String sourceLifetime, String registrySha,
                     int registryCount, String resourceGenerationSha, byte[] palette, int[] mutableRanges,
                     String staticBankSha, String[] channelNames, int[][] channelSpecs) {
        thread();
        BoundPage p = require(key);
        if (!p.world.getUID().toString().equals(worldUuid) || !p.world.getKey().toString().equals(dimension)
                || movingScenes.ownsPage(key) || rawTiles.containsKey(key) || channelNames.length != channelSpecs.length || channelNames.length > 64) {
            throw new IllegalArgumentException("Native raw tile world/source/channel binding");
        }
        var id = new NativeRawTileEncoder.Identity(worldUuid, dimension, sourceLifetime, registrySha,
                registryCount, resourceGenerationSha, key);
        List<NativeRawTileEncoder.Channel> channels = new ArrayList<>();
        for(int i=0;i<channelNames.length;i++){
            int[] spec=channelSpecs[i];
            if(spec.length!=6)throw new IllegalArgumentException("Native raw channel spec");
            channels.add(new NativeRawTileEncoder.Channel(channelNames[i],spec[0],spec[1],spec[2],spec[3],spec[4],spec[5]));
        }
        var tile = new NativeRawTileEncoder(id, pages.snapshot(key).colors(), palette, mutableRanges,
                staticBankSha, channels, pages.revision(key));
        rawTiles.put(key, tile);
        indexTile(key,p.world,tile.extent());
    }

    /**
     * New immutable source program bank is needed (e.g. original new state not
     * resident or optical dictionary full). Verify new bank against the same
     * compiler source identity; replace exactly one native map generation
     * atomically. No pack reload or frame/carrier recreation.
     */
    long rebindRawTile(String expectedPackSha1,String key,String worldUuid,String dimension,
                      String sourceLifetime,String registrySha,int registryCount,String resourceGenerationSha,
                      long expectedRevision,byte[] newPage,byte[] palette,int[] mutableRanges,
                      String staticBankSha,String[] channelNames,int[][] channelSpecs)throws Exception {
        thread();BoundPage p=require(key);
        NativeRawTileEncoder old=rawTiles.get(key);
        if(old==null||old.transportRevision()!=expectedRevision||pages.revision(key)!=expectedRevision
                ||!p.world.getUID().toString().equals(worldUuid)||!p.world.getKey().toString().equals(dimension)
                ||channelNames.length!=channelSpecs.length||channelNames.length>64)
            throw new IllegalArgumentException("Native raw tile rebind authority/revision");
        var identity=new NativeRawTileEncoder.Identity(worldUuid,dimension,sourceLifetime,registrySha,
                registryCount,resourceGenerationSha,key);
        if(!old.identity().equals(identity))throw new IllegalArgumentException("Original source resource generation mismatch");
        List<NativeRawTileEncoder.Channel> channels=new ArrayList<>();
        for(int i=0;i<channelNames.length;i++){
            int[] spec=channelSpecs[i];if(spec.length!=6)throw new IllegalArgumentException("Native raw channel spec");
            channels.add(new NativeRawTileEncoder.Channel(channelNames[i],spec[0],spec[1],spec[2],spec[3],spec[4],spec[5]));
        }
        // Constructor authenticates the immutable new source bank, dictionary,
        // native palette, header and every source raw channel before sending.
        var next=new NativeRawTileEncoder(identity,newPage,palette,mutableRanges,staticBankSha,channels,expectedRevision+1);
        if(next.sourceEpoch()<=old.sourceEpoch())throw new IllegalArgumentException("New source bank epoch must advance");
        if(!next.extent().equals(old.extent()))throw new IllegalArgumentException("Changed tile extent requires explicit new logical tile");
        long rev=pages.replaceVerifiedProgram(expectedPackSha1,key,expectedRevision,newPage,mutableRanges,this::sendCohort);
        if(rev!=next.transportRevision())throw new IllegalStateException("Native program rebind acknowledgement");
        rawTiles.put(key,next);
        return rev;
    }

    /**
     * Live event path. Raw fields come from the original source authority:
     * x,y,z,state+1,sky,block,lightBlock,emission,flags,shadeBrightness raw bits.
     * Each page encoder prepares exact changed native symbols; commit only
     * after the actual stable native map cohort acknowledges all revisions.
     */
    String publishRawTiles(String packSha1,String worldUuid,String dimension,String sourceLifetime,String registrySha,
                           int registryCount,String resourceGenerationSha,String[] keys,long[] priorEpochs,long[] nextEpochs,
                           int[][][] rows,String[][] channelNames,long[][][] rawChannelWords) throws Exception {
        thread();
        int n=keys.length;
        if(n==0||n>MAX_COHORT||priorEpochs.length!=n||nextEpochs.length!=n||rows.length!=n
                ||channelNames.length!=n||rawChannelWords.length!=n)throw new IllegalArgumentException("Native source tile cohort extent");
        var planned=new ArrayList<NativeRawTileEncoder.Plan>();
        var tiles=new ArrayList<NativeRawTileEncoder>();
        long[] revisions=new long[n];int[][] rects=new int[n][];byte[][][] values=new byte[n][][];
        Set<String> seen=new HashSet<>();
        try {
            for(int i=0;i<n;i++){
                if(!seen.add(keys[i])||rows[i].length>16384||channelNames[i].length!=rawChannelWords[i].length||channelNames[i].length>64)
                    throw new IllegalArgumentException("Native source tile cells/channels");
                var tile=rawTiles.get(keys[i]);if(tile==null)throw new IllegalArgumentException("Unknown authenticated native raw tile");
                var identity=new NativeRawTileEncoder.Identity(worldUuid,dimension,sourceLifetime,registrySha,registryCount,resourceGenerationSha,keys[i]);
                List<NativeRawTileEncoder.CellUpdate> cells=new ArrayList<>(rows[i].length);
                for(int[] r:rows[i]){
                    if(r.length!=10)throw new IllegalArgumentException("Original source optical row extent");
                    cells.add(new NativeRawTileEncoder.CellUpdate(new NativeRawTileEncoder.Pos(r[0],r[1],r[2]),
                            new NativeRawTileEncoder.Cell(r[3],r[4],r[5],r[6],r[7],r[8],r[9])));
                }
                List<NativeRawTileEncoder.ChannelUpdate> inputs=new ArrayList<>(channelNames[i].length);
                for(int j=0;j<channelNames[i].length;j++)inputs.add(new NativeRawTileEncoder.ChannelUpdate(channelNames[i][j],rawChannelWords[i][j]));
                var plan=tile.prepare(identity,priorEpochs[i],nextEpochs[i],cells,inputs);
                tiles.add(tile);planned.add(plan);revisions[i]=plan.expectedTransportRevision();
                rects[i]=plan.rectangles();values[i]=plan.rawRectangles();
            }
            long[] actual=publishSparseInternal(packSha1,keys,revisions,rects,values);
            var out=new com.google.gson.JsonObject();out.addProperty("schema","cim-native-source-tile-cohort-v1");
            var result=new com.google.gson.JsonArray();var unbound=new com.google.gson.JsonArray();
            for(int i=0;i<n;i++){
                var plan=planned.get(i);var tile=tiles.get(i);tile.commit(plan,actual[i]);
                var row=new com.google.gson.JsonObject();row.addProperty("key",keys[i]);row.addProperty("mapId",pages.mapId(keys[i]));
                row.addProperty("sourceEpoch",plan.nextSourceEpoch());row.addProperty("transportRevision",actual[i]);
                row.addProperty("changedNativeBytes",plan.changedNativeBytes());row.addProperty("rectangles",plan.rectangleCount());result.add(row);
                for(var gap:plan.unboundRoots()){
                    var g=new com.google.gson.JsonObject();g.addProperty("key",keys[i]);g.addProperty("x",gap.position().x());
                    g.addProperty("y",gap.position().y());g.addProperty("z",gap.position().z());g.addProperty("statePlusOne",gap.rawSourceStatePlusOne());unbound.add(g);
                }
            }
            out.add("pages",result);out.add("unboundRoots",unbound);return out.toString();
        } catch(Exception failure) {
            // Any not-yet-committed encoder plan is rolled back. If a hardware
            // transport was already accepted and a later invariant fails,
            // its encoder must be rebound before publishing any more input.
            for(int i=0;i<planned.size();i++){
                try{tiles.get(i).abort(planned.get(i));}catch(RuntimeException ignored){}
                if(pages.revision(keys[i])!=tiles.get(i).transportRevision()){
                    rawTiles.remove(keys[i]);unindexTile(keys[i],require(keys[i]).world);
                }
            }
            throw failure;
        }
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
        thread();if(movingScenes.ownsPage(key))throw new IllegalStateException("Release original source scene before its pages");
        String actor=compactActorPageGroups.get(key);if(actor!=null){releaseCompactActorCohort(actor);return;}
        rawTiles.remove(key);compactBanks.remove(key); BoundPage p = bound.remove(key);
        if (p != null) {
            unindexTile(key,p.world);
            for (ItemFrame f : p.carriers.values()) f.remove();
        }
        pages.remove(key);
    }
    void close() {
        behaviorPumps.values().forEach(NativeBehaviorSourcePump::close);behaviorPumps.clear();behaviorSources.clear();privateActors.values().forEach(dev.cim.hud.NativeMenuAsyncActor::close);privateActors.clear();privateMenuIO.shutdown();privateMenus.values().forEach(dev.cim.hud.NativeMenuCohortProjection::close);privateMenus.clear();
        thread();liveRawNeighborEvents.close();movingScenes.close();
        for (String key : List.copyOf(bound.keySet())) release(key);
        for(UUID uuid:List.copyOf(ownedGuiEffects.keySet()))releaseGuiEffectIfOwned(uuid);
        ready.clear(); offered.clear(); catalogBindings.clear(); dirty.close(); activeRawTileChunks.clear(); tileChunkKeys.clear();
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
