package dev.cim.f2v;
import java.util.*;
/** Authority-bound committed world transaction; never created from a client click or render receipt alone.
 * The trusted LiveLane commit adapter must supply/verify native action receipt and complete neighbor closure.
 * This value is not proof by itself. */
record CommittedRawDelta(UUID world,UUID sourceSession,long beforeSequence,long sequence,UUID actionNonce,
 String nativeCommitReceiptSha,String closureSha,List<Edit> edits,Map<OwnerRawTileGate.Column,Long> columnStateRevisions) {
 enum Kind {AIR,NATIVE_FULL,NATIVE_PARTIAL,CUSTOM_FULL,CUSTOM_COPYCAT,COMMITTED_RAW_ONLY}
 enum RawOnlyModel {NONE,FULL,COPYCAT}
 record Physical(Kind kind,RawOnlyModel rawOnlyModel,UUID incarnation,String nativeEntitySha,String collisionMarker,
                 Map<Integer,UUID> legacy) {
  Physical {Objects.requireNonNull(kind);Objects.requireNonNull(rawOnlyModel);legacy=Map.copyOf(legacy);
   boolean custom=kind==Kind.CUSTOM_FULL||kind==Kind.CUSTOM_COPYCAT||kind==Kind.COMMITTED_RAW_ONLY;
   if(custom!=(incarnation!=null))throw new IllegalArgumentException("physical incarnation");
   if(kind==Kind.COMMITTED_RAW_ONLY){if(rawOnlyModel==RawOnlyModel.NONE||!legacy.isEmpty())throw new IllegalArgumentException("raw-only has no invented display ID");}
   else if(rawOnlyModel!=RawOnlyModel.NONE)throw new IllegalArgumentException("raw-only model outside committed carrier");
   if(custom&&kind!=Kind.COMMITTED_RAW_ONLY&&legacy.isEmpty())throw new IllegalArgumentException("legacy-backed custom cell has no real legacy ID");
   if(!custom&&!legacy.isEmpty())throw new IllegalArgumentException("ordinary source cell has legacy display");
   for(var e:legacy.entrySet())if(e.getKey()<=0||e.getValue()==null)throw new IllegalArgumentException("legacy incarnation");
  }
  boolean customFull(){return kind==Kind.CUSTOM_FULL||kind==Kind.COMMITTED_RAW_ONLY&&rawOnlyModel==RawOnlyModel.FULL;}
  boolean copycat(){return kind==Kind.CUSTOM_COPYCAT||kind==Kind.COMMITTED_RAW_ONLY&&rawOnlyModel==RawOnlyModel.COPYCAT;}
 }
 /** Exact original native state/material/shape with immutable lighting-semantics certificate.
  * source light signature includes native lightBlock, emission, skylight propagation,
  * face light occlusion shape and source fluid/light shape dependencies. */
 record Fact(int wire,String canonical,int materialWire,int shapeFlags,int emission,String lightSignatureSha,Physical physical){
  Fact {Objects.requireNonNull(physical);if(wire<=0||wire>77600||canonical==null||canonical.isBlank()||emission!=0||materialWire<0||materialWire>77600||shapeFlags<0||shapeFlags>32767||(shapeFlags&8192)!=0||!sha(lightSignatureSha))throw new IllegalArgumentException("unqualified source fact");
   canonical=OwnerRawTileGate.normalized(canonical);
   if(physical.copycat()&&((materialWire!=45903&&materialWire!=48305)||!OwnerRawContextGate.copycat(wire)||!sha(physical.nativeEntitySha())||physical.collisionMarker()==null))throw new IllegalArgumentException("unqualified native copycat fact");
   if(!physical.copycat()&&materialWire!=0)throw new IllegalArgumentException("unexpected material");}
  int aux(boolean core){return physical.customFull()?core?1:2:physical.copycat()?core?5:6:switch(physical.kind()){case AIR->3;case NATIVE_FULL->2;case NATIVE_PARTIAL->7;default->throw new IllegalArgumentException("physical kind");};}
 }
 record Edit(OwnerRawTileGate.At at,Fact before,Fact after){Edit{Objects.requireNonNull(at);Objects.requireNonNull(before);Objects.requireNonNull(after);}}
 CommittedRawDelta {Objects.requireNonNull(world);Objects.requireNonNull(sourceSession);Objects.requireNonNull(actionNonce);edits=List.copyOf(edits);columnStateRevisions=Map.copyOf(columnStateRevisions);
  if(beforeSequence<0||sequence!=beforeSequence+1||!sha(nativeCommitReceiptSha)||!sha(closureSha)||edits.isEmpty())throw new IllegalArgumentException("commit receipt");
  var positions=new HashSet<OwnerRawTileGate.At>();for(var e:edits){if(!positions.add(e.at()))throw new IllegalArgumentException("duplicate closure cell");var c=new OwnerRawTileGate.Column(e.at().x()>>4,e.at().z()>>4);if(columnStateRevisions.getOrDefault(c,-1L)<0)throw new IllegalArgumentException("missing closure column revision");}
 }
 static boolean sha(String s){return s!=null&&s.matches("[0-9a-f]{64}");}
 /** Only implementation owned by actual source action commit receiver/current Paper carrier capture.
  * No generic 'true' implementation may be installed. Closure verifier must compare all source
  * neighbor-state updates, transaction nonce, and actual committed carrier/BE values. */
 interface Authority {
  boolean verifyCompleteCommittedTransaction(CommittedRawDelta d);
  boolean verifyCurrentPhysicalAndSourceFact(CommittedRawDelta d,Edit e);
  boolean verifyUnchangedCompleteLightDomain(CommittedRawDelta d,OwnerRawTileGate.Tile tile);
  boolean verifyExactLightRepair(FastRawBatchPlanner.LightRepair repair);
 }
}
