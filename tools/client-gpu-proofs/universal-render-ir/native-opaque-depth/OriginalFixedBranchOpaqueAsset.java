import com.google.gson.*;
import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import net.minecraft.client.model.*;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import java.nio.file.*;
import java.util.*;

public class OriginalFixedBranchOpaqueAsset {
 static int b(float f){return Float.floatToRawIntBits(f);}
 static final class V implements VertexConsumer{
  List<int[]> p=new ArrayList<>(),uv=new ArrayList<>(),norm=new ArrayList<>();
  public VertexConsumer addVertex(float x,float y,float z){p.add(new int[]{b(x),b(y),b(z)});return this;}
  public VertexConsumer setColor(int r,int g,int b,int a){return this;}
  public VertexConsumer setUv(float u,float v){uv.add(new int[]{b(u),b(v)});return this;}
  public VertexConsumer setUv1(int u,int v){return this;}
  public VertexConsumer setUv2(int u,int v){return this;}
  public VertexConsumer setNormal(float x,float y,float z){norm.add(new int[]{b(x),b(y),b(z)});return this;}
  Map<String,Object> all(){return Map.of("positionsF32Bits",p,"uvF32Bits",uv,"normalsF32Bits",norm);}
 }
 // Fixture source compiler adapter. Original source model class (not source entity/mod
 // registry ID) determines exact source native resource. Output generic local quads.
 static BoatModel model(String c){return switch(c){
  case "net.minecraft.client.model.BoatModel"->new BoatModel(BoatModel.createBodyModel().bakeRoot());
  case "net.minecraft.client.model.ChestBoatModel"->new ChestBoatModel(ChestBoatModel.createBodyModel().bakeRoot());
  default->throw new IllegalArgumentException("Unqualified original fixed source geometry program");
 };}
 static V geometry(String c,PoseStack pose,Float sourceYaw){
  BoatModel m=model(c);
  // Actual original BoatModel.animatePaddle bytecode, inactive source controller
  // branch returns rowing time0. Original Mth executes exact source float.
  for(int i=0;i<2;i++){
   var part=m.parts().get(5+i);
   float t=0f;
   part.xRot=Mth.clampedLerp(-1.0471976f,-.2617994f,(Mth.sin(-t)+1f)/2f);
   float y=Mth.clampedLerp(-.7853982f,.7853982f,(Mth.sin(-t+1f)+1f)/2f);
   part.yRot=i==1?3.1415927f-y:y;
  }
  if(sourceYaw!=null){pose.translate(0f,.375f,0f);pose.mulPose(Axis.YP.rotationDegrees(180f-sourceYaw));}
  pose.scale(-1,-1,1);pose.mulPose(Axis.YP.rotationDegrees(90f));
  V v=new V();for(ModelPart p:m.parts())p.render(pose,v,15728640,655360);
  if(v.p.size()!=v.uv.size()||v.p.size()!=v.norm.size())throw new AssertionError("source geometry attributes");
  return v;
 }
 static String bodyClass(JsonObject j){
  String selected=j.getAsJsonObject("sourceRendererTextureLocationQuery").has("sourceTextureId")?j.getAsJsonObject("sourceRendererTextureLocationQuery").get("sourceTextureId").getAsString():"";
  for(var v:j.getAsJsonArray("actualOriginalSourceModelAnimationCalls")){
   var q=v.getAsJsonObject();if(q.has("actualOriginalModelClass")){
    String cl=q.get("actualOriginalModelClass").getAsString();
    if(cl.equals("net.minecraft.client.model.BoatModel")||cl.equals("net.minecraft.client.model.ChestBoatModel"))return cl;
   }
  }
  throw new IllegalArgumentException("No actual original native model method");
 }
 public static void main(String[] args)throws Exception{
  var frames=JsonParser.parseString(Files.readString(Path.of(args[0]))).getAsJsonArray();
  Map<String,Object> assets=new LinkedHashMap<>();List<Object> controls=new ArrayList<>();
  // Select exact typed native source cohort shape, not source registry actor name.
  for(var e:frames){var j=e.getAsJsonObject();boolean depth=false;
   for(var q:j.getAsJsonArray("actualNativeSourceRendererOracles")){var o=q.getAsJsonObject();if(o.get("sourceRawVertexStride").getAsInt()==12&&o.get("sourceRenderType").getAsString().contains("writeColor=false, writeDepth=true"))depth=true;}
   if(!depth)continue;
   String cl=bodyClass(j);assets.computeIfAbsent(cl,k->geometry(k,new PoseStack(),null).all());
   PoseStack input=new PoseStack();var p=j.getAsJsonArray("actualNativeDispatcherInputPoseBits");float[] f=new float[16];for(int i=0;i<16;i++)f[i]=Float.intBitsToFloat(p.get(i).getAsInt());input.last().pose().set(f);
   var pp=j.getAsJsonArray("actualNativeDispatcherInputNormalBits");float[] n=new float[9];for(int i=0;i<9;i++)n[i]=Float.intBitsToFloat(pp.get(i).getAsInt());input.last().normal().set(n);
   float yaw=Float.intBitsToFloat(j.get("actualNativeRendererYawBits").getAsInt());var out=geometry(cl,input,yaw);
   controls.add(Map.of("sourceUUID",j.get("sourceUUID").getAsString(),"sourceFrame",j.get("sourceFrame").getAsInt(),"originalNativeModelClass",cl,"actualOriginalPosedAttributes",out.all()));
  }
  Files.writeString(Path.of(args[1]),new Gson().toJson(Map.of("nativeHeldBranchLocalAssets",assets,"nativeSourceControls",controls)));
  System.out.println("PASS source native immutable branch geometry "+assets.size()+" original assets, "+controls.size()+" source controls");
 }
}
