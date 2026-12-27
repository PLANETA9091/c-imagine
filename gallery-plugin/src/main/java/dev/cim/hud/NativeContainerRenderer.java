package dev.cim.hud;

import com.google.gson.JsonObject;
import dev.cim.f2v.ItemText;
import org.bukkit.plugin.java.JavaPlugin;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipFile;

/** First source-declarative container presentation provider. Source sprites
 * and native stack state only; unsupported native controls are not fake buttons. */
final class NativeContainerRenderer {
    private final DeclarativeMenuLayout layouts;
    private final WidgetAtlas atlas;
    private final ItemGlyphs items;
    private final ItemText lang;
    private final JavaPlugin plugin;
    private final Set<String> warned=new HashSet<>();
    NativeContainerRenderer(JavaPlugin plugin,Path actualPack,WidgetAtlas atlas)throws IOException{
        this.plugin=plugin;this.atlas=atlas;this.layouts=DeclarativeMenuLayout.load(actualPack);
        Map<String,String> ids=new HashMap<>();
        try(ZipFile zip=new ZipFile(actualPack.toFile())){
            var f=zip.getEntry("assets/cimhud/item-glyphs.tsv");
            if(f!=null)try(var in=zip.getInputStream(f)){
                for(String row:new String(in.readAllBytes(),StandardCharsets.UTF_8).split("\\R")){
                    if(row.isBlank())continue;
                    String[] p=row.split("\t");if(p.length!=3)throw new IOException("invalid served item glyph table");
                    ids.put(p[0],p[1]+"\t"+p[2]);
                }
            }
        }
        items=new ItemGlyphs(ids);
        lang=new ItemText(Path.of(System.getProperty("user.dir"),"mods"),plugin.getLogger());
    }
    DeclarativeMenuLayout.Resolved resolve(NativeContainerOpenEvent.View view){
        var layout=layouts.resolve(view.schema());
        if(!layout.completeSlots()||layout.width()>300||layout.height()>220)
            throw new IllegalStateException("unsupported native container layout "+layout.gaps());
        return layout;
    }
    void draw(HudFrame f,DeclarativeMenuLayout.Resolved layout,NativeContainerOpenEvent.View view,ScreenPointer pointer,Map<String,Integer> numbers,String focusedKey,String fieldHint){
        int originX=layout.originX(),originY=layout.originY();
        atlas.draw(f,layout.backgroundSprite(),originX,originY);
        JsonObject text=layout.style().getAsJsonObject("text");
        if(text!=null)for(var e:text.entrySet()){
            var label=e.getValue().getAsJsonObject();
            if(!label.has("position")||!label.has("text")||!label.get("text").isJsonObject())continue;
            JsonObject pos=label.getAsJsonObject("position"),content=label.getAsJsonObject("text");
            if(!content.has("translate"))continue;
            String key=content.get("translate").getAsString();
            String value=key.equals("container.inventory")?"Inventory":lang.translate(key);
            if(value==null||layout.labelWash()<0){warn("missing source label "+key);continue;}
            int x=axis(pos,"left","right",layout.width()),y=axis(pos,"top","bottom",layout.height());
            String s=HudText.sanitize(value);
            f.freeWashed(originX+x,originY+y,s,HudText.width(s),layout.labelWash());
        }
        for(var slot:layout.slots()){
            int x=originX+slot.x(),y=originY+slot.y();
            var stack=view.slots().get(slot.menuIndex());
            if(stack==null)continue;
            var icon=view.schema().icons().get(slot.menuIndex());
            if(icon!=null&&icon.enabled()&&(stack.empty()||icon.withItem())){
                if(icon.opacity()!=1f||!atlas.draw(f,icon.sprite(),x,y))warn("unsupported native icon opacity/art "+icon.sprite());
            }
            if(!stack.empty())item(f,stack,x,y);
        }
        for(var w:layout.navigation()){
            int x=originX+w.x(),y=originY+w.y();
            atlas.draw(f,"appeng/client/gui/Icon.TAB_BUTTON_BACKGROUND",x,y);
            atlas.draw(f,w.icon(),x+2,y+1);
        }
        String hint=fieldHint;
        for(var n:layout.numbers()){
            Integer value=numbers.get(n.key());if(value==null)continue;
            for(var b:n.buttons()){
                int x=originX+b.x(),y=originY+b.y();
                boolean hover=pointer.rawX()>=x&&pointer.rawX()<x+b.width()&&pointer.rawY()>=y&&pointer.rawY()<y+b.height();
                atlas.draw(f,n.artPrefix()+(hover?"button_highlighted/":"button/")+b.width(),x,y);
                String label=(b.delta()>0?"+":"")+b.delta();
                f.freeWashed(x+b.width()/2-HudText.width(label)/2,y+6,label,HudText.width(label),hover?n.hoverWash():n.normalWash());
            }
            int x=originX+n.inputX(),y=originY+n.inputY();
            boolean focused=n.key().equals(focusedKey);
            boolean hover=pointer.rawX()>=x&&pointer.rawX()<x+n.inputWidth()&&pointer.rawY()>=y&&pointer.rawY()<y+12;
            atlas.draw(f,n.artPrefix()+"field/"+(focused?0:24)+"/"+n.inputWidth(),x,y);
            if(!focused&&hover&&hint==null)hint="Click to edit";
            String label=value.toString();
            f.freeWashed(x+2,y+2,label,HudText.width(label),n.normalWash());
        }
        if(hint!=null){
            String label=HudText.sanitize(hint);
            int y=originY+layout.height()+7;
            if(y+9<=118)f.freeShadowed(originX+(layout.width()-HudText.width(label))/2,y,label);
        }
        var over=layout.at(pointer.rawX(),pointer.rawY());
        if(over!=null)f.free(originX+over.x()-1,originY+over.y()-1,String.valueOf(HudPack.SLOT_HOVER),19);
        var carried=view.carried();
        if(carried!=null&&!carried.empty())item(f,carried,pointer.x()-8,pointer.y()-8);
        f.free(pointer.x(),pointer.y(),String.valueOf(HudPack.CURSOR),HudPack.CURSOR_ADVANCE);
    }
    private void item(HudFrame f,NativeContainerOpenEvent.Stack stack,int x,int y){
        String glyph=items.glyph(stack.id());
        if(glyph==null){warn("missing actual served item glyph "+stack.id());return;}
        f.free(x,y,glyph,items.advance(stack.id()));
        if(stack.count()>1){String n=""+stack.count();f.freeShadowed(x+16-HudText.width(n),y+9,n);}
    }
    private void warn(String message){if(warned.add(message))plugin.getLogger().warning("[cim-container] "+message);}
    private static int axis(JsonObject p,String near,String far,int extent){
        return p.has(near)?p.get(near).getAsInt():p.has(far)?extent-p.get(far).getAsInt():0;
    }
}
