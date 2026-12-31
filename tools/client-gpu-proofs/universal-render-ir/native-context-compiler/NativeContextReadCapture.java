import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.common.world.AuxiliaryLightManager;
import net.neoforged.neoforge.client.model.data.ModelData;
import java.util.stream.Stream;
/** Read-only source API delegated tracer, exact values from live original
 * wrapper-compatible view. A model requiring concrete Level identity or
 * accessing a global/native object bypass is NOT certified by this wrapper.
 * Opaque object escapes observed here must be resolved at lower engine hooks.
 */
public final class NativeContextReadCapture implements BlockAndTintGetter {
 private final BlockAndTintGetter source;private final ContextDependencyTrace trace;
 public NativeContextReadCapture(BlockAndTintGetter source,ContextDependencyTrace trace){this.source=java.util.Objects.requireNonNull(source);this.trace=java.util.Objects.requireNonNull(trace);}
 private static ContextDependencyTrace.Cell p(BlockPos q){return new ContextDependencyTrace.Cell(q.getX(),q.getY(),q.getZ());}
 @Override public BlockState getBlockState(BlockPos pos){BlockState b=source.getBlockState(pos);int id=Block.BLOCK_STATE_REGISTRY.getId(b);if(id<0)trace.opaque("state",p(pos),"","unregistered source state");else trace.intValue("state",p(pos),"nativeStateId",id);return b;}
 @Override public FluidState getFluidState(BlockPos pos){FluidState f=source.getFluidState(pos);int id=Fluid.FLUID_STATE_REGISTRY.getId(f);if(id<0)trace.opaque("fluid",p(pos),"","unregistered source fluid state");else trace.intValue("fluid",p(pos),"nativeFluidStateId",id);return f;}
 @Override public BlockEntity getBlockEntity(BlockPos pos){BlockEntity b=source.getBlockEntity(pos);if(b==null)trace.boolValue("blockEntity.present",p(pos),"",false);else {trace.textValue("blockEntity.type",p(pos),"",BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(b.getType()).toString());trace.opaque("blockEntity.value",p(pos),"","source entity returned: instrument typed model property/update payload and source lifetime");}return b;}
 @Override public ModelData getModelData(BlockPos pos){ModelData m=source.getModelData(pos);if(m==null)trace.opaque("modelData",p(pos),"","invalid null source model data");else if(m.getProperties().isEmpty())trace.boolValue("modelData.empty",p(pos),"",true);else {trace.intValue("modelData.properties",p(pos),"",m.getProperties().size());trace.opaque("modelData.value",p(pos),"","final native ModelData object requires ModelProperty identity and typed read capture");}return m;}
 @Override public AuxiliaryLightManager getAuxLightManager(BlockPos pos){var a=source.getAuxLightManager(pos);trace.boolValue("auxLight.present",p(pos),"blockPos",a!=null);if(a!=null)trace.opaque("auxLight.object",p(pos),"blockPos","actual auxiliary manager escaped; lower native getLightAt calls");return a;}
 @Override public AuxiliaryLightManager getAuxLightManager(ChunkPos pos){var a=source.getAuxLightManager(pos);var bl=pos.getWorldPosition();trace.boolValue("auxLight.present",p(bl),"chunkPos",a!=null);if(a!=null)trace.opaque("auxLight.object",p(bl),"chunkPos","actual auxiliary manager escaped; lower native getLightAt calls");return a;}
 @Override public int getHeight(){int n=source.getHeight();trace.intValue("level.height",null,"",n);return n;}
 @Override public int getMinBuildHeight(){int n=source.getMinBuildHeight();trace.intValue("level.minY",null,"",n);return n;}
 @Override public int getBrightness(LightLayer layer,BlockPos pos){int v=source.getBrightness(layer,pos);trace.intValue("nativeLight",p(pos),layer.name(),v);return v;}
 @Override public int getRawBrightness(BlockPos pos,int amount){int v=source.getRawBrightness(pos,amount);trace.intValue("nativeRawLight",p(pos),"subtract:"+amount,v);return v;}
 @Override public boolean canSeeSky(BlockPos pos){boolean b=source.canSeeSky(pos);trace.boolValue("nativeSkyVisible",p(pos),"",b);return b;}
 @Override public int getLightEmission(BlockPos pos){int v=source.getLightEmission(pos);trace.intValue("nativeEmission",p(pos),"",v);return v;}
 @Override public int getMaxLightLevel(){int v=source.getMaxLightLevel();trace.intValue("nativeMaxLight",null,"",v);return v;}
 @Override public float getShade(Direction dir,boolean shade){float v=source.getShade(dir,shade);trace.floatValue("nativeDirectionShade",null,dir.name()+":"+shade,v);return v;}
 @Override public float getShade(float x,float y,float z,boolean shade){float v=source.getShade(x,y,z,shade);String k=Integer.toUnsignedString(Float.floatToRawIntBits(x))+":"+Integer.toUnsignedString(Float.floatToRawIntBits(y))+":"+Integer.toUnsignedString(Float.floatToRawIntBits(z))+":"+shade;trace.floatValue("nativeVectorShade",null,k,v);return v;}
 @Override public int getBlockTint(BlockPos pos,ColorResolver resolver){int c=source.getBlockTint(pos,resolver);String cls=resolver.getClass().getName();trace.intValue("nativeBlockTint",p(pos),cls,c);trace.opaque("nativeTintCallback",p(pos),cls,"arbitrary native callback identity/semantics unqualified");return c;}
 @Override public LevelLightEngine getLightEngine(){var l=source.getLightEngine();trace.opaque("nativeLightEngine",null,"","direct object access requires actual lower light-engine calls capture");return l;}
 @Override public Stream<BlockState> getBlockStates(AABB bounds){trace.opaque("blockStateStream",null,"","lazy source stream can escape current capture scope");return source.getBlockStates(bounds);}
 @Override public BlockHitResult clip(ClipContext c){trace.opaque("nativeClip",null,"","actual source clip callback and relative query closure require separate typed lowering");return source.clip(c);}
 @Override public BlockHitResult isBlockInLine(ClipBlockStateContext c){trace.opaque("nativeClipBlockState",null,"","actual arbitrary native predicate requires separate lowering");return source.isBlockInLine(c);}
 /** Native ModelData.get/has instrumentation may call this hook after stable
  * property identity intentionally identified from original loaded source field
  * registry; native opaque objects explicitly remain unknown. No guesses based
  * on opaque object's toString/hashCode. */
 public static void captureModelProperty(ContextDependencyTrace t,String stableSourcePropertyId,Object v){
    if(stableSourcePropertyId==null||stableSourcePropertyId.isBlank()){t.opaque("modelProperty",null,"","unbound source ModelProperty identity");return;}
    if(v==null){t.boolValue("modelProperty.present",null,stableSourcePropertyId,false);return;}
    String k=stableSourcePropertyId;
    if(v instanceof Boolean b)t.boolValue("modelProperty",null,k,b);
    else if(v instanceof Byte n)t.intValue("modelProperty.byte",null,k,n);
    else if(v instanceof Short n)t.intValue("modelProperty.short",null,k,n);
    else if(v instanceof Integer n)t.intValue("modelProperty.int",null,k,n);
    else if(v instanceof Long n)t.longValue("modelProperty.long",null,k,n);
    else if(v instanceof Float n)t.floatValue("modelProperty",null,k,n);
    else if(v instanceof Double n)t.doubleValue("modelProperty",null,k,n);
    else if(v instanceof Enum<?> n)t.textValue("modelProperty.enum",null,k,n.getDeclaringClass().getName()+"#"+n.name());
    else if(v instanceof ResourceLocation n)t.textValue("modelProperty.resource",null,k,n.toString());
    else if(v instanceof BlockState n){int id=Block.BLOCK_STATE_REGISTRY.getId(n);if(id>=0)t.intValue("modelProperty.state",null,k,id);else t.opaque("modelProperty.state",null,k,"unknown native state");}
    else t.opaque("modelProperty",null,k,"native value type lacks typed codec: "+v.getClass().getName());
 }
}
