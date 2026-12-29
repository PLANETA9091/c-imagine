package dev.cim.proof;
import org.bukkit.*;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import java.util.*;
import java.util.function.Function;
/** Private actual embedded source/target projection and ordering test; no public gameplay hook. */
public final class TargetOcclusionAutoProof extends JavaPlugin {
 record Pos(int x,int y,int z){}
 private record Projection(long revision,String state){}
 private final Map<Pos,Projection> projected=new HashMap<>();
 private UUID viewer,world;
 private long lastRev=-1;
 private BlockData alias;
 private boolean reportedWaiting;
 @Override public void onEnable(){
  if(!Boolean.getBoolean("cim.nativeOcclusionCertificateProof"))return;
  alias=Bukkit.createBlockData("minecraft:note_block[instrument=harp,note=24,powered=false]");
  Bukkit.getScheduler().runTaskTimer(this,this::step,1,5);
 }
 @SuppressWarnings("unchecked") private Map<String,Object> receipt(Player player,int x,int z){
  Object raw=System.getProperties().get("cim.native.occlusion.current");
  if(!(raw instanceof Function<?,?> f))return Map.of();
  return ((Function<Object[],Map<String,Object>>)f).apply(new Object[]{player,x,z});
 }
 @SuppressWarnings("unchecked") private int republish(Player player,int x,int z){
  Object raw=System.getProperties().get("cim.native.light.republish");
  return raw instanceof Function<?,?> f?((Function<Object[],Integer>)f).apply(new Object[]{player,x,z}):0;
 }
 @SuppressWarnings("unchecked") private int bundle(Player player,int x,int z,long rev){
  Object raw=System.getProperties().get("cim.native.occlusion.bundle");
  return raw instanceof Function<?,?> f?((Function<Object[],Integer>)f).apply(new Object[]{player,x,z,rev}):0;
 }
 private boolean unchangedStaticMarker(Player player,Pos pos,Projection prior){
  var block=player.getWorld().getBlockAt(pos.x,pos.y,pos.z);
  if(block.getType()!=Material.BARRIER)return false;
  var pdc=block.getChunk().getPersistentDataContainer();String key=pos.x+"_"+pos.y+"_"+pos.z;
  String state=pdc.get(Objects.requireNonNull(NamespacedKey.fromString("cim-gallery:bs_"+key)),org.bukkit.persistence.PersistentDataType.STRING);
  String marker=pdc.get(Objects.requireNonNull(NamespacedKey.fromString("cim:disp_"+key)),org.bukkit.persistence.PersistentDataType.STRING);
  if(!prior.state.equals(state)||marker==null)return false;
  int i=state.indexOf('[');String id=i<0?state:state.substring(0,i);
  return id.equals(marker.split("\\|",2)[0]);
 }
 private void step(){
  Player p=Bukkit.getPlayerExact("cimviewer");
  if(p==null||!p.isOnline()){projected.clear();viewer=world=null;lastRev=-1;return;}
  if(!Objects.equals(viewer,p.getUniqueId())||!Objects.equals(world,p.getWorld().getUID())){
   projected.clear();viewer=p.getUniqueId();world=p.getWorld().getUID();lastRev=-1;
  }
  int cx=Integer.getInteger("cim.nativeOcclusionCertificateProof.chunkX",20),cz=Integer.getInteger("cim.nativeOcclusionCertificateProof.chunkZ",20);
  if(!p.getWorld().isChunkLoaded(cx,cz)||!p.isChunkSent(p.getWorld().getChunkAt(cx,cz)))return;
  var r=receipt(p,cx,cz);
  if(r.isEmpty()){
   if(!reportedWaiting){reportedWaiting=true;getLogger().info("CIM AUTO source current certificate not published");}
   for(var it=projected.entrySet().iterator();it.hasNext();){var entry=it.next();var pos=entry.getKey();
    // Geometry certificate is static and can remain while light is pending,
    // ONLY while the exact live original marker and physical barrier match.
    if(Boolean.getBoolean("cim.nativeSourceLightingHoldProof")&&unchangedStaticMarker(p,pos,entry.getValue()))continue;
    var b=p.getWorld().getBlockAt(pos.x,pos.y,pos.z);p.sendBlockChange(b.getLocation(),b.getBlockData());it.remove();getLogger().info("CIM AUTO stale certificate revoked "+pos);
   }return;
  }
  if(!Objects.equals(r.get("viewer"),viewer)||!Objects.equals(r.get("world"),world)||!Objects.equals(r.get("cx"),cx)||!Objects.equals(r.get("cz"),cz))return;
  long revision=(long)r.get("revision");if(revision<lastRev)return;lastRev=revision;
  @SuppressWarnings("unchecked") var cells=(List<Map<String,Object>>)r.get("cells");
  Set<Pos> next=new HashSet<>();
  if(Boolean.getBoolean("cim.nativeOcclusionBundleProof")){
    boolean needed=false;
    for(var c:cells){var pos=new Pos((int)c.get("x"),(int)c.get("y"),(int)c.get("z"));if(pos.x>>4!=cx||pos.z>>4!=cz)continue;next.add(pos);
      if(projected.get(pos)==null||projected.get(pos).revision()!=revision)needed=true;
    }
    if(needed&&!next.isEmpty()){
      int sent=bundle(p,cx,cz,revision);
      if(sent>0){for(var c:cells){var pos=new Pos((int)c.get("x"),(int)c.get("y"),(int)c.get("z"));if(next.contains(pos))projected.put(pos,new Projection(revision,(String)c.get("state")));}getLogger().info("CIM AUTO one native ordered bundle fields="+sent+" revision="+revision+" cells="+next.size());}
    }
  }else
  for(var c:cells){
   var pos=new Pos((int)c.get("x"),(int)c.get("y"),(int)c.get("z"));
   if(pos.x>>4!=cx||pos.z>>4!=cz)continue;next.add(pos);
   var block=p.getWorld().getBlockAt(pos.x,pos.y,pos.z);
   if(block.getType()!=Material.BARRIER||(projected.get(pos)!=null&&projected.get(pos).revision()==revision))continue;
   p.sendBlockChange(block.getLocation(),alias);
   projected.put(pos,new Projection(revision,(String)c.get("state")));
   getLogger().info("CIM AUTO projected exact current source revision="+revision+" "+pos+" source="+c.get("state")+" physical="+block.getType()+" sourceEmission="+c.get("nativeEmission"));
   // Republish only the same validated source revision after client update.
   Bukkit.getScheduler().runTaskLater(this,()->{
    if(!p.isOnline()||!Objects.equals(p.getWorld().getUID(),world)||(projected.get(pos)==null||projected.get(pos).revision()!=revision))return;
    var check=receipt(p,cx,cz);
    if(!Objects.equals(check.get("revision"),revision))return;
    int sent=republish(p,cx,cz);getLogger().info("CIM AUTO exact matching source fields after projection="+sent+" revision="+revision);
   },20);
  }
  for(var it=projected.entrySet().iterator();it.hasNext();){
   var e=it.next();if(next.contains(e.getKey()))continue;
   var pos=e.getKey();var block=p.getWorld().getBlockAt(pos.x,pos.y,pos.z);
   p.sendBlockChange(block.getLocation(),block.getBlockData());it.remove();
   getLogger().info("CIM AUTO revoked "+pos+" real physical="+block.getType()+" revision="+revision);
  }
 }
}
