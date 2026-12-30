package dev.cim.live;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.world.LevelChunkAuxiliaryLightManager;
import java.io.*;
import java.util.*;
/** Exact detached multi-entity native load observation. No owner world writes,
 * no action replay, no synthetic auxiliary light. Every supplied original BE
 * is loaded in the read-only native neighborhood. A second reversed load
 * order must give identical original NBT, emissions and auxiliary rows. */
final class NativeDynamicMultiBeReplica {
 private static final int MAX_TAG=262144;
 record Context(CompoundTag entity,ListTag aux,int emission){}
 private NativeDynamicMultiBeReplica(){}
 static String capture(NativeDynamicActionObservation.Request request,RegistryAccess.Frozen registry,BlockPos center,Map<BlockPos,BlockState> exact,Map<BlockPos,CompoundTag> tags)throws IOException{
  if(request==null||exact.size()!=27||tags.size()<2||tags.size()>27||!tags.containsKey(center))throw new IOException("invalid exact multi-BE context");
  var required=new HashSet<BlockPos>();
  for(var e:exact.entrySet())if(e.getValue().hasBlockEntity())required.add(e.getKey());
  if(!required.equals(tags.keySet())||!exact.get(center).hasDynamicLightEmission())throw new IOException("missing source dynamic BE context");
  var order=new ArrayList<>(tags.keySet());order.sort(Comparator.comparingLong(BlockPos::asLong));
  var a=observe(registry,exact,tags,order);Collections.reverse(order);var b=observe(registry,exact,tags,order);
  if(!a.equals(b))throw new IOException("native multi-BE load order dependent");
  var r=a.get(center);String aux="-";
  if(r.aux()!=null){var wrap=new CompoundTag();wrap.put("auxiliary",r.aux());aux=tag(wrap);}
  return String.join("\t","native-dynamic-context",request.world().toString(),request.nonce().toString(),
    Integer.toString(center.getX()),Integer.toString(center.getY()),Integer.toString(center.getZ()),
    BlockStateParser.serialize(exact.get(center)),Integer.toString(r.emission()),tag(r.entity()),aux);
 }
 static Map<BlockPos,Context> observe(RegistryAccess.Frozen registry,Map<BlockPos,BlockState> exact,Map<BlockPos,CompoundTag> tags,List<BlockPos> order)throws IOException{
  try{
   var replicas=new LinkedHashMap<BlockPos,BlockEntity>();
   for(var p:order){
    var state=exact.get(p);var raw=tags.get(p);
    if(raw==null||!raw.contains("id")||!raw.contains("x")||!raw.contains("y")||!raw.contains("z")||raw.getInt("x")!=p.getX()||raw.getInt("y")!=p.getY()||raw.getInt("z")!=p.getZ())throw new IOException("invalid original neighbor entity position");
    var entity=BlockEntity.loadStatic(p,state,raw.copy(),registry);
    if(entity==null||entity.getBlockState()!=state||!entity.getType().isValid(state)||!p.equals(entity.getBlockPos()))throw new IOException("original neighbor replica refused");
    replicas.put(p,entity);
   }
   var store=new FacadeLevel(registry);var isolated=FacadeServerLevel.create(store);
   store.loadDynamicSnapshot(exact,replicas);
   try{
    for(var p:order)replicas.get(p).onLoad();
    var emissions=new HashMap<BlockPos,Integer>();
    for(var p:order){int emission=exact.get(p).getLightEmission(isolated,p);if(emission<0||emission>15)throw new IOException("native emission range");emissions.put(p,emission);}
    var auxByPos=new HashMap<BlockPos,ListTag>();var seenManagers=Collections.newSetFromMap(new IdentityHashMap<LevelChunkAuxiliaryLightManager,Boolean>());
    for(var p:order){
     var manager=isolated.getAuxLightManager(p);
     if(!(manager instanceof LevelChunkAuxiliaryLightManager actual))throw new IOException("native multi-BE auxiliary manager unavailable");
     if(!seenManagers.add(actual))continue;
     var rows=actual.serializeNBT(registry);
     if(rows!=null)for(int i=0;i<rows.size();i++){
      var row=rows.getCompound(i);if(!row.contains("pos"))throw new IOException("native aux position absent");
      var at=BlockPos.of(row.getLong("pos"));if(!tags.containsKey(at)||auxByPos.containsKey(at))throw new IOException("native aux outside exact entities or duplicate");
      var list=new ListTag();list.add(row.copy());auxByPos.put(at,list);
     }
    }
    var out=new HashMap<BlockPos,Context>();
    for(var p:order){
     var raw=tags.get(p);var now=replicas.get(p).saveWithFullMetadata(registry);
     if(!raw.equals(now))throw new IOException("native load mutated original entity tag");
     out.put(p,new Context(now.copy(),auxByPos.get(p),emissions.get(p)));
    }
    return Map.copyOf(out);
   }finally{store.endMiningRead();}
  }catch(RuntimeException|LinkageError failure){throw new IOException("exact native multi-BE context gap",failure);}
 }
 private static String tag(CompoundTag exact)throws IOException{
  var bytes=new ByteArrayOutputStream();try(var out=new DataOutputStream(bytes)){NbtIo.write(exact,out);}
  byte[] raw=bytes.toByteArray();if(raw.length==0||raw.length>MAX_TAG)throw new IOException("bounded original action NBT");
  return Base64.getEncoder().encodeToString(raw);
 }
}
