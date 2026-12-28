package dev.cim.hud;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** An explicitly selected stock client GUI scale, never inferred from view
 * distance or language: ClientInformation does not transmit GUI size/scale.
 * Auto remains the default. The normalized HUD pointer needs no selection. */
public final class NativeViewport {
    private static final Map<UUID,Integer> choices=new ConcurrentHashMap<>();
    private NativeViewport(){}
    public static int parse(String value){
        if(value.equalsIgnoreCase("auto"))return 0;
        if(!value.matches("[1-8]"))throw new IllegalArgumentException("GUI scale must be Auto or 1–8");
        return Integer.parseInt(value);
    }
    public static int scale(UUID viewer){
        return choices.getOrDefault(viewer,parse(System.getProperty("cim.hud.guiScaleOverride","auto")));
    }
    public static void set(UUID viewer,String value){choices.put(viewer,parse(value));}
    public static String label(int scale){return scale==0?"Auto":String.valueOf(scale);}
    static String effect(String base,int scale){
        if(!base.matches("c-imagine:ponder_ui/frame_[0-9]{4}")||scale<0||scale>8)throw new IllegalArgumentException("invalid native frame profile");
        return scale==0?base:base+"_g"+scale;
    }
    public static void main(String[] args){
        var a=UUID.randomUUID();var b=UUID.randomUUID();
        set(a,"3");set(b,"auto");if(scale(a)!=3||scale(b)!=0)throw new AssertionError("per-viewer isolation");
        if(!effect("c-imagine:ponder_ui/frame_0368",3).endsWith("_g3")||!effect("c-imagine:ponder_ui/frame_0368",0).endsWith("0368"))throw new AssertionError("effect selection");
        for(String invalid:new String[]{"0","9","-1","manual","3.0"})try{parse(invalid);throw new AssertionError("invalid accepted: "+invalid);}catch(IllegalArgumentException expected){}
        for(int w:new int[]{427,602,855})for(int h:new int[]{240,343,480})for(int i=-100;i<=100;i++){
            double x=i*.49*w/100,y=-i*.49*h/100;int color=HudLayout.normalizedColor(x,y,w,h);
            double tx=(color>>12&4095)*w/4095.0-w/2,ty=(color&4095)*h/4095.0-h/2;
            if(Math.abs(x-tx)>w/8190.0+1e-8||Math.abs(y-ty)>h/8190.0+1e-8)throw new AssertionError("pointer quantization");
        }
        if(HudLayout.decode(-HudLayout.ascent(HudLayout.normalizedId())+12)!=HudLayout.normalizedId())throw new AssertionError("normalized font id");
        System.out.println("NativeViewport: explicit per-viewer profiles, 1809 normalized pointer checks, invalid values refused");
    }
}
