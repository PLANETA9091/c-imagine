package dev.cim.f2v;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.util.BoundingBox;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.entity.Interaction;
import java.util.*;
import java.util.logging.Logger;
/** Method-only transplant into the exact existing live collision class.
 * Stubs below are never emitted; original live interactions and methods stay. */
final class LiveCollisionReplacement{
 private static Map<Block,List<DoorCollision.Proxy>> PROXIES;
 private static Map<Block,List<Interaction>> TARGETS;
 private static List<BoundingBox> stored(Block at){throw new AssertionError();}
 private static void yieldHolder(Block at,boolean partial){throw new AssertionError();}
 private static void remove(Block at){throw new AssertionError();}
 private static void store(Block at,List<BoundingBox> boxes){throw new AssertionError();}
 private static void spawnTargets(Block at,List<BoundingBox> boxes){throw new AssertionError();}
 private static NamespacedKey key(Block at){throw new AssertionError();}
 private static String num(double v){String s=Double.toString(v);return s.endsWith(".0")?s.substring(0,s.length()-2):s;}
 static boolean fullCell(List<BoundingBox> boxes){
  boolean full=false;
  for(BoundingBox b:boxes){
   if(b.getMinX()<0||b.getMinY()<0||b.getMinZ()<0||b.getMaxX()>1||b.getMaxY()>1||b.getMaxZ()>1)return false;
   if(b.getMinX()==0&&b.getMinY()==0&&b.getMinZ()==0&&b.getMaxX()==1&&b.getMaxY()==1&&b.getMaxZ()==1)full=true;
  }
  return full;
 }
 private static boolean cimExactBounds(BoundingBox a,BoundingBox b){
  return Math.abs(a.getMinX()-b.getMinX())<=1e-6&&Math.abs(a.getMinY()-b.getMinY())<=1e-6&&Math.abs(a.getMinZ()-b.getMinZ())<=1e-6
      &&Math.abs(a.getMaxX()-b.getMaxX())<=1e-6&&Math.abs(a.getMaxY()-b.getMaxY())<=1e-6&&Math.abs(a.getMaxZ()-b.getMaxZ())<=1e-6;
 }
 static void place(Block at,List<BoundingBox> boxes,boolean selectionChanged){
  if(boxes==null||boxes.isEmpty())return; // original unknown/no receipt semantics preserved
  boolean partial=!fullCell(boxes);List<BoundingBox> previous=stored(at);
  if(partial&&boxes.equals(previous)&&PROXIES.containsKey(at)){
   yieldHolder(at,true);
   if(selectionChanged||Boolean.getBoolean("cim.f2v.liveGameplay")&&!TARGETS.containsKey(at)){
    var selection=NativeSelectionOutline.boxes(at);spawnTargets(at,selection.isEmpty()?boxes:selection);
   }
   return;
  }
  if(!partial){if(at.getType()==Material.BARRIER&&!PROXIES.containsKey(at)&&!TARGETS.containsKey(at))return;remove(at);yieldHolder(at,false);return;}
  List<DoorCollision.Proxy> old=PROXIES.get(at),next=List.of();
  var pdc=at.getChunk().getPersistentDataContainer();String oldText=pdc.get(key(at),PersistentDataType.STRING);
  var oldData=at.getBlockData().clone();
  try{
   var cubes=new ArrayList<BoundingBox>();for(var b:boxes){var c=DoorCollision.cubes(b);if(cubes.size()+c.size()>256)throw new IllegalArgumentException("source shape over proxy budget");cubes.addAll(c);}
   next=DoorCollision.spawn(at,boxes);
   if(next.size()!=cubes.size())throw new IllegalStateException("native source proxy count");
   for(int i=0;i<next.size();i++){
    var want=cubes.get(i).clone().shift(at.getX(),at.getY(),at.getZ());
    if(!next.get(i).shell().isValid()||!cimExactBounds(next.get(i).shell().getBoundingBox(),want))throw new IllegalStateException("actual native Shulker collision readback");
   }
   yieldHolder(at,true);store(at,boxes);
  }catch(RuntimeException refused){
   for(var proxy:next)proxy.remove();at.setBlockData(oldData,false);
   if(oldText==null)pdc.remove(key(at));else pdc.set(key(at),PersistentDataType.STRING,oldText);
   if(old!=null&&!old.isEmpty()&&previous!=null)yieldHolder(at,true);
   Logger.getLogger("cim.collision").warning("[c-imagine] original collision retained at "+at.getX()+","+at.getY()+","+at.getZ()+": "+refused.getMessage());return;
  }
  PROXIES.put(at,next);
  if(old!=null)for(var proxy:old)proxy.remove();
  try{var selection=NativeSelectionOutline.boxes(at);spawnTargets(at,selection.isEmpty()?boxes:selection);}
  catch(RuntimeException refused){Logger.getLogger("cim.collision").warning("[c-imagine] source collision retained; selection target update skipped: "+refused.getMessage());}
 }
}
