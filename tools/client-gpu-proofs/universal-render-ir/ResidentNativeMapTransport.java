package dev.cim.renderir;

import java.util.*;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundMapItemDataPacket;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData.MapPatch;
import net.minecraft.server.level.ServerPlayer;
import static dev.cim.renderir.ResidentScenePage.*;

/** Native stock map packet adapter. One source-authoritative cohort, one
 * viewer, stable tracked native map/frame lineages. A transport queue success
 * advances published raw version, not a claim of client display acknowledgement.
 * No owner activation: caller must implement source authority/tracking admission.
 */
public final class ResidentNativeMapTransport {
 private ResidentNativeMapTransport(){}
 public interface Tracking {
  /** Existing actual outbound tracker receipt for this player AND world,
   * native map/frame lineage; fail closed if add/track identity not known. */
  MapItemSavedData admittedMapData(ServerPlayer player,Identity tile,UUID nativeFrame,int mapId);
 }
 public record Entry(Publication publication,Publication.Plan plan){}
 public static MapPatch nativePatch(Patch p){return new MapPatch(p.x(),p.y(),p.width(),p.height(),p.rawMapSymbols());}
 public static ClientboundBundlePacket bundle(List<Entry> entries){return bundle(entries,null);}
 public static ClientboundBundlePacket bundle(List<Entry> entries,Packet<? super ClientGamePacketListener> nativeClock){
  if(entries.isEmpty())throw new IllegalArgumentException("empty native scene cohort");
  ArrayList<Packet<? super ClientGamePacketListener>> packets=new ArrayList<>();if(nativeClock!=null)packets.add(nativeClock);
  Set<Integer> maps=new HashSet<>();UUID world=null,scene=null;String generation=null;long epoch=-1;
  for(Entry e:entries){
   var p=e.plan;if(!e.publication.admits(p))throw new IllegalArgumentException("superseded publication before native bundle");
   if(!maps.add(p.nativeMapId()))throw new IllegalArgumentException("duplicate native map in cohort");
   var id=p.identity();
   if(world==null){world=id.world();scene=id.scene();generation=id.sourceGeneration();epoch=p.next().epoch();}
   else if(!world.equals(id.world())||!scene.equals(id.scene())||!generation.equals(id.sourceGeneration())||epoch!=p.next().epoch())throw new IllegalArgumentException("mixed native source cohort");
   for(Patch q:p.patches())packets.add(new ClientboundMapItemDataPacket(new MapId(p.nativeMapId()),(byte)0,true,Optional.empty(),Optional.of(nativePatch(q))));
  }
  if(packets.size()>4096)throw new IllegalArgumentException("native bundle packet bound");
  return new ClientboundBundlePacket(packets);
 }
 /** Call on the authoritative server main thread, after verifying actual
  * current tracker receipt. Delivery failure must retain prior lineage and
  * force future retry/full recovery, never mark client final pixels known. */
 public static void enqueue(ServerPlayer player,List<Entry> entries,Tracking tracking){
  enqueue(player,entries,tracking,null);
 }
 public static void enqueue(ServerPlayer player,List<Entry> entries,Tracking tracking,Packet<? super ClientGamePacketListener> nativeClock){
  Objects.requireNonNull(player);Objects.requireNonNull(tracking);
  var packet=bundle(entries,nativeClock);
  // All native map/frame data validated before mutating any map in this cohort.
  List<MapItemSavedData> maps=new ArrayList<>();List<byte[]> old=new ArrayList<>();
  Set<MapItemSavedData> identities=Collections.newSetFromMap(new IdentityHashMap<>());
  for(Entry e:entries){
   var p=e.plan;MapItemSavedData m=tracking.admittedMapData(player,p.identity(),p.frameUuid(),p.nativeMapId());
   if(m==null||!identities.add(m)||m.colors.length!=SIZE)throw new IllegalStateException("unknown/shared actual native map/frame recipient tracking");
   if(p.previousSha()!=null&&!p.previousSha().equals(digest(m.colors)))throw new IllegalStateException("native authoritative map data lineage changed");
   maps.add(m);old.add(m.colors.clone());
  }
  try{
   for(int i=0;i<entries.size();i++){byte[] b=entries.get(i).plan.next().rawBytes();System.arraycopy(b,0,maps.get(i).colors,0,SIZE);maps.get(i).setDirty();}
   player.connection.send(packet);
  }catch(RuntimeException|Error failure){
   // Authoritative server map data restored. Publication remains prior.
   // Transport uncertainty requires caller to requalify/recover client lineage.
   for(int i=0;i<maps.size();i++){System.arraycopy(old.get(i),0,maps.get(i).colors,0,SIZE);maps.get(i).setDirty();}
   throw failure;
  }
  for(Entry e:entries)e.publication.commit(e.plan);
 }
 private static String digest(byte[] raw){try{return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(raw));}catch(Exception e){throw new IllegalStateException(e);}}
}
