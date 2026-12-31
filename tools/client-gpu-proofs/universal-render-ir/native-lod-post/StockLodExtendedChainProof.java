import java.nio.file.*;import java.util.*;import com.google.gson.*;import com.mojang.serialization.JsonOps;import net.minecraft.client.renderer.PostChainConfig;
public class StockLodExtendedChainProof{
 static PostChainConfig load(String path)throws Exception{return PostChainConfig.CODEC.parse(JsonOps.INSTANCE,JsonParser.parseString(Files.readString(Path.of(path)))).getOrThrow();}
 public static void main(String[] args)throws Exception{
 var base=load(args[0]);var c=load(args[1]);var rt=PostChainConfig.CODEC.parse(JsonOps.INSTANCE,PostChainConfig.CODEC.encodeStart(JsonOps.INSTANCE,c).getOrThrow()).getOrThrow();int n=base.passes().size();
 if(!rt.equals(c)||!c.passes().subList(0,n).equals(base.passes())||c.passes().size()!=n+8)throw new AssertionError("native post chain prefix or codec");
 int[] w={64,32,8,4,1,256},h={64,16,8,2,1,256};String[] names={"cim_lod0","cim_lod1","cim_lod2","cim_lod3","cim_lod4","cim_lod_result"};
 for(int i=0;i<names.length;i++){final String name=names[i];var target=c.internalTargets().entrySet().stream().filter(e->e.getKey().getPath().equals(name)).findFirst().orElseThrow().getValue();if(target.width().orElseThrow()!=w[i]||target.height().orElseThrow()!=h[i])throw new AssertionError(name);if(!c.passes().get(n+i).outputTarget().getPath().equals(name))throw new AssertionError("output "+name);}
 var raw=(PostChainConfig.TextureInput)c.passes().get(n).inputs().getFirst();if(!raw.location().toString().equals("c-imagine:native-lod-state")||raw.bilinear()||raw.width()!=128||raw.height()!=128)throw new AssertionError("raw texture abi");
 var ray=c.passes().get(n+5);if(ray.inputs().size()!=5)throw new AssertionError("ray hierarchy");for(int i=0;i<5;i++){var in=(PostChainConfig.TargetInput)ray.inputs().get(i);if(!in.targetId().getPath().equals(names[i])||in.useDepthBuffer()||in.bilinear())throw new AssertionError("ray edge "+i);}
 if(!c.passes().getLast().outputTarget().toString().equals("minecraft:entity_outline"))throw new AssertionError("final outline");
 System.out.println("PASS exact stock 26.3 native codec roundtrip, "+n+" existing passes identical, six hierarchy/result sizes, raw texture+five hierarchy input bindings, final native outline.");
 }
}
