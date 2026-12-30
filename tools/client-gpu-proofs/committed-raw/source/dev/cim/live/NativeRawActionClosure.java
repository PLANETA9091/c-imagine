package dev.cim.live;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import com.simibubi.create.content.decoration.copycat.CopycatBlock;
import com.simibubi.create.content.decoration.copycat.CopycatBlockEntity;
/**
 * Source-only opt-in hook. Reads the actual original facade before and after
 * the genuine original use, while its seeded surroundings are still present.
 * Does not call a renderer or a light solver. Missing coverage, unknown flags,
 * unsupported mod BE and mutation outside actual recorded write set refuse.
 * The target MUST separately verify accepted writes/physical incarnations;
 * this provisional source evidence alone never authorizes gameplay changes.
 */
final class NativeRawActionClosure {
 static final int MAX=64,REGISTRY_COUNT=77600;
 record Raw(int wire,String state,int material,int flags,int emission,String entitySha,String opticsSha){
  String row(){return String.join("\t",Integer.toString(wire),state,Integer.toString(material),Integer.toString(flags),Integer.toString(emission),entitySha,opticsSha);}
 }
 record Before(UUID world,UUID nonce,Set<BlockPos> seeded,Map<BlockPos,BlockState> originalStates,Map<BlockPos,Raw> originalRaw,BlockPos clicked){}
 // Synchronous source call scope; reset before every use so failed/aborted
 // source actions cannot leak a receipt into a later request.
 private static final ThreadLocal<Before> SCOPED=new ThreadLocal<>();
 static void startScoped(FacadeServerLevel level,String[] head,Map<BlockPos,BlockState> seed,BlockPos clicked){
  SCOPED.remove();if(!Boolean.getBoolean("cim.rawCommittedDelta"))return;
  try{Before b=begin(level,NativeDynamicActionObservation.request(head),seed,clicked);if(b!=null)SCOPED.set(b);}
  catch(RuntimeException|LinkageError refused){SCOPED.remove();}
 }
 // The original break protocol has an explicit per-action metadata line,
 // not a use-on header. It is read only after the actual source BE is restored.
 static void startBreakScoped(FacadeServerLevel level,String[] lines,Map<BlockPos,BlockState> seed,BlockPos clicked){
  SCOPED.remove();if(!Boolean.getBoolean("cim.rawCommittedDelta"))return;
  try{
   NativeDynamicActionObservation.Request binding=null;
   for(String line:lines)if(line.startsWith("raw-action\t")){
    String[] p=line.split("\t",-1);if(binding!=null||p.length!=3)return;
    UUID world=UUID.fromString(p[1]),nonce=UUID.fromString(p[2]);if(!world.toString().equals(p[1])||!nonce.toString().equals(p[2]))return;
    binding=new NativeDynamicActionObservation.Request(world,nonce);
   }
   Before before=begin(level,binding,seed,clicked);if(before!=null)SCOPED.set(before);
  }catch(RuntimeException|LinkageError refused){SCOPED.remove();}
 }
 static String finishBreakScoped(FacadeServerLevel level,Map<BlockPos,BlockState> writes,boolean removed){
  Before b=SCOPED.get();SCOPED.remove();if(b==null||!removed)return "";
  try{return finish(level,b,writes,false,true);}catch(RuntimeException|LinkageError refused){return "";}
 }
 static String finishScoped(FacadeServerLevel level,Map<BlockPos,BlockState> writes,boolean blockActed,net.minecraft.world.InteractionResult actual,String inherited){
  Before b=SCOPED.get();SCOPED.remove();if(b==null)return "";
  try{return finish(level,b,writes,blockActed,actual.consumesAction()&&(blockActed||!"-".equals(inherited)));}
  catch(RuntimeException|LinkageError refused){return "";}
 }
 static String sha(String s){return shaBytes(s.getBytes(StandardCharsets.UTF_8));}
 static String shaBytes(byte[] bytes){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));}catch(Exception e){throw new IllegalStateException(e);}}
 static String nativeEntitySha(net.minecraft.nbt.CompoundTag tag){
  try{var bytes=new java.io.ByteArrayOutputStream();try(var out=new java.io.DataOutputStream(bytes)){net.minecraft.nbt.NbtIo.write(tag,out);}if(bytes.size()==0||bytes.size()>262144)throw new IllegalArgumentException("source entity extent");return NativeRawNbtCanonical.sha(bytes.toByteArray());}
  catch(java.io.IOException e){throw new IllegalArgumentException("source native NBT encoding",e);}
 }
 static boolean cover(Set<BlockPos> cells,BlockPos p){if(!cells.contains(p))return false;for(Direction d:Direction.values())if(!cells.contains(p.relative(d)))return false;return true;}
 static String optics(BlockState s,FacadeServerLevel level,BlockPos p,int emission){
  try{
   var b=new StringBuilder();boolean occlusion=s.canOcclude()&&s.useShapeForLightOcclusion();
   b.append(emission).append('|').append(s.getLightBlock(level,p)).append('|').append(s.propagatesSkylightDown(level,p)).append('|').append(occlusion);
   if(occlusion)for(Direction d:Direction.values()){
    var boxes=new ArrayList<String>();for(var q:s.getFaceOcclusionShape(level,p,d).toAabbs()){
     var coords=new long[]{Double.doubleToLongBits(q.minX),Double.doubleToLongBits(q.minY),Double.doubleToLongBits(q.minZ),Double.doubleToLongBits(q.maxX),Double.doubleToLongBits(q.maxY),Double.doubleToLongBits(q.maxZ)};
     boxes.add(Arrays.toString(coords));
    }Collections.sort(boxes);b.append('|').append(d.name()).append(':').append(boxes);
   }
   return sha(b.toString());
  }catch(RuntimeException refused){throw new IllegalArgumentException("native optical shape unavailable",refused);}
 }
 static Raw raw(FacadeServerLevel level,BlockPos p){
  BlockState s=level.getBlockState(p);int nativeId=Block.BLOCK_STATE_REGISTRY.getId(s);
  if(nativeId<0||nativeId>=REGISTRY_COUNT||!s.getFluidState().isEmpty()||s.hasOffsetFunction())throw new IllegalArgumentException("source state context");
  int flags=0;var shape=s.getShape(level,p,CollisionContext.empty());
  Direction[] order={Direction.DOWN,Direction.UP,Direction.NORTH,Direction.SOUTH,Direction.WEST,Direction.EAST};
  for(int i=0;i<order.length;i++)if(Block.isFaceFull(shape,order[i]))flags|=1<<i;
  if(s.canOcclude())flags|=64;
  float shade=s.getShadeBrightness(level,p);if(Float.floatToIntBits(shade)==Float.floatToIntBits(.2f))flags|=128;
  else if(Float.floatToIntBits(shade)!=Float.floatToIntBits(1f))throw new IllegalArgumentException("source shade");
  int light=s.getLightBlock(level,p);if(light<0||light>15)throw new IllegalArgumentException("source light block");flags|=light<<8;
  if(s.isViewBlocking(level,p))flags|=4096;if(s.isSolidRender(level,p))flags|=16384;
  int emission=level.getLightEmission(p);if(emission!=0)throw new IllegalArgumentException("source emission not qualified");
  int material=0;String entity="-";
  if(s.hasBlockEntity()){
   if(!(s.getBlock() instanceof CopycatBlock)||!(level.getBlockEntity(p) instanceof CopycatBlockEntity be))throw new IllegalArgumentException("unknown source BE");
   var m=be.getMaterial();if(m==null)throw new IllegalArgumentException("missing source material");
   int id=Block.BLOCK_STATE_REGISTRY.getId(m);if(id<0||id>=REGISTRY_COUNT)throw new IllegalArgumentException("source material");
   material=id+1;entity=nativeEntitySha(be.saveWithFullMetadata(level.registryAccess()));
  }
  return new Raw(nativeId+1,BlockStateParser.serialize(s),material,flags,emission,entity,optics(s,level,p,emission));
 }
 static Before begin(FacadeServerLevel level,NativeDynamicActionObservation.Request binding,Map<BlockPos,BlockState> actualSeeded,BlockPos clicked){
  if(binding==null||actualSeeded.isEmpty()||actualSeeded.size()>MAX||!cover(actualSeeded.keySet(),clicked))return null;
  try{
   var states=new LinkedHashMap<BlockPos,BlockState>();var before=new LinkedHashMap<BlockPos,Raw>();
   for(var e:actualSeeded.entrySet()){
    BlockPos p=e.getKey().immutable();BlockState actual=level.getBlockState(p);
    if(actual!=e.getValue())return null;states.put(p,actual);
    // Unsupported unchanged rows need not block an otherwise certified edit.
    if(cover(actualSeeded.keySet(),p))try{before.put(p,raw(level,p));}catch(RuntimeException refused){}
   }
   return new Before(binding.world(),binding.nonce(),Set.copyOf(states.keySet()),Map.copyOf(states),Map.copyOf(before),clicked.immutable());
  }catch(RuntimeException refused){return null;}
 }
 /** writes contains the actual original store's pre-mutation values,
  * after its real updateNeighbourShapes() and endPlacement().
  * action scope currently only ordinary block item or original Copycat use;
  * caller must prove this route, not infer from requested item/coordinates. */
 static String finish(FacadeServerLevel level,Before b,Map<BlockPos,BlockState> writes,boolean blockActed,boolean admittedRoute){
  if(b==null||!admittedRoute||writes.size()>MAX)return "";
  try{
   for(var e:writes.entrySet())if(!b.seeded.contains(e.getKey())||b.originalStates.get(e.getKey())!=e.getValue())return "";
   if(blockActed&&!(b.originalStates.get(b.clicked).getBlock() instanceof CopycatBlock))return "";
   // State writes are globally recorded by the original store. For BE-only
   // use the only admitted route is the original clicked Copycat.
   var changed=new ArrayList<BlockPos>();for(var p:b.seeded){
    var old=b.originalStates.get(p);var now=level.getBlockState(p);
    if(old!=now){if(!writes.containsKey(p))return "";changed.add(p);}
    else if(blockActed&&p.equals(b.clicked)){
     var before=b.originalRaw.get(p);if(before==null)return "";if(!before.equals(raw(level,p)))changed.add(p);
    }
   }
   if(changed.isEmpty()||changed.size()>MAX)return "";
   changed.sort(Comparator.<BlockPos>comparingInt(p->p.getX()).thenComparingInt(p->p.getY()).thenComparingInt(p->p.getZ()));
   var rows=new StringBuilder();for(var p:changed){
    Raw before=b.originalRaw.get(p);if(before==null||!cover(b.seeded,p))return "";Raw after=raw(level,p);
    if(before.equals(after))return "";
    rows.append("native-raw-action-row\t").append(p.getX()).append('\t').append(p.getY()).append('\t').append(p.getZ()).append('\t').append(before.row()).append('\t').append(after.row()).append('\n');
   }
   String body=rows.toString();return "native-raw-action\t"+b.world+"\t"+b.nonce+"\t"+changed.size()+"\t"+sha(body)+"\n"+body;
  }catch(RuntimeException|LinkageError refused){return "";}
 }
}
