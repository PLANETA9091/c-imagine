package dev.cim.f2v;

import java.util.*;

/** A compiler-admitted immutable-program/raw-state update, independent of
 * render command type. Source adapters validate semantics before constructing
 * a plan. All plans receive one complete native transport acknowledgement
 * before any source revision advances; no pretending independent sinks are
 * atomic. A failed/uncertain physical send requires fresh source bindings. */
public final class NativeSourceFramePlan<R> {
 @FunctionalInterface public interface Sink {
  long[] publish(String pack,String[] keys,long[] revisions,int[][] rectangles,byte[][][] bytes)throws Exception;
 }
 private final String pack;
 private final String[] keys;
 private final long[] revisions;
 private final int[][] rectangles;
 private final byte[][][] bytes;
 private final R result;
 private final Runnable commit, abort, uncertain;
 private final Thread owner=Thread.currentThread();
 private boolean open=true;
 NativeSourceFramePlan(String pack,List<String> keys,List<Long> revisions,List<int[]> rectangles,List<byte[][]> bytes,
                      R result,Runnable commit,Runnable abort,Runnable uncertain){
  this.pack=Objects.requireNonNull(pack);this.keys=keys.toArray(String[]::new);
  this.revisions=revisions.stream().mapToLong(Long::longValue).toArray();
  this.rectangles=rectangles.stream().map(int[]::clone).toArray(int[][]::new);
  this.bytes=bytes.stream().map(a->Arrays.stream(a).map(byte[]::clone).toArray(byte[][]::new)).toArray(byte[][][]::new);
  this.result=result;this.commit=Objects.requireNonNull(commit);this.abort=Objects.requireNonNull(abort);this.uncertain=Objects.requireNonNull(uncertain);
 }
 private void requireOpen(){if(Thread.currentThread()!=owner||!open)throw new IllegalStateException("Original source plan not open on owner thread");}
 public void abandon(){requireOpen();open=false;abort.run();}
 public Set<String> pageKeys(){requireOpen();return Set.copyOf(Arrays.asList(keys));}
 public String packSha1(){requireOpen();return pack;}
 private void fail(){if(open){open=false;uncertain.run();}}
 public R publish(Sink sink)throws Exception{publishAll(List.of(this),sink);return result;}
 /** Coordinated transport only. Each source cohort still proves its own raw
  * resource generation/scope. This cannot conjure a shared source clock
  * or certify an unobserved source renderer. */
 public static void publishAll(List<NativeSourceFramePlan<?>> supplied,Sink sink)throws Exception{
  var plans=new ArrayList<>(Objects.requireNonNull(supplied));
  if(plans.isEmpty())throw new IllegalArgumentException("Empty source frame transaction");
  Set<String> seen=new HashSet<>();Set<NativeSourceFramePlan<?>> owners=Collections.newSetFromMap(new IdentityHashMap<>());
  List<String> key=new ArrayList<>();List<Long> prior=new ArrayList<>();List<int[]> rect=new ArrayList<>();List<byte[][]> raw=new ArrayList<>();
  boolean sent=false;
  try {
   Objects.requireNonNull(sink);String pack=Objects.requireNonNull(plans.getFirst()).pack;
   for(var p:plans){Objects.requireNonNull(p);p.requireOpen();if(!owners.add(p)||!pack.equals(p.pack)||p.keys.length==0||p.keys.length!=p.revisions.length||p.keys.length!=p.rectangles.length||p.keys.length!=p.bytes.length)throw new IllegalArgumentException("Mixed renderer generation or invalid plan extent");
    for(int i=0;i<p.keys.length;i++){
     if(!seen.add(p.keys[i])||p.revisions[i]<0||p.revisions[i]==Long.MAX_VALUE||p.rectangles[i].length!=4*p.bytes[i].length)throw new IllegalArgumentException("Duplicate/invalid original source update");
     for(int j=0;j<p.bytes[i].length;j++)new NativeRenderPageSession.Patch(p.rectangles[i][4*j],p.rectangles[i][4*j+1],p.rectangles[i][4*j+2],p.rectangles[i][4*j+3],p.bytes[i][j]);
     key.add(p.keys[i]);prior.add(p.revisions[i]);rect.add(p.rectangles[i].clone());raw.add(Arrays.stream(p.bytes[i]).map(byte[]::clone).toArray(byte[][]::new));
    }
   }
   long[] expected=prior.stream().mapToLong(Long::longValue).toArray();
   sent=true;long[] ack=sink.publish(pack,key.toArray(String[]::new),expected.clone(),rect.toArray(int[][]::new),raw.toArray(byte[][][]::new));
   if(ack==null||ack.length!=expected.length)throw new IllegalStateException("Incomplete native frame ACK");
   for(int i=0;i<ack.length;i++)if(ack[i]!=expected[i]+(raw.get(i).length==0?0:1))throw new IllegalStateException("Incorrect native frame ACK revision");
   for(var p:plans){p.commit.run();p.open=false;}
  }catch(Exception e){for(var p:new LinkedHashSet<>(plans))if(p!=null&&p.open){if(sent)p.fail();else if(Thread.currentThread()==p.owner)p.abandon();}throw e;}
 }
}
