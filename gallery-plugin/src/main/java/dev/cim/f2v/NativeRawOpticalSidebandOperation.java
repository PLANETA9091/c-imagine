package dev.cim.f2v;

import java.security.*;
import java.util.*;

/** Values-only original source optical field lowering. Mode 4/8 maps retain
 * original geometry, CT/crop context and native IDs. This adds only raw source
 * state, sky/block light, optical predicates and directional shade, never an
 * emitted vertex color, chosen model, light result, or source RGB palette.
 * Caller must authenticate source snapshot and bind the sideband at initial
 * source program admission; stale/unknown/oversized contexts fail closed. */
public final class NativeRawOpticalSidebandOperation {
 public static final int START=14500, END=15600, MAX_DICTIONARY=75;
 private static final long MAGIC=0x43494c54L,U32=0xffffffffL;
 public record Fact(int nativeStatePlusOne,int sky,int block,int shadeBrightnessBits,int lightBlock,int lightEmission,int flags){
  public Fact{
   float shade=Float.intBitsToFloat(shadeBrightnessBits);
   if(nativeStatePlusOne<1||nativeStatePlusOne>0x1ffff||sky<0||sky>15||block<0||block>15||lightBlock<0||lightBlock>15||lightEmission<0||lightEmission>15||flags<0||flags>255||!Float.isFinite(shade)||shade<0||shade>1)throw new IllegalArgumentException("Unqualified original source optical cell");
  }
  long stateLight(){return nativeStatePlusOne|(sky<<17)|(block<<21);}
  long properties(){return lightBlock|(lightEmission<<4)|(flags<<8);}
  long shade(){return Integer.toUnsignedLong(shadeBrightnessBits);}
 }
 public record Tick(UUID lifetime,String registrySHA256,long revision,long nativeTick,String actualContextSHA256,Map<NativeRawNeighborOperation.Position,Fact> facts,List<Integer> directionShadeBits){
  public Tick{
   Objects.requireNonNull(lifetime);Objects.requireNonNull(registrySHA256);Objects.requireNonNull(actualContextSHA256);
   if(!registrySHA256.matches("[0-9a-f]{64}")||!actualContextSHA256.matches("[0-9a-f]{64}")||revision<0||nativeTick<0||nativeTick>U32)throw new IllegalArgumentException("Original source optical tick identity");
   facts=Map.copyOf(facts);directionShadeBits=List.copyOf(directionShadeBits);
   if(directionShadeBits.size()!=7)throw new IllegalArgumentException("Missing source dimension directional shade");
   for(int bits:directionShadeBits){float shade=Float.intBitsToFloat(bits);if(!Float.isFinite(shade)||shade<0||shade>1)throw new IllegalArgumentException("Unqualified source dimension shade");}
  }
 }
 private NativeRawOpticalSidebandOperation(){}
 private static String sha(byte[] b){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}catch(NoSuchAlgorithmException e){throw new AssertionError(e);}}
 private static int[] inverse(byte[] p){int[] inv=new int[256];Arrays.fill(inv,-1);for(int i=0;i<p.length;i++)inv[p[i]&255]=i;return inv;}
 private static long word(byte[] raw,int[] inv,int at,int len){if(at<0||at+len>15800)throw new IllegalArgumentException("Source optical extent");long v=0;for(int i=0;i<len;i++){int d=inv[raw[at+i]&255];if(d<0)throw new IllegalArgumentException("Source optical raw symbol");v=v*192+d;}if(v>U32)throw new IllegalArgumentException("Source optical word overflow");return v;}
 private static void put(byte[] raw,int at,long v,int n,byte[] pal){for(int i=n-1;i>=0;i--){raw[at+i]=pal[(int)(v%192)];v/=192;}if(v!=0)throw new IllegalArgumentException("Source optical word overflow");}
 private static int payloadEnd(int count){return START+15+count*12+125+35;}
 private static void requireRange(int[] ranges){for(int i=0;i<ranges.length;i+=2)if(ranges[i]<=START&&ranges[i+1]>=END)return;throw new IllegalArgumentException("Source optical mutable range missing");}
 private static void sameTick(NativeRawNeighborOperation.SourceTick state,Tick optics,byte[] receipt){
  if(!state.lifetime().equals(optics.lifetime)||!state.registrySHA256().equals(optics.registrySHA256)||state.revision()!=optics.revision||state.nativeTick()!=optics.nativeTick||!state.actualContextSHA256().equals(optics.actualContextSHA256)||!sha(receipt).equals(optics.actualContextSHA256))throw new IllegalArgumentException("Mixed source state/raw optical tick");
 }
 /** Pure logical writer, preserving the original native model flags and bank.
  * The returned rank-native page is not committed until full source cohort
  * authentication and publication. */
 private static void encode(byte[] raw,byte[] pal,int[] inv,Tick optics,NativeRawNeighborOperation.SourceTick state){
  int mode=(int)word(raw,inv,15605,5);if(mode!=4&&mode!=8||word(raw,inv,15600,5)!=0x4349474bL||word(raw,inv,15765,5)!=mode)throw new IllegalArgumentException("Not a source CT/crop terrain program");
  int x=(int)word(raw,inv,15655,5),y=(int)word(raw,inv,15660,5),z=(int)word(raw,inv,15665,5);
  long header=word(raw,inv,START,5),flags=word(raw,inv,START+5,5);int oldCount=(int)word(raw,inv,START+10,5);
  if(header!=MAGIC||flags>=8||oldCount<2||oldCount>MAX_DICTIONARY)throw new IllegalArgumentException("Source optical program is not initially admitted");
  for(int i=payloadEnd(oldCount);i<END;i++)if(raw[i]!=pal[0])throw new IllegalArgumentException("Original optical extent overlaps source program");
  List<Fact> cells=new ArrayList<>(125);LinkedHashMap<Fact,Integer> dictionary=new LinkedHashMap<>();
  for(int yy=-2;yy<=2;yy++)for(int zz=-2;zz<=2;zz++)for(int xx=-2;xx<=2;xx++){
   var pos=new NativeRawNeighborOperation.Position(x+xx,y+yy,z+zz);
   Fact q=optics.facts.get(pos);var s=state.facts().get(pos);
   if(q==null||s==null||s.nativeStatePlusOne()!=q.nativeStatePlusOne)throw new IllegalArgumentException("Missing/mixed source raw state/optics, requires source rebind");
   cells.add(q);dictionary.putIfAbsent(q,dictionary.size()+1);
  }
  int count=dictionary.size()+1;if(count>MAX_DICTIONARY||payloadEnd(count)>END)throw new IllegalArgumentException("Source raw optical dictionary capacity");
  // Only sideband payload is touched. Header and immutable nearest resource
  // remain original; clear previous payload tail if dictionary shrinks.
  Arrays.fill(raw,START+10,END,pal[0]);put(raw,START+10,count,5,pal);
  int at=START+15+12;
  for(Fact q:dictionary.keySet()){put(raw,at,q.stateLight(),4,pal);put(raw,at+4,q.properties(),3,pal);put(raw,at+7,q.shade(),5,pal);at+=12;}
  for(Fact q:cells)raw[at++]=pal[dictionary.get(q)];
  for(int bits:optics.directionShadeBits){put(raw,at,Integer.toUnsignedLong(bits),5,pal);at+=5;}
  if(at!=payloadEnd(count))throw new AssertionError("Original optical payload extent");
 }
 /** Atomically lower matching source state/material + optical fields to the
  * existing admitted source map. Client calculates resulting AO and UV2. */
 public static NativeAuthenticatedRawOperationCohort.Frame lower(NativeAuthenticatedRawOperationCohort.Frame prior,NativeRawNeighborOperation.SourceTick state,Tick optics,byte[] nativeContextReceipt,NativeGikRankPaletteTransport.Generation generation){
  sameTick(state,optics,nativeContextReceipt);requireRange(prior.mutableRanges());
  var base=NativeRawNeighborOperation.lower(prior,state,nativeContextReceipt,generation);
  byte[] raw=base.snapshot(),palette=generation.rankPalette();
  encode(raw,palette,inverse(palette),optics,state);
  var e=base.expected();
  return NativeAuthenticatedRawOperationCohort.admit(new NativeAuthenticatedRawOperationCohort.Expected(e.scope(),e.key(),e.sourceRevision(),sha(raw),e.immutableSHA256(),e.compilerReceiptSHA256(),e.mutableRanges()),raw,nativeContextReceipt,generation);
 }
}
