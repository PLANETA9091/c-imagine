import com.google.gson.*;
import java.util.zip.ZipFile;
import java.nio.file.*;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import net.minecraft.client.resources.model.cuboid.CuboidModel;
import net.minecraft.world.item.ItemDisplayContext;
import java.util.*;
public class TargetHeldTransformProof {
 static final Map<String,ItemDisplayContext> MODES=Map.of(
 "firstperson_righthand",ItemDisplayContext.FIRST_PERSON_RIGHT_HAND,"firstperson_lefthand",ItemDisplayContext.FIRST_PERSON_LEFT_HAND,
 "thirdperson_righthand",ItemDisplayContext.THIRD_PERSON_RIGHT_HAND,"thirdperson_lefthand",ItemDisplayContext.THIRD_PERSON_LEFT_HAND,
 "ground",ItemDisplayContext.GROUND,"fixed",ItemDisplayContext.FIXED,"head",ItemDisplayContext.HEAD);
 static void check(org.joml.Vector3fc v,JsonArray a,float scale,String key){
  float[] q={v.x(),v.y(),v.z()};for(int i=0;i<3;i++)if(Math.abs(q[i]-a.get(i).getAsFloat()*scale)>1e-5)throw new AssertionError(key+" "+v+" != "+a);
 }
 public static void main(String[] args)throws Exception{
  var report=JsonParser.parseString(Files.readString(Path.of(args[0]))).getAsJsonObject().getAsJsonObject("items");
  int checks=0;
  try(var z=new ZipFile(args[1])){
   for(var row:report.entrySet()){
    var info=row.getValue().getAsJsonObject();CuboidModel model;
    try(var r=new InputStreamReader(z.getInputStream(z.getEntry(info.get("target").getAsString())),StandardCharsets.UTF_8)){model=CuboidModel.fromStream(r);}
    for(var mode:MODES.entrySet()){
     var t=model.transforms().getTransform(mode.getValue());
     var expected=info.getAsJsonObject("transforms").getAsJsonObject(mode.getKey());
     check(t.rotation(),expected.getAsJsonArray("rotation"),1,row.getKey());
     check(t.translation(),expected.getAsJsonArray("translation"),1f/16,row.getKey());
     check(t.scale(),expected.getAsJsonArray("scale"),1,row.getKey());
     checks++;
    }
   }
  }
  System.out.println("TARGET_NATIVE_HELD_TRANSFORMS_PASS items="+report.size()+" contexts="+checks);
 }
}
