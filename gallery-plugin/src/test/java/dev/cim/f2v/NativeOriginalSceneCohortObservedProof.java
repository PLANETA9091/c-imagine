package dev.cim.f2v;
import com.google.gson.*;
import java.util.*;
import java.nio.file.*;
/** Actual fresh original source lifetime: 5 source objects, all original
 * body parts and 3 original equipment layers. Generic shared raw scene
 * transport, not a graphics/lighting/depth parity claim. */
public class NativeOriginalSceneCohortObservedProof{
    static final String PACK="1234567890123456789012345678901234567890";
    static JsonObject read(Path p)throws Exception{return JsonParser.parseString(Files.readString(p)).getAsJsonObject();}
    static String str(JsonObject j,String k){return j.get(k).getAsString();}
    static String sha(byte[] b)throws Exception{return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(b));}
    static String frameKey(JsonObject e,String uuid,String frame){return str(e,uuid)+":"+e.get(frame).getAsInt();}
    static void denied(Throwing f)throws Exception{boolean no=false;try{f.run();}catch(IllegalArgumentException|IllegalStateException ex){no=true;}if(!no)throw new AssertionError("Invalid source scene admitted");}
    @FunctionalInterface interface Throwing{void run()throws Exception;}
    static record Fixture(NativeRenderPageSession session,NativeOriginalSceneCohort cohort){}
    static Fixture fixture(List<NativeOriginalSceneCohort.Input> initial,Map<NativeCompactActorCohort.Actor,Integer> counts){
        var cohort=new NativeOriginalSceneCohort(PACK,initial,counts);var session=new NativeRenderPageSession(PACK);int id=123;
        for(var i:initial)session.register(i.key(),id++,i.page().snapshot(),i.page().mutableRanges());
        return new Fixture(session,cohort);
    }
    static long[] send(NativeRenderPageSession session,String pack,String[] keys,long[] revisions,int[][] rect,byte[][][] bytes)throws Exception{
        List<NativeRenderPageSession.SparseUpdate> updates=new ArrayList<>();
        for(int i=0;i<keys.length;i++){
            List<NativeRenderPageSession.Patch> patches=new ArrayList<>();for(int j=0;j<bytes[i].length;j++)patches.add(
                new NativeRenderPageSession.Patch(rect[i][j*4],rect[i][j*4+1],rect[i][j*4+2],rect[i][j*4+3],bytes[i][j]));
            updates.add(new NativeRenderPageSession.SparseUpdate(keys[i],revisions[i],patches));
        }
        session.publishSparse(pack,updates,deltas->{if(deltas.size()!=updates.size())throw new AssertionError("Partial original source scene");});return Arrays.stream(keys).mapToLong(session::revision).toArray();
    }
    record ActualFixture(TreeMap<Integer,List<NativeOriginalSceneCohort.Input>> frames,Map<NativeCompactActorCohort.Actor,Integer> equipmentCounts,int refused){}
    static ActualFixture load(String[] args)throws Exception{
        Path root=Path.of(args[0]),source=Path.of(args[1]);
        var pal=read(Path.of(args[2])).getAsJsonArray("packetBytes");byte[] palette=new byte[pal.size()];for(int i=0;i<palette.length;i++)palette[i]=(byte)pal.get(i).getAsInt();
        Map<String,byte[]> neutral=new HashMap<>();
        for(String d:List.of("raw-neutral-assets","equipment-assets","current-source-pig-chicken-neutral-banks"))try(var files=Files.list(root.resolve(d))){
            for(Path p:files.filter(x->x.toString().endsWith(".map")).toList()){byte[] raw=Files.readAllBytes(p);neutral.put(sha(raw),raw);}
        }
        var actual=JsonParser.parseString(Files.readString(source.resolve("actual-source-entity-frames.json"))).getAsJsonArray();
        Map<String,JsonObject> sourceFrames=new HashMap<>(),bodyRows=new HashMap<>();
        Map<NativeCompactActorCohort.Actor,Integer> equipmentCounts=new HashMap<>();
        for(var el:actual){
            var s=el.getAsJsonObject();sourceFrames.put(frameKey(s,"sourceUUID","sourceFrame"),s);
            var id=new NativeCompactActorCohort.Actor(UUID.fromString(str(s,"sourceUUID")),UUID.fromString(str(s,"sourceLifetime")),s.get("sourceNativeTypeId").getAsInt(),s.get("sourceRuntimeId").getAsInt());
            int count=s.has("actualOriginalSourceEquipmentCalls")?s.getAsJsonArray("actualOriginalSourceEquipmentCalls").size():0;
            Integer before=equipmentCounts.putIfAbsent(id,count);if(before!=null&&before!=count)throw new AssertionError("Original scene equipment count changed: new bank admission required");
        }
        for(var el:read(root.resolve("raw-neutral-assets/receipt.json")).getAsJsonArray("rows")){var b=el.getAsJsonObject();bodyRows.put(frameKey(b,"sourceUUID","sourceFrame"),b);}
        TreeMap<Integer,List<NativeOriginalSceneCohort.Input>> frames=new TreeMap<>();int n3=0,n6=0,neg=0;
        Path m3=root.resolve("gik-native-original-pig-chicken"),m6=root.resolve("gik-mode6-raw");
        for(var el:read(m3.resolve("receipt.json")).getAsJsonArray("receipts")){
            var r=el.getAsJsonObject();var identity=new NativeCompactActorCohort.Actor(UUID.fromString(str(r,"sourceUUID")),UUID.fromString(str(r,"sourceLifetime")),r.get("sourceTypeNativeId").getAsInt(),r.get("sourceRuntimeId").getAsInt());
            long[] clock=new long[4];for(int i=0;i<4;i++)clock[i]=r.getAsJsonArray("sourceClientClock").get(i).getAsLong();
            var e=new NativeCompactActorCohort.Expected(identity,r.get("sourcePart").getAsInt(),r.get("sourceFrame").getAsInt(),r.get("sourceEpoch").getAsLong(),str(r,"nativeMapSHA256"),str(r,"originalNeutralBankSHA256"),r.get("immutableGeometryBytes").getAsInt(),str(r,"immutableOriginalPoseProgramsSHA256"),clock,r.get("sourceRawLightPackedUV2").getAsLong(),r.get("sourceBindingPrefix").getAsLong());
            var f=NativeCompactActorCohort.admit(Files.readAllBytes(m3.resolve(str(r,"nativeMapFile"))),palette,neutral.get(e.originalNeutralBankSHA256()),e);
            frames.computeIfAbsent(e.sourceFrame(),k->new ArrayList<>()).add(new NativeOriginalSceneCohort.Input(identity.sourceUUID()+"-body-"+e.part(),NativeOriginalSceneCohort.originalPart(f)));n3++;
        }
        for(var el:read(m6.resolve("receipt.json")).getAsJsonArray("rows")){
            var r=el.getAsJsonObject();String key=frameKey(r,"sourceOriginalActorUUID","sourceOriginalFrame");var s=sourceFrames.get(key);var body=bodyRows.get(key);
            var identity=new NativeCompactActorCohort.Actor(UUID.fromString(str(s,"sourceUUID")),UUID.fromString(str(s,"sourceLifetime")),s.get("sourceNativeTypeId").getAsInt(),s.get("sourceRuntimeId").getAsInt());
            long[] clock={s.get("sourceClientAge").getAsLong(),s.get("sourceClientGameTime").getAsLong(),s.get("actualSourceLocalPlayerTickCount").getAsLong(),s.get("sourcePartialBits").getAsLong()&0xffffffffL};
            String fields=str(body.getAsJsonObject("sourceRawFields"),"sha256");if(!sha(Files.readAllBytes(root.resolve("raw-neutral-assets").resolve(str(body.getAsJsonObject("sourceRawFields"),"file")))).equals(fields))throw new AssertionError("Original raw actor fields changed");
            var e=new NativeGikExtendedActorAdmission.Expected(identity,r.get("sourceGeometryPartIndex").getAsInt(),r.get("sourceAttachmentKind").getAsInt(),r.get("sourceOriginalFrame").getAsInt(),
                str(r,"nativeMapSHA256"),str(r,"sourceOriginalNeutralBankSHA256"),r.get("sourceStaticGeometryEnd").getAsInt(),str(r,"sourceStaticOriginalTypedProgramSHA256"),fields,clock,r.getAsJsonArray("sourceRawMutableRange").get(0).getAsInt(),r.getAsJsonArray("sourceRawMutableRange").get(1).getAsInt());
            byte[] raw=Files.readAllBytes(m6.resolve(str(r,"nativeMapFile"))),n=neutral.get(e.originalNeutralBankSHA256());
            var f=NativeGikExtendedActorAdmission.admit(raw,palette,n,e);
            String logical=identity.sourceUUID()+(e.attachmentKind()==0?"-body-"+e.part():"-layer-"+e.attachmentKind()+"-parent-"+e.part()+"-item-"+f.originalLayerItemId());
            frames.computeIfAbsent(e.sourceFrame(),k->new ArrayList<>()).add(new NativeOriginalSceneCohort.Input(logical,NativeOriginalSceneCohort.originalTypedPart(f)));
            byte[] changed=raw.clone();changed[200]^=1;denied(()->NativeGikExtendedActorAdmission.admit(changed,palette,n,e));neg++;n6++;
        }
        if(n3!=84||n6!=186||frames.size()!=6||equipmentCounts.size()!=5||frames.values().stream().anyMatch(x->x.size()!=45))throw new AssertionError("Actual original full fixture census wrong");
        return new ActualFixture(frames,equipmentCounts,neg);
    }
    public static void main(String[] args)throws Exception{
        var data=load(args);var frames=data.frames();var equipmentCounts=data.equipmentCounts();int neg=data.refused();
        var f=fixture(frames.firstEntry().getValue(),equipmentCounts);int changed=0,patches=0,wire=0;
        denied(()->f.cohort.publish(frames.get(1).subList(1,45),(p,k,v,r,b)->{throw new AssertionError("Partial scene sent");}));
        for(int i=1;i<6;i++){
            var result=f.cohort.publish(frames.get(i),(p,k,v,r,b)->send(f.session,p,k,v,r,b));
            if(result.pages()!=45||result.sourceFrame()!=i)throw new AssertionError("Incomplete original five-object source frame");
            changed+=result.changedSymbols();patches+=result.rectangles();wire+=result.nativePatchBytes();
            for(var p:frames.get(i))if(f.session.revision(p.key())!=i||!Arrays.equals(p.page().snapshot(),f.session.snapshot(p.key()).colors()))throw new AssertionError("Original source scene map state differs");
        }
        var g=fixture(frames.firstEntry().getValue(),equipmentCounts);denied(()->g.cohort.publish(frames.get(1),(p,k,v,r,b)->{long[] ack=new long[45];Arrays.fill(ack,1);ack[44]=99;return ack;}));
        denied(()->g.cohort.publish(frames.get(1),(p,k,v,r,b)->{throw new AssertionError("Uncertain frame retry");}));
        System.out.printf("PASS actual source original five-actor fixture, 270 authenticated pages, 225 original body/attachment part updates on 45 stable map IDs; %d changed raw symbols, %d native rectangles (%d patch bytes); %d invalid source page refusals, atomic partial/uncertain ACK refusals; no target visual admission%n",changed,patches,wire,neg);
    }
}
