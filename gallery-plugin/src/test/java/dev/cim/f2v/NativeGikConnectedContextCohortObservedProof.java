package dev.cim.f2v;
import com.google.gson.*;
import java.util.*;
import java.nio.file.*;
/** Actual original Create casing source raw edit sequence (source output
 * q/tile receipts not part of this runtime transport). */
public class NativeGikConnectedContextCohortObservedProof{
    static final String PACK="1234567890123456789012345678901234567890";
    static JsonObject read(Path p)throws Exception{return JsonParser.parseString(Files.readString(p)).getAsJsonObject();}
    static String str(JsonObject j,String k){return j.get(k).getAsString();}
    static String sha(byte[] b)throws Exception{return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(b));}
    static void denied(Throwing f)throws Exception{boolean no=false;try{f.run();}catch(IllegalArgumentException|IllegalStateException ex){no=true;}if(!no)throw new AssertionError("Invalid source CT context admitted");}
    @FunctionalInterface interface Throwing{void run()throws Exception;}
    static record Fixture(NativeRenderPageSession session,NativeGikConnectedContextCohort cohort){}
    static Fixture fixture(List<NativeGikConnectedContextCohort.Input> initial){
        var cohort=new NativeGikConnectedContextCohort(PACK,initial);var session=new NativeRenderPageSession(PACK);int id=123;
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
        session.publishSparse(pack,updates,deltas->{if(deltas.size()!=updates.size())throw new AssertionError("Partial original source CT atomic transport");});
        return Arrays.stream(keys).mapToLong(session::revision).toArray();
    }
    record ActualFixture(List<NativeGikConnectedContextCohort.Input> frames,int refused){}
    static ActualFixture load(String[] args)throws Exception{
        Path root=Path.of(args[0]);var r=read(root.resolve("receipt.json"));var pal=read(Path.of(args[1])).getAsJsonArray("packetBytes");byte[] palette=new byte[pal.size()];int[] inv=new int[256];Arrays.fill(inv,-1);for(int i=0;i<palette.length;i++){palette[i]=(byte)pal.get(i).getAsInt();inv[palette[i]&255]=i;}
        var identity=new NativeGikConnectedContextCohort.Identity(UUID.fromString(str(r,"sourceOriginalRawContextLifetime")),str(r,"sourceRegistryGeneration"),r.get("sourceActualOriginalRawRoot").getAsInt());
        List<NativeGikConnectedContextCohort.Input> frames=new ArrayList<>();
        int[] halo=new int[]{0,1,1,2,4};int[] changes={0,22,24,24,26};int index=0,neg=0;
        for(var el:r.getAsJsonArray("phases")){
            var p=el.getAsJsonObject();var e=new NativeGikConnectedContextCohort.Expected(identity,str(p,"sha256"),str(p,"sourceRawContextSHA256"),str(p,"sourceImmutablePrefixSHA256"),p.get("sourceRevision").getAsLong(),r.get("sourceStaticBankEnd").getAsInt(),r.get("sourceRawRuntimeEnd").getAsInt(),p.get("rawHaloOffset").getAsInt());
            byte[] raw=Files.readAllBytes(root.resolve(str(p,"nativeMapFile")));var f=NativeGikConnectedContextCohort.admit(raw,palette,e);
            frames.add(new NativeGikConnectedContextCohort.Input("source-root-casing",f));index++;
            byte[] b=raw.clone();b[200]^=1;byte[] firstBad=b;denied(()->NativeGikConnectedContextCohort.admit(firstBad,palette,e));neg++;
            // A forged halo index with a rehashed full map is still refused.
            b=raw.clone();b[e.rawHaloOffset()]=palette[190];byte[] forged=b;
            var changed=new NativeGikConnectedContextCohort.Expected(identity,sha(b),e.rawContextSHA256(),e.immutablePrefixSHA256(),e.sourceRevision(),e.staticBankEnd(),e.runtimeEnd(),e.rawHaloOffset());
            denied(()->NativeGikConnectedContextCohort.admit(forged,palette,changed));neg++;
        }
        if(index!=5)throw new AssertionError("Missing original source raw edit phases");
        return new ActualFixture(frames,neg);
    }
    public static void main(String[] args)throws Exception{
        var data=load(args);var frames=data.frames();int neg=data.refused();
        int[] halo=new int[]{0,1,1,2,4};int[] changes={0,22,24,24,26};
        var fixture=fixture(List.of(frames.getFirst()));int total=0,patches=0,wire=0;
        for(int i=1;i<5;i++){
            var result=fixture.cohort.publish(List.of(frames.get(i)),(pack,keys,revisions,rect,bytes)->send(fixture.session,pack,keys,revisions,rect,bytes));
            if(result.pages()!=1||result.rawHaloChanges()!=halo[i]||result.changedSymbols()!=changes[i])throw new AssertionError("Original source edit count differs");
            total+=result.changedSymbols();patches+=result.nativeRectangles();wire+=result.nativePatchBytes();
            if(fixture.session.mapId(frames.get(i).key())!=123||fixture.session.revision(frames.get(i).key())!=i||
                !Arrays.equals(fixture.session.snapshot(frames.get(i).key()).colors(),frames.get(i).frame().snapshot()))throw new AssertionError("Source edit not native stable map exact");
        }
        var first=frames.getFirst().frame();var last=frames.getLast().frame();
        if(!Arrays.equals(first.snapshot(),first.expected().rawHaloOffset(),first.expected().rawHaloOffset()+125,last.snapshot(),last.expected().rawHaloOffset(),last.expected().rawHaloOffset()+125))throw new AssertionError("Actual original restoration did not restore raw halo");
        // Synthetic duplicate transport pages only; prove multi-page source
        // group rejects partial publication and invalid second ACK atomically.
        var dual=fixture(List.of(frames.getFirst(),new NativeGikConnectedContextCohort.Input("synthetic-second-page-control",first)));
        denied(()->dual.cohort.publish(List.of(frames.get(1)),(pack,keys,rev,rect,bytes)->{throw new AssertionError("Partial source context was sent");}));
        var second=new NativeGikConnectedContextCohort.Input("synthetic-second-page-control",frames.get(1).frame());
        denied(()->dual.cohort.publish(List.of(frames.get(1),second),(pack,keys,rev,rect,bytes)->new long[]{1,99}));
        denied(()->dual.cohort.publish(List.of(frames.get(1),second),(pack,keys,rev,rect,bytes)->{throw new AssertionError("Uncertain raw source context retry");}));
        System.out.printf("PASS actual source casing five original phases, halo changes1/1/2/4, %d changed raw symbols, %d exact native rectangles (%d patch bytes); stable native map; %d invalid source controls; synthetic partial/uncertain atomic ACK refusals%n",total,patches,wire,neg);
    }
}
