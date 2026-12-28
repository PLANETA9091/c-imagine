package dev.cim.scenemod.mixin;

import com.google.gson.Gson;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.nio.file.*;
import java.util.Map;

/** Observe source's actual live crack phase; never changes the renderer or input. */
@Mixin(MultiPlayerGameMode.class)
abstract class NativeMiningStageMixin {
    @Shadow public abstract int getDestroyStage();
    @Unique private static final String cimscene$output=System.getProperty("cim.nativeMiningStages");
    @Unique private static final Gson cimscene$json=new Gson();
    @Unique private int cimscene$last=-2;
    @Unique private String cimscene$state;
    @Unique private void cimscene$row(Map<String,?> row) {
        try{Files.writeString(Path.of(cimscene$output),cimscene$json.toJson(row)+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);}
        catch(Exception e){throw new IllegalStateException("mining stage receipt",e);}
    }
    @Inject(method="continueDestroyBlock",at=@At("RETURN"))
    private void cimscene$stage(BlockPos pos,Direction face,CallbackInfoReturnable<Boolean> ci){
        if(cimscene$output==null||Minecraft.getInstance().level==null)return;
        String id=BlockStateParser.serialize(Minecraft.getInstance().level.getBlockState(pos));
        if(id.startsWith("minecraft:"))return;
        int stage=getDestroyStage();
        if(stage==cimscene$last&&id.equals(cimscene$state))return;
        cimscene$last=stage;cimscene$state=id;
        cimscene$row(Map.of("ms",System.currentTimeMillis(),"stage",stage,"state",id,"pos",java.util.List.of(pos.getX(),pos.getY(),pos.getZ())));
    }
    @Inject(method="stopDestroyBlock",at=@At("HEAD"))
    private void cimscene$stop(CallbackInfo ci){
        if(cimscene$output==null||cimscene$state==null)return;
        cimscene$row(Map.of("ms",System.currentTimeMillis(),"stage",-1,"state",cimscene$state,"stop",true));
        cimscene$state=null;cimscene$last=-2;
    }
}
