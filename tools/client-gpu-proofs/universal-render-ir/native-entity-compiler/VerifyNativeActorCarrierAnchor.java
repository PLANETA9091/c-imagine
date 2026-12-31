import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MapRenderer;
import net.minecraft.core.Direction;
import org.joml.Vector3f;
import java.lang.reflect.*;
import java.util.Random;
import java.util.ArrayList;
/** Original target26.3 native map vertex emitter, actual native PoseStack.
 * The deterministic SOUTH invisible rotation0 carrier input is a private
 * source-only qualification. Does not launch/render a game or claim live.
 */
public class VerifyNativeActorCarrierAnchor {
 record Corner(float x,float y,float z,float u,float v){}
 public static void main(String[] args)throws Exception{
  Method emit=MapRenderer.class.getDeclaredMethod("lambda$render$0",int.class,PoseStack.Pose.class,VertexConsumer.class);emit.setAccessible(true);
  Random random=new Random(412058);
  long total=0;double worst=0;
  for(int n=0;n<20000;n++){
   int cx=random.nextInt(60000001)-30000000,cy=random.nextInt(512)-128,cz=random.nextInt(60000001)-30000000;
   double fx=random.nextDouble(),fy=random.nextDouble(),fz=random.nextDouble();
   int ax=random.nextInt(257)-128,ay=random.nextInt(257)-128,az=random.nextInt(257)-128;
   // Native ItemFrame bounding box center at BlockPos center + facing*(-.46875).
   // Dispatcher moves to camera-relative entity position+renderOffset; original
   // ItemFrameRenderer cancels renderOffset then restores .46875 along facing.
   PoseStack pose=new PoseStack();
   pose.translate(ax+.5-fx,ay+.5-fy,az+.03125-fz);
   pose.translate(0.,0.,.46875);
   pose.rotateDegrees(Axis.XP,0);
   pose.rotateDegrees(Axis.YP,180f-Direction.SOUTH.toYRot());
   pose.translate(0f,0f,.5f); // native invisible branch
   pose.rotateDegrees(Axis.ZP,0); // native rotation0
   pose.rotateDegrees(Axis.ZP,180);
   pose.scale(.0078125f,.0078125f,.0078125f);
   pose.translate(-64f,-64f,0f);
   pose.translate(0f,0f,-1f);
   ArrayList<Corner> rows=new ArrayList<>(4);float[] pos=new float[3];
   VertexConsumer c=(VertexConsumer)Proxy.newProxyInstance(VertexConsumer.class.getClassLoader(),new Class[]{VertexConsumer.class},(obj,m,ar)->{
    if(m.getName().equals("addVertex")&&ar.length==4){
      PoseStack.Pose p=(PoseStack.Pose)ar[0];Vector3f v=p.pose().transformPosition((float)ar[1],(float)ar[2],(float)ar[3],new Vector3f());
      pos[0]=v.x;pos[1]=v.y;pos[2]=v.z;
    }else if(m.getName().equals("setUv"))rows.add(new Corner(pos[0],pos[1],pos[2],(float)ar[0],(float)ar[1]));
    return obj;
   });
   emit.invoke(null,0,pose.last(),c);if(rows.size()!=4)throw new AssertionError("native map emit count");
   for(Corner q:rows){
    // shader must operate local cell deltas first, before integer camera block
    // conversion (avoids losing fraction near +/-30M world border).
    float x=(q.x+(float)fx)-(q.u-.5f),y=(q.y+(float)fy)-(.5f-q.v),z=q.z+(float)fz;
    float rx=Math.abs(x-(ax+.5f)),ry=Math.abs(y-(ay+.5f)),rz=Math.abs(z-(az+.007890625f));
    worst=Math.max(worst,Math.max(rx,Math.max(ry,rz)));
    int X=(int)Math.floor(x)+cx,Y=(int)Math.floor(y)+cy,Z=(int)Math.floor(z)+cz;
    if(X!=cx+ax||Y!=cy+ay||Z!=cz+az)throw new AssertionError("native anchor corner: "+q+" "+ax+","+ay+","+az+" "+X+","+Y+","+Z+" residual "+rx+","+ry+","+rz);
    total++;
   }
  }
  System.out.printf("PASS actual original target native MapRenderer emitter and PoseStack, %d vertex controls exact integer anchors, max center residual %.9f; no actual game/client render%n",total,worst);
 }
}
