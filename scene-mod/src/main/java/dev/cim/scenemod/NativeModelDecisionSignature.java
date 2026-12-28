package dev.cim.scenemod;

import com.google.gson.Gson;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import java.lang.reflect.*;
import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** A finite original model-decision fingerprint, NOT a global equivalence
 * certificate. Inspect actual generated ModelData properties when they are
 * safely structural. Never use opaque toString() or object identity as data. */
final class NativeModelDecisionSignature {
    private static final Gson JSON=new Gson();
    record Decision(String sha,Map<String,Object> fields){}
    private NativeModelDecisionSignature(){}
    static Decision capture(BlockAndTintGetter world,BlockPos pos,BlockState state,long seed)throws Exception{
        BakedModel model=Minecraft.getInstance().getBlockRenderer().getBlockModel(state);
        ModelData data=QuadDump.captureModelData(model,world,pos,state);
        Map<String,Object> props=new TreeMap<>();
        for(ModelProperty<?> property:data.getProperties()){
            String key=propertyName(model.getClass(),property);
            if(key==null)throw new IllegalArgumentException("unidentified native model property");
            props.put(key,structural(data.get(property),0,new IdentityHashMap<>()));
        }
        List<String> layers=new ArrayList<>();
        for(RenderType t:model.getRenderTypes(state,RandomSource.create(seed),data)){
            String layer=t==RenderType.solid()?"solid":t==RenderType.cutout()?"cutout":
                t==RenderType.cutoutMipped()?"cutout_mipped":t==RenderType.translucent()?"translucent":null;
            if(layer==null)throw new IllegalArgumentException("unsupported native render type");
            layers.add(layer);
        }
        Collections.sort(layers);
        Map<String,Boolean> cull=new TreeMap<>();
        for(Direction side:Direction.values())cull.put(side.getName(),Block.shouldRenderFace(state,world,pos,side,pos.relative(side)));
        var offset=state.getOffset(world,pos);
        Map<String,Object> fields=new TreeMap<>();
        fields.put("sourceModelClass",model.getClass().getName());fields.put("modelData",props);
        fields.put("layers",layers);fields.put("cullVisibility",cull);
        fields.put("offset",List.of(offset.x,offset.y,offset.z));
        String canonical=JSON.toJson(fields);
        String hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8)));
        return new Decision(hash,Collections.unmodifiableMap(fields));
    }
    private static String propertyName(Class<?> owner,ModelProperty<?> property)throws IllegalAccessException{
        for(Class<?> c=owner;c!=null;c=c.getSuperclass())for(Field f:c.getDeclaredFields()){
            if(!Modifier.isStatic(f.getModifiers())||!ModelProperty.class.isAssignableFrom(f.getType()))continue;
            if(f.trySetAccessible()&&f.get(null)==property)return c.getName()+"#"+f.getName();
        }
        return null;
    }
    private static Object structural(Object value,int depth,IdentityHashMap<Object,Boolean> path)throws Exception{
        if(value==null)return null;
        if(value instanceof String||value instanceof Boolean||value instanceof Byte||value instanceof Short||
                value instanceof Integer||value instanceof Long)return value;
        if(value instanceof Float n){if(!Float.isFinite(n))throw new IllegalArgumentException("nonfinite model property");return n;}
        if(value instanceof Double n){if(!Double.isFinite(n))throw new IllegalArgumentException("nonfinite model property");return n;}
        if(value instanceof Enum<?> e)return Map.of("enum",e.getDeclaringClass().getName(),"name",e.name());
        if(value instanceof ResourceLocation r)return Map.of("resource",r.toString());
        if(depth>4||path.put(value,Boolean.TRUE)!=null)throw new IllegalArgumentException("cyclic/deep source model data");
        try{
            Class<?> type=value.getClass();
            if(type.isArray()){
                int len=Array.getLength(value);if(len>128)throw new IllegalArgumentException("large model-data array");
                List<Object> out=new ArrayList<>();
                for(int i=0;i<len;i++)out.add(structural(Array.get(value,i),depth+1,path));
                return Map.of("arrayType",type.getName(),"values",out);
            }
            // Arbitrary library collection/handle methods may escape world
            // data; do not introspect them or call vendor-defined getters.
            if(type.getName().startsWith("java.")||value instanceof Collection<?>||value instanceof Map<?,?>)
                throw new IllegalArgumentException("opaque native model data "+type.getName());
            Map<String,Object> values=new TreeMap<>();
            for(Class<?> c=type;c!=null&&c!=Object.class;c=c.getSuperclass())for(Field f:c.getDeclaredFields()){
                if(Modifier.isStatic(f.getModifiers()))continue;
                if(values.size()>=32||!f.trySetAccessible())throw new IllegalArgumentException("opaque source property field");
                values.put(c.getName()+"#"+f.getName(),structural(f.get(value),depth+1,path));
            }
            if(values.isEmpty())throw new IllegalArgumentException("empty opaque source model property");
            return Map.of("type",type.getName(),"fields",values);
        }finally{path.remove(value);}
    }
}
