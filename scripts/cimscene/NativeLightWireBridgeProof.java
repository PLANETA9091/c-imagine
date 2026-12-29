package dev.cim.f2v;

import com.google.gson.*;
import dev.cim.live.NativeLightBridge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import java.nio.file.*;
import java.util.*;
import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;

/** Private real-source binary transport proof. Builds original state
 * snapshots from authenticated source observations; actual headless native
 * registry and solver receive them through the production-shaped wire seam.
 * No Paper world access or supplied light bytes in the request. */
public final class NativeLightWireBridgeProof {
    private static String hash(byte[] b)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}
    private record Captured(NativeLightWire.Field field,List<NativeLightWire.Column> columns,JsonObject expected,Path lightDir){}
    private static byte[] blob(Path folder,String sha)throws Exception{
        if(!sha.matches("[0-9a-f]{64}"))throw new IllegalStateException("source blob identity syntax");
        byte[] raw=Files.readAllBytes(folder.resolve(sha+".bin"));if(!hash(raw).equals(sha))throw new IllegalStateException("source blob digest mismatch");
        return raw;
    }
    private static Captured load(Path source,String stateHash,String lightHash)throws Exception{
        var state=JsonParser.parseString(new String(blob(source.resolve("source-state-columns"),stateHash),StandardCharsets.UTF_8)).getAsJsonObject();
        var light=JsonParser.parseString(new String(blob(source.resolve("source-light-columns"),lightHash),StandardCharsets.UTF_8)).getAsJsonObject();
        var columns=new ArrayList<NativeLightWire.Column>();
        for(var c0:state.getAsJsonArray("columns")){
            var c=c0.getAsJsonObject();var sections=new ArrayList<byte[]>();
            for(var s0:c.getAsJsonArray("sections")){
                var s=s0.getAsJsonObject();if(s.get("dynamicEmissionCells").getAsInt()!=0)throw new IllegalStateException("source dynamic emission context not supplied");
                sections.add(blob(source.resolve("source-state-sections"),s.get("sha256").getAsString()));
            }
            columns.add(new NativeLightWire.Column(c.get("chunkX").getAsInt(),c.get("chunkZ").getAsInt(),List.copyOf(sections)));
        }
        int cx=columns.stream().mapToInt(NativeLightWire.Column::cx).min().orElseThrow()+1,cz=columns.stream().mapToInt(NativeLightWire.Column::cz).min().orElseThrow()+1;
        var field=new NativeLightWire.Field("private-source-proof-world",cx,cz,state.get("minY").getAsInt(),state.get("height").getAsInt(),state.get("hasSkyLight").getAsBoolean());
        JsonObject expected=null;
        for(var c0:light.getAsJsonArray("columns")){
            var c=c0.getAsJsonObject();
            if(c.get("chunkX").getAsInt()==cx&&c.get("chunkZ").getAsInt()==cz){expected=c;break;}
        }
        if(expected==null)throw new IllegalStateException("missing source core column");
        return new Captured(field,List.copyOf(columns),expected,source.resolve("source-light-sections"));
    }
    private static List<NativeLightWire.Change> changes(Captured a,Captured b){
        if(!a.field.equals(b.field))throw new IllegalStateException("source field boundary mismatch");
        var changes=new ArrayList<NativeLightWire.Change>();
        for(int i=0;i<a.columns.size();i++){var p=a.columns.get(i);var n=b.columns.get(i);
            if(p.cx()!=n.cx()||p.cz()!=n.cz())throw new IllegalStateException("column mismatch");
            for(int j=0;j<p.sections().size();j++)if(!Arrays.equals(p.sections().get(j),n.sections().get(j)))
                changes.add(new NativeLightWire.Change(n.cx(),n.cz(),(a.field.minY()>>4)+j,n.sections().get(j)));
        }return changes;
    }
    private static void apply(Map<Integer,byte[]> cache,List<NativeLightWire.Layer> rows){
        for(var r:rows)cache.put(r.sectionY(),r.mode()==1?new byte[2048]:r.bytes());
    }
    private static Map<String,Object> compare(Captured c,Map<Integer,byte[]> sky,Map<Integer,byte[]> block)throws Exception{
        int cells=0,exact=0,max=0;
        for(String kind:List.of("sky","block"))for(var s0:c.expected.getAsJsonArray(kind)){
            var s=s0.getAsJsonObject();int y=s.get("sectionY").getAsInt();String mode=s.get("state").getAsString();
            if(mode.equals("absent"))continue;
            byte[] expected=mode.equals("zero")?new byte[2048]:blob(c.lightDir,s.get("sha256").getAsString());
            byte[] got=(kind.equals("sky")?sky:block).get(y);if(got==null)throw new IllegalStateException("missing source layer "+kind+" "+y);
            for(int i=0;i<2048;i++)for(int shift:new int[]{0,4}){int err=Math.abs(((expected[i]>>shift)&15)-((got[i]>>shift)&15));cells++;if(err==0)exact++;max=Math.max(max,err);}
        }
        return Map.of("cells",cells,"exact",exact,"maxError",max);
    }
    public static void run(ServerStartedEvent event){
        String source=System.getProperty("cim.nativeLightWireProofSource"),output=System.getProperty("cim.nativeLightWireProofOutput");
        if(source==null||output==null)return;
        try{
            NativeLightBridge.publish(event.getServer().registryAccess());
            var p=Path.of(source);
            var first=load(p,System.getProperty("cim.nativeLightWireFirstState"),System.getProperty("cim.nativeLightWireFirstLight"));
            var next=load(p,System.getProperty("cim.nativeLightWireNextState"),System.getProperty("cim.nativeLightWireNextLight"));
            var sky=new HashMap<Integer,byte[]>();var block=new HashMap<Integer,byte[]>();var rows=new ArrayList<Map<String,Object>>();
            var initial=NativeLightWire.full(first.field,1,first.columns);apply(sky,initial.sky());apply(block,initial.block());
            rows.add(Map.of("mode","full","revision",1,"elapsedMs",initial.elapsedMs(),"nativeUpdates",initial.nativeUpdates(),"layers",initial.sky().size()+initial.block().size(),"comparison",compare(first,sky,block)));
            var changed=changes(first,next);var delta=NativeLightWire.delta(first.field,1,2,changed);apply(sky,delta.sky());apply(block,delta.block());
            rows.add(Map.of("mode","delta","revision",2,"changedInputSections",changed.size(),"changedStates",delta.changedStates(),"elapsedMs",delta.elapsedMs(),"nativeUpdates",delta.nativeUpdates(),"layers",delta.sky().size()+delta.block().size(),"comparison",compare(next,sky,block)));
            var noop=NativeLightWire.delta(first.field,2,3,List.of());apply(sky,noop.sky());apply(block,noop.block());
            rows.add(Map.of("mode","unchanged","revision",3,"changedStates",noop.changedStates(),"elapsedMs",noop.elapsedMs(),"nativeUpdates",noop.nativeUpdates(),"layers",noop.sky().size()+noop.block().size(),"comparison",compare(next,sky,block)));
            boolean refused=false;try{NativeLightWire.delta(first.field,2,4,List.of());}catch(java.io.IOException expected){refused=true;}
            NativeLightWire.drop(first.field,5);
            var report=Map.of("actualSourceServer",true,"sourceStateOnlyInput",true,"rows",rows,"staleRevisionRefused",refused);
            Files.writeString(Path.of(output),new Gson().toJson(report));
            org.slf4j.LoggerFactory.getLogger("cim-light-wire-proof").info("CIM_ACTUAL_NATIVE_LIGHT_WIRE {}",report);
        }catch(Exception|LinkageError failure){org.slf4j.LoggerFactory.getLogger("cim-light-wire-proof").warn("CIM_ACTUAL_NATIVE_LIGHT_WIRE_FAILED",failure);}
    }
}
