package dev.cim.hud;

import com.google.gson.JsonObject;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

/** Explicit proof-only source scene playback with real shared HUD input and
 * actual player-private display entities. Does not advertise full Ponder UI. */
final class PonderDemoSession {
    private final PonderDemoData data;
    private final PonderDisplayRenderer renderer;
    final ScreenPointer pointer;
    final ModalPresentation presentation;
    private final JavaPlugin plugin;
    private int sample,last=-1,live;
    private boolean playing,slow;
    private final Player player;
    private final net.kyori.adventure.key.Key ownedPostEffect;
    private String chromeNotice="";
    private long noticeUntil,lastClock;
    PonderDemoSession(Player p,JavaPlugin plugin,PonderDemoData data,double fixtureFov,int initial,boolean paused){
        String effect=System.getProperty("cim.ponder.postEffect","");
        if(!effect.isEmpty()&&!java.util.Set.of("c-imagine:ponder_menu","c-imagine:ponder_menu_depth_probe").contains(effect))
            throw new IllegalArgumentException("unrecognized private Ponder post effect");
        this.data=data;this.plugin=plugin;this.renderer=new PonderDisplayRenderer(p,plugin,fixtureFov);
        this.player=p;
        pointer=new ScreenPointer(210,118,p.getYaw(),p.getPitch());
        presentation=new ModalPresentation(p,plugin.getLogger(),true);
        sample=Math.max(0,Math.min(initial,data.timeline().size()-1));
        playing=!paused;
        // An explicitly installed, private resource-pack effect is scoped
        // to the current player and UI lifecycle. Never clear another
        // effect that may already be active for normal gameplay.
        if(!effect.isEmpty()){
            var key=net.kyori.adventure.key.Key.key(effect);
            boolean already=p.postEffects().values().contains(key);
            if(already)ownedPostEffect=null;
            else if(p.postEffects().add(key)){
                ownedPostEffect=key;
                p.postEffects().update();
                plugin.getLogger().info("[cim-ponder] private native post effect added: "+key);
            }else{
                renderer.close();presentation.close();
                throw new IllegalStateException("private Ponder post effect could not be added");
            }
        }else ownedPostEffect=null;
    }
    void draw(Player p,HudFrame hud,long clock){
        lastClock=clock;pointer.look(p.getYaw(),p.getPitch());presentation.refresh(clock);
        var frame=data.timeline().seek(sample);
        if(sample!=last){
            live=renderer.apply(data.planner().plan(frame));last=sample;
            if(sample%20==0||sample==data.timeline().size()-1||!playing)
                plugin.getLogger().info("[cim-ponder] proof native sample="+sample+" storyTick="+frame.tick()+" displayEntities="+live);
        }
        JsonObject meta=frame.metadata();
        boolean nativeChrome=data.chrome()!=null&&meta.has("nativeChrome");
        if(nativeChrome){
            // Source title relative to the native menu GUI centre; original
            // item/tag header and background blur remain separate proof gaps.
            hud.freeShadowed(-155,-95,"Pondering about...");
            wrapped(hud,-155,-81,meta.get("title").getAsString(),150);
            data.chrome().draw(hud,meta);
            if(clock<=noticeUntil&&!chromeNotice.isEmpty())
                hud.freeShadowed(-HudText.width(chromeNotice)/2,77,chromeNotice);
        }else{
            hud.freeShadowed(-192,-98,"Pondering about...");
            wrapped(hud,-192,-85,meta.get("title").getAsString(),180);
            hud.freeShadowed(-170,98,"< Prev");
            hud.freeShadowed(-68,98,playing?"Pause":"Play");
            hud.freeShadowed(8,98,"Replay");
            hud.freeShadowed(78,98,"Next >");
            hud.freeShadowed(151,98,"Close");
            String progress=frame.tick()+"/"+meta.get("duration").getAsInt()+" ticks";
            hud.freeShadowed(-HudText.width(progress)/2,82,progress);
        }
        // Actual native authored overlay text only, not the source screenshot.
        PonderProjection projection=PonderProjection.from(meta);
        for(var element:frame.elements().values()){
            var e=element.data();
            if(!e.get("visible").getAsBoolean()||!e.has("kind")||!e.get("kind").getAsString().equals("text")||!e.has("text")||e.get("text").isJsonNull())continue;
            var at=e.getAsJsonArray("sceneSpace");
            if(at==null||at.size()!=3)continue;
            var q=projection.project(at.get(0).getAsDouble(),at.get(1).getAsDouble(),at.get(2).getAsDouble());
            int x=(int)Math.round(q.x()-projection.width()/2.0)+8;
            int y=(int)Math.round(q.y()-projection.height()/2.0);
            x=Math.max(-195,Math.min(48,x));y=Math.max(-78,Math.min(64,y));
            wrapped(hud,x,y,e.get("text").getAsString(),145);
        }
        hud.free(pointer.x(),pointer.y(),String.valueOf(HudPack.CURSOR),HudPack.CURSOR_ADVANCE);
        if(playing&&sample+1<data.timeline().size()&&(!slow||clock%3==0))sample++;
        else if(sample+1>=data.timeline().size())playing=false;
    }
    /** Returns true for Close. */
    boolean click(Player p){
        pointer.look(p.getYaw(),p.getPitch());
        int x=pointer.x(),y=pointer.y();
        if(data.chrome()!=null){
            var frame=data.timeline().seek(sample);
            if(frame.metadata().has("nativeChrome")){
                var hit=data.chrome().hit(frame.metadata(),x,y);
                if(hit==null)return false;
                switch(hit.role()){
                    case "close":return true;
                    case "replay":sample=0;playing=true;break;
                    case "progress":sample=Math.max(0,Math.min(data.timeline().size()-1,
                            (int)Math.round(hit.fraction()*(data.timeline().size()-1))));break;
                    case "slowMode":slow=!slow;break;
                    // Identifying and switching tutorials require original
                    // native callbacks; do not pretend this proof provides them.
                    default:chromeNotice="Not available in this proof";noticeUntil=lastClock+40;break;
                }
                return false;
            }
        }
        if(y<90||y>114)return false;
        if(x>140)return true;
        if(x<-100){sample=Math.max(0,sample-20);playing=false;}
        else if(x<-8){playing=!playing;if(playing&&sample==data.timeline().size()-1)sample=0;}
        else if(x<68){sample=0;playing=true;}
        else{sample=Math.min(data.timeline().size()-1,sample+20);playing=false;}
        return false;
    }
    private static void wrapped(HudFrame hud,int x,int y,String raw,int width){
        StringBuilder line=new StringBuilder();int row=0;
        for(String word:HudText.sanitize(raw).split(" ")){
            String candidate=line.isEmpty()?word:line+" "+word;
            if(HudText.width(candidate)>width&&!line.isEmpty()){
                hud.freeShadowed(x,y+row++*10,line.toString());line.setLength(0);
            }
            if(!line.isEmpty())line.append(' ');line.append(word);
        }
        if(!line.isEmpty())hud.freeShadowed(x,y+row*10,line.toString());
    }
    void close(){
        try{renderer.close();}
        finally{
            try{
                if(ownedPostEffect!=null){
                    boolean removed=player.postEffects().remove(ownedPostEffect);
                    player.postEffects().update();
                    plugin.getLogger().info("[cim-ponder] private native post effect removed="+removed+": "+ownedPostEffect);
                }
            }finally{presentation.close();}
        }
        plugin.getLogger().info("[cim-ponder] proof scene displays released");
    }
}
