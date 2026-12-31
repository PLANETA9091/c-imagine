package dev.cim.renderir;
import java.util.*;import java.nio.file.*;
import static dev.cim.renderir.ResidentSceneAdoptionGate.*;
import static dev.cim.renderir.ResidentScenePage.*;
public final class ResidentSceneAdoptionGateProof {
 static void check(boolean o,String why){if(!o)throw new AssertionError(why);}
 static void refuses(Runnable r){try{r.run();}catch(IllegalArgumentException ex){return;}throw new AssertionError("unqualified resident activation");}
 public static void main(String[] args)throws Exception{
  var id=new Identity(new UUID(1,2),new UUID(2,3),"actual-original-source-generation",0,0,0);byte[] pal=Files.readAllBytes(Path.of(args[1]));
  var p=read(id,Files.readAllBytes(Path.of(args[0],"baseline.map")),pal,77600);var next=read(id,Files.readAllBytes(Path.of(args[0],"state-edit.map")),pal,77600);
  var gate=new ResidentSceneAdoptionGate();gate.sourceEpoch(id,p.epoch());
  var good=new Admission(id,p.immutableSha256(),true,true,true,true,true);
  check(gate.prepare(p,new Admission(id,p.immutableSha256(),true,false,true,true,true)).path()==RenderPath.LEGACY_CURRENT_SOURCE,"unknown raw context fallback");
  check(gate.prepare(p,good).path()==RenderPath.RESIDENT_PENDING,"retain old visual until actual send");
  refuses(()->gate.commit(id,p.epoch(),p.sha256(),"wrong"));
  check(gate.commit(id,p.epoch(),p.sha256(),p.sha256()).path()==RenderPath.RESIDENT_ACTIVE,"qualified active");
  check(gate.prepareUpdate(next,good).path()==RenderPath.RESIDENT_PENDING,"same immutable pack generation, same tracked resident carrier, no fallback toggle");
  refuses(()->gate.commit(id,p.epoch(),p.sha256(),p.sha256()));
  check(gate.commit(id,next.epoch(),next.sha256(),next.sha256()).path()==RenderPath.RESIDENT_ACTIVE,"next exact source state publication");
  check(gate.lostTracking().path()==RenderPath.LEGACY_CURRENT_SOURCE,"tracking loss fallback");
  refuses(()->gate.sourceEpoch(id,p.epoch()));
  System.out.println("PASS actual source page generation adoption + stale/wrong tracking fallback controls; no collision modifications.");
 }
}
