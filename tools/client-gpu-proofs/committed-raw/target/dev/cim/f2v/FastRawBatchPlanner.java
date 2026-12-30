package dev.cim.f2v;
import java.util.*;
/** Side-effect-free planning after actual game commit, independent of original render query.
 * Candidate only. Publisher must recheck cohort identities, authority and sequence on main thread
 * immediately before emitting ONE native packet bundle; update cohort only after successful publish.
 */
final class FastRawBatchPlanner{
 enum Lighting {EXACT,PROVISIONAL}
 record Light(int sky,int block){Light{if(sky<0||sky>15||block<0||block>15)throw new IllegalArgumentException("light");}}
 record FastTilePage(OwnerRawPagePlanner.TilePage encoded,List<CommittedRawDelta.Fact> facts,
  List<OwnerRawContextGate.Cell> raw,long stateGeneration,long lightRevision,Lighting lighting,long provisionalDeadlineTick){
  FastTilePage{Objects.requireNonNull(encoded);facts=List.copyOf(facts);raw=List.copyOf(raw);Objects.requireNonNull(lighting);
   if(facts.size()!=1728||raw.size()!=1728||stateGeneration<0||lightRevision<0||
      lighting==Lighting.EXACT&&provisionalDeadlineTick!=0||lighting==Lighting.PROVISIONAL&&provisionalDeadlineTick<=0)throw new IllegalArgumentException("page receipt");
   for(int i=0;i<1728;i++){var f=facts.get(i);var r=raw.get(i);if(f.wire()!=r.wire()||f.shapeFlags()!=r.shapeFlags()||f.materialWire()!=r.materialWire()||f.aux(encoded.tile().core(i))!=r.aux())throw new IllegalArgumentException("raw/fact mismatch");}
  }
 }
 record Cohort(UUID world,UUID sourceSession,long sequence,Map<OwnerRawTileGate.Tile,FastTilePage> active){
  Cohort{Objects.requireNonNull(world);Objects.requireNonNull(sourceSession);active=Map.copyOf(active);if(sequence<0)throw new IllegalArgumentException("sequence");
   for(var e:active.entrySet())if(!e.getKey().world().equals(world)||!e.getKey().equals(e.getValue().encoded().tile())||!sourceSession.equals(e.getValue().encoded().sourceSession())||e.getValue().stateGeneration()>sequence)throw new IllegalArgumentException("cohort identity");}
 }
 record Transition(FastTilePage before,FastTilePage after,Set<OwnerRawTileGate.At> changedCore,Set<OwnerRawTileGate.At> changedHalo){
  Transition{changedCore=Set.copyOf(changedCore);changedHalo=Set.copyOf(changedHalo);}
 }
 record Batch(boolean eligible,String fallbackReason,Cohort before,Cohort after,List<Transition> maps,Set<OwnerRawTileGate.Tile> fallbackTiles){
  Batch{maps=List.copyOf(maps);fallbackTiles=Set.copyOf(fallbackTiles);}
  static Batch no(Cohort before,String why,Set<OwnerRawTileGate.Tile> tiles){return new Batch(false,why,before,null,List.of(),tiles);}
 }
 record LightRepair(OwnerRawTileGate.Tile tile,UUID sourceSession,long stateGeneration,long lightRevision,
  String nativeLightReceiptSha,List<Light> light,List<CommittedRawDelta.Fact> exactStateFacts){
  LightRepair{Objects.requireNonNull(tile);Objects.requireNonNull(sourceSession);light=List.copyOf(light);exactStateFacts=List.copyOf(exactStateFacts);
   if(stateGeneration<0||lightRevision<0||!CommittedRawDelta.sha(nativeLightReceiptSha)||light.size()!=1728||exactStateFacts.size()!=1728)throw new IllegalArgumentException("exact native light receipt");}
 }
 private final OwnerRawPagePlanner packer;private final OwnerRawContextGate gate;private final CommittedRawDelta.Authority authority;
 FastRawBatchPlanner(OwnerRawPagePlanner packer,OwnerRawContextGate gate,CommittedRawDelta.Authority authority){this.packer=Objects.requireNonNull(packer);this.gate=Objects.requireNonNull(gate);this.authority=Objects.requireNonNull(authority);}
 boolean certified(CommittedRawDelta.Fact fact){var src=gate.source(fact.canonical());if(src==null||src.wire()!=fact.wire()||fact.emission()!=0)return false;var p=fact.physical();int f=fact.shapeFlags();
  if(p.customFull())return src.full()&&src.drawFull()&&fact.materialWire()==0&&(f&63)==63&&(f&16384)!=0;
  if(p.copycat())return src.copycat()&&(fact.materialWire()==45903||fact.materialWire()==48305)&&(f&(64|128|16384))==0&&((f>>8)&15)==0&&Objects.equals(src.expectedCollisionMarker(),p.collisionMarker());
  return switch(p.kind()){case AIR->src.air()&&f==0&&fact.materialWire()==0;case NATIVE_FULL->src.full()&&fact.materialWire()==0&&(f&63)==63&&(f&16384)!=0;case NATIVE_PARTIAL->src.ordinaryPartial()&&fact.materialWire()==0;default->false;};
 }
 static int index(OwnerRawTileGate.Tile tile,OwnerRawTileGate.At at){long x=(long)at.x()-tile.x()+2,y=(long)at.y()-tile.y()+2,z=(long)at.z()-tile.z()+2;return x<0||x>=12||y<0||y>=12||z<0||z>=12?-1:(int)((y*12+z)*12+x);}
 static Set<OwnerRawTileGate.Tile> affected(Cohort c,CommittedRawDelta d){var affected=new LinkedHashSet<OwnerRawTileGate.Tile>();for(var t:c.active().keySet())for(var e:d.edits())if(index(t,e.at())>=0){affected.add(t);break;}return Set.copyOf(affected);}
 static Map<Integer,UUID> legacy(OwnerRawTileGate.Tile t,List<CommittedRawDelta.Fact> facts){var ids=new LinkedHashMap<Integer,UUID>();for(int i=0;i<1728;i++)if(t.core(i)){var f=facts.get(i);if(f.physical().customFull()||f.physical().copycat())for(var e:f.physical().legacy().entrySet())if(ids.put(e.getKey(),e.getValue())!=null)throw new IllegalArgumentException("duplicate core legacy ID");}return Map.copyOf(ids);}
 // The current encoder reserves empty crack lane. Existing active crack events may NOT be silently cleared.
 static boolean emptyCracks(OwnerRawPagePlanner.TilePage p){byte[] b=p.page().symbols();int start=VariableProgramPageEncoder.u(b,126,2);if(start!=16128)return false;for(int i=0;i<40;i++){int q=start+16+i*6;if(VariableProgramPageEncoder.u(b,q,2)!=0||VariableProgramPageEncoder.u(b,q+2,3)!=0||(b[q+5]&255)!=10)return false;}return true;}
 Batch prepareCommittedBatch(Cohort cohort,CommittedRawDelta d,long tick,long provisionalMaxTicks){
  var tiles=affected(cohort,d);if(!cohort.world().equals(d.world())||!cohort.sourceSession().equals(d.sourceSession())||cohort.sequence()!=d.beforeSequence())return Batch.no(cohort,"stale source session/commit sequence",cohort.active().keySet());
  if(!authority.verifyCompleteCommittedTransaction(d))return Batch.no(cohort,"native source complete commit/neighbor mutation closure not attested",cohort.active().keySet());
  for(var e:d.edits())if(!certified(e.before())||!certified(e.after())||!authority.verifyCurrentPhysicalAndSourceFact(d,e))return Batch.no(cohort,"actual committed source state/material/shape/carrier not attested",tiles);
  if(provisionalMaxTicks<1||provisionalMaxTicks>20||tick<0)return Batch.no(cohort,"bounded provisional lighting policy required",tiles);
  var next=new LinkedHashMap<>(cohort.active());var changes=new ArrayList<Transition>();
  for(var tile:tiles){
   var old=cohort.active().get(tile);if(!emptyCracks(old.encoded()))return Batch.no(cohort,"active crack lane not yet integrated with fast state commit",tiles);
   if(old.lighting()==Lighting.PROVISIONAL&&tick>=old.provisionalDeadlineTick())return Batch.no(cohort,"provisional light expired; restore legacy",tiles);
   var raw=new ArrayList<>(old.raw());var facts=new ArrayList<>(old.facts());var core=new HashSet<OwnerRawTileGate.At>();var halo=new HashSet<OwnerRawTileGate.At>();boolean sameLightSemantics=true;
   for(var e:d.edits()){int i=index(tile,e.at());if(i<0)continue;var before=facts.get(i);if(!before.equals(e.before()))return Batch.no(cohort,"prior source state or physical incarnation differs",tiles);
    var after=e.after();var prior=raw.get(i);boolean owned=tile.core(i);if(after.physical().kind()==CommittedRawDelta.Kind.COMMITTED_RAW_ONLY&&!owned){
      // A raw-only model can appear in the halo as occupancy/context; global core owner still required.
      var owner=new OwnerRawTileGate.Tile(tile.world(),Math.floorDiv(e.at().x(),8)*8,Math.floorDiv(e.at().y(),8)*8,Math.floorDiv(e.at().z(),8)*8);if(!cohort.active().containsKey(owner))return Batch.no(cohort,"raw-only cell has no active core owner",tiles);
    }
    sameLightSemantics&=before.lightSignatureSha().equals(after.lightSignatureSha());facts.set(i,after);raw.set(i,new OwnerRawContextGate.Cell(after.wire(),prior.sky(),prior.block(),after.aux(owned),after.materialWire(),after.shapeFlags()));(owned?core:halo).add(e.at());
   }
   boolean exact=old.lighting()==Lighting.EXACT&&sameLightSemantics&&authority.verifyUnchangedCompleteLightDomain(d,tile);
   long deadline=exact?0:old.lighting()==Lighting.PROVISIONAL?old.provisionalDeadlineTick():Math.addExact(tick,provisionalMaxTicks);
   Map<Integer,UUID> ids;try{ids=legacy(tile,facts);}catch(IllegalArgumentException ex){return Batch.no(cohort,ex.getMessage(),tiles);}
   var packed=packer.encodeCertifiedFast(old.encoded(),raw,ids,old.encoded().epoch());if(!packed.eligible())return Batch.no(cohort,packed.fallbackReason(),tiles);
   var updated=new FastTilePage(packed.page(),facts,raw,d.sequence(),old.lightRevision(),exact?Lighting.EXACT:Lighting.PROVISIONAL,deadline);
   next.put(tile,updated);changes.add(new Transition(old,updated,core,halo));
  }
  // Source light can propagate beyond the raw 12^3 geometry halo (including a vertical skylight
  // column). Do not assume the halo bounds lighting. Mark EVERY unproved active tile provisional;
  // no new map packet when bytes are unchanged, but state epoch advances for light-repair binding.
  for(var entry:cohort.active().entrySet())if(!tiles.contains(entry.getKey())&&!authority.verifyUnchangedCompleteLightDomain(d,entry.getKey())){
   var old=entry.getValue();if(!emptyCracks(old.encoded())||old.lighting()==Lighting.PROVISIONAL&&tick>=old.provisionalDeadlineTick())return Batch.no(cohort,"affected remote light domain cannot be safely retained",cohort.active().keySet());
   long deadline=old.lighting()==Lighting.PROVISIONAL?old.provisionalDeadlineTick():Math.addExact(tick,provisionalMaxTicks);
   var updated=new FastTilePage(old.encoded(),old.facts(),old.raw(),d.sequence(),old.lightRevision(),Lighting.PROVISIONAL,deadline);
   next.put(entry.getKey(),updated);changes.add(new Transition(old,updated,Set.of(),Set.of()));
  }
  return new Batch(true,"",cohort,new Cohort(cohort.world(),cohort.sourceSession(),d.sequence(),next),changes,Set.of());
 }
 Batch prepareLightRepair(Cohort cohort,List<LightRepair> receipts,long tick){
  var next=new LinkedHashMap<>(cohort.active());var changes=new ArrayList<Transition>();var seen=new HashSet<OwnerRawTileGate.Tile>();
  for(var r:receipts){var old=cohort.active().get(r.tile());if(old==null||!seen.add(r.tile())||!cohort.sourceSession().equals(r.sourceSession())||old.stateGeneration()!=r.stateGeneration()||r.lightRevision()<=old.lightRevision()||!old.facts().equals(r.exactStateFacts())||!authority.verifyExactLightRepair(r))return Batch.no(cohort,"stale/foreign or nonexact native light repair",Set.of());
   if(!emptyCracks(old.encoded())||old.lighting()==Lighting.PROVISIONAL&&tick>=old.provisionalDeadlineTick())return Batch.no(cohort,"light repair no longer admits current tile",Set.of(r.tile()));
   var raw=new ArrayList<>(old.raw());for(int i=0;i<1728;i++){var c=raw.get(i);var l=r.light().get(i);raw.set(i,new OwnerRawContextGate.Cell(c.wire(),l.sky(),l.block(),c.aux(),c.materialWire(),c.shapeFlags()));}
   var packed=packer.encodeCertifiedFast(old.encoded(),raw,old.encoded().legacy(),old.encoded().epoch());if(!packed.eligible())return Batch.no(cohort,packed.fallbackReason(),Set.of(r.tile()));
   var updated=new FastTilePage(packed.page(),old.facts(),raw,old.stateGeneration(),r.lightRevision(),Lighting.EXACT,0);next.put(r.tile(),updated);changes.add(new Transition(old,updated,Set.of(),Set.of()));
  }
  return new Batch(true,"",cohort,new Cohort(cohort.world(),cohort.sourceSession(),cohort.sequence(),next),changes,Set.of());
 }
 Set<OwnerRawTileGate.Tile> expired(Cohort c,long tick){var out=new HashSet<OwnerRawTileGate.Tile>();for(var e:c.active().entrySet())if(e.getValue().lighting()==Lighting.PROVISIONAL&&tick>=e.getValue().provisionalDeadlineTick())out.add(e.getKey());return Set.copyOf(out);}
}
