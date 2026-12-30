package dev.cim.f2v;
import org.bukkit.Bukkit;
import org.bukkit.block.Block;
import org.bukkit.util.BoundingBox;
import java.util.*;
import net.minecraft.world.entity.EntityDimensions;
/** Private test of merging interaction targets vertically with exact native
 * AABB union equality. Shulker collision, mounts and shape decomposition
 * remain unchanged. Interactions remain vanilla entities bound to same owner. */
final class InteractionColumnTrial {
 static boolean enabled(){return Boolean.getBoolean("cim.rawRendererPrivateTrial")&&Boolean.getBoolean("cim.interactionColumnTrial")&&Bukkit.getPort()==25580;}
 record Horizontal(double x0,double z0,double x1,double z1){}
 record Span(double lo,double hi){}
 static List<BoundingBox> targets(BoundingBox original,Block owner){
  List<BoundingBox> boxes=DoorCollision.cubes(original);
  if(!enabled()||!owner.getWorld().getName().equals("RawTrialWorld")||boxes.size()<2)return boxes;
  return merge(boxes,owner.getX(),owner.getY(),owner.getZ());
 }
 static List<BoundingBox> merge(List<BoundingBox> boxes,double ox,double oy,double oz){
  var groups=new LinkedHashMap<Horizontal,List<BoundingBox>>();
  for(var b:boxes){
   var a=actual(b,ox,oy,oz);var key=new Horizontal(a.minX,a.minZ,a.maxX,a.maxZ);
   groups.computeIfAbsent(key,k->new ArrayList<>()).add(b);
  }
  var out=new ArrayList<BoundingBox>();
  for(var group:groups.entrySet()){
   var rows=group.getValue();rows.sort(Comparator.comparingDouble(BoundingBox::getMinY));
   if(rows.size()<2){out.addAll(rows);continue;}
   var a=actual(rows.getFirst(),ox,oy,oz);double lo=a.minY,hi=a.maxY;boolean contiguous=true;
   for(var b:rows){var t=actual(b,ox,oy,oz);if(t.minY>hi){contiguous=false;break;}hi=Math.max(hi,t.maxY);}
   // Fall back unchanged if any horizontal mismatch, floating-point vertical
   // gap or nonrepresentable total height. No tolerance, no bigger hit area.
   if(!contiguous){out.addAll(rows);continue;}
   var r=rows.getFirst();float height=(float)(hi-lo);
   if(!(height>0)||!Float.isFinite(height)){out.addAll(rows);continue;}
   var merged=new BoundingBox(r.getMinX(),r.getMinY(),r.getMinZ(),r.getMaxX(),r.getMinY()+height,r.getMaxZ());
   var t=actual(merged,ox,oy,oz);
   if(!group.getKey().equals(new Horizontal(t.minX,t.minZ,t.maxX,t.maxZ))||Double.compare(t.minY,lo)!=0||Double.compare(t.maxY,hi)!=0){out.addAll(rows);continue;}
   out.add(merged);
  }
  return List.copyOf(out);
 }
 static net.minecraft.world.phys.AABB actual(BoundingBox b,double x,double y,double z){
  return EntityDimensions.fixed((float)b.getWidthX(),(float)b.getHeight()).makeBoundingBox(x+b.getCenterX(),y+b.getMinY(),z+b.getCenterZ());
 }
 static Map<Horizontal,List<Span>> union(List<BoundingBox> boxes,double x,double y,double z){
  var map=new HashMap<Horizontal,List<Span>>();
  for(var b:boxes){var a=actual(b,x,y,z);map.computeIfAbsent(new Horizontal(a.minX,a.minZ,a.maxX,a.maxZ),k->new ArrayList<>()).add(new Span(a.minY,a.maxY));}
  for(var k:map.keySet()){var rows=map.get(k);rows.sort(Comparator.comparingDouble(Span::lo));var result=new ArrayList<Span>();for(var r:rows){if(result.isEmpty()||r.lo()>result.getLast().hi())result.add(r);else{var prev=result.removeLast();result.add(new Span(prev.lo(),Math.max(prev.hi(),r.hi())));}}map.put(k,result);}
  return map;
 }
}
