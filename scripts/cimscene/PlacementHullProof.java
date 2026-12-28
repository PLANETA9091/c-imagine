package dev.cim.live;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.Shapes;
import java.util.List;
import java.util.UUID;
public class PlacementHullProof{
 static int n;
 static void check(boolean yes,String message){if(!yes)throw new AssertionError(message);n++;}
 static NativePlacementObstructions.Hull hull(double x,double y,double z,double X,double Y,double Z){
  return new NativePlacementObstructions.Hull(UUID.randomUUID(),new AABB(x,y,z,X,Y,Z));
 }
 public static void main(String[] args){
  var full=Shapes.box(10,20,30,11,21,31);
  check(!NativePlacementObstructions.clear(full,List.of(hull(10.2,20.2,30.2,10.8,22,30.8))),"embedded actor");
  check(NativePlacementObstructions.clear(full,List.of(hull(11,20,30,11.6,22,30.6))),"touching side");
  var slab=Shapes.box(10,20,30,11,20.5,31);
  check(NativePlacementObstructions.clear(slab,List.of(hull(10.2,20.5,30.2,10.8,22,30.8))),"stands above slab");
  check(!NativePlacementObstructions.clear(slab,List.of(hull(10.2,20.49,30.2,10.8,22,30.8))),"intersects slab by .01");
  var frame=Shapes.or(Shapes.box(10,20,30,10.125,21,31),Shapes.box(10.875,20,30,11,21,31));
  check(NativePlacementObstructions.clear(frame,List.of(hull(10.2,20,30.2,10.8,22,30.8))),"open middle of frame");
  check(!NativePlacementObstructions.clear(frame,List.of(hull(10.01,20,30.2,10.61,22,30.8))),"touch solid post");
  check(NativePlacementObstructions.clear(Shapes.empty(),List.of(hull(10,20,30,11,22,31))),"empty native shape clear");
  check(!NativePlacementObstructions.clear(full,List.of(hull(19,20,30,20,22,31),hull(10.1,20,30,10.5,22,31))),"another real entity");
  String id=UUID.randomUUID().toString();
  check(NativePlacementObstructions.parse(new String[]{"obstruction\t"+id+"\t10\t20\t30\t11\t22\t31"}).size()==1,"receipt");
  try{NativePlacementObstructions.parse(new String[]{"obstruction\t"+id+"\tNaN\t20\t30\t11\t22\t31"});throw new AssertionError("NaN accepted");}catch(IllegalArgumentException expected){n++;}
  System.out.println("SOURCE_NATIVE_PLACEMENT_HULLS_PASS checks="+n);
 }
}
