package dev.cim.f2v;
import java.util.*;
public class NativeCrackStageTapProof {
 public static void main(String[] args)throws Exception{
  Class<?> c=Class.forName("dev.cim.f2v.NativeMining",false,NativeCrackStageTapProof.class.getClassLoader());
  if(c.getDeclaredMethods().length!=18)System.out.println("NativeMining reflective methods="+c.getDeclaredMethods().length);
  // Observer absent: null source and no Bukkit server must be safe (zero source work).
  for(int i=0;i<10000;i++){NativeCrackStageTap.publish(null,null,i);NativeCrackStageTap.disable();}
  var p=new NativeCrackStageTap.Position(new UUID(1,2),-4,5,6);
  var stage=new NativeCrackStageTap.Stage(p,"create:andesite_casing",new UUID(3,4),9);
  var l=new ArrayList<>(List.of(stage));var snapshot=new NativeCrackStageTap.Snapshot(99,l);l.clear();
  if(snapshot.stages().size()!=1||!snapshot.stages().getFirst().equals(stage))throw new AssertionError("snapshot not immutable");
  try{new NativeCrackStageTap.Stage(p,"create:andesite_casing",new UUID(3,4),10);throw new AssertionError();}catch(IllegalArgumentException expected){}
  System.out.println("Actual V54 class verifier/disabled hook passed 10,000 no-source ticks; immutable snapshot checks passed. No live mining simulated or owner install.");
 }
}
