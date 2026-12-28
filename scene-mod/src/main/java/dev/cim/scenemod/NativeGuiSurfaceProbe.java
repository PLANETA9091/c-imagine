package dev.cim.scenemod;

import com.google.gson.Gson;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Opt-in proof for any real open mod screen. Does not open/click/replace a
 * screen, generate art, or access a framebuffer. The source client's actual
 * UI and player input remain authoritative. */
final class NativeGuiSurfaceProbe {
    private static final Gson JSON=new Gson();
    private static Path output;
    private static String filter,pageFilter;
    private static int maximum,frames;
    private static long lastSequence=-1;
    private static Screen lastScreen;
    private NativeGuiSurfaceProbe(){}
    static void init(){
        String path=System.getProperty("cim.nativeGui.proof");if(path==null||output!=null)return;
        if(System.getProperty("cim.ponder.proof")!=null)throw new IllegalArgumentException("select one native GUI proof scope");
        output=Path.of(path).toAbsolutePath();filter=System.getProperty("cim.nativeGui.menu","");pageFilter=System.getProperty("cim.nativeGui.page","");
        maximum=Math.max(1,Math.min(384,Integer.getInteger("cim.nativeGui.frames",40)));
        NativeGuiDrawReceipt.register();
        NeoForge.EVENT_BUS.addListener(NativeGuiSurfaceProbe::tick);
    }
    private static void tick(ClientTickEvent.Post ignored){
        if(frames>=maximum)return;
        var mc=Minecraft.getInstance();var screen=mc.screen;
        if(mc.level==null||screen==null)return;
        String provider=screen.getClass().getName(),menu="";
        if(screen instanceof AbstractContainerScreen<?> container){
            try{var type=BuiltInRegistries.MENU.getKey(container.getMenu().getType());if(type!=null)menu=type.toString();}
            catch(UnsupportedOperationException noType){/* named screen class remains usable */}
        }
        if(!filter.isEmpty()&&!filter.equals(menu)&&!filter.equals(provider))return;
        var state=NativeScreenState.observe(screen);if(!pageFilter.isEmpty()&&!pageFilter.equals(state.get("page")))return;
        var draw=NativeGuiDrawReceipt.snapshot(screen);
        if(!"observed".equals(draw.get("status")))return;
        long sequence=((Number)draw.get("sequence")).longValue();
        if(lastScreen==screen&&sequence==lastSequence)return;
        lastScreen=screen;lastSequence=sequence;
        try{
            Files.createDirectories(output.getParent());
            if(frames==0)Files.writeString(output,JSON.toJson(Map.of("type","open","menu",menu,"screen",provider,"mode","native_draw_receipts_only"))+"\n",StandardOpenOption.CREATE_NEW);
            var row=new LinkedHashMap<String,Object>();row.put("type","frame");row.put("sample",++frames);
            row.put("menu",menu);row.put("screen",provider);row.put("guiWidth",mc.getWindow().getGuiScaledWidth());row.put("guiHeight",mc.getWindow().getGuiScaledHeight());
            row.put("nativeScreenState",state);row.put("nativeGuiDraws",draw);row.put("nativeChrome",NativeScreenChrome.observe(screen));
            if(Boolean.getBoolean("cim.nativeGui.captureItemMeshes"))row.put("nativeGuiItemMeshes",NativeGuiDrawReceipt.itemMeshes(screen,output.getParent().resolve("native-item-meshes")));
            if(screen instanceof AbstractContainerScreen<?> container){
                row.put("menuClass",container.getMenu().getClass().getName());row.put("containerId",container.getMenu().containerId);row.put("guiOrigin",List.of(container.getGuiLeft(),container.getGuiTop()));
                var hovered=container.getSlotUnderMouse();row.put("hoveredSlot",hovered==null?-1:hovered.index);
                var slots=new ArrayList<Map<String,Object>>();
                for(var slot:container.getMenu().slots){var stack=slot.getItem();slots.add(Map.of("index",slot.index,"slot",slot.getContainerSlot(),
                        "x",slot.x,"y",slot.y,"active",slot.isActive(),"item",BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(),"count",stack.getCount(),"components",components(mc,stack),"slotClass",slot.getClass().getName(),"owner",slot.container==mc.player.getInventory()?"player":"menu"));}
                row.put("slots",slots);
                var carried=container.getMenu().getCarried();row.put("carried",Map.of("item",BuiltInRegistries.ITEM.getKey(carried.getItem()).toString(),"count",carried.getCount(),"components",components(mc,carried)));
            }
            Files.writeString(output,JSON.toJson(row)+"\n",StandardOpenOption.APPEND);
            if(frames>=maximum)Files.writeString(output,JSON.toJson(Map.of("type","end","frames",frames))+"\n",StandardOpenOption.APPEND);
        }catch(Exception e){frames=maximum;org.slf4j.LoggerFactory.getLogger("cimscene").warn("native GUI proof stopped: {}",e.toString());}
    }
    private static com.google.gson.JsonObject components(Minecraft mc,net.minecraft.world.item.ItemStack stack){
        if(stack.isEmpty())return new com.google.gson.JsonObject();
        // Same exact native stack codec as the server layer; prototype fields
        // are not part of the actual per-stack component patch.
        var ops=mc.level.registryAccess().createSerializationContext(com.mojang.serialization.JsonOps.INSTANCE);
        var data=net.minecraft.world.item.ItemStack.OPTIONAL_CODEC.encodeStart(ops,stack).getOrThrow().getAsJsonObject();
        return data.has("components")?data.getAsJsonObject("components"):new com.google.gson.JsonObject();
    }

}
