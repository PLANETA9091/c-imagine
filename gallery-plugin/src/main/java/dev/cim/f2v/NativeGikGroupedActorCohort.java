package dev.cim.f2v;

import com.google.gson.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;

/** Authentic original grouped forest mode5, one native map for all observed
 * physical carrier anchors. Source-only private diagnostic admission: neither
 * arbitrary new anchors nor live source-clock authority are inferred. */
public final class NativeGikGroupedActorCohort {
 private static final long U32=0xffffffffL;
 private static final int MAP=16384,CIGA=10000,CARRIER=15000,FOOT=15600;
 public record Anchor(int x,int y,int z){public String face(){return "SOUTH";}}
 public record Expected(String key,String packSha1,UUID targetWorld,UUID targetViewer,UUID sourceActor,int sourceFrame,
     String strictSourceProofSHA256,String actualNativeContextSHA256,String actualFixtureManifestSHA256){
  public Expected{Objects.requireNonNull(targetWorld);Objects.requireNonNull(targetViewer);Objects.requireNonNull(sourceActor);
   need(key!=null&&!key.isBlank()&&packSha1!=null&&packSha1.matches("[0-9a-f]{40}")&&sourceFrame>=0,"exact original grouped identity");
   digest(strictSourceProofSHA256);digest(actualNativeContextSHA256);digest(actualFixtureManifestSHA256);}
 }
 public static final class Frame{
  private final Expected expected;private final byte[] raw;private final int[] mutable;private final List<Anchor> anchors;
  private final String rawSha,geometrySha,staticBankSha,modelSha;private final UUID sourceLifetime;private final long epoch;
  private Frame(Expected e,byte[] raw,int[] mutable,List<Anchor> anchors,String rawSha,String geometrySha,String staticBankSha,String modelSha,UUID sourceLifetime,long epoch){
   expected=e;this.raw=raw.clone();this.mutable=mutable.clone();this.anchors=List.copyOf(anchors);this.rawSha=rawSha;this.geometrySha=geometrySha;this.staticBankSha=staticBankSha;this.modelSha=modelSha;this.sourceLifetime=sourceLifetime;this.epoch=epoch;
  }
  public Expected expected(){return expected;}public byte[] snapshot(){return raw.clone();}public String originalMapSHA256(){return rawSha;}
  public int[] mutableRanges(){return mutable.clone();}public List<Anchor> anchors(){return anchors;}public boolean liveAdaptiveClockAdmitted(){return false;}
 }
 /** strictProof is produced by the independent original grouped-source
  * verifier; its exact trusted digest is not a caller-computed page digest.
  * Bind the canonical ABI1 original bytes before any rank transport. */
 public static Frame admit(byte[] raw,byte[] palette,byte[] strictProof,Expected e){
  need(raw.length==MAP&&palette.length==192&&hash(strictProof).equals(e.strictSourceProofSHA256),"original grouped source proof digest");
  JsonObject proof=JsonParser.parseString(new String(strictProof,StandardCharsets.UTF_8)).getAsJsonObject();
  need(text(proof,"schema").equals("cim.gik.original.grouped.source.admission.v1")&&text(proof,"sourceNativeContextReceiptSHA256").equals(e.actualNativeContextSHA256)&&text(proof,"sourceFixtureManifestSHA256").equals(e.actualFixtureManifestSHA256),"original grouped exact carrier/source fixture authority");
  JsonObject row=null;for(JsonElement value:proof.getAsJsonArray("rows")){JsonObject r=value.getAsJsonObject();if(text(r,"sourceOriginalActorUUID").equals(e.sourceActor.toString())&&r.get("sourceFrame").getAsInt()==e.sourceFrame){need(row==null,"ambiguous original grouped source row");row=r;}}
  need(row!=null,"original grouped source actor/frame not witnessed");String rawSha=text(row,"sourceOriginalGroupedMapSHA256"),geometrySha=text(row,"actualOriginalGeometryDirectorySHA256"),staticBankSha=text(row,"sourceOriginalStaticBankSHA256"),modelSha=text(row,"sourceModelSHA256");
  for(String d:List.of(rawSha,geometrySha,staticBankSha,modelSha))digest(d);need(hash(raw).equals(rawSha),"exact original grouped map receipt");
  int[] inv=new int[256];Arrays.fill(inv,-1);for(int i=0;i<192;i++){int b=palette[i]&255;need(inv[b]<0,"duplicate source palette");inv[b]=i;}for(byte b:raw)need(inv[b&255]>=0,"original grouped symbol outside palette");
  long[] h=words(raw,inv,0,34),q=words(raw,inv,CIGA,32),f=words(raw,inv,FOOT,40);
  need(h[0]==0x43494a31L&&h[1]==1&&h[33]==fnv(h,33)&&f[0]==0x4349474bL&&f[1]==5&&f[33]==5&&f[34]==1&&f[38]==CIGA&&f[39]==fnv(f,39)&&f[2]==h[23]&&f[3]==h[26]&&f[4]==h[24]&&f[5]==h[25],"original grouped immutable geometry/footer");
  for(int j=11;j<29;j++)need(f[j]==0,"server solved grouped transform forbidden");
  need(q[0]==0x43494741L&&q[1]==1&&q[2]==U32&&q[3]>=1&&q[3]<=8&&q[31]==fnv(q,31)&&q[4]==CIGA+160&&q[5]==q[4]+q[3]*45&&q[6]>=1&&q[6]<=128&&q[8]<q[6]&&q[9]==q[5]+20*q[6]&&q[10]>=1&&q[10]<=128&&q[12]==q[9]+20*q[10]&&q[13]==q[12]+405&&q[14]==q[13]+75&&q[15]==q[14]+110&&q[15]<=CARRIER&&q[24]==f[36]&&q[26]==f[6]&&q[27]==f[4]&&q[28]!=0&&q[29]!=0&&q[30]==f[37]&&uuid(q,20).equals(e.sourceActor)&&uuid(q,16).equals(uuid(f,7)),"original grouped raw program/actor identity");
  need(f[6]>0&&f[29]==0&&f[30]==Integer.toUnsignedLong(Float.floatToRawIntBits(.1f))&&f[31]==1&&f[32]==2,"original grouped source material contract");
  int parts=(int)q[3],dirAt=(int)h[22];need(dirAt>=170&&dirAt+45+75*parts<=CIGA,"original grouped directory extent");
  long[] dir=words(raw,inv,dirAt,9);int geometryEnd=dirAt+45+75*parts;
  need(dir[0]==0x43494744L&&dir[1]==1&&dir[2]==parts&&dir[3]==h[11]&&dir[4]==h[12]&&dir[5]==f[4]&&dir[6]==f[3]&&dir[7]==geometryEnd&&hash(Arrays.copyOfRange(raw,0,geometryEnd)).equals(geometrySha),"original grouped independently observed geometry directory");
  long[] dirHashWords=new long[8+15*parts];System.arraycopy(dir,0,dirHashWords,0,8);long[] directory=words(raw,inv,dirAt+45,15*parts);System.arraycopy(directory,0,dirHashWords,8,directory.length);need(dir[8]==fnv(dirHashWords,dirHashWords.length),"original grouped directory checksum");
  int node=0,ord=0;for(int i=0;i<parts;i++){int p=15*i;long[] d=Arrays.copyOfRange(directory,p,p+15);need(d[0]==i&&d[1]==node&&d[2]>0&&d[2]<=h[11]-node&&d[3]<h[3]&&d[4]>0&&d[4]<=h[3]-d[3]&&d[5]<h[2]&&d[6]>0&&d[6]<=h[2]-d[5]&&d[7]==ord&&d[8]==d[4]&&d[8]<=h[12]-ord,"original grouped forest part extent");node+=d[2];ord+=d[8];}
  need(node==h[11]&&ord==h[12],"original grouped incomplete forest");
  long[] carrier=words(raw,inv,CARRIER,10),cells=words(raw,inv,CARRIER+50,parts*3),carrierHashWords=new long[10+parts*3];
  need(carrier[0]==0x43494750L&&carrier[1]==1&&carrier[2]==parts&&carrier[3]==f[4]&&carrier[4]==f[36]&&carrier[9]==CARRIER+55+15*parts,"original grouped carrier table");for(int i=0;i<4;i++)need(carrier[5+i]==q[20+i],"original carrier UUID scope");
  System.arraycopy(carrier,0,carrierHashWords,0,10);System.arraycopy(cells,0,carrierHashWords,10,cells.length);need(words(raw,inv,(int)carrier[9]-5,1)[0]==fnv(carrierHashWords,carrierHashWords.length),"original grouped carrier checksum");
  JsonArray observed=row.getAsJsonArray("nativeCarrierCells");need(observed.size()==parts,"missing original observed carrier cell");List<Anchor> anchors=new ArrayList<>();
  for(int i=0;i<parts;i++){JsonArray a=observed.get(i).getAsJsonArray();Anchor pos=new Anchor((int)cells[3*i],(int)cells[3*i+1],(int)cells[3*i+2]);need(a.size()==3&&a.get(0).getAsInt()==pos.x&&a.get(1).getAsInt()==pos.y&&a.get(2).getAsInt()==pos.z&&!anchors.contains(pos),"original observed exact carrier cell binding");anchors.add(pos);}
  int[] mutable={CIGA+26*5,CIGA+27*5,CIGA+30*5,CIGA+32*5,(int)q[12],(int)q[15],FOOT+6*5,FOOT+7*5,FOOT+37*5,FOOT+38*5,FOOT+39*5,FOOT+40*5};
  return new Frame(e,raw,mutable,anchors,rawSha,geometrySha,staticBankSha,modelSha,uuid(q,16),f[6]);
 }
 public record Result(int pages,int changedSymbols,int nativeRectangles,int nativePatchBytes){}
 private final String pack;private final Thread owner=Thread.currentThread();private final LinkedHashMap<String,Frame> current=new LinkedHashMap<>();private final Map<String,Long> revisions=new HashMap<>();private boolean pending,uncertain,retired;
 public NativeGikGroupedActorCohort(String pack,List<Frame> initial){need(initial!=null&&!initial.isEmpty()&&initial.size()<=256,"original grouped cohort extent");this.pack=pack;Expected first=initial.getFirst().expected;Set<UUID> actors=new HashSet<>();Set<Anchor> anchors=new HashSet<>();
  for(var f:initial){need(pack.equals(f.expected.packSha1)&&first.targetWorld.equals(f.expected.targetWorld)&&first.targetViewer.equals(f.expected.targetViewer)&&first.strictSourceProofSHA256.equals(f.expected.strictSourceProofSHA256)&&first.sourceFrame==f.expected.sourceFrame&&actors.add(f.expected.sourceActor)&&current.putIfAbsent(f.expected.key,f)==null,"mixed or duplicate original grouped actor initial cohort");for(var a:f.anchors)need(anchors.add(a),"overlapping original grouped carrier cells");revisions.put(f.expected.key,0L);}
 }
 private void live(){if(Thread.currentThread()!=owner||pending||retired||uncertain)throw new IllegalStateException("Original grouped source lease unavailable");}
 public void retire(){if(Thread.currentThread()!=owner||pending)throw new IllegalStateException("Original grouped source lease busy");retired=true;}
 public NativeSourceFramePlan<Result> prepare(List<Frame> next){live();need(next.size()==current.size(),"incomplete original grouped source frame");Set<String> seen=new HashSet<>();List<String> keys=new ArrayList<>();List<Long> prior=new ArrayList<>();List<int[]> coords=new ArrayList<>();List<byte[][]> bytes=new ArrayList<>();Map<String,Frame> replacement=new LinkedHashMap<>();int changed=0,rectangles=0,patchBytes=0;
  for(var n:next){var e=n.expected;var b=current.get(e.key);need(b!=null&&seen.add(e.key)&&b.expected.packSha1.equals(e.packSha1)&&b.expected.targetWorld.equals(e.targetWorld)&&b.expected.targetViewer.equals(e.targetViewer)&&b.expected.sourceActor.equals(e.sourceActor)&&b.expected.strictSourceProofSHA256.equals(e.strictSourceProofSHA256)&&b.expected.actualNativeContextSHA256.equals(e.actualNativeContextSHA256)&&b.expected.actualFixtureManifestSHA256.equals(e.actualFixtureManifestSHA256)&&e.sourceFrame==next.getFirst().expected.sourceFrame&&e.sourceFrame>b.expected.sourceFrame&&n.epoch>b.epoch&&n.sourceLifetime.equals(b.sourceLifetime)&&n.geometrySha.equals(b.geometrySha)&&n.staticBankSha.equals(b.staticBankSha)&&n.modelSha.equals(b.modelSha)&&n.anchors.equals(b.anchors)&&Arrays.equals(n.mutable,b.mutable),"stale/foreign or moved original grouped carrier lease");
   BitSet bits=new BitSet(MAP);for(int i=0;i<b.mutable.length;i+=2)bits.set(b.mutable[i],b.mutable[i+1]);var diff=NativeRenderPageSession.checkedDifference(b.raw,n.raw,bits,-1,-1);var patches=diff.patches();need(!patches.isEmpty(),"no advancing original grouped raw source bytes");changed+=diff.changed();int[] xywh=new int[patches.size()*4];byte[][] raw=new byte[patches.size()][];for(int j=0;j<patches.size();j++){var p=patches.get(j);xywh[4*j]=p.x();xywh[4*j+1]=p.y();xywh[4*j+2]=p.width();xywh[4*j+3]=p.height();raw[j]=p.colors();patchBytes+=raw[j].length;}keys.add(e.key);prior.add(revisions.get(e.key));coords.add(xywh);bytes.add(raw);replacement.put(e.key,n);rectangles+=patches.size();
  }
  var result=new Result(keys.size(),changed,rectangles,patchBytes);var plan=new NativeSourceFramePlan<>(pack,keys,prior,coords,bytes,result,()->{for(int i=0;i<keys.size();i++){String k=keys.get(i);current.put(k,replacement.get(k));revisions.put(k,prior.get(i)+1);}pending=false;},()->pending=false,()->{pending=false;uncertain=true;});pending=true;return plan;
 }
 private static String text(JsonObject o,String key){return o.get(key).getAsString();}
 private static void need(boolean b,String m){if(!b)throw new IllegalArgumentException(m);}
 private static void digest(String s){need(s!=null&&s.matches("[0-9a-f]{64}"),"original exact SHA256 required");}
 private static String hash(byte[] b){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}catch(NoSuchAlgorithmException e){throw new AssertionError(e);}}
 private static UUID uuid(long[] w,int i){return new UUID((w[i]<<32)|w[i+1],(w[i+2]<<32)|w[i+3]);}
 private static long[] words(byte[] raw,int[] inv,int at,int n){need(at>=0&&n>=0&&at+5L*n<=raw.length,"original grouped word extent");long[] a=new long[n];for(int i=0;i<n;i++){for(int k=0;k<5;k++)a[i]=a[i]*192+inv[raw[at+5*i+k]&255];need(a[i]<=U32,"original grouped word overflow");}return a;}
 private static long fnv(long[] a,int n){long h=0x811c9dc5L;for(int i=0;i<n;i++)h=((h^a[i])*0x01000193L)&U32;return h;}
}
