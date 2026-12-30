package dev.cim.f2v;
import org.bukkit.*;import org.bukkit.entity.Player;import org.bukkit.plugin.Plugin;import java.util.*;
/** Main-thread direct commit coordinator. No source geometry queries in
 * publication. Never self-enables: live runtime must independently prove
 * initial source field, native packet carrier culling/picking, stock light
 * profile and correct fallback representations. */
final class NativeRawCommitController implements NativeRawCommitTap.Controller,CommittedRawDelta.Authority,NativeRawTilePublisher.Authority,AutoCloseable {
 interface RuntimeProof{
  UUID sourceSession(World world);
  boolean initial(Player p,FastRawBatchPlanner.FastTilePage page);
  boolean exactCurrent(Player p,OwnerRawPagePlanner.TilePage page);
  boolean exactBatch(Player p,UUID session,long sequence,List<OwnerRawPagePlanner.TilePage> pages);
  boolean cameraAndPicking(Player p);
  boolean clientLightProfile(Player p);
  long serverTick();
  boolean unchangedCompleteLightDomain(CommittedRawDelta d,OwnerRawTileGate.Tile t);
  boolean exactNativeLightRepair(FastRawBatchPlanner.LightRepair receipt);
  boolean lateLegacy(Player p,FastRawBatchPlanner.FastTilePage fast,int id,UUID uuid);
  Map<Integer,UUID> currentLegacyFallback(Player p,FastRawBatchPlanner.FastTilePage fast);
 }
 private record Viewer(Player player,FastRawBatchPlanner.Cohort cohort){}
 private record InFlight(World world,NativeRawPaperCommitAdapter.Before before,CommittedRawDelta delta){}
 private final Plugin plugin;private final RuntimeProof runtime;private final NativeRawPaperCommitAdapter adapter;
 private final FastRawBatchPlanner planner;private final NativeRawTilePublisher publisher;
 private final Map<UUID,Viewer> active=new LinkedHashMap<>();
 private final Set<UUID> blockedViews=new HashSet<>();
 private InFlight transaction;
 private List<FastRawBatchPlanner.LightRepair> repairs=List.of();
 NativeRawCommitController(Plugin plugin,OwnerRawPagePlanner packer,OwnerRawContextGate gate,RuntimeProof runtime){
  this.plugin=Objects.requireNonNull(plugin);this.runtime=Objects.requireNonNull(runtime);adapter=new NativeRawPaperCommitAdapter(plugin,gate);
  planner=new FastRawBatchPlanner(packer,gate,this);publisher=new NativeRawTilePublisher(plugin,packer,this);
 }
 private static void main(){if(!Bukkit.isPrimaryThread())throw new IllegalStateException("raw controller main thread");}
 NativeRawTilePublisher publisher(){return publisher;}
 FastRawBatchPlanner.Cohort cohort(Player p){main();var v=active.get(p.getUniqueId());return v==null||v.player!=p||blockedViews.contains(p.getUniqueId())?null:v.cohort;}

 /** Caller first stages all pages and obtains real native frame pairing,
  * then activates the verified pages. Register only real exact receipts. */
 boolean register(Player p,FastRawBatchPlanner.Cohort cohort){
  main();if(active.containsKey(p.getUniqueId())||!NativePackSingleLedger.rawReady(p)||!cameraAndPickingProven(p)||!clientLightProfileProven(p)||
     !p.getWorld().getUID().equals(cohort.world())||!Objects.equals(runtime.sourceSession(p.getWorld()),cohort.sourceSession())||cohort.active().isEmpty())return false;
  for(var v:active.values())if(v.cohort.world().equals(cohort.world())&&(!v.cohort.sourceSession().equals(cohort.sourceSession())||v.cohort.sequence()!=cohort.sequence()))return false;
  for(var f:cohort.active().values())if(!publisher.bindInitialFastState(p,f).ok()){for(var t:cohort.active().keySet())publisher.tryFallbackCurrent(p,t);return false;}
  active.put(p.getUniqueId(),new Viewer(p,cohort));return true;
 }
 public Collection<FastRawBatchPlanner.Cohort> active(World w){main();return active.values().stream().filter(v->v.cohort.world().equals(w.getUID())&&!blockedViews.contains(v.player.getUniqueId())).map(Viewer::cohort).toList();}
 public NativeRawPaperCommitAdapter adapter(){return adapter;}
 public void publish(World world,NativeRawPaperCommitAdapter.Before before,Set<OwnerRawTileGate.At> actualAccepted){
  main();var recipients=active.values().stream().filter(v->v.cohort.world().equals(world.getUID())&&!blockedViews.contains(v.player.getUniqueId())).toList();if(recipients.isEmpty())return;
  try{
   UUID session=runtime.sourceSession(world);long seq=recipients.getFirst().cohort.sequence();
   if(session==null||recipients.stream().anyMatch(v->!session.equals(v.cohort.sourceSession())||v.cohort.sequence()!=seq))throw new IllegalStateException("source session/sequence differs");
   var revisions=new HashMap<OwnerRawTileGate.Column,Long>();for(var p:actualAccepted)revisions.put(new OwnerRawTileGate.Column(p.x()>>4,p.z()>>4),seq+1);
   // This is the committed state generation, never a native light revision.
   var d=adapter.after(world,before,actualAccepted,session,seq,revisions);
   transaction=new InFlight(world,before,d);var planned=new ArrayList<Map.Entry<Viewer,FastRawBatchPlanner.Batch>>();
   for(var v:recipients){var batch=planner.prepareCommittedBatch(v.cohort,d,runtime.serverTick(),20);if(!batch.eligible())throw new IllegalStateException(batch.fallbackReason());planned.add(Map.entry(v,batch));}
   // Plan all active recipients first. Each recipient gets one bundle with
   // every affected core and halo, not one display refresh per neighbour.
   for(var e:planned){var v=e.getKey();var batch=e.getValue();var result=publisher.publishCommittedFastBatch(v.player,batch,runtime.serverTick());
    if(!result.ok())throw new IllegalStateException(result.reason());active.put(v.player.getUniqueId(),new Viewer(v.player,batch.after()));int bytes=0;for(var transition:batch.maps()){var patch=NativeRawTilePublisher.diff(transition.before().encoded().nativePacked(),transition.after().encoded().nativePacked());if(patch!=null)bytes+=patch.mapColors().length;}plugin.getLogger().info("CIM_RAW_TRIAL_ACTUAL_COMMIT nonce="+d.actionNonce()+" sequence="+d.sequence()+" cells="+d.edits().size()+" mapBytes="+bytes+" nativeTick="+runtime.serverTick());}
  }catch(Exception refused){unsupported(world,actualAccepted,"direct accepted state refused: "+refused);}
  finally{transaction=null;}
 }
 public void unsupported(World world,Set<OwnerRawTileGate.At> actualAccepted,String why){
  main();plugin.getLogger().warning("[cim-raw-direct] requalify source cohort: "+why);
  for(var v:List.copyOf(active.values()))if(v.cohort.world().equals(world.getUID())){blockedViews.add(v.player.getUniqueId());fallback(v);}
 }
 private void fallback(Viewer v){boolean complete=true;for(var tile:v.cohort.active().keySet())complete&=publisher.tryFallbackCurrent(v.player,tile);
  if(complete){active.remove(v.player.getUniqueId());blockedViews.remove(v.player.getUniqueId());publisher.invalidate(v.player);}
 }
 void tick(){
  main();for(var v:List.copyOf(active.values())){
   if(!v.player.isOnline()||!v.player.getWorld().getUID().equals(v.cohort.world())){publisher.invalidate(v.player);active.remove(v.player.getUniqueId());blockedViews.remove(v.player.getUniqueId());continue;}
   if(blockedViews.contains(v.player.getUniqueId())||!planner.expired(v.cohort,runtime.serverTick()).isEmpty()||!cameraAndPickingProven(v.player)||!clientLightProfileProven(v.player)||!NativePackSingleLedger.rawReady(v.player)){
    blockedViews.add(v.player.getUniqueId());fallback(v);continue;}
   publisher.moveOrFallback(v.player);
  }
 }
 boolean repair(Player p,List<FastRawBatchPlanner.LightRepair> nativeReceipts){
  main();Viewer v=active.get(p.getUniqueId());if(v==null||v.player!=p||blockedViews.contains(p.getUniqueId())||transaction!=null||nativeReceipts.isEmpty())return false;
  try{repairs=List.copyOf(nativeReceipts);var b=planner.prepareLightRepair(v.cohort,repairs,runtime.serverTick());if(!b.eligible())return false;
   var result=publisher.publishCommittedFastBatch(p,b,runtime.serverTick());if(!result.ok()){blockedViews.add(p.getUniqueId());fallback(v);return false;}
   active.put(p.getUniqueId(),new Viewer(p,b.after()));return true;
  }finally{repairs=List.of();}
 }
 public boolean verifyCompleteCommittedTransaction(CommittedRawDelta d){return transaction!=null&&transaction.delta==d&&adapter.current(transaction.world,transaction.before.receipt(),d);}
 public boolean verifyCurrentPhysicalAndSourceFact(CommittedRawDelta d,CommittedRawDelta.Edit e){return transaction!=null&&transaction.delta==d&&d.edits().contains(e);}
 public boolean verifyUnchangedCompleteLightDomain(CommittedRawDelta d,OwnerRawTileGate.Tile t){return transaction!=null&&transaction.delta==d&&runtime.unchangedCompleteLightDomain(d,t);}
 public boolean verifyExactLightRepair(FastRawBatchPlanner.LightRepair r){return repairs.contains(r)&&runtime.exactNativeLightRepair(r);}
 public boolean exactCurrent(Player p,OwnerRawPagePlanner.TilePage page){return runtime.exactCurrent(p,page);}
 public boolean cameraAndPickingProven(Player p){return runtime.cameraAndPicking(p);}
 public boolean clientLightProfileProven(Player p){return runtime.clientLightProfile(p);}
 public boolean exactBatchCurrent(Player p,UUID session,long seq,List<OwnerRawPagePlanner.TilePage> pages){return runtime.exactBatch(p,session,seq,pages);}
 public boolean exactCommittedFastBatch(Player p,FastRawBatchPlanner.Batch batch){
  Viewer v=active.get(p.getUniqueId());if(v==null||v.player!=p||v.cohort!=batch.before()||blockedViews.contains(p.getUniqueId()))return false;
  if(transaction!=null)return batch.after().sequence()==transaction.delta.sequence()&&verifyCompleteCommittedTransaction(transaction.delta);
  return !repairs.isEmpty()&&batch.after().sequence()==batch.before().sequence()&&repairs.stream().allMatch(runtime::exactNativeLightRepair);
 }
 public boolean exactInitialFastState(Player p,FastRawBatchPlanner.FastTilePage fast){return runtime.initial(p,fast);}
 public boolean exactLateLegacy(Player p,FastRawBatchPlanner.FastTilePage fast,int id,UUID uuid){return runtime.lateLegacy(p,fast,id,uuid);}
 public Map<Integer,UUID> ensureCurrentFallback(Player p,FastRawBatchPlanner.FastTilePage fast){return runtime.currentLegacyFallback(p,fast);}
 public void close(){main();NativeRawCommitTap.clear();publisher.close();active.clear();blockedViews.clear();}
}
