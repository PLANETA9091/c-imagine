package dev.cim.f2v;
import java.util.*;
/** Transport control only: no original source or visual parity claim. */
public final class NativeAtomicProgramRebindProof {
 public static void main(String[] args)throws Exception{
  String pack="a".repeat(40);var s=new NativeRenderPageSession(pack);
  byte[] a=new byte[16384],b=a.clone();s.register("a",20,a,new int[]{10,20});s.register("b",21,b,new int[]{10,20});
  byte[] x=a.clone(),y=b.clone();x[1]=7;x[11]=9;y[2]=8;
  var rows=List.of(new NativeRenderPageSession.ProgramRebind("a",0,x,new int[]{10,30}),new NativeRenderPageSession.ProgramRebind("b",0,y,new int[]{20,30}));
  try{s.replaceVerifiedPrograms(pack,rows,d->{throw new java.io.IOException("no transport");});throw new AssertionError("sink succeeded");}catch(java.io.IOException expected){}
  if(s.revision("a")!=0||s.revision("b")!=0||!Arrays.equals(s.snapshot("a").colors(),a))throw new AssertionError("partial commit");
  try{s.replaceVerifiedPrograms(pack,List.of(rows.getFirst(),new NativeRenderPageSession.ProgramRebind("b",1,y,new int[]{20,30})),d->{throw new AssertionError("stale emitted");});throw new AssertionError("stale accepted");}catch(IllegalArgumentException expected){}
  var sent=s.replaceVerifiedPrograms(pack,rows,d->{if(d.size()!=2||d.get(0).mapId()!=20||d.get(1).mapId()!=21)throw new AssertionError("missing stable map");});
  if(sent.size()!=2||s.revision("a")!=1||s.revision("b")!=1||!Arrays.equals(s.snapshot("a").colors(),x)||!Arrays.equals(s.snapshot("b").colors(),y))throw new AssertionError("rebind mismatch");
  byte[] z=y.clone();z[21]=3;s.publish(pack,List.of(new NativeRenderPageSession.Update("b",1,z)),d->{});
  z[11]=1;try{s.publish(pack,List.of(new NativeRenderPageSession.Update("b",2,z)),d->{throw new AssertionError("old mutable range emitted");});throw new AssertionError("old mutable range accepted");}catch(IllegalArgumentException expected){}
  System.out.println("PASS stable map IDs, coherent two-map rebind, sink/stale rollback and replaced mutable ranges");
 }
}
