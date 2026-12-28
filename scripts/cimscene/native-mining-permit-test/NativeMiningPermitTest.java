package dev.cim.f2v;
import java.util.UUID;
public final class NativeMiningPermitTest{
 public static void main(String[] args){
  UUID player=UUID.randomUUID(),world=UUID.randomUUID(),carrier=UUID.randomUUID();
  var a=new NativeMiningPermit.Key(player,world,1,2,3,"create:brass_block",carrier);
  var b=new NativeMiningPermit.Key(player,world,1,2,4,"create:brass_block",carrier);
  var replacement=new NativeMiningPermit.Key(player,world,1,2,3,"create:brass_block",UUID.randomUUID());
  var other=new NativeMiningPermit.Key(UUID.randomUUID(),world,1,2,3,"create:brass_block",carrier);
  var different=new NativeMiningPermit.Key(player,world,1,2,3,"create:copper_block",carrier);
  if(NativeMiningPermit.claim(a))throw new AssertionError("unapproved");
  NativeMiningPermit.arm(a);
  for(var wrong:java.util.List.of(b,replacement,other,different))if(NativeMiningPermit.claim(wrong))throw new AssertionError("wrong identity");
  if(!NativeMiningPermit.claim(a)||NativeMiningPermit.claim(a))throw new AssertionError("not one-shot");
  NativeMiningPermit.arm(a);NativeMiningPermit.clear();
  if(NativeMiningPermit.claim(a))throw new AssertionError("stale after failure");
  System.out.println("PASS: missing, adjacent, replaced, actor, state, one-shot and failure cleanup");
 }
}
