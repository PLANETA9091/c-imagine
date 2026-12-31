package dev.cim.nativelightingfixture;
import java.util.*;
import java.lang.reflect.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
/** Source-native engine operation witness. Actual logical outline/occlusion
 * shapes and face-full masks are oracle comparison values only until source
 * bytecode establishes a context-independent immutable resource shape.
 * No source final renderer geometry selected by this witness. */
public final class NativeRawStateBinding {
 static Map<String,Object> resolve(Class<?> c,String name,Class<?>... params){
    try{
       Method m=null;try{m=c.getMethod(name,params);}catch(NoSuchMethodException ignored){}
       if(m==null)for(Class<?> h=c;h!=null;h=h.getSuperclass()){try{m=h.getDeclaredMethod(name,params);break;}catch(NoSuchMethodException ignored){}}
       if(m==null)throw new NoSuchMethodException(name);
       return Map.of("declaringClass",m.getDeclaringClass().getName(),"sourceClassResourceSha256",RuntimeModelIdentity.hash(m.getDeclaringClass()),"methodName",name,"descriptor",java.lang.invoke.MethodType.methodType(m.getReturnType(),m.getParameterTypes()).toMethodDescriptorString());
    }catch(Throwable e){return Map.of("unknown",e.getClass().getName());}
 }
 static Map<String,Object> logicalShape(VoxelShape s){
    int mask=0;for(Direction d:Direction.values())if(Block.isFaceFull(s,d))mask|=1<<d.ordinal();
    var boxes=new ArrayList<List<String>>();for(var a:s.toAabbs()){boxes.add(List.of(Long.toUnsignedString(Double.doubleToRawLongBits(a.minX)),Long.toUnsignedString(Double.doubleToRawLongBits(a.minY)),Long.toUnsignedString(Double.doubleToRawLongBits(a.minZ)),Long.toUnsignedString(Double.doubleToRawLongBits(a.maxX)),Long.toUnsignedString(Double.doubleToRawLongBits(a.maxY)),Long.toUnsignedString(Double.doubleToRawLongBits(a.maxZ))));}
    return Map.of("facesFullMask",mask,"boxesBinary64Raw",boxes);
 }
 public static Map<String,Object> capture(BlockAndTintGetter view,BlockPos pos,BlockState s){
    var r=new LinkedHashMap<String,Object>();var cls=s.getBlock().getClass();
    r.put("nativeStateId",Block.BLOCK_STATE_REGISTRY.getId(s));r.put("nativeBlock",BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString());
    r.put("runtimeBlockClass",cls.getName());r.put("runtimeBlockClassResourceSha256",RuntimeModelIdentity.hash(cls));r.put("runtimeBlockHierarchy",NativeSourceResourceSnapshot.hierarchy(cls).stream().map(Class::getName).toList());
    r.put("appearanceDispatch",resolve(cls,"getAppearance",BlockState.class,BlockAndTintGetter.class,BlockPos.class,Direction.class,BlockState.class,BlockPos.class));
    r.put("shapeDispatch",resolve(cls,"getShape",BlockState.class,BlockGetter.class,BlockPos.class,CollisionContext.class));
    r.put("occlusionDispatch",resolve(cls,"getOcclusionShape",BlockState.class,BlockGetter.class,BlockPos.class));
    r.put("skipRenderingDispatch",resolve(cls,"skipRendering",BlockState.class,BlockState.class,Direction.class));
    try{r.put("actualSourceOutline",logicalShape(s.getShape(view,pos)));r.put("emptyContextOutline",logicalShape(s.getShape(EmptyBlockGetter.INSTANCE,BlockPos.ZERO)));r.put("actualSourceOcclusion",logicalShape(s.getOcclusionShape(view,pos)));r.put("emptyContextOcclusion",logicalShape(s.getOcclusionShape(EmptyBlockGetter.INSTANCE,BlockPos.ZERO)));}catch(Throwable e){r.put("shapeOracleRefused",e.getClass().getName()+": "+e.getMessage());}
    r.put("sourcePosition",List.of(pos.getX(),pos.getY(),pos.getZ()));r.put("sourceShapesContextInvariantProven",false);return r;
 }
}
