import net.createmod.catnip.math.AngleHelper;
import java.util.Random;
/** Direct original source default math function bytecode, no game runtime. */
public final class VerifyNativeAngleLerp{
 static float candidate(float p,float a,float b){if(p==1f)return b;float d=((b%360f-a%360f)%360f+540f)%360f-180f;return a+d*p;}
 record DD(float hi,float lo){}
 static DD sum(float a,float b){float s=a+b,bv=s-a,e=(a-(s-bv))+(b-bv);return new DD(s,e);}
 static DD add(DD a,float b){var t=sum(a.hi,b);return sum(t.hi,t.lo+a.lo);}
 static DD product(float a,float b){float p=a*b;float t=4097f*a,ah=t-(t-a),al=a-ah;float u=4097f*b,bh=u-(u-b),bl=b-bh;float err=((ah*bh-p)+ah*bl+al*bh)+al*bl;return new DD(p,err);}
 static boolean ge(DD a,float x){return a.hi>x||a.hi==x&&a.lo>=0;}
 static boolean gt(DD a,float x){return a.hi>x||a.hi==x&&a.lo>0;}
 static DD rem360(DD x){if(ge(x,360))return add(x,-360);if(!gt(x,-360))return add(x,360);return x;}
 static float exactCandidate(float p,float a,float b){if(p==1)return b;
   float ar=a-(float)(((int)a/360)*360),br=b-(float)(((int)b/360)*360);
   DD d=rem360(sum(br,-ar));d=add(d,540);d=rem360(d);d=rem360(d);d=add(d,-180);
   float shortD=d.hi+d.lo;
   DD c=add(product(shortD,p),a);return c.hi+c.lo;
 }
 static float quantizedCandidate(float p,float a,float b){if(p==1)return b;
    int ar=((int)(a*128))%46080,br=((int)(b*128))%46080;
    int d=((br-ar)%46080+69120)%46080-23040;
    DD c=add(product(d/128f,p),a);return c.hi+c.lo;}
 static float actual(float p,float a,float b){return p==1f?b:AngleHelper.angleLerp(p,a,b);}
 static void mainCheck(){
  var r=new Random(0xC1AF);int n=0,exact=0,ddExact=0,integerExact=0;float ddMax=0;float max=0;for(int i=0;i<200000;i++){float a=(r.nextFloat()-.5f)*131072f,b=(r.nextFloat()-.5f)*131072f,p=r.nextFloat();float v=actual(p,a,b),w=candidate(p,a,b);if(Float.floatToRawIntBits(v)==Float.floatToRawIntBits(quantizedCandidate(p,a,b)))integerExact++;float dd=exactCandidate(p,a,b);ddMax=Math.max(ddMax,Math.abs(v-dd));if(Float.floatToRawIntBits(v)==Float.floatToRawIntBits(dd))ddExact++;n++;if(Float.floatToRawIntBits(v)==Float.floatToRawIntBits(w))exact++;max=Math.max(max,Math.abs(v-w));}
  int broad=0,broadExact=0,edge=0,edgeExact=0,firstErrors=0;float broadMax=0,edgeMax=0;
  for(int i=0;i<200000;i++){float a=Float.intBitsToFloat(r.nextInt()),b=Float.intBitsToFloat(r.nextInt()),p=r.nextFloat();if(!Float.isFinite(a)||!Float.isFinite(b)||Math.abs(a)>65536||Math.abs(b)>65536)continue;
   float v=actual(p,a,b),w=exactCandidate(p,a,b);broad++;if(Float.floatToRawIntBits(v)==Float.floatToRawIntBits(w))broadExact++;else if(firstErrors++<5)System.err.println("broad mismatch "+a+" "+b+" "+p+" "+v+" "+w);broadMax=Math.max(broadMax,Math.abs(v-w));}
  float[] edges={0f,-0f,Float.MIN_VALUE,-Float.MIN_VALUE,1e-20f,-1e-20f,Math.nextDown(180f),180f,Math.nextUp(180f),-180f,Math.nextDown(360f),360f,Math.nextUp(360f),-360f,-65536f,65536f};
  for(float a:edges)for(float b:edges)for(float p:new float[]{0f,Float.MIN_VALUE,1e-20f,.25f,.5f,Math.nextDown(1f),1f}){float v=actual(p,a,b),w=exactCandidate(p,a,b);edge++;if(Float.floatToRawIntBits(v)==Float.floatToRawIntBits(w))edgeExact++;edgeMax=Math.max(edgeMax,Math.abs(v-w));}
  float[] admittedEdges={0f,1f/128,-1f/128,180f-1f/128,180f,180f+1f/128,-180f,360f-1f/128,360f,360f+1f/128,-360f,-65536f,65536f,45.125f,-45.125f};
  int qual=0,qualExact=0;float qualMax=0;
  for(float a:admittedEdges)for(float b:admittedEdges)for(float p:new float[]{0f,1f/16777216,.25f,.5f,Math.nextDown(1f),1f}){float v=actual(p,a,b),w=quantizedCandidate(p,a,b);qual++;if(Float.floatToRawIntBits(v)==Float.floatToRawIntBits(w))qualExact++;qualMax=Math.max(qualMax,Math.abs(v-w));}
  System.out.println("{\"scope\":\"actual original AngleHelper.angleLerp source bytecode against f32 shader candidate, synthetic inputs\",\"controls\":"+n+",\"exact\":"+exact+",\"maximumAbsoluteDegrees\":"+max+",\"ddExact\":"+ddExact+",\"ddMax\":"+ddMax+",\"broadControls\":"+broad+",\"broadExact\":"+broadExact+",\"broadMax\":"+broadMax+",\"edgeControls\":"+edge+",\"edgeExact\":"+edgeExact+",\"edgeMax\":"+edgeMax+",\"quantizedIntegerExact\":"+integerExact+",\"quantizedEdgeControls\":"+qual+",\"quantizedEdgeExact\":"+qualExact+",\"quantizedEdgeMax\":"+qualMax+"}");
 }
 public static void main(String[] args){mainCheck();}
}
