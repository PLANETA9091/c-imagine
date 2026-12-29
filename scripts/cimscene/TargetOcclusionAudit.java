package dev.cim.proof;
import com.google.gson.Gson;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.BooleanOp;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;
import java.nio.file.*;
import java.util.*;
/** Actual 26.3 live registry diagnostic; no edits to an owner's world. */
public final class TargetOcclusionAudit extends JavaPlugin{
 public void onEnable(){Bukkit.getScheduler().runTask(this,()->{
   int states=0,blocks=0,unknown=0,opaque=0,air=0;var json=new Gson();var pos=BlockPos.ZERO;var level=EmptyBlockGetter.INSTANCE;
   try(var w=Files.newBufferedWriter(Path.of("occlusion-target.jsonl"),StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE)){
    for(var block:BuiltInRegistries.BLOCK){blocks++;String id=BuiltInRegistries.BLOCK.getKey(block).toString();
     for(var state:block.getStateDefinition().getPossibleStates()){
      states++;var row=new LinkedHashMap<String,Object>();row.put("block",id);row.put("state",BlockStateParser.serialize(state));row.put("defaultState",state==block.defaultBlockState());row.put("dynamicShape",block.hasDynamicShape());
      try{boolean full=!Shapes.joinIsNotEmpty(state.getOcclusionShape(),Shapes.block(),BooleanOp.NOT_SAME);boolean collision=state.isCollisionShapeFullBlock(level,pos),solid=state.isSolidRender(),occ=state.canOcclude();float shade=state.getShadeBrightness(level,pos);
       row.put("canOcclude",occ);row.put("solidRender",solid);row.put("fullOcclusion",full);row.put("collisionFull",collision);row.put("selectionFull",!Shapes.joinIsNotEmpty(state.getShape(level,pos),Shapes.block(),BooleanOp.NOT_SAME));row.put("lightDampening",state.getLightDampening());row.put("shade",shade);row.put("shapeForLight",state.useShapeForLightOcclusion());row.put("emission",state.getLightEmission());row.put("viewBlocking",state.isViewBlocking(level,pos,new AABB(pos)));row.put("status",block.hasDynamicShape()?"neutral-context-only":"static-neutral-context");if(occ&&solid&&full&&collision&&!block.hasDynamicShape())opaque++;if(state.isAir())air++;
      }catch(Exception|LinkageError gap){unknown++;row.put("status","native-gap");row.put("gap",gap.toString());}
      w.write(json.toJson(row));w.newLine();
     }
    }
    w.write(json.toJson(Map.of("completeRegistry",true,"blocks",blocks,"states",states,"staticOpaqueFullCollision",opaque,"airStates",air,"gaps",unknown)));w.newLine();getLogger().info("CIM TARGET OCCLUSION AUDIT COMPLETE "+states+" states");
   }catch(Exception failure){getLogger().severe("CIM TARGET OCCLUSION AUDIT FAILED "+failure);}
   Bukkit.shutdown();
 });}
}
