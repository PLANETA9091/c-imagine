package dev.cim.f2v;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Scoped, authentic native simulation delta admission. The host cannot turn
 * a partial assembly or partial block transaction into a visible commit.
 * Does not simulate source physics or replace native collision carriers.
 */
final class NativeBehaviorIngress {
    record Scope(UUID sourceWorld,String lifetime,String registrySha,String resourceSha) {
        Scope {
            if(sourceWorld==null||lifetime==null||lifetime.isBlank()||lifetime.length()>128
                    ||registrySha==null||!registrySha.matches("[0-9a-f]{64}")
                    ||resourceSha==null||!resourceSha.matches("[0-9a-f]{64}"))
                throw new IllegalArgumentException("Invalid authoritative behavior identity");
        }
        void check(JsonObject row) {
            if(!sourceWorld.toString().equals(row.get("worldUUID").getAsString())
                    ||!lifetime.equals(row.get("sourceLifetime").getAsString())
                    ||!registrySha.equals(row.get("registrySHA256").getAsString())
                    ||!resourceSha.equals(row.get("resourceGenerationSHA256").getAsString()))
                throw new IllegalArgumentException("Foreign native simulation identity");
        }
    }
    private final Scope scope;
    private final NativeBehaviorSceneIndex sceneIndex=new NativeBehaviorSceneIndex();
    private NativeBehaviorSceneIndex.Plan scenePlan;
    private final NativeBehaviorOpticalTileIndex opticalTiles=new NativeBehaviorOpticalTileIndex();
    private NativeBehaviorOpticalTileIndex.Plan opticalPlan;
    private final NativeBehaviorRenderFieldIndex renderFields=new NativeBehaviorRenderFieldIndex();
    private NativeBehaviorRenderFieldIndex.Plan fieldPlan;
    private NativeBehaviorRenderFieldCatalog fieldCatalog;
    private NativeBehaviorSourceRegistry registry;
    private boolean liveProtocolVerified;
    private String privateMenuRegistrySHA;
    private final java.util.NavigableMap<Long,Long> appliedNativeTicks=new java.util.TreeMap<>();
    private NativeBehaviorWorldMirrorIndex worldMirror;
    private NativeBehaviorWorldMirrorIndex.Plan worldPlan;
    private static final int CAP=8192, MAX_BATCH=2048, MAX_JSON=16*1024*1024;
    private long cursor, applied, offered, lastServerTick=-1;
    private int pendingChars;
    private boolean requiresSnapshot;
    private final ArrayList<JsonObject> pending=new ArrayList<>();
    private JsonObject commit;
    NativeBehaviorIngress(Scope scope,long verifiedSnapshotCursor) {this(scope,verifiedSnapshotCursor,null);}
    NativeBehaviorIngress(Scope scope,long verifiedSnapshotCursor,JsonArray fullSceneSnapshot) {
        this.scope=scope;
        if(verifiedSnapshotCursor<0)throw new IllegalArgumentException("Invalid verified snapshot cursor");
        cursor=applied=offered=verifiedSnapshotCursor;
        if(verifiedSnapshotCursor>0&&fullSceneSnapshot==null)throw new IllegalArgumentException("Resumed source requires exact full scene snapshot");
        if(fullSceneSnapshot!=null){for(var value:fullSceneSnapshot)scope.check(value.getAsJsonObject());var snapshot=sceneIndex.prepare(fullSceneSnapshot);sceneIndex.commit(snapshot);}
    }
    void bindRegistry(NativeBehaviorSourceRegistry registry){
        if(this.registry!=null||!scope.equals(registry.scope()))throw new IllegalArgumentException("Wrong native source registry binding");this.registry=registry;this.worldMirror=new NativeBehaviorWorldMirrorIndex(registry);
    }
    void installWorldSection(String exactSourceSection){if(worldMirror==null)throw new IllegalStateException("Verify source registry first");worldMirror.install(exactSourceSection);}
    void releaseWorldSection(NativeBehaviorWorldMirrorIndex.SectionKey section){if(worldMirror==null)throw new IllegalStateException("Verify source registry first");worldMirror.release(section);}
    void bindRenderFieldCatalog(NativeBehaviorRenderFieldCatalog catalog){
        if(!registryBound()||liveProtocolVerified||fieldCatalog!=null||!scope.equals(catalog.scope()))throw new IllegalArgumentException("Unverified original native dynamic field catalog");
        fieldCatalog=catalog;
    }
    String pendingRenderFieldTuple(String subscription){
        if(!liveProtocolVerified||fieldPlan==null||commit==null)throw new IllegalStateException("No complete admitted source render field tick");
        return renderFields.tuple(fieldPlan,subscription).toString();
    }
    List<NativeBehaviorWorldCommit.Change> pendingNativeWorldChanges(){
        if(!liveProtocolVerified||worldPlan==null||commit==null)throw new IllegalStateException("No complete admitted native source world transaction");
        return worldPlan.changes();
    }
    void requireMovingSource(NativeMovingSceneCohort.Identity identity){
        if(!liveProtocolVerified||!registryBound()||!scope.equals(new Scope(UUID.fromString(identity.worldUuid()),identity.sourceLifetime(),identity.registrySha256(),identity.resourceGenerationSha256()))
            ||registry.count()!=identity.sourceRegistryStateCount())throw new IllegalArgumentException("Unverified original native moving source authority");
    }
    boolean registryBound(){return registry!=null;}
    void authorizeLiveProtocol(String authenticatedSourceInfo){
        if(!registryBound()||authenticatedSourceInfo==null||authenticatedSourceInfo.length()>64*1024)throw new IllegalArgumentException("Unverified native source handshake");
        var info=JsonParser.parseString(authenticatedSourceInfo).getAsJsonObject();scope.check(info);
        if(!"cim.native-behavior-source-info.v1".equals(info.get("schema").getAsString())
            ||info.get("nativeBehaviorVersion").getAsInt()!=2)throw new IllegalArgumentException("Unsupported native simulation protocol");
        var capabilities=info.getAsJsonObject("capabilities");
        for(String key:List.of("verifiedRegistry","finalWorldCommitMetadata","opticalSubscriptions","completeTickCohorts"))
            if(!capabilities.has(key)||!capabilities.get(key).getAsBoolean())throw new IllegalArgumentException("Native source lacks "+key);
        boolean hasFields=capabilities.has("primitiveRenderFields")&&capabilities.get("primitiveRenderFields").getAsBoolean();
        if(hasFields){if(fieldCatalog==null)throw new IllegalArgumentException("Pin original native dynamic field catalog before live source connection");fieldCatalog.checkSourceInfo(info);}
        else if(fieldCatalog!=null)throw new IllegalArgumentException("Native source did not acknowledge pinned dynamic field catalog");
        if(capabilities.has("privateNativeMenuLocalCapability")&&capabilities.get("privateNativeMenuLocalCapability").getAsBoolean()){
            String digest=info.get("menuRegistrySHA256").getAsString();
            if(!digest.matches("[0-9a-f]{64}"))throw new IllegalArgumentException("Invalid actual original menu registry");
            privateMenuRegistrySHA=digest;
        }
        liveProtocolVerified=true;
    }
    /** Trusted authenticated source actor session adapter only. Private menu
     * is not a world-ledger row and never becomes a shared renderer page. */
    dev.cim.hud.NativeMenuCohortProjection bindPrivateMenu(UUID authenticatedViewer,UUID authenticatedPrivateSourceChannel){
        if(!liveProtocolVerified||privateMenuRegistrySHA==null||requiresSnapshot||!registryBound())throw new IllegalStateException("Original source private menu authority not verified");
        return new dev.cim.hud.NativeMenuCohortProjection(new dev.cim.hud.NativeMenuCohortProjection.Scope(scope.sourceWorld(),scope.lifetime(),scope.registrySha(),scope.resourceSha(),privateMenuRegistrySHA),authenticatedViewer,authenticatedPrivateSourceChannel);
    }
    private void verifyPrivateMenu(dev.cim.hud.NativeMenuCohortProjection menu){
        if(!liveProtocolVerified||privateMenuRegistrySHA==null||requiresSnapshot||!new dev.cim.hud.NativeMenuCohortProjection.Scope(scope.sourceWorld(),scope.lifetime(),scope.registrySha(),scope.resourceSha(),privateMenuRegistrySHA).equals(menu.scope()))throw new IllegalStateException("Wrong verified private source scope");
    }
    dev.cim.hud.NativeMenuCohortProjection.Plan preparePrivateMenu(dev.cim.hud.NativeMenuCohortProjection menu,UUID caller,JsonObject authenticatedPrivatePoll){
        verifyPrivateMenu(menu);if(commit==null)throw new IllegalStateException("No offered complete source tick");
        return menu.prepare(caller,authenticatedPrivatePoll,commit.getAsJsonObject("commit").get("sourceServerTick").getAsLong(),offered);
    }
    /** Independent viewer-private UI can catch up to an already applied
     * original game tick while world physics continues. Only exact applied
     * tick/sequence pairs are allowed, and source actions carry the committed lease. */
    dev.cim.hud.NativeMenuCohortProjection.Plan preparePrivateMenuForAppliedTick(dev.cim.hud.NativeMenuCohortProjection menu,UUID caller,JsonObject authenticatedPrivatePoll){
        verifyPrivateMenu(menu);
        long watermark=authenticatedPrivatePoll.get("throughNativeCommitTick").getAsLong();
        var actual=appliedNativeTicks.floorEntry(watermark);
        if(actual==null||actual.getKey()<=menu.appliedSourceServerTick())return null;
        return menu.prepare(caller,authenticatedPrivatePoll,actual.getKey(),actual.getValue());
    }
    long appliedPrivateMenu(dev.cim.hud.NativeMenuCohortProjection menu,dev.cim.hud.NativeMenuCohortProjection.Plan plan){
        verifyPrivateMenu(menu);Long through=appliedNativeTicks.get(plan.sourceServerTick());
        if(through==null||through.longValue()!=plan.sharedWorldThrough())throw new IllegalStateException("Private menu is not an actually applied native tick");
        return menu.commit(plan,through);
    }
    long cursor(){return cursor;}
    long applied(){return applied;}
    boolean requiresSnapshot(){return requiresSnapshot;}
    /** Acknowledge only after the external source compiler commits all scene/block/menu changes together. */
    void applied(long through){
        if(requiresSnapshot||commit==null||through!=offered)throw new IllegalStateException("No matching complete native behavior commit");
        sceneIndex.commit(scenePlan);scenePlan=null;opticalTiles.applied(opticalPlan);opticalPlan=null;renderFields.applied(fieldPlan);fieldPlan=null;
        if(worldPlan!=null){worldMirror.applied(worldPlan);worldPlan=null;}long tick=commit.getAsJsonObject("commit").get("sourceServerTick").getAsLong();
        appliedNativeTicks.put(tick,through);while(appliedNativeTicks.size()>256)appliedNativeTicks.pollFirstEntry();
        applied=through;commit=null;pending.clear();pendingChars=0;
    }
    /** Returns the next complete commit; unconsumed rows must be re-polled. */
    String admit(String raw){
        if(requiresSnapshot)throw new IllegalStateException("Native behavior requires scoped resnapshot");
        if(commit!=null)return commit.toString();
        try {
            if(raw==null||raw.length()>MAX_JSON)throw new IllegalArgumentException("Native source batch extent");
            JsonObject batch=JsonParser.parseString(raw).getAsJsonObject();
            if(!"cim.native-behavior-delta.v1".equals(batch.get("schema").getAsString())
                    ||!"ok".equals(batch.get("status").getAsString())||batch.get("after").getAsLong()!=cursor)
                throw new IllegalArgumentException("Native source cursor or source gap");
            JsonArray events=batch.getAsJsonArray("events");
            long high=batch.get("highWater").getAsLong();
            if(events.size()>MAX_BATCH||high<cursor)throw new IllegalArgumentException("Native source range");
            for(var value:events){
                JsonObject row=value.getAsJsonObject();scope.check(row);if(registry!=null)registry.validate(row);
                long seq=row.get("sequence").getAsLong(),tick=row.get("sourceTick").getAsLong(), serverTick=row.get("sourceServerTick").getAsLong();
                String event=row.get("event").getAsString();
                if(seq!=cursor+1||seq>high||tick<0||serverTick<lastServerTick||event.isBlank()||event.equals("gap"))
                    throw new IllegalArgumentException("Invalid native behavior sequence");
                cursor=seq;lastServerTick=serverTick;
                if(event.equals("tick-commit")){
                    if(!row.has("cohortComplete")||!row.get("cohortComplete").getAsBoolean())throw new IllegalArgumentException("Incomplete native tick cohort");
                    var result=new JsonObject();result.addProperty("schema","cim-native-behavior-cohort-v1");
                    result.addProperty("through",seq);result.addProperty("sourceTick",tick);
                    var rows=new JsonArray();pending.forEach(rows::add);result.add("events",rows);
                    result.add("commit",row.deepCopy());
                    scenePlan=sceneIndex.prepare(rows);result.add("rawSceneDeltas",NativeBehaviorSceneIndex.toJson(scenePlan));
                    opticalPlan=opticalTiles.prepare(rows,row,registry,serverTick);result.add("rawOpticalTileDeltas",NativeBehaviorOpticalTileIndex.toJson(opticalPlan));
                    fieldPlan=renderFields.prepare(rows,row,registry,fieldCatalog,serverTick);result.add("rawRenderFieldDeltas",NativeBehaviorRenderFieldIndex.toJson(fieldPlan));
                    if(liveProtocolVerified){
                        var world=NativeBehaviorWorldCommit.decode(rows,registry,serverTick);
                        worldPlan=worldMirror.prepare(world,serverTick);
                        result.addProperty("finalOriginalWorldCommitCount",world.size());
                        result.addProperty("finalOriginalNativeWorldMetadataVerified",true);
                    }
                    offered=seq;commit=result;
                    return result.toString();
                }
                pendingChars=Math.addExact(pendingChars,row.toString().length());
                if(pending.size()>=CAP||pendingChars>MAX_JSON)throw new IllegalArgumentException("Native behavior cohort overflow");
                pending.add(row.deepCopy());
            }
            return null;
        }catch(RuntimeException refused){requiresSnapshot=true;pending.clear();pendingChars=0;commit=null;
            if(scenePlan!=null){sceneIndex.abort(scenePlan);scenePlan=null;}
            if(opticalPlan!=null){opticalTiles.abort(opticalPlan);opticalPlan=null;}
            if(fieldPlan!=null){renderFields.abort(fieldPlan);fieldPlan=null;}
            if(worldPlan!=null){worldMirror.abort(worldPlan);worldPlan=null;}throw refused;}
    }
}
