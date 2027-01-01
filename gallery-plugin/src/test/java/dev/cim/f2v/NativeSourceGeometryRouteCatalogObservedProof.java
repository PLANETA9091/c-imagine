package dev.cim.f2v;
import java.nio.file.*;import java.util.*;
/** Actual broad original source state/geometry route receipt, no game launch. */
public final class NativeSourceGeometryRouteCatalogObservedProof {
 public static void main(String[] args)throws Exception{
  String registry=args[1];var c=NativeSourceGeometryRouteCatalog.load(Path.of(args[0]),registry,args[2],77600);
  // All native ids are dense and each original geometry candidate has an
  // explicit, non-active path. Spot-check exact original canonical stone.
  var s=c.state(1,"minecraft:stone",registry);
  var got=c.candidate(1,"minecraft:stone",registry,s.observedGeometry0());
  if(got.isEmpty()||got.get().nativeWorldAdmissionVerified()||!got.get().stockModel().endsWith(s.observedGeometry0()))throw new AssertionError("Native geometry candidate authority");
  if(c.candidate(1,"minecraft:stone",registry,"0".repeat(64)).isPresent())throw new AssertionError("Unknown source geometry admitted");
  try{c.state(1,"minecraft:dirt",registry);throw new AssertionError("Mismatched canonical state");}catch(IllegalArgumentException expected){}
  System.out.println("PASS "+c.count()+" actual native source state routes; exact observed source leaf identity and unknown/canonical refusals; target admission false");
 }
}
