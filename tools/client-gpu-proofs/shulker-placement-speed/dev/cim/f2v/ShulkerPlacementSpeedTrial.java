package dev.cim.f2v;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.data.type.Light;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Shulker;
import org.bukkit.craftbukkit.entity.CraftItemDisplay;
import org.bukkit.craftbukkit.entity.CraftShulker;
import org.bukkit.util.BoundingBox;
import java.util.*;

/** Private exact-preservation trial: all existing Shulker/mount/interaction
 * entities, shape decomposition, stored coordinates, ownership and lifecycle
 * remain unchanged. No native collision replacement. */
final class ShulkerPlacementSpeedTrial {
 static boolean enabled(){return Boolean.getBoolean("cim.rawRendererPrivateTrial")&&Boolean.getBoolean("cim.shulkerPlacementSpeedTrial")&&Bukkit.getPort()==25580;}
 static boolean yieldMaybe(Block at,boolean yield){
  if(!enabled()||!at.getWorld().getName().equals("RawTrialWorld"))return false;
  Material want=CarrierCollision.holderFor(yield);
  if(at.getType()==want)return true;
  if(!yield){at.setType(want,false);return true;}
  // Existing final light state, but avoid the temporary default LIGHT 15.
  var data=(Light)Bukkit.createBlockData(want);data.setLevel(0);
  at.setBlockData(data,false);return true;
 }
 static boolean positionMaybe(ItemDisplay mount,Shulker shell){
  if(!enabled()||!mount.getWorld().getName().equals("RawTrialWorld")||!(mount instanceof CraftItemDisplay cm)||!(shell instanceof CraftShulker cs))return false;
  // Same actual native virtual calls formerly reached by reflection.
  var carrier=cm.getHandle();var rider=cs.getHandle();
  carrier.positionRider(rider);rider.refreshDimensions();return true;
 }
 static boolean sameStored(List<?> original,Object stored){
  if(original.equals(stored))return true;
  if(!enabled()||!(stored instanceof List<?> list)||original.size()!=list.size())return false;
  // The actual spawned proxy boxes were parsed from the existing 3-decimal
  // stored text. Compare its *exact persisted representation*, not an
  // arbitrary tolerance. Selection/interaction regeneration remains separate.
  for(int i=0;i<original.size();i++){
   if(!(original.get(i) instanceof BoundingBox a)||!(list.get(i) instanceof BoundingBox b))return false;
   if(!same(a.getMinX(),b.getMinX())||!same(a.getMinY(),b.getMinY())||!same(a.getMinZ(),b.getMinZ())||
      !same(a.getMaxX(),b.getMaxX())||!same(a.getMaxY(),b.getMaxY())||!same(a.getMaxZ(),b.getMaxZ()))return false;
  }
  return true;
 }
 private static boolean same(double source,double persisted){
  if(!Double.isFinite(source)||!Double.isFinite(persisted))return false;
  return Double.compare(Double.parseDouble(String.format(Locale.ROOT,"%.3f",source)),persisted)==0;
 }
}
