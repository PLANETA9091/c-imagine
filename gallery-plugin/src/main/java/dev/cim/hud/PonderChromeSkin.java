package dev.cim.hud;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;

/** Paint observed native screen widgets in shared HUD coordinates.
 * Actual sprite regions come from the runtime receipt. Boxes/progress are
 * candidate primitive repaints and still require an actual visual comparison.
 * No screenshots, invented mod menus, or assumptions about other mod IDs. */
final class PonderChromeSkin {
    private final WidgetAtlas atlas;
    PonderChromeSkin(WidgetAtlas atlas){this.atlas=atlas;}
    record Hit(String role,double fraction){}
    private record Widget(JsonObject data,int x,int y,int width,int height,int alpha){
        boolean visible(){return data.get("visible").getAsBoolean()&&alpha>0;}
        boolean active(){return data.get("active").getAsBoolean();}
        List<String> roles(){
            List<String> result=new ArrayList<>();
            for(var role:data.getAsJsonArray("roles"))result.add(role.getAsString());
            return result;
        }
    }
    private static List<Widget> widgets(JsonObject frame){
        JsonObject chrome=frame.getAsJsonObject("nativeChrome");
        if(chrome==null)return List.of();
        int halfW=frame.get("guiWidth").getAsInt()/2,halfH=frame.get("guiHeight").getAsInt()/2;
        List<Widget> result=new ArrayList<>();
        for(var item:chrome.getAsJsonArray("widgets")){
            JsonObject data=item.getAsJsonObject();JsonArray bounds=data.getAsJsonArray("bounds");
            if(bounds.size()!=4||!data.has("visible")||!data.has("active"))continue;
            JsonObject element=data.getAsJsonObject("element");
            int alpha=element!=null&&element.has("alpha")
                    ?Math.max(0,Math.min(255,(int)Math.floor(element.get("alpha").getAsDouble()*255+.5))):255;
            result.add(new Widget(data,bounds.get(0).getAsInt()-halfW,bounds.get(1).getAsInt()-halfH,
                    bounds.get(2).getAsInt(),bounds.get(3).getAsInt(),alpha));
        }
        return result;
    }
    int requireArt(JsonObject frame)throws java.io.IOException{
        if(!frame.has("nativeChrome"))throw new java.io.IOException("no actual native chrome");
        int icons=0;
        for(var w:widgets(frame)){
            if(!w.visible())continue;
            if(w.data.has("progress")){
                for(String kind:List.of("track","fill"))for(int width=1;width<=128;width*=2)
                    if(!atlas.has("native/chrome/bar/"+kind+"/"+width))
                        throw new java.io.IOException("missing native progress primitive");
                if(!atlas.has("native/chrome/bar/keyframe"))throw new java.io.IOException("missing keyframe primitive");
            }
            JsonObject e=w.data.getAsJsonObject("element");
            if(e!=null&&e.has("nativeEnumClass")&&e.has("nativeEnum")){
                if(!atlas.has(iconId(e,w.alpha)))throw new java.io.IOException("source icon absent: "+iconId(e,w.alpha));
                JsonObject box=w.data.getAsJsonObject("box");
                if(box!=null&&!atlas.has(boxId(w,box)))throw new java.io.IOException("source box paint absent");
                icons++;
            }
        }
        return icons;
    }
    private static String iconId(JsonObject e,int alpha){
        return e.get("nativeEnumClass").getAsString().replace('.','/')+"."+e.get("nativeEnum").getAsString()+"@alpha:"+alpha;
    }
    private static String boxId(Widget w,JsonObject b){
        List<String> color=new ArrayList<>();
        for(String key:List.of("background","borderTop","borderBot")){
            JsonArray values=b.getAsJsonArray(key);if(values==null||values.size()!=4)return "";
            for(var v:values)color.add(String.valueOf(v.getAsInt()));
        }
        return "native/chrome/box/"+w.width+"x"+w.height+"/"+b.get("borderOffset").getAsInt()+"/"+w.alpha+"/"+String.join("-",color);
    }
    void draw(HudFrame hud,JsonObject frame){
        draw(hud,frame,false);
    }
    void draw(HudFrame hud,JsonObject frame,boolean nativePrimitives){
        draw(hud,frame,nativePrimitives,false);
    }
    void draw(HudFrame hud,JsonObject frame,boolean nativePrimitives,boolean nativeGlyphs){
        for(Widget w:widgets(frame)){
            if(!w.visible())continue;
            if(w.data.has("progress")){
                if(nativePrimitives)continue;
                int width=w.width+4;
                strip(hud,"track",w.x-2,w.y-2,width);
                int filled=(int)Math.round(Math.max(0,Math.min(1,w.data.get("progress").getAsDouble()))*width);
                strip(hud,"fill",w.x-2,w.y-2,filled);
                int duration=frame.get("duration").getAsInt();
                if(duration>0)for(var key:frame.getAsJsonArray("keyframes")){
                    int x=w.x-2+(int)Math.round((double)key.getAsInt()/duration*width);
                    atlas.draw(hud,"native/chrome/bar/keyframe",x,w.y-3);
                }
                continue;
            }
            JsonObject e=w.data.getAsJsonObject("element");
            // Do not display a blank pretend tag/item; missing provider is an
            // explicit coverage gap in the original runtime receipt.
            if(e==null||!e.has("nativeEnumClass")||!e.has("nativeEnum"))continue;
            JsonObject box=w.data.getAsJsonObject("box");
            if(box!=null&&!nativePrimitives){
                int margin=box.get("borderOffset").getAsInt()+2;
                atlas.draw(hud,boxId(w,box),w.x-margin,w.y-margin);
            }
            int width=e.getAsJsonArray("rect").get(2).getAsInt(),height=e.getAsJsonArray("rect").get(3).getAsInt();
            if(!Boolean.getBoolean("cim.ponder.nativeIconPostfx"))
                atlas.draw(hud,iconId(e,w.alpha),w.x+(w.width-width)/2,w.y+(w.height-height)/2);
            if(!nativeGlyphs&&w.alpha>=240&&w.data.has("shortcut")){
                String key=w.data.get("shortcut").getAsString();
                hud.freeShadowed(w.x+w.width-HudText.width(key),w.y+w.height-6,key);
            }
        }
    }
    private void strip(HudFrame hud,String kind,int x,int y,int width){
        for(int remaining=width;remaining>0;){
            int tile=Math.min(128,Integer.highestOneBit(remaining));
            atlas.draw(hud,"native/chrome/bar/"+kind+"/"+tile,x,y);
            x+=tile;remaining-=tile;
        }
    }
    Hit hit(JsonObject frame,int x,int y){
        for(Widget w:widgets(frame)){
            if(!w.visible()||!w.active())continue;
            if(w.data.has("progress")){
                if(x>=w.x-2&&x<=w.x+w.width+2&&y>=w.y-5&&y<=w.y+w.height+5)
                    return new Hit("progress",Math.max(0,Math.min(1,(double)(x-w.x+2)/(w.width+4))));
            }else if(x>=w.x-2&&x<=w.x+w.width+2&&y>=w.y-2&&y<=w.y+w.height+2&&!w.roles().isEmpty()){
                return new Hit(w.roles().getFirst(),0);
            }
        }
        return null;
    }
}
