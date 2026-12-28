package dev.cim.scenemod;

import com.google.gson.Gson;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.shapes.CollisionContext;
import java.nio.file.*;
import java.util.*;

/** Opt-in observer of the actual live block entity renderer. Capture original
 * model-space quads and atlas pixels; never change the door or its animation. */
final class NativeDoorRenderProbe {
    private static final Gson JSON=new Gson();
    private static final String OUTPUT=System.getProperty("cim.nativeDoorProof");
    private static final Map<BlockPos,String> last=new HashMap<>();
    private static int ticks;
    private static int rows;
    private static boolean failed;
    static void tick(Minecraft mc){
        if(OUTPUT==null||failed||mc.level==null||++ticks>4000||rows>=1024)return;
        Path output=Path.of(OUTPUT).toAbsolutePath();
        try{
            List<BlockPos> targets=new ArrayList<>();
            String configured=System.getProperty("cim.nativeDoorPositions","");
            if(configured.isEmpty()){
                if(mc.player==null)return;
                var center=mc.player.blockPosition();
                for(int dx=-5;dx<=5;dx++)for(int dy=-1;dy<=3;dy++)for(int dz=-5;dz<=5;dz++)targets.add(center.offset(dx,dy,dz));
            }else for(String raw:configured.split(";")){
                String[] xyz=raw.split(",");
                targets.add(new BlockPos(Integer.parseInt(xyz[0]),Integer.parseInt(xyz[1]),Integer.parseInt(xyz[2])));
            }
            for(var pos:targets){
                BlockEntity be=mc.level.getBlockEntity(pos);
                if(be==null||!be.getClass().getName().equals("com.simibubi.create.content.decoration.slidingDoor.SlidingDoorBlockEntity"))continue;
                var state=be.getBlockState();
                var fld=be.getClass().getDeclaredField("animation"); fld.setAccessible(true);
                Object animation=fld.get(be);
                var method=animation.getClass().getMethod("getValue",float.class);
                float previous=((Number)method.invoke(animation,0f)).floatValue();
                float now=((Number)method.invoke(animation,1f)).floatValue();
                String key=BlockStateParser.serialize(state)+"/"+previous+"/"+now;
                if(key.equals(last.put(pos,key)))continue;
                var row=new LinkedHashMap<String,Object>();
                row.put("tick",ticks);row.put("gameTime",mc.level.getGameTime());
                row.put("pos",List.of(pos.getX(),pos.getY(),pos.getZ()));row.put("state",BlockStateParser.serialize(state));
                row.put("previous",previous);row.put("current",now);
                row.put("renderShape",state.getRenderShape().toString());
                row.put("shape",state.getShape(mc.level,pos,CollisionContext.empty()).toAabbs().stream().map(b->List.of(b.minX,b.minY,b.minZ,b.maxX,b.maxY,b.maxZ)).toList());
                row.put("collision",state.getCollisionShape(mc.level,pos).toAabbs().stream().map(b->List.of(b.minX,b.minY,b.minZ,b.maxX,b.maxY,b.maxZ)).toList());
                QuadDump.setupCaptureLighting(mc.level.effects().constantAmbientLight());
                row.put("nativeDraw",QuadDump.captureSourceEntity(be,mc.level,output.getParent().resolve("meshes"),1f));
                Files.createDirectories(output.getParent());
                Files.writeString(output,JSON.toJson(row)+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);rows++;
            }
        }catch(Exception e){
            failed=true;
            try{Files.writeString(output,JSON.toJson(Map.of("error",e.toString()))+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);}catch(Exception ignored){}
            e.printStackTrace();
        }
    }
}
