import java.nio.file.*;
import java.util.*;
import com.google.gson.*;
import com.mojang.serialization.JsonOps;
import net.minecraft.client.renderer.PostChainConfig;
/** Actual native stock 26.3 structural post-chain codec only.
 * Dynamic data receiver and real rendering shaders remain separate proof stages. */
public class StockScenePostTextureProof {
 public static void main(String[] args)throws Exception{
  var c=PostChainConfig.CODEC.parse(JsonOps.INSTANCE,JsonParser.parseString(Files.readString(Path.of(args[0])))).getOrThrow();
  var back=PostChainConfig.CODEC.parse(JsonOps.INSTANCE,PostChainConfig.CODEC.encodeStart(JsonOps.INSTANCE,c).getOrThrow()).getOrThrow();
  if(!c.equals(back)||c.passes().size()!=3||c.internalTargets().size()!=2)throw new AssertionError("chain");
  var inputs=c.passes().get(1).inputs();if(inputs.size()!=5)throw new AssertionError("inputs");
  for(int i=1;i<=2;i++){
   var x=(PostChainConfig.TextureInput)inputs.get(i);
   int w=i==1?2048:1024,h=i==1?2048:1322;
   if(x.width()!=w||x.height()!=h||x.bilinear()||!x.location().getNamespace().equals("c-imagine"))throw new AssertionError("texture");
  }
  var scene=(PostChainConfig.TargetInput)inputs.get(0);
  var depth=(PostChainConfig.TargetInput)inputs.get(4);
  if(!scene.targetId().getPath().equals("scene_data")||scene.useDepthBuffer()||!depth.targetId().toString().equals("minecraft:main")||!depth.useDepthBuffer())throw new AssertionError("target/depth");
  System.out.println("PASS stock 26.3 native PostChainConfig: exact static geometry and BVH textures, dynamic prior target, native world color + depth, 3 stage roundtrip");
 }
}
