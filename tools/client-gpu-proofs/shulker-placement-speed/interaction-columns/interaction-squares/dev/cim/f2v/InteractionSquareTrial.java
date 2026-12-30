package dev.cim.f2v;
import org.bukkit.util.BoundingBox;
import java.util.*;
import net.minecraft.world.phys.AABB;
/** Offline proof candidate only. Four exact adjacent square native hit targets
 * within ONE original owner and height become one square. The actual Shulker
 * collision proxy list and mount list are never accessed or changed. */
final class InteractionSquareTrial {
 record Key(double x0,double y0,double z0,double x1,double y1,double z1) {
  static Key of(AABB a){return new Key(a.minX,a.minY,a.minZ,a.maxX,a.maxY,a.maxZ);}
 }
 record Merge(List<Key> children,Key parent){}
 record Result(List<BoundingBox> boxes,List<Merge> merges){}
 static Result merge(List<BoundingBox> input,double ox,double oy,double oz){
  var boxes=new ArrayList<>(input);var receipts=new ArrayList<Merge>();
  for(int step=0;step<12 && boxes.size()>=4;step++){
   var keys=new ArrayList<Key>(boxes.size());var index=new HashMap<Key,Integer>();boolean duplicate=false;
   for(int i=0;i<boxes.size();i++){var k=Key.of(InteractionColumnTrial.actual(boxes.get(i),ox,oy,oz));keys.add(k);if(index.putIfAbsent(k,i)!=null)duplicate=true;}
   if(duplicate)break; // ambiguous identical native hit boxes: preserve existing list
   var order=new ArrayList<Integer>();for(int i=0;i<boxes.size();i++)order.add(i);
   order.sort(Comparator.comparingDouble((Integer i)->keys.get(i).x0).thenComparingDouble(i->keys.get(i).z0).thenComparingDouble(i->keys.get(i).y0));
   var consumed=new BitSet(boxes.size());var replacements=new HashMap<Integer,BoundingBox>();
   for(int i:order){
    if(consumed.get(i))continue;
    var a=keys.get(i);double w=a.x1-a.x0,h=a.y1-a.y0;
    if(!(w>0)||!(h>0)||w!=a.z1-a.z0||!Double.isFinite(w)||!Double.isFinite(h))continue;
    double x2=a.x1+w,z2=a.z1+w;
    var b=new Key(a.x1,a.y0,a.z0,x2,a.y1,a.z1);
    var c=new Key(a.x0,a.y0,a.z1,a.x1,a.y1,z2);
    var d=new Key(a.x1,a.y0,a.z1,x2,a.y1,z2);
    Integer j=index.get(b),k=index.get(c),l=index.get(d);
    if(j==null||k==null||l==null||j==i||k==i||l==i||j.equals(k)||j.equals(l)||k.equals(l)||consumed.get(j)||consumed.get(k)||consumed.get(l))continue;
    var first=boxes.get(i);double relativeW=first.getWidthX();
    if(!(relativeW>0)||!Double.isFinite(relativeW))continue;
    var parent=new BoundingBox(first.getMinX(),first.getMinY(),first.getMinZ(),
      first.getMinX()+2*relativeW,first.getMaxY(),first.getMinZ()+2*relativeW);
    var expect=new Key(a.x0,a.y0,a.z0,x2,a.y1,z2);
    // Exact real Minecraft EntityDimensions.fixed bounding-box output.
    if(!expect.equals(Key.of(InteractionColumnTrial.actual(parent,ox,oy,oz))))continue;
    // Explicit no rounded gap: midpoints are EXACT original common edges.
    if((expect.x0+expect.x1)*.5!=a.x1||(expect.z0+expect.z1)*.5!=a.z1)continue;
    consumed.set(i);consumed.set(j);consumed.set(k);consumed.set(l);
    replacements.put(Math.min(Math.min(i,j),Math.min(k,l)),parent);
    receipts.add(new Merge(List.of(a,b,c,d),expect));
   }
   if(replacements.isEmpty())break;
   var out=new ArrayList<BoundingBox>();for(int i=0;i<boxes.size();i++){if(replacements.containsKey(i))out.add(replacements.get(i));else if(!consumed.get(i))out.add(boxes.get(i));}
   boxes=out;
  }
  return new Result(List.copyOf(boxes),List.copyOf(receipts));
 }
}
