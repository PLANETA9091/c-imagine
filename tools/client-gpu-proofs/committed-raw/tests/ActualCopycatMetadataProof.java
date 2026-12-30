package dev.cim.f2v;
import java.nio.file.*;
public final class ActualCopycatMetadataProof{
 public static void main(String[] args)throws Exception{
  String line=Files.readString(Path.of(args[0])).lines().filter(s->s.contains("CIM_RAW_BREAK_PRE_NBT prior=")).findFirst().orElseThrow();
  String prior=line.split(" prior=",2)[1].split(" ",2)[0];
  String snbt=line.split(" snbt=",2)[1];
  var at=new OwnerRawTileGate.At(2,100,0);
  String got=NativeRawPaperCommitAdapter.canonicalCopycatSnbt(snbt,at);
  if(!prior.equals(got))throw new AssertionError("independent native break hash mismatch: "+prior+" vs "+got);
  if(prior.equals(NativeRawPaperCommitAdapter.canonicalCopycatSnbt(snbt,new OwnerRawTileGate.At(3,100,0))))throw new AssertionError("foreign coordinate matched");
  try{NativeRawPaperCommitAdapter.canonicalCopycatSnbt("{id:\"minecraft:chest\"}",at);throw new AssertionError("foreign type accepted");}catch(java.io.IOException expected){}
  try{NativeRawPaperCommitAdapter.canonicalCopycatSnbt("{x:3}",at);throw new AssertionError("foreign metadata accepted");}catch(java.io.IOException expected){}
  System.out.println("ACTUAL_COPYCAT_METADATA_PROOF 4 checks; original saveWithoutMetadata reconstructs exact source action full envelope SHA");
 }
}
