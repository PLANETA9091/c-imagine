package dev.cim.f2v;
import org.bukkit.*;import org.bukkit.block.Block;import org.bukkit.block.data.Levelled;import org.bukkit.entity.*;import org.bukkit.persistence.PersistentDataType;import org.bukkit.plugin.Plugin;import org.bukkit.util.BoundingBox;
import java.io.IOException;import java.util.*;
/** Actual main-thread accepted Paper carrier binding for native raw action replies.
 * No per-model renderer request, no chunk load, no change to physical world.
 * Initial cohort is an independently verified original source field. */
final class NativeRawPaperCommitAdapter {
 private static final NamespacedKey DISPLAY_AT=new NamespacedKey("cim","display_at"),DISPLAY_ID=new NamespacedKey("cim","display_id");
 record Before(NativeRawActionReceipt.Receipt receipt,Map<OwnerRawTileGate.At,CommittedRawDelta.Fact> facts){Before{facts=Map.copyOf(facts);}}
 private final Plugin plugin;private final OwnerRawContextGate gate;
 NativeRawPaperCommitAdapter(Plugin plugin,OwnerRawContextGate gate){this.plugin=Objects.requireNonNull(plugin);this.gate=Objects.requireNonNull(gate);}
 private static void require(boolean v,String why)throws IOException{if(!v)throw new IOException(why);}
 // saveFresh writes actual original source SNBT and can invalidate the
 // pre-existing observation's raw text identity. Parse the actual stored
 // compound into typed NBT and compare the independent source action hash.
 static String canonicalSnbt(String snbt)throws IOException{
  if(snbt==null||snbt.isBlank()||snbt.length()>262144)throw new IOException("actual source SNBT missing or oversized");
  try(var bytes=new java.io.ByteArrayOutputStream();var out=new java.io.DataOutputStream(bytes)){
   var compound=net.minecraft.nbt.TagParser.parseCompoundFully(snbt);
   net.minecraft.nbt.NbtIo.write(compound,out);
   out.flush();return NativeRawNbtCanonical.sha(bytes.toByteArray());
  }catch(com.mojang.brigadier.exceptions.CommandSyntaxException|RuntimeException invalid){throw new IOException("actual source SNBT parse refused",invalid);}
 }
 /** The original save route emits saveWithoutMetadata, while original
  * action receipts hash saveWithFullMetadata. Restore ONLY the independently
  * certified Create Copycat block entity type and actual bound coordinate.
  * Existing envelope values must match; all payload tags remain unchanged. */
 static String canonicalCopycatSnbt(String snbt,OwnerRawTileGate.At at)throws IOException{
  if(snbt==null||snbt.isBlank()||snbt.length()>262144)throw new IOException("actual source SNBT missing or oversized");
  try(var bytes=new java.io.ByteArrayOutputStream();var out=new java.io.DataOutputStream(bytes)){
   var c=net.minecraft.nbt.TagParser.parseCompoundFully(snbt);
   if(c.contains("id")&&!c.getString("id").orElse("").equals("create:copycat"))throw new IOException("foreign source metadata type");
   String[] keys={"x","y","z"};int[] coords={at.x(),at.y(),at.z()};
   for(int i=0;i<3;i++){if(c.contains(keys[i])&&c.getInt(keys[i]).orElse(Integer.MIN_VALUE)!=coords[i])throw new IOException("foreign source metadata position");c.putInt(keys[i],coords[i]);}
   c.putString("id","create:copycat");
   net.minecraft.nbt.NbtIo.write(c,out);out.flush();return NativeRawNbtCanonical.sha(bytes.toByteArray());
  }catch(com.mojang.brigadier.exceptions.CommandSyntaxException|RuntimeException invalid){throw new IOException("actual source SNBT parse refused",invalid);}
 }
 private static String modId(String state){int k=state.indexOf('[');return k<0?state:state.substring(0,k);}
 private static boolean same(String a,String b){return a!=null&&b!=null&&OwnerRawTileGate.normalized(a).equals(OwnerRawTileGate.normalized(b));}
 private static boolean full(Block block){
  var boxes=block.getCollisionShape().getBoundingBoxes();if(boxes.size()!=1)return false;BoundingBox b=boxes.iterator().next();
  return box(b,0,0,0)||box(b,block.getX(),block.getY(),block.getZ());
 }
 private static boolean box(BoundingBox b,double x,double y,double z){return b.getMinX()==x&&b.getMinY()==y&&b.getMinZ()==z&&b.getMaxX()==x+1&&b.getMaxY()==y+1&&b.getMaxZ()==z+1;}
 private record Display(int id,UUID uuid,String model){}
 private final class Current {
  final World world;
  final Map<OwnerRawTileGate.Column,Map<OwnerRawTileGate.At,List<Display>>> displays=new HashMap<>();
  final Map<OwnerRawTileGate.Column,Map<OwnerRawTileGate.At,NativeDynamicActionReceipt.Observation>> entityReceipts=new HashMap<>();
  Current(World world){this.world=world;}
  List<Display> displays(OwnerRawTileGate.At at)throws IOException{
   var col=new OwnerRawTileGate.Column(at.x()>>4,at.z()>>4);var index=displays.get(col);
   if(index==null){
    require(world.isChunkLoaded(col.cx(),col.cz()),"actual carrier chunk unloaded");var chunk=world.getChunkAt(col.cx(),col.cz());require(chunk.isEntitiesLoaded(),"actual carrier entity chunk unavailable");
    index=new HashMap<>();for(Entity e:chunk.getEntities()){
     if(!(e instanceof ItemDisplay d)||!d.isValid())continue;var m=d.getPersistentDataContainer();
     String where=m.get(DISPLAY_AT,PersistentDataType.STRING),id=m.get(DISPLAY_ID,PersistentDataType.STRING);if(where==null||id==null)continue;
     String[] xyz=where.split(",",-1);if(xyz.length!=3)throw new IOException("invalid source display position");
     try{var p=new OwnerRawTileGate.At(Integer.parseInt(xyz[0]),Integer.parseInt(xyz[1]),Integer.parseInt(xyz[2]));
      index.computeIfAbsent(p,q->new ArrayList<>()).add(new Display(d.getEntityId(),d.getUniqueId(),id));}
     catch(NumberFormatException ex){throw new IOException("invalid source display coordinate",ex);}
    }displays.put(col,index);
   }return index.getOrDefault(at,List.of());
  }
  NativeDynamicActionReceipt.Observation entity(OwnerRawTileGate.At at)throws IOException{
   var col=new OwnerRawTileGate.Column(at.x()>>4,at.z()>>4);var map=entityReceipts.get(col);
   if(map==null){map=new HashMap<>();for(var obs:NativeDynamicContextTrial.capture(plugin,world,col.cx(),col.cz())){
    var p=obs.cell();require(world.getUID().equals(obs.world()),"foreign native entity receipt");require(map.put(new OwnerRawTileGate.At(p.x(),p.y(),p.z()),obs)==null,"duplicate entity");
   }entityReceipts.put(col,map);}return map.get(at);
  }
  CommittedRawDelta.Fact capture(OwnerRawTileGate.At at,NativeRawActionReceipt.Raw raw,String lightSignature)throws IOException{
   require(Bukkit.isPrimaryThread()&&world.isChunkLoaded(at.x()>>4,at.z()>>4)&&at.y()>=world.getMinHeight()&&at.y()<world.getMaxHeight(),"actual source cell unavailable");
   var src=gate.source(raw.state());require(src!=null&&src.wire()==raw.wire(),"native source registry/canonical mismatch");
   Block b=world.getBlockAt(at.x(),at.y(),at.z());var pdc=b.getChunk().getPersistentDataContainer();
   String suffix=at.x()+"_"+at.y()+"_"+at.z();String stored=LiveBridge.placedState(plugin,b),marker=pdc.get(new NamespacedKey("cim","disp_"+suffix),PersistentDataType.STRING),
    door=pdc.get(new NamespacedKey("cim","door_"+suffix),PersistentDataType.STRING),rawCollision=pdc.get(new NamespacedKey("cim","col_"+suffix),PersistentDataType.STRING),collision=OwnerRawContextGate.canonicalCollisionMarker(rawCollision);
   var ids=displays(at);CommittedRawDelta.Kind kind;UUID primary=null;String entitySha=null;var legacy=new LinkedHashMap<Integer,UUID>();
   if(stored==null&&marker==null&&door==null&&ids.isEmpty()){
    if(src.air()){require(b.getType().isAir(),"source air not actual air");kind=CommittedRawDelta.Kind.AIR;}
    else{require(same(raw.state(),b.getBlockData().getAsString()),"ordinary target native state mismatch");
     if(src.full()){require(full(b),"ordinary full collision mismatch");kind=CommittedRawDelta.Kind.NATIVE_FULL;}
     else{require(src.ordinaryPartial(),"ordinary target shape unknown");kind=CommittedRawDelta.Kind.NATIVE_PARTIAL;}
    }
    collision=null;
   }else{
    require(door==null&&same(stored,raw.state())&&marker!=null&&!ids.isEmpty(),"source carrier marker/actual legacy missing");int sep=marker.indexOf('|');
    require(sep>0,"invalid source carrier identity");String id=marker.substring(0,sep);require(id.equals(modId(raw.state()))&&id.equals(DisplayCarriers.idAt(b)),"actual source mod id mismatch");
    try{primary=UUID.fromString(marker.substring(sep+1));}catch(IllegalArgumentException ex){throw new IOException("invalid primary identity",ex);}
    boolean found=false;for(var d:ids){require(id.equals(d.model())&&legacy.put(d.id(),d.uuid())==null,"foreign/duplicate actual legacy");found|=primary.equals(d.uuid());}require(found,"primary display not present");
    if(src.copycat()){
     // Preserve exact LIGHT level, serialized source marker and actual Shulker proxy count.
     var data=b.getBlockData();int level=data instanceof Levelled l?l.getLevel():-1;int proxies=CarrierCollision.proxyCount(b);
     if(!(b.getType()==Material.LIGHT&&level==0&&Objects.equals(collision,src.expectedCollisionMarker())&&proxies>0))throw new IOException(RawCopycatCollisionDiagnostics.details(b,src,rawCollision,collision,level,proxies));
     var obs=entity(at);
     if(obs!=null&&same(obs.state(),raw.state()))entitySha=NativeRawNbtCanonical.sha(obs.nativeEntityNbt());
     if(entitySha==null||!entitySha.equals(raw.entitySha())){
      String key=suffix+"_"+id.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9._-]","_");
      String snbt=pdc.get(new NamespacedKey(plugin,"be_"+key),PersistentDataType.STRING);
      entitySha=canonicalCopycatSnbt(snbt,at);
     }
     require(Objects.equals(entitySha,raw.entitySha()),"actual typed BE bytes differ from independently accepted source identity");kind=CommittedRawDelta.Kind.CUSTOM_COPYCAT;
    }else{
     require(src.full()&&src.drawFull()&&b.getType()==Material.BARRIER&&full(b)&&raw.entitySha().equals("-"),"custom full carrier mismatch");kind=CommittedRawDelta.Kind.CUSTOM_FULL;collision=null;
    }
   }
   var physical=new CommittedRawDelta.Physical(kind,CommittedRawDelta.RawOnlyModel.NONE,primary,entitySha,collision,legacy);
   var f=new CommittedRawDelta.Fact(raw.wire(),raw.state(),raw.material(),raw.flags(),raw.emission(),lightSignature,physical);
   require(raw.matches(f),"actual source physical binding differs");return f;
  }
 }
 /** Prior active page facts must still match actual Paper world before applyPlacements,
  * not only the cached raw page. All overlapping cores/halos must agree. */
 Before before(World world,NativeRawActionReceipt.Receipt receipt,Collection<FastRawBatchPlanner.Cohort> active)throws IOException{
  require(Bukkit.isPrimaryThread()&&world.getUID().equals(receipt.world()),"foreign original use");
  var current=new Current(world);var facts=new LinkedHashMap<OwnerRawTileGate.At,CommittedRawDelta.Fact>();
  for(var row:receipt.rows()){
   CommittedRawDelta.Fact prior=null;for(var cohort:active){
    if(!cohort.world().equals(receipt.world()))continue;
    for(var tile:cohort.active().entrySet()){int i=FastRawBatchPlanner.index(tile.getKey(),row.at());if(i<0)continue;var f=tile.getValue().facts().get(i);require(prior==null||prior.equals(f),"active raw halos disagree");prior=f;}
   }
   // Source row outside active render cohort still must have actual physical
   // identity. This token is NOT an exact source light semantics certificate.
   String sig=prior==null?NativeRawActionReceipt.sha(receipt.closureSha()+"|before|"+row.at()):prior.lightSignatureSha();
   var fact=current.capture(row.at(),row.before(),sig);require(prior==null||fact.equals(prior),"actual precommit carrier differs from active raw source");
   facts.put(row.at(),fact);
  }return new Before(receipt,facts);
 }
 /** The genuine break reply invalidates the source BE ledger before returning.
  * Capture real current carrier, shape and NBT against the already qualified
  * active facts BEFORE dispatch. Later bind only the exact returned source
  * closure and refuse edits outside this bounded pre-break witness. */
 Map<OwnerRawTileGate.At,CommittedRawDelta.Fact> preBreak(World world,OwnerRawTileGate.At center,Collection<FastRawBatchPlanner.Cohort> active)throws IOException{
  require(Bukkit.isPrimaryThread(),"pre-break carrier read must be main thread");
  var current=new Current(world);var captured=new LinkedHashMap<OwnerRawTileGate.At,CommittedRawDelta.Fact>();
  for(int dx=-1;dx<=1;dx++)for(int dy=-1;dy<=1;dy++)for(int dz=-1;dz<=1;dz++){
   var at=new OwnerRawTileGate.At(center.x()+dx,center.y()+dy,center.z()+dz);CommittedRawDelta.Fact prior=null;
   for(var cohort:active){if(!world.getUID().equals(cohort.world()))continue;for(var tile:cohort.active().entrySet()){
    int i=FastRawBatchPlanner.index(tile.getKey(),at);if(i<0)continue;var fact=tile.getValue().facts().get(i);require(prior==null||prior.equals(fact),"pre-break halo conflict");prior=fact;
   }}
   if(prior==null)continue;
   try{
    String hash=Objects.toString(prior.physical().nativeEntitySha(),"-");
    if(prior.physical().kind()==CommittedRawDelta.Kind.CUSTOM_COPYCAT&&Boolean.getBoolean("cim.rawRendererPrivateTrial")){
     var b=world.getBlockAt(at.x(),at.y(),at.z());String suffix=at.x()+"_"+at.y()+"_"+at.z();String id=modId(prior.canonical());
     String key=suffix+"_"+id.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9._-]","_");
     String actualSnbt=b.getChunk().getPersistentDataContainer().get(new NamespacedKey(plugin,"be_"+key),PersistentDataType.STRING);
     hash=canonicalCopycatSnbt(actualSnbt,at);
     if(at.equals(center))plugin.getLogger().info("CIM_RAW_BREAK_PRE_NBT exact="+hash.equals(prior.physical().nativeEntitySha()));
    }
    var raw=new NativeRawActionReceipt.Raw(prior.wire(),prior.canonical(),prior.materialWire(),prior.shapeFlags(),prior.emission(),hash,prior.lightSignatureSha());
    var fact=current.capture(at,raw,prior.lightSignatureSha());if(fact.equals(prior))captured.put(at,fact);
   }
   catch(IOException|RuntimeException refused){if(at.equals(center))throw refused;}
  }
  require(captured.containsKey(center),"actual pre-break center not qualified");
  return Map.copyOf(captured);
 }
 Before bindPreBreak(NativeRawActionReceipt.Receipt receipt,Map<OwnerRawTileGate.At,CommittedRawDelta.Fact> captured)throws IOException{
  var facts=new LinkedHashMap<OwnerRawTileGate.At,CommittedRawDelta.Fact>();
  for(var row:receipt.rows()){var fact=captured.get(row.at());
   if(Boolean.getBoolean("cim.rawRendererPrivateTrial")&&(fact==null||!row.before().matches(fact)))plugin.getLogger().warning("CIM_RAW_BREAK_BIND_EXPECTED at="+row.at()+" source="+row.before()+" captured="+fact);
   require(fact!=null&&row.before().matches(fact),"source break closure outside exact pre-dispatch snapshot");facts.put(row.at(),fact);}
  return new Before(receipt,facts);
 }
 /** After actual applyPlacements and commitDynamicAction, caller supplies
  * the exact accepted source change set, including BE-only action. */
 CommittedRawDelta after(World world,Before prior,Set<OwnerRawTileGate.At> actualAccepted,UUID session,long sequence,Map<OwnerRawTileGate.Column,Long> revisions)throws IOException{
  require(Bukkit.isPrimaryThread()&&world.getUID().equals(prior.receipt().world())&&actualAccepted.equals(prior.facts.keySet()),"actual accepted source closure differs");
  var now=new Current(world);var facts=new LinkedHashMap<OwnerRawTileGate.At,CommittedRawDelta.Fact>();
  for(var row:prior.receipt.rows()){
   // Until complete original light domain semantics are proven, a newly
   // committed geometry receipt is provisional and cannot certify unchanged lighting.
   String sig=row.before().opticsSha().equals(row.after().opticsSha())?prior.facts.get(row.at()).lightSignatureSha():NativeRawActionReceipt.sha(prior.receipt.closureSha()+"|after|"+row.at()+"|"+row.after().opticsSha());
   facts.put(row.at(),now.capture(row.at(),row.after(),sig));
  }
  return NativeRawActionReceipt.bind(prior.receipt,new NativeRawActionReceipt.Accepted(world.getUID(),session,prior.receipt.nonce(),sequence,prior.facts,facts,revisions));
 }
 /** Recheck actual physical facts immediately before publication, without
  * any original per-model render request. */
 boolean current(World world,NativeRawActionReceipt.Receipt receipt,CommittedRawDelta delta){
  try{var current=new Current(world);if(!world.getUID().equals(delta.world())||!receipt.nonce().equals(delta.actionNonce())||!receipt.closureSha().equals(delta.closureSha()))return false;
   var edits=new HashMap<OwnerRawTileGate.At,CommittedRawDelta.Edit>();for(var e:delta.edits())edits.put(e.at(),e);
   for(var row:receipt.rows()){var e=edits.get(row.at());if(e==null||!current.capture(row.at(),row.after(),e.after().lightSignatureSha()).equals(e.after()))return false;}return edits.size()==receipt.rows().size();
  }catch(IOException|RuntimeException refused){return false;}
 }
}
