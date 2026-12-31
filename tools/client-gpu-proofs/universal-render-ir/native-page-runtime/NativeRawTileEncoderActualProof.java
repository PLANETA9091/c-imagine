package dev.cim.f2v;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Genuine original source raw fixture input -> production values-only
 * sparse native transport. No captured source selected mesh/render values. */
public class NativeRawTileEncoderActualProof {
    static final String[] FIELDS={"skyDarken","skyFlashTicks","dimensionAmbient","forceBrightMap",
            "blockFlicker","darknessOption","darknessGammaRaw","darknessPulseBeforeOption",
            "hasNightVision","nightVisionScale","waterVision","conduitPower","worldDarken",
            "gamma","nativeJomlFma","nativeDimensionHookNoop"};
    static JsonObject json(Path p)throws Exception{return JsonParser.parseString(Files.readString(p)).getAsJsonObject();}
    static int i(JsonObject j,String k){return j.get(k).getAsInt();}
    static void need(boolean b,String m){if(!b)throw new AssertionError(m);}
    static Map<NativeRawTileEncoder.Pos,NativeRawTileEncoder.Cell> actualCells(JsonObject doc) {
        Map<NativeRawTileEncoder.Pos,NativeRawTileEncoder.Cell> out=new HashMap<>();
        for(var elem:doc.getAsJsonArray("samples")){
            var s=elem.getAsJsonObject();var base=s.getAsJsonArray("sourcePosition");
            for(var item:s.getAsJsonArray("sourceOpticalContext")){
                var z=item.getAsJsonObject();var off=z.getAsJsonArray("offset");var f=z.getAsJsonObject("facts");
                var p=new NativeRawTileEncoder.Pos(base.get(0).getAsInt()+off.get(0).getAsInt(),base.get(1).getAsInt()+off.get(1).getAsInt(),base.get(2).getAsInt()+off.get(2).getAsInt());
                var c=new NativeRawTileEncoder.Cell(i(f,"nativeStatePlusOne"),i(f,"sky"),i(f,"block"),i(f,"lightBlock"),i(f,"lightEmission"),i(f,"flags"),i(f,"shadeBrightnessBits"));
                var old=out.putIfAbsent(p,c);need(old==null||old.equals(c),"Actual source halo disagreement");
            }
        }
        return out;
    }
    static List<NativeRawTileEncoder.CellUpdate> changes(Map<NativeRawTileEncoder.Pos,NativeRawTileEncoder.Cell> a,Map<NativeRawTileEncoder.Pos,NativeRawTileEncoder.Cell> b){
        need(a.keySet().equals(b.keySet()),"Actual source tile dependency closure changed");
        List<NativeRawTileEncoder.CellUpdate> out=new ArrayList<>();b.forEach((p,c)->{if(!c.equals(a.get(p)))out.add(new NativeRawTileEncoder.CellUpdate(p,c));});return out;
    }
    static NativeRawTileEncoder.ChannelUpdate light(JsonObject doc){
        var e=doc.getAsJsonObject("sourceLightmapRecipeInput");long[] vals=new long[FIELDS.length];
        for(int i=0;i<vals.length;i++){var p=e.get(FIELDS[i]).getAsJsonPrimitive();vals[i]=p.isBoolean()?(p.getAsBoolean()?1:0):p.getAsLong()&0xffffffffL;}
        return new NativeRawTileEncoder.ChannelUpdate("actual-native-light-environment",vals);
    }
    static List<NativeRenderPageSession.Patch> patches(NativeRawTileEncoder.Plan p){
        int[] rs=p.rectangles();byte[][] bytes=p.rawRectangles();var out=new ArrayList<NativeRenderPageSession.Patch>();
        for(int i=0;i<bytes.length;i++)out.add(new NativeRenderPageSession.Patch(rs[4*i],rs[4*i+1],rs[4*i+2],rs[4*i+3],bytes[i]));return out;
    }
    interface Throwing {void run()throws Exception;}
    static void rejects(Throwing t,String msg)throws Exception{boolean ok=false;try{t.run();}catch(IllegalArgumentException|IllegalStateException expected){ok=true;}need(ok,msg);}
    public static void main(String[] args)throws Exception{
        Path source=Path.of(args[0]),pages=Path.of(args[1]),reg=Path.of(args[2]),paletteFile=Path.of(args[3]);
        var rr=json(reg);String pack=rr.get("servedNativePackSha1").getAsString();
        var pc=rr.getAsJsonArray("sourceCandidatePages").get(0).getAsJsonObject();
        var mut=pc.getAsJsonArray("mutableRanges");int[] ranges=new int[mut.size()*2];
        for(int j=0;j<mut.size();j++){var x=mut.get(j).getAsJsonObject();ranges[j*2]=i(x,"startInclusive");ranges[j*2+1]=i(x,"endExclusive");}
        var pal=json(paletteFile).getAsJsonArray("packetBytes");byte[] palette=new byte[pal.size()];for(int j=0;j<pal.size();j++)palette[j]=(byte)pal.get(j).getAsInt();
        var prior=json(source.resolve("baseline-native-context.json"));var old=actualCells(prior);String registry=prior.get("sourceRegistrySha256").getAsString();
        String life=prior.get("sourceFixtureLifetime").getAsString();String staticHash=pc.get("staticOriginalProgramSha256").getAsString();
        var id=new NativeRawTileEncoder.Identity("private-actual-source-proof-world","minecraft:overworld",life,registry,77600,staticHash,"native-source-proof-tile");
        byte[] initial=Files.readAllBytes(pages.resolve("baseline.map"));
        var encoder=new NativeRawTileEncoder(id,initial,palette,ranges,staticHash,
                List.of(new NativeRawTileEncoder.Channel("actual-native-light-environment",16015,16,5,16000,21,16105)),0L);
        var pageSession=new NativeRenderPageSession(pack);pageSession.register(id.logicalKey(),42,initial,ranges);
        int actualCells=0,actualChanged=0,payload=0,rectangles=0,controls=0;
        for(String ph:new String[]{"neighbor-edit","restore"}){
            var next=json(source.resolve(ph+"-native-context.json"));var now=actualCells(next);var delta=changes(old,now);long from=prior.get("sourceEpoch").getAsLong(),to=next.get("sourceEpoch").getAsLong();
            var plan=encoder.prepare(id,from,to,delta,List.of(light(next)));
            need(plan.unboundRoots().isEmpty(),"Actual original resident root must be bound");
            // Prove failure leaves raw source and native Gallery unchanged.
            if(ph.equals("neighbor-edit")){
                boolean thrown=false;try{pageSession.publishSparse(pack,List.of(new NativeRenderPageSession.SparseUpdate(id.logicalKey(),plan.expectedTransportRevision(),patches(plan))),d->{throw new java.io.IOException("deliberate private sink failure");});}catch(java.io.IOException expected){thrown=true;}
                need(thrown&&pageSession.revision(id.logicalKey())==0&&Arrays.equals(encoder.rawSnapshot(),initial),"Failed original source sparse cohort must not mutate native page");encoder.abort(plan);controls++;
                plan=encoder.prepare(id,from,to,delta,List.of(light(next)));
            }
            List<NativeRenderPageSession.Patch> nativePatches=patches(plan);
            pageSession.publishSparse(pack,List.of(new NativeRenderPageSession.SparseUpdate(id.logicalKey(),plan.expectedTransportRevision(),nativePatches)),d->need(d.size()==1,"Actual native cohort"));
            encoder.commit(plan,pageSession.revision(id.logicalKey()));
            byte[] expected=Files.readAllBytes(pages.resolve(ph+".map"));
            need(Arrays.equals(encoder.rawSnapshot(),expected)&&Arrays.equals(pageSession.snapshot(id.logicalKey()).colors(),expected),"Actual original source raw map exact "+ph);
            actualCells+=delta.size();actualChanged+=plan.changedNativeBytes();rectangles+=plan.rectangleCount();
            for(byte[] b:plan.rawRectangles())payload+=b.length;
            old=now;prior=next;controls++;
        }
        long ep=encoder.sourceEpoch();var stable=encoder.rawSnapshot();var roots=encoder.residentStateCandidates();
        rejects(()->encoder.prepare(id,ep-1,ep+1,List.of(),List.of()),"Reject stale source epoch");controls++;
        var wrong=new NativeRawTileEncoder.Identity(id.worldUuid(),id.dimension(),"wrong-source-lifetime",registry,77600,staticHash,id.logicalKey());
        rejects(()->encoder.prepare(wrong,ep,ep+1,List.of(),List.of()),"Reject wrong original source lifetime");controls++;
        rejects(()->encoder.prepare(id,ep,ep+1,List.of(new NativeRawTileEncoder.CellUpdate(new NativeRawTileEncoder.Pos(999,999,999),NativeRawTileEncoder.Cell.unknown())),List.of()),"Reject outside dependency closure");controls++;
        rejects(()->encoder.prepare(id,ep,ep+1,List.of(),List.of(new NativeRawTileEncoder.ChannelUpdate("selectedGeometry",new long[]{1}))),"Reject undeclared source field");controls++;
        var root=roots.keySet().iterator().next();var unknown=new NativeRawTileEncoder.CellUpdate(root,NativeRawTileEncoder.Cell.unknown());
        var unbound=encoder.prepare(id,ep,ep+1,List.of(unknown),List.of());need(unbound.unboundRoots().size()==1&&unbound.unboundRoots().get(0).rawSourceStatePlusOne()==0,"Explicit unknown original source root");encoder.abort(unbound);controls++;
        rejects(()->encoder.prepare(id,ep,ep+1,List.of(unknown,unknown),List.of()),"Reject duplicate original source cell");controls++;
        List<NativeRawTileEncoder.CellUpdate> over=new ArrayList<>();int n=0;
        for(var pos:old.keySet()){int state=++n;over.add(new NativeRawTileEncoder.CellUpdate(pos,new NativeRawTileEncoder.Cell(state,15,0,0,0,0,Float.floatToIntBits(.3f))));}
        rejects(()->encoder.prepare(id,ep,ep+1,over,List.of()),"Reject raw dictionary overflow for new immutable tile");controls++;
        need(Arrays.equals(encoder.rawSnapshot(),stable),"Rejected/aborted source plans mutate page");controls++;
        System.out.printf("PASS: genuine original source raw cells %d, actual native source raw changed bytes %d, %d sparse rectangles / %d native payload bytes, all 2 reconstructed original native pages byte exact, %d commit/refusal controls, no source rendering or selected geometry.\n",actualCells,actualChanged,rectangles,payload,controls);
    }
}
