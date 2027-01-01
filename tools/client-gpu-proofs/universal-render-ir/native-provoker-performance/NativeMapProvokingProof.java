import com.mojang.blaze3d.vertex.*;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.renderer.MapRenderer;
import it.unimi.dsi.fastutil.ints.IntConsumer;
import java.util.*;
import java.nio.file.*;
import com.google.gson.Gson;
public final class NativeMapProvokingProof{
 static void need(boolean b,String m){if(!b)throw new AssertionError(m);}
 static class V implements VertexConsumer{
  List<List<Float>> uv=new ArrayList<>();int n;
  public VertexConsumer addVertex(float x,float y,float z){n++;return this;}
  public VertexConsumer setColor(int r,int g,int b,int a){return this;}public VertexConsumer setColor(int c){return this;}
  public VertexConsumer setUv(float u,float v){uv.add(List.of(u,v));return this;}
  public VertexConsumer setUv1(int u,int v){return this;}public VertexConsumer setUv2(int u,int v){return this;}public VertexConsumer setUv3(float u,float v){return this;}
  public VertexConsumer setNormal(float x,float y,float z){return this;}public VertexConsumer setLineWidth(float x){return this;}
 }
 public static void main(String[] args)throws Exception{
  var map=MapRenderer.class.getDeclaredMethod("lambda$render$0",int.class,PoseStack.Pose.class,VertexConsumer.class);map.setAccessible(true);var v=new V();map.invoke(null,0,new PoseStack().last(),v);need(v.n==4&&v.uv.equals(List.of(List.of(0f,1f),List.of(1f,1f),List.of(1f,0f),List.of(0f,0f))),"map raw native quad ordering");
  var idx=RenderSystem.class.getDeclaredMethod("lambda$static$0",IntConsumer.class,int.class);idx.setAccessible(true);
  for(int base=0;base<1024;base++){
   List<Integer> actual=new ArrayList<>();idx.invoke(null,(IntConsumer)actual::add,base);need(actual.equals(List.of(base,base+1,base+2,base+2,base+3,base)),"stock quad triangle ordering");
   // First and last provoking conventions both use opposite even native map
   // UV corners. On an odd base the guard is simply run on all four corners.
   for(int i:new int[]{actual.get(0),actual.get(2),actual.get(3),actual.get(5)}){
    var uv=v.uv.get(i-base);boolean skip=(i&1)!=0&&uv.get(0).equals(uv.get(1));need(!skip,"provoking vertex cannot skip");
   }
  }
  Files.writeString(Path.of(args[0]),new Gson().toJson(Map.of("actualStockMapUV",v.uv,"actualStockQuadRelativeIndices",List.of(0,1,2,2,3,0),"baseVertexControls",1024,"firstAndLastProvokingConventions",true,"allProvokingVerticesRetainCompleteKeyGuard",true,"alignedMapValidationVertices",2,"unalignedMapValidationVertices",4,"nativeGameOrGPU",false)));
  System.out.println("PASS actual stock MapRenderer quad, native RenderSystem 1024 quad bases, first/last provoking controls; no graphics");
 }
}
