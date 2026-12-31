package dev.cim.nativelightingfixture;
import java.util.*;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
/** Original native registry-state scalar facts for generic typed source
 * rules. No shape/solidRender inference. Capture exact original scalar
 * methods, source runtime dispatch and type facts. The generation/epoch
 * binding is supplied by the source fixture or production resource loader.
 * Independent source pair callback outputs are TEST ORACLE only. */
public final class NativeStatePredicateSnapshot {
 public static Map<String,Object> capture(BlockState state){
    int id=Block.BLOCK_STATE_REGISTRY.getId(state);if(id<0)throw new IllegalArgumentException("unregistered original native state");
    var row=new LinkedHashMap<String,Object>();
    row.put("nativeStateId",id);row.put("sourceBlock",BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString());
    row.put("sourceRuntimeStateClass",state.getClass().getName());row.put("sourceRuntimeStateClassSha256",RuntimeModelIdentity.hash(state.getClass()));
    row.put("runtimeBlockClass",state.getBlock().getClass().getName());
    row.put("runtimeBlockClassResourceSha256",RuntimeModelIdentity.hash(state.getBlock().getClass()));
    row.put("runtimeBlockHierarchy",NativeSourceResourceSnapshot.hierarchy(state.getBlock().getClass()).stream().map(Class::getName).toList());
    var facts=new TreeMap<String,Object>();
    // Engine primitives only, not a per-mod list. Capture original boolean
    // methods and actual runtime override dispatch, never derive predicates
    // from collision AABBs or source names.
    facts.put("blocksMotion",Map.of("actualValue",state.blocksMotion(),"methodDispatch",NativeRawStateBinding.resolve(state.getClass(),"blocksMotion")));
    facts.put("isSolid",Map.of("actualValue",state.isSolid(),"methodDispatch",NativeRawStateBinding.resolve(state.getClass(),"isSolid")));
    facts.put("isAir",Map.of("actualValue",state.isAir(),"methodDispatch",NativeRawStateBinding.resolve(state.getClass(),"isAir"),"nativeBlockDispatch",NativeRawStateBinding.resolve(state.getBlock().getClass(),"isAir",BlockState.class)));
    row.put("sourceRawStatePredicates",facts);
    row.put("skipRenderingDispatch",NativeRawStateBinding.resolve(state.getBlock().getClass(),"skipRendering",BlockState.class,BlockState.class,Direction.class));
    row.put("sourceGenerationInvarianceProven",false);return row;
 }
 public static List<Map<String,Object>> captureDistinct(Collection<BlockState> states){
    var seen=new TreeMap<Integer,BlockState>();for(var s:states){int id=Block.BLOCK_STATE_REGISTRY.getId(s);if(id<0)throw new IllegalArgumentException("unknown original native state identity");seen.put(id,s);}
    var out=new ArrayList<Map<String,Object>>();for(var s:seen.values())out.add(capture(s));return out;
 }
 public static List<Map<String,Object>> sourcePairOracle(Collection<BlockState> states, Set<String> admittedCallbackSha256){
    var seen=new TreeMap<Integer,BlockState>();for(var s:states){int id=Block.BLOCK_STATE_REGISTRY.getId(s);if(id<0)throw new IllegalArgumentException("unknown native state");seen.put(id,s);}
    if(seen.size()>256)throw new IllegalArgumentException("private source pair oracle state bound");
    var out=new ArrayList<Map<String,Object>>();
    for(var a:seen.entrySet()){
       var witness=NativeRawStateBinding.resolve(a.getValue().getBlock().getClass(),"skipRendering",BlockState.class,BlockState.class,Direction.class);
       if(!admittedCallbackSha256.contains(String.valueOf(witness.get("sourceClassResourceSha256"))))continue;
       for(var b:seen.entrySet())for(var d:Direction.values())
           out.add(Map.of("centerNativeStateId",a.getKey(),"neighborNativeStateId",b.getKey(),"sourceDirection",d.ordinal(),"actualOriginalSkip",a.getValue().skipRendering(b.getValue(),d),"sourceMethodDispatch",witness));
    }return out;
 }
}
