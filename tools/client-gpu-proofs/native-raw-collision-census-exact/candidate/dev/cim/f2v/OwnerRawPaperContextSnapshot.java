package dev.cim.f2v;
import org.bukkit.*;import org.bukkit.block.Block;import org.bukkit.block.data.Levelled;import org.bukkit.persistence.PersistentDataType;import org.bukkit.plugin.Plugin;import java.io.*;import java.util.*;import java.util.concurrent.*;import java.util.function.Supplier;
/** New tag54 owner source receipt. No packets, entities, collision or activation mutations. */
final class OwnerRawPaperContextSnapshot {
 record Identity(OwnerRawContextGate.Physical physical,UUID primary,String originalEntitySha,String canonicalEntitySha,String collisionMarker,int proxyCount){}
 record Captured(OwnerRawPaperSnapshot.Captured base,Map<OwnerRawTileGate.At,Identity> identities){Captured{identities=Map.copyOf(identities);}}
 record Prepared(OwnerRawContextGate.Plan gate,Map<Integer,UUID> actualLegacyIds,UUID sourceSession,List<CommittedRawDelta.Fact> facts){
  Prepared{actualLegacyIds=Map.copyOf(actualLegacyIds);facts=List.copyOf(facts);}
  Prepared(OwnerRawContextGate.Plan gate,Map<Integer,UUID> actualLegacyIds,UUID sourceSession){this(gate,actualLegacyIds,sourceSession,List.of());}
 }
 // The original Paper be_ marker is SNBT text, NOT base64. Only the
 // original action ledger knows the exact native binary NBT corresponding
 // to the current PDC/carrier and its proven source neighborhood.
 static String nativeEntitySha(NativeDynamicActionReceipt.Observation obs)throws IOException{
  if(obs==null)return null;byte[] bytes=obs.nativeEntityNbt();if(bytes.length==0||bytes.length>262144)throw new IOException("invalid original entity receipt");
  try{return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes));}catch(java.security.NoSuchAlgorithmException ex){throw new IOException(ex);}
 }
 private static UUID primary(Block b,OwnerRawTileGate.At at,List<OwnerRawPaperSnapshot.LegacyDisplay> displays)throws IOException{
  String marker=b.getChunk().getPersistentDataContainer().get(new NamespacedKey("cim","disp_"+at.x()+"_"+at.y()+"_"+at.z()),PersistentDataType.STRING);if(marker==null)return null;int bar=marker.indexOf('|');if(bar<0)return null;try{UUID id=UUID.fromString(marker.substring(bar+1));return displays.stream().anyMatch(e->e.uuid().equals(id)&&e.modId().equals(marker.substring(0,bar)))?id:null;}catch(IllegalArgumentException ex){throw new IOException("malformed current primary identity",ex);}}
 static Captured capture(Plugin plugin,World world,OwnerRawTileGate.Tile tile,Map<String,String> carriers,OwnerRawContextGate gate)throws IOException{
  var base=OwnerRawPaperSnapshot.capture(plugin,world,tile,carriers);
  var nativeEntities=new HashMap<OwnerRawTileGate.At,NativeDynamicActionReceipt.Observation>();
  for(var col:tile.columns())for(var observation:NativeDynamicContextTrial.capture(plugin,world,col.cx(),col.cz())){
   var p=observation.cell();var at=new OwnerRawTileGate.At(p.x(),p.y(),p.z());
   if(!world.getUID().equals(observation.world())||nativeEntities.put(at,observation)!=null)throw new IOException("foreign/duplicate current native entity observation");
  }
var identities=new LinkedHashMap<OwnerRawTileGate.At,Identity>();
  for(var row:base.rows()){var at=new OwnerRawTileGate.At(row.x(),row.y(),row.z());var b=world.getBlockAt(at.x(),at.y(),at.z());var displays=base.legacy().getOrDefault(at,List.of());var src=gate.source(row.canonical());var old=base.physical().get(at);OwnerRawContextGate.Physical p=OwnerRawContextGate.Physical.UNSUPPORTED;UUID primary=null;String hash=null,canonicalHash=null,collision=null;int proxies=0;
   if(src!=null&&src.copycat())RawCopycatCollisionDiagnostics.note(b,src);
   if(old==OwnerRawTileGate.Physical.AIR)p=OwnerRawContextGate.Physical.AIR;
   else if(old==OwnerRawTileGate.Physical.ORDINARY_NATIVE_FULL_CUBE)p=OwnerRawContextGate.Physical.NATIVE_FULL;
   else if(old==OwnerRawTileGate.Physical.INVISIBLE_CUSTOM_DISPLAY){primary=primary(b,at,displays);if(primary!=null)p=OwnerRawContextGate.Physical.CUSTOM_FULL;}
   else if(src!=null&&src.copycat()&&row.storedState()!=null&&row.displayId()!=null&&row.doorState()==null&&b.getType()==Material.LIGHT&&b.getBlockData() instanceof Levelled level&&level.getLevel()==0&&row.displayId().equals(DisplayCarriers.idAt(b))&&!displays.isEmpty()&&displays.stream().allMatch(e->e.modId().equals(row.displayId()))){
    primary=primary(b,at,displays);var pdc=b.getChunk().getPersistentDataContainer();String suffix=at.x()+"_"+at.y()+"_"+at.z();String id=row.displayId().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9._-]","_");String nbt=pdc.get(new NamespacedKey(plugin,"be_"+suffix+"_"+id),PersistentDataType.STRING);var observation=nativeEntities.get(at);
    if(nbt!=null&&!nbt.isBlank()&&observation!=null&&OwnerRawTileGate.normalized(observation.state()).equals(OwnerRawTileGate.normalized(row.canonical()))){hash=nativeEntitySha(observation);canonicalHash=NativeRawNbtCanonical.sha(observation.nativeEntityNbt());}
    collision=OwnerRawContextGate.canonicalCollisionMarker(pdc.get(new NamespacedKey("cim","col_"+suffix),PersistentDataType.STRING));proxies=CarrierCollision.proxyCount(b);
    // Existing source collision marker rounds to three decimals. Do not remove/recreate physical proxies.
    if(primary!=null&&Objects.equals(collision,src.expectedCollisionMarker())&&proxies>0)p=OwnerRawContextGate.Physical.CUSTOM_COPYCAT;
   }else if(src!=null&&src.ordinaryPartial()&&row.storedState()==null&&row.displayId()==null&&row.doorState()==null&&displays.isEmpty()&&OwnerRawTileGate.normalized(row.canonical()).equals(OwnerRawTileGate.normalized(row.physicalState())))p=OwnerRawContextGate.Physical.NATIVE_PARTIAL;
   identities.put(at,new Identity(p,primary,hash,canonicalHash,collision,proxies));
  }return new Captured(base,identities);
 }
 static CompletableFuture<Prepared> prepare(Plugin plugin,World world,OwnerRawTileGate.Tile tile,UUID sourceSession,Supplier<Map<String,String>> carrierKeys,OwnerRawContextGate gate){
  if(!Bukkit.isPrimaryThread()||!Boolean.getBoolean("cim.rawVoxelOwnerTrial")||sourceSession==null||!world.getUID().equals(tile.world()))return CompletableFuture.failedFuture(new IOException("raw owner context trial/session unavailable"));
  int ox=tile.x()-2,oy=tile.y()-2,oz=tile.z()-2;var current=NativeLightCoordinator.rawCurrentRevisions(world,ox,oz);if(current==null)return CompletableFuture.failedFuture(new IOException("raw source revision unavailable"));Captured before;try{before=capture(plugin,world,tile,carrierKeys.get(),gate);}catch(Exception e){return CompletableFuture.failedFuture(e);}
  return NativeLightCoordinator.requestExactRawContextTileSamples(world,ox,oy,oz,current).thenApply(receipt->{if(!Bukkit.isPrimaryThread())throw new CompletionException(new IOException("raw source context not main thread"));try{
   if(!receipt.attestation().exact()||!sourceSession.equals(receipt.attestation().sourceSession())||!current.equals(receipt.revisions())||!current.equals(NativeLightCoordinator.rawCurrentRevisions(world,ox,oz)))throw new IOException("source context session/revision changed");var after=capture(plugin,world,tile,carrierKeys.get(),gate);if(!before.equals(after))throw new IOException("source state, material PDC/physical incarnation or collision identity changed");
   var revisions=new LinkedHashMap<OwnerRawTileGate.Column,OwnerRawTileGate.Revision>();for(var e:current.entrySet())revisions.put(new OwnerRawTileGate.Column(e.getKey().x(),e.getKey().z()),new OwnerRawTileGate.Revision(e.getValue(),e.getValue()));
   var rows=new ArrayList<OwnerRawContextGate.Row>(1728);var actualIds=new LinkedHashMap<Integer,UUID>();for(var row:after.base().rows()){var at=new OwnerRawTileGate.At(row.x(),row.y(),row.z());var pos=new NativeLightWire.SamplePos(at.x(),at.y(),at.z());var context=receipt.samples().get(pos);var rev=revisions.get(new OwnerRawTileGate.Column(at.x()>>4,at.z()>>4));if(context==null||rev==null)throw new IOException("source context missing row");var ids=new LinkedHashSet<Integer>();for(var d:after.base().legacy().getOrDefault(at,List.of())){var old=actualIds.put(d.nativeId(),d.uuid());if(old!=null&&!old.equals(d.uuid()))throw new IOException("legacy entity native ID reused");ids.add(d.nativeId());}var identity=after.identities().get(at);rows.add(new OwnerRawContextGate.Row(at,row.canonical(),identity.physical(),ids,identity.primary(),identity.originalEntitySha(),receipt.entities().get(pos),context,rev.state(),rev.light()));}
   var snapshot=new OwnerRawContextGate.Snapshot(tile,sourceSession,revisions,rows);var plan=gate.prepare(snapshot,sourceSession,revisions);
   if(!plan.eligible())return new Prepared(plan,actualIds,sourceSession);
   var facts=new ArrayList<CommittedRawDelta.Fact>(1728);
   for(int i=0;i<1728;i++){
    var row=after.base().rows().get(i);var at=new OwnerRawTileGate.At(row.x(),row.y(),row.z());var identity=after.identities().get(at);var cell=plan.raw().get(i);
    var kind=switch(identity.physical()){
     case AIR->CommittedRawDelta.Kind.AIR;case NATIVE_FULL->CommittedRawDelta.Kind.NATIVE_FULL;case NATIVE_PARTIAL->CommittedRawDelta.Kind.NATIVE_PARTIAL;case CUSTOM_FULL->CommittedRawDelta.Kind.CUSTOM_FULL;case CUSTOM_COPYCAT->CommittedRawDelta.Kind.CUSTOM_COPYCAT;default->throw new IOException("unqualified initial physical cell");};
    var ids=new LinkedHashMap<Integer,UUID>();for(var display:after.base().legacy().getOrDefault(at,List.of()))if(ids.put(display.nativeId(),display.uuid())!=null)throw new IOException("duplicate actual initial legacy");
    var physical=new CommittedRawDelta.Physical(kind,CommittedRawDelta.RawOnlyModel.NONE,identity.primary(),identity.canonicalEntitySha(),identity.collisionMarker(),ids);
    // Exact initial native light field has been witnessed, but this token
    // alone does not assert unchanged light semantics after an edit.
    var revision=revisions.get(new OwnerRawTileGate.Column(at.x()>>4,at.z()>>4));String sig=NativeRawActionReceipt.sha(sourceSession+"|"+at+"|"+revision+"|"+cell.wire()+"|"+cell.sky()+"|"+cell.block()+"|"+cell.materialWire()+"|"+cell.shapeFlags()+"|"+identity.originalEntitySha());
    facts.add(new CommittedRawDelta.Fact(cell.wire(),row.canonical(),cell.materialWire(),cell.shapeFlags(),0,sig,physical));
   }
   return new Prepared(plan,actualIds,sourceSession,facts);
  }catch(Exception e){throw new CompletionException(e);}});
 }
}
