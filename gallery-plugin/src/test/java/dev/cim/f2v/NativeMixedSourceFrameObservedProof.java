package dev.cim.f2v;
import java.util.*;

/** Actual original actor and CT page inputs from two independently captured
 * source fixtures. The mixed host transaction is tested with actual raw source
 * bytes, not a claim that the fixtures share an original world clock. */
public class NativeMixedSourceFrameObservedProof{
 public static void main(String[] args)throws Exception{
  var actors=NativeOriginalSceneCohortObservedProof.load(Arrays.copyOfRange(args,0,3));
  var ct=NativeGikConnectedContextCohortObservedProof.load(Arrays.copyOfRange(args,3,5));
  var scene=new NativeOriginalSceneCohort(NativeOriginalSceneCohortObservedProof.PACK,actors.frames().firstEntry().getValue(),actors.equipmentCounts());
  var connected=new NativeGikConnectedContextCohort(NativeOriginalSceneCohortObservedProof.PACK,List.of(ct.frames().getFirst()));
  var s=new NativeRenderPageSession(NativeOriginalSceneCohortObservedProof.PACK);int id=1;
  for(var i:actors.frames().firstEntry().getValue())s.register(i.key(),id++,i.page().snapshot(),i.page().mutableRanges());
  var c=ct.frames().getFirst();s.register(c.key(),id,c.frame().snapshot(),c.frame().mutableRanges());
  int[] calls={0};
  for(int n=1;n<5;n++){
   final int rev=n;
   var a=scene.prepare(actors.frames().get(n));var b=connected.prepare(List.of(ct.frames().get(n)));
   if(a.pageKeys().size()!=45||b.pageKeys().size()!=1||!Collections.disjoint(a.pageKeys(),b.pageKeys())||!a.packSha1().equals(b.packSha1()))throw new AssertionError("generic immutable page lease mismatch");
   NativeSourceFramePlan.publishAll(List.of(a,b),(pack,keys,revisions,rect,bytes)->{
    calls[0]++;if(keys.length!=46)throw new AssertionError("partial mixed frame");
    for(long v:revisions)if(v!=rev-1)throw new AssertionError("mixed prior revisions");
    return NativeOriginalSceneCohortObservedProof.send(s,pack,keys,revisions,rect,bytes);
   });
   for(var i:actors.frames().get(n))if(s.revision(i.key())!=n||!Arrays.equals(s.snapshot(i.key()).colors(),i.page().snapshot()))throw new AssertionError("actor page mismatch");
   var x=ct.frames().get(n);if(s.revision(x.key())!=n||!Arrays.equals(s.snapshot(x.key()).colors(),x.frame().snapshot())||s.mapId(x.key())!=id)throw new AssertionError("CT page mismatch");
  }
  if(calls[0]!=4)throw new AssertionError("separate native publications");
  // Duplicate plan preflight must not send, and must leave the source cohort retryable.
  var a=scene.prepare(actors.frames().get(5));NativeOriginalSceneCohortObservedProof.denied(()->NativeSourceFramePlan.publishAll(List.of(a,a),(p,k,v,r,b)->{throw new AssertionError("invalid partial send");}));
  var retry=scene.prepare(actors.frames().get(5));retry.abandon();
  // A malformed mixed ACK invalidates both source groups, never half-commits.
  var scene2=new NativeOriginalSceneCohort(NativeOriginalSceneCohortObservedProof.PACK,actors.frames().firstEntry().getValue(),actors.equipmentCounts());
  var ct2=new NativeGikConnectedContextCohort(NativeOriginalSceneCohortObservedProof.PACK,List.of(ct.frames().getFirst()));
  var p=scene2.prepare(actors.frames().get(1));var q=ct2.prepare(List.of(ct.frames().get(1)));
  NativeOriginalSceneCohortObservedProof.denied(()->NativeSourceFramePlan.publishAll(List.of(p,q),(pack,k,v,r,b)->{long[] ack=new long[k.length];Arrays.fill(ack,1);ack[k.length-1]=13;return ack;}));
  NativeOriginalSceneCohortObservedProof.denied(()->scene2.prepare(actors.frames().get(1)));NativeOriginalSceneCohortObservedProof.denied(()->ct2.prepare(List.of(ct.frames().get(1))));
  System.out.println("PASS actual source 46 stable raw native map pages, four shared atomic source updates (184 page revisions), complete mixed ACK and duplicate/uncertain refusals. Independent source clocks; host witness, not visual admission.");
 }
}
