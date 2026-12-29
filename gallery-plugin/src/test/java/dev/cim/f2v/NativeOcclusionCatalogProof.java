package dev.cim.f2v;
import java.nio.file.*;
public final class NativeOcclusionCatalogProof {
 public static void main(String[] args)throws Exception{
  String alias="minecraft:note_block[instrument=harp,note=24,powered=false]";
  String escape="minecraft:note_block[instrument=harp,note=24,powered=true]";
  boolean expectOld=args.length==3&&args[2].equals("reject-old");
  try{
   var catalog=NativeOcclusionCatalog.read(Path.of(args[0]),Path.of(args[1]),alias,escape);
   if(expectOld)throw new AssertionError("old partial profile unexpectedly accepted");
   if(catalog.size()<=0||!catalog.exactSourceState("create:refined_radiance_casing")||catalog.exactSourceState("minecraft:air"))throw new AssertionError("source catalog coverage");
   if(!catalog.certify("create:refined_radiance_casing",true,true,true)||catalog.certify("create:refined_radiance_casing",false,true,true)||catalog.certify("create:refined_radiance_casing",true,false,true)||catalog.certify("create:refined_radiance_casing",true,true,false))throw new AssertionError("certification gates");
   System.out.println("CIM native catalog PASS certified="+catalog.size()+" sourceStates="+catalog.sourceStates()+" targetStates="+catalog.targetStates());
  }catch(java.io.IOException rejected){
   if(!expectOld)throw rejected;System.out.println("CIM native catalog correctly refused old partial profile: "+rejected.getMessage());
  }
 }
}
