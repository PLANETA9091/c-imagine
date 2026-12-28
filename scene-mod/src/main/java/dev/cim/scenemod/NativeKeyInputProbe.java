package dev.cim.scenemod;

import com.google.gson.Gson;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

/** Opt-in isolated source-client input proof. Resolve an actual registered
 * native binding by its stable ID, dispatch the original KeyboardHandler and
 * expose its bounded held state to native InputConstants polling. No mod name,
 * screen action or guide behavior is hardcoded; the original callback decides.
 * This local fixture channel is not a production remote-control interface. */
public final class NativeKeyInputProbe {
    private static final Gson JSON=new Gson();
    private static Path output,command;
    private static long tick,sequence=-1;
    private static boolean census;
    private static String lastScreen="",heldScreen="";
    private static int held=-1,mods,polls;
    private static long releaseAt,pressedAt;
    private static long heldWindow;
    private static String heldBinding="";
    private NativeKeyInputProbe(){}
    static void init(){
        String path=System.getProperty("cim.nativeKeys.proof");if(path==null||output!=null)return;
        output=Path.of(path).toAbsolutePath();command=output.resolveSibling("native-key-command.json");
        NeoForge.EVENT_BUS.addListener(NativeKeyInputProbe::tick);
    }
    private static String screen(Minecraft mc){return mc.screen==null?"":mc.screen.getClass().getName();}
    private static boolean privateFixture(Minecraft mc){
        var entry=mc.getCurrentServer();return mc.level!=null&&entry!=null&&"127.0.0.1:25615".equals(entry.ip);
    }
    private static void write(Map<String,?> row)throws java.io.IOException{
        Files.createDirectories(output.getParent());Files.writeString(output,JSON.toJson(row)+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);
    }
    private static Map<String,Object> info(KeyMapping key){
        var v=new LinkedHashMap<String,Object>();v.put("id",key.getName());v.put("category",key.getCategory());
        v.put("code",key.getKey().getValue());v.put("type",key.getKey().getType().name());v.put("defaultCode",key.getDefaultKey().getValue());
        v.put("modifier",key.getKeyModifier().name());v.put("context",key.getKeyConflictContext().toString());v.put("active",key.getKeyConflictContext().isActive());v.put("unbound",key.isUnbound());return v;
    }
    /** Context receipts apply to every native container tooltip, not just a
     * guide. A pointer action must still identify the same authoritative slot
     * and actual component patch when the native action runs. */
    private static Map<String,Object> context(Minecraft mc){
        var out=new LinkedHashMap<String,Object>();out.put("screen",screen(mc));
        if(mc.screen instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> container){
            out.put("containerId",container.getMenu().containerId);
            var slot=container.getSlotUnderMouse();out.put("hoveredSlot",slot==null?-1:slot.index);
            if(slot!=null){var stack=slot.getItem();out.put("item",net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());out.put("count",stack.getCount());
                var ops=mc.level.registryAccess().createSerializationContext(com.mojang.serialization.JsonOps.INSTANCE);
                var encoded=net.minecraft.world.item.ItemStack.OPTIONAL_CODEC.encodeStart(ops,stack).getOrThrow().getAsJsonObject();
                out.put("components",encoded.has("components")?encoded.getAsJsonObject("components"):new com.google.gson.JsonObject());}
        }
        return out;
    }
    private static void release(Minecraft mc,String reason)throws java.io.IOException{
        if(held<0)return;int key=held;String id=heldBinding;held=-1;heldBinding="";
        mc.keyboardHandler.keyPress(heldWindow,key,0,0,mods); // genuine native release
        write(Map.of("type","release","tick",tick,"id",id,"code",key,"reason",reason,"screen",screen(mc),"heldTicks",tick-pressedAt,"nativePolls",polls));
    }
    private static void tick(ClientTickEvent.Post ignored){
        var mc=Minecraft.getInstance();tick++;
        try{
            if(!privateFixture(mc)){release(mc,"fixture left");return;}
            String current=screen(mc);
            if(!census){write(Map.of("type","bindings","tick",tick,"bindings",Arrays.stream(mc.options.keyMappings).map(NativeKeyInputProbe::info).toList()));census=true;}
            if(!lastScreen.equals(current)){write(Map.of("type","screen","tick",tick,"before",lastScreen,"after",current));lastScreen=current;}
            if(held>=0&&(!heldScreen.equals(current)||tick>=releaseAt))release(mc,!heldScreen.equals(current)?"screen changed":"bounded hold elapsed");
            if(!Files.isRegularFile(command))return;
            var req=JsonParser.parseString(Files.readString(command)).getAsJsonObject();long seq=req.get("sequence").getAsLong();
            if(seq<=sequence)return;sequence=seq;
            String want=req.get("binding").getAsString(),expected=req.get("screen").getAsString();int duration=req.get("holdTicks").getAsInt();
            if(held>=0||duration<1||duration>40||current.isEmpty()||!current.equals(expected)){
                write(Map.of("type","rejected","sequence",seq,"reason","scope or hold duration","screen",current));return;}
            var ctx=context(mc);
            if(req.has("context")){
                var expectedContext=req.getAsJsonObject("context");var actual=JSON.toJsonTree(ctx).getAsJsonObject();
                for(var field:expectedContext.entrySet())if(!actual.has(field.getKey())||!actual.get(field.getKey()).equals(field.getValue())){
                    write(Map.of("type","rejected","sequence",seq,"reason","native action context changed","actual",ctx));return;
                }
            }
            var matches=Arrays.stream(mc.options.keyMappings).filter(k->k.getName().equals(want)).toList();
            if(matches.size()!=1){write(Map.of("type","rejected","sequence",seq,"reason","missing or ambiguous native registration"));return;}
            KeyMapping mapping=matches.getFirst();var key=mapping.getKey();
            // Keysyms only in this first proof. Mouse, scancode and modifier
            // chords remain explicit gaps until their native paths are covered.
            if(mapping.isUnbound()||key.getType()!=InputConstants.Type.KEYSYM||key.getValue()<0||!mapping.getKeyConflictContext().isActive()||!mapping.getKeyModifier().name().equals("NONE")){
                write(Map.of("type","rejected","sequence",seq,"reason","unsupported or inactive registered binding","registration",info(mapping)));return;}
            // Conflicting live bindings must not silently activate two mods.
            long conflicts=Arrays.stream(mc.options.keyMappings).filter(k->k!=mapping&&!k.isUnbound()&&k.getKey().equals(key)&&k.getKeyConflictContext().isActive()&&k.getKeyModifier().name().equals("NONE")).count();
            if(conflicts!=0){write(Map.of("type","rejected","sequence",seq,"reason","active native key conflict","registration",info(mapping),"conflicts",conflicts));return;}
            held=key.getValue();heldBinding=want;heldScreen=current;heldWindow=mc.getWindow().getWindow();mods=0;pressedAt=tick;releaseAt=tick+duration;polls=0;
            write(Map.of("type","press","sequence",seq,"tick",tick,"screen",current,"holdTicks",duration,"registration",info(mapping),"context",ctx));
            mc.keyboardHandler.keyPress(heldWindow,held,0,1,mods); // original client event path
        }catch(Exception e){try{release(mc,"error");write(Map.of("type","error","tick",tick,"error",e.toString()));}catch(Exception ignored2){held=-1;} }
    }
    /** Native polling (GuideME and other mods) reads the same bounded input. */
    public static boolean held(long window,int key){
        boolean down=output!=null&&held>=0&&window==heldWindow&&key==held;
        if(down)polls++;
        return down;
    }
}
