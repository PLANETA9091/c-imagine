package dev.cim.scenemod;

import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import java.lang.reflect.*;
import java.util.*;

/** Observe real model-provider world dependencies using a forwarding proxy.
 * The caller must compare the traced and unwrapped actual model outputs.
 * Models that cast the getter, escape handles, or inspect unrecorded world
 * data are gaps; a successful observed trace is NOT a global proof. */
final class NativeWorldReadTrace {
    private static final int LIMIT=4096;
    private final BlockAndTintGetter delegate;
    private final BlockPos origin;
    private final List<Map<String,Object>> reads=new ArrayList<>();
    private boolean exceeded;
    NativeWorldReadTrace(BlockAndTintGetter delegate,BlockPos origin){
        this.delegate=delegate;this.origin=origin;
    }
    BlockAndTintGetter view(){
        return (BlockAndTintGetter)Proxy.newProxyInstance(BlockAndTintGetter.class.getClassLoader(),
            new Class<?>[]{BlockAndTintGetter.class},this::forward);
    }
    private Object forward(Object proxy,Method method,Object[] args)throws Throwable{
        if(method.getDeclaringClass()==Object.class){
            return switch(method.getName()){
                case "toString" -> delegate.toString();
                case "hashCode" -> System.identityHashCode(proxy);
                case "equals" -> proxy==args[0];
                default -> throw new IllegalStateException("unknown Object method");
            };
        }
        Object value;
        try{value=method.invoke(delegate,args);}
        catch(InvocationTargetException e){throw e.getCause();}
        if(reads.size()>=LIMIT){exceeded=true;return value;}
        Map<String,Object> row=new LinkedHashMap<>();
        row.put("method",method.getName());
        var offsets=new ArrayList<List<Integer>>();
        if(args!=null)for(Object a:args)if(a instanceof BlockPos p)
            offsets.add(List.of(p.getX()-origin.getX(),p.getY()-origin.getY(),p.getZ()-origin.getZ()));
        row.put("offsets",offsets);
        if(value instanceof BlockState s)row.put("state",BlockStateParser.serialize(s));
        else if(value instanceof FluidState s)row.put("fluid",s.toString());
        else if(value instanceof Number||value instanceof Boolean||value instanceof String)row.put("value",value);
        else if(value==null)row.put("null",true);
        else if(value instanceof net.neoforged.neoforge.client.model.data.ModelData data
                &&data.getProperties().isEmpty())row.put("emptyModelData",true);
        else {
            // Light engines, ModelData, block entities etc. may expose other
            // data outside this interface. Never certify a closed read set.
            row.put("opaqueHandle",value.getClass().getName());
        }
        reads.add(row);
        return value;
    }
    Map<String,Object> receipt(){
        return Map.of("calls",List.copyOf(reads),"truncated",exceeded,
                "opaqueReads",reads.stream().filter(r->r.containsKey("opaqueHandle")).count());
    }
}
