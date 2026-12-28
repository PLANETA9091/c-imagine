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
    private int sample,last=-1,lastScale=-1,live,guiLive;
    private boolean playing,slow;
    private final boolean nativePrimitives;
    private final String initialEffect;
    private String chromeNotice="";
    private long noticeUntil,lastClock;
    PonderDemoSession(Player p,JavaPlugin plugin,PonderDemoData data,double fixtureFov,int initial,boolean paused){
        String effect=System.getProperty("cim.ponder.postEffect","");
        if(!effect.isEmpty()&&!java.util.Set.of("c-imagine:ponder_menu","c-imagine:ponder_menu_depth_probe").contains(effect))
            throw new IllegalArgumentException("unrecognized private Ponder post effect");
        this.data=data;this.plugin=plugin;this.renderer=new PonderDisplayRenderer(p,plugin,fixtureFov);
        sample=Math.max(0,Math.min(initial,data.timeline().size()-1));
        JsonObject profile=data.timeline().seek(sample).metadata();
        boolean nativeScreen=profile.has("nativeScreenPostfx")&&profile.get("nativeScreenPostfx").getAsBoolean();
        pointer=new ScreenPointer(nativeScreen?profile.get("guiWidth").getAsInt()/2-2:210,
                nativeScreen?profile.get("guiHeight").getAsInt()/2-2:118,p.getYaw(),p.getPitch());
        presentation=new ModalPresentation(p,plugin.getLogger(),true);
        playing=!paused;
        nativePrimitives=Boolean.getBoolean("cim.ponder.nativePrimitives");
        if(nativePrimitives)effect=data.timeline().seek(sample).metadata().get("nativePrimitiveEffect").getAsString();
        // Start on the first tracked-camera draw, not on the original moving view.
        initialEffect=effect;
    }
    void draw(Player p,HudFrame hud,long clock){
        lastClock=clock;pointer.look(p.getYaw(),p.getPitch());presentation.refresh(clock);
        var frame=data.timeline().seek(sample);
        JsonObject meta=frame.metadata();
        boolean nativeScreen=meta.has("nativeScreenPostfx")&&meta.get("nativeScreenPostfx").getAsBoolean();
        int scale=nativeScreen?NativeViewport.scale(p.getUniqueId()):0;
        if(sample!=last||scale!=lastScale){
            if(last<0&&!nativePrimitives&&!initialEffect.isEmpty()&&!presentation.activatePostEffect(initialEffect))
                throw new IllegalStateException("private Ponder post effect could not be added");
            if(sample!=last){live=renderer.apply(data.planner().plan(frame));last=sample;
                if(Boolean.getBoolean("cim.ponder.nativeGuiOverlay"))guiLive=renderer.applyGui(meta);}
            lastScale=scale;
            String base=nativePrimitives?meta.get("nativePrimitiveEffect").getAsString():"";
            if(nativePrimitives&&!presentation.activatePostEffect(nativeScreen?NativeViewport.effect(base,scale):base))
                throw new IllegalStateException("native primitive frame effect rejected");
            if(sample%20==0||sample==data.timeline().size()-1||!playing)
                plugin.getLogger().info("[cim-ponder] proof native sample="+sample+" storyTick="+frame.tick()+" displayEntities="+live+" guiDisplays="+guiLive);
        }
        boolean nativeChrome=data.chrome()!=null&&meta.has("nativeChrome");
        boolean nativeGlyphs=nativePrimitives&&meta.has("nativeTextMeshes")&&meta.get("nativeTextMeshes").getAsBoolean();
        if(nativeChrome){
            // Source title relative to the native menu GUI centre. The
            // optional GUI draw lane replays original item model geometry;
            // exact source panel backgrounds remain separate proof gaps.
            if(!nativeGlyphs){
                hud.freeShadowed(-155,-95,"Pondering about...");
                wrapped(hud,-155,-81,meta.get("title").getAsString(),150);
            }
            data.chrome().draw(hud,meta,nativePrimitives,nativeGlyphs);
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
        if(!nativeGlyphs)for(var element:frame.elements().values()){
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
        if(meta.has("nativeScreenPostfx")&&meta.get("nativeScreenPostfx").getAsBoolean())
            hud.normalizedCursor(pointer.rawX(),pointer.rawY(),meta.get("guiWidth").getAsInt(),meta.get("guiHeight").getAsInt());
        else hud.free(pointer.x(),pointer.y(),String.valueOf(HudPack.CURSOR),HudPack.CURSOR_ADVANCE);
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
        finally{presentation.close();}
        plugin.getLogger().info("[cim-ponder] proof scene displays released");
    }
}
