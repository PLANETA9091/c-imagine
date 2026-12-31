package dev.cim.renderir;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import java.util.function.Predicate;
/**
 * Source-native optical input capture, no final shade/AO or mesh calculation.
 * A caller must bind actual loaded scene/region reachability to immutable
 * source epoch/revision. Static EmptyBlockGetter candidate isn't world proof.
 */
public final class NativeOpticalContextFacts {
 private NativeOpticalContextFacts(){}
 public static final int SOLID=1,VIEW_BLOCKING=2,FULL_COLLISION=4,EMISSIVE=8,CAN_OCCLUDE=16,SHAPE_LIGHT=32,SKYLIGHT_DOWN=64,FLUID=128;
 public record Cell(int nativeStatePlusOne,int sky,int block,int shadeBrightnessBits,int lightBlock,int lightEmission,int flags){}
 public record Directional(int[] shadedF32Bits,int[] unshadedF32Bits){}
 public static Cell cell(BlockAndTintGetter view,BlockPos pos,Predicate<BlockPos> sourceLoaded) {
  if(!sourceLoaded.test(pos))throw new IllegalStateException("unknown source optical cell "+pos);
  BlockState s=view.getBlockState(pos);
  int id=Block.BLOCK_STATE_REGISTRY.getId(s);
  if(id<0)throw new IllegalStateException("unknown native state");
  int sky=view.getBrightness(LightLayer.SKY,pos),block=view.getBrightness(LightLayer.BLOCK,pos);
  int lightBlock=s.getLightBlock(view,pos),emission=s.getLightEmission(view,pos);
  float shade=s.getShadeBrightness(view,pos);
  if(sky<0||sky>15||block<0||block>15||lightBlock<0||lightBlock>15||emission<0||emission>15||!Float.isFinite(shade))
    throw new IllegalStateException("invalid source optical fact");
  int flags=(s.isSolidRender(view,pos)?SOLID:0)|(s.isViewBlocking(view,pos)?VIEW_BLOCKING:0)|
    (s.isCollisionShapeFullBlock(view,pos)?FULL_COLLISION:0)|(s.emissiveRendering(view,pos)?EMISSIVE:0)|
    (s.canOcclude()?CAN_OCCLUDE:0)|(s.useShapeForLightOcclusion()?SHAPE_LIGHT:0)|(s.propagatesSkylightDown(view,pos)?SKYLIGHT_DOWN:0)|
    (!s.getFluidState().isEmpty()?FLUID:0);
  return new Cell(id+1,sky,block,Float.floatToRawIntBits(shade),lightBlock,emission,flags);
 }
 public static Directional directional(BlockAndTintGetter view) {
  var directions=Direction.values();int[] shade=new int[directions.length],unshaded=new int[directions.length];
  for(Direction d:directions){
   float a=view.getShade(d,true),b=view.getShade(d,false);
   if(!Float.isFinite(a)||!Float.isFinite(b))throw new IllegalStateException("invalid directional shade");
   shade[d.get3DDataValue()]=Float.floatToRawIntBits(a);unshaded[d.get3DDataValue()]=Float.floatToRawIntBits(b);
  }
  return new Directional(shade,unshaded);
 }
}
