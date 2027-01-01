package dev.cim.compact;

import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.zip.ZipFile;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.MapMeta;
import org.bukkit.map.MapView;
import org.bukkit.plugin.java.JavaPlugin;

/** Additive compact native renderer receiver. Deliberately separate plugin
 * and namespace: existing owner gameplay, collision, UI and pack serving
 * remain untouched. Reuse the already offered exact pack; NEVER initiate a
 * pack download or change it in response to raw data. Only independently
 * admitted private material diagnostics are currently renderable. */
public final class CompactRendererCompanion extends JavaPlugin implements Listener {
    private record Page(World world,MapView map,Object nativeData,byte[] nativeColors,
                        NativeCompactIndexedBank.Kind kind,List<NativeCompactPacketAccess.PacketCarrier> frames,NativeGikRankPaletteTransport.Page wireDescriptor){}
    private record Group(World world,List<String> keys,Set<UUID> viewers,NativeCompactActorCohort actors,NativeGikConnectedContextCohort connected,NativeOriginalSceneCohort scene){}
    private final Map<String,Page> pages=new LinkedHashMap<>();
    private final Map<String,Group> groups=new LinkedHashMap<>();
    private final Set<UUID> ready=new HashSet<>();
    private final Map<String,NativeParticleSourceCohort> particleCohorts=new LinkedHashMap<>();
    private final Map<String,NativeAuthenticatedRawOperationCohort> sourceOperationCohorts=new LinkedHashMap<>();
    private final Map<String,NativeGikGroupedActorCohort> groupedActorCohorts=new LinkedHashMap<>();
    private final Map<String,Map<NativeDisplayShadowAdmission.Actor,NativeCompactShadowPackets.Carrier>> stockShadows=new LinkedHashMap<>();
    private NativeRenderPageSession session;
    private NativeCompactPacketAccess nativePackets;
    private String packSha1;
    private UUID packId;
    private boolean diagnostic;
    private NativeGikRankPaletteTransport.Generation rankGeneration;
    private boolean endpointWire;
    private boolean transientMaps;

    @Override public void onEnable(){
        try{
            packSha1=System.getProperty("cim.compact.packSha1","");
            if(!packSha1.matches("[0-9a-f]{40}"))throw new IllegalArgumentException("No exact compact pack SHA1 configured");
            Path pack=Path.of(System.getProperty("cim.compact.packFile","c-imagine/f2v/pack.zip")).toAbsolutePath().normalize();
            if(!hash(pack).equals(packSha1))throw new IllegalArgumentException("Served compact pack digest differs");
            // Owner existing visual-pack handshake derives its UUID from the
            // SHA1 when the carrier-audio manifest exists. Native private
            // server.properties resource pack may specify an explicit id.
            try(ZipFile zip=new ZipFile(pack.toFile())){
                if(zip.getEntry("assets/cimhud/native-carrier-audio.json")!=null)
                    packId=UUID.nameUUIDFromBytes(("cim-audio:"+packSha1).getBytes(StandardCharsets.UTF_8));
            }
            if(packId==null){
                Properties p=new Properties();try(var in=Files.newInputStream(Path.of("server.properties"))){p.load(in);}
                if(!packSha1.equals(p.getProperty("resource-pack-sha1")))throw new IllegalArgumentException("No verified native server pack offer");
                packId=UUID.fromString(p.getProperty("resource-pack-id"));
            }
            nativePackets=new NativeCompactPacketAccess();session=new NativeRenderPageSession(packSha1);
            diagnostic=Boolean.getBoolean("cim.compact.privateDiagnostic");
            transientMaps=diagnostic&&Boolean.getBoolean("cim.compact.privatePacketMapIds");
            Bukkit.getPluginManager().registerEvents(this,this);
            getLogger().info("CIM compact native receiver ready (no resource offer; private diagnostic="+diagnostic+")");
        }catch(Exception|LinkageError failure){
            getLogger().warning("Compact native receiver refused initialization: "+failure.getClass().getSimpleName()+" "+failure.getMessage());
            Bukkit.getPluginManager().disablePlugin(this);
        }
    }

    private static String hash(Path path)throws Exception{
        var d=MessageDigest.getInstance("SHA-1");try(var in=Files.newInputStream(path)){byte[] b=new byte[65536];int n;while((n=in.read(b))>=0)d.update(b,0,n);}return HexFormat.of().formatHex(d.digest());
    }
    private void mainThread(){if(!Bukkit.isPrimaryThread()||session==null||!isEnabled())throw new IllegalStateException("Compact source receiver must run on owner server thread");}
    @EventHandler public void joined(PlayerJoinEvent e){removeViewer(e.getPlayer().getUniqueId());}
    @EventHandler public void left(PlayerQuitEvent e){removeViewer(e.getPlayer().getUniqueId());}
    @EventHandler public void changedWorld(PlayerChangedWorldEvent e){for(var g:groups.values())g.viewers.remove(e.getPlayer().getUniqueId());}
    @EventHandler public void packStatus(PlayerResourcePackStatusEvent e){
        if(!packId.equals(e.getID()))return;
        if(e.getStatus()==PlayerResourcePackStatusEvent.Status.SUCCESSFULLY_LOADED)ready.add(e.getPlayer().getUniqueId());
        else if(e.getStatus()!=PlayerResourcePackStatusEvent.Status.ACCEPTED&&e.getStatus()!=PlayerResourcePackStatusEvent.Status.DOWNLOADED){removeViewer(e.getPlayer().getUniqueId());}
    }
    private void removeViewer(UUID id){
        ready.remove(id);Player p=Bukkit.getPlayer(id);
        for(var e:groups.entrySet()){Group g=e.getValue();if(g.viewers.remove(id)&&p!=null&&p.isOnline()&&p.getWorld().equals(g.world))removeClientFrames(p,g,e.getKey());}
    }
    private void removeClientFrames(Player p,Group g,String group){
        var body=g.keys.stream().flatMap(k->require(k).frames.stream()).mapToInt(NativeCompactPacketAccess.PacketCarrier::id);
        var shadows=stockShadows.getOrDefault(group,Map.of()).values().stream().mapToInt(NativeCompactShadowPackets.Carrier::id);
        int[] ids=java.util.stream.IntStream.concat(body,shadows).toArray();
        if(ids.length!=0)try{nativePackets.send(p,nativePackets.remove(ids));}catch(Exception ignored){/* no additional actor packet can be trusted after disconnect */ }
    }
    private Player viewer(UUID id,World w){
        mainThread();Player p=Bukkit.getPlayer(id);if(p==null||!p.isOnline()||!ready.contains(id)||!p.getWorld().equals(w))
            throw new IllegalStateException("Exact compact resource pack is not acknowledged in this world");return p;
    }
    private Page require(String key){var p=pages.get(key);if(p==null)throw new IllegalArgumentException("Unknown compact native source page");return p;}
    private Group group(String key){var g=groups.get(key);if(g==null)throw new IllegalArgumentException("Unknown compact native source group");return g;}
    private record WireBank(byte[] raw,NativeGikRankPaletteTransport.Page descriptor){}
    private record Initial(String key,byte[] raw,int[] mutable,NativeCompactIndexedBank.Kind kind,NativeGikRankPaletteTransport.Page wireDescriptor){
        Initial(String key,WireBank bank,int[] mutable,NativeCompactIndexedBank.Kind kind){this(key,bank.raw,mutable,kind,bank.descriptor);}
    }
    private Map<String,Integer> register(World world,UUID viewer,String group,List<Initial> in,NativeCompactActorCohort actor,NativeGikConnectedContextCohort connected,NativeOriginalSceneCohort scene)throws Exception{
        Player player=viewer(viewer,world);
        if(group==null||group.isEmpty()||groups.containsKey(group)||in.isEmpty()||in.size()>256||pages.size()+in.size()>4096)
            throw new IllegalArgumentException("Compact source group extent");
        Set<String> unique=new HashSet<>();for(var p:in){
            if(p.key.isEmpty()||!unique.add(p.key)||pages.containsKey(p.key)||p.raw.length!=16384||
               p.kind==NativeCompactIndexedBank.Kind.PRIVATE_RAW_MATERIAL&&!diagnostic)throw new IllegalArgumentException("Unqualified compact source page");
        }
        Map<String,Integer> ids=new LinkedHashMap<>();
        try{
            for(var p:in){
                MapView map=null;Object saved=null;byte[] colors;int id;
                if(transientMaps){id=nativePackets.allocatePacketMapId(world);colors=p.raw.clone();}
                else{
                    map=Bukkit.createMap(world);map.setLocked(true);map.setTrackingPosition(false);map.setUnlimitedTracking(false);
                    for(var renderer:List.copyOf(map.getRenderers()))map.removeRenderer(renderer);
                    id=map.getId();saved=nativePackets.mapData(world,id);colors=nativePackets.colors(saved);
                    if(colors.length!=p.raw.length)throw new IllegalStateException("Native compact map ABI extent");
                    System.arraycopy(p.raw,0,colors,0,p.raw.length);nativePackets.dirty(saved);
                }
                session.register(p.key,id,p.raw,p.mutable);ids.put(p.key,id);
                pages.put(p.key,new Page(world,map,saved,colors,p.kind,new ArrayList<>(),p.wireDescriptor));
            }
            List<Object> packets=new ArrayList<>();for(var e:ids.entrySet())packets.add(nativePackets.packet(e.getValue(),session.snapshot(e.getKey())));
            nativePackets.send(player,nativePackets.bundle(packets));
            groups.put(group,new Group(world,List.copyOf(ids.keySet()),new HashSet<>(Set.of(viewer)),actor,connected,scene));
            return Map.copyOf(ids);
        }catch(Exception failure){for(String key:ids.keySet()){pages.remove(key);session.remove(key);}if(actor!=null)actor.retire();if(connected!=null)connected.retire();if(scene!=null)scene.retire();throw failure;}
    }
    /** Optional exact immutable rank palette generation. Bind once before
     * source banks register. No pack offer, no resource mutation, no visual
     * calculation. The external compiler must validate the exact generation
     * against the served shader; this gate is still private diagnostic only. */
    public void bindRankGeneration(String expectedPack,NativeGikRankPaletteTransport.Generation generation){
        mainThread();Objects.requireNonNull(generation);
        if(!diagnostic||!packSha1.equals(expectedPack)||!pages.isEmpty()||rankGeneration!=null||
            !generation.rankPaletteSHA256().equals(System.getProperty("cim.compact.rankPaletteSha256","")))
            throw new IllegalArgumentException("Unqualified compact rank palette generation");
        rankGeneration=generation;
    }
    /** Raw resource compiler generation across the isolated plugin ABI.
     * Same digest and original native color admission as the typed route. */
    public void bindRankGenerationWire(String expectedPack,byte[] original,byte[] rank,byte[] displacement,byte[] keys,long[] masks,int[] prefixes,int[] nativeArgb,String expectedRankSha,String expectedTailSha){
        mainThread();bindRankGeneration(expectedPack,NativeGikRankPaletteTransport.qualify(original,rank,displacement,keys,masks,prefixes,nativeArgb,expectedRankSha,expectedTailSha));
    }
    /** Explicit opt-in; only the exact independently qualified renderer pack
     * may use endpoint geometry wire ABI. Canonical source receipt and all
     * source mode-specific admission checks remain unchanged. */
    public void bindEndpointRankGeneration(String expectedPack,NativeGikRankPaletteTransport.Generation generation){
        mainThread();if(!packSha1.equals(System.getProperty("cim.compact.endpointPackSha1","")))throw new IllegalArgumentException("Endpoint geometry renderer pack not explicitly admitted");
        bindRankGeneration(expectedPack,generation);endpointWire=true;
    }
    private WireBank wire(byte[] original,String sourceDigest){
        if(rankGeneration==null)return new WireBank(original,null);
        var page=endpointWire?rankGeneration.transcodeEndpoint(original,sourceDigest):rankGeneration.transcode(original,sourceDigest);
        return new WireBank(page.nativeMap(),page);
    }

    /** Local compiler API only, no player-accessible commands. */
    public Map<String,Integer> registerOriginalBanks(World world,UUID viewer,String group,
            Map<String,NativeCompactIndexedBank.Admission> banks)throws Exception{
        var in=new ArrayList<Initial>();for(var e:banks.entrySet()){
            var a=e.getValue();in.add(new Initial(e.getKey(),wire(a.nativeMap(),a.expected().initialMapSha256()),a.mutableRanges(),a.kind()));
        }
        return register(world,viewer,group,in,null,null,null);
    }
    /** Exact authenticated original raw binary64 pose and source lighting
     * captured-frame diagnostics. Live source clock/adaptive pointer mapping
     * has not been admitted, so these source pages are immutable. */
    public Map<String,Integer> registerOriginalMovingPose(World world,UUID viewer,String group,
            Map<String,NativeGikRawPoseAdmission.Frame> source)throws Exception{
        if(!diagnostic)throw new IllegalStateException("Compact raw moving source pose diagnostic disabled");
        List<Initial> in=new ArrayList<>();
        for(var e:source.entrySet()){
            var f=e.getValue();if(!packSha1.equals(f.expected().packSha1())||f.liveAdaptiveClockAdmitted())throw new IllegalArgumentException("Unqualified original source pose pack/clock");
            in.add(new Initial(e.getKey(),wire(f.nativeMap(),f.expected().sourceGkpPageSha256()),f.mutableRanges(),NativeCompactIndexedBank.Kind.PRIVATE_RAW_MATERIAL));
        }
        return register(world,viewer,group,in,null,null,null);
    }

    /** Exact raw source binary64→GPU-input mirror only. The original source
     * endpoint capture is unchanged and no solved affine is sent. A dormant
     * operation remains data-only until independently qualified stock draw. */
    public Map<String,Integer> registerOriginalMovingPoseMirrors(World world,UUID viewer,String group,
            Map<String,NativeGikPoseEndpointMirror.Dormant> source)throws Exception{
        if(!diagnostic)throw new IllegalStateException("Compact original source endpoint mirror diagnostic disabled");
        List<Initial> in=new ArrayList<>();for(var e:source.entrySet()){
            var f=e.getValue();if(!packSha1.equals(f.candidatePackSha1())||f.liveAdaptiveClockAdmitted())throw new IllegalArgumentException("Unqualified original endpoint mirror pack/clock");
            in.add(new Initial(e.getKey(),wire(f.nativeMap(),f.mirrorSha256()),f.mutableRanges(),NativeCompactIndexedBank.Kind.DATA_ONLY));
        }
        return register(world,viewer,group,in,null,null,null);
    }

    public Map<String,Integer> registerOriginalActors(World world,UUID viewer,String group,
            List<NativeCompactActorCohort.Input> input)throws Exception{
        if(!diagnostic)throw new IllegalStateException("Compact original actor material-only diagnostic disabled");
        var actor=new NativeCompactActorCohort(packSha1,input);var in=new ArrayList<Initial>();
        for(var i:input)in.add(new Initial(i.key(),wire(i.frame().snapshot(),i.frame().expected().nativeMapSHA256()),i.frame().mutableRanges(),NativeCompactIndexedBank.Kind.PRIVATE_RAW_MATERIAL));
        return register(world,viewer,group,in,actor,null,null);
    }
    public Map<String,Integer> registerOriginalConnectedContext(World world,UUID viewer,String group,
            List<NativeGikConnectedContextCohort.Input> input)throws Exception{
        if(!diagnostic)throw new IllegalStateException("Compact original CT opaque material diagnostic disabled");
        var connected=new NativeGikConnectedContextCohort(packSha1,input);List<Initial> in=new ArrayList<>();
        for(var i:input)in.add(new Initial(i.key(),wire(i.frame().snapshot(),i.frame().expected().nativeMapSHA256()),i.frame().mutableRanges(),NativeCompactIndexedBank.Kind.PRIVATE_RAW_MATERIAL));
        return register(world,viewer,group,in,null,connected,null);
    }
    public NativeGikConnectedContextCohort.Result updateOriginalConnectedContext(String id,List<NativeGikConnectedContextCohort.Input> input)throws Exception{
        mainThread();Group g=group(id);if(g.connected==null||!diagnostic)throw new IllegalArgumentException("Unknown source CT group");
        return g.connected.publish(input,(pack,keys,revs,rect,bytes)->publishRaw(g,pack,keys,revs,rect,bytes));
    }

    /** One actual source scene frame may contain body and attached
     * equipment programs from different compiler operation contracts. The
     * exact source model/attachment census is verified before any map packet;
     * shared raw data transport never dispatches by source mob/mod name. */
    public Map<String,Integer> registerOriginalScene(World world,UUID viewer,String group,
            List<NativeOriginalSceneCohort.Input> input,Map<NativeCompactActorCohort.Actor,Integer> expectedOriginalAttachments)throws Exception{
        if(!diagnostic)throw new IllegalStateException("Compact original scene diagnostic disabled");
        var scene=new NativeOriginalSceneCohort(packSha1,input,expectedOriginalAttachments);List<Initial> in=new ArrayList<>();
        for(var i:input)in.add(new Initial(i.key(),wire(i.page().snapshot(),i.page().originalMapSHA256()),i.page().mutableRanges(),NativeCompactIndexedBank.Kind.PRIVATE_RAW_MATERIAL));
        return register(world,viewer,group,in,null,null,scene);
    }
    public NativeOriginalSceneCohort.Result updateOriginalScene(String id,List<NativeOriginalSceneCohort.Input> input)throws Exception{
        mainThread();Group g=group(id);if(g.scene==null||!diagnostic)throw new IllegalArgumentException("Unknown source scene cohort");
        return g.scene.publish(input,(pack,keys,revs,rect,bytes)->publishRaw(g,pack,keys,revs,rect,bytes));
    }

    /** Exact source grouped forest maps share one MapId per actor while
     * retaining every independently witnessed physical source anchor. */
    public Map<String,Integer> registerOriginalGroupedActors(World world,UUID viewer,String group,List<NativeGikGroupedActorCohort.Frame> source)throws Exception{
        mainThread();if(!diagnostic||source.isEmpty())throw new IllegalArgumentException("No admitted original grouped actor source");
        var cohort=new NativeGikGroupedActorCohort(packSha1,source);List<Initial> in=new ArrayList<>();Map<String,List<CarrierAnchor>> anchors=new LinkedHashMap<>();
        for(var f:source){var e=f.expected();if(!packSha1.equals(e.packSha1())||!world.getUID().equals(e.targetWorld())||!viewer.equals(e.targetViewer())||f.liveAdaptiveClockAdmitted())throw new IllegalArgumentException("Foreign original grouped actor target scope");
            // Native forest roots have their own exact geometry directory. Never endpoint-compress it.
            var descriptor=rankGeneration==null?null:rankGeneration.transcode(f.snapshot(),f.originalMapSHA256());
            in.add(new Initial(e.key(),descriptor==null?f.snapshot():descriptor.nativeMap(),f.mutableRanges(),NativeCompactIndexedBank.Kind.PRIVATE_RAW_MATERIAL,descriptor));
            anchors.put(e.key(),f.anchors().stream().map(a->new CarrierAnchor(a.x(),a.y(),a.z(),a.face())).toList());
        }
        var ids=register(world,viewer,group,in,null,null,null);
        try{attachAdmittedCarrierCohorts(group,anchors);groupedActorCohorts.put(group,cohort);return ids;}catch(Exception invalid){release(group);throw invalid;}
    }
    public NativeSourceFramePlan<NativeGikGroupedActorCohort.Result> prepareOriginalGroupedActorFrame(String group,List<NativeGikGroupedActorCohort.Frame> rows){
        mainThread();var c=groupedActorCohorts.get(group);if(c==null)throw new IllegalArgumentException("Unknown original grouped actor source cohort");return c.prepare(rows);
    }

    /** Shared authenticated source-compiler raw operation pages. This local
     * diagnostic interface is not a production semantic or visibility gate. */
    public Map<String,Integer> registerOriginalOperationCohort(World world,UUID viewer,String group,List<NativeAuthenticatedRawOperationCohort.Frame> source)throws Exception{
        mainThread();if(!diagnostic||rankGeneration==null||source.isEmpty())throw new IllegalArgumentException("No admitted source operation rank generation");
        var cohort=new NativeAuthenticatedRawOperationCohort(source);List<Initial> in=new ArrayList<>();
        for(var f:source){var e=f.expected();var scope=e.scope();if(!world.getUID().equals(scope.targetWorld())||!viewer.equals(scope.targetViewer())||!packSha1.equals(scope.packSHA1())||!rankGeneration.rankPaletteSHA256().equals(scope.rankSHA256())||!rankGeneration.fixedTailSHA256().equals(scope.tailSHA256()))throw new IllegalArgumentException("Foreign original source operation generation");
            in.add(new Initial(e.key(),f.snapshot(),f.mutableRanges(),NativeCompactIndexedBank.Kind.PRIVATE_RAW_MATERIAL,null));}
        var ids=register(world,viewer,group,in,null,null,null);sourceOperationCohorts.put(group,cohort);return ids;
    }
    /** Primitive source-compiler admission path for isolated packet-only
     * terrain cohorts. Source root identity is decoded from authenticated
     * program, not guessed from a gallery carrier or caller-provided anchor.
     * Still private diagnostic; do not activate unqualified source programs. */
    public Map<String,Integer> registerOriginalOperationCohortWire(World world,UUID viewer,String group,UUID sourceLifetime,String registry,long sourceRevision,String expectedPack,String expectedRank,String expectedTail,
        String[] keys,byte[][] raw,int[][] mutable,String[] rawDigests,String[] immutableDigests,String[] receiptDigests,byte[][] compilerReceipts)throws Exception{
        mainThread();if(!diagnostic||rankGeneration==null||!packSha1.equals(expectedPack)||!rankGeneration.rankPaletteSHA256().equals(expectedRank)||!rankGeneration.fixedTailSHA256().equals(expectedTail)||keys.length==0||keys.length>256||raw.length!=keys.length||mutable.length!=keys.length||rawDigests.length!=keys.length||
            immutableDigests.length!=keys.length||receiptDigests.length!=keys.length||compilerReceipts.length!=keys.length)throw new IllegalArgumentException("Unqualified source operation cohort wire");
        var scope=new NativeAuthenticatedRawOperationCohort.Scope(sourceLifetime,registry,packSha1,rankGeneration.rankPaletteSHA256(),rankGeneration.fixedTailSHA256(),world.getUID(),viewer);
        List<NativeAuthenticatedRawOperationCohort.Frame> source=new ArrayList<>();Map<String,List<CarrierAnchor>> anchors=new LinkedHashMap<>();
        for(int i=0;i<keys.length;i++){
            var expected=new NativeAuthenticatedRawOperationCohort.Expected(scope,keys[i],sourceRevision,rawDigests[i],immutableDigests[i],receiptDigests[i],mutable[i]);
            var frame=NativeAuthenticatedRawOperationCohort.admit(expected,raw[i],compilerReceipts[i],rankGeneration);source.add(frame);
            int[] p=NativeAuthenticatedRawOperationCohort.neighborRoot(frame,rankGeneration);
            anchors.put(keys[i],List.of(new CarrierAnchor(Math.addExact(p[0],1),p[1],p[2],"EAST")));
        }
        var ids=registerOriginalOperationCohort(world,viewer,group,source);
        try{attachAdmittedCarrierCohorts(group,anchors);return ids;}catch(Exception invalid){release(group);throw invalid;}
    }

    public NativeSourceFramePlan<NativeAuthenticatedRawOperationCohort.Result> prepareOriginalOperationFrame(String group,List<NativeAuthenticatedRawOperationCohort.Frame> rows){
        mainThread();var c=sourceOperationCohorts.get(group);if(c==null)throw new IllegalArgumentException("Unknown original source operation cohort");return c.prepare(rows);
    }

    /** Source values-only event entry: compile current exact raw source
     * cells into the existing resident operation bank; no visual selection
     * and no resource-pack update. Caller must supply authenticated original
     * native source tick authority; diagnostic renderer remains gated. */
    public NativeSourceFramePlan<NativeAuthenticatedRawOperationCohort.Result> prepareOriginalRawNeighborFrame(String group,NativeRawNeighborOperation.SourceTick tick,byte[] nativeContextReceipt){
        mainThread();var c=sourceOperationCohorts.get(group);if(c==null||rankGeneration==null)throw new IllegalArgumentException("Unknown original source operation cohort/rank generation");
        List<NativeAuthenticatedRawOperationCohort.Frame> next=new ArrayList<>();for(var p:c.frames().values()){
            int[] ranges=p.mutableRanges();for(int i=0;i<ranges.length;i+=2)if(ranges[i]<=NativeRawOpticalSidebandOperation.START&&ranges[i+1]>=NativeRawOpticalSidebandOperation.END)throw new IllegalArgumentException("Lit original source operation requires same-tick optical facts");
            next.add(NativeRawNeighborOperation.lower(p,tick,nativeContextReceipt,rankGeneration));}return c.prepare(next);
    }

    /** One authenticated changed-cell event updates all affected resident raw
     * pages together and only advances the cached source facts after native
     * transport accepts the frame. The raw event source is still upstream. */
    public void publishOriginalRawNeighborDelta(String group,NativeRawNeighborFactCache cache,NativeRawNeighborFactCache.Delta delta,byte[] sourceReceipt)throws Exception{
        mainThread();cache.publish(delta,sourceReceipt,(tick,receipt)->{var plan=prepareOriginalRawNeighborFrame(group,tick,receipt);publishPreparedSourceFrames(Map.of(group,plan));return Boolean.TRUE;});
    }

    /** Narrow primitive cross-plugin handoff. The gallery owns the original
     * fact cache; this private packet-only renderer owns map/frame identities.
     * No duplicated source RPC, classloader casts or legacy retirement. */
    public void publishOriginalRawNeighborSnapshot(String group,UUID lifetime,String registry,long revision,long nativeTick,String receiptSHA256,int[][] rows,byte[] sourceReceipt)throws Exception{
        mainThread();if(!diagnostic||rows.length==0||rows.length>256*125)throw new IllegalArgumentException("Unqualified original source snapshot extent");
        Map<NativeRawNeighborOperation.Position,NativeRawNeighborOperation.Fact> facts=new HashMap<>();
        for(int[] r:rows){
            if(r.length!=5||r[3]<=0||r[4]<0||facts.putIfAbsent(new NativeRawNeighborOperation.Position(r[0],r[1],r[2]),new NativeRawNeighborOperation.Fact(r[3],r[4]==0?null:r[4]))!=null)
                throw new IllegalArgumentException("Original source snapshot row/duplicate");
        }
        var state=new NativeRawNeighborOperation.SourceTick(lifetime,registry,revision,nativeTick,receiptSHA256,facts);
        var plan=prepareOriginalRawNeighborFrame(group,state,sourceReceipt);publishPreparedSourceFrames(Map.of(group,plan));
    }

    /** Terrain optical and state/material operands are one source revision;
     * updating only one is not allowed for an admitted lit page. */
    public NativeSourceFramePlan<NativeAuthenticatedRawOperationCohort.Result> prepareOriginalRawOpticalFrame(String group,NativeRawNeighborOperation.SourceTick state,NativeRawOpticalSidebandOperation.Tick optics,byte[] nativeContextReceipt){
        mainThread();var c=sourceOperationCohorts.get(group);if(c==null||rankGeneration==null)throw new IllegalArgumentException("Unknown original source optical operation cohort");
        List<NativeAuthenticatedRawOperationCohort.Frame> next=new ArrayList<>();for(var p:c.frames().values())next.add(NativeRawOpticalSidebandOperation.lower(p,state,optics,nativeContextReceipt,rankGeneration));return c.prepare(next);
    }
    public void publishOriginalRawOpticalNeighborDelta(String group,NativeRawNeighborFactCache cache,NativeRawNeighborFactCache.Delta delta,NativeRawOpticalSidebandOperation.Tick optics,byte[] sourceReceipt)throws Exception{
        mainThread();cache.publish(delta,sourceReceipt,(state,receipt)->{var plan=prepareOriginalRawOpticalFrame(group,state,optics,receipt);publishPreparedSourceFrames(Map.of(group,plan));return Boolean.TRUE;});
    }

    /** Optional exact source-era LightTexture operands; same native context
     * revision as state and optical facts. A null recipe explicitly returns
     * to target-native lighting, with no synthetic source inputs. */
    public void publishOriginalRawSourceRecipeDelta(String group,NativeRawNeighborFactCache cache,NativeRawNeighborFactCache.Delta delta,NativeRawOpticalSidebandOperation.Tick optics,NativeRawSourceRecipeOperation.RecipeTick recipe,byte[] sourceReceipt)throws Exception{
        mainThread();var c=sourceOperationCohorts.get(group);if(c==null||rankGeneration==null)throw new IllegalArgumentException("Unknown source recipe cohort");
        byte[] previousReceipt=cache.currentReceipt();
        cache.publish(delta,sourceReceipt,(state,receipt)->{
            List<NativeAuthenticatedRawOperationCohort.Frame> next=new ArrayList<>();
            for(var p:c.frames().values())next.add(NativeRawSourceRecipeOperation.lower(p,state,optics,recipe,previousReceipt,receipt,rankGeneration));
            var plan=c.prepare(next);publishPreparedSourceFrames(Map.of(group,plan));return Boolean.TRUE;
        });
    }

    /** Exact state, optical and optional original LightTexture recipe across
     * independent gallery and packet-only renderer classloaders. The state
     * and optical rows share a single source context revision; no fallback
     * guessed source palette or lighting result crosses the boundary. */
    public void publishOriginalLitSnapshot(String group,UUID lifetime,String registry,long revision,long nativeTick,String receiptSHA256,
        int[][] rows,int[][] opticalRows,int[] direction,long nativeSerial,int[] recipeWords,String[] recipeHashes,byte[] previousReceipt,byte[] sourceReceipt)throws Exception{
        mainThread();if(!diagnostic||rows.length==0||rows.length>256*125||opticalRows.length!=rows.length||direction.length!=7)throw new IllegalArgumentException("Unqualified source lit snapshot extent");
        var c=sourceOperationCohorts.get(group);if(c==null||rankGeneration==null)throw new IllegalArgumentException("Unknown source lit snapshot cohort");
        Map<NativeRawNeighborOperation.Position,NativeRawNeighborOperation.Fact> facts=new HashMap<>();
        Map<NativeRawNeighborOperation.Position,NativeRawOpticalSidebandOperation.Fact> optics=new HashMap<>();
        for(int[] r:rows){
            if(r.length!=5||r[3]<=0||r[4]<0||facts.putIfAbsent(new NativeRawNeighborOperation.Position(r[0],r[1],r[2]),new NativeRawNeighborOperation.Fact(r[3],r[4]==0?null:r[4]))!=null)
                throw new IllegalArgumentException("Original source lit state row/duplicate");
        }
        for(int[] r:opticalRows){
            if(r.length!=10||optics.putIfAbsent(new NativeRawNeighborOperation.Position(r[0],r[1],r[2]),new NativeRawOpticalSidebandOperation.Fact(r[3],r[4],r[5],r[6],r[7],r[8],r[9]))!=null)
                throw new IllegalArgumentException("Original source lit optical row/duplicate");
        }
        if(!facts.keySet().equals(optics.keySet()))throw new IllegalArgumentException("Original source lit halo closure differs");
        var state=new NativeRawNeighborOperation.SourceTick(lifetime,registry,revision,nativeTick,receiptSHA256,facts);
        var optical=new NativeRawOpticalSidebandOperation.Tick(lifetime,registry,revision,nativeTick,receiptSHA256,optics,Arrays.stream(direction).boxed().toList());
        NativeRawSourceRecipeOperation.RecipeTick recipe=null;
        if(recipeWords.length!=0||recipeHashes.length!=0||nativeSerial!=0){
            if(recipeWords.length!=16||recipeHashes.length!=3)throw new IllegalArgumentException("Source-era recipe extent");
            recipe=new NativeRawSourceRecipeOperation.RecipeTick(lifetime,registry,revision,nativeTick,receiptSHA256,nativeSerial,Arrays.stream(recipeWords).boxed().toList(),recipeHashes[0],recipeHashes[1],recipeHashes[2]);
        }
        List<NativeAuthenticatedRawOperationCohort.Frame> next=new ArrayList<>();
        for(var p:c.frames().values())next.add(NativeRawSourceRecipeOperation.lower(p,state,optical,recipe,previousReceipt,sourceReceipt,rankGeneration));
        var plan=c.prepare(next);publishPreparedSourceFrames(Map.of(group,plan));
    }

    /** Fresh exact source-compiled program palette. Keep the existing map
     * and packet-frame identities; only the affected native bytes change. */
    public NativeAuthenticatedRawOperationCohort.Result rebindOriginalOperationPrograms(String id,List<NativeAuthenticatedRawOperationCohort.Frame> source)throws Exception{
        mainThread();Group g=group(id);var c=sourceOperationCohorts.get(id);
        if(c==null||rankGeneration==null||!diagnostic)throw new IllegalArgumentException("Unknown source program rebind cohort");
        return c.rebind(source,rankGeneration,session,d->send(g,d));
    }

    /** Native stock fallback shadows are auxiliary packet-only displays.
     * Only the independently authorized source+target receiver ActiveFrame
     * may enter this route; historical source radius data alone is refused. */
    public void registerOriginalHeldShadows(String group,long verifiedTargetWorldRevision,List<NativeDisplayShadowAdmission.ActiveFrame> frames)throws Exception{
        mainThread();Group g=group(group);if(stockShadows.containsKey(group)||frames.isEmpty()||!diagnostic)throw new IllegalArgumentException("Original source shadow cohort already active or absent");
        var admitted=qualifiedHeldShadows(g,verifiedTargetWorldRevision,frames);Map<NativeDisplayShadowAdmission.Actor,NativeCompactShadowPackets.Carrier> carriers=new LinkedHashMap<>();List<Object> packets=new ArrayList<>();
        for(var e:admitted.entrySet()){var carrier=NativeCompactShadowPackets.create(g.world,shadowInput(e.getValue()));carriers.put(e.getKey(),carrier);packets.add(carrier.spawn());packets.add(carrier.metadata());}
        var bundle=nativePackets.bundle(packets);stockShadows.put(group,carriers);for(UUID who:List.copyOf(g.viewers))try{nativePackets.send(viewer(who,g.world),bundle);}catch(Exception failed){removeViewer(who);throw failed;}
    }
    public void updateOriginalHeldShadows(String group,long verifiedTargetWorldRevision,List<NativeDisplayShadowAdmission.ActiveFrame> frames)throws Exception{
        mainThread();Group g=group(group);var carriers=stockShadows.get(group);if(carriers==null)throw new IllegalArgumentException("Original source shadow lifetime absent");var admitted=qualifiedHeldShadows(g,verifiedTargetWorldRevision,frames);if(!carriers.keySet().equals(admitted.keySet()))throw new IllegalArgumentException("Original source shadow lifetime coverage changed; explicit rebind required");
        List<Object> packets=new ArrayList<>();for(var e:admitted.entrySet())packets.addAll(NativeCompactShadowPackets.update(carriers.get(e.getKey()),shadowInput(e.getValue())));var bundle=nativePackets.bundle(packets);for(UUID who:List.copyOf(g.viewers))try{nativePackets.send(viewer(who,g.world),bundle);}catch(Exception failed){removeViewer(who);throw failed;}
    }
    private Map<NativeDisplayShadowAdmission.Actor,NativeDisplayShadowAdmission.ActiveFrame> qualifiedHeldShadows(Group g,long rev,List<NativeDisplayShadowAdmission.ActiveFrame> frames){
        if(g.scene==null||g.viewers.size()!=1)throw new IllegalArgumentException("Original shadow receiver requires exact individual native scene/viewer");var who=g.viewers.iterator().next();var body=g.scene.frames().values();Map<NativeDisplayShadowAdmission.Actor,NativeDisplayShadowAdmission.ActiveFrame> out=new LinkedHashMap<>();
        for(var f:frames){var e=f.binding();var a=f.source().actor();boolean member=body.stream().anyMatch(p->{var x=p.actor();return p.sourceFrame()==f.source().sourceFrame()&&x.sourceUUID().equals(a.sourceUUID())&&x.sourceLifetime().equals(a.sourceLifetime())&&x.nativeTypeId()==a.nativeTypeId()&&x.sourceRuntimeId()==a.sourceRuntimeId();});
            if(!member||!e.targetViewer().equals(who)||!e.targetWorld().equals(g.world.getUID())||e.targetWorldRevision()!=rev||out.putIfAbsent(a,f)!=null)throw new IllegalArgumentException("Foreign original shadow actor/receiver/frame lifetime");}
        return out;
    }
    private NativeCompactShadowPackets.Input shadowInput(NativeDisplayShadowAdmission.ActiveFrame f){var p=f.targetPosition();return new NativeCompactShadowPackets.Input(p.x(),p.y(),p.z(),f.radius(),f.strength(),0,0);}

    /** Original source particle pages are already authenticated rank-native
     * bytes, not CIJ1 geometry. Explicit source admission only; compatible
     * historic captures remain dormant. Never reinterpret them through the
     * endpoint or geometry rank codecs. */
    public Map<String,Integer> registerOriginalParticles(World world,UUID viewer,String group,
            List<NativeParticleSourceCohort.Frame> source)throws Exception{
        mainThread();if(!diagnostic||rankGeneration==null||source.isEmpty())throw new IllegalArgumentException("No admitted original particle rank generation");
        var cohort=new NativeParticleSourceCohort(packSha1,source);List<Initial> in=new ArrayList<>();
        for(var f:source){var p=f.pinned();var scope=p.scope();
            if(!world.getUID().equals(scope.targetWorld())||scope.targetViewer()!=null&&!viewer.equals(scope.targetViewer())||
                !packSha1.equals(p.packSHA1())||!rankGeneration.rankPaletteSHA256().equals(p.rankPaletteSHA256())||
                !rankGeneration.fixedTailSHA256().equals(p.fixedRankTailSHA256()))throw new IllegalArgumentException("Foreign original particle world/viewer/resource generation");
            in.add(new Initial(p.key(),f.snapshot(),f.mutableRanges(),NativeCompactIndexedBank.Kind.PRIVATE_RAW_MATERIAL,null));
        }
        var ids=register(world,viewer,group,in,null,null,null);particleCohorts.put(group,cohort);return ids;
    }
    public NativeSourceFramePlan<NativeParticleSourceCohort.Result> prepareOriginalParticleActivation(String group,NativeParticleSourceCohort.Authority sourceAuthority){
        mainThread();var p=particleCohorts.get(group);if(p==null)throw new IllegalArgumentException("Unknown original particle cohort");return p.prepareActivation(sourceAuthority);
    }
    public NativeSourceFramePlan<NativeParticleSourceCohort.Result> prepareOriginalParticleRetirement(String group){
        mainThread();var p=particleCohorts.get(group);if(p==null)throw new IllegalArgumentException("Unknown original particle cohort");return p.prepareRetirement();
    }
    public boolean retireOriginalParticlesIfInvalid(String group,long targetClientTick,NativeParticleSourceCohort.Scope verifiedScope,Map<String,String> verifiedAirDigest)throws Exception{
        mainThread();var p=particleCohorts.get(group);if(p==null)throw new IllegalArgumentException("Unknown original particle cohort");
        if(!p.requiresRetirement(targetClientTick,verifiedScope,verifiedAirDigest))return false;
        publishPreparedSourceFrames(Map.of(group,p.prepareRetirement()));release(group);return true;
    }

    /** A single native update can carry independently source-qualified render
     * command families; no per-family network/frame boundary. The source
     * semantic coordinator is still responsible for authentic shared clocks. */
    public void updateMixedSourceFrame(Map<String,List<NativeOriginalSceneCohort.Input>> scenes,
            Map<String,List<NativeGikConnectedContextCohort.Input>> connected)throws Exception{
        mainThread();if(!diagnostic||scenes.isEmpty()&&connected.isEmpty())throw new IllegalArgumentException("No admitted mixed renderer source frame");
        Map<String,NativeSourceFramePlan<?>> plans=new LinkedHashMap<>();
        try{
            for(var e:scenes.entrySet()){Group g=group(e.getKey());if(g.scene==null)throw new IllegalArgumentException("Not an original scene group");plans.put(e.getKey(),g.scene.prepare(e.getValue()));}
            for(var e:connected.entrySet()){Group g=group(e.getKey());if(g.connected==null||plans.containsKey(e.getKey()))throw new IllegalArgumentException("Not an independent connected source group");plans.put(e.getKey(),g.connected.prepare(e.getValue()));}
        }catch(Exception invalid){for(var plan:plans.values())plan.abandon();throw invalid;}
        publishPreparedSourceFrames(plans);
    }
    /** Whole original source frame, regardless of render operation class.
     * Each plan is independently source-admitted and its actual common
     * source frame token is checked before any target native packet send. */
    public void publishUniversalSourceFrame(NativeUniversalSourceFrame coordinator,NativeUniversalSourceFrame.Frame frame,byte[] originalAuthority,List<NativeUniversalSourceFrame.Operation> operations)throws Exception{
        mainThread();if(!diagnostic||!packSha1.equals(frame.scope().packSHA1()))throw new IllegalArgumentException("Unqualified universal source frame pack");
        for(var op:operations){Group g=group(op.group());if(!g.world.getUID().equals(frame.scope().targetWorld())||!g.viewers.equals(Set.of(frame.scope().targetViewer())))throw new IllegalArgumentException("Mixed universal source target world/viewer");}
        coordinator.publish(frame,originalAuthority,operations,this::publishPreparedSourceFrames);
    }

    /** One transport for any source operation admission adapter. All pages
     * must be already bound to this exact pack, world and group, and each
     * source plan must be complete for its group. No renderer-kind switch. */
    public void publishPreparedSourceFrames(Map<String,NativeSourceFramePlan<?>> submitted)throws Exception{
        mainThread();if(!diagnostic||submitted.isEmpty())throw new IllegalArgumentException("No admitted original operation frame");
        Map<String,NativeSourceFramePlan<?>> plans=new LinkedHashMap<>(submitted);
        Group union;
        try{
            Group first=group(plans.keySet().iterator().next());List<String> keys=new ArrayList<>();
            for(var e:plans.entrySet()){
                Group g=group(e.getKey());var plan=e.getValue();
                if(!first.world.equals(g.world)||!first.viewers.equals(g.viewers)||!packSha1.equals(plan.packSha1())||
                    !Set.copyOf(g.keys).equals(plan.pageKeys()))throw new IllegalArgumentException("Mixed renderer worlds, viewers or immutable page leases");
                keys.addAll(g.keys);
            }
            union=new Group(first.world,List.copyOf(keys),first.viewers,null,null,null);
        }catch(Exception invalid){for(var plan:new LinkedHashSet<>(plans.values()))if(plan!=null)try{plan.abandon();}catch(IllegalStateException ignored){}throw invalid;}
        NativeSourceFramePlan.publishAll(List.copyOf(plans.values()),(pack,pages,revs,rect,bytes)->publishRaw(union,pack,pages,revs,rect,bytes));
    }

    /** Subscribe another same-world viewer without reallocating pages. */
    public void subscribe(String id,UUID who)throws Exception{
        Group g=group(id);Player p=viewer(who,g.world);if(g.viewers.contains(who))return;
        if(particleCohorts.containsKey(id)||sourceOperationCohorts.containsKey(id)||groupedActorCohorts.containsKey(id)||stockShadows.containsKey(id))throw new IllegalArgumentException("Original particle clock/viewer requires a separate authenticated binding");
        List<Object> packets=new ArrayList<>();
        for(String k:g.keys)packets.add(nativePackets.packet(session.mapId(k),session.snapshot(k)));
        for(String k:g.keys)for(var f:require(k).frames){packets.add(f.spawn());packets.add(f.metadata());}
        nativePackets.send(p,nativePackets.bundle(packets));g.viewers.add(who);
    }
    /** Fixed proxy is only a generic native map carrier; never a collision
     * replacement and never an automatically guessed source model. */
    record CarrierAnchor(int x,int y,int z,String face){}
    public UUID attachCarrier(String id,String key,int x,int y,int z,String face)throws Exception{
        return attachAdmittedCarrierCohort(id,key,List.of(new CarrierAnchor(x,y,z,face))).getFirst();
    }
    /** Shared packet map may have more than one physical carrier only when a
     * compiler admission adapter supplies the complete exact anchor cohort.
     * No public unqualified multi-frame attach. One map revision, one native
     * spawn/metadata bundle, separately tracked native frame UUIDs. */
    private List<UUID> attachAdmittedCarrierCohort(String id,String key,List<CarrierAnchor> anchors)throws Exception{
        return attachAdmittedCarrierCohorts(id,Map.of(key,anchors)).get(key);
    }
    private Map<String,List<UUID>> attachAdmittedCarrierCohorts(String id,Map<String,List<CarrierAnchor>> source)throws Exception{
        mainThread();Group g=group(id);if(source.isEmpty())throw new IllegalArgumentException("Empty native carrier cohort");
        Set<CarrierAnchor> unique=new HashSet<>();long count=0;
        for(var e:source.entrySet()){
            Page p=require(e.getKey());var anchors=List.copyOf(e.getValue());if(!g.keys.contains(e.getKey())||p.kind!=NativeCompactIndexedBank.Kind.PRIVATE_RAW_MATERIAL||!diagnostic||!p.frames.isEmpty()||anchors.isEmpty()||anchors.size()>256)throw new IllegalArgumentException("Unqualified compact source native presentation cohort");
            for(var a:anchors)if(!unique.add(a)||Math.abs((long)a.x)>30000000L||Math.abs((long)a.z)>30000000L||a.y<g.world.getMinHeight()||a.y>=g.world.getMaxHeight()||!Set.of("UP","DOWN","NORTH","SOUTH","EAST","WEST").contains(a.face))throw new IllegalArgumentException("Unqualified exact source native carrier anchor");count+=anchors.size();
        }
        nativePackets.requireCoherentPacketCount(2L*count);
        Map<String,List<NativeCompactPacketAccess.PacketCarrier>> frames=new LinkedHashMap<>();List<Object> packets=new ArrayList<>();Set<Integer> ids=new HashSet<>();Set<UUID> uuids=new HashSet<>();
        for(var e:source.entrySet()){Page p=require(e.getKey());ItemStack stack=null;if(p.nativeData!=null){stack=new ItemStack(Material.FILLED_MAP);MapMeta meta=(MapMeta)stack.getItemMeta();meta.setMapView(p.map);stack.setItemMeta(meta);}List<NativeCompactPacketAccess.PacketCarrier> row=new ArrayList<>();
            for(var a:e.getValue()){var f=stack==null?nativePackets.packetFrame(g.world,a.x,a.y,a.z,a.face,session.mapId(e.getKey())):nativePackets.packetFrame(g.world,a.x,a.y,a.z,a.face,stack);if(!ids.add(f.id())||!uuids.add(f.uuid()))throw new IllegalStateException("Duplicate native frame identity");row.add(f);packets.add(f.spawn());packets.add(f.metadata());}frames.put(e.getKey(),row);
        }
        Object bundle=nativePackets.bundle(packets);for(var e:frames.entrySet())require(e.getKey()).frames.addAll(e.getValue());
        for(UUID who:List.copyOf(g.viewers)){Player player=Bukkit.getPlayer(who);if(player==null||!player.isOnline()||!ready.contains(who)||!g.world.equals(player.getWorld())){g.viewers.remove(who);continue;}try{nativePackets.send(player,bundle);}catch(Exception failed){removeViewer(who);}}
        Map<String,List<UUID>> result=new LinkedHashMap<>();for(var e:frames.entrySet())result.put(e.getKey(),e.getValue().stream().map(NativeCompactPacketAccess.PacketCarrier::uuid).toList());return Map.copyOf(result);
    }

    public NativeCompactActorCohort.Result updateOriginalActors(String id,List<NativeCompactActorCohort.Input> update)throws Exception{
        mainThread();Group g=group(id);if(g.actors==null||!diagnostic)throw new IllegalArgumentException("Unknown source actor cohort");
        return g.actors.publish(update,(pack,keys,revs,rect,bytes)->publishRaw(g,pack,keys,revs,rect,bytes));
    }
    private long[] publishRaw(Group g,String pack,String[] keys,long[] revs,int[][] rect,byte[][][] bytes)throws Exception{
        List<NativeRenderPageSession.SparseUpdate> next=new ArrayList<>();
        for(int i=0;i<keys.length;i++){
            if(!g.keys.contains(keys[i]))throw new IllegalArgumentException("Source native page outside group");
            List<NativeRenderPageSession.Patch> patches=new ArrayList<>();
            for(int j=0;j<bytes[i].length;j++){
                var patch=new NativeRenderPageSession.Patch(rect[i][j*4],rect[i][j*4+1],rect[i][j*4+2],rect[i][j*4+3],bytes[i][j]);
                var wire=require(keys[i]).wireDescriptor;patches.add(wire==null?patch:wire.transcodePatch(patch));
            }
            next.add(new NativeRenderPageSession.SparseUpdate(keys[i],revs[i],patches));
        }
        session.publishSparse(pack,next,deltas->send(g,deltas));
        return Arrays.stream(keys).mapToLong(session::revision).toArray();
    }
    private void send(Group g,List<NativeRenderPageSession.Delta> deltas)throws Exception{
        // Preserve one native transaction even when the exact sparse patch
        // set exceeds native packet count. Coalesce only the cheapest raw
        // rectangles; untouched raw bytes are copied from the exact current page.
        var wireDeltas=NativeBundlePatchPlanner.fit(deltas,nativePackets.nativeBundleLimit(),session::snapshot);
        long count=wireDeltas.stream().mapToLong(d->d.patches().size()).sum();
        nativePackets.requireCoherentPacketCount(count);
        if(count==0)return;
        List<Object> packets=new ArrayList<>((int)count);
        for(var d:wireDeltas)for(var p:d.patches())packets.add(nativePackets.packet(d.mapId(),p));
        Object b=nativePackets.bundle(packets);
        for(UUID id:List.copyOf(g.viewers)){
            Player player=Bukkit.getPlayer(id);
            if(player==null||!player.isOnline()||!ready.contains(id)||!player.getWorld().equals(g.world)){g.viewers.remove(id);continue;}
            try{nativePackets.send(player,b);}catch(Exception error){removeViewer(id);}
        }
        // Native saved-map backing bytes reflect exactly accepted raw cohort.
        for(var d:deltas){Page p=require(d.key());for(var rect:d.patches()){
            byte[] data=rect.colors();for(int y=0;y<rect.height();y++)System.arraycopy(data,y*rect.width(),p.nativeColors,(rect.y()+y)*128+rect.x(),rect.width());
        }if(p.nativeData!=null)nativePackets.dirty(p.nativeData);}
    }
    public void release(String id){
        Group g=groups.remove(id);if(g==null)return;particleCohorts.remove(id);sourceOperationCohorts.remove(id);groupedActorCohorts.remove(id);if(g.actors!=null)g.actors.retire();if(g.connected!=null)g.connected.retire();if(g.scene!=null)g.scene.retire();
        for(UUID who:g.viewers){Player player=Bukkit.getPlayer(who);if(player!=null&&player.isOnline()&&player.getWorld().equals(g.world))removeClientFrames(player,g,id);}
        stockShadows.remove(id);for(String k:g.keys){pages.remove(k);session.remove(k);}
    }
    @Override public void onDisable(){for(String id:List.copyOf(groups.keySet()))release(id);ready.clear();}
}
