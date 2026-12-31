package dev.cim.f2v;

import com.google.gson.*;
import java.util.*;

/** Connect a complete authenticated source tick cohort to an existing
 * compiler-admitted moving native page cohort. Dynamic source cells and raw
 * pose only; immutable source model bank is neither chosen nor regenerated
 * here. New/retired source tile coverage requires explicit compiler rebind. */
public final class NativeBehaviorMovingPageBridge {
    public record Registered(NativeMovingSceneCohort cohort,Map<String,Integer> stableNativeMapIds){public Registered{stableNativeMapIds=Map.copyOf(stableNativeMapIds);}}
    public record Prepared(NativeScenePoseWire.SourcePair pose,long sourceEpoch,
                           List<NativeRawTileEncoder.CellUpdate> rawCells,boolean sourceRemoved) {
        public Prepared {rawCells=List.copyOf(rawCells);}
    }
    /** A source tick can advance independent moving roots together. Parent-local
     * children are deliberately not admitted by this root-only encoder. */
    public record GroupUpdate(Prepared prepared,NativeMovingSceneCohort target,
            NativeMovingSceneCohort.Identity identity,long previousSequence,long nextSequence,
            List<NativeMovingSceneCohort.PageInput> rawChannels){
        public GroupUpdate {Objects.requireNonNull(prepared);Objects.requireNonNull(target);
            Objects.requireNonNull(identity);rawChannels=List.copyOf(rawChannels);}
    }
    @FunctionalInterface public interface GroupSink {
        long[] publish(String pack,NativeMovingSceneCohort.Identity[] identities,long[] priorSequence,
            long[] nextSequence,long[] ticks,String[] keys,int[] slots,long[] revisions,
            int[][] rectangles,byte[][][] bytes)throws Exception;
    }
    public static List<NativeMovingSceneCohort.Result> publishGroupToHost(List<GroupUpdate> updates,
            GalleryPlugin host,String targetWorld)throws Exception{
        return publishGroup(updates,(pack,ids,prior,next,ticks,keys,slots,revisions,rectangles,bytes)->
            host.nativeRendererPublishBehaviorMovingSceneGroup(targetWorld,pack,ids,prior,next,ticks,keys,slots,revisions,rectangles,bytes));
    }
    /** Prepare every admitted root first, publish a single native bundle, then
     * validate the complete acknowledgement before committing local revisions. */
    public static List<NativeMovingSceneCohort.Result> publishGroup(List<GroupUpdate> updates,GroupSink sink)throws Exception{
        updates=List.copyOf(updates);Objects.requireNonNull(sink);
        if(updates.isEmpty())throw new IllegalArgumentException("Empty original moving root group");
        int n=updates.size(); String pack=updates.getFirst().target.packSha1();
        var first=updates.getFirst().identity;
        var ids=new NativeMovingSceneCohort.Identity[n];long[] prior=new long[n], next=new long[n], ticks=new long[n];
        Set<UUID> scenes=new HashSet<>();Set<String> pageKeys=new HashSet<>();
        List<NativeMovingSceneCohort.PublicationPlan> plans=new ArrayList<>();
        List<String> keys=new ArrayList<>();List<Integer> slots=new ArrayList<>();List<Long> revs=new ArrayList<>();
        List<int[]> rects=new ArrayList<>();List<byte[][]> bytes=new ArrayList<>();
        boolean sent=false;int committed=0;
        try{
            for(int i=0;i<n;i++){
                var u=updates.get(i);var id=u.identity;var prep=u.prepared;
                if(prep.sourceRemoved||prep.pose==null||!pack.equals(u.target.packSha1())||!scenes.add(id.sceneUuid())
                    ||!first.worldUuid().equals(id.worldUuid())||!first.dimension().equals(id.dimension())
                    ||!first.sourceLifetime().equals(id.sourceLifetime())||!first.registrySha256().equals(id.registrySha256())
                    ||first.sourceRegistryStateCount()!=id.sourceRegistryStateCount()||!first.resourceGenerationSha256().equals(id.resourceGenerationSha256())
                    ||prep.pose.sourceTick1()!=updates.getFirst().prepared.pose.sourceTick1()
                    ||u.previousSequence<0||u.nextSequence<=u.previousSequence)
                    throw new IllegalArgumentException("Mixed/duplicate/stale original moving root group");
                ids[i]=id;prior[i]=u.previousSequence;next[i]=u.nextSequence;ticks[i]=prep.pose.sourceTick1();
                var plan=u.target.prepareUpdate(id,u.target.epoch(),prep.sourceEpoch,prep.pose,prep.rawCells,u.rawChannels);plans.add(plan);
                var pKeys=plan.keys();var pRevs=plan.expectedRevisions();var pRects=plan.rectangles();var pRaw=plan.rawRectangles();
                for(int j=0;j<pKeys.length;j++){
                    if(!pageKeys.add(pKeys[j]))throw new IllegalArgumentException("Native page owned by multiple moving roots");
                    keys.add(pKeys[j]);slots.add(i);revs.add(pRevs[j]);rects.add(pRects[j]);bytes.add(pRaw[j]);
                }
            }
            sent=true;
            long[] ack=sink.publish(pack,ids,prior,next,ticks,keys.toArray(String[]::new),
                slots.stream().mapToInt(Integer::intValue).toArray(),revs.stream().mapToLong(Long::longValue).toArray(),
                rects.toArray(int[][]::new),bytes.toArray(byte[][][]::new));
            if(ack==null||ack.length!=keys.size())throw new IllegalStateException("Native group acknowledgement extent");
            List<long[]> slices=new ArrayList<>();int at=0;
            for(int i=0;i<n;i++){
                int length=plans.get(i).keys().length;long[] slice=Arrays.copyOfRange(ack,at,at+length);at+=length;
                updates.get(i).target.validateAcknowledgement(plans.get(i),slice);slices.add(slice);
            }
            List<NativeMovingSceneCohort.Result> out=new ArrayList<>();
            for(int i=0;i<n;i++){out.add(updates.get(i).target.commitPrepared(plans.get(i),slices.get(i)));committed++;}
            return List.copyOf(out);
        }catch(Exception e){
            for(int i=committed;i<plans.size();i++)try{updates.get(i).target.abortPrepared(plans.get(i),sent);}
                catch(RuntimeException abortFailure){e.addSuppressed(abortFailure);}
            throw e;
        }
    }
    private NativeBehaviorMovingPageBridge(){}
    public static Prepared prepare(String admittedCohort,NativeMovingSceneCohort.Identity identity,long alias,
                                   long currentEpoch,long currentGeometryRevision){
        var cohort=JsonParser.parseString(admittedCohort).getAsJsonObject();
        if(!"cim-native-behavior-cohort-v1".equals(cohort.get("schema").getAsString()))throw new IllegalArgumentException("Unadmitted source tick cohort");
        long tick=cohort.getAsJsonObject("commit").get("sourceServerTick").getAsLong();
        UUID scene=identity.sceneUuid();String dimension=identity.dimension();
        var scope=new NativeBehaviorIngress.Scope(UUID.fromString(identity.worldUuid()),identity.sourceLifetime(),identity.registrySha256(),identity.resourceGenerationSha256());
        scope.check(cohort.getAsJsonObject("commit"));
        JsonObject snapshot=null,previous=null,transform=null;
        for(var item:cohort.getAsJsonArray("rawSceneDeltas")){
            var d=item.getAsJsonObject();if(!dimension.equals(d.get("dimension").getAsString())||!scene.toString().equals(d.get("sceneUUID").getAsString()))continue;
            String event=d.get("event").getAsString();
            if("scene-remove".equals(event))return new Prepared(null,currentEpoch,List.of(),true);
            if("scene-transform".equals(event)){
                if(transform!=null)throw new IllegalArgumentException("Duplicate exact original root pose in a source tick");
                snapshot=d.getAsJsonObject("originalSnapshotHeader");previous=d.has("previousOriginalTransform")?d.getAsJsonObject("previousOriginalTransform"):null;
                transform=d.getAsJsonObject("originalTransform");
            }
        }
        if(transform==null)return null; // No new original pose for this scene.
        scope.check(transform);scope.check(snapshot);if(previous!=null)scope.check(previous);
        long geometry=transform.get("sourceSceneRevision").getAsLong();
        if(geometry<currentGeometryRevision||snapshot.get("sourceSceneRevision").getAsLong()!=geometry
             ||transform.get("sourceServerTick").getAsLong()!=tick)throw new IllegalArgumentException("Original source geometry/pose revision mismatch");
        var pose=NativeBehaviorMovingPose.root(snapshot,previous,transform,alias,geometry,identity.poseGenerationSha256(),identity.poseBindingSha256());
        if(!pose.sourceGenerationSha256().equals(identity.poseGenerationSha256()))throw new IllegalArgumentException("Original scene pose generation mismatch");
        var changes=new LinkedHashMap<NativeRawTileEncoder.Pos,NativeRawTileEncoder.Cell>();
        for(var item:cohort.getAsJsonArray("rawOpticalTileDeltas")){
            var d=item.getAsJsonObject();if(!dimension.equals(d.get("dimension").getAsString())||!scene.toString().equals(d.get("sceneUUID").getAsString()))continue;
            if(d.get("released").getAsBoolean())throw new NativeRawTileEncoder.RepartitionRequired("Source optical tile was retired; retire/rebind renderer pages");
            if(d.get("sourceSceneRevision").getAsLong()!=geometry||d.get("sourceServerTick").getAsLong()!=tick)
                throw new IllegalArgumentException("Mixed source optical/geometry tick");
            for(var x:d.getAsJsonArray("rawOpticalCellUpdates")){
                var r=x.getAsJsonArray();if(r.size()!=10)throw new IllegalArgumentException("Original raw optical cell tuple");
                var at=new NativeRawTileEncoder.Pos(r.get(0).getAsInt(),r.get(1).getAsInt(),r.get(2).getAsInt());
                var cell=new NativeRawTileEncoder.Cell(r.get(3).getAsInt(),r.get(4).getAsInt(),r.get(5).getAsInt(),r.get(6).getAsInt(),
                    r.get(7).getAsInt(),r.get(8).getAsInt(),(int)r.get(9).getAsLong());
                var before=changes.putIfAbsent(at,cell);if(before!=null&&!before.equals(cell))throw new IllegalArgumentException("Overlapping source optical subscriptions disagree");
            }
        }
        var updates=new ArrayList<NativeRawTileEncoder.CellUpdate>();
        changes.forEach((at,cell)->updates.add(new NativeRawTileEncoder.CellUpdate(at,cell)));
        long epoch=geometry!=currentGeometryRevision||!updates.isEmpty()?tick:currentEpoch;
        if(epoch<currentEpoch||(geometry!=currentGeometryRevision||!updates.isEmpty())&&epoch==currentEpoch)
            throw new IllegalArgumentException("Original source raw epoch did not advance");
        return new Prepared(pose,epoch,updates,false);
    }
    public static NativeMovingSceneCohort.Result publishToHost(Prepared prepared,NativeMovingSceneCohort target,
            NativeMovingSceneCohort.Identity original,List<NativeMovingSceneCohort.PageInput> rawChannels,
            GalleryPlugin host,String targetWorld,long previousSourceSequence,long nextSourceSequence)throws Exception{
        return publish(prepared,target,original,rawChannels,(pack,keys,revisions,rectangles,bytes)->
            host.nativeRendererPublishBehaviorMovingScene(targetWorld,original,"",pack,previousSourceSequence,nextSourceSequence,
                prepared.pose().sourceTick1(),keys,revisions,rectangles,bytes));
    }
    public static NativeMovingSceneCohort.Result publish(Prepared prepared,NativeMovingSceneCohort target,
                   NativeMovingSceneCohort.Identity identity,List<NativeMovingSceneCohort.PageInput> rawChannels,
                   NativeMovingSceneCohort.Sink sink)throws Exception{
        if(prepared==null||prepared.sourceRemoved)throw new IllegalArgumentException("No admitted original scene update to publish");
        return target.publish(identity,target.epoch(),prepared.sourceEpoch,prepared.pose,prepared.rawCells,rawChannels,sink);
    }
}
