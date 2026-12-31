import net.createmod.catnip.math.AngleHelper;
import java.util.Random;
/** Direct original source default math function bytecode, no game runtime. */
public final class VerifyNativeAngleLerp{
 static float candidate(float p,float a,float b){if(p==1f)return b;float d=((b%360f-a%360f)%360f+540f)%360f-180f;return a+d*p;}
 static float actual(float p,float a,float b){return p==1f?b:AngleHelper.angleLerp(p,a,b);}
 static void mainCheck(){
  var r=new Random(0xC1AF);int n=0,exact=0;float max=0;for(int i=0;i<200000;i++){float a=(r.nextFloat()-.5f)*131072f,b=(r.nextFloat()-.5f)*131072f,p=r.nextFloat();float v=actual(p,a,b),w=candidate(p,a,b);n++;if(Float.floatToRawIntBits(v)==Float.floatToRawIntBits(w))exact++;max=Math.max(max,Math.abs(v-w));}
  System.out.println("{\"scope\":\"actual original AngleHelper.angleLerp source bytecode against f32 shader candidate, synthetic inputs\",\"controls\":"+n+",\"exact\":"+exact+",\"maximumAbsoluteDegrees\":"+max+"}");
 }
 public static void main(String[] args){mainCheck();}
}
