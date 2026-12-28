package dev.cim.scenemod;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Observe real native item draws during the actual screen render, not
 * re-created screen coordinates or screenshot pixels. Opt-in proof only. */
public final class NativeGuiDrawReceipt {
    private static final int LIMIT=512;
    private static boolean registered;
    private static Screen active,completed;
    private static final List<Map<String,Object>> rows=new ArrayList<>();
    private static List<Map<String,Object>> last=List.of();
    private static float partialTick;
    private static int overflow,lastOverflow;
    private static long sequence;
    private NativeGuiDrawReceipt(){}
    static void register(){
        if(registered)return;
        registered=true;
        NeoForge.EVENT_BUS.addListener((ScreenEvent.Render.Pre event)->{
            active=event.getScreen();rows.clear();overflow=0;
        });
        NeoForge.EVENT_BUS.addListener((ScreenEvent.Render.Post event)->{
            if(active==event.getScreen()){
                completed=active;last=List.copyOf(rows);lastOverflow=overflow;
                partialTick=event.getPartialTick();sequence++;
            }
            active=null;
        });
    }
    public static void item(ItemStack stack,ItemDisplayContext context,PoseStack pose,
                            int packedLight,int overlay,BakedModel model){
        if(!registered||active==null||stack.isEmpty()||context!=ItemDisplayContext.GUI)return;
        if(rows.size()>=LIMIT){overflow++;return;}
        rows.add(Map.of("item",BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(),
                "count",stack.getCount(),"sourceModel",model.getClass().getName(),
                "matrix",pose.last().pose().get(new float[16]),"usesBlockLight",model.usesBlockLight(),
                "gui3d",model.isGui3d(),"packedLight",packedLight,"overlay",overlay));
    }
    static Map<String,Object> snapshot(Screen screen){
        if(completed!=screen)return Map.of("status","no_completed_native_render");
        return Map.of("status","observed","sequence",sequence,"partialTick",partialTick,
                "draws",last,"overflow",lastOverflow);
    }
}
