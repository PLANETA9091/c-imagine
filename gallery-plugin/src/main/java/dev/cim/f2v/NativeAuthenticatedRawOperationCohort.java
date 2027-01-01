package dev.cim.f2v;
import java.security.*;
import java.util.*;

/** Shared transport for source-compiler-authenticated rank-native raw programs.
 * Program semantics are qualified upstream by the actual source compiler, not
 * inferred from mod names here. Unchanged dependencies keep their native IDs
 * and do not send a packet merely because another source root changed. This
 * class does not admit production visibility or solve any visual operation. */
public final class NativeAuthenticatedRawOperationCohort {
 public record Scope(UUID sourceLifetime,String registrySHA256,String packSHA1,String rankSHA256,String tailSHA256,UUID targetWorld,UUID targetViewer){
  public Scope{Objects.requireNonNull(sourceLifetime);Objects.requireNonNull(targetWorld);Objects.requireNonNull(targetViewer);digest(registrySHA256);digest(rankSHA256);digest(tailSHA256);if(!packSHA1.matches("[0-9a-f]{40}"))throw new IllegalArgumentException("Exact source pack required");}
 }
 public record Expected(Scope scope,String key,long sourceRevision,String rawSHA256,String immutableSHA256,String compilerReceiptSHA256,int[] mutableRanges){
  public Expected{Objects.requireNonNull(scope);if(key==null||key.isBlank()||sourceRevision<0)throw new IllegalArgumentException("Exact source lease and revision required");digest(rawSHA256);digest(immutableSHA256);digest(compilerReceiptSHA256);mutableRanges=normalize(mutableRanges);bits(mutableRanges);}
  @Override public int[] mutableRanges(){return mutableRanges.clone();}
 }
 public static final class Frame{
  private final Expected expected;private final byte[] raw;private final BitSet mutable;
  private Frame(Expected e,byte[] raw){expected=e;this.raw=raw.clone();mutable=bits(e.mutableRanges);}
  public Expected expected(){return expected;}public byte[] snapshot(){return raw.clone();}public int[] mutableRanges(){return expected.mutableRanges();}
 }
 public static Frame admit(Expected expected,byte[] rankNativeRaw,byte[] exactCompilerReceipt,NativeGikRankPaletteTransport.Generation generation){
  var e=Objects.requireNonNull(expected);var g=Objects.requireNonNull(generation);
  if(rankNativeRaw.length!=16384||!sha(rankNativeRaw).equals(e.rawSHA256)||!sha(exactCompilerReceipt).equals(e.compilerReceiptSHA256)||!g.rankPaletteSHA256().equals(e.scope.rankSHA256)||!g.fixedTailSHA256().equals(e.scope.tailSHA256)||!sha(Arrays.copyOfRange(rankNativeRaw,15800,16120)).equals(e.scope.tailSHA256))throw new IllegalArgumentException("Original source raw/receipt/rank generation mismatch");
  byte[] palette=g.rankPalette();boolean[] accepted=new boolean[256];for(byte b:palette)accepted[b&255]=true;
  for(int i=0;i<15800;i++)if(!accepted[rankNativeRaw[i]&255])throw new IllegalArgumentException("Noncanonical source raw symbol");
  for(int i=16120;i<16384;i++)if(rankNativeRaw[i]!=palette[0])throw new IllegalArgumentException("Source raw immutable padding mismatch");
  if(!immutableDigest(rankNativeRaw,e.mutableRanges).equals(e.immutableSHA256))throw new IllegalArgumentException("Original immutable source program differs");
  return new Frame(e,rankNativeRaw);
 }
 public static String immutableDigest(byte[] raw,int[] ranges){if(raw.length!=16384)throw new IllegalArgumentException("Source raw extent");BitSet b=bits(ranges);byte[] q=raw.clone();for(int i=b.nextSetBit(0);i>=0;i=b.nextSetBit(i+1))q[i]=0;return sha(q);}
 private static int[] normalize(int[] r){if(r.length%2!=0)throw new IllegalArgumentException("Source mutable extent");int[][] pair=new int[r.length/2][2];for(int i=0;i<pair.length;i++){pair[i][0]=r[2*i];pair[i][1]=r[2*i+1];}Arrays.sort(pair,Comparator.comparingInt(a->a[0]));int[] out=new int[r.length];for(int i=0;i<pair.length;i++){out[i*2]=pair[i][0];out[i*2+1]=pair[i][1];}return out;}
 private static BitSet bits(int[] ranges){if(ranges.length%2!=0)throw new IllegalArgumentException("Source mutable extent");BitSet b=new BitSet(16384);for(int i=0;i<ranges.length;i+=2){int a=ranges[i],z=ranges[i+1];if(a<0||a>=z||z>15800||!b.get(a,z).isEmpty())throw new IllegalArgumentException("Source mutable range overlaps or touches rank tail");b.set(a,z);}return b;}
 public record Result(int pages,int changedPages,int changedSymbols,int rectangles,int bytes,long sourceRevision){}
 private final Scope scope;private final Thread owner=Thread.currentThread();private final LinkedHashMap<String,Frame> current=new LinkedHashMap<>();private final Map<String,Long> revisions=new HashMap<>();private boolean pending,uncertain;
 public NativeAuthenticatedRawOperationCohort(List<Frame> initial){if(initial.isEmpty()||initial.size()>256)throw new IllegalArgumentException("Source cohort extent");scope=initial.getFirst().expected.scope;long source=initial.getFirst().expected.sourceRevision;for(var f:initial){if(!scope.equals(f.expected.scope)||f.expected.sourceRevision!=source||current.putIfAbsent(f.expected.key,f)!=null)throw new IllegalArgumentException("Mixed initial original source frame");revisions.put(f.expected.key,0L);}}
 public Map<String,Frame> frames(){if(Thread.currentThread()!=owner||pending||uncertain)throw new IllegalStateException("Source cohort resync required");return Collections.unmodifiableMap(new LinkedHashMap<>(current));}
 public NativeSourceFramePlan<Result> prepare(List<Frame> next){
  if(Thread.currentThread()!=owner||pending||uncertain)throw new IllegalStateException("Source cohort resync required");if(next.size()!=current.size()||next.isEmpty())throw new IllegalArgumentException("Incomplete original source frame");
  long source=next.getFirst().expected.sourceRevision;List<String> keys=new ArrayList<>();List<Long> prior=new ArrayList<>();List<int[]> coords=new ArrayList<>();List<byte[][]> bytes=new ArrayList<>();List<Boolean> changedPages=new ArrayList<>();Map<String,Frame> newRows=new LinkedHashMap<>();int changed=0,rectangles=0,wire=0,active=0;
  for(var f:next){var e=f.expected;var old=current.get(e.key);if(old==null||newRows.putIfAbsent(e.key,f)!=null||!scope.equals(e.scope)||source!=e.sourceRevision||source<=old.expected.sourceRevision||!old.expected.immutableSHA256.equals(e.immutableSHA256)||!Arrays.equals(old.expected.mutableRanges,e.mutableRanges))throw new IllegalArgumentException("Source revision or immutable program mismatch");
   var diff=NativeRenderPageSession.checkedDifference(old.raw,f.raw,old.mutable,-1,-1);changed+=diff.changed();var pp=diff.patches();boolean modified=!pp.isEmpty();if(modified)active++;changedPages.add(modified);int[] rc=new int[pp.size()*4];byte[][] raw=new byte[pp.size()][];for(int j=0;j<pp.size();j++){var p=pp.get(j);rc[j*4]=p.x();rc[j*4+1]=p.y();rc[j*4+2]=p.width();rc[j*4+3]=p.height();raw[j]=p.colors();wire+=raw[j].length;}rectangles+=pp.size();keys.add(e.key);prior.add(revisions.get(e.key));coords.add(rc);bytes.add(raw);
  }
  var result=new Result(keys.size(),active,changed,rectangles,wire,source);var plan=new NativeSourceFramePlan<>(scope.packSHA1,keys,prior,coords,bytes,result,()->{for(int i=0;i<keys.size();i++){String k=keys.get(i);current.put(k,newRows.get(k));revisions.put(k,prior.get(i)+(changedPages.get(i)?1:0));}pending=false;},()->pending=false,()->{pending=false;uncertain=true;});pending=true;return plan;
 }
 /** Explicit new compiler generation for a source neighbor palette. This
  * is not a normal edit bypass: all rows must already be admitted by the
  * compiler, match the same source scope and existing physical roots. */
 public Result rebind(List<Frame> next,NativeGikRankPaletteTransport.Generation generation,NativeRenderPageSession session,NativeRenderPageSession.Sink sink)throws Exception{
  if(Thread.currentThread()!=owner||pending||uncertain)throw new IllegalStateException("Source cohort resync required");
  if(next.size()!=current.size()||next.isEmpty()||!scope.packSHA1.equals(session.packSha1())||!scope.rankSHA256.equals(generation.rankPaletteSHA256())||!scope.tailSHA256.equals(generation.fixedTailSHA256()))throw new IllegalArgumentException("Incomplete/foreign original program rebind");
  long source=next.getFirst().expected.sourceRevision;Map<String,Frame> rows=new LinkedHashMap<>();List<NativeRenderPageSession.ProgramRebind> replacements=new ArrayList<>();
  int[] inverse=new int[256];Arrays.fill(inverse,-1);byte[] palette=generation.rankPalette();for(int i=0;i<192;i++)inverse[palette[i]&255]=i;
  for(var f:next){var e=f.expected;var old=current.get(e.key);
   if(old==null||rows.putIfAbsent(e.key,f)!=null||!scope.equals(e.scope)||source!=e.sourceRevision||source<=old.expected.sourceRevision||session.revision(e.key)!=revisions.get(e.key)||!Arrays.equals(session.snapshot(e.key).colors(),old.raw))throw new IllegalArgumentException("Stale original program rebind");
   long[] a=footer(old.raw,inverse),b=footer(f.raw,inverse);
   if(a[1]!=b[1]||a[1]!=4&&a[1]!=8||a[11]!=b[11]||a[12]!=b[12]||a[13]!=b[13])throw new IllegalArgumentException("Original physical root/mode change requires explicit carrier rebind");
   replacements.add(new NativeRenderPageSession.ProgramRebind(e.key,revisions.get(e.key),f.raw,e.mutableRanges));
  }
  pending=true;try{
   var deltas=session.replaceVerifiedPrograms(scope.packSHA1,replacements,sink);int rectangles=0,bytes=0,changed=0;
   for(var d:deltas){revisions.put(d.key(),d.nextRevision());for(var p:d.patches()){rectangles++;bytes+=p.width()*p.height();}var old=current.get(d.key());var fresh=rows.get(d.key());for(int i=0;i<old.raw.length;i++)if(old.raw[i]!=fresh.raw[i])changed++;}
   current.putAll(rows);return new Result(rows.size(),deltas.size(),changed,rectangles,bytes,source);
  }catch(Exception|Error failure){uncertain=true;throw failure;}finally{pending=false;}
 }
 /** Source-root lease coordinates for the native fixed east carrier.
  * The program owns local geometry; no host shape or mod-name lookup. */
 public static int[] neighborRoot(Frame frame,NativeGikRankPaletteTransport.Generation generation){
  if(!frame.expected.scope.rankSHA256.equals(generation.rankPaletteSHA256())||!frame.expected.scope.tailSHA256.equals(generation.fixedTailSHA256()))throw new IllegalArgumentException("Source root generation mismatch");
  int[] inverse=new int[256];Arrays.fill(inverse,-1);byte[] palette=generation.rankPalette();for(int i=0;i<192;i++)inverse[palette[i]&255]=i;
  long[] f=footer(frame.raw,inverse);if(f[1]!=4&&f[1]!=8)throw new IllegalArgumentException("Source neighbor root mode");
  return new int[]{(int)f[11],(int)f[12],(int)f[13]};
 }
 private static long[] footer(byte[] raw,int[] inverse){
  long[] f=new long[40];long hash=0x811c9dc5L;
  for(int i=0;i<40;i++){long v=0;for(int j=0;j<5;j++){int d=inverse[raw[15600+i*5+j]&255];if(d<0)throw new IllegalArgumentException("Source footer symbol");v=v*192+d;}if(v>0xffffffffL)throw new IllegalArgumentException("Source footer overflow");f[i]=v;if(i<39)hash=((hash^v)*0x01000193L)&0xffffffffL;}
  if(f[0]!=0x4349474bL||f[39]!=hash||f[33]!=f[1])throw new IllegalArgumentException("Original program footer");return f;
 }
 private static void digest(String s){if(s==null||!s.matches("[0-9a-f]{64}"))throw new IllegalArgumentException("Exact source digest required");}
 private static String sha(byte[] b){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}catch(NoSuchAlgorithmException e){throw new AssertionError(e);}}
}
