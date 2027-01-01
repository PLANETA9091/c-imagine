package dev.cim.f2v;
import java.security.*;
import java.util.*;

/** Values-only source event lowering for the existing CFC raw neighbor
 * language (direct and crop programs). A committed source tick carries raw
 * native block state/material facts; the client chooses actual faces, CT tile
 * and crop geometry. No per-block lookup or server-computed visual output. */
public final class NativeRawNeighborOperation {
 private static final long U32=0xffffffffL;
 public record Position(int x,int y,int z){}
 public record Fact(int nativeStatePlusOne,Integer rawMaterialPlusOne){public Fact{if(nativeStatePlusOne<=0||rawMaterialPlusOne!=null&&rawMaterialPlusOne<=0)throw new IllegalArgumentException("Unknown original raw state/material");}}
 public record SourceTick(UUID lifetime,String registrySHA256,long revision,long nativeTick,String actualContextSHA256,Map<Position,Fact> facts){
  public SourceTick{Objects.requireNonNull(lifetime);if(!registrySHA256.matches("[0-9a-f]{64}")||!actualContextSHA256.matches("[0-9a-f]{64}")||revision<0||nativeTick<0||nativeTick>U32)throw new IllegalArgumentException("Original source tick identity");facts=Map.copyOf(facts);}
 }
 private NativeRawNeighborOperation(){}
 public static NativeAuthenticatedRawOperationCohort.Frame lower(NativeAuthenticatedRawOperationCohort.Frame prior,SourceTick tick,byte[] nativeContextReceipt,NativeGikRankPaletteTransport.Generation g){
  var old=prior.expected();var scope=old.scope();if(!tick.lifetime.equals(scope.sourceLifetime())||!tick.registrySHA256.equals(scope.registrySHA256())||tick.revision<=old.sourceRevision()||!sha(nativeContextReceipt).equals(tick.actualContextSHA256))throw new IllegalArgumentException("Foreign or stale original source context tick");
  byte[] palette=g.rankPalette(),raw=prior.snapshot();int[] inv=new int[256];Arrays.fill(inv,-1);for(int i=0;i<192;i++)inv[palette[i]&255]=i;
  long[] foot=words(raw,inv,15600,40);int mode=(int)foot[1],begin=(int)foot[38];if(foot[0]!=0x4349474bL||foot[39]!=fnv(foot,39)||mode!=4&&mode!=8||foot[33]!=mode)throw new IllegalArgumentException("Not an admitted native raw neighbor program");
  int x=(int)foot[11],y=(int)foot[12],z=(int)foot[13];long[] h=words(raw,inv,begin,20);if(h[19]!=fnv(h,19)||h[0]!=(mode==4?0x43475434L:0x43525034L)||h[1]!=(mode==4?3:1))throw new IllegalArgumentException("Original native neighbor operation header");
  int fact=(int)h[mode==4?11:10],halo=(int)h[mode==4?13:12],gen=mode==4?16:15,rev=gen+1;long[] f=words(raw,inv,fact,8);int n=(int)f[2],m=(int)f[3],mat=fact+(int)f[5];if(f[0]!=0x434643L||f[1]!=1||n<1||n>=191||m<0||m>125||f[5]!=40+12*n||f[6]!=f[5]+4*m||f[4]!=0||f[7]!=f[6]||halo!=fact+f[7]||halo+125>15600)throw new IllegalArgumentException("Unsupported original raw CFC layout");
  Map<Integer,Integer> index=new HashMap<>();for(int i=0;i<n;i++){int state=(int)(word(raw,inv,fact+40+12*i,5)&131071);if(state<=0||index.put(state,i)!=null)throw new IllegalArgumentException("Original source native state palette");}
  Map<Position,Integer> material=new HashMap<>();for(int i=0;i<m;i++){long v=word(raw,inv,mat+4*i,4),key=v/192;Position p=new Position(x+(int)(key>>12&63)-34,y+(int)(key>>6&63)-34,z+(int)(key&63)-34);if(material.put(p,i)!=null)throw new IllegalArgumentException("Duplicate source material lease");}
  boolean changed=false;int at=0;for(int yy=-2;yy<=2;yy++)for(int zz=-2;zz<=2;zz++)for(int xx=-2;xx<=2;xx++){
   Position p=new Position(x+xx,y+yy,z+zz);Fact q=tick.facts.get(p);if(q==null||!index.containsKey(q.nativeStatePlusOne))throw new IllegalArgumentException("Unknown source raw halo requires immutable program rebind");byte next=palette[index.get(q.nativeStatePlusOne)];changed|=raw[halo+at]!=next;raw[halo+at++]=next;
   Integer slot=material.get(p);if(slot==null){if(q.rawMaterialPlusOne!=null)throw new IllegalArgumentException("New source material lease requires immutable program rebind");continue;}
   int mi=q.rawMaterialPlusOne==null?191:index.getOrDefault(q.rawMaterialPlusOne,-1);if(mi<0||mode==4&&mi==191)throw new IllegalArgumentException("Unadmitted source material operand");int addr=mat+4*slot;long v=word(raw,inv,addr,4),newWord=v/192*192+mi;if(v!=newWord){put(raw,addr,newWord,4,palette);changed=true;}
  }
  if(changed){long digest=Long.parseUnsignedLong(tick.actualContextSHA256.substring(0,8),16);if(tick.nativeTick<=foot[6])throw new IllegalArgumentException("Original raw context native tick not advancing");h[gen]=digest;h[rev]=tick.nativeTick;h[19]=fnv(h,19);putWords(raw,begin,h,palette);foot[6]=tick.nativeTick;foot[37]=digest;foot[39]=fnv(foot,39);putWords(raw,15600,foot,palette);}
  return NativeAuthenticatedRawOperationCohort.admit(new NativeAuthenticatedRawOperationCohort.Expected(scope,old.key(),tick.revision,sha(raw),old.immutableSHA256(),tick.actualContextSHA256,old.mutableRanges()),raw,nativeContextReceipt,g);
 }
 private static long word(byte[] raw,int[] inv,int at,int len){if(at<0||at+len>15800)throw new IllegalArgumentException("Original source raw extent");long v=0;for(int i=0;i<len;i++){int d=inv[raw[at+i]&255];if(d<0)throw new IllegalArgumentException("Original source raw symbol");v=v*192+d;}if(v>U32)throw new IllegalArgumentException("Original source raw word overflow");return v;}
 private static long[] words(byte[] raw,int[] inv,int at,int n){long[] a=new long[n];for(int i=0;i<n;i++)a[i]=word(raw,inv,at+5*i,5);return a;}
 private static void put(byte[] raw,int at,long v,int n,byte[] pal){for(int i=n-1;i>=0;i--){raw[at+i]=pal[(int)(v%192)];v/=192;}if(v!=0)throw new IllegalArgumentException("Original source raw word overflow");}
 private static void putWords(byte[] raw,int at,long[] a,byte[] pal){for(int i=0;i<a.length;i++)put(raw,at+5*i,a[i],5,pal);}
 private static long fnv(long[] a,int n){long h=0x811c9dc5L;for(int i=0;i<n;i++)h=((h^a[i])*0x01000193L)&U32;return h;}
 private static String sha(byte[] b){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}catch(NoSuchAlgorithmException e){throw new AssertionError(e);}}
}
