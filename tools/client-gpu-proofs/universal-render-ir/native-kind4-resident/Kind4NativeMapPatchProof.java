import java.nio.file.*;import java.util.*;import io.netty.buffer.Unpooled;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData.MapPatch;
import dev.cim.renderir.ResidentScenePage;
import dev.cim.renderir.ResidentNativeMapTransport;
import com.google.gson.Gson;
/** Actual stock 26.3 native MapPatch codec on current raw kind4 scene maps.
 * No game/GPU, no owner server, no render-output timing claim. */
public final class Kind4NativeMapPatchProof {
 public static void main(String[] args)throws Exception{net.minecraft.SharedConstants.tryDetectVersion();net.minecraft.server.Bootstrap.bootStrap();Path d=Path.of(args[0]);String[] phase={"baseline","neighbor-edit","restore"};var out=new ArrayList<Map<String,Object>>();for(int i=1;i<phase.length;i++){byte[] before=Files.readAllBytes(d.resolve(phase[i-1]+".map")),after=Files.readAllBytes(d.resolve(phase[i]+".map")),decoded=before.clone();var patches=ResidentScenePage.patches(before,after);int payload=0,wire=0,changed=0;var rects=new ArrayList<Map<String,Object>>();for(int k=0;k<before.length;k++)if(before[k]!=after[k])changed++;
 for(var p:patches){MapPatch q=ResidentNativeMapTransport.nativePatch(p);var buf=Unpooled.buffer();try{MapPatch.STREAM_CODEC.encode(buf,Optional.of(q));int bytes=buf.readableBytes();wire+=bytes;var r=MapPatch.STREAM_CODEC.decode(buf).orElseThrow();if(buf.isReadable()||r.startX()!=q.startX()||r.startY()!=q.startY()||r.width()!=q.width()||r.height()!=q.height()||!Arrays.equals(r.mapColors(),q.mapColors()))throw new AssertionError("actual stock MapPatch codec mismatch");for(int y=0;y<r.height();y++)System.arraycopy(r.mapColors(),y*r.width(),decoded,(y+r.startY())*128+r.startX(),r.width());payload+=r.mapColors().length;rects.add(Map.of("x",r.startX(),"y",r.startY(),"width",r.width(),"height",r.height(),"nativeMapPatchCodecBytes",bytes));}finally{buf.release();}}
 if(!Arrays.equals(decoded,after))throw new AssertionError("actual native page reconstructed mismatch");out.add(Map.of("phase",phase[i],"actualChangedMapBytes",changed,"nativeRectangleRawPayloadBytes",payload,"actualNativeMapPatchCodecBytes",wire,"nativeRectangles",rects,"nativeExactReconstruction",true));}
 var proof=Map.of("scope","Actual stock 26.3 native MapPatch stream codec + exact rectangle reconstruction for original source kind4 raw map changes; wire measured inside MapPatch only, not whole network packet framing or client-visible latency.","sourceUpdateReceipts",out,"graphicsInvocations",0);Files.writeString(Path.of(args[1]),new Gson().toJson(proof));System.out.println(new Gson().toJson(proof));}
}
