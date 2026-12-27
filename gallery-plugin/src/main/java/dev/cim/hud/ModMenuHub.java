package dev.cim.hud;

import dev.cim.f2v.discovery.ModScanner;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;
import org.bukkit.entity.Player;

/** Shared entry point for mod-owned client screens. Archive identity is
 * source metadata, not a claimed runnable screen. Only a translated provider
 * can register and enable an action in the hub. */
final class ModMenuHub {
    record Mod(String id,String name,String version){}
    record Route(String namespace,String id,String title,Consumer<Player> open){}
    static final int WIDTH=252,HEIGHT=174;
    private static final int X=-WIDTH/2,Y=-HEIGHT/2,ROWS=6,ROW_Y=Y+35,ROW_H=18;
    private final Map<String,Mod> mods=new TreeMap<>();
    private final Map<String,Route> routes=new TreeMap<>();
    static final class State { int page; String selected; }
    ModMenuHub(Path dir)throws IOException{
        if(!Files.isDirectory(dir))return;
        try(var paths=Files.list(dir)){
            for(Path p:paths.filter(f->f.getFileName().toString().endsWith(".jar")).sorted().toList())
                registerMetadata(ModScanner.scanMetadata(p));
        }
    }
    private void registerMetadata(ModScanner.Profile p){
        for(String id:p.modIds)if(!id.isBlank()&&!id.equals("?")&&!p.declaredLibrary)
            mods.putIfAbsent(id,new Mod(id,id.equals(p.modId)&&!p.modName.equals("?")?p.modName:id,p.modVersions.getOrDefault(id,p.version)));
        for(var nested:p.nested)registerMetadata(nested);
    }
    void register(Route r){
        if(!mods.containsKey(r.namespace())||r.id().isBlank())throw new IllegalArgumentException("unknown mod route");
        String key=r.namespace()+":"+r.id();
        if(routes.putIfAbsent(key,r)!=null)throw new IllegalArgumentException("duplicate mod route "+key);
    }
    private List<Mod> installed(){return List.copyOf(mods.values());}
    private List<Route> providerRoutes(String id){return routes.values().stream().filter(r->r.namespace().equals(id)).toList();}
    private static boolean inside(ScreenPointer p,int x,int y,int w,int h){
        return p.rawX()>=x&&p.rawX()<x+w&&p.rawY()>=y&&p.rawY()<y+h;
    }
    private static String fit(String raw,int w){
        String s=HudText.sanitize(raw);
        if(HudText.width(s)<=w)return s;
        while(!s.isEmpty()&&HudText.width(s+"...")>w)s=s.substring(0,s.length()-1);
        return s+"...";
    }
    private static void row(HudFrame f,ScreenPointer p,int y,String name,String sub){
        char glyph=inside(p,X+10,y,WIDTH-20,ROW_H)?HudPack.HUB_ROW_HOVER:HudPack.HUB_ROW;
        f.free(X+10,y,String.valueOf(glyph),WIDTH-20+1);
        f.freeShadowed(X+16,y+5,fit(name,145));
        if(!sub.isBlank()){
            String s=fit(sub,64);f.freeShadowed(X+WIDTH-16-HudText.width(s),y+5,s);
        }
    }
    void draw(HudFrame f,ScreenPointer p,State s){
        f.free(X,Y,String.valueOf(HudPack.HUB_PANEL),WIDTH+1);
        f.freeShadowed(X+12,Y+10,s.selected==null?"MODS":fit(mods.get(s.selected).name(),180));
        f.freeShadowed(X+12,Y+23,s.selected==null?"Installed mod archives":fit("Mod ID: "+s.selected,WIDTH-24));
        if(s.selected==null){
            List<Mod> entries=installed();
            int pages=Math.max(1,(entries.size()+ROWS-1)/ROWS);s.page=Math.max(0,Math.min(pages-1,s.page));
            for(int i=0;i<ROWS&&s.page*ROWS+i<entries.size();i++){
                Mod m=entries.get(s.page*ROWS+i);
                int n=providerRoutes(m.id()).size();
                row(f,p,ROW_Y+i*ROW_H,m.name(),n==0?"Not linked":n+" menus");
            }
            f.freeShadowed(X+12,Y+HEIGHT-17,s.page>0?"< Prev":"");
            f.freeShadowed(X+107,Y+HEIGHT-17,(s.page+1)+"/"+pages);
            if(s.page+1<pages)f.freeShadowed(X+WIDTH-48,Y+HEIGHT-17,"Next >");
        }else{
            Mod m=mods.get(s.selected);List<Route> found=providerRoutes(s.selected);
            f.freeShadowed(X+16,ROW_Y,fit("Version: "+m.version(),WIDTH-32));
            if(found.isEmpty())f.freeShadowed(X+16,ROW_Y+22,"No pause-menu routes linked yet");
            else for(int i=0;i<Math.min(ROWS-1,found.size());i++)row(f,p,ROW_Y+18+i*ROW_H,found.get(i).title(),"Open >");
            f.freeShadowed(X+12,Y+HEIGHT-17,"< Mods");
        }
        f.freeShadowed(X+WIDTH-39,Y+10,"Close");
        f.free(p.x(),p.y(),String.valueOf(HudPack.CURSOR),HudPack.CURSOR_ADVANCE);
    }
    /** Returns a deferred command only for an explicitly selected registered route. */
    Consumer<Player> click(ScreenPointer p,State s,Runnable close){
        if(inside(p,X+WIDTH-45,Y+3,45,24))return ignored->close.run();
        if(s.selected==null){
            if(inside(p,X+6,Y+HEIGHT-23,60,22)){s.page=Math.max(0,s.page-1);return null;}
            if(inside(p,X+WIDTH-66,Y+HEIGHT-23,60,22)){s.page=Math.min(Math.max(0,(mods.size()-1)/ROWS),s.page+1);return null;}
            for(int i=0;i<ROWS;i++)if(inside(p,X+10,ROW_Y+i*ROW_H,WIDTH-20,ROW_H)){
                List<Mod> entries=installed();int idx=s.page*ROWS+i;if(idx<entries.size())s.selected=entries.get(idx).id();break;
            }
        }else{
            if(inside(p,X+6,Y+HEIGHT-23,64,22)){s.selected=null;return null;}
            List<Route> found=providerRoutes(s.selected);
            for(int i=0;i<Math.min(ROWS-1,found.size());i++)if(inside(p,X+10,ROW_Y+18+i*ROW_H,WIDTH-20,ROW_H)){
                Route route=found.get(i);return player->{close.run();route.open().accept(player);};
            }
        }
        return null;
    }
    int count(){return mods.size();}
}
