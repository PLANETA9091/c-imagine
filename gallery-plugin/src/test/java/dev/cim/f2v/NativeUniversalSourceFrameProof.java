package dev.cim.f2v;
import java.util.*;
import java.security.*;
/** Structural transaction control only; no actual shared source clock claim. */
public class NativeUniversalSourceFrameProof{
 static String sha(byte[] a)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(a));}
 static NativeSourceFramePlan<Boolean> plan(String pack,String key,int[] c){return new NativeSourceFramePlan<>(pack,List.of(key),List.of(0L),List.of(new int[0]),Collections.singletonList(new byte[0][]),true,()->c[0]++,()->c[1]++,()->c[2]++);}
 public static void main(String[] args)throws Exception{
  byte[] frame={1,2,3},op={4,5};String digest=sha(frame),pack="a".repeat(40);
  var scope=new NativeUniversalSourceFrame.Scope(UUID.randomUUID(),"b".repeat(64),"c".repeat(64),pack,UUID.randomUUID(),UUID.randomUUID());
  var group=Map.of("terrain",Set.of("x"),"actors",Set.of("y"));var c=new NativeUniversalSourceFrame(scope,group);
  var f=new NativeUniversalSourceFrame.Frame(scope,1,20,Float.floatToRawIntBits(.5f),digest);var bad=new NativeUniversalSourceFrame.Frame(scope,2,20,Float.floatToRawIntBits(.5f),digest);
  int[] a={0,0,0},b={0,0,0};
  try{c.publish(f,frame,List.of(new NativeUniversalSourceFrame.Operation(f,"terrain",sha(op),op,plan(pack,"x",a)),new NativeUniversalSourceFrame.Operation(bad,"actors",sha(op),op,plan(pack,"y",b))),m->{throw new AssertionError("mixed source frame emitted");});throw new AssertionError("mixed accepted");}catch(IllegalArgumentException expected){}
  if(a[1]!=1||b[1]!=1||c.committedSequence()!=-1)throw new AssertionError("abandon failure");
  c.publish(f,frame,List.of(new NativeUniversalSourceFrame.Operation(f,"terrain",sha(op),op,plan(pack,"x",a)),new NativeUniversalSourceFrame.Operation(f,"actors",sha(op),op,plan(pack,"y",b))),m->NativeSourceFramePlan.publishAll(List.copyOf(m.values()),(p,k,r,t,d)->r));
  if(a[0]!=1||b[0]!=1||c.committedSequence()!=1)throw new AssertionError("commit failure");
  System.out.println("PASS common complete source frame, mixed-frame refusal and atomic native acknowledgment; no actual source live clock claim");
 }
}
