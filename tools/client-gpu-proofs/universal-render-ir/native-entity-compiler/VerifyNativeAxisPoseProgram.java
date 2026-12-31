import com.mojang.blaze3d.vertex.PoseStack;
import dev.engine_room.flywheel.lib.transform.PoseTransformStack;
import net.minecraft.core.Direction;
import net.createmod.catnip.math.AngleHelper;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import java.util.Random;

/** Actual original source PoseTransformStack library operations vs emitted
 * generic typed transform operations, no live contraption/world fixture. */
public final class VerifyNativeAxisPoseProgram{
 static float nudge(int i){return (((float)i+.5f)/8f-.5f)*.004f;}
 static int eq(float[] a,float[] b){for(int i=0;i<a.length;i++)if(Float.floatToRawIntBits(a[i])!=Float.floatToRawIntBits(b[i]))throw new AssertionError("matrix word "+i+" "+a[i]+" != "+b[i]);return a.length;}
 static int check(int id,float previous,float current,float partial,Direction.Axis axis){
  float sourceAngle=partial==1f?current:AngleHelper.angleLerp(partial,previous,current);
  // Exact native original library called in original ControlledContraptionEntity
  // source opcode order; no source actor fields are invented as runtime evidence.
  PoseStack p=new PoseStack();
  PoseTransformStack s=new PoseTransformStack(p);
  s.nudge(id);if(axis!=null){s.center();s.rotateDegrees(sourceAngle,axis);s.uncenter();}
  // Emitted generic typed operations, exact original JOML matrix stack.
  int m=id*31*493286711;m=m*m*97199825+m*98761;
  Matrix4f pose=new Matrix4f().translate(nudge((m>>>16)&7),nudge((m>>>20)&7),nudge((m>>>24)&7));
  Matrix3f normal=new Matrix3f();
  if(axis!=null){pose.translate(.5f,.5f,.5f);float radians=.017453292f*sourceAngle;
   if(radians!=0f){float x=axis==Direction.Axis.X?1:0,y=axis==Direction.Axis.Y?1:0,z=axis==Direction.Axis.Z?1:0;Quaternionf q=new Quaternionf().setAngleAxis(radians,x,y,z);pose.rotate(q);normal.rotate(q);}
   pose.translate(-.5f,-.5f,-.5f);
  }
  return eq(p.last().pose().get(new float[16]),pose.get(new float[16]))+eq(p.last().normal().get(new float[9]),normal.get(new float[9]));
 }
 public static void main(String[] args){Random r=new Random(0xCA1);int words=0,n=0;
  for(int i=0;i<24000;i++){float a=(r.nextFloat()-.5f)*131072f,b=(r.nextFloat()-.5f)*131072f,p=r.nextFloat();Direction.Axis ax=i%4==3?null:Direction.Axis.values()[i%4];words+=check(r.nextInt(),a,b,p,ax);n++;}
  for(Direction.Axis ax:Direction.Axis.values()){words+=check(0,0,0,0,ax);n++;words+=check(-1,-180,180,.5f,ax);n++;}
  System.out.println("{\"scope\":\"actual original PoseTransformStack default operation sequence vs generic typed JOML source candidate, synthetic bounded input controls\",\"controls\":"+n+",\"actualOriginalNativeMatrixWordsExact\":"+words+",\"nativeJomlFma\":"+org.joml.Runtime.HAS_Math_fma+",\"nativeJomlFastMath\":"+org.joml.Options.FASTMATH+",\"actualSourceWorldDraws\":0}");
 }
}
