package dev.cim.f2v;
import org.bukkit.Bukkit;import org.bukkit.entity.Player;import org.bukkit.craftbukkit.entity.CraftPlayer;import org.bukkit.craftbukkit.CraftWorld;
import java.util.*;
import net.minecraft.core.BlockPos;import net.minecraft.core.Direction;import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.Packet;import net.minecraft.network.protocol.game.*;
import net.minecraft.server.level.ServerLevel;import net.minecraft.world.item.ItemStack;import net.minecraft.world.item.Items;
import net.minecraft.world.entity.decoration.ItemFrame;import net.minecraft.world.level.saveddata.maps.MapId;import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData.MapPatch;
import net.minecraft.world.level.material.MapColor;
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
 private final boolean electionProfile=Boolean.getBoolean("cim.rawRendererPrivateTrial")&&Boolean.getBoolean("cim.rawTrialAnchorElection")&&Boolean.getBoolean("cim.rawTrialConeAnchors")&&!single;
 private boolean electionEnabled=true;
 private static final Map<UUID,NativeFarPacketMapRelay> PRIVATE_ELECTION_VIEWERS=new HashMap<>();
 private record WireState(byte[] symbols,byte[] nativeBytes,byte[] footer){}
 record WireUpdate(List<MapPatch> patches,WireState next){}
 private final Map<MapId,WireState> wireStates=new HashMap<>();
 private static final class Palette{
  static final int[] VALUES=load();
  static int[] load(){
   var sorted=new TreeMap<Integer,Integer>();for(int i=0;i<256;i++){int c=MapColor.getColorFromPackedId(i);if((c>>>24)==255)sorted.putIfAbsent(c&0xffffff,i);}
   int[] colors=sorted.values().stream().mapToInt(Integer::intValue).limit(192).toArray();
   var rgb=java.nio.ByteBuffer.allocate(192*4);sorted.keySet().stream().limit(192).forEach(rgb::putInt);
   try{if(colors.length!=192||!HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(rgb.array())).equals(OwnerRawPagePlanner.STOCK_MAP_RGB_SHA))throw new IllegalStateException("wire palette identity");}catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}
   return colors;
  }
 }
 private byte[] footer(byte[] symbols,Vec3 center){
  if(!electionProfile||!electionEnabled)return null;
  try {return RawAnchorCenterFooter.encode(symbols,new RawAnchorCenterFooter.Center((int)center.x,(int)center.y,(int)center.z)).map(f->RawAnchorCenterFooter.toNativeMapPatch(f,i->Palette.VALUES[i])).orElse(null);}
  catch(RuntimeException unsupported){return null;}
 }
 private static MapPatch patchFooter(byte[] bytes){return new MapPatch(RawAnchorCenterFooter.PATCH_X,RawAnchorCenterFooter.PATCH_Y,RawAnchorCenterFooter.SIZE,1,bytes.clone());}
 private static boolean coversFooter(MapPatch p){return p!=null&&p.startY()<=RawAnchorCenterFooter.PATCH_Y&&p.startY()+p.height()>RawAnchorCenterFooter.PATCH_Y&&p.startX()<=RawAnchorCenterFooter.PATCH_X&&p.startX()+p.width()>=RawAnchorCenterFooter.PATCH_X+RawAnchorCenterFooter.SIZE;}
 private WireUpdate prepareAt(MapId map,byte[] symbols,byte[] canonical,MapPatch diff,Vec3 center){
  if(!electionProfile)return new WireUpdate(diff==null?List.of():List.of(diff),null);
  if(symbols.length!=16384||canonical.length!=16384)throw new IllegalArgumentException("wire page extent");
  var prior=wireStates.get(map);byte[] next=footer(symbols,center),previous=prior==null?null:prior.footer;
  var patches=new ArrayList<MapPatch>();
  if(diff!=null){
    byte[] data=next==null?diff.mapColors():RawAnchorCenterFooter.overlayExistingPatch(diff.startX(),diff.startY(),diff.width(),diff.height(),diff.mapColors(),next).orElse(diff.mapColors());
    patches.add(data==diff.mapColors()?diff:new MapPatch(diff.startX(),diff.startY(),diff.width(),diff.height(),data));
  }
  if(!Arrays.equals(previous,next)&&!coversFooter(diff)){
    if(next!=null)patches.add(patchFooter(next));
    else if(previous!=null)patches.add(patchFooter(Arrays.copyOfRange(canonical,RawAnchorCenterFooter.OFFSET,RawAnchorCenterFooter.OFFSET+RawAnchorCenterFooter.SIZE)));
  }
  return new WireUpdate(List.copyOf(patches),new WireState(symbols.clone(),canonical.clone(),next));
 }
 WireUpdate prepareWire(MapId map,byte[] symbols,byte[] nativeBytes,MapPatch diff){main();return prepareAt(map,symbols,nativeBytes,diff,anchor);}
 void commitWire(MapId map,WireUpdate prepared){
  main();if(prepared.next!=null){
   var prior=wireStates.put(map,prepared.next);
   if(prior==null||!Arrays.equals(prior.footer,prepared.next.footer))System.out.println("CIM_RAW_ANCHOR_FOOTER map="+map.id()+" certified="+(prepared.next.footer!=null)+" center="+anchor);
  }
 }
 List<MapPatch> retireWire(MapId map,byte[] canonical,MapPatch diff){
  main();var s=wireStates.get(map);var out=new ArrayList<MapPatch>();if(diff!=null)out.add(diff);
  if(s!=null&&s.footer!=null&&!coversFooter(diff))out.add(patchFooter(Arrays.copyOfRange(canonical,RawAnchorCenterFooter.OFFSET,RawAnchorCenterFooter.OFFSET+RawAnchorCenterFooter.SIZE)));
  return List.copyOf(out);
 }
 private static ClientboundMapItemDataPacket wirePacket(MapId map,MapPatch patch){return NativeRawTilePublisher.packet(map,patch);}

 NativeFarPacketMapRelay(Player player){main();this.player=player;level=((CraftWorld)player.getWorld()).getHandle();world=player.getWorld().getUID();anchor=quantized(eye());anchorDirection=direction();if(electionProfile&&player.getName().equals("cimviewer"))PRIVATE_ELECTION_VIEWERS.put(player.getUniqueId(),this);}
 static boolean setElectionForPrivateViewer(boolean enabled){
  main();Player p=Bukkit.getPlayerExact("cimviewer");if(p==null)return false;
  var relay=PRIVATE_ELECTION_VIEWERS.get(p.getUniqueId());return relay!=null&&relay.player==p&&relay.toggleElection(enabled);
 }
 private boolean toggleElection(boolean enabled){
  if(!electionProfile||!current()||maps.isEmpty()||!NativePackSingleLedger.rawReady(player))return false;
  if(electionEnabled==enabled)return true;
  boolean before=electionEnabled;electionEnabled=enabled;
  try{
   var packets=new ArrayList<Packet<? super ClientGamePacketListener>>();var updated=new LinkedHashMap<MapId,WireUpdate>();
   for(var m:maps.keySet()){
    var old=wireStates.get(m);if(old==null)throw new IllegalStateException("wire state missing");
    var u=prepareAt(m,old.symbols,old.nativeBytes,null,anchor);
    for(var patch:u.patches)packets.add(wirePacket(m,patch));updated.put(m,u);
   }
   if(!packets.isEmpty())((CraftPlayer)player).getHandle().connection.send(new ClientboundBundlePacket(packets));
   for(var e:updated.entrySet())commitWire(e.getKey(),e.getValue());
   System.out.println("CIM_RAW_ANCHOR_ELECTION_TOGGLE "+enabled+" maps="+updated.size());return true;
  }catch(RuntimeException refused){electionEnabled=before;return false;}
 }
 private static void main(){if(!Bukkit.isPrimaryThread())throw new IllegalStateException("packet-only relay main thread");}
 private static Vec3 quantized(Vec3 q){return new Vec3(Math.rint(q.x),Math.rint(q.y),Math.rint(q.z));}
 private Vec3 eye(){var l=player.getEyeLocation();return new Vec3(l.getX(),l.getY(),l.getZ());}
 private Vec3 direction(){var v=player.getEyeLocation().getDirection();return new Vec3(v.getX(),v.getY(),v.getZ()).normalize();}
 private boolean current(){return player.isOnline()&&player.getWorld().getUID().equals(world);}
 private static List<BlockPos> positions(Vec3 center){
  var out=new ArrayList<BlockPos>(ANCHORS);var seen=new HashSet<BlockPos>();double g=Math.PI*(3-Math.sqrt(5));
  // The actual proof anchors are quantized relative to a fixed center.
  int ax=(int)Math.floor(center.x),ay=(int)Math.floor(center.y),az=(int)Math.floor(center.z);
  if(Boolean.getBoolean("cim.rawRendererPrivateTrial")&&Boolean.getBoolean("cim.rawTrialConeAnchors")){
   for(int i=0;i<80;i++){double y=1-2*(i+.5)/80,r=Math.sqrt(1-y*y),a=i*g;
    Vec3 v=new Vec3(Math.cos(a)*r,y,Math.sin(a)*r);
    var pos=new BlockPos(ax+(int)Math.floor(RADIUS*v.x),ay+(int)Math.floor(RADIUS*v.y),az+(int)Math.floor(RADIUS*v.z));
    if(!seen.add(pos))throw new IllegalStateException("duplicate cone frame anchor");out.add(pos);
   }return List.copyOf(out);
  }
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
 boolean addStaged(MapId map,byte[] symbols,byte[] canonical,MapPatch patch){
  main();if(!current()||maps.containsKey(map)||maps.size()>=MAX_TILES)return false;
  var wire=prepareWire(map,symbols,canonical,patch);var packets=new ArrayList<Packet<? super ClientGamePacketListener>>();
  for(var p:wire.patches)packets.add(wirePacket(map,p));
  Binding b=build(map,anchor,packets);
  ((CraftPlayer)player).getHandle().connection.send(new ClientboundBundlePacket(packets));
  maps.put(map,b);commitWire(map,wire);return true;
 }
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
  var updatedWire=new LinkedHashMap<MapId,WireUpdate>();
  for(var m:maps.keySet()){
   var old=wireStates.get(m);if(old==null)continue;var u=prepareAt(m,old.symbols,old.nativeBytes,null,now);
   for(var patch:u.patches)packets.add(wirePacket(m,patch));updatedWire.put(m,u);
  }
  var rebuilt=new LinkedHashMap<MapId,Binding>();for(var m:maps.keySet())rebuilt.put(m,build(m,now,packets));
  ((CraftPlayer)player).getHandle().connection.send(new ClientboundBundlePacket(packets));maps.clear();maps.putAll(rebuilt);anchor=now;anchorDirection=direction();for(var e:updatedWire.entrySet())commitWire(e.getKey(),e.getValue());return true;
 }
 boolean contains(MapId id){return maps.containsKey(id);}
 int frames(){return maps.values().stream().mapToInt(v->v.frames.size()).sum();}
 boolean noPhysicalEntities(){return maps.values().stream().flatMap(v->v.frames.stream()).allMatch(f->level.getEntity(f.getId())==null);}
 double minActualReachDistance(){Vec3 p=eye();return maps.values().stream().flatMap(v->v.frames.stream()).mapToDouble(f->distance(f,p)).min().orElse(Double.POSITIVE_INFINITY);}
 int[] removeIds(MapId map){main();wireStates.remove(map);Binding b=maps.remove(map);return b==null?new int[0]:b.frames.stream().mapToInt(ItemFrame::getId).toArray();}
 @Override public void close(){main();int[] ids=maps.values().stream().flatMap(v->v.frames.stream()).mapToInt(ItemFrame::getId).toArray();if(current()&&ids.length>0)((CraftPlayer)player).getHandle().connection.send(new ClientboundRemoveEntitiesPacket(ids));maps.clear();wireStates.clear();PRIVATE_ELECTION_VIEWERS.remove(player.getUniqueId(),this);}
}
