package dev.cim.scenemod.mixin;

import com.google.gson.Gson;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.TerrainParticle;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.nio.file.*;
import java.util.*;

/** Observe real native crack() particle instances, without creating any particles
 * or changing their trajectory, material, random state or rendering. */
@Mixin(ParticleEngine.class)
abstract class NativeTerrainHitMixin {
    @Unique private static final String cimscene$output=System.getProperty("cim.nativeTerrainHit");
    @Unique private static final Gson cimscene$json=new Gson();
    @Unique private boolean cimscene$capturing;
    @Unique private int cimscene$count;
    @Unique private void cimscene$row(Map<String,?> row) {
        try {
            var out=Path.of(cimscene$output);
            Files.createDirectories(out.toAbsolutePath().getParent());
            Files.writeString(out,cimscene$json.toJson(row)+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);
        } catch(Exception failure) { throw new IllegalStateException("terrain receipt",failure); }
    }
    @Unique private static Object cimscene$field(Object o,String name) throws ReflectiveOperationException {
        for(Class<?> c=o.getClass();c!=null;c=c.getSuperclass()){
            try {var f=c.getDeclaredField(name);f.setAccessible(true);return f.get(o);}
            catch(NoSuchFieldException ignored){}
        }
        throw new NoSuchFieldException(name);
    }
    @Inject(method="crack",at=@At("HEAD"))
    private void cimscene$start(BlockPos pos,Direction face,CallbackInfo ci){
        if(cimscene$output==null || Minecraft.getInstance().level==null)return;
        var state=Minecraft.getInstance().level.getBlockState(pos);
        var id=BlockStateParser.serialize(state);
        if(id.startsWith("minecraft:"))return;
        var boxes=new ArrayList<List<Double>>();
        state.getShape(Minecraft.getInstance().level,pos).forAllBoxes((x,y,z,X,Y,Z)->boxes.add(List.of(x,y,z,X,Y,Z)));
        cimscene$count=0;cimscene$capturing=true;
        cimscene$row(Map.of("type","begin","state",id,"pos",List.of(pos.getX(),pos.getY(),pos.getZ()),"boxes",boxes,"face",face.getName(),"ms",System.currentTimeMillis()));
    }
    @Inject(method="add",at=@At("HEAD"))
    private void cimscene$particle(Particle particle,CallbackInfo ci){
        if(!cimscene$capturing || !(particle instanceof TerrainParticle))return;
        try{
            var fields=new LinkedHashMap<String,Object>();
            fields.put("type","particle");
            for(String name:List.of("x","y","z","xd","yd","zd","lifetime","quadSize","gravity","friction","rCol","gCol","bCol","uo","vo"))
                fields.put(name,cimscene$field(particle,name));
            cimscene$row(fields);cimscene$count++;
        }catch(ReflectiveOperationException e){cimscene$row(Map.of("type","gap","reason",e.toString()));}
    }
    @Inject(method="crack",at=@At("RETURN"))
    private void cimscene$end(BlockPos pos,Direction face,CallbackInfo ci){
        if(!cimscene$capturing)return;
        cimscene$capturing=false;cimscene$row(Map.of("type","end","count",cimscene$count));
    }
}
