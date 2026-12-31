package dev.cim.renderir;
import java.util.*;
import static dev.cim.renderir.ResidentScenePage.*;

/** Raw source dirty routing for large resident scenes. Index built only on
 * tile admission; per-source-change visits actual subscribers, not all
 * resident pages. Geometry, material, collision and source rule selection are
 * outside this component. New loaded/unloaded source facts are explicit. */
public final class ResidentSceneRoutingIndex {
 public record Prepared(long priorEpoch,long sourceEpoch,Map<Identity,ResidentScenePage> changedPages,int visitedSubscriptions) {
  public Prepared {changedPages=Collections.unmodifiableMap(new LinkedHashMap<>(changedPages));}
 }
 private final LinkedHashMap<Identity,ResidentScenePage> pages=new LinkedHashMap<>();
 private final HashMap<Cell,ArrayList<Identity>> subscriptions=new HashMap<>();
 private long epoch;
 private Prepared outstanding;
 public ResidentSceneRoutingIndex(Collection<ResidentScenePage> initial,long epoch){
  if(initial.isEmpty()||epoch<0||epoch>0xffffffffL)throw new IllegalArgumentException("source resident index identity/epoch");
  Identity first=initial.iterator().next().identity();HashMap<Cell,Optical> known=new HashMap<>();
  for(ResidentScenePage p:initial){Identity id=p.identity();if(!id.world().equals(first.world())||!id.scene().equals(first.scene())||!id.sourceGeneration().equals(first.sourceGeneration())||p.epoch()>epoch||pages.putIfAbsent(id,p)!=null)throw new IllegalArgumentException("source resident index lifetime or duplicate");
   if(p.rawPoseRow().isPresent())throw new IllegalArgumentException("moving pose cohorts require separate raw pose clock binding");
   for(int i=0;i<p.count();i++){Cell c=p.coordinate(i);subscriptions.computeIfAbsent(c,k->new ArrayList<>()).add(id);Optical f=p.optical(c);if(f.statePlusOne()!=0){Optical old=known.putIfAbsent(c,f);if(old!=null&&!old.equals(f))throw new IllegalArgumentException("overlapping source raw state differs");}}
  }
  this.epoch=epoch;
 }
 /** All changes are from the same authoritative source epoch. Unknown may
  * become known from a newly loaded original source cell, or vice versa on
  * unload. Every subscribing page receives the same explicit fact. No update
  * to unchanged tile header, no fake server-selected render output. */
 public synchronized Prepared prepare(long sourceEpoch,Collection<Update> sourceChanges){
  if(outstanding!=null||sourceEpoch<=epoch||sourceEpoch>0xffffffffL)throw new IllegalArgumentException("source epoch/staged route");
  LinkedHashMap<Identity,ArrayList<Update>> routes=new LinkedHashMap<>();HashSet<Cell> seen=new HashSet<>();int visits=0;
  for(Update u:sourceChanges){if(!seen.add(u.position()))throw new IllegalArgumentException("duplicate raw source cell");var targets=subscriptions.get(u.position());if(targets==null)throw new IllegalArgumentException("source cell outside resident subscriptions");
   for(Identity id:targets){visits++;if(!pages.get(id).optical(u.position()).equals(u.facts()))routes.computeIfAbsent(id,k->new ArrayList<>()).add(u);}
  }
  var next=new LinkedHashMap<Identity,ResidentScenePage>();
  // Prepare all changed pages BEFORE changing any current state. Dictionary
  // exhaustion or capability refusal can retain old generation safely.
  for(var e:routes.entrySet())next.put(e.getKey(),pages.get(e.getKey()).update(sourceEpoch,e.getValue()));
  outstanding=new Prepared(epoch,sourceEpoch,next,visits);return outstanding;
 }
 /** Internal authoritative source page state, not per-viewer packet receipt.
  * Native map publication remains independently transactional per viewer. */
 public synchronized void commit(Prepared plan){if(plan!=outstanding||plan.priorEpoch()!=epoch)throw new IllegalArgumentException("stale route publication");pages.putAll(plan.changedPages());epoch=plan.sourceEpoch();outstanding=null;}
 public synchronized void discard(Prepared plan){if(plan!=outstanding)throw new IllegalArgumentException("unknown route plan");outstanding=null;}
 public synchronized Map<Identity,ResidentScenePage> snapshot(){return Collections.unmodifiableMap(new LinkedHashMap<>(pages));}
 public synchronized long epoch(){return epoch;}
 public int subscribedSourceCells(){return subscriptions.size();}
}
