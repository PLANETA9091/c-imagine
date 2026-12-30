package dev.cim.f2v;
import org.bukkit.Bukkit;import org.bukkit.World;import org.bukkit.block.Block;import org.bukkit.entity.Player;
import java.io.IOException;import java.util.*;
/** Synchronous hook from the genuine source use reply and actual accepted
 * target placement/BE mutation. Default disabled; no raw activation without
 * an installed verified controller. No model query in this lane. */
final class NativeRawCommitTap {
 interface Controller {
  Collection<FastRawBatchPlanner.Cohort> active(World w);
  NativeRawPaperCommitAdapter adapter();
  /** One source commit sequence shared across affected active recipients.
   * Controller must bind this to the actual live source session and recheck
   * physical/current receipts immediately before one native map bundle. */
  void publish(World world,NativeRawPaperCommitAdapter.Before before,Set<OwnerRawTileGate.At> actualAccepted);
  /** Unsupported source change is a deliberate full affected-cohort fallback
   * or requalification, never an old raw model left active indefinitely. */
  void unsupported(World world,Set<OwnerRawTileGate.At> actualAccepted,String why);
 }
 private record Pending(LiveBridge.UseOn result,NativeRawPaperCommitAdapter.Before before,Controller controller){}
 private static Controller installed;
 private static final ThreadLocal<Pending> pending=new ThreadLocal<>();
 private record BreakRequest(UUID world,UUID nonce,int x,int y,int z,Controller controller,Map<OwnerRawTileGate.At,CommittedRawDelta.Fact> prior){}
 private static final ThreadLocal<BreakRequest> breakRequest=new ThreadLocal<>();
 private static final List<PendingCompletion> completedBreaks=new ArrayList<>();
 private static final class PendingCompletion {
  final java.util.function.BooleanSupplier ready;final Runnable commit;boolean done;
  PendingCompletion(java.util.function.BooleanSupplier ready,Runnable commit){this.ready=ready;this.commit=commit;}
  void finish(boolean force){if(done||!force&&!ready.getAsBoolean())return;done=true;completedBreaks.remove(this);commit.run();}
 }
 static void afterPlayerBreak(boolean removed){
  if(!removed||!Boolean.getBoolean("cim.rawRendererPrivateTrial")||!Boolean.getBoolean("cim.rawTrialBreakPostReturn")||!Bukkit.isPrimaryThread())return;
  for(var p:List.copyOf(completedBreaks)){if(!p.done&&p.ready.getAsBoolean()){RawInputTiming.stage("break-player-return-physical-air");p.finish(false);}}
 }
 static void tickEnd(){
  if(!Boolean.getBoolean("cim.rawRendererPrivateTrial")||!Boolean.getBoolean("cim.rawTrialBreakTickEnd")||!Bukkit.isPrimaryThread())return;
  for(var p:List.copyOf(completedBreaks)){if(!p.done&&p.ready.getAsBoolean()){RawInputTiming.stage("break-tick-end-physical-air");p.finish(false);}}
 }

 static void install(Controller c){if(!Bukkit.isPrimaryThread())throw new IllegalStateException("raw source commit tap main thread");installed=Objects.requireNonNull(c);}
 static void clear(){if(!Bukkit.isPrimaryThread())throw new IllegalStateException("raw source commit tap main thread");installed=null;pending.remove();breakRequest.remove();completedBreaks.clear();}
 static LiveBridge.UseOn observe(Block clicked,String answer,LiveBridge.UseOn result) {
  RawInputTiming.stage("observe-use-entry");pending.remove();Controller c=installed;
  if(c==null||!Boolean.getBoolean("cim.rawCommittedDelta")||!Bukkit.isPrimaryThread()||result.state().error()!=null||result.actionNonce()==null)return result;
  try{
   World w=clicked.getWorld();var active=c.active(w);if(active.isEmpty())return result;
   var r=NativeRawActionReceipt.parse(answer,w.getUID(),result.actionNonce());if(r==null)return result;
   // Every original raw state/material edit must be an actual proposed
   // source placement, or the clicked block's own source BE mutation.
   var planned=plannedCells(clicked,result);var source=new HashSet<OwnerRawTileGate.At>();for(var row:r.rows())source.add(row.at());
   if(!planned.equals(source))return result;
   var before=c.adapter().before(w,r,active);pending.set(new Pending(result,before,c));RawInputTiming.stage("observe-use-bound");
  }catch(IOException|RuntimeException refused){pending.remove();}
  return result;
 }
 private static Set<OwnerRawTileGate.At> plannedCells(Block clicked,LiveBridge.UseOn r){
  var out=new LinkedHashSet<OwnerRawTileGate.At>();for(var p:r.placements())out.add(new OwnerRawTileGate.At(p.x(),p.y(),p.z()));
  if(r.blockActed()&&r.deferredUsedEntity()!=null)out.add(new OwnerRawTileGate.At(clicked.getX(),clicked.getY(),clicked.getZ()));
  return Set.copyOf(out);
 }
 /** Append only an actual bound source action nonce; no prediction or
  * renderer query. Called just before original break protocol dispatch. */
 static void requestBreak(Block block,StringBuilder original){
  RawInputTiming.stage("break-request-entry");breakRequest.remove();Controller c=installed;
  if(c==null||!Boolean.getBoolean("cim.rawCommittedDelta")||!Bukkit.isPrimaryThread()||c.active(block.getWorld()).isEmpty())return;
  UUID nonce=UUID.randomUUID();Map<OwnerRawTileGate.At,CommittedRawDelta.Fact> prior=Map.of();
  try{prior=c.adapter().preBreak(block.getWorld(),new OwnerRawTileGate.At(block.getX(),block.getY(),block.getZ()),c.active(block.getWorld()));}
  catch(IOException|RuntimeException refused){if(Boolean.getBoolean("cim.rawRendererPrivateTrial"))Bukkit.getLogger().warning("CIM_RAW_BREAK_PRE_DISPATCH_REFUSED "+refused);}
  breakRequest.set(new BreakRequest(block.getWorld().getUID(),nonce,block.getX(),block.getY(),block.getZ(),c,prior));
  RawInputTiming.stage("break-request-bound");original.append("\nraw-action\t").append(block.getWorld().getUID()).append('	').append(nonce);
 }
 /** Original source replied, but the Paper carrier/PDC is STILL the prior
  * incarnation. Capture now before LiveBridge forgets the placed state.
  * Actual publication is scheduled for next main tick, after the native
  * BlockBreakEvent finishes, and actual physical removal is revalidated. */
 static void observeBreak(org.bukkit.plugin.Plugin plugin,Block block,String answer,boolean removed,LiveBridge.State state,List<LiveBridge.Placement> changed){
  RawInputTiming.stage("observe-break-entry");BreakRequest request=breakRequest.get();breakRequest.remove();Controller c=installed;
  if(c==null||!Boolean.getBoolean("cim.rawCommittedDelta")||!Bukkit.isPrimaryThread()||!removed||state.error()!=null||c.active(block.getWorld()).isEmpty())return;
  World world=block.getWorld();var cells=new LinkedHashSet<OwnerRawTileGate.At>();var center=new OwnerRawTileGate.At(block.getX(),block.getY(),block.getZ());cells.add(center);
  for(var p:changed)cells.add(new OwnerRawTileGate.At(p.x(),p.y(),p.z()));Set<OwnerRawTileGate.At> actual=Set.copyOf(cells);
  NativeRawPaperCommitAdapter.Before captured=null;
  try{
   if(request!=null&&request.controller==c&&request.world.equals(world.getUID())&&request.x==center.x()&&request.y==center.y()&&request.z==center.z()){
    var receipt=NativeRawActionReceipt.parse(answer,request.world,request.nonce);
    if(receipt!=null&&receipt.rows().stream().map(NativeRawActionReceipt.Row::at).collect(java.util.stream.Collectors.toSet()).equals(actual))captured=c.adapter().bindPreBreak(receipt,request.prior());
   }
  }catch(IOException|RuntimeException refused){if(Boolean.getBoolean("cim.rawRendererPrivateTrial"))plugin.getLogger().warning("CIM_RAW_BREAK_CAPTURE_REFUSED "+refused);}
  if(Boolean.getBoolean("cim.rawRendererPrivateTrial"))plugin.getLogger().info("CIM_RAW_BREAK_CAPTURE request="+(request!=null)+" sourceClosure="+answer.contains("native-raw-action\t")+" captured="+(captured!=null));
  RawInputTiming.stage("observe-break-bound");var before=captured;
  Runnable publish=()->{RawInputTiming.stage("break-physical-publish");if(installed!=c||c.active(world).isEmpty())return;
   if(before==null||!world.isChunkLoaded(center.x()>>4,center.z()>>4)||!world.getBlockAt(center.x(),center.y(),center.z()).getType().isAir()){
    c.unsupported(world,actual,"original break closure or actual Paper removal refused (captured="+(before!=null)+", holder="+world.getBlockAt(center.x(),center.y(),center.z()).getType()+")");return;
   }
   try{c.publish(world,before,actual);}catch(RuntimeException refused){c.unsupported(world,actual,"accepted break publication refused");}
  };
  if(Boolean.getBoolean("cim.rawRendererPrivateTrial")&&Boolean.getBoolean("cim.rawTrialBreakTickEnd")&&before!=null&&completedBreaks.size()<128){
   var p=new PendingCompletion(()->installed==c&&!c.active(world).isEmpty()&&world.isChunkLoaded(center.x()>>4,center.z()>>4)&&world.getBlockAt(center.x(),center.y(),center.z()).getType().isAir(),
       ()->{RawInputTiming.stage("break-finished-tick-end-or-fallback");publish.run();});
   completedBreaks.add(p);
   Bukkit.getScheduler().runTask(plugin,()->{RawInputTiming.stage("break-next-tick-fallback-check");p.finish(true);});
  }else Bukkit.getScheduler().runTask(plugin,publish);
 }
 /** Call ONLY after actual applyPlacements succeeded and accepted original
  * PDC/native dynamic BE was committed. Failed source placement never
  * produces a client predicted model or a changed inventory. */
 static void accepted(Block clicked,LiveBridge.UseOn result,boolean placed){
  RawInputTiming.stage("accepted-use-entry");Pending p=pending.get();pending.remove();Controller c=installed;
  if(c==null||!Boolean.getBoolean("cim.rawCommittedDelta")||!Bukkit.isPrimaryThread()||result.state().error()!=null||!placed&&!result.blockActed())return;
  World w=clicked.getWorld();if(c.active(w).isEmpty())return;
  Set<OwnerRawTileGate.At> cells=plannedCells(clicked,result);
  if(!placed&&!result.placements().isEmpty()){c.unsupported(w,cells,"source placements not accepted");return;}
  if(p==null||p.controller!=c||p.result!=result){if(!cells.isEmpty())c.unsupported(w,cells,"missing exact original action closure");return;}
  try{c.publish(w,p.before,cells);}catch(RuntimeException refused){c.unsupported(w,cells,"committed raw publication refused: "+refused);}
 }
}
