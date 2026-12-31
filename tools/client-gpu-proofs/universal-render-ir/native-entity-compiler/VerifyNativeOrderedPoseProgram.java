import com.mojang.blaze3d.vertex.PoseStack;
import dev.engine_room.flywheel.lib.transform.PoseTransformStack;
import net.minecraft.core.Direction;
import net.createmod.catnip.math.AngleHelper;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import java.util.Random;
/** Direct original source default library calls for the exact non-rider ordered
 * Y-Z-Y renderer branch. Actual vehicle-dependent source branches not admitted. */
public final class VerifyNativeOrderedPoseProgram{
 static float nudge(int i){return (((float)i+.5f)/8f-.5f)*.004f;}
 static int eq(float[] a,float[] b){for(int i=0;i<a.length;i++)if(Float.floatToRawIntBits(a[i])!=Float.floatToRawIntBits(b[i]))throw new AssertionError("matrix word "+i+" "+a[i]+" != "+b[i]);return a.length;}
 static void rotate(Matrix4f p,Matrix3f n,int axis,float degrees){
  float r=.017453292f*degrees;if(r==0)return;
  Quaternionf q=axis==1?new Quaternionf().rotationY(r):new Quaternionf().rotationZ(r);
  p.rotate(q);n.rotate(q);
 }
 static int check(int id,float oldYaw,float yaw,float oldPitch,float pitch,float partial,Direction dir){
  float a=-(partial==1f?yaw:AngleHelper.angleLerp(partial,oldYaw,yaw)),b=partial==1f?pitch:AngleHelper.angleLerp(partial,oldPitch,pitch),c=(dir.getAxis().isHorizontal()?dir:Direction.SOUTH).toYRot();
  PoseStack p=new PoseStack();p.translate(-.5f,0f,-.5f);
  PoseTransformStack s=new PoseTransformStack(p);s.nudge(id);s.center();s.rotateYDegrees(a);s.rotateZDegrees(b);s.rotateYDegrees(c);s.uncenter();
  int m=id*31*493286711;m=m*m*97199825+m*98761;
  Matrix4f pose=new Matrix4f().translate(-.5f,0f,-.5f).translate(nudge((m>>>16)&7),nudge((m>>>20)&7),nudge((m>>>24)&7)).translate(.5f,.5f,.5f);Matrix3f normal=new Matrix3f();
  rotate(pose,normal,1,a);rotate(pose,normal,2,b);rotate(pose,normal,1,c);pose.translate(-.5f,-.5f,-.5f);
  return eq(p.last().pose().get(new float[16]),pose.get(new float[16]))+eq(p.last().normal().get(new float[9]),normal.get(new float[9]));
 }
 public static void main(String[] args){Random r=new Random(0xCA1);int words=0,n=0;
  for(int i=0;i<24000;i++){float a=(r.nextFloat()-.5f)*131072f,b=(r.nextFloat()-.5f)*131072f,c=(r.nextFloat()-.5f)*131072f,d=(r.nextFloat()-.5f)*131072f,p=r.nextFloat();words+=check(r.nextInt(),a,b,c,d,p,Direction.values()[i%6]);n++;}
  for(Direction dir:Direction.values()){words+=check(0,0,0,0,0,0,dir);n++;words+=check(-1,-180,180,180,-180,.5f,dir);n++;}
  System.out.println("{\"scope\":\"actual original PoseTransformStack default operation sequence vs generic typed JOML source candidate for non-rider Y-Z-Y branch, synthetic inputs\",\"controls\":"+n+",\"actualOriginalNativeMatrixWordsExact\":"+words+",\"nativeJomlFma\":"+org.joml.Runtime.HAS_Math_fma+",\"nativeJomlFastMath\":"+org.joml.Options.FASTMATH+",\"actualSourceWorldDraws\":0}");
 }
}
