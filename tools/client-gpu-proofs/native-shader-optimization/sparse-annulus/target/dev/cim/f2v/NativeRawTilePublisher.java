package dev.cim.f2v;

import java.util.*;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData.MapPatch;
import net.minecraft.world.phys.Vec3;

/** Bounded, opt-in per-recipient native raw-map transport. It never changes
 * physical source blocks, collision, original display transforms or saved NBT.
 * Controller must prove current source field + actual carrier identities and
 * actual camera/tracking/selection envelope. No automatic owner activation.
 * Initial valid-tag staged page is transparent. Native bundle activates page
 * + removes old display IDs; Paper hide then synchronizes server tracking.
 * Fallback restores tracked legacy first, then removes raw (no blank gap;
 * actual atomic restoration/selection/third-person remain runtime gates). */
final class NativeRawTilePublisher implements AutoCloseable {
    static final int PAGE=16384,VISIBILITY=143,MAX_SLOTS=256,MAX_VIEW_TILES=NativeFarPacketMapRelay.MAX_TILES,MAX_LEGACY=512;
    interface Authority {
        boolean exactCurrent(Player viewer,OwnerRawPagePlanner.TilePage page);
        boolean cameraAndPickingProven(Player viewer);
        boolean clientLightProfileProven(Player viewer);
        boolean exactBatchCurrent(Player viewer,UUID sourceSession,long committedEditSequence,List<OwnerRawPagePlanner.TilePage> affectedPages);
        boolean exactCommittedFastBatch(Player viewer,FastRawBatchPlanner.Batch batch);
        boolean exactInitialFastState(Player viewer,FastRawBatchPlanner.FastTilePage fast);
        boolean exactLateLegacy(Player viewer,FastRawBatchPlanner.FastTilePage fast,int entityId,UUID uuid);
        /** Only actual current source/physical legacy render representations,
         * never reveal obsolete display merely because its old UUID survives.
         * Null = not ready, caller must obtain fallback before intentional pop. */
        Map<Integer,UUID> ensureCurrentFallback(Player viewer,FastRawBatchPlanner.FastTilePage fast);
    }
    record Outcome(boolean ok,String reason){static Outcome yes(){return new Outcome(true,"");}static Outcome no(String x){return new Outcome(false,x);}}
    private final Plugin plugin;
    private final OwnerRawPagePlanner planner;
    private final Authority authority;
    private final Map<UUID,Viewer> viewers=new HashMap<>();
    private final Map<UUID,ArrayDeque<Slot>> reusable=new HashMap<>();
    private int allocated;
    private final org.bukkit.event.Listener faceSafetyListener;
    private final java.util.concurrent.ThreadPoolExecutor evidenceWriter=new java.util.concurrent.ThreadPoolExecutor(
        1,1,0,java.util.concurrent.TimeUnit.MILLISECONDS,new java.util.concurrent.ArrayBlockingQueue<>(64),
        r->{var th=new Thread(r,"CIM-private-packet-evidence");th.setDaemon(true);return th;},new java.util.concurrent.ThreadPoolExecutor.AbortPolicy());

    private record Slot(MapId id,MapItemSavedData data,ServerLevel world){}
    private static class Viewer{
        final Player player;final ServerLevel world;final UUID worldId;
        final NativeFarPacketMapRelay far;
        final Map<OwnerRawTileGate.Tile,Binding> tiles=new LinkedHashMap<>();
        final Map<MapId,Slot> extraPieceSlots=new LinkedHashMap<>();
        int ax,ay,az; UUID lastBatchSession; long lastBatchSequence=-1; UUID fastSession; long fastSequence=-1;
        Viewer(Player p,ServerLevel w){player=p;world=w;worldId=p.getWorld().getUID();far=new NativeFarPacketMapRelay(p);}
    }
    private static class Binding{
        final Slot slot;
        OwnerRawPagePlanner.TilePage page;FastRawBatchPlanner.FastTilePage fast;byte[] published;boolean active;
        Map<Integer,UUID> hidden=Map.of();
        Binding(Slot s,OwnerRawPagePlanner.TilePage p,byte[] b){slot=s;page=p;published=b.clone();}
    }
    NativeRawTilePublisher(Plugin plugin,OwnerRawPagePlanner planner,Authority authority){this.plugin=Objects.requireNonNull(plugin);this.planner=Objects.requireNonNull(planner);this.authority=Objects.requireNonNull(authority);if(Boolean.getBoolean("cim.rawRendererPrivateTrial")&&System.getProperty("cim.rawTrialPacketEvidence")!=null)evidenceWriter.prestartCoreThread();
        if(Boolean.getBoolean("cim.rawRendererPrivateTrial")&&Boolean.getBoolean("cim.rawTrialSparseFaces")){
            faceSafetyListener=new org.bukkit.event.Listener(){
                @org.bukkit.event.EventHandler(priority=org.bukkit.event.EventPriority.LOWEST) public void beforeTeleport(org.bukkit.event.player.PlayerTeleportEvent e){if(!suspendFaces(e.getPlayer()))e.setCancelled(true);}
                @org.bukkit.event.EventHandler(priority=org.bukkit.event.EventPriority.LOWEST) public void beforeGameMode(org.bukkit.event.player.PlayerGameModeChangeEvent e){if(!suspendFaces(e.getPlayer()))e.setCancelled(true);}
                @org.bukkit.event.EventHandler(priority=org.bukkit.event.EventPriority.LOWEST) public void beforeVehicle(org.bukkit.event.vehicle.VehicleEnterEvent e){if(e.getEntered() instanceof Player p&&!suspendFaces(p))e.setCancelled(true);}
                @org.bukkit.event.EventHandler(priority=org.bukkit.event.EventPriority.LOWEST) public void beforeFlight(org.bukkit.event.player.PlayerToggleFlightEvent e){if(e.isFlying()&&!suspendFaces(e.getPlayer()))e.setCancelled(true);}
                @org.bukkit.event.EventHandler(priority=org.bukkit.event.EventPriority.LOWEST) public void beforeGlide(org.bukkit.event.entity.EntityToggleGlideEvent e){if(e.isGliding()&&e.getEntity() instanceof Player p&&!suspendFaces(p))e.setCancelled(true);}
                @org.bukkit.event.EventHandler(priority=org.bukkit.event.EventPriority.LOWEST) public void beforeVelocity(org.bukkit.event.player.PlayerVelocityEvent e){if(e.getVelocity().lengthSquared()>1.25*1.25&&!suspendFaces(e.getPlayer()))e.setCancelled(true);}
                @org.bukkit.event.EventHandler(priority=org.bukkit.event.EventPriority.LOWEST) public void beforeFastMove(org.bukkit.event.player.PlayerMoveEvent e){if(e instanceof org.bukkit.event.player.PlayerTeleportEvent||e.getTo()==null)return;if(e.getFrom().getWorld()!=e.getTo().getWorld()||e.getFrom().distanceSquared(e.getTo())>1.25*1.25){if(!suspendFaces(e.getPlayer()))e.setCancelled(true);}}
            };Bukkit.getPluginManager().registerEvents(faceSafetyListener,plugin);
        }else faceSafetyListener=null;
    }
    private boolean suspendFaces(Player p){Viewer v=viewers.get(p.getUniqueId());return v==null||v.player!=p||v.far.suspendFaces();}
    private static void main(){if(!Bukkit.isPrimaryThread())throw new IllegalStateException("raw publisher main thread only");}
    private static ServerLevel level(Player p){return ((CraftWorld)p.getWorld()).getHandle();}
    private static net.minecraft.server.network.ServerGamePacketListenerImpl connection(Player p){return ((CraftPlayer)p).getHandle().connection;}
    private boolean ready(Player p,OwnerRawPagePlanner.TilePage page){
        return p.isOnline()&&NativePackSingleLedger.rawReady(p)&&p.getWorld().getUID().equals(page.tile().world())&&authority.cameraAndPickingProven(p)&&authority.clientLightProfileProven(p)&&authority.exactCurrent(p,page);
    }
    private static boolean currentEntity(Viewer v,int id,UUID uuid){
        var e=v.world.getEntity(id);return e instanceof net.minecraft.world.entity.Display.ItemDisplay&&e.getUUID().equals(uuid)&&e.isAlive()&&e.getBukkitEntity().isValid();
    }
    private static org.bukkit.entity.Entity entity(Viewer v,int id,UUID uuid){return currentEntity(v,id,uuid)?v.world.getEntity(id).getBukkitEntity():null;}
    private static boolean paired(Player p,org.bukkit.entity.Entity e){return e.isValid()&&p.canSee(e)&&e.getTrackedBy().contains(p);}
    private static void nonPersistent(net.minecraft.world.entity.Entity e){
        e.persist=false;e.setInvisible(true);e.getBukkitEntity().setInvulnerable(true);e.setNoGravity(true);e.setSilent(true);
        e.getBukkitEntity().setVisibleByDefault(false);
    }
    private Slot acquire(Viewer v){
        var q=reusable.computeIfAbsent(v.worldId,x->new ArrayDeque<>());
        while(!q.isEmpty()){Slot s=q.removeFirst();if(s.world==v.world)return s;}
        if(allocated>=MAX_SLOTS)throw new IllegalStateException("native map slot cap; retain legacy");
        MapId id=v.world.getFreeMapId();var data=MapItemSavedData.createFresh(v.ax,v.az,(byte)0,false,false,v.world.dimension());data.locked=true;data.trackingPosition=false;v.world.setMapData(id,data);allocated++;
        return new Slot(id,data,v.world);
    }
    private void free(Viewer v,Slot s){reusable.computeIfAbsent(v.worldId,x->new ArrayDeque<>()).addLast(s);}
    private static void sync(Slot s,byte[] b){
        if(b.length!=PAGE)throw new IllegalArgumentException("complete native map page");
        for(int i=0;i<PAGE;i++)if(s.data.colors[i]!=b[i])s.data.setColor(i%128,i/128,b[i]);
        if(!Arrays.equals(s.data.colors,b))throw new IllegalStateException("native map storage diverged");
    }
    // Private QA only: actual sent map content, exact symbol/native bytes and send-clock receipt.
    private void diagnostic(Binding binding,OwnerRawPagePlanner.TilePage page,byte[] nativeBytes,String label){
        if(!Boolean.getBoolean("cim.rawRendererPrivateTrial"))return;String path=System.getProperty("cim.rawTrialPacketEvidence");if(path==null)return;
        long ms=System.currentTimeMillis();String base=label+"-"+binding.slot.id.id()+"-"+ms;
        byte[] nativeCopy=nativeBytes.clone(),symbolsCopy=page.page().symbols().clone();
        plugin.getLogger().info("CIM_RAW_TRIAL_PACKET_EVIDENCE label="+label+" map="+binding.slot.id.id()+" sentMs="+ms+" tile="+page.tile());
        try{evidenceWriter.execute(()->{
            try{var dir=java.nio.file.Path.of(path);java.nio.file.Files.createDirectories(dir);
                java.nio.file.Files.write(dir.resolve(base+".native"),nativeCopy);
                java.nio.file.Files.write(dir.resolve(base+".symbols"),symbolsCopy);
            }catch(java.io.IOException e){plugin.getLogger().warning("raw diagnostic write refused "+e);}
        });}catch(java.util.concurrent.RejectedExecutionException e){plugin.getLogger().warning("raw diagnostic queue full; no gameplay work blocked");}
    }
    static MapPatch diff(byte[] a,byte[] b){
        if(a.length!=PAGE||b.length!=PAGE)throw new IllegalArgumentException("map extent");
        int x0=128,y0=128,x1=-1,y1=-1;for(int i=0;i<PAGE;i++)if(a[i]!=b[i]){int x=i&127,y=i>>7;x0=Math.min(x,x0);x1=Math.max(x,x1);y0=Math.min(y,y0);y1=Math.max(y,y1);}
        if(x1<0)return null;int w=x1-x0+1,h=y1-y0+1;byte[] p=new byte[w*h];for(int y=0;y<h;y++)System.arraycopy(b,(y0+y)*128+x0,p,y*w,w);return new MapPatch(x0,y0,w,h,p);
    }
    static ClientboundMapItemDataPacket packet(MapId id,MapPatch patch){return new ClientboundMapItemDataPacket(id,(byte)0,true,Optional.empty(),Optional.of(patch));}
    static ClientboundBundlePacket handoff(MapId id,MapPatch patch,int[] remove){
        var packets=new ArrayList<Packet<? super ClientGamePacketListener>>();if(patch!=null)packets.add(packet(id,patch));if(remove.length>0)packets.add(new ClientboundRemoveEntitiesPacket(remove));
        if(packets.isEmpty())throw new IllegalArgumentException("empty handoff bundle");return new ClientboundBundlePacket(packets);
    }
    static ClientboundBundlePacket wireHandoff(MapId id,List<MapPatch> patches,int[] remove){
        var packets=new ArrayList<Packet<? super ClientGamePacketListener>>();for(var p:patches)packets.add(packet(id,p));if(remove.length>0)packets.add(new ClientboundRemoveEntitiesPacket(remove));
        if(packets.isEmpty())throw new IllegalArgumentException("empty wire handoff");return new ClientboundBundlePacket(packets);
    }
    private static ClientboundBundlePacket transportHandoff(List<Packet<? super ClientGamePacketListener>> source,int[] remove){
        var packets=new ArrayList<Packet<? super ClientGamePacketListener>>(source);if(remove.length>0)packets.add(new ClientboundRemoveEntitiesPacket(remove));if(packets.isEmpty())throw new IllegalArgumentException("empty transport handoff");return new ClientboundBundlePacket(packets);
    }
    private Viewer viewer(Player p){
        Viewer v=viewers.get(p.getUniqueId());if(v!=null&&(v.player!=p||v.world!=level(p))){release(v);viewers.remove(p.getUniqueId());v=null;}
        if(v==null){v=new Viewer(p,level(p));var eye=p.getEyeLocation();v.ax=(int)Math.floor(eye.getX());v.ay=(int)Math.floor(eye.getY());v.az=(int)Math.floor(eye.getZ());
            Viewer exact=v;v.far.extraMaps(new NativeFarPacketMapRelay.ExtraMaps(){
                public MapId acquire(){Slot s=NativeRawTilePublisher.this.acquire(exact);if(exact.extraPieceSlots.putIfAbsent(s.id,s)!=null)throw new IllegalStateException("duplicate piece map slot");return s.id;}
                public void sync(MapId id,byte[] canonical){Slot s=exact.extraPieceSlots.get(id);if(s==null)throw new IllegalStateException("missing canonical piece slot");NativeRawTilePublisher.sync(s,canonical);}
                public void release(MapId id){Slot s=exact.extraPieceSlots.remove(id);if(s==null)throw new IllegalStateException("piece map slot already retired");NativeRawTilePublisher.this.free(exact,s);}
            });viewers.put(p.getUniqueId(),v);}
        return v;
    }
    private boolean paired(Viewer v,Binding b){
        return v.player.isOnline()&&v.player.getWorld().getUID().equals(v.worldId)&&v.far.contains(b.slot.id)&&v.far.noPhysicalEntities()&&v.far.minActualReachDistance()>6.5;
    }
    Outcome stage(Player p,OwnerRawPagePlanner.TilePage page){
        main();if(!ready(p,page))return Outcome.no("exact recipient/source/camera proof missing");
        Viewer v=viewer(p);if(v.tiles.containsKey(page.tile())||v.tiles.size()>=MAX_VIEW_TILES||page.legacy().size()>MAX_LEGACY)return Outcome.no("raw stage capacity/identity");
        for(var e:page.legacy().entrySet()){var ent=entity(v,e.getKey(),e.getValue());if(ent==null||!paired(p,ent))return Outcome.no("legacy current pairing/identity missing");}
        Binding b=null;
        try{
            byte[] staged=planner.stagedNative(page);if(staged[VISIBILITY]!=planner.visibilityNative(false))throw new IllegalStateException("transparent staging byte");
            b=new Binding(acquire(v),page,staged);v.tiles.put(page.tile(),b);
            sync(b.slot,staged);
            if(!v.far.addStaged(b.slot.id,page.page().symbols(),staged,new MapPatch(0,0,128,128,staged.clone())))throw new IllegalStateException("packet-only far relay stage refused");return Outcome.yes();
        }catch(RuntimeException invalid){if(b!=null)fallback(v,b);return Outcome.no("raw stage refused: "+invalid);}
    }
    Outcome activate(Player p,OwnerRawTileGate.Tile tile){
        main();Viewer v=viewers.get(p.getUniqueId());if(v==null||v.player!=p)return Outcome.no("no recipient");Binding b=v.tiles.get(tile);if(b==null||b.active)return Outcome.no("no staged tile");
        if(!ready(p,b.page)||!paired(v,b)){fallback(v,b);return Outcome.no("recipient/source/relay revalidation failed");}
        var legacy=new ArrayList<org.bukkit.entity.Entity>();for(var e:b.page.legacy().entrySet()){var ent=entity(v,e.getKey(),e.getValue());if(ent==null||!paired(p,ent)){fallback(v,b);return Outcome.no("legacy revalidation failed");}legacy.add(ent);}
        try{
            byte[] active=b.page.nativePacked();if(active[VISIBILITY]!=planner.visibilityNative(true))throw new IllegalStateException("active visibility byte");
            MapPatch patch=diff(b.published,active);if(patch==null||patch.mapColors().length!=1)throw new IllegalStateException("activation not exactly one byte");
            int[] remove=legacy.stream().mapToInt(org.bukkit.entity.Entity::getEntityId).toArray();
            var wire=v.far.prepareWire(b.slot.id,b.page.page().symbols(),active,patch);sync(b.slot,active);connection(p).send(transportHandoff(v.far.packets(b.slot.id,wire),remove));v.far.commitWire(b.slot.id,wire);diagnostic(b,b.page,active,"initial");
            b.hidden=Map.copyOf(b.page.legacy());b.active=true;b.published=active;
            // Native bundle already handed off client visuals; sync Paper
            // recipient tracking immediately so it cannot re-show old display.
            for(var e:legacy)p.hideEntity(plugin,e);
            return Outcome.yes();
        }catch(RuntimeException invalid){fallback(v,b);return Outcome.no("raw activation refused: "+invalid);}
    }
    Outcome update(Player p,OwnerRawPagePlanner.TilePage page){
        main();Viewer v=viewers.get(p.getUniqueId());if(v==null||v.player!=p)return Outcome.no("no viewer");Binding b=v.tiles.get(page.tile());if(b==null||!b.active)return Outcome.no("no active tile");
        if(!ready(p,page)||!paired(v,b)||!b.page.sourceSession().equals(page.sourceSession())||page.epoch()<b.page.epoch()){fallback(v,b);return Outcome.no("raw update identity");}
        for(var e:b.page.revisions().entrySet()){var rev=page.revisions().get(e.getKey());if(rev==null||rev.state()<e.getValue().state()||rev.light()<e.getValue().light()){fallback(v,b);return Outcome.no("stale raw source revision");}}
        // New visuals can join in same atomic map/remove bundle. Existing
        // physical legacy displays that leave eligibility require fallback
        // (never hide a still-valid original display with no client geometry).
        var added=new ArrayList<org.bukkit.entity.Entity>();for(var e:page.legacy().entrySet()){
            var existing=b.hidden.get(e.getKey());if(existing!=null){if(!existing.equals(e.getValue())||!currentEntity(v,e.getKey(),e.getValue())){fallback(v,b);return Outcome.no("legacy incarnation changed");}}
            else{var ent=entity(v,e.getKey(),e.getValue());if(ent==null||!paired(p,ent)){fallback(v,b);return Outcome.no("new legacy pairing missing");}added.add(ent);}
        }
        for(var e:b.hidden.entrySet())if(!page.legacy().containsKey(e.getKey())&&currentEntity(v,e.getKey(),e.getValue())){fallback(v,b);return Outcome.no("still-valid old display needs fallback");}
        try{
            byte[] bytes=page.nativePacked();if(bytes[VISIBILITY]!=planner.visibilityNative(true))throw new IllegalStateException("inactive update page");MapPatch patch=diff(b.published,bytes);
            int[] remove=added.stream().mapToInt(org.bukkit.entity.Entity::getEntityId).toArray();
            var wire=v.far.prepareWire(b.slot.id,page.page().symbols(),bytes,patch);var outbound=v.far.packets(b.slot.id,wire);if(!outbound.isEmpty()||remove.length>0){sync(b.slot,bytes);connection(p).send(transportHandoff(outbound,remove));}v.far.commitWire(b.slot.id,wire);
            b.page=page;b.hidden=Map.copyOf(page.legacy());b.published=bytes;for(var e:added)p.hideEntity(plugin,e);
            return Outcome.yes();
        }catch(RuntimeException invalid){fallback(v,b);return Outcome.no("raw update refused: "+invalid);}
    }
    private record PreparedUpdate(Binding binding,OwnerRawPagePlanner.TilePage page,byte[] nativeBytes,MapPatch patch,List<org.bukkit.entity.Entity> added){}
    /** All affected core/halo tile patches for ONE genuine authoritative edit.
     * Prepare every page, revalidate actual source/physical identity, then
     * send one native bundle. No per-neighbor source renderer call or partial
     * visible batch. Controller must prove exact affected tile set and source
     * commit sequence; packets carry only raw context data. The separate
     * fast-edit/light provisional certificate is not yet a TilePage proof. */
    Outcome updateBatch(Player p,UUID sourceSession,long committedEditSequence,List<OwnerRawPagePlanner.TilePage> pages){
        main();Viewer v=viewers.get(p.getUniqueId());
        if(v==null||v.player!=p||pages.isEmpty()||pages.size()>MAX_VIEW_TILES||committedEditSequence<0||sourceSession==null)return Outcome.no("no verified batch recipient");
        if(v.lastBatchSession!=null&&(!v.lastBatchSession.equals(sourceSession)||committedEditSequence<=v.lastBatchSequence))return Outcome.no("stale raw edit batch");
        pages=List.copyOf(pages);var affected=new ArrayList<Binding>();var prepared=new ArrayList<PreparedUpdate>();var keys=new HashSet<OwnerRawTileGate.Tile>();
        try{
            if(!authority.exactBatchCurrent(p,sourceSession,committedEditSequence,pages))throw new IllegalStateException("actual committed edit/envelope proof missing");
            var remove=new LinkedHashMap<Integer,UUID>();
            for(var page:pages){
                if(!keys.add(page.tile())||!page.sourceSession().equals(sourceSession)||!ready(p,page))throw new IllegalStateException("batch source/tile identity mismatch");
                Binding b=v.tiles.get(page.tile());if(b==null||!b.active)throw new IllegalStateException("affected tile not active");affected.add(b);
                if(!paired(v,b)||!b.page.sourceSession().equals(page.sourceSession())||page.epoch()<b.page.epoch())throw new IllegalStateException("affected receiver stale");
                for(var e:b.page.revisions().entrySet()){var r=page.revisions().get(e.getKey());if(r==null||r.state()<e.getValue().state()||r.light()<e.getValue().light())throw new IllegalStateException("older source field");}
                var added=new ArrayList<org.bukkit.entity.Entity>();
                for(var e:page.legacy().entrySet()){
                    var old=b.hidden.get(e.getKey());if(old!=null){if(!old.equals(e.getValue())||!currentEntity(v,e.getKey(),e.getValue()))throw new IllegalStateException("legacy incarnation changed");}
                    else{var ent=entity(v,e.getKey(),e.getValue());if(ent==null||!paired(p,ent))throw new IllegalStateException("new original display pairing missing");
                        UUID prior=remove.putIfAbsent(e.getKey(),e.getValue());if(prior!=null&&!prior.equals(e.getValue()))throw new IllegalStateException("conflicting display identity");added.add(ent);}
                }
                for(var e:b.hidden.entrySet())if(!page.legacy().containsKey(e.getKey())&&currentEntity(v,e.getKey(),e.getValue()))throw new IllegalStateException("retained old display must be restored first");
                byte[] bytes=page.nativePacked();if(bytes[VISIBILITY]!=planner.visibilityNative(true))throw new IllegalStateException("batch inactive page");
                prepared.add(new PreparedUpdate(b,page,bytes,diff(b.published,bytes),List.copyOf(added)));
            }
            if(!authority.exactBatchCurrent(p,sourceSession,committedEditSequence,pages))throw new IllegalStateException("source batch changed before send");
            var packets=new ArrayList<Packet<? super ClientGamePacketListener>>();
            var wires=new LinkedHashMap<MapId,NativeFarPacketMapRelay.WireUpdate>();
            for(var u:prepared){var wire=v.far.prepareWire(u.binding.slot.id,u.page.page().symbols(),u.nativeBytes,u.patch);wires.put(u.binding.slot.id,wire);if(u.patch!=null)sync(u.binding.slot,u.nativeBytes);packets.addAll(v.far.packets(u.binding.slot.id,wire));}
            if(!remove.isEmpty())packets.add(new ClientboundRemoveEntitiesPacket(remove.keySet().stream().mapToInt(Integer::intValue).toArray()));
            if(!packets.isEmpty())connection(p).send(new ClientboundBundlePacket(packets));for(var e:wires.entrySet())v.far.commitWire(e.getKey(),e.getValue());
            // Commit receipt only after the actual native bundle enqueue.
            for(var u:prepared){u.binding.page=u.page;u.binding.hidden=Map.copyOf(u.page.legacy());u.binding.published=u.nativeBytes.clone();for(var e:u.added)p.hideEntity(plugin,e);}
            v.lastBatchSession=sourceSession;v.lastBatchSequence=committedEditSequence;
            return Outcome.yes();
        }catch(RuntimeException refused){
            // Preserve all old visuals for the whole affected group; do not
            // leave neighboring raw tiles with mismatched generations.
            for(var page:pages){var b=v.tiles.get(page.tile());if(b!=null&&!affected.contains(b))affected.add(b);}
            for(var b:affected)if(v.tiles.containsValue(b))fallback(v,b);
            return Outcome.no("native raw batch refused: "+refused);
        }
    }
    Outcome bindInitialFastState(Player p,FastRawBatchPlanner.FastTilePage fast){
        main();Viewer v=viewers.get(p.getUniqueId());if(v==null||v.player!=p)return Outcome.no("no recipient");Binding b=v.tiles.get(fast.encoded().tile());
        if(b==null||!b.active||b.fast!=null||fast.lighting()!=FastRawBatchPlanner.Lighting.EXACT||!Arrays.equals(b.published,fast.encoded().nativePacked())||
           !authority.exactInitialFastState(p,fast))return Outcome.no("initial fast state not exact/current");
        b.fast=fast;return Outcome.yes();
    }
    private record PreparedFast(Binding binding,FastRawBatchPlanner.FastTilePage next,byte[] nativeBytes,MapPatch patch,List<org.bukkit.entity.Entity> added){}
    /** Fast state/light batch from a separate committed gameplay authority;
     * never treat provisional source light as new exact source-render receipt.
     * Raw-only facts do not require or fabricate a delayed legacy UUID.
     * All map edits for this committed cohort are one native packet bundle. */
    Outcome publishCommittedFastBatch(Player p,FastRawBatchPlanner.Batch batch,long nativeTick){
        main();Viewer v=viewers.get(p.getUniqueId());
        if(v==null||v.player!=p||!batch.eligible()||!NativePackSingleLedger.rawReady(p)||!authority.cameraAndPickingProven(p)||!authority.clientLightProfileProven(p))return Outcome.no("fast recipient/commit scope");
        if(!batch.before().world().equals(v.worldId)||!batch.after().world().equals(v.worldId)||!batch.before().sourceSession().equals(batch.after().sourceSession())||
           !batch.before().active().keySet().equals(batch.after().active().keySet())||!v.tiles.keySet().equals(batch.before().active().keySet()))return Outcome.no("whole active tile cohort required");
        if(v.fastSession!=null&&(!v.fastSession.equals(batch.before().sourceSession())||v.fastSequence!=batch.before().sequence())||
           batch.after().sequence()<batch.before().sequence()||batch.after().sequence()>batch.before().sequence()+1)return Outcome.no("fast source sequence stale");
        var prepared=new ArrayList<PreparedFast>();var affected=new ArrayList<Binding>();var remove=new LinkedHashMap<Integer,UUID>();
        try{
            if(!authority.exactCommittedFastBatch(p,batch))throw new IllegalStateException("actual accepted gameplay commit or light repair not verified");
            for(var e:batch.before().active().entrySet()){var b=v.tiles.get(e.getKey());if(b==null||!b.active||b.fast!=e.getValue())throw new IllegalStateException("prior fast receipt stale");}
            var seen=new HashSet<OwnerRawTileGate.Tile>();
            for(var t:batch.maps()){
                var next=t.after();var page=next.encoded();if(!seen.add(page.tile())||batch.after().active().get(page.tile())!=next)throw new IllegalStateException("batch transition mismatch");
                var b=v.tiles.get(page.tile());if(b==null||b.fast!=t.before()||!paired(v,b)||next.stateGeneration()<b.fast.stateGeneration()||
                   next.lighting()==FastRawBatchPlanner.Lighting.PROVISIONAL&&nativeTick>=next.provisionalDeadlineTick())throw new IllegalStateException("fast transition stale/unpaired");affected.add(b);
                var added=new ArrayList<org.bukkit.entity.Entity>();
                // No legacy UUID is fabricated for COMMITTED_RAW_ONLY.
                // Keep old hidden identities hidden until controller supplies
                // current fallback or an actual newly spawned correct legacy.
                for(var e:page.legacy().entrySet()){UUID hidden=b.hidden.get(e.getKey());if(hidden!=null&&hidden.equals(e.getValue()))continue;
                    var ent=entity(v,e.getKey(),e.getValue());if(ent==null||!paired(p,ent))throw new IllegalStateException("actual newly paired legacy missing");
                    UUID prior=remove.putIfAbsent(e.getKey(),e.getValue());if(prior!=null&&!prior.equals(e.getValue()))throw new IllegalStateException("legacy conflicting actual identity");added.add(ent);}
                byte[] bytes=page.nativePacked();if(bytes[VISIBILITY]!=planner.visibilityNative(true))throw new IllegalStateException("fast active page flag");
                prepared.add(new PreparedFast(b,next,bytes,diff(b.published,bytes),List.copyOf(added)));
            }
            for(var e:batch.before().active().entrySet())if(!seen.contains(e.getKey())&&batch.after().active().get(e.getKey())!=e.getValue())throw new IllegalStateException("unpublished fast tile changed");
            if(!authority.exactCommittedFastBatch(p,batch))throw new IllegalStateException("accepted raw commit changed before send");
            var packets=new ArrayList<Packet<? super ClientGamePacketListener>>();
            var wires=new LinkedHashMap<MapId,NativeFarPacketMapRelay.WireUpdate>();
            for(var u:prepared){var wire=v.far.prepareWire(u.binding.slot.id,u.next.encoded().page().symbols(),u.nativeBytes,u.patch);wires.put(u.binding.slot.id,wire);if(u.patch!=null)sync(u.binding.slot,u.nativeBytes);packets.addAll(v.far.packets(u.binding.slot.id,wire));}
            if(!remove.isEmpty())packets.add(new ClientboundRemoveEntitiesPacket(remove.keySet().stream().mapToInt(Integer::intValue).toArray()));
            if(!packets.isEmpty())connection(p).send(new ClientboundBundlePacket(packets));for(var e:wires.entrySet())v.far.commitWire(e.getKey(),e.getValue());
            for(var u:prepared)if(u.patch!=null)diagnostic(u.binding,u.next.encoded(),u.nativeBytes,"sequence-"+batch.after().sequence());
            for(var u:prepared){var b=u.binding;b.fast=u.next;b.page=u.next.encoded();b.published=u.nativeBytes.clone();
                var hidden=new LinkedHashMap<>(b.hidden);hidden.putAll(b.page.legacy());b.hidden=Map.copyOf(hidden);for(var e:u.added)p.hideEntity(plugin,e);}
            v.fastSession=batch.after().sourceSession();v.fastSequence=batch.after().sequence();
            return Outcome.yes();
        }catch(RuntimeException refused){
            // Do not restore an outdated model for a newly committed raw-only
            // cell: require controller's current legacy fallback first.
            for(var b:affected)if(v.tiles.containsValue(b)){try{v.far.abortPending(b.slot.id);}catch(RuntimeException ignored){}tryFallbackCurrent(v,b);}
            return Outcome.no("committed raw batch refused: "+refused);
        }
    }
    boolean hideActualLateLegacy(Player p,OwnerRawTileGate.Tile tile,int id,UUID uuid){
        main();Viewer v=viewers.get(p.getUniqueId());if(v==null||v.player!=p)return false;Binding b=v.tiles.get(tile);
        if(b==null||!b.active||b.fast==null||!NativePackSingleLedger.rawReady(p)||!authority.exactLateLegacy(p,b.fast,id,uuid))return false;
        var e=entity(v,id,uuid);if(e==null)return false;p.hideEntity(plugin,e);var hidden=new LinkedHashMap<>(b.hidden);hidden.put(id,uuid);b.hidden=Map.copyOf(hidden);return true;
    }
    boolean tryFallbackCurrent(Player p,OwnerRawTileGate.Tile tile){
        main();Viewer v=viewers.get(p.getUniqueId());if(v==null||v.player!=p)return true;var b=v.tiles.get(tile);return b==null||tryFallbackCurrent(v,b);
    }
    private boolean tryFallbackCurrent(Viewer v,Binding b){
        if(b.fast==null){fallback(v,b);return true;}
        Map<Integer,UUID> correct=authority.ensureCurrentFallback(v.player,b.fast);if(correct==null)return false;
        for(var e:correct.entrySet())if(!currentEntity(v,e.getKey(),e.getValue()))return false;
        // Correct current display set only. Old obsolete identity remains
        // hidden; controller removes it through ordinary source lifecycle.
        b.hidden=Map.copyOf(correct);b.fast=null;fallback(v,b);return true;
    }
    void moveOrFallback(Player p){
        main();Viewer v=viewers.get(p.getUniqueId());if(v==null||v.player!=p)return;
        if(!p.isOnline()||!NativePackSingleLedger.rawReady(p)||!authority.cameraAndPickingProven(p)||!authority.clientLightProfileProven(p)||v.world!=level(p)){release(v);viewers.remove(p.getUniqueId());return;}
        for(var b:List.copyOf(v.tiles.values()))if(b.fast==null&&!authority.exactCurrent(p,b.page))fallback(v,b);
        if(v.tiles.isEmpty())return;
        if(!v.far.updateAnchor())for(var b:List.copyOf(v.tiles.values()))tryFallbackCurrent(v,b);
    }
    private void fallback(Viewer v,Binding b){
        // Clear our Paper visibility entries even after world change; never
        // transmit obsolete map/entity IDs into a new dimension/connection.
        final boolean online=v.player.isOnline(), sameWorld=online&&v.player.getWorld().getUID().equals(v.worldId);
        try{
            if(online){
                for(var e:b.hidden.entrySet()){var ent=entity(v,e.getKey(),e.getValue());if(ent!=null)try{v.player.showEntity(plugin,ent);}catch(RuntimeException refused){plugin.getLogger().warning("[cim-raw] original show refused "+e.getKey()+": "+refused);}}
                if(sameWorld){
                    // Old entity show is first to avoid a missing world hole;
                    // exact native atomic restore still requires private test.
                    byte[] staged=b.published.clone();staged[VISIBILITY]=planner.visibilityNative(false);MapPatch patch=diff(b.published,staged);var packets=v.far.retirePackets(b.slot.id,staged,patch);
                    if(!packets.isEmpty()){sync(b.slot,staged);connection(v.player).send(new ClientboundBundlePacket(packets));}
                }
            }
        }catch(RuntimeException failure){plugin.getLogger().warning("[cim-raw] fallback packet refused: "+failure);}
        finally{
            // Fake packet-only IDs were never in the server world. A world
            // change resets the recipient's old native client entity view.
            v.far.removeIds(b.slot.id);
            free(v,b.slot);v.tiles.remove(b.page.tile());b.active=false;b.hidden=Map.of();
        }
    }
    void invalidate(Player p){main();Viewer v=viewers.remove(p.getUniqueId());if(v!=null)release(v);}
    private void release(Viewer v){for(var b:List.copyOf(v.tiles.values())){if(!tryFallbackCurrent(v,b)){b.hidden=Map.of();b.fast=null;fallback(v,b);}}v.far.close();}
    @Override public void close(){main();for(var v:List.copyOf(viewers.values()))release(v);viewers.clear();if(faceSafetyListener!=null)org.bukkit.event.HandlerList.unregisterAll(faceSafetyListener);evidenceWriter.shutdown();}
}
