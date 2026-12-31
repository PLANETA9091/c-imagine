package dev.cim.f2v;
import com.google.gson.*;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.BoundingBox;
import java.nio.file.*;
import java.util.*;

public final class LiveCollisionDeployWitness extends JavaPlugin{
 @Override public void onEnable(){
  if(!Boolean.getBoolean("cim.nativeCollisionPrivateFixture")||getServer().getPort()!=25581||!Files.isRegularFile(Path.of(".cim-private-animation-wire-qa")))throw new IllegalStateException("Private witness only");
  getServer().getScheduler().runTask(this,()->{try{runWitness();getLogger().info("CIM_LIVE_COLLISION_DEPLOY_WITNESS_PASS");}catch(Throwable e){getLogger().log(java.util.logging.Level.SEVERE,"CIM_LIVE_COLLISION_DEPLOY_WITNESS_FAIL",e);}});
 }
 @SuppressWarnings("unchecked") private List<DoorCollision.Proxy> proxies(Block at)throws Exception{
  var f=CarrierCollision.class.getDeclaredField("PROXIES");f.setAccessible(true);return ((Map<Block,List<DoorCollision.Proxy>>)f.get(null)).getOrDefault(at,List.of());
 }
 @SuppressWarnings("unchecked") private List<org.bukkit.entity.Interaction> targets(Block at)throws Exception{
  var f=CarrierCollision.class.getDeclaredField("TARGETS");f.setAccessible(true);return ((Map<Block,List<org.bukkit.entity.Interaction>>)f.get(null)).getOrDefault(at,List.of());
 }
 private List<UUID> identities(Block at)throws Exception{var out=new ArrayList<UUID>();for(var p:proxies(at))out.add(p.shell().getUniqueId());return out;}
 private List<BoundingBox> boxes(JsonArray a){var out=new ArrayList<BoundingBox>();for(var v:a){var b=v.getAsJsonArray();double[] k=new double[6];for(int i=0;i<6;i++)k[i]=Double.longBitsToDouble(Long.parseUnsignedLong(b.get(i).getAsString(),16));out.add(new BoundingBox(k[0],k[1],k[2],k[3],k[4],k[5]));}return out;}
 private boolean same(BoundingBox a,BoundingBox b){return Math.abs(a.getMinX()-b.getMinX())<=1e-6&&Math.abs(a.getMinY()-b.getMinY())<=1e-6&&Math.abs(a.getMinZ()-b.getMinZ())<=1e-6&&Math.abs(a.getMaxX()-b.getMaxX())<=1e-6&&Math.abs(a.getMaxY()-b.getMaxY())<=1e-6&&Math.abs(a.getMaxZ()-b.getMaxZ())<=1e-6;}
 private void runWitness()throws Exception{
  Map<String,List<BoundingBox>> partial=new LinkedHashMap<>();List<BoundingBox> full=null;Path src=Path.of(System.getProperty("cim.nativeCollisionSourceReceipt"));
  for(String line:Files.readAllLines(src)){
   var r=JsonParser.parseString(line).getAsJsonObject();String event=r.get("event").getAsString();
   if(event.equals("native-block-commit")&&full==null){var b=boxes(r.getAsJsonObject("collisionContextless").getAsJsonArray("boxesLocalF64"));if(CarrierCollision.fullCell(b))full=b;}
   if(event.equals("scene-raw-cells"))for(var v:r.getAsJsonArray("cells")){var c=v.getAsJsonObject();String state=c.get("state").getAsString();if(state.startsWith("create:shaft[")||state.startsWith("create:depot["))partial.putIfAbsent(state,boxes(c.getAsJsonArray("collisionContextlessLocalF64")));}
  }
  if(partial.size()!=2||full==null)throw new AssertionError("Original source fixture missing");
  World w=getServer().getWorlds().getFirst();w.getChunkAt(0,0).load();int idx=0,total=0;
  for(var entry:partial.entrySet()){
   Block at=w.getBlockAt(4+3*idx++,120,4);at.setType(Material.BARRIER,false);
   try{
    var original=entry.getValue();CarrierCollision.place(at,original,false);
    var cubes=new ArrayList<BoundingBox>();for(var b:original)cubes.addAll(DoorCollision.cubes(b));
    var p=proxies(at);if(p.size()!=cubes.size()||!CarrierCollision.stored(at).equals(original)||at.getType()!=Material.LIGHT)throw new AssertionError("Live partial original collision");
    for(int i=0;i<p.size();i++)if(!same(p.get(i).shell().getBoundingBox(),cubes.get(i).clone().shift(at.getX(),at.getY(),at.getZ())))throw new AssertionError("Actual native cube mismatch");
    total+=p.size();for(var v:targets(at))if(!at.equals(CarrierCollision.ownerOf(v)))throw new AssertionError("Existing native interaction owner lost");
    if(targets(at).isEmpty())throw new AssertionError("Existing live selection targets lost");
    List<UUID> before=identities(at);CarrierCollision.place(at,original,false);if(!before.equals(identities(at)))throw new AssertionError("Unchanged source shapes pulsed proxies");
    at.setType(Material.BARRIER,false);CarrierCollision.place(at,original,false);if(!before.equals(identities(at))||at.getType()!=Material.LIGHT)throw new AssertionError("Host holder rewrite pulsed proxies");
    CarrierCollision.place(at,List.of(new BoundingBox(0,0,0,.01,1,1)),false);if(!before.equals(identities(at))||!CarrierCollision.stored(at).equals(original))throw new AssertionError("Refused source shape removed original proxies");
    CarrierCollision.place(at,full,false);if(at.getType()!=Material.BARRIER||CarrierCollision.proxyCount(at)!=0)throw new AssertionError("Exact source full cube did not restore native collision");
   }finally{CarrierCollision.remove(at);at.setType(Material.AIR,false);}
  }
  getLogger().info("actual source depot+shaft Shulker bounds verified="+total+"; unchanged and holder-rewrite UUIDs stable; exact persisted coordinates; original live selection target ownership preserved; refused thin shape retains previous; native full cell restored");
 }
}
