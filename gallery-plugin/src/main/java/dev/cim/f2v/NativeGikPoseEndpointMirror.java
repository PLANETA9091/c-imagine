package dev.cim.f2v;
import java.math.BigDecimal;
import java.security.*;
import java.util.*;

/** The original raw binary64 source pose remains the authority. Compact GPU
 * input transport only splits exact positions into integer+correctly-rounded
 * fraction and rounds original endpoint components to GPU float words. Never
 * computes a source interpolated position, rotation, affine or model geometry.
 * Captured source phase only; dormant until a separately qualified native draw. */
public final class NativeGikPoseEndpointMirror{
 private static final long U32=0xffffffffL;
 public static final class Dormant{
  private final String candidatePackSha1,originalSourceSha256,mirrorSha256;private final byte[] nativeMap;
  private Dormant(String pack,String source,String mirror,byte[] nativeMap){candidatePackSha1=pack;originalSourceSha256=source;mirrorSha256=mirror;this.nativeMap=nativeMap.clone();}
  public String candidatePackSha1(){return candidatePackSha1;}public String originalSourceSha256(){return originalSourceSha256;}public String mirrorSha256(){return mirrorSha256;}
  public byte[] nativeMap(){return nativeMap.clone();}public int[] mutableRanges(){return new int[0];}public boolean liveAdaptiveClockAdmitted(){return false;}
 }
 private NativeGikPoseEndpointMirror(){}
 public static Dormant derive(NativeGikRawPoseAdmission.Frame admitted,byte[] palette,String exactCandidatePack,String exactCompilerMirrorSha){
  Objects.requireNonNull(admitted);if(admitted.liveAdaptiveClockAdmitted()||!exactCandidatePack.matches("[0-9a-f]{40}")||!exactCompilerMirrorSha.matches("[0-9a-f]{64}")||palette.length!=192)throw new IllegalArgumentException("Exact original pose mirror source provenance");
  byte[] raw=admitted.nativeMap();String original=admitted.expected().sourceGkpPageSha256();if(!sha(raw).equals(original))throw new IllegalArgumentException("Original pose receipt changed");
  int[] inverse=new int[256];Arrays.fill(inverse,-1);for(int i=0;i<192;i++){if(inverse[palette[i]&255]!=-1)throw new IllegalArgumentException("Original pose palette not unique");inverse[palette[i]&255]=i;}
  int at=admitted.expected().gkpOffset();long[] f=words(raw,inverse,15600,40),h=words(raw,inverse,(int)f[38],16),w=words(raw,inverse,at,77);
  if(f[1]!=2||f[33]!=2||h[14]!=15||h[13]!=at+385||w[0]!=0x43494750L||w[1]!=1||w[76]!=fnv(w,76))throw new IllegalArgumentException("Original raw binary64 contract not admitted");
  long[] q=Arrays.copyOf(w,57);q[1]=2;
  int[] plot={(int)w[18],(int)w[19],(int)w[20]};
  for(int endpoint=0;endpoint<2;endpoint++){
   double[] value=new double[13];for(int i=0;i<13;i++){int j=24+26*endpoint+2*i;value[i]=Double.longBitsToDouble(w[j]|w[j+1]<<32);}
   int base=24+16*endpoint;
   for(int i=0;i<3;i++){var a=split(value[i]);q[base+i]=Integer.toUnsignedLong(a.anchor);q[base+3+i]=bits(a.fraction);}
   for(int i=0;i<4;i++){float v=(float)value[3+i];if(!Float.isFinite(v))throw new IllegalArgumentException("Original source rotation input range");q[base+6+i]=bits(v);}
   for(int i=0;i<3;i++){float scale=(float)value[7+i];if(scale!=1f)throw new IllegalArgumentException("Unqualified original source scale");q[base+10+i]=bits(scale);}
   for(int i=0;i<3;i++){var p=split(value[10+i]);long d=(long)p.anchor-plot[i];if(d<Integer.MIN_VALUE||d>Integer.MAX_VALUE)throw new IllegalArgumentException("Original source pivot range");q[base+13+i]=bits((float)d+p.fraction);}
  }
  q[56]=fnv(q,56);Arrays.fill(raw,at,at+385,palette[0]);put(raw,at,q,palette);h[13]=at+285;h[15]=fnv(h,15);put(raw,(int)f[38],h,palette);
  f[33]=0;f[39]=fnv(f,39);put(raw,15600,f,palette);
  if(!sha(raw).equals(exactCompilerMirrorSha))throw new IllegalArgumentException("Original independently compiled GPU endpoint mirror differs");
  return new Dormant(exactCandidatePack,original,exactCompilerMirrorSha,raw);
 }
 private record Split(int anchor,float fraction){}
 private static Split split(double d){
  if(!Double.isFinite(d)||Math.abs(d)>=30000001d)throw new IllegalArgumentException("Original source coordinate domain");
  int anchor=(int)Math.floor(d);float fraction=d==0?0f:new BigDecimal(d).subtract(BigDecimal.valueOf(anchor)).floatValue();return new Split(anchor,fraction);
 }
 private static long bits(float f){return Integer.toUnsignedLong(Float.floatToRawIntBits(f));}
 private static long[] words(byte[] raw,int[] inverse,int at,int n){if(at<0||at+5L*n>raw.length)throw new IllegalArgumentException("Original endpoint word range");long[] a=new long[n];for(int i=0;i<n;i++){for(int k=0;k<5;k++){int b=inverse[raw[at+i*5+k]&255];if(b<0)throw new IllegalArgumentException("Original endpoint symbol");a[i]=a[i]*192+b;}if(a[i]>U32)throw new IllegalArgumentException("Original endpoint word overflow");}return a;}
 private static void put(byte[] raw,int at,long[] a,byte[] p){for(int i=0;i<a.length;i++){long v=a[i];for(int j=4;j>=0;j--){raw[at+5*i+j]=p[(int)(v%192)];v/=192;}}}
 private static long fnv(long[] a,int n){long h=0x811c9dc5L;for(int i=0;i<n;i++)h=((h^a[i])*0x1000193L)&U32;return h;}
 private static String sha(byte[] b){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}catch(NoSuchAlgorithmException e){throw new AssertionError(e);}}
}
