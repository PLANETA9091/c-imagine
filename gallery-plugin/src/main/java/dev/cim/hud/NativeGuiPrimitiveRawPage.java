package dev.cim.hud;
import java.security.*;
import java.util.*;
/** Optional CIGP raw source pointer/program session marker. No geometry,
 * final pixels, or selected native hover output. The private source adapter
 * must activate the exact session post effect before attaching the verified
 * opaque carrier and detach before removing its owned effect. */
public final class NativeGuiPrimitiveRawPage {
 public static final int PAGE_BYTES=16384,MUTABLE_END=60;
 private static final long U32=0xffffffffL,MAGIC=0x43494750L;
 public record Program(NativeGuiInputLayout.Scope scope,int generation,int logicalWidth,int logicalHeight,int framebufferWidth,int framebufferHeight,String packSHA1,String rankSHA256,String immutableTailSHA256,String initialTemplateSHA256){
  public Program{Objects.requireNonNull(scope);if(generation<=0||generation>0xffffff||logicalWidth<=0||logicalHeight<=0||framebufferWidth<300||framebufferHeight<240||!packSHA1.matches("[0-9a-f]{40}"))throw new IllegalArgumentException("Unqualified original GUI program");for(String s:List.of(rankSHA256,immutableTailSHA256,initialTemplateSHA256))if(!s.matches("[0-9a-f]{64}"))throw new IllegalArgumentException("Exact source rank/native template digest");}
 }
 public record State(NativeGuiInputLayout.Scope scope,long sequence,int pointerLogicalX,int pointerLogicalY,boolean active){
  public State{Objects.requireNonNull(scope);if(sequence<=0||sequence>U32)throw new IllegalArgumentException("Exact monotonic source GUI sequence");}
 }
 private NativeGuiPrimitiveRawPage(){}
 private static String sha(byte[] b){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}catch(NoSuchAlgorithmException e){throw new AssertionError(e);}}
 private static void put(byte[] raw,int at,long v,byte[] palette){for(int i=4;i>=0;i--){raw[at+i]=palette[(int)(v%192)];v/=192;}if(v!=0)throw new IllegalArgumentException("Original source raw uint32");}
 private static long fnv(long[] words){long h=0x811c9dc5L;for(long x:words)h=((h^x)*0x01000193L)&U32;return h;}
 /** Start from exact compiler-approved immutable rank-native template. The
  * caller publishes mutable [0,60) to the same native map; source sequence
  * belongs to existing authenticated private provider lifecycle. */
 public static byte[] encode(Program program,State source,byte[] template,byte[] rankPalette){
  if(!program.scope.equals(source.scope)||source.pointerLogicalX<0||source.pointerLogicalX>=program.logicalWidth||source.pointerLogicalY<0||source.pointerLogicalY>=program.logicalHeight||template.length!=PAGE_BYTES||rankPalette.length!=192||!sha(rankPalette).equals(program.rankSHA256)||!sha(template).equals(program.initialTemplateSHA256)||!sha(Arrays.copyOfRange(template,15800,16120)).equals(program.immutableTailSHA256))throw new IllegalArgumentException("Foreign or stale original GUI raw source marker authority");
  BitSet colors=new BitSet(256);for(byte b:rankPalette){if(colors.get(b&255))throw new IllegalArgumentException("Duplicate exact native rank palette");colors.set(b&255);}
  long[] w={MAGIC,1,program.generation,source.sequence,program.logicalWidth,program.logicalHeight,program.framebufferWidth,program.framebufferHeight,source.pointerLogicalX,source.pointerLogicalY,source.active?1:0};
  byte[] out=template.clone();for(int i=0;i<w.length;i++)put(out,5*i,w[i],rankPalette);put(out,55,fnv(w),rankPalette);return out;
 }
}
