import com.google.gson.*;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.model.BoatModel;
import com.mojang.math.Axis;
import java.nio.file.*;
import java.util.*;

public final class OriginalNativeDepthAsset {
 static final class V implements VertexConsumer{
  List<int[]> p=new ArrayList<>();
  public VertexConsumer addVertex(float x,float y,float z){p.add(new int[]{Float.floatToRawIntBits(x),Float.floatToRawIntBits(y),Float.floatToRawIntBits(z)});return this;}
  public VertexConsumer setColor(int r,int g,int b,int a){return this;}
  public VertexConsumer setUv(float u,float v){return this;}
  public VertexConsumer setUv1(int u,int v){return this;}
  public VertexConsumer setUv2(int u,int v){return this;}
  public VertexConsumer setNormal(float x,float y,float z){return this;}
 }
 static List<int[]> geometry(float yaw,PoseStack pose){
  // Exact original source bytecode dry/held branch, from actual loaded source
  // renderer: translate .375; Y(180-yaw); scale(-1,-1,1); Y90; waterPatch.
  pose.translate(0f,.375f,0f);pose.mulPose(Axis.YP.rotationDegrees(180f-yaw));pose.scale(-1,-1,1);pose.mulPose(Axis.YP.rotationDegrees(90f));
  V p=new V();BoatModel.createBodyModel().bakeRoot().getChild("water_patch").render(pose,p,0,0);
  if(p.p.size()!=24)throw new AssertionError("source native patch geometry");return p.p;
 }
 public static void main(String[] args)throws Exception{
  var source=JsonParser.parseString(Files.readString(Path.of(args[0]))).getAsJsonArray();
  List<Object> controls=new ArrayList<>();
  for(var e:source){var j=e.getAsJsonObject();boolean mask=false;for(var o:j.getAsJsonArray("actualNativeSourceRendererOracles")){var b=o.getAsJsonObject();if(b.get("sourceRawVertexStride").getAsInt()==12&&b.get("sourceRenderType").getAsString().contains("writeColor=false, writeDepth=true"))mask=true;}
   if(!mask)continue;
   PoseStack pose=new PoseStack();var raw=j.getAsJsonArray("actualNativeDispatcherInputPoseBits");float[] matrix=new float[16];for(int i=0;i<16;i++)matrix[i]=Float.intBitsToFloat(raw.get(i).getAsInt());
   pose.last().pose().set(matrix);float yaw=Float.intBitsToFloat(j.get("actualNativeRendererYawBits").getAsInt());
   controls.add(Map.of("sourceUUID",j.get("sourceUUID").getAsString(),"sourceFrame",j.get("sourceFrame").getAsInt(),"actualNativeSourceDryBranchPositions",geometry(yaw,pose)));
  }
  // Immutable source-local geometry at canonical yaw0; no original camera,
  // frame pose, colors, lights, or final rendered position published.
  var local=geometry(0,new PoseStack());Map<String,Object> d=Map.of("canonicalYaw",0,"originalSourceLocalPositionsF32Bits",local,"actualSourceCpuControls",controls);
  Files.writeString(Path.of(args[1]),new Gson().toJson(d));
  System.out.println("PASS original native water patch resource/model CPU: "+local.size()+" immutable local vertices, "+controls.size()+" original source camera controls");
 }
}
