package dev.cim.f2v;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** One original source moving scene owns multiple admitted native map pages.
 * Raw cell indices and original pose are updated in ONE native sparse cohort,
 * rather than creating new visual entities or republishing geometry on motion.
 * Source authority supplies exact local state/light and raw original endpoints;
 * parent-local source children remain distinct and require their own admitted
 * source transform lane. A split is a new root lifetime, not a render parent.
 * Call on the same owner thread that owns the bound native page encoders.
 */
public final class NativeMovingSceneCohort {
    public record Identity(String worldUuid,String dimension,String sourceLifetime,UUID sceneUuid,
                           String registrySha256,int sourceRegistryStateCount,String resourceGenerationSha256,
                           String poseGenerationSha256,String poseBindingSha256) {
        public Identity {Objects.requireNonNull(sceneUuid);Objects.requireNonNull(poseGenerationSha256);Objects.requireNonNull(poseBindingSha256);
            new NativeRawTileEncoder.Identity(worldUuid,dimension,sourceLifetime,registrySha256,sourceRegistryStateCount,resourceGenerationSha256,"source-validation");}
    }
    public record PageInput(String key,List<NativeRawTileEncoder.ChannelUpdate> rawChannels){
        public PageInput{Objects.requireNonNull(key);rawChannels=List.copyOf(rawChannels);}
    }
    public record Result(long sourceEpoch,long poseTick,int visitedRawSubscribers,int changedNativeBytes,int rectangles,List<NativeRawTileEncoder.UnboundRoot> unbound) {
        public Result{unbound=List.copyOf(unbound);}
    }
    /** Match actual GalleryPlugin.nativeRendererPublishSparseCohort exactly. */
    @FunctionalInterface public interface Sink {
        long[] publish(String packSha1,String[] keys,long[] expectedRevisions,int[][] rectangles,byte[][][] rawRectangles) throws Exception;
    }
    private final Identity identity;
    private final String pack;
    private final byte[] palette;
    private final LinkedHashMap<String,NativeRawTileEncoder> pages=new LinkedHashMap<>();
    private final Map<NativeRawTileEncoder.Pos,List<String>> subscribers=new HashMap<>();
    private final Thread owner=Thread.currentThread();
    private long epoch,tick;
    private boolean retired,uncertain;

    public NativeMovingSceneCohort(Identity identity,String packSha1,byte[] nativePalette,List<NativeRawTileEncoder> initialPages){
        this.identity=Objects.requireNonNull(identity);if(packSha1==null||!packSha1.matches("[0-9a-f]{40}")||nativePalette.length!=192||initialPages.isEmpty())throw new IllegalArgumentException("Native scene publication identity");pack=packSha1;palette=nativePalette.clone();
        long[] first=null;Map<NativeRawTileEncoder.Pos,NativeRawTileEncoder.Cell> facts=new HashMap<>();
        for(var p:initialPages){var id=p.identity();if(!p.moving()||!same(id)||pages.putIfAbsent(id.logicalKey(),p)!=null)throw new IllegalArgumentException("Native moving page scene binding/duplicate");long[] pose=p.rawPoseWords();if(first==null){first=pose;epoch=p.sourceEpoch();tick=pose[7];}
            else if(p.sourceEpoch()!=epoch||!Arrays.equals(pose,first))throw new IllegalArgumentException("Initial moving pages disagree on source epoch/pose");
            for(int i=0;i<p.cellCount();i++){var pos=p.coordinate(i);var raw=p.rawCell(pos);var old=facts.putIfAbsent(pos,raw);if(old!=null&&!old.equals(raw))throw new IllegalArgumentException("Original moving overlap disagrees on raw source fact");subscribers.computeIfAbsent(pos,k->new ArrayList<>()).add(id.logicalKey());}
        }
    }
    private boolean same(NativeRawTileEncoder.Identity p){return p.worldUuid().equals(identity.worldUuid)&&p.dimension().equals(identity.dimension)&&p.sourceLifetime().equals(identity.sourceLifetime)&&p.registrySha256().equals(identity.registrySha256)&&p.sourceRegistryStateCount()==identity.sourceRegistryStateCount&&p.resourceGenerationSha256().equals(identity.resourceGenerationSha256);}
    private void live(){if(Thread.currentThread()!=owner||retired||uncertain)throw new IllegalStateException("Native moving scene inactive/outside owner or requires exact fresh rebind");}
    public long epoch(){return epoch;}
    public long poseTick(){return tick;}
    public int subscribedSourceCells(){return subscribers.size();}
    public void retire(){live();retired=true;}
    /** Unknown local raw cell outside the admitted tiles is a new partition
     * requirement, not a reason to synthesize geometry or keep stale pixels. */
    public Result publish(Identity authority,long priorEpoch,long sourceEpoch,NativeScenePoseWire.SourcePair pose,
                          List<NativeRawTileEncoder.CellUpdate> rawChanges,List<PageInput> rawChannels,Sink sink)throws Exception {
        live();if(!identity.equals(authority)||priorEpoch!=epoch||sourceEpoch<epoch||pose.sourceTick1()<=tick||!pose.basis().scene().equals(identity.sceneUuid)||
                !pose.sourceGenerationSha256().equals(identity.poseGenerationSha256)||!pose.sourceBindingSha256().equals(identity.poseBindingSha256))throw new IllegalArgumentException("Stale or wrong original moving scene authority");
        Objects.requireNonNull(sink);if(sourceEpoch==epoch&&!rawChanges.isEmpty())throw new IllegalArgumentException("Raw geometry/optical edits require a new authoritative scene epoch");
        byte[] poseRow=NativeScenePoseWire.encodeRoot(pose,palette);
        var routed=new HashMap<String,List<NativeRawTileEncoder.CellUpdate>>();Set<NativeRawTileEncoder.Pos> seen=new HashSet<>();int visits=0;
        for(var c:rawChanges){if(!seen.add(c.position()))throw new IllegalArgumentException("Duplicate moving source raw edit");var subs=subscribers.get(c.position());if(subs==null)throw new NativeRawTileEncoder.RepartitionRequired("Original moving source cell outside admitted native tiles");for(String key:subs){visits++;routed.computeIfAbsent(key,k->new ArrayList<>()).add(c);}}
        var channels=new HashMap<String,List<NativeRawTileEncoder.ChannelUpdate>>();for(var p:rawChannels)if(!pages.containsKey(p.key)||channels.put(p.key,p.rawChannels)!=null)throw new IllegalArgumentException("Unknown/duplicate source moving data page");
        var plans=new ArrayList<NativeRawTileEncoder.Plan>();var prepared=new ArrayList<NativeRawTileEncoder>();var unbound=new ArrayList<NativeRawTileEncoder.UnboundRoot>();int bytes=0,rectCount=0;
        try{
            for(var p:pages.values()){String key=p.identity().logicalKey();var plan=p.prepare(p.identity(),epoch,sourceEpoch,routed.getOrDefault(key,List.of()),channels.getOrDefault(key,List.of()),poseRow);plans.add(plan);prepared.add(p);unbound.addAll(plan.unboundRoots());bytes+=plan.changedNativeBytes();rectCount+=plan.rectangleCount();}
            int n=plans.size();String[] keys=new String[n];long[] revs=new long[n];int[][] rects=new int[n][];byte[][][] raw=new byte[n][][];
            for(int i=0;i<n;i++){var p=plans.get(i);keys[i]=prepared.get(i).identity().logicalKey();revs[i]=p.expectedTransportRevision();rects[i]=p.rectangles();raw[i]=p.rawRectangles();}
            long[] ack=sink.publish(pack,keys,revs,rects,raw);
            // If transport returned a malformed acknowledgement, packet state
            // is unknowable. Refuse all future packets until exact rebind;
            // never guess whether a potentially delivered scene changed.
            if(ack==null||ack.length!=n){uncertain=true;throw new IllegalStateException("Moving native transport acknowledgement extent");}
            for(int i=0;i<n;i++)if(ack[i]!=revs[i]+(plans.get(i).changedNativeBytes()==0?0:1)){uncertain=true;throw new IllegalStateException("Moving native transport acknowledgement revision");}
            for(int i=0;i<n;i++)prepared.get(i).commit(plans.get(i),ack[i]);
            epoch=sourceEpoch;tick=pose.sourceTick1();return new Result(epoch,tick,visits,bytes,rectCount,unbound);
        }catch(Exception e){for(int i=0;i<plans.size();i++){try{prepared.get(i).abort(plans.get(i));}catch(RuntimeException refused){uncertain=true;}}throw e;}
    }
}
