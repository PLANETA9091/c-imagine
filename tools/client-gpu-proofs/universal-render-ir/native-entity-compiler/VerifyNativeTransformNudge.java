import dev.engine_room.flywheel.lib.transform.Translate;
import java.util.Random;
/** Direct original source default method bytecode execute; no game/world/GPU. */
public final class VerifyNativeTransformNudge implements Translate<VerifyNativeTransformNudge>{
 float x,y,z;
 @Override public VerifyNativeTransformNudge translate(float x,float y,float z){this.x=x;this.y=y;this.z=z;return this;}
 static float f(int v){return (((float)v+.5f)/8f-.5f)*.004f;}
 static int raw(float x){return Float.floatToRawIntBits(x);}
 static int check(int value,VerifyNativeTransformNudge n){n.nudge(value);
  // GLSL uint arithmetic matches low source signed-long residue; only source bits 16..26 read.
  int m=value*31*493286711;
  m=m*m*97199825+m*98761;
  if(raw(n.x)!=raw(f((m>>>16)&7))||raw(n.y)!=raw(f((m>>>20)&7))||raw(n.z)!=raw(f((m>>>24)&7)))throw new AssertionError("native source mismatch");
  return 3;
 }
 public static void main(String[] args){var n=new VerifyNativeTransformNudge();int checked=0;
  for(int id=-65536;id<65536;id++)checked+=check(id,n);
  var rng=new Random(0xC1AF);for(int i=0;i<100000;i++)checked+=check(rng.nextInt(),n);
  for(int i:new int[]{Integer.MIN_VALUE,Integer.MAX_VALUE,0,-1})checked+=check(i,n);
  System.out.println("{\"scope\":\"actual original Translate.nudge default JVM bytecode, no native world\",\"originalSourceFloatWordsExact\":"+checked+",\"gpuProgram\":\"low 32-bit unsigned arithmetic, source native input runtime id\"}");
 }
}
