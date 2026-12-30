package dev.cim.f2v;
import org.bukkit.*;import org.bukkit.attribute.Attribute;import org.bukkit.block.Block;import org.bukkit.entity.*;import org.bukkit.event.*;import org.bukkit.event.server.ServerCommandEvent;import org.bukkit.event.player.PlayerQuitEvent;import org.bukkit.inventory.ItemStack;import org.bukkit.plugin.Plugin;import org.bukkit.potion.PotionEffectType;import java.nio.file.*;import java.lang.reflect.*;import java.util.*;import java.util.function.Supplier;
/** Private opt-in actual runtime controller. Not an automatic production
 * activation. Console test explicitly selects ONE tile after exact source
 * context and native renderer pack are verified. No old owner world changes
 * are authorized by its existence. */
final class NativeRawTrialRuntime implements Listener,NativeRawCommitController.RuntimeProof {
 private static NativeRawTrialRuntime instance;
 private final Plugin plugin;private final OwnerRawPagePlanner packer;private final OwnerRawContextGate gate;private final Supplier<Map<String,String>> carrierKeys;
 private final NativeRawCommitController control;
 private final Map<UUID,UUID> sourceSessions=new HashMap<>();
 private final Map<OwnerRawTileGate.Tile,FastRawBatchPlanner.FastTilePage> initial=new HashMap<>();
 private final Map<UUID,Player> viewers=new HashMap<>();
 private boolean preparing,repairing;private final Set<FastRawBatchPlanner.LightRepair> authorizedRepairs=Collections.newSetFromMap(new IdentityHashMap<>());
 private NativeRawTrialRuntime(Plugin p,OwnerRawPagePlanner packer,OwnerRawContextGate gate,Supplier<Map<String,String>> keys){plugin=p;this.packer=packer;this.gate=gate;carrierKeys=keys;control=new NativeRawCommitController(p,packer,gate,this);}
 @SuppressWarnings("unchecked") private static Supplier<Map<String,String>> keys()throws Exception{
  // Read only the actual existing original-light coordinator's carrier
  // mapping; explicit private trial, no invented state mapping.
  Field active=NativeLightCoordinator.class.getDeclaredField("active");active.setAccessible(true);
  Field key=NativeLightCoordinator.class.getDeclaredField("carrierKeys");key.setAccessible(true);
  return ()->{try{Object c=active.get(null);if(c==null)return Map.of();return Map.copyOf(((Supplier<Map<String,String>>)key.get(c)).get());}catch(Exception e){throw new IllegalStateException("actual original carrier mapping",e);}};
 }
 static void start(Plugin plugin){
  if(instance!=null||!Boolean.getBoolean("cim.rawRendererPrivateTrial"))return;
  try{
   Path assets=Path.of(System.getProperty("cim.rawRendererAssetCensus")),page=Path.of(System.getProperty("cim.rawRendererPageManifest")),materials=Path.of(System.getProperty("cim.rawRendererMaterialTable"));
   Path registry=assets.resolve("native-state-worker/run-20261230-132225/registry.json"),shapes=assets.resolve("native-shape-worker/run-20261230-134537/state-shapes.jsonl");
   var base=OwnerRawTileGate.load(registry,shapes,materials);var gate=OwnerRawContextGate.load(registry,shapes,base);
   instance=new NativeRawTrialRuntime(plugin,new OwnerRawPagePlanner(page,assets),gate,keys());Bukkit.getPluginManager().registerEvents(instance,plugin);NativeRawCommitTap.install(instance.control);
   Bukkit.getScheduler().runTaskTimer(plugin,instance::tick,1,1);NativeRawTrialConsole.start(plugin);NativeStaticProjectionTrial.start(plugin,gate);plugin.getLogger().info("CIM_RAW_TRIAL_READY native_source_data_only=true no_auto_activation=true");
  }catch(Exception|LinkageError refused){plugin.getLogger().warning("CIM_RAW_TRIAL_REFUSED "+refused);}
 }
 static void stop(Plugin p){if(instance!=null&&instance.plugin==p){NativeStaticProjectionTrial.stop(p);NativeRawTrialConsole.stop(p);instance.control.close();instance=null;}}
 @EventHandler public void quit(PlayerQuitEvent e){viewers.remove(e.getPlayer().getUniqueId());}
 // Paper exposes a distinct HandlerList for authenticated RCON; use the same private trial guard.
 @EventHandler public void remote(org.bukkit.event.server.RemoteServerCommandEvent e){command(e);}
 @EventHandler public void command(ServerCommandEvent e){
  String[] a=e.getCommand().strip().split("\\s+");if(a.length==0||!a[0].equalsIgnoreCase("cimrawqa"))return;e.setCancelled(true);if(a.length!=5||preparing)return;
  Player p=Bukkit.getPlayerExact(a[1]);if(p==null||viewers.containsKey(p.getUniqueId()))return;
  if(!cameraAndPicking(p)||!clientLightProfile(p)||!NativePackSingleLedger.rawReady(p)){plugin.getLogger().warning("CIM_RAW_TRIAL_RECIPIENT_REFUSED");return;}
  OwnerRawTileGate.Tile tile;try{tile=new OwnerRawTileGate.Tile(p.getWorld().getUID(),Integer.parseInt(a[2]),Integer.parseInt(a[3]),Integer.parseInt(a[4]));}catch(RuntimeException refused){return;}
  preparing=true;World world=p.getWorld();
  Bukkit.getScheduler().runTaskAsynchronously(plugin,()->{
   try{var attest=NativeRawWitnessWire.attest();Bukkit.getScheduler().runTask(plugin,()->prepare(p,world,tile,attest.sourceSession()));}
   catch(Exception failure){Bukkit.getScheduler().runTask(plugin,()->{preparing=false;plugin.getLogger().warning("CIM_RAW_TRIAL_SOURCE_ATTEST_REFUSED "+failure);});}
  });
 }
 private void prepare(Player p,World world,OwnerRawTileGate.Tile tile,UUID session){
  if(instance!=this||!p.isOnline()||p.getWorld()!=world){preparing=false;return;}
  sourceSessions.put(world.getUID(),session);
  NativeRawInitialTile.prepare(plugin,world,tile,session,0,1,carrierKeys,gate,packer).whenComplete((page,error)->{
   if(error!=null){preparing=false;plugin.getLogger().warning("CIM_RAW_TRIAL_INITIAL_REFUSED "+error);return;}
   if(!Bukkit.isPrimaryThread()||!p.isOnline()||p.getWorld()!=world){preparing=false;return;}
   initial.put(tile,page);var stage=control.publisher().stage(p,page.encoded());if(!stage.ok()){initial.remove(tile);preparing=false;plugin.getLogger().warning("CIM_RAW_TRIAL_STAGE_REFUSED "+stage.reason());return;}
   Bukkit.getScheduler().runTaskLater(plugin,()->{
    try{var activated=control.publisher().activate(p,tile);if(!activated.ok())throw new IllegalStateException(activated.reason());
     var cohort=new FastRawBatchPlanner.Cohort(world.getUID(),session,0,Map.of(tile,page));
     if(!control.register(p,cohort))throw new IllegalStateException("actual initial raw cohort registration");
     viewers.put(p.getUniqueId(),p);plugin.getLogger().info("CIM_RAW_TRIAL_ACTUAL_ACTIVE "+tile);
    }catch(RuntimeException refused){control.publisher().tryFallbackCurrent(p,tile);plugin.getLogger().warning("CIM_RAW_TRIAL_ACTIVATE_REFUSED "+refused);}
    finally{preparing=false;}
   },4);
  });
 }
 private void tick(){if(instance!=this)return;repairTick();control.tick();}
 private void repairTick(){
  if(repairing)return;
  for(Player p:List.copyOf(viewers.values())){
   var cohort=control.cohort(p);if(cohort==null)continue;for(var tile:cohort.active().entrySet()){
    var fast=tile.getValue();if(fast.lighting()!=FastRawBatchPlanner.Lighting.PROVISIONAL||serverTick()>=fast.provisionalDeadlineTick())continue;
    var at=tile.getKey();if(NativeLightCoordinator.rawCurrentRevisions(p.getWorld(),at.x()-2,at.z()-2)==null)continue;
    repairing=true;
    OwnerRawPaperContextSnapshot.prepare(plugin,p.getWorld(),at,cohort.sourceSession(),carrierKeys,gate).whenComplete((prepared,error)->{
     try{if(error!=null||prepared==null||!prepared.gate().eligible()||prepared.facts().size()!=1728)return;var latest=control.cohort(p);if(latest==null||latest.active().get(at)!=fast)return;
      long lr=prepared.gate().revisions().values().stream().mapToLong(OwnerRawTileGate.Revision::light).max().orElseThrow();if(lr<=fast.lightRevision())return;
      var light=new ArrayList<FastRawBatchPlanner.Light>(1728);for(int i=0;i<1728;i++){
       var fresh=prepared.facts().get(i);var prior=fast.facts().get(i);var row=prepared.gate().raw().get(i);
       if(fresh.wire()!=prior.wire()||fresh.materialWire()!=prior.materialWire()||fresh.shapeFlags()!=prior.shapeFlags()||fresh.emission()!=prior.emission()||!fresh.canonical().equals(prior.canonical())||!fresh.physical().equals(prior.physical()))return;
       light.add(new FastRawBatchPlanner.Light(row.sky(),row.block()));
      }
      var hash=NativeRawActionReceipt.sha(prepared.sourceSession()+"|"+at+"|"+prepared.gate().revisions()+"|"+prepared.gate().raw());
      var proof=new FastRawBatchPlanner.LightRepair(at,cohort.sourceSession(),fast.stateGeneration(),lr,hash,light,fast.facts());
      authorizedRepairs.add(proof);try{control.repair(p,List.of(proof));}finally{authorizedRepairs.remove(proof);}
     }finally{repairing=false;}
    });return;
   }
  }
 }
 public UUID sourceSession(World world){return sourceSessions.get(world.getUID());}
 public boolean initial(Player p,FastRawBatchPlanner.FastTilePage page){return initial.get(page.encoded().tile())==page&&exactCurrent(p,page.encoded());}
 public boolean exactCurrent(Player p,OwnerRawPagePlanner.TilePage page){
  var tile=page.tile();if(!p.isOnline()||!p.getWorld().getUID().equals(tile.world())||!page.sourceSession().equals(sourceSession(p.getWorld())))return false;
  var current=NativeLightCoordinator.rawCurrentRevisions(p.getWorld(),tile.x()-2,tile.z()-2);if(current==null||current.size()!=page.revisions().size())return false;
  for(var e:page.revisions().entrySet())if(!Objects.equals(current.get(new NativeLightCoordinator.RawColumn(e.getKey().cx(),e.getKey().cz())),e.getValue().state()))return false;return true;
 }
 public boolean exactBatch(Player p,UUID session,long sequence,List<OwnerRawPagePlanner.TilePage> pages){return session.equals(sourceSession(p.getWorld()))&&pages.stream().allMatch(page->exactCurrent(p,page));}
 public boolean cameraAndPicking(Player p){
  if(!Boolean.getBoolean("cim.rawRendererPrivateTrial")||!p.isOnline()||p.getVehicle()!=null||p.isGliding()||p.getGameMode()==GameMode.SPECTATOR)return false;
  var reach=p.getAttribute(Attribute.ENTITY_INTERACTION_RANGE);var block=p.getAttribute(Attribute.BLOCK_INTERACTION_RANGE);
  return reach!=null&&block!=null&&reach.getValue()<=6&&block.getValue()<=6;
 }
 public boolean clientLightProfile(Player p){World w=p.getWorld();return w.getEnvironment()==World.Environment.NORMAL&&w.getTime()==6000&&!w.hasStorm()&&!p.hasPotionEffect(PotionEffectType.NIGHT_VISION)&&!p.hasPotionEffect(PotionEffectType.DARKNESS)&&!p.hasPotionEffect(PotionEffectType.BLINDNESS);}
 public long serverTick(){return Bukkit.getCurrentTick();}
 public boolean unchangedCompleteLightDomain(CommittedRawDelta d,OwnerRawTileGate.Tile t){
  // Private controlled fixture admits only genuine native optical-identity
  // equality for dry Copycat / air edits. Unknown arbitrary mod semantics are
  // never certified here. The source action captured exact actual optics.
  return Boolean.getBoolean("cim.rawRendererPrivateTrial")&&d.edits().stream().allMatch(e->e.before().lightSignatureSha().equals(e.after().lightSignatureSha())&&
   (e.before().physical().copycat()||e.before().physical().kind()==CommittedRawDelta.Kind.AIR)&&
   (e.after().physical().copycat()||e.after().physical().kind()==CommittedRawDelta.Kind.AIR));
 }
 public boolean exactNativeLightRepair(FastRawBatchPlanner.LightRepair receipt){return authorizedRepairs.contains(receipt);} // actual exact native source context read
 public boolean lateLegacy(Player p,FastRawBatchPlanner.FastTilePage fast,int id,UUID uuid){return false;} // no guessed raw-only binding
 public Map<Integer,UUID> currentLegacyFallback(Player p,FastRawBatchPlanner.FastTilePage fast){
  // Exact original context fallback is mandatory. Merely keeping an old
  // display UUID is not proof of a current material/neighbor version.
  var tile=fast.encoded().tile();try{var snapshot=OwnerRawPaperContextSnapshot.capture(plugin,p.getWorld(),tile,carrierKeys.get(),gate);var out=new LinkedHashMap<Integer,UUID>();
   for(int i=0;i<1728;i++)if(tile.core(i)){var row=snapshot.base().rows().get(i);var at=tile.at(i);var id=snapshot.identities().get(at);if(id.physical()==OwnerRawContextGate.Physical.CUSTOM_FULL||id.physical()==OwnerRawContextGate.Physical.CUSTOM_COPYCAT){
    Block b=p.getWorld().getBlockAt(at.x(),at.y(),at.z());if(NativeRenderQuery.runtime(b,row.canonical())==null)return null;
    for(var d:snapshot.base().legacy().getOrDefault(at,List.of()))out.put(d.nativeId(),d.uuid());
   }}return Map.copyOf(out);
  }catch(Exception refused){return null;}
 }
}
