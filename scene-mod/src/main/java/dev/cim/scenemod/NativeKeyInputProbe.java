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
import java.util.List;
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
    /** Re-resolve the exact original live widget before sending a real mouse
     * click. The source GUI's own hit testing, Forge hooks and listener decide
     * what action follows; no per-mod callback is inferred. */
    private static void widget(Minecraft mc,com.google.gson.JsonObject request,long seq)throws java.io.IOException{
        String current=screen(mc);var expected=request.getAsJsonObject("widget");
        var tree=JSON.toJsonTree(NativeScreenChrome.observe(mc.screen)).getAsJsonObject();
        var candidates=new java.util.ArrayList<com.google.gson.JsonObject>();
        for(var item:tree.getAsJsonArray("widgets")){
            var actual=item.getAsJsonObject();boolean same=true;
            for(var key:expected.entrySet())if(!actual.has(key.getKey())||!actual.get(key.getKey()).equals(key.getValue())){same=false;break;}
            if(same&&actual.has("visible")&&actual.get("visible").getAsBoolean()&&actual.has("active")&&actual.get("active").getAsBoolean())candidates.add(actual);
        }
        if(expected.size()<3||!expected.has("ordinal")||!expected.has("class")||!expected.has("bounds")||candidates.size()!=1){
            write(Map.of("type","rejected","sequence",seq,"reason","widget identity absent, changed or ambiguous"));return;}
        var actual=candidates.getFirst();var bounds=actual.getAsJsonArray("bounds");
        double x=bounds.get(0).getAsDouble()+bounds.get(2).getAsDouble()/2.0,y=bounds.get(1).getAsDouble()+bounds.get(3).getAsDouble()/2.0;
        var w=mc.getWindow();if(x<0||y<0||x>=w.getGuiScaledWidth()||y>=w.getGuiScaledHeight()){
            write(Map.of("type","rejected","sequence",seq,"reason","widget outside live screen"));return;}
        var mouse=(dev.cim.scenemod.mixin.NativeMouseInvoker)(Object)mc.mouseHandler;
        long window=w.getWindow();
        mouse.cimscene$nativeMove(window,x*w.getScreenWidth()/w.getGuiScaledWidth(),y*w.getScreenHeight()/w.getGuiScaledHeight());
        if(!screen(mc).equals(current)){write(Map.of("type","rejected","sequence",seq,"reason","screen changed during hover"));return;}
        write(Map.of("type","widget_press","sequence",seq,"tick",tick,"screen",current,"widget",actual));
        mouse.cimscene$nativePress(window,0,1,0);mouse.cimscene$nativePress(window,0,0,0);
        write(Map.of("type","widget_release","sequence",seq,"tick",tick,"screen",screen(mc),"state",NativeScreenState.observe(mc.screen)));
    }
    /** Document links, lists, and custom client widgets can use the native
     * pointer path even when they are not AbstractWidget instances. */
    private static void pointer(Minecraft mc,com.google.gson.JsonObject request,long seq,boolean scroll)throws java.io.IOException{
        var w=mc.getWindow();var dimensions=request.getAsJsonArray("gui");
        double x=request.get("x").getAsDouble(),y=request.get("y").getAsDouble();
        if(dimensions.size()!=2||dimensions.get(0).getAsInt()!=w.getGuiScaledWidth()||dimensions.get(1).getAsInt()!=w.getGuiScaledHeight()||
            !Double.isFinite(x)||!Double.isFinite(y)||x<0||y<0||x>=w.getGuiScaledWidth()||y>=w.getGuiScaledHeight()){
            write(Map.of("type","rejected","sequence",seq,"reason","pointer geometry mismatch"));return;
        }
        int button=scroll?0:request.get("button").getAsInt();double wheel=scroll?request.get("wheel").getAsDouble():0;
        if(button<0||button>1||!Double.isFinite(wheel)||Math.abs(wheel)>3){write(Map.of("type","rejected","sequence",seq,"reason","unsupported pointer action"));return;}
        var mouse=(dev.cim.scenemod.mixin.NativeMouseInvoker)(Object)mc.mouseHandler;long window=w.getWindow();String before=screen(mc);
        var beforeState=NativeScreenState.observe(mc.screen);
        mouse.cimscene$nativeMove(window,x*w.getScreenWidth()/w.getGuiScaledWidth(),y*w.getScreenHeight()/w.getGuiScaledHeight());
        if(!screen(mc).equals(before)){write(Map.of("type","rejected","sequence",seq,"reason","screen changed during hover"));return;}
        if(scroll)mouse.cimscene$nativeScroll(window,0,wheel);else {mouse.cimscene$nativePress(window,button,1,0);mouse.cimscene$nativePress(window,button,0,0);}
        write(Map.of("type",scroll?"scroll":"pointer_click","sequence",seq,"tick",tick,"before",beforeState,"after",NativeScreenState.observe(mc.screen),"xy",List.of(x,y),"wheel",wheel));
    }
    private static void tick(ClientTickEvent.Post ignored){
        var mc=Minecraft.getInstance();tick++;
        try{
            if(!privateFixture(mc)){release(mc,"fixture left");return;}
            String current=screen(mc);
            if(!census){write(Map.of("type","bindings","tick",tick,"bindings",Arrays.stream(mc.options.keyMappings).map(NativeKeyInputProbe::info).toList()));census=true;}
            if(!lastScreen.equals(current)){
                write(Map.of("type","screen","tick",tick,"before",lastScreen,"after",current,"state",NativeScreenState.observe(mc.screen)));lastScreen=current;
                if(mc.screen!=null)try{write(Map.of("type","widgets","tick",tick,"screen",current,"tree",NativeScreenChrome.observe(mc.screen)));}
                catch(RuntimeException gap){write(Map.of("type","widget_gap","tick",tick,"screen",current,"error",gap.toString()));}
            }
            if(held>=0&&(!heldScreen.equals(current)||tick>=releaseAt))release(mc,!heldScreen.equals(current)?"screen changed":"bounded hold elapsed");
            if(!Files.isRegularFile(command))return;
            var req=JsonParser.parseString(Files.readString(command)).getAsJsonObject();long seq=req.get("sequence").getAsLong();
            if(seq<=sequence)return;sequence=seq;
            String expected=req.get("screen").getAsString(),kind=req.has("kind")?req.get("kind").getAsString():"binding";
            boolean click=kind.equals("widget"),point=kind.equals("pointer"),scroll=kind.equals("scroll");
            int duration=click||point||scroll?1:req.get("holdTicks").getAsInt();
            if(held>=0||duration<1||duration>40||current.isEmpty()||!current.equals(expected)){
                write(Map.of("type","rejected","sequence",seq,"reason","scope or hold duration","screen",current));return;}
            var ctx=context(mc);
            if(req.has("context")){
                var expectedContext=req.getAsJsonObject("context");var actual=JSON.toJsonTree(ctx).getAsJsonObject();
                for(var field:expectedContext.entrySet())if(!actual.has(field.getKey())||!actual.get(field.getKey()).equals(field.getValue())){
                    write(Map.of("type","rejected","sequence",seq,"reason","native action context changed","actual",ctx));return;
                }
            }
            if(click){widget(mc,req,seq);return;}
            if(point||scroll){pointer(mc,req,seq,scroll);return;}
            String want=req.get("binding").getAsString();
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
