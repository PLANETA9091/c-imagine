package dev.cim.f2v;
import com.google.gson.*;
import java.util.*;
import java.nio.file.*;
/** Actual 84 source GIK3 part maps plus exact original neutral bank. Host
 * packet-sink controls only; real client actual source pose witness separate. */
public class NativeCompactActorCohortObservedProof{
    static String str(JsonObject o,String key){return o.get(key).getAsString();}
    static void denied(Throwing f)throws Exception{boolean no=false;try{f.run();}catch(IllegalArgumentException|IllegalStateException ex){no=true;}if(!no)throw new AssertionError("Invalid source actor group admitted");}
    @FunctionalInterface interface Throwing{void run()throws Exception;}
    static record Fixture(NativeRenderPageSession session,NativeCompactActorCohort cohort){}
    static final String PACK="1234567890123456789012345678901234567890";
    static Fixture fixture(List<NativeCompactActorCohort.Input> initial){
        var cohort=new NativeCompactActorCohort(PACK,initial);
        var session=new NativeRenderPageSession(PACK);int id=123;
        for(var i:initial)session.register(i.key(),id++,i.frame().snapshot(),i.frame().mutableRanges());
        return new Fixture(session,cohort);
    }
    static long[] send(NativeRenderPageSession session,String pack,String[] keys,long[] revisions,int[][] rect,byte[][][] bytes)throws Exception{
        List<NativeRenderPageSession.SparseUpdate> updates=new ArrayList<>();
        for(int i=0;i<keys.length;i++){
            List<NativeRenderPageSession.Patch> patches=new ArrayList<>();for(int j=0;j<bytes[i].length;j++)patches.add(
                new NativeRenderPageSession.Patch(rect[i][j*4],rect[i][j*4+1],rect[i][j*4+2],rect[i][j*4+3],bytes[i][j]));
            updates.add(new NativeRenderPageSession.SparseUpdate(keys[i],revisions[i],patches));
        }
        session.publishSparse(pack,updates,deltas->{if(deltas.size()!=updates.size())throw new AssertionError("Partial source actor transport");});
        return Arrays.stream(keys).mapToLong(session::revision).toArray();
    }
    public static void main(String[] args)throws Exception{
        Path root=Path.of(args[0]),neutralRoot=Path.of(args[1]);
        var receipt=JsonParser.parseString(Files.readString(root.resolve("receipt.json"))).getAsJsonObject();
        var pal=JsonParser.parseString(Files.readString(Path.of(args[2]))).getAsJsonObject().getAsJsonArray("packetBytes");byte[] palette=new byte[pal.size()];for(int i=0;i<palette.length;i++)palette[i]=(byte)pal.get(i).getAsInt();
        Map<String,byte[]> neutral=new HashMap<>();
        try(var stream=Files.list(neutralRoot)){for(var p:stream.filter(x->x.getFileName().toString().startsWith("entity-")&&x.toString().endsWith(".map")).toList()){
            byte[] v=Files.readAllBytes(p);neutral.put(NativeMovingAbi6EncoderObservedProof.hash(v),v);
        }}
        TreeMap<Integer,List<NativeCompactActorCohort.Input>> frames=new TreeMap<>();int admitted=0;
        for(var el:receipt.getAsJsonArray("receipts")){
            var r=el.getAsJsonObject();UUID id=UUID.fromString(str(r,"sourceUUID")),life=UUID.fromString(str(r,"sourceLifetime"));
            var identity=new NativeCompactActorCohort.Actor(id,life,r.get("sourceTypeNativeId").getAsInt(),r.get("sourceRuntimeId").getAsInt());
            long[] clock=new long[4];for(int i=0;i<4;i++)clock[i]=r.getAsJsonArray("sourceClientClock").get(i).getAsLong();
            var e=new NativeCompactActorCohort.Expected(identity,r.get("sourcePart").getAsInt(),r.get("sourceFrame").getAsInt(),r.get("sourceEpoch").getAsLong(),
                str(r,"nativeMapSHA256"),str(r,"originalNeutralBankSHA256"),r.get("immutableGeometryBytes").getAsInt(),str(r,"immutableOriginalPoseProgramsSHA256"),clock,r.get("sourceRawLightPackedUV2").getAsLong(),r.get("sourceBindingPrefix").getAsLong());
            byte[] raw=Files.readAllBytes(root.resolve(str(r,"nativeMapFile")));byte[] n=neutral.get(e.originalNeutralBankSHA256());
            var f=NativeCompactActorCohort.admit(raw,palette,n,e);
            frames.computeIfAbsent(e.sourceFrame(),k->new ArrayList<>()).add(new NativeCompactActorCohort.Input(id+"-part-"+e.part(),f));
            byte[] bad=raw.clone();bad[200]^=1;denied(()->NativeCompactActorCohort.admit(bad,palette,n,e));admitted++;
        }
        if(admitted!=84||frames.size()!=6||frames.values().stream().anyMatch(x->x.size()!=14))throw new AssertionError("Unexpected original actor frame census");
        // Whole source actor groups, stable ids; reject incomplete update
        // before any source page packet. Mixed state across parts also refused.
        var f=fixture(frames.firstEntry().getValue());
        denied(()->f.cohort.publish(frames.get(1).subList(1,14),(pack,keys,revisions,rect,bytes)->{throw new AssertionError("Incomplete actor send");}));
        int changed=0,patches=0,wire=0;
        for(int i=1;i<6;i++){
            var result=f.cohort.publish(frames.get(i),(pack,keys,revisions,rect,bytes)->send(f.session,pack,keys,revisions,rect,bytes));
            changed+=result.changedSymbols();patches+=result.nativeRectangles();wire+=result.nativePatchBytes();
            if(result.pages()!=14||result.sourceEpoch()!=i+1)throw new AssertionError("Incomplete source actor cohort");
            for(var x:frames.get(i))if(!Arrays.equals(x.frame().snapshot(),f.session.snapshot(x.key()).colors())||f.session.revision(x.key())!=i)throw new AssertionError("Source actor native raw bytes or revision not exact");
        }
        if(changed!=6387)throw new AssertionError("Original source actor raw symbol total changed "+changed);
        var g=fixture(frames.firstEntry().getValue());
        denied(()->g.cohort.publish(frames.get(1),(pack,keys,revisions,rect,bytes)->new long[]{1}));
        denied(()->g.cohort.publish(frames.get(1),(pack,keys,revisions,rect,bytes)->{throw new AssertionError("Uncertain source actor retry");}));
        System.out.printf("PASS 84 actual original CIGA actor pages; 70 source part updates, %d changed symbols, %d native rectangles (%d patch bytes); exact snapshots, stable map IDs; 84 tampered-page refusals, partial/uncertain ACK refusals%n",changed,patches,wire);
    }
}
