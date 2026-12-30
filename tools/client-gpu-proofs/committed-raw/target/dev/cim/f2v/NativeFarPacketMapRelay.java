package dev.cim.f2v;
import org.bukkit.Bukkit;import org.bukkit.entity.Player;import org.bukkit.craftbukkit.entity.CraftPlayer;import org.bukkit.craftbukkit.CraftWorld;
import java.util.*;
import net.minecraft.core.BlockPos;import net.minecraft.core.Direction;import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.Packet;import net.minecraft.network.protocol.game.*;
import net.minecraft.server.level.ServerLevel;import net.minecraft.world.item.ItemStack;import net.minecraft.world.item.Items;
import net.minecraft.world.entity.decoration.ItemFrame;import net.minecraft.world.level.saveddata.maps.MapId;import net.minecraft.world.phys.Vec3;
/** Private candidate: actual vanilla map entities delivered as packets ONLY,
 * well outside player/entity interaction reach. No added server world entity,
 * collision, tracker or saved entity. Initial far-frustum CPU proof passed
 * 100k actual native views for the 80-anchor normal FOV 30–110 profile.
 * Actual stock-client packet/picking integration is still a mandatory gate. */
final class NativeFarPacketMapRelay implements AutoCloseable{
 static final int ANCHORS=26,MAX_TILES=4;
 static final double RADIUS=18,MAX_EYE_DRIFT=2;
 private record Binding(MapId map,List<ItemFrame> frames){}
 private final Player player;private final ServerLevel level;private final UUID world;
 private final Map<MapId,Binding> maps=new LinkedHashMap<>();
 private Vec3 anchor;
 private final boolean single=Boolean.getBoolean("cim.rawRendererPrivateTrial")&&Boolean.getBoolean("cim.rawTrialSingleAnchor");
 private Vec3 anchorDirection;
 NativeFarPacketMapRelay(Player player){main();this.player=player;level=((CraftWorld)player.getWorld()).getHandle();world=player.getWorld().getUID();anchor=quantized(eye());anchorDirection=direction();}
 private static void main(){if(!Bukkit.isPrimaryThread())throw new IllegalStateException("packet-only relay main thread");}
 private static Vec3 quantized(Vec3 q){return new Vec3(Math.rint(q.x),Math.rint(q.y),Math.rint(q.z));}
 private Vec3 eye(){var l=player.getEyeLocation();return new Vec3(l.getX(),l.getY(),l.getZ());}
 private Vec3 direction(){var v=player.getEyeLocation().getDirection();return new Vec3(v.getX(),v.getY(),v.getZ()).normalize();}
 private boolean current(){return player.isOnline()&&player.getWorld().getUID().equals(world);}
 private static List<BlockPos> positions(Vec3 center){
  var out=new ArrayList<BlockPos>(ANCHORS);var seen=new HashSet<BlockPos>();double g=Math.PI*(3-Math.sqrt(5));
  // The actual proof anchors are quantized relative to a fixed center.
  int ax=(int)Math.floor(center.x),ay=(int)Math.floor(center.y),az=(int)Math.floor(center.z);
  for(int x=-1;x<=1;x++)for(int y=-1;y<=1;y++)for(int z=-1;z<=1;z++)if(x!=0||y!=0||z!=0){
   Vec3 v=new Vec3(x,y,z).normalize();var p=new BlockPos(ax+(int)Math.floor(RADIUS*v.x),ay+(int)Math.floor(RADIUS*v.y),az+(int)Math.floor(RADIUS*v.z));
   if(!seen.add(p))throw new IllegalStateException("duplicate far frame anchor");out.add(p);
  }return List.copyOf(out);
 }
 private static double distance(ItemFrame frame,Vec3 p){
  var b=frame.getBoundingBox();double dx=Math.max(0,Math.max(b.minX-p.x,p.x-b.maxX)),dy=Math.max(0,Math.max(b.minY-p.y,p.y-b.maxY)),dz=Math.max(0,Math.max(b.minZ-p.z,p.z-b.maxZ));return Math.sqrt(dx*dx+dy*dy+dz*dz);
 }
 private Binding build(MapId map,Vec3 center,List<Packet<? super ClientGamePacketListener>> out){
  if(!current())throw new IllegalStateException("stale far relay viewer");
  var stack=new ItemStack(Items.FILLED_MAP);stack.set(DataComponents.MAP_ID,map);
  var frames=new ArrayList<ItemFrame>(ANCHORS);
  var choices=positions(center);if(single){Vec3 look=direction();choices=List.of(choices.stream().max(Comparator.comparingDouble(p->new Vec3(p.getX()+.5-center.x,p.getY()+.5-center.y,p.getZ()+.5-center.z).normalize().dot(look))).orElseThrow());}
  for(BlockPos pos:choices){
   // Never call level.addFreshEntity, start tracking, or insert frame into a
   // chunk. The original constructor allocates an unused native entity ID.
   var f=new ItemFrame(level,pos,Direction.SOUTH);f.fixed=true;f.persist=false;f.setInvisible(true);f.setNoGravity(true);f.setSilent(true);f.setItem(stack.copy(),false);f.setRotation(0);
   if(level.getEntity(f.getId())!=null||distance(f,center)<12)throw new IllegalStateException("physical frame ID or reach exclusion");
   frames.add(f);
   // Exact native ItemFrame.getAddEntityPacket code path.
   out.add(f.getAddEntityPacket(null));
   var data=f.getEntityData().getNonDefaultValues();if(data==null||data.isEmpty())throw new IllegalStateException("missing native map/invisible frame metadata");
   out.add(new ClientboundSetEntityDataPacket(f.getId(),data));
  }
  return new Binding(map,List.copyOf(frames));
 }
 /** Caller must first prove actual stable pack and native camera profile.
  * Caller sends completed transparent map data before spawn bundle. */
 boolean add(MapId map){
  main();if(!current()||maps.containsKey(map)||maps.size()>=MAX_TILES)return false;
  var packets=new ArrayList<Packet<? super ClientGamePacketListener>>();
  Binding b=build(map,anchor,packets);((CraftPlayer)player).getHandle().connection.send(new ClientboundBundlePacket(packets));maps.put(map,b);return true;
 }
 /** Reanchor only after observed server eye leaves the tested local envelope.
  * Send removals and new exact native spawn/metadata in ONE bundle, reuse MapId. */
 boolean updateAnchor(){
  main();if(!current())return false;Vec3 now=eye();if(now.distanceTo(anchor)<=1.25&&(!single||direction().dot(anchorDirection)>.985))return true;
  now=quantized(now);if(maps.isEmpty()){anchor=now;return true;}
  var packets=new ArrayList<Packet<? super ClientGamePacketListener>>();
  int[] remove=maps.values().stream().flatMap(v->v.frames.stream()).mapToInt(ItemFrame::getId).toArray();packets.add(new ClientboundRemoveEntitiesPacket(remove));
  var rebuilt=new LinkedHashMap<MapId,Binding>();for(var m:maps.keySet())rebuilt.put(m,build(m,now,packets));
  ((CraftPlayer)player).getHandle().connection.send(new ClientboundBundlePacket(packets));maps.clear();maps.putAll(rebuilt);anchor=now;anchorDirection=direction();return true;
 }
 boolean contains(MapId id){return maps.containsKey(id);}
 int frames(){return maps.values().stream().mapToInt(v->v.frames.size()).sum();}
 boolean noPhysicalEntities(){return maps.values().stream().flatMap(v->v.frames.stream()).allMatch(f->level.getEntity(f.getId())==null);}
 double minActualReachDistance(){Vec3 p=eye();return maps.values().stream().flatMap(v->v.frames.stream()).mapToDouble(f->distance(f,p)).min().orElse(Double.POSITIVE_INFINITY);}
 int[] removeIds(MapId map){main();Binding b=maps.remove(map);return b==null?new int[0]:b.frames.stream().mapToInt(ItemFrame::getId).toArray();}
 @Override public void close(){main();int[] ids=maps.values().stream().flatMap(v->v.frames.stream()).mapToInt(ItemFrame::getId).toArray();if(current()&&ids.length>0)((CraftPlayer)player).getHandle().connection.send(new ClientboundRemoveEntitiesPacket(ids));maps.clear();}
}
