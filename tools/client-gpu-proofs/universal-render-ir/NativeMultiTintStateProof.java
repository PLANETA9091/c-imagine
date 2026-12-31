import java.util.*;
import com.google.gson.*;
import com.mojang.serialization.JsonOps;
import io.netty.buffer.Unpooled;
import net.minecraft.client.renderer.item.*;
import net.minecraft.client.renderer.item.properties.numeric.RangeSelectItemModelProperties;
import net.minecraft.client.color.item.CustomModelDataSource;
import net.minecraft.client.color.item.ItemTintSources;
import net.minecraft.world.item.component.CustomModelData;
/** Actual stock 26.3 native tint-list and item definition codecs.
 * Candidate state/cull encoding only; no actual shader/batched display claim.
 */
public final class NativeMultiTintStateProof {
 static int pack(int state,int visible){
  if(state<0||state>=77600||visible<0||visible>63)throw new IllegalArgumentException();
  return 0x800000 | (visible<<17) | state;
 }
 static int verify(List<Integer> colors){
  var d=new CustomModelData(List.of(),List.of(),List.of(),colors);
  var buf=Unpooled.buffer();
  try{
   CustomModelData.STREAM_CODEC.encode(buf,d);int bytes=buf.readableBytes();
   var decoded=CustomModelData.STREAM_CODEC.decode(buf);
   if(buf.readableBytes()!=0||!decoded.equals(d)||decoded.colors().size()!=colors.size())throw new AssertionError("roundtrip");
   for(int i=0;i<colors.size();i++){
    int c=decoded.getColor(i);
    if(c!=colors.get(i)||c<0||c>0xffffff)throw new AssertionError("tint "+i);
    if(c!=0&&((c&0x800000)==0||(c&0x1ffff)>=77600))throw new AssertionError("state");
   }
   if(decoded.getColor(colors.size())!=null)throw new AssertionError("list bound");
   return bytes;
  }finally{buf.release();}
 }
 static void model(int n){
  var root=new JsonObject();var model=new JsonObject();root.add("model",model);model.addProperty("type","minecraft:model");
  model.addProperty("model","c-imagine:generic_scene_cells/capacity_candidate");
  var tints=new JsonArray();model.add("tints",tints);
  for(int i=0;i<n;i++){var t=new JsonObject();t.addProperty("type","minecraft:custom_model_data");t.addProperty("index",i);t.addProperty("default",0);tints.add(t);}
  ClientItem actual=ClientItem.CODEC.parse(JsonOps.INSTANCE,root).getOrThrow();
  JsonElement re=ClientItem.CODEC.encodeStart(JsonOps.INSTANCE,actual).getOrThrow();
  var got=(CuboidItemModelWrapper.Unbaked)ClientItem.CODEC.parse(JsonOps.INSTANCE,re).getOrThrow().model();
  if(got.tints().size()!=n)throw new AssertionError("count");
  for(int i=0;i<n;i++){var t=(CustomModelDataSource)got.tints().get(i);if(t.index()!=i||(t.defaultColor()&0xffffff)!=0)throw new AssertionError("default/index");}
 }
 public static void main(String[] args)throws Exception{
  ItemModels.bootstrap();RangeSelectItemModelProperties.bootstrap();ItemTintSources.bootstrap();
  int states=0,batches=0;
  for(int from=0;from<77600;from+=64){
   var colors=new ArrayList<Integer>();
   for(int s=from;s<Math.min(77600,from+64);s++){colors.add(pack(s,s&63));states++;}
   while(colors.size()<64)colors.add(0);
   verify(colors);batches++;
  }
  for(int n:new int[]{1,4,8,16,32,64,128,256,512,1024,4096}){
   var colors=new ArrayList<Integer>();
   for(int i=0;i<n;i++){colors.add(i%7==0?0:pack((i*177)%77600,i&63));}
   int bytes=verify(colors);model(n);
   System.out.println("native tint cells="+n+" componentWireBytes="+bytes+" exact ClientItem indices");
  }
  System.out.println("PASS "+states+" actual source native state IDs, "+batches+" 64-cell stock component packets; multi-cell native codec proof only");
 }
}
