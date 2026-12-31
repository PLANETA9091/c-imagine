#!/usr/bin/env python3
"""Private QA: withhold one real exact render-light repair until the existing
20-native-tick provisional receipt expires. Never edit source facts/revisions,
change deadline, retain expired proof, or call transport directly."""
import sys,pathlib,hashlib
source,out=map(pathlib.Path,sys.argv[1:])
b=source.read_bytes()
assert hashlib.sha256(b).hexdigest()=='1d7532770b118a353537de245b39293d3e8352ca8c26bfca05e5f0855c630bdc','foreign runtime source'
s=b.decode()
def rep(a,b):
 global s
 assert s.count(a)==1,(a[:120],s.count(a));s=s.replace(a,b)
rep(' private boolean preparing,repairing;', ''' private final RawRepairExpiryFault qaExpiryFault=new RawRepairExpiryFault();
 private boolean preparing,repairing;''')
rep(' private void tick(){if(instance!=this)return;repairTick();control.tick();requalifyTick();}', ''' private void tick(){if(instance!=this)return;repairTick();control.tick();qaFaultExpiryTick();requalifyTick();}
 /** Explicit one-shot private negative-path experiment only. Actual source
  * lighting updates and attestation remain untouched. This withholds delivery
  * to the raw renderer of an otherwise current native repair receipt. */
 private boolean qaFaultScope(Player p,OwnerRawTileGate.Tile tile,FastRawBatchPlanner.Cohort cohort){
  return Boolean.getBoolean("cim.rawExactBlockedRecoveryFaultTrial")&&Boolean.getBoolean("cim.rawExactBlockedReplacementTrial")&&
   Boolean.getBoolean("cim.rawExactRequalificationTrial")&&Boolean.getBoolean("cim.rawRendererPrivateTrial")&&
   Bukkit.getPort()==25580&&p.getName().equals("cimviewer")&&p.getWorld().getName().equals("RawTrialWorld")&&
   tile.equals(selectedTiles.get(p.getUniqueId()))&&cohort.active().size()==1&&cohort.world().equals(tile.world())&&
   cameraAndPicking(p)&&clientLightProfile(p)&&NativePackSingleLedger.rawReady(p);
 }
 private RawRepairExpiryFault.Key qaFaultKey(Player p,OwnerRawTileGate.Tile tile,FastRawBatchPlanner.Cohort cohort,FastRawBatchPlanner.FastTilePage fast){
  return new RawRepairExpiryFault.Key(p.getUniqueId(),tile.world(),tile.x(),tile.y(),tile.z(),cohort.sourceSession(),fast.stateGeneration(),fast.provisionalDeadlineTick());
 }
 private void qaFaultExpiryTick(){
  var released=qaExpiryFault.releaseAtDeadline(serverTick());
  if(released!=null)plugin.getLogger().info("CIM_RAW_QA_REPAIR_WITHHOLD_END tick="+serverTick()+" deadline="+released.deadline()+" generation="+released.generation()+" sourceSession="+released.sourceSession()+" expired receipt never replayed; only independently fresh exact source preparation allowed");
 }''')
rep('''    var at=tile.getKey();if(NativeLightCoordinator.rawCurrentRevisions(p.getWorld(),at.x()-2,at.z()-2)==null)continue;''','''    var at=tile.getKey();
    boolean faultScope=qaFaultScope(p,at,cohort);
    var faultKey=faultScope?qaFaultKey(p,at,cohort,fast):null;
    // Once the first *actual* exact repair is recorded, stop repeating its
    // renderer-only read during the short hold. NativeLightCoordinator source
    // revisions/ordinary physical actions are never delayed or changed.
    if(faultScope&&qaExpiryFault.withholding(faultKey,serverTick()))continue;
    if(NativeLightCoordinator.rawCurrentRevisions(p.getWorld(),at.x()-2,at.z()-2)==null)continue;''')
rep('''      var proof=new FastRawBatchPlanner.LightRepair(at,cohort.sourceSession(),fast.stateGeneration(),lr,hash,light,fast.facts());
      authorizedRepairs.add(proof);try{control.repair(p,List.of(proof));}finally{authorizedRepairs.remove(proof);}''','''      var proof=new FastRawBatchPlanner.LightRepair(at,cohort.sourceSession(),fast.stateGeneration(),lr,hash,light,fast.facts());
      // The exact receipt is real: all 1728 native current facts validated,
      // source light revision advanced, current source context matched prior.
      // Do not authorize/retain/replay it during the deliberately injected
      // delivery failure. Existing expiry and full fresh recovery run normally.
      long now=serverTick();
      if(faultScope&&qaFaultScope(p,at,latest)&&qaExpiryFault.withholdOnce(faultKey,now,lr,fast.lightRevision(),hash,light.size())){
       plugin.getLogger().info("CIM_RAW_QA_REPAIR_WITHHELD viewer="+p.getName()+" tile="+at+" generation="+fast.stateGeneration()+" tick="+now+" deadline="+fast.provisionalDeadlineTick()+" sourceSession="+cohort.sourceSession()+" oldLightRevision="+fast.lightRevision()+" exactNativeLightRevision="+lr+" nativeReceiptSha256="+hash+" cells="+light.size()+" render-delivery-only; no source mutation");
       return;
      }
      authorizedRepairs.add(proof);try{control.repair(p,List.of(proof));}finally{authorizedRepairs.remove(proof);}''')
out.write_text(s)
