package dev.cim.f2v;

import io.papermc.paper.event.packet.PlayerChunkLoadEvent;
import io.papermc.paper.event.packet.PlayerChunkUnloadEvent;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.server.PluginDisableEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.plugin.Plugin;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Supplier;

/**
 * Opt-in trial coordinator. Main-thread captures immutable authoritative
 * original-state chunk snapshots, one bounded worker runs native source
 * light, validates revision before publishing. Initial source solve is
 * never done on the gameplay tick. Every result is strictly scoped to
 * a loaded viewer-tracked core chunk. Unknown source states fail closed.
 *
 * Not enabled by default. Paper native packet replacement/interception
 * and dynamic source BE light remain additional parity gates; this first
 * coordinator publishes after the relevant observed mutation, not a claim
 * of universal update interception or instantaneous visual parity.
 */
final class NativeLightCoordinator implements Listener {
    private static NativeLightCoordinator active;
    private static final int MAX_PENDING=128,MAX_CACHED=Math.max(1,Math.min(32,Integer.getInteger("cim.nativeSourceLightingCacheCapacity",8)));
    private record Key(UUID world,int cx,int cz){}
    private record Published(long rev,int lo,int hi,List<NativeLightWire.Layer> sky,List<NativeLightWire.Layer> block,Map<NativeLightWire.SamplePos,NativeLightWire.Sample> samples,List<NativeLightWire.SamplePos> displayCenters,Map<NativeLightWire.SamplePos,String> barrierDisplayStates){}
    private record DisplayCell(UUID world,int x,int y,int z){}
    private record WorkerField(NativeLightSnapshots.Encoded snapshot,Published full){}
    private record Completed(Key key,long rev,Published full,NativeLightWire.Result delta,long prior,String error){}
    private final Plugin plugin;
    private static final String REPUBLISH_KEY="cim.native.light.republish",OCCLUSION_KEY="cim.native.occlusion.current",OCCLUSION_BUNDLE_KEY="cim.native.occlusion.bundle";
    private final java.util.function.Function<Object[],Integer> occlusionBundle=this::occlusionBundle;
    private final java.util.function.Function<Object[],Map<String,Object>> occlusionCurrent=this::occlusionCurrent;
    private NativeOcclusionCatalog occlusionCatalog;
    private final java.util.function.Function<Object[],Integer> republish=this::republish;
    private final NativeLightPacketAuthority authority;
    private final Supplier<Map<String,String>> carrierKeys;
    private final ExecutorService worker=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"CIM-native-source-light");t.setDaemon(true);return t;});
    private final LinkedHashMap<Key,Long> revisions=new LinkedHashMap<>();
    private final LinkedHashSet<Key> pending=new LinkedHashSet<>();
    private final LinkedHashMap<Key,Published> published=new LinkedHashMap<>(16,.75f,true);
    private final Map<Key,Map<UUID,Long>> delivered=new HashMap<>();
    // worker-thread ownership only; source backend cache has the same bound
    private final LinkedHashMap<Key,WorkerField> workerFields=new LinkedHashMap<>(16,.75f,true);
    private final LinkedHashSet<DisplayCell> displayRefresh=new LinkedHashSet<>();
    private boolean busy,closed,reportedUnavailable,reportedWorld,reportedDisplayCapacity;private long revision,ticks,displayPins;
    private NativeLightCoordinator(Plugin plugin,Supplier<Map<String,String>> carrierKeys){this.plugin=plugin;this.carrierKeys=carrierKeys;this.authority=Boolean.getBoolean("cim.nativeSourceLightingRewriteTrial")?new NativeLightPacketAuthority(plugin):null;}
    static void start(Plugin plugin,Supplier<Map<String,String>> carrierKeys){
        if(!Boolean.getBoolean("cim.nativeSourceLightingTrial")||active!=null)return;
        var c=new NativeLightCoordinator(plugin,carrierKeys);active=c;
        if(c.authority!=null)c.authority.start();
        if(Boolean.getBoolean("cim.opaqueProjectionProof"))System.getProperties().put(REPUBLISH_KEY,c.republish);
        if(Boolean.getBoolean("cim.nativeOcclusionCertificateProof")){
            try{
                c.occlusionCatalog=NativeOcclusionCatalog.read(java.nio.file.Path.of(System.getProperty("cim.nativeOcclusionCertificateProof.sourceCatalog")),java.nio.file.Path.of(System.getProperty("cim.nativeOcclusionCertificateProof.targetCatalog")),"minecraft:note_block[instrument=harp,note=24,powered=false]","minecraft:note_block[instrument=harp,note=24,powered=true]");
                System.getProperties().put(OCCLUSION_KEY,c.occlusionCurrent);
                if(Boolean.getBoolean("cim.nativeOcclusionBundleProof"))System.getProperties().put(OCCLUSION_BUNDLE_KEY,c.occlusionBundle);
                plugin.getLogger().info("[cim-light] private occlusion certificate profile candidates="+c.occlusionCatalog.size());
            }catch(Exception|LinkageError refused){plugin.getLogger().warning("[cim-light] private occlusion certificate refused: "+refused);}
        }
        Bukkit.getPluginManager().registerEvents(c,plugin);
        Bukkit.getScheduler().runTaskTimer(plugin,c::step,1,1);
        plugin.getLogger().info("[cim-light] native source trial registered");
        for(World world:Bukkit.getWorlds())for(Chunk chunk:world.getLoadedChunks())if(c.hasOriginal(chunk))c.activateNeighborhood(world,chunk.getX(),chunk.getZ(),true);
    }
    static void originalChanged(Block block){
        var c=active;if(c==null||c.closed||block==null)return;
        if(!Bukkit.isPrimaryThread()){Bukkit.getScheduler().runTask(c.plugin,()->originalChanged(block));return;}
        c.activateNeighborhood(block.getWorld(),block.getX()>>4,block.getZ()>>4,true);
    }
    /** Exact source field lookup only while the matching chunk revision is
     * current. Display sampling policy remains the caller's choice. */
    static boolean trialActive(){return active!=null&&!active.closed;}
    static int[] sourceNibble(World world,int x,int y,int z){
        var c=active;if(c==null||c.closed||!Bukkit.isPrimaryThread())return null;
        var key=new Key(world.getUID(),x>>4,z>>4);var f=c.published.get(key);
        if(f==null||!Objects.equals(c.revisions.get(key),f.rev))return null;
        var sample=f.samples.get(new NativeLightWire.SamplePos(x,y,z));
        return sample==null?null:new int[]{sample.block(),sample.sky(),sample.occludes()?1:0,sample.emission()};
    }
    private boolean supported(World world){
        // First actual verified full-height source fixture is ordinary Overworld.
        return world.getEnvironment()==World.Environment.NORMAL&&world.getKey().equals(NamespacedKey.minecraft("overworld"))&&world.getMinHeight()==-64&&world.getMaxHeight()==320;
    }
    private boolean loaded(World w,int cx,int cz){
        for(int z=cz-1;z<=cz+1;z++)for(int x=cx-1;x<=cx+1;x++)if(!w.isChunkLoaded(x,z))return false;return true;
    }
    private boolean hasOriginal(Chunk chunk){
        for(var k:chunk.getPersistentDataContainer().getKeys())
            if(k.getKey().startsWith("bs_")||k.getNamespace().equals("cim")&&(k.getKey().startsWith("disp_")||k.getKey().startsWith("door_")))return true;
        return false;
    }
    private boolean hasOriginalNear(World w,int cx,int cz){
        for(int z=cz-1;z<=cz+1;z++)for(int x=cx-1;x<=cx+1;x++)
            if(w.isChunkLoaded(x,z)&&hasOriginal(w.getChunkAt(x,z)))return true;return false;
    }
    private void activateNeighborhood(World w,int cx,int cz,boolean original){
        if(!supported(w)){if(!reportedWorld){reportedWorld=true;plugin.getLogger().warning("[cim-light] unsupported original world "+w.getKey()+" "+w.getEnvironment()+" heights "+w.getMinHeight()+".."+w.getMaxHeight());}return;}
        for(int z=cz-1;z<=cz+1;z++)for(int x=cx-1;x<=cx+1;x++){
            var k=new Key(w.getUID(),x,z);if(!original&&!revisions.containsKey(k))continue;
            if(loaded(w,x,z))dirty(k);
        }
    }
    private void dirty(Key k){
        if(closed)return;
        // Private temporal proof: hold the last *verified* source light on outgoing
        // native-only light packets while a new original revision is pending.
        // Never expose it as a current source sample/certificate.
        if(authority!=null&&(!Boolean.getBoolean("cim.nativeSourceLightingHoldProof")||!published.containsKey(k)))authority.invalidate(k.world,k.cx,k.cz);
        revisions.put(k,++revision);
        if(pending.size()>=MAX_PENDING&&!pending.contains(k)){
            plugin.getLogger().warning("[cim-light] pending boundary capacity reached; source light gap "+k);
            if(!published.containsKey(k))revisions.remove(k);return;
        }
        pending.add(k);
    }
    private void step(){
        if(closed)return;drainDisplays();if(busy||pending.isEmpty())return;
        if(!NativeLightWire.available()){if(!reportedUnavailable){reportedUnavailable=true;plugin.getLogger().warning("[cim-light] original source bridge not published; awaiting source readiness");}return;}
        if((++ticks%4)!=0)return;
        Key k=pending.iterator().next();pending.remove(k);
        World w=Bukkit.getWorld(k.world);if(w==null||!loaded(w,k.cx,k.cz)){forget(k);return;}
        if(w.getChunkAt(k.cx,k.cz).getPlayersSeeingChunk().isEmpty()){forget(k);return;}
        long rev=revisions.getOrDefault(k,-1L);
        try{
            var snapshot=NativeLightSnapshots.capture(plugin,w,k.cx,k.cz,true,rev,carrierKeys.get());
            busy=true;worker.execute(()->{
                Completed answer;
                try{answer=compute(k,snapshot.encode());}
                catch(Exception|LinkageError failure){workerFields.remove(k);answer=new Completed(k,rev,null,null,-1,failure+" at "+java.util.Arrays.stream(failure.getStackTrace()).limit(4).toList());}
                Completed finalAnswer=answer;
                Bukkit.getScheduler().runTask(plugin,()->complete(finalAnswer));
            });
        }catch(Exception|LinkageError failure){forget(k);plugin.getLogger().warning("[cim-light] source snapshot gap: "+failure);}
    }
    private void forget(Key key){if(authority!=null)authority.invalidate(key.world,key.cx,key.cz);revisions.remove(key);pending.remove(key);published.remove(key);delivered.remove(key);}
    private Completed compute(Key key,NativeLightSnapshots.Encoded snapshot)throws Exception{
        WorkerField before=workerFields.get(key);NativeLightWire.Result result;
        boolean actionContext=!snapshot.actionColumns().isEmpty();
        if(before!=null&&actionContext==before.snapshot.actionColumns().isEmpty())before=null;
        if(before==null)result=actionContext?NativeLightWire.fullActionContext(snapshot.field(),snapshot.revision(),snapshot.actionColumns()):NativeLightWire.full(snapshot.field(),snapshot.revision(),snapshot.columns());
        else{
            try{
                var changes=NativeLightSnapshots.changes(before.snapshot,snapshot);
                result=actionContext?NativeLightWire.deltaActionContext(snapshot.field(),before.snapshot.revision(),snapshot.revision(),changes,snapshot.actionColumns()):
                    NativeLightWire.delta(snapshot.field(),before.snapshot.revision(),snapshot.revision(),changes);
            }catch(java.io.IOException stale){
                before=null;result=actionContext?NativeLightWire.fullActionContext(snapshot.field(),snapshot.revision(),snapshot.actionColumns()):NativeLightWire.full(snapshot.field(),snapshot.revision(),snapshot.columns());
            }
        }
        Map<NativeLightWire.SamplePos,NativeLightWire.Sample> samples=Map.of();
        try{if(snapshot.sampleCapacityExceeded())plugin.getLogger().warning("[cim-light] original display sample capacity exceeded, keeping terrain-only source field");else samples=NativeLightWire.samples(snapshot.field(),result.revision(),snapshot.samples());}
        catch(java.io.IOException|RuntimeException sampleGap){plugin.getLogger().warning("[cim-light] display sample gap: "+sampleGap);}
        Published full=new Published(result.revision(),result.minLightSection(),result.maxLightSectionExclusive(),
            merge(before==null?List.of():before.full.sky,result.sky()),merge(before==null?List.of():before.full.block,result.block()),samples,snapshot.displayCenters(),snapshot.barrierDisplayStates());
        workerFields.put(key,new WorkerField(snapshot,full));
        if(workerFields.size()>MAX_CACHED){var it=workerFields.keySet().iterator();it.next();it.remove();}
        return new Completed(key,snapshot.revision(),full,result,before==null?-1:before.full.rev,null);
    }
    private static List<NativeLightWire.Layer> merge(List<NativeLightWire.Layer> before,List<NativeLightWire.Layer> delta){
        var rows=new TreeMap<Integer,NativeLightWire.Layer>();for(var r:before)rows.put(r.sectionY(),r);for(var r:delta)rows.put(r.sectionY(),r);
        return List.copyOf(rows.values());
    }
    private void complete(Completed answer){
        busy=false;if(closed)return;Key k=answer.key;
        if(!Objects.equals(revisions.get(k),answer.rev))return; // newer source snapshot must win
        if(answer.error!=null){plugin.getLogger().warning("[cim-light] source solve gap: "+answer.error);forget(k);return;}
        World w=Bukkit.getWorld(k.world);if(w==null||!loaded(w,k.cx,k.cz)){forget(k);return;}
        published.put(k,answer.full);
        if(published.size()>MAX_CACHED){var it=published.keySet().iterator();Key gone=it.next();it.remove();delivered.remove(gone);if(!pending.contains(gone))revisions.remove(gone);}
        if(!answer.full.samples.isEmpty())for(var center:answer.full.displayCenters){
            if(displayRefresh.size()>=8192&&!reportedDisplayCapacity){reportedDisplayCapacity=true;plugin.getLogger().warning("[cim-light] source display refresh capacity gap");}
            if(displayRefresh.size()<8192)displayRefresh.add(new DisplayCell(k.world,center.x(),center.y(),center.z()));
        }
        var chunk=w.getChunkAt(k.cx,k.cz);var seen=delivered.computeIfAbsent(k,ignored->new HashMap<>());
        for(var p:chunk.getPlayersSeeingChunk()){
            boolean incremental=Objects.equals(seen.get(p.getUniqueId()),answer.prior);
            send(chunk,p,answer.full,incremental?answer.delta.sky():answer.full.sky,incremental?answer.delta.block():answer.full.block,seen);
        }
        plugin.getLogger().info("[cim-light] trial native revision "+answer.rev+" chunk="+k.cx+","+k.cz+" changedStates="+answer.delta.changedStates()+" nativeUpdates="+answer.delta.nativeUpdates()+" ms="+answer.delta.elapsedMs()+" skyRows="+answer.delta.sky().size()+" blockRows="+answer.delta.block().size()+" nativeBlockMax="+maxNibble(answer.full.block)+" sourceDisplaySamples="+answer.full.samples.size()+" trackedViewers="+seen.size());
    }
    private void drainDisplays(){
        // Bounded per tick; dedup source marker locations, avoid global sweeps.
        for(int i=0;i<128&&!displayRefresh.isEmpty();i++){
            var it=displayRefresh.iterator();var cell=it.next();it.remove();World w=Bukkit.getWorld(cell.world);
            if(w==null)continue;int changed=DisplayCarriers.refreshNativeSourceLight(w,cell.x,cell.y,cell.z);
            if(changed>0){displayPins+=changed;if(displayPins<=16)plugin.getLogger().info("[cim-light] exact source display pin updated "+cell.x+","+cell.y+","+cell.z+" count="+changed);}
        }
    }
    private static int maxNibble(List<NativeLightWire.Layer> rows){
        int max=0;for(var row:rows)for(byte b:row.bytes()){
            max=Math.max(max,Math.max(b&15,(b>>>4)&15));if(max==15)return max;
        }return max;
    }
    /**
     * Private read-only source revision receipt. The caller must use it on
     * the main thread, preserve pack/world/track epoch, and revalidate before
     * publication. Never scan world state from the Netty thread.
     */
    private Map<String,Object> occlusionCurrent(Object[] args){
        if(closed||occlusionCatalog==null||!Bukkit.isPrimaryThread()||args.length!=3||!(args[0] instanceof org.bukkit.entity.Player p)||!(args[1] instanceof Integer cx)||!(args[2] instanceof Integer cz)||!p.isOnline())return Map.of();
        World w=p.getWorld();var key=new Key(w.getUID(),cx,cz);var f=published.get(key);
        if(f==null||!Objects.equals(revisions.get(key),f.rev)||!w.isChunkLoaded(cx,cz))return Map.of();
        var chunk=w.getChunkAt(cx,cz);if(!p.isChunkSent(chunk))return Map.of();
        var pdc=chunk.getPersistentDataContainer();var cells=new ArrayList<Map<String,Object>>();
        for(var entry:f.barrierDisplayStates.entrySet()){
            var pos=entry.getKey();var state=entry.getValue();var sample=f.samples.get(pos);
            if(sample==null||!sample.occludes()||!occlusionCatalog.exactSourceState(state))continue;
            String suffix=pos.x()+"_"+pos.y()+"_"+pos.z();
            String liveState=pdc.get(new NamespacedKey(plugin,"bs_"+suffix),org.bukkit.persistence.PersistentDataType.STRING);
            String display=pdc.get(Objects.requireNonNull(NamespacedKey.fromString("cim:disp_"+suffix)),org.bukkit.persistence.PersistentDataType.STRING);
            int i=state.indexOf('[');String id=i<0?state:state.substring(0,i);
            boolean marker=state.equals(liveState)&&display!=null&&id.equals(display.split("\\|",2)[0]);
            if(!occlusionCatalog.certify(state,marker,w.getBlockAt(pos.x(),pos.y(),pos.z()).getType()==Material.BARRIER,sample.occludes()))continue;
            cells.add(Map.of("x",pos.x(),"y",pos.y(),"z",pos.z(),"state",state,"nativeBlock",sample.block(),"nativeSky",sample.sky(),"nativeEmission",sample.emission()));
        }
        return Map.of("viewer",p.getUniqueId(),"world",w.getUID(),"cx",cx,"cz",cz,"revision",f.rev,"cells",List.copyOf(cells));
    }
    /** Private actual ordered bundle experiment: alias updates first, then
     * the same current validated source field packets, in one native bundle. */
    private int occlusionBundle(Object[] args){
        if(args.length!=4||!(args[0] instanceof org.bukkit.entity.Player p)||!(args[1] instanceof Integer cx)||!(args[2] instanceof Integer cz)||!(args[3] instanceof Long rev))return 0;
        var receipt=occlusionCurrent(new Object[]{p,cx,cz});
        if(!Objects.equals(receipt.get("revision"),rev))return 0;
        try{
            @SuppressWarnings("unchecked") var cells=(List<Map<String,Object>>)receipt.get("cells");
            if(cells.isEmpty()||cells.size()>128)return 0;
            var ordered=new ArrayList<Object>();var included=new LinkedHashMap<Key,Published>();World world=p.getWorld();
            for(var c:cells)ordered.add(NativeLightPacketRouter.opaqueAlias((int)c.get("x"),(int)c.get("y"),(int)c.get("z")));
            for(int z=cz-1;z<=cz+1;z++)for(int x=cx-1;x<=cx+1;x++){
                var k=new Key(world.getUID(),x,z);var f=published.get(k);
                if(f==null||!Objects.equals(revisions.get(k),f.rev)||!world.isChunkLoaded(x,z))continue;
                Object packet=NativeLightPacketRouter.prepare(world.getChunkAt(x,z),p,f.lo,f.hi,f.sky,f.block);
                if(packet!=null){ordered.add(packet);included.put(k,f);}
            }
            if(!included.containsKey(new Key(world.getUID(),cx,cz))||included.size()<Integer.getInteger("cim.nativeOcclusionBundleProof.minimumFields",1))return 0;
            // Same main-thread transaction ensures no source revision changes between checks and send.
            if(!NativeLightPacketRouter.sendBundle(p,ordered))return 0;
            for(var e:included.entrySet()){
                var k=e.getKey();var f=e.getValue();delivered.computeIfAbsent(k,ignored->new HashMap<>()).put(p.getUniqueId(),f.rev);
                if(authority!=null)authority.publish(p.getUniqueId(),k.world,k.cx,k.cz,f.rev,f.lo,f.hi,f.sky,f.block);
            }
            plugin.getLogger().info("[cim-light] native current alias+source light bundle rev="+rev+" cells="+cells.size()+" fields="+included.size());
            return included.size();
        }catch(Exception|LinkageError failure){plugin.getLogger().warning("[cim-light] native occlusion bundle refusal: "+failure);return 0;}
    }
    /** Private projection diagnostic: after a native client block-view change,
     * republish exact, still-current original fields; never recompute from carrier.
     * Deliberately separate from implicit packet authority to measure ordering. */
    private int republish(Object[] args){
        if(closed||!Bukkit.isPrimaryThread()||args.length!=3||!(args[0] instanceof org.bukkit.entity.Player p)||!(args[1] instanceof Integer cx)||!(args[2] instanceof Integer cz)||!p.isOnline())return 0;
        World world=p.getWorld();int sent=0;
        for(int z=cz-1;z<=cz+1;z++)for(int x=cx-1;x<=cx+1;x++){
            var key=new Key(world.getUID(),x,z);var f=published.get(key);
            if(f==null||!Objects.equals(revisions.get(key),f.rev)||!world.isChunkLoaded(x,z)||f.sky.isEmpty()&&f.block.isEmpty())continue;
            if(send(world.getChunkAt(x,z),p,f,f.sky,f.block,delivered.computeIfAbsent(key,ignored->new HashMap<>())))sent++;
        }
        plugin.getLogger().info("[cim-light] exact current field republish after client projection sent="+sent);
        return sent;
    }
    private boolean send(Chunk chunk,org.bukkit.entity.Player p,Published f,List<NativeLightWire.Layer> sky,List<NativeLightWire.Layer> block,Map<UUID,Long> seen){
        try{if(NativeLightPacketRouter.send(chunk,p,f.lo,f.hi,sky,block)){
            seen.put(p.getUniqueId(),f.rev);
            if(authority!=null)authority.publish(p.getUniqueId(),chunk.getWorld().getUID(),chunk.getX(),chunk.getZ(),f.rev,f.lo,f.hi,f.sky,f.block);
            return true;
        }}
        catch(Exception|LinkageError failure){seen.remove(p.getUniqueId());plugin.getLogger().warning("[cim-light] native light send gap: "+failure);}
        return false;
    }
    @EventHandler(priority=EventPriority.MONITOR) public void sent(PlayerChunkLoadEvent e){
        var chunk=e.getChunk();var w=chunk.getWorld();if(!supported(w))return;
        var k=new Key(w.getUID(),chunk.getX(),chunk.getZ());
        var f=published.get(k);
        if(f!=null&&Objects.equals(revisions.get(k),f.rev))Bukkit.getScheduler().runTask(plugin,()->{
            if(!closed&&Objects.equals(revisions.get(k),f.rev))send(chunk,e.getPlayer(),f,f.sky,f.block,delivered.computeIfAbsent(k,ignored->new HashMap<>()));
        });
        else if(hasOriginalNear(w,chunk.getX(),chunk.getZ()))dirty(k);
    }
    @EventHandler(priority=EventPriority.MONITOR) public void unsent(PlayerChunkUnloadEvent e){
        var c=e.getChunk();var seen=delivered.get(new Key(c.getWorld().getUID(),c.getX(),c.getZ()));if(seen!=null)seen.remove(e.getPlayer().getUniqueId());
        if(authority!=null)authority.forgetViewerChunk(e.getPlayer().getUniqueId(),c.getWorld().getUID(),c.getX(),c.getZ());
    }
    @EventHandler(priority=EventPriority.MONITOR) public void load(ChunkLoadEvent e){if(hasOriginal(e.getChunk()))activateNeighborhood(e.getWorld(),e.getChunk().getX(),e.getChunk().getZ(),true);}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void unload(ChunkUnloadEvent e){
        var c=e.getChunk();var w=c.getWorld();
        NativeDynamicContextTrial.forgetColumn(w,c.getX(),c.getZ());
        for(int z=c.getZ()-1;z<=c.getZ()+1;z++)for(int x=c.getX()-1;x<=c.getX()+1;x++){
            var k=new Key(w.getUID(),x,z);forget(k);
        }
    }
    private void vanillaChanged(Block b){activateNeighborhood(b.getWorld(),b.getX()>>4,b.getZ()>>4,false);}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void place(BlockPlaceEvent e){vanillaChanged(e.getBlockPlaced());}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void broken(BlockBreakEvent e){vanillaChanged(e.getBlock());}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void physics(BlockPhysicsEvent e){vanillaChanged(e.getBlock());}
    @EventHandler(priority=EventPriority.MONITOR) public void redstone(BlockRedstoneEvent e){vanillaChanged(e.getBlock());}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void fluid(FluidLevelChangeEvent e){vanillaChanged(e.getBlock());}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void burn(BlockBurnEvent e){vanillaChanged(e.getBlock());}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void form(BlockFormEvent e){vanillaChanged(e.getBlock());}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void fade(BlockFadeEvent e){vanillaChanged(e.getBlock());}
    @EventHandler(priority=EventPriority.MONITOR) public void viewerWorld(org.bukkit.event.player.PlayerChangedWorldEvent e){if(authority!=null)authority.forgetViewer(e.getPlayer().getUniqueId());}
    @EventHandler(priority=EventPriority.MONITOR) public void viewerQuit(org.bukkit.event.player.PlayerQuitEvent e){if(authority!=null)authority.forgetViewer(e.getPlayer().getUniqueId());}
    @EventHandler(priority=EventPriority.MONITOR) public void stop(PluginDisableEvent e){
        if(e.getPlugin()!=plugin)return;closed=true;active=null;NativeDynamicContextTrial.clear();System.getProperties().remove(REPUBLISH_KEY,republish);System.getProperties().remove(OCCLUSION_KEY,occlusionCurrent);System.getProperties().remove(OCCLUSION_BUNDLE_KEY,occlusionBundle);if(authority!=null)authority.stop();worker.shutdownNow();pending.clear();published.clear();delivered.clear();displayRefresh.clear();
    }
}
