package dev.cim.nativelightingfixture;
import com.google.gson.Gson;
import java.nio.file.*;
import java.io.*;
import java.lang.reflect.Field;
import java.util.*;
import java.security.*;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;
/** Actual original runtime state face-cache resource census. Native state
 * face cache branch is original method resource, no world-selected q. Only
 * actual nonnull source cache+array can establish static data qualification. */
public final class NativeFaceCacheCensus {
 static final Gson JSON=new Gson();
 static Field f(Class<?> c,String n)throws Exception{for(;c!=null;c=c.getSuperclass())try{Field f=c.getDeclaredField(n);f.setAccessible(true);return f;}catch(NoSuchFieldException ignored){}throw new NoSuchFieldException(n);}
 static String sha(Path p)throws Exception{var md=MessageDigest.getInstance("SHA-256");try(var in=Files.newInputStream(p)){byte[] b=new byte[65536];for(int n;(n=in.read(b))!=-1;)md.update(b,0,n);}return HexFormat.of().formatHex(md.digest());}
 public static Map<String,Object> capture(Path out,String lifetime)throws Exception{
   long start=System.nanoTime();var cacheField=f(BlockState.class,"cache");Field faceField=null;var shapes=new IdentityHashMap<VoxelShape,Integer>();var caches=new IdentityHashMap<Object,Integer>();var arrays=new IdentityHashMap<VoxelShape[],Integer>();var classes=new IdentityHashMap<Class<?>,Integer>();var classRows=new ArrayList<Map<String,Object>>();int count=0,cached=0,uncached=0,faceRows=0;
   Path sf=out.resolve("native-live-face-cache-states.jsonl"),vf=out.resolve("native-live-face-cache-shapes.jsonl");try(var states=Files.newBufferedWriter(sf,StandardOpenOption.CREATE_NEW);var faces=Files.newBufferedWriter(vf,StandardOpenOption.CREATE_NEW)){
    for(BlockState s:Block.BLOCK_STATE_REGISTRY){int id=Block.BLOCK_STATE_REGISTRY.getId(s);if(id!=count)throw new IllegalStateException("source original registry order changed");Object c=cacheField.get(s);if(c!=null&&faceField==null)faceField=f(c.getClass(),"occlusionShapes");VoxelShape[] arr=c==null?null:(VoxelShape[])faceField.get(c);int[] ids=new int[6];if(arr!=null){if(arr.length!=6)throw new IllegalStateException("source original cache direction width");cached++;for(Direction d:Direction.values()){var shape=arr[d.ordinal()];if(shape==null||s.getFaceOcclusionShape(net.minecraft.world.level.EmptyBlockGetter.INSTANCE,net.minecraft.core.BlockPos.ZERO,d)!=shape)throw new IllegalStateException("actual original native cached native face method identity mismatch "+id+" "+d);Integer k=shapes.get(shape);if(k==null){k=shapes.size()+1;shapes.put(shape,k);faces.write(JSON.toJson(Map.of("sourceFaceResourceIdentity",k,"sourceFace",NativeRawStateBinding.logicalShape(shape))));faces.newLine();faceRows++;}ids[d.ordinal()]=k;}}else uncached++;
     var cls=s.getBlock().getClass();Integer k=classes.get(cls);if(k==null){k=classes.size()+1;classes.put(cls,k);classRows.add(Map.of("sourceRuntimeBlockClassId",k,"sourceRuntimeBlockClass",cls.getName(),"sourceOriginalBlockClassSha256",RuntimeModelIdentity.hash(cls),"skipRenderingDispatch",NativeRawStateBinding.resolve(cls,"skipRendering",BlockState.class,BlockState.class,Direction.class),"hidesNeighborFaceDispatch",NativeRawStateBinding.resolve(cls,"hidesNeighborFace",net.minecraft.world.level.BlockGetter.class,net.minecraft.core.BlockPos.class,BlockState.class,BlockState.class,Direction.class),"supportsExternalFaceHidingDispatch",NativeRawStateBinding.resolve(cls,"supportsExternalFaceHiding",BlockState.class)));}
     states.write(JSON.toJson(Map.of("sourceNativeStatePlusOne",id+1,"sourceRuntimeBlockClassId",k,"sourceNativeCacheObjectIdentity",c==null?0:caches.computeIfAbsent(c,v->caches.size()+1),"sourceNativeFaceArrayIdentity",arr==null?0:arrays.computeIfAbsent(arr,v->arrays.size()+1),"sourceFaceCacheResourceIDs",ids,"sourceCanOcclude",s.canOcclude(),"sourceSupportsExternalFaceHiding",s.supportsExternalFaceHiding())));states.newLine();count++;
    }
   }
   if(count!=77600)throw new IllegalStateException("source native registry count mismatch");Path cf=out.resolve("native-live-face-cache-dispatch.json");Files.writeString(cf,JSON.toJson(classRows),StandardOpenOption.CREATE_NEW);return Map.ofEntries(Map.entry("sourceCacheCensusCaptured",true),Map.entry("sourceCacheCensusLifetime",lifetime),Map.entry("sourceNativeStateCacheRows",count),Map.entry("sourceNativeFaceCacheAdmittedBranch",cached),Map.entry("sourceNativeFaceCacheFallbackBranch",uncached),Map.entry("sourceNativeFaceCacheActualNativeMethodIdentityReads",cached*6),Map.entry("sourceNativeFaceCacheMethodDispatch",NativeRawStateBinding.resolve(BlockState.class,"getFaceOcclusionShape",net.minecraft.world.level.BlockGetter.class,net.minecraft.core.BlockPos.class,Direction.class)),Map.entry("sourceNativeCacheFieldOwner",RuntimeModelIdentity.hash(cacheField.getDeclaringClass())),Map.entry("sourceNativeFaceArrayFieldOwner",faceField==null?"":RuntimeModelIdentity.hash(faceField.getDeclaringClass())),Map.entry("sourceNativeFaceCacheUniqueShapeObjects",faceRows),Map.entry("sourceNativeFaceCacheUniqueArrays",arrays.size()),Map.entry("sourceNativeFaceCacheUniqueBlockClasses",classes.size()),Map.entry("sourceNativeFaceCacheStateSHA256",sha(sf)),Map.entry("sourceNativeFaceCacheShapesSHA256",sha(vf)),Map.entry("sourceNativeFaceCacheDispatchSHA256",sha(cf)),Map.entry("sourceNativeFaceCacheElapsedMs",(System.nanoTime()-start)/1e6));
 }
}
