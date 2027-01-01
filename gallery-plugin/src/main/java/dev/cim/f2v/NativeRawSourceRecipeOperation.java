package dev.cim.f2v;
import java.security.*;
import java.util.*;

/** Optional original source-era LightTexture environment input sideband.
 * Original raw values only; no palette, baked color, solved light, or
 * server renderer. Source compiler/witness authenticates actual same-frame
 * native recipe and independently qualified recipe semantics. The host
 * preserves stable maps and writes raw inputs for the existing client shader. */
public final class NativeRawSourceRecipeOperation {
 private static final long MAGIC=0x43494c4dL,U32=0xffffffffL;
 private static final int BEGIN=NativeRawOpticalSidebandOperation.START,END=NativeRawOpticalSidebandOperation.END;
 public record RecipeTick(UUID lifetime,String registrySHA256,long revision,long sourceEpoch,String actualContextSHA256,long nativeUpdateSerial,
                          List<Integer> rawRecipeWords,String nativeUpdatePaletteRGBAHash,String sourceFramePaletteRGBAHash,String independentRecipePaletteRGBAHash){
  public RecipeTick{
   Objects.requireNonNull(lifetime);rawRecipeWords=List.copyOf(rawRecipeWords);
   for(String s:List.of(registrySHA256,actualContextSHA256,nativeUpdatePaletteRGBAHash,sourceFramePaletteRGBAHash,independentRecipePaletteRGBAHash))if(!s.matches("[0-9a-f]{64}"))throw new IllegalArgumentException("Invalid exact original source authority digest");
   if(revision<0||sourceEpoch<0||sourceEpoch>U32||nativeUpdateSerial<=0||rawRecipeWords.size()!=16||!nativeUpdatePaletteRGBAHash.equals(sourceFramePaletteRGBAHash)||!nativeUpdatePaletteRGBAHash.equals(independentRecipePaletteRGBAHash))throw new IllegalArgumentException("Source-era recipe same-frame authority mismatch");
   for(int i=0;i<16;i++){
    int w=rawRecipeWords.get(i);
    if(i==1){if(w<0)throw new IllegalArgumentException("Original source flash ticks");}
    else if(i==3||i==8||i==11||i==14||i==15){if(w!=0&&w!=1||i==14&&w!=0||i==15&&w!=1)throw new IllegalArgumentException("Unsupported native source recipe boolean/precision/hook");}
    else {float v=Float.intBitsToFloat(w);if(!Float.isFinite(v)||(i==4?(v<=-1.5f||v>=1.5f):(v<0f||v>1f)))throw new IllegalArgumentException("Unqualified original source raw recipe scalar");}
   }
  }
 }
 private NativeRawSourceRecipeOperation(){}
 private static String sha(byte[] b){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}catch(NoSuchAlgorithmException e){throw new AssertionError(e);}}
 private static int[] inverse(byte[] p){int[] inv=new int[256];Arrays.fill(inv,-1);for(int i=0;i<p.length;i++)inv[p[i]&255]=i;return inv;}
 private static long word(byte[] raw,int[] inv,int at,int len){if(at<BEGIN||at+len>END)throw new IllegalArgumentException("Source recipe extent");long v=0;for(int i=0;i<len;i++){int d=inv[raw[at+i]&255];if(d<0)throw new IllegalArgumentException("Source recipe raw symbol");v=v*192+d;}if(v>U32)throw new IllegalArgumentException("Source recipe word overflow");return v;}
 private static void put(byte[] raw,int at,long v,byte[] pal){for(int i=4;i>=0;i--){raw[at+i]=pal[(int)(v%192)];v/=192;}if(v!=0)throw new IllegalArgumentException("Source recipe word overflow");}
 private static int at(byte[] raw,int[] inv){
  if(word(raw,inv,BEGIN,5)!=0x43494c54L)throw new IllegalArgumentException("Original source optical sideband absent");
  int dc=(int)word(raw,inv,BEGIN+10,5);if(dc<2||dc>NativeRawOpticalSidebandOperation.MAX_DICTIONARY)throw new IllegalArgumentException("Source optical dictionary capacity");
  return BEGIN+15+dc*12+125+35;
 }
 private static NativeAuthenticatedRawOperationCohort.Frame admitWith(NativeAuthenticatedRawOperationCohort.Expected e,byte[] raw,byte[] receipt,NativeGikRankPaletteTransport.Generation g){
  return NativeAuthenticatedRawOperationCohort.admit(new NativeAuthenticatedRawOperationCohort.Expected(e.scope(),e.key(),e.sourceRevision(),sha(raw),e.immutableSHA256(),e.compilerReceiptSHA256(),e.mutableRanges()),raw,receipt,g);
 }
 /** Caller supplies the previous admitted compiler receipt and new exact
  * native source context receipt. A recipe can explicitly disappear (null)
  * if source hook/epoch is unavailable: client then uses target fallback.
  * A foreign/stale/uncertified recipe must never be treated as source-era. */
 public static NativeAuthenticatedRawOperationCohort.Frame lower(NativeAuthenticatedRawOperationCohort.Frame prior,NativeRawNeighborOperation.SourceTick state,NativeRawOpticalSidebandOperation.Tick optics,RecipeTick recipe,byte[] previousCompilerReceipt,byte[] exactSourceReceipt,NativeGikRankPaletteTransport.Generation g){
  if(recipe!=null&&(!recipe.lifetime.equals(state.lifetime())||!recipe.registrySHA256.equals(state.registrySHA256())||recipe.revision!=state.revision()||recipe.sourceEpoch!=state.nativeTick()||!recipe.actualContextSHA256.equals(state.actualContextSHA256())||!recipe.actualContextSHA256.equals(sha(exactSourceReceipt))))throw new IllegalArgumentException("Foreign, stale or mixed actual source LightTexture recipe");
  byte[] raw=prior.snapshot(),pal=g.rankPalette();int[] inv=inverse(pal);int start=at(raw,inv);long magic=word(raw,inv,start,5);
  if(magic!=0&&magic!=MAGIC)throw new IllegalArgumentException("Unknown source recipe program marker");
  int end=magic==MAGIC?start+85:start;if(end>END)throw new IllegalArgumentException("Source recipe exceeds optical extent");
  for(int i=end;i<END;i++)if(raw[i]!=pal[0])throw new IllegalArgumentException("Original source recipe extent overlaps source program");
  // Strip previous authenticated raw recipe before ordinary optical lowerer.
  // This is a private ephemeral frame only; source scope, prior revision,
  // immutable source bank and exact previous receipt remain unchanged.
  Arrays.fill(raw,start,END,pal[0]);var bare=admitWith(prior.expected(),raw,previousCompilerReceipt,g);
  var lowered=NativeRawOpticalSidebandOperation.lower(bare,state,optics,exactSourceReceipt,g);
  if(recipe==null)return lowered;
  raw=lowered.snapshot();start=at(raw,inv);if(start+85>END)throw new IllegalArgumentException("Source optical/recipe shared page capacity");
  put(raw,start,MAGIC,pal);for(int i=0;i<16;i++)put(raw,start+5+5*i,Integer.toUnsignedLong(recipe.rawRecipeWords.get(i)),pal);
  return admitWith(lowered.expected(),raw,exactSourceReceipt,g);
 }
}
