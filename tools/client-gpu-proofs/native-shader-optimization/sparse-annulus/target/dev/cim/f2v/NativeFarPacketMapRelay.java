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
 private static final String TRACE="cim-private-raw-input-trace";
 private void installTrace(){
  if(!Boolean.getBoolean("cim.rawRendererPrivateTrial")||!Boolean.getBoolean("cim.rawTrialInputTiming")||!player.getName().equals("cimviewer"))return;
  var channel=((CraftPlayer)player).getHandle().connection.connection.channel;
  channel.eventLoop().execute(()->{if(channel.pipeline().get(TRACE)!=null)return;channel.pipeline().addBefore("packet_handler",TRACE,new io.netty.channel.ChannelInboundHandlerAdapter(){
    @Override public void channelRead(io.netty.channel.ChannelHandlerContext ctx,Object msg)throws Exception{
     if(msg instanceof ServerboundUseItemOnPacket u)System.out.println("CIM_RAW_INPUT_TRACE type=use seq="+u.sequence()+" at="+u.hitResult().getBlockPos()+" receivedMs="+System.currentTimeMillis());
     else if(msg instanceof ServerboundInteractPacket||msg instanceof ServerboundUseItemPacket||msg.getClass().getSimpleName().contains("Swing"))System.out.println("CIM_RAW_INPUT_TRACE type="+msg.getClass().getSimpleName()+" receivedMs="+System.currentTimeMillis());
     else if(msg instanceof ServerboundPlayerActionPacket a&&(a.getAction()==ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK||a.getAction()==ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK))System.out.println("CIM_RAW_INPUT_TRACE type="+a.getAction()+" seq="+a.getSequence()+" at="+a.getPos()+" receivedMs="+System.currentTimeMillis());
     super.channelRead(ctx,msg);
    }
  });});
 }
 private void removeTrace(){
  var channel=((CraftPlayer)player).getHandle().connection.connection.channel;
  channel.eventLoop().execute(()->{if(channel.pipeline().get(TRACE)!=null)channel.pipeline().remove(TRACE);});
 }

 private final boolean electionProfile=Boolean.getBoolean("cim.rawRendererPrivateTrial")&&Boolean.getBoolean("cim.rawTrialAnchorElection")&&Boolean.getBoolean("cim.rawTrialConeAnchors")&&!single;
 private boolean electionEnabled=true;
 private static final Map<UUID,NativeFarPacketMapRelay> PRIVATE_ELECTION_VIEWERS=new HashMap<>();
 private record WireState(byte[] symbols,byte[] nativeBytes,byte[] footer){}
 record WireUpdate(List<MapPatch> patches,WireState next,RouteUpdate route){WireUpdate(List<MapPatch> p,WireState n){this(p,n,null);}}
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
 WireUpdate prepareWire(MapId map,byte[] symbols,byte[] nativeBytes,MapPatch diff){main();boolean resume=suspended.contains(map);return prepareRouted(map,symbols,nativeBytes,diff,resume?quantized(eye()):anchor,resume,false);}
 void commitWire(MapId map,WireUpdate prepared){
  main();commitRoute(map,prepared);if(prepared.next!=null){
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
 interface ExtraMaps {MapId acquire(); void sync(MapId id,byte[] canonical); void release(MapId id);}
 private ExtraMaps extraMaps;
 void extraMaps(ExtraMaps a){main();if(extraMaps!=null)throw new IllegalStateException("piece allocator already installed");extraMaps=Objects.requireNonNull(a);}
 private final boolean sparseFaces=Boolean.getBoolean("cim.rawRendererPrivateTrial")&&Boolean.getBoolean("cim.rawTrialSparseFaces")&&electionProfile;
 private record FaceRoute(RawFaceCarrierPlan.Plan plan,Map<RawFaceCarrierPlan.Face,ItemFrame> faces,Map<Integer,MapId> pieces){}
 private record RouteUpdate(List<Packet<? super ClientGamePacketListener>> packets,Binding binding,FaceRoute faceRoute,List<MapId> acquired,List<MapId> retired,int[] newIds){}
 private final Map<MapId,FaceRoute> directRoutes=new LinkedHashMap<>();
 private final Map<MapId,WireUpdate> pendingRoutes=new LinkedHashMap<>();
 private final Set<MapId> suspended=new LinkedHashSet<>();
 private record RouteEye(Vec3 position,double reach,boolean ordinary){}
 private RouteEye lastRouteEye;
 private RouteEye routeEye(){
  var p=((CraftPlayer)player).getHandle();double reach=Math.max(p.blockInteractionRange(),p.entityInteractionRange());
  boolean ordinary=current()&&player.getGameMode()!=org.bukkit.GameMode.SPECTATOR&&!player.isInsideVehicle()&&!player.isFlying()&&!player.isGliding()&&!player.isRiptiding();
  return new RouteEye(eye(),reach,ordinary);
 }
 private RawFaceCarrierPlan.Plan facePlan(byte[] symbols,boolean wasDirect,boolean forceRaw){
  if(forceRaw||!sparseFaces||!electionEnabled||extraMaps==null||!player.getName().equals("cimviewer")||!NativePackSingleLedger.rawReady(player))return null;
  var e=routeEye();var p=e.position;return RawFaceCarrierPlan.choose(symbols,new RawFaceCarrierPlan.Eye(p.x,p.y,p.z,e.reach,e.ordinary),wasDirect);
 }
 private static boolean wantsFaces(RawFaceCarrierPlan.Plan p){return p!=null&&p.direct();}
 private static int[] ids(Collection<ItemFrame> frames){return frames.stream().mapToInt(ItemFrame::getId).toArray();}
 private static void removeTo(List<Packet<? super ClientGamePacketListener>> packets,Collection<ItemFrame> frames){if(!frames.isEmpty())packets.add(new ClientboundRemoveEntitiesPacket(ids(frames)));}
 private static MapPatch full(byte[] bytes){return new MapPatch(0,0,128,128,bytes.clone());}
 private static MapPatch activation(byte[] canonical){return new MapPatch(15,1,1,1,new byte[]{canonical[143]});}
 private static byte[] hidden(byte[] canonical){byte[] b=canonical.clone();b[143]=(byte)Palette.VALUES[0];return b;}
 private byte[] pieceFooter(byte[] symbols,int piece){return RawFacePieceFooter.toNativeMapPatch(RawFacePieceFooter.encode(symbols,piece).orElseThrow(),i->Palette.VALUES[i]);}
 private static byte[] overlay(byte[] canonical,byte[] footer,int start){byte[] out=canonical.clone();if(footer!=null)System.arraycopy(footer,0,out,start,footer.length);return out;}
 private ItemFrame createFace(MapId id,RawFaceCarrierPlan.Face spec,List<Packet<? super ClientGamePacketListener>> out){
  if(!current())throw new IllegalStateException("stale face viewer");var f=new ItemFrame(level,new BlockPos(spec.x(),spec.y(),spec.z()),Direction.values()[spec.direction()]);
  f.fixed=true;f.persist=false;f.setInvisible(true);f.setNoGravity(true);f.setSilent(true);f.setRotation(0);
  var item=new ItemStack(Items.FILLED_MAP);item.set(DataComponents.MAP_ID,id);f.setItem(item,false);
  var e=routeEye();double d=distance(f,e.position);if(!e.ordinary||d<12||d<=e.reach+1.25||level.getEntity(f.getId())!=null)throw new IllegalStateException("direct ItemFrame reach/physical exclusion");
  out.add(f.getAddEntityPacket(null));var metadata=f.getEntityData().getNonDefaultValues();if(metadata==null||metadata.isEmpty())throw new IllegalStateException("missing native face metadata");out.add(new ClientboundSetEntityDataPacket(f.getId(),metadata));return f;
 }
 private WireUpdate appendRoute(MapId map,WireState state,List<Packet<? super ClientGamePacketListener>> packets,Binding b,FaceRoute route,List<MapId> acquired,List<MapId> retired,int[] newIds){
  var next=new WireUpdate(List.of(),state,new RouteUpdate(List.copyOf(packets),b,route,List.copyOf(acquired),List.copyOf(retired),newIds.clone()));
  if(pendingRoutes.putIfAbsent(map,next)!=null)throw new IllegalStateException("pending carrier route not committed");return next;
 }
 private WireUpdate prepareFace(MapId map,byte[] symbols,byte[] canonical,MapPatch diff,RawFaceCarrierPlan.Plan desired){
  if(pendingRoutes.containsKey(map))throw new IllegalStateException("carrier route already pending");
  var before=directRoutes.get(map);var old=maps.get(map);var packets=new ArrayList<Packet<? super ClientGamePacketListener>>();var spawn=new ArrayList<Packet<? super ClientGamePacketListener>>();var activations=new ArrayList<Packet<? super ClientGamePacketListener>>();
  var acquired=new ArrayList<MapId>();var retired=new ArrayList<MapId>();var newFrames=new ArrayList<ItemFrame>();var nextPieces=new TreeMap<Integer,MapId>();var nextFaces=new LinkedHashMap<RawFaceCarrierPlan.Face,ItemFrame>();
  try{
   if(before==null){if(old!=null)removeTo(packets,old.frames);}else{var remove=new ArrayList<ItemFrame>();for(var e:before.faces.entrySet())if(!desired.faces().contains(e.getKey()))remove.add(e.getValue());removeTo(packets,remove);}
   for(int piece:desired.pieces()){
    MapId id=piece==0?map:before==null?null:before.pieces.get(piece);boolean fresh=before==null||!before.pieces.containsKey(piece);
    if(id==null){id=extraMaps.acquire();acquired.add(id);fresh=true;}nextPieces.put(piece,id);if(piece!=0)extraMaps.sync(id,canonical);
    byte[] stamp=pieceFooter(symbols,piece);
    if(fresh){byte[] stage=hidden(canonical);packets.add(wirePacket(id,full(overlay(stage,stamp,RawFacePieceFooter.OFFSET))));if(stage[143]!=canonical[143])activations.add(wirePacket(id,activation(canonical)));}
    else if(diff!=null){byte[] data=RawFacePieceFooter.overlayExistingPatch(diff.startX(),diff.startY(),diff.width(),diff.height(),diff.mapColors(),stamp).orElse(diff.mapColors());packets.add(wirePacket(id,data==diff.mapColors()?diff:new MapPatch(diff.startX(),diff.startY(),diff.width(),diff.height(),data)));}
   }
   if(before!=null)for(var e:before.pieces.entrySet())if(e.getKey()!=0&&!nextPieces.containsKey(e.getKey())){var b=hidden(canonical);extraMaps.sync(e.getValue(),b);packets.add(wirePacket(e.getValue(),full(b)));retired.add(e.getValue());}
   for(var key:desired.faces()){
    ItemFrame frame=before==null?null:before.faces.get(key);if(frame==null){frame=createFace(nextPieces.get(key.piece()),key,spawn);newFrames.add(frame);}
    // Revalidate retained real local hitboxes at every publication, not just creation.
    var e=routeEye();if(!e.ordinary||distance(frame,e.position)<12||distance(frame,e.position)<=e.reach+1.25||level.getEntity(frame.getId())!=null)throw new IllegalStateException("retained face reach exclusion");nextFaces.put(key,frame);
   }
   packets.addAll(spawn);packets.addAll(activations);
   return appendRoute(map,new WireState(symbols.clone(),canonical.clone(),null),packets,new Binding(map,List.copyOf(nextFaces.values())),new FaceRoute(desired,Map.copyOf(nextFaces),Map.copyOf(nextPieces)),acquired,retired,ids(newFrames));
  }catch(RuntimeException refused){for(var id:acquired)try{extraMaps.release(id);}catch(RuntimeException ignored){}throw refused;}
 }
 private WireUpdate prepareRawTransition(MapId map,byte[] symbols,byte[] canonical,MapPatch diff,Vec3 center,boolean rebuild){
  var old=maps.get(map);var before=directRoutes.get(map);
  if(before==null&&old!=null&&!rebuild)return prepareAt(map,symbols,canonical,diff,center);
  if(pendingRoutes.containsKey(map))throw new IllegalStateException("carrier route already pending");
  var packets=new ArrayList<Packet<? super ClientGamePacketListener>>();var retired=new ArrayList<MapId>();if(old!=null)removeTo(packets,old.frames);
  WireState state;
  if(before!=null){
   // Clear the direct piece footer by sending an independent complete canonical page.
   byte[] stamp=footer(symbols,center),stage=hidden(canonical);packets.add(wirePacket(map,full(overlay(stage,stamp,RawAnchorCenterFooter.OFFSET))));
   for(var e:before.pieces.entrySet())if(e.getKey()!=0){extraMaps.sync(e.getValue(),stage);packets.add(wirePacket(e.getValue(),full(stage)));retired.add(e.getValue());}
   var b=build(map,center,packets);if(stage[143]!=canonical[143])packets.add(wirePacket(map,activation(canonical)));
   state=new WireState(symbols.clone(),canonical.clone(),stamp);return appendRoute(map,state,packets,b,null,List.of(),retired,ids(b.frames));
  }
  var u=prepareAt(map,symbols,canonical,diff,center);for(var patch:u.patches)packets.add(wirePacket(map,patch));var b=build(map,center,packets);
  state=u.next!=null?u.next:new WireState(symbols.clone(),canonical.clone(),null);return appendRoute(map,state,packets,b,null,List.of(),List.of(),ids(b.frames));
 }
 private WireUpdate prepareRouted(MapId map,byte[] symbols,byte[] canonical,MapPatch diff,Vec3 center,boolean rebuild,boolean forceRaw){
  if(symbols.length!=16384||canonical.length!=16384)throw new IllegalArgumentException("wire page extent");
  var desired=facePlan(symbols,directRoutes.containsKey(map),forceRaw);
  if(wantsFaces(desired))try{return prepareFace(map,symbols,canonical,diff,desired);}catch(RuntimeException refused){System.out.println("CIM_RAW_FACE_ROUTE_REFUSED map="+map.id()+" reason="+refused);}
  return prepareRawTransition(map,symbols,canonical,diff,center,rebuild);
 }
 List<Packet<? super ClientGamePacketListener>> packets(MapId id,WireUpdate update){
  if(update.route!=null)return update.route.packets;var out=new ArrayList<Packet<? super ClientGamePacketListener>>();for(var p:update.patches)out.add(wirePacket(id,p));return List.copyOf(out);
 }
 private void commitRoute(MapId map,WireUpdate prepared){
  if(prepared.route==null)return;var r=prepared.route;if(pendingRoutes.remove(map)!=prepared)throw new IllegalStateException("unprepared carrier route");
  var prior=directRoutes.get(map);maps.put(map,r.binding);suspended.remove(map);if(r.faceRoute==null)directRoutes.remove(map);else directRoutes.put(map,r.faceRoute);
  for(var id:r.retired)extraMaps.release(id);
  if(prior!=null||r.faceRoute!=null){var now=r.faceRoute;System.out.println("CIM_RAW_FACE_ROUTE viewer="+player.getName()+" map="+map.id()+" mode="+(now==null?"RAW":"FACES")+" carriers="+r.binding.frames.size()+" pieces="+(now==null?List.of():now.pieces.keySet())+" added="+r.newIds.length+" minReach="+minActualReachDistance());}
 }
 void abortPending(MapId map){main();var pending=pendingRoutes.remove(map);if(pending==null||pending.route==null)return;var r=pending.route;
  try{if(current()){var packets=new ArrayList<Packet<? super ClientGamePacketListener>>();if(r.newIds.length>0)packets.add(new ClientboundRemoveEntitiesPacket(r.newIds));
   if(pending.next!=null)for(var id:r.acquired){var b=hidden(pending.next.nativeBytes);extraMaps.sync(id,b);packets.add(wirePacket(id,full(b)));}if(!packets.isEmpty())((CraftPlayer)player).getHandle().connection.send(new ClientboundBundlePacket(packets));}}
  finally{for(var id:r.acquired)extraMaps.release(id);}
 }
 private void abortAllPending(){for(var id:List.copyOf(pendingRoutes.keySet()))try{abortPending(id);}catch(RuntimeException refused){System.out.println("CIM_RAW_FACE_ABORT_REFUSED map="+id.id()+" "+refused);}}
 private Set<MapId> extraIds(MapId map){var out=new LinkedHashSet<MapId>();var r=directRoutes.get(map);if(r!=null)for(var id:r.pieces.values())if(!id.equals(map))out.add(id);var p=pendingRoutes.get(map);if(p!=null&&p.route!=null)out.addAll(p.route.acquired);return out;}
 private int[] allIds(MapId map){var out=new LinkedHashSet<Integer>();var b=maps.get(map);if(b!=null)for(var f:b.frames)out.add(f.getId());var pending=pendingRoutes.get(map);if(pending!=null&&pending.route!=null)for(int id:pending.route.newIds)out.add(id);return out.stream().mapToInt(Integer::intValue).toArray();}
 List<Packet<? super ClientGamePacketListener>> retirePackets(MapId map,byte[] canonical,MapPatch diff){
  main();var out=new ArrayList<Packet<? super ClientGamePacketListener>>();int[] remove=allIds(map);if(remove.length>0)out.add(new ClientboundRemoveEntitiesPacket(remove));
  var extras=extraIds(map);if(directRoutes.containsKey(map)||pendingRoutes.containsKey(map)||!extras.isEmpty()){
   out.add(wirePacket(map,full(canonical)));for(var id:extras){extraMaps.sync(id,canonical);out.add(wirePacket(id,full(canonical)));}
  }else for(var p:retireWire(map,canonical,diff))out.add(wirePacket(map,p));return List.copyOf(out);
 }
 /** Discontinuous movement: remove all current packet-only graphics carriers before
  * the new eye is known. A radius-18 ring built around the OLD eye might be pickable
  * at the destination. Preserve canonical pages/map IDs and rebuild using the actual
  * new eye on the next tick; a teleport-only gap is preferable to a fake pick target.
  * Ordinary walking through the annulus uses the exact atomic route handoff instead. */
 boolean suspendFaces(){main();if(!sparseFaces||maps.isEmpty()||!current())return true;try{
  if(!pendingRoutes.isEmpty())abortAllPending();
  var packets=new ArrayList<Packet<? super ClientGamePacketListener>>();int[] remove=maps.values().stream().flatMap(v->v.frames.stream()).mapToInt(ItemFrame::getId).toArray();
  if(remove.length>0){packets.add(new ClientboundRemoveEntitiesPacket(remove));((CraftPlayer)player).getHandle().connection.send(new ClientboundBundlePacket(packets));}
  for(var m:List.copyOf(maps.keySet())){var old=directRoutes.get(m);maps.put(m,new Binding(m,List.of()));if(old!=null)directRoutes.put(m,new FaceRoute(old.plan,Map.of(),old.pieces));suspended.add(m);}
  lastRouteEye=null;System.out.println("CIM_RAW_FACE_DISCONTINUITY_SUSPENDED viewer="+player.getName()+" removed="+remove.length);return true;
 }catch(RuntimeException failure){System.out.println("CIM_RAW_FACE_PREMOVE_REFUSED "+failure);return false;}}
 static String privateFaceStatus(){main();var p=Bukkit.getPlayerExact("cimviewer");if(p==null)return "No private viewer";var r=PRIVATE_ELECTION_VIEWERS.get(p.getUniqueId());if(r==null||r.player!=p)return "No private relay";var eye=r.routeEye();var reasons=new ArrayList<String>();for(var id:r.maps.keySet()){var old=r.wireStates.get(id);if(old!=null){var desired=r.facePlan(old.symbols,r.directRoutes.containsKey(id),false);reasons.add(id.id()+":"+(desired==null?"disabled":desired.mode()+":"+desired.reason()));}}return "Face status directTiles="+r.directRoutes.size()+" rawTiles="+(r.maps.size()-r.directRoutes.size())+" frames="+r.frames()+" minReach="+r.minActualReachDistance()+" noPhysical="+r.noPhysicalEntities()+" ordinary="+eye.ordinary+" reach="+eye.reach+" reasons="+reasons;}


 NativeFarPacketMapRelay(Player player){main();this.player=player;level=((CraftWorld)player.getWorld()).getHandle();world=player.getWorld().getUID();anchor=quantized(eye());anchorDirection=direction();if(electionProfile&&player.getName().equals("cimviewer"))PRIVATE_ELECTION_VIEWERS.put(player.getUniqueId(),this);installTrace();}
 static boolean setElectionForPrivateViewer(boolean enabled){
  main();Player p=Bukkit.getPlayerExact("cimviewer");if(p==null)return false;
  var relay=PRIVATE_ELECTION_VIEWERS.get(p.getUniqueId());return relay!=null&&relay.player==p&&relay.toggleElection(enabled);
 }
 private boolean toggleElection(boolean enabled){
  if(!electionProfile||!current()||maps.isEmpty()||!NativePackSingleLedger.rawReady(player))return false;
  if(electionEnabled==enabled)return true;boolean before=electionEnabled;electionEnabled=enabled;
  try{
   var packets=new ArrayList<Packet<? super ClientGamePacketListener>>();var updated=new LinkedHashMap<MapId,WireUpdate>();
   for(var m:List.copyOf(maps.keySet())){var old=wireStates.get(m);if(old==null)throw new IllegalStateException("wire state missing");boolean resume=suspended.contains(m);var u=prepareRouted(m,old.symbols,old.nativeBytes,null,resume?quantized(eye()):anchor,resume,!enabled);packets.addAll(packets(m,u));updated.put(m,u);}
   if(!packets.isEmpty())((CraftPlayer)player).getHandle().connection.send(new ClientboundBundlePacket(packets));for(var e:updated.entrySet())commitWire(e.getKey(),e.getValue());
   System.out.println("CIM_RAW_ANCHOR_ELECTION_TOGGLE "+enabled+" maps="+updated.size());return true;
  }catch(RuntimeException refused){abortAllPending();electionEnabled=before;return false;}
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
  var wire=prepareRouted(map,symbols,canonical,patch,anchor,true,false);var packets=packets(map,wire);
  ((CraftPlayer)player).getHandle().connection.send(new ClientboundBundlePacket(packets));commitWire(map,wire);return true;
 }
 boolean add(MapId map){
  main();if(!current()||maps.containsKey(map)||maps.size()>=MAX_TILES)return false;
  var packets=new ArrayList<Packet<? super ClientGamePacketListener>>();
  Binding b=build(map,anchor,packets);((CraftPlayer)player).getHandle().connection.send(new ClientboundBundlePacket(packets));maps.put(map,b);return true;
 }
 /** Reanchor only after observed server eye leaves the tested local envelope.
  * Send removals and new exact native spawn/metadata in ONE bundle, reuse MapId. */
 boolean updateAnchor(){
  main();if(!current())return false;Vec3 nowEye=eye();var e=routeEye();boolean reanchor=nowEye.distanceTo(anchor)>1.25||(single&&direction().dot(anchorDirection)<=.985);boolean moved=sparseFaces&&(lastRouteEye==null||!lastRouteEye.equals(e));if(!reanchor&&!moved)return true;
  Vec3 now=reanchor?quantized(nowEye):anchor;if(maps.isEmpty()){anchor=now;lastRouteEye=e;return true;}
  var packets=new ArrayList<Packet<? super ClientGamePacketListener>>();var changed=new LinkedHashMap<MapId,WireUpdate>();var plain=new LinkedHashMap<MapId,Binding>();
  try{
   for(var map:List.copyOf(maps.keySet())){
    var old=wireStates.get(map);if(old==null){if(reanchor){var frames=new ArrayList<Packet<? super ClientGamePacketListener>>();removeTo(frames,maps.get(map).frames);var b=build(map,now,frames);packets.addAll(frames);plain.put(map,b);}continue;}
    var prior=directRoutes.get(map);var desired=facePlan(old.symbols,prior!=null,false);boolean next=wantsFaces(desired);
    boolean resume=suspended.contains(map);if(prior!=null&&next&&prior.plan.faces().equals(desired.faces())&&!resume)continue;
    if(prior==null&&!next&&!reanchor&&!resume)continue;
    var u=prepareRouted(map,old.symbols,old.nativeBytes,null,now,reanchor||resume,false);changed.put(map,u);packets.addAll(packets(map,u));
   }
   if(!packets.isEmpty())((CraftPlayer)player).getHandle().connection.send(new ClientboundBundlePacket(packets));anchor=now;anchorDirection=direction();lastRouteEye=e;maps.putAll(plain);for(var x:changed.entrySet())commitWire(x.getKey(),x.getValue());return true;
  }catch(RuntimeException refused){abortAllPending();System.out.println("CIM_RAW_FACE_REANCHOR_REFUSED "+refused);return false;}
 }
 boolean contains(MapId id){return maps.containsKey(id);}
 int frames(){return maps.values().stream().mapToInt(v->v.frames.size()).sum();}
 boolean noPhysicalEntities(){return maps.values().stream().flatMap(v->v.frames.stream()).allMatch(f->level.getEntity(f.getId())==null);}
 double minActualReachDistance(){Vec3 p=eye();return maps.values().stream().flatMap(v->v.frames.stream()).mapToDouble(f->distance(f,p)).min().orElse(Double.POSITIVE_INFINITY);}
 int[] removeIds(MapId map){main();int[] ids=allIds(map);var extras=extraIds(map);wireStates.remove(map);maps.remove(map);directRoutes.remove(map);pendingRoutes.remove(map);suspended.remove(map);if(extraMaps!=null)for(var id:extras)extraMaps.release(id);return ids;}
 @Override public void close(){main();var keys=new LinkedHashSet<MapId>(maps.keySet());keys.addAll(pendingRoutes.keySet());try{if(current()){var packets=new ArrayList<Packet<? super ClientGamePacketListener>>();for(var id:keys){var old=wireStates.get(id);if(old!=null){var stage=hidden(old.nativeBytes);packets.addAll(retirePackets(id,stage,NativeRawTilePublisher.diff(old.nativeBytes,stage)));}else{int[] remove=allIds(id);if(remove.length>0)packets.add(new ClientboundRemoveEntitiesPacket(remove));}}if(!packets.isEmpty())((CraftPlayer)player).getHandle().connection.send(new ClientboundBundlePacket(packets));}}finally{for(var id:keys)removeIds(id);maps.clear();wireStates.clear();directRoutes.clear();pendingRoutes.clear();suspended.clear();PRIVATE_ELECTION_VIEWERS.remove(player.getUniqueId(),this);removeTrace();}}
}
