import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import com.google.gson.Gson;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.CollisionContext;

/** Actual stock client 26.3 native static light/shape facts, no level or GPU.
 * Source 1.21.1 comparison and real world light/collision separate.
 */
public class NativeStockOpticalCarrierCensus {
 static final Gson JSON=new Gson();
 static final Set<String> shapes=new HashSet<>();
 static java.io.BufferedWriter bank;
 static String shape(VoxelShape s)throws Exception{
  List<List<Long>> boxes=new ArrayList<>();
  for(var b:s.toAabbs())boxes.add(List.of(Double.doubleToRawLongBits(b.minX),Double.doubleToRawLongBits(b.minY),Double.doubleToRawLongBits(b.minZ),Double.doubleToRawLongBits(b.maxX),Double.doubleToRawLongBits(b.maxY),Double.doubleToRawLongBits(b.maxZ)));
  String hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(JSON.toJson(boxes).getBytes(StandardCharsets.UTF_8)));
  if(shapes.add(hash)){bank.write(JSON.toJson(Map.of("sha256",hash,"boxesRawDoubleBits",boxes)));bank.newLine();}
  return hash;
 }
 public static void main(String[] args)throws Exception{
  Path out=Path.of(args[0]);Files.createDirectory(out);SharedConstants.tryDetectVersion();Bootstrap.bootStrap();
  var p=BlockPos.ZERO;var v=EmptyBlockGetter.INSTANCE;var c=CollisionContext.empty();
  List<BlockState> states=new ArrayList<>();for(var s:Block.BLOCK_STATE_REGISTRY)states.add(s);states.sort(Comparator.comparingInt(Block.BLOCK_STATE_REGISTRY::getId));
  int gaps=0,count=0;
  try(var rows=Files.newBufferedWriter(out.resolve("state-shapes.jsonl"));var b=Files.newBufferedWriter(out.resolve("shape-bank.jsonl"))){bank=b;
   rows.write(JSON.toJson(Map.of("type","open","count",states.size(),"context","actual stock static EmptyBlockGetter + empty CollisionContext only")));rows.newLine();
   for(var s:states){
    var r=new LinkedHashMap<String,Object>();
    r.put("type","state");r.put("nativeId",Block.BLOCK_STATE_REGISTRY.getId(s));r.put("canonical",BlockStateParser.serialize(s));
    try{
     r.put("air",s.isAir());r.put("blockEntity",s.hasBlockEntity());r.put("hasFluid",!s.getFluidState().isEmpty());r.put("hasOffsetFunction",s.hasOffsetFunction());
     r.put("collision",shape(s.getCollisionShape(v,p,c)));r.put("occlusion",shape(s.getOcclusionShape()));
     for(Direction d:Direction.values())r.put("occlusion_"+d.getName(),shape(s.getFaceOcclusionShape(d)));
     r.put("canOcclude",s.canOcclude());r.put("useShapeForLightOcclusion",s.useShapeForLightOcclusion());r.put("lightEmission",s.getLightEmission());r.put("fullCollision",s.isCollisionShapeFullBlock(v,p));
     r.put("shadeBrightnessBits",Float.floatToRawIntBits(s.getShadeBrightness(v,p)));r.put("lightBlock",s.getLightDampening());r.put("propagatesSkylight",s.propagatesSkylightDown());r.put("solidRender",s.isSolidRender());
    }catch(Exception e){r.put("gaps",e.getClass().getName()+":"+String.valueOf(e.getMessage()));gaps++;}
    rows.write(JSON.toJson(r));rows.newLine();count++;
   }
  }
  var summary=Map.of("actualStockNativeStates",count,"gaps",gaps,"uniqueShapePrograms",shapes.size(),"scope","Native stock static facts; no world physics/render claim");
  Files.writeString(out.resolve("complete.json"),JSON.toJson(summary));System.out.println(JSON.toJson(summary));
 }
}
