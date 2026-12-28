import com.google.gson.*;
import java.util.zip.ZipFile;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import net.minecraft.client.renderer.block.model.ItemTransform;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.world.item.ItemDisplayContext;
import java.util.*;
public class SourceHeldTransformProof {
 static final Map<String,ItemDisplayContext> MODES=Map.of(
 "firstperson_righthand",ItemDisplayContext.FIRST_PERSON_RIGHT_HAND,"firstperson_lefthand",ItemDisplayContext.FIRST_PERSON_LEFT_HAND,
 "thirdperson_righthand",ItemDisplayContext.THIRD_PERSON_RIGHT_HAND,"thirdperson_lefthand",ItemDisplayContext.THIRD_PERSON_LEFT_HAND,
 "ground",ItemDisplayContext.GROUND,"fixed",ItemDisplayContext.FIXED,"head",ItemDisplayContext.HEAD);
 static final Gson GSON=new GsonBuilder().registerTypeAdapter(ItemTransform.class,new ItemTransform.Deserializer()).registerTypeAdapter(ItemTransforms.class,new ItemTransforms.Deserializer()).create();
 static void check(org.joml.Vector3f v,JsonArray a,float scale,String key){
  float[] q={v.x(),v.y(),v.z()};for(int i=0;i<3;i++)if(Math.abs(q[i]-a.get(i).getAsFloat()*scale)>1e-5)throw new AssertionError(key+" "+v+" != "+a);
 }
 public static void main(String[] args)throws Exception{
  var report=JsonParser.parseString(Files.readString(Path.of(args[0]))).getAsJsonObject().getAsJsonObject("items");
  List<ZipFile> jars=new ArrayList<>();for(int i=1;i<args.length;i++)jars.add(new ZipFile(args[i]));
  var memo=new HashMap<String,ItemTransforms>();int checks=0;
  try{
   for(var row:report.entrySet()){
    Map<ItemDisplayContext,ItemTransform> actual=new EnumMap<>(ItemDisplayContext.class);
    var info=row.getValue().getAsJsonObject();
    for(var r:info.getAsJsonArray("source")){
     String asset=r.getAsJsonObject().get("asset").getAsString();
     var direct=memo.get(asset);
     if(direct==null){
      JsonObject model=null;
      for(var jar:jars){var entry=jar.getEntry(asset);if(entry!=null)try(var in=jar.getInputStream(entry)){model=JsonParser.parseString(new String(in.readAllBytes(),StandardCharsets.UTF_8)).getAsJsonObject();break;}}
      if(model==null)throw new AssertionError("source missing "+asset);
      direct=GSON.fromJson(model.has("display")?model.get("display"):new JsonObject(),ItemTransforms.class);memo.put(asset,direct);
     }
     for(var ctx:MODES.values())if(direct.hasTransform(ctx))actual.put(ctx,direct.getTransform(ctx));
    }
    for(var mode:MODES.entrySet()){
     var t=actual.getOrDefault(mode.getValue(),ItemTransform.NO_TRANSFORM);
     var expected=info.getAsJsonObject("transforms").getAsJsonObject(mode.getKey());
     check(t.rotation,expected.getAsJsonArray("rotation"),1,row.getKey());
     check(t.translation,expected.getAsJsonArray("translation"),1f/16,row.getKey());
     check(t.scale,expected.getAsJsonArray("scale"),1,row.getKey());
     if(t.rightRotation.lengthSquared()>1e-10)throw new AssertionError("unsupported source right rotation");
     checks++;
    }
   }
  }finally{for(var jar:jars)jar.close();}
  System.out.println("SOURCE_NATIVE_HELD_TRANSFORMS_PASS items="+report.size()+" contexts="+checks);
 }
}
