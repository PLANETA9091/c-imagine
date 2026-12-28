package dev.cim.hud;

import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipFile;

/** Explicit source-observed state gate. An unobserved, occupied, carried,
 * differently-laid-out or widget-hovered state must use the existing native
 * provider presentation, never a falsely replayed static scene. */
final class NativeSurfaceLibrary {
    private record Slot(int index,int x,int y,boolean active){}
    private record Stack(int index,String id,int count,com.google.gson.JsonObject components){}
    private record State(int hovered,List<Stack> stacks,Stack carried,Integer mouseX,Integer mouseY,String effect){}
    record WidgetIdentity(int ordinal,String widgetClass,Bounds bounds){}
    record Bounds(int x,int y,int w,int h){
        boolean contains(double a,double b){return a>=x&&a<x+w&&b>=y&&b<y+h;}
    }
    private record Surface(String menu,String screen,int width,int height,int originX,int originY,
                           List<Slot> slots,List<Bounds> widgets,List<WidgetIdentity> identities,List<State> states,String menuClass,List<DeclarativeMenuLayout.RawSlot> rawSlots){}
    private final Map<String,Surface> byMenu;
    private NativeSurfaceLibrary(Map<String,Surface> byMenu){this.byMenu=Map.copyOf(byMenu);}
    static NativeSurfaceLibrary load(Path pack)throws IOException{
        try(var zip=new ZipFile(pack.toFile())){
            var entry=zip.getEntry("assets/cimhud/native-surfaces.json");if(entry==null)return new NativeSurfaceLibrary(Map.of());
            JsonArray rows;
            try(var in=new InputStreamReader(zip.getInputStream(entry),StandardCharsets.UTF_8)){rows=JsonParser.parseReader(in).getAsJsonArray();}
            var profiles=new HashMap<String,Surface>();
            for(var item:rows){
                var r=item.getAsJsonObject();String menu=r.get("menu").getAsString(),screen=r.get("screen").getAsString();var gui=r.getAsJsonArray("gui");var origin=r.getAsJsonArray("origin");
                List<Slot> slots=new ArrayList<>();var ids=new java.util.HashSet<Integer>();
                for(var s:r.getAsJsonArray("slots")){var a=s.getAsJsonArray();int idx=a.get(0).getAsInt();
                    if(!ids.add(idx))throw new IOException("duplicate native surface slot");slots.add(new Slot(idx,a.get(1).getAsInt(),a.get(2).getAsInt(),a.get(3).getAsBoolean()));}
                List<Bounds> widgets=new ArrayList<>();for(var w:r.getAsJsonArray("widgets")){var a=w.getAsJsonArray();widgets.add(new Bounds(a.get(0).getAsInt(),a.get(1).getAsInt(),a.get(2).getAsInt(),a.get(3).getAsInt()));}
                List<WidgetIdentity> identities=new ArrayList<>();
                if(r.has("widgetIdentities"))for(var entry0:r.getAsJsonArray("widgetIdentities")){
                    var a=entry0.getAsJsonObject();var b=a.getAsJsonArray("bounds");var bounds=new Bounds(b.get(0).getAsInt(),b.get(1).getAsInt(),b.get(2).getAsInt(),b.get(3).getAsInt());
                    if(!widgets.contains(bounds))throw new IOException("widget identity not in observed bounds");
                    identities.add(new WidgetIdentity(a.get("ordinal").getAsInt(),a.get("class").getAsString(),bounds));
                }
                List<State> states=new ArrayList<>();
                for(var x:r.getAsJsonArray("states")){var a=x.getAsJsonObject();String effect=a.get("effect").getAsString();
                    if(!effect.matches("c-imagine:surface/[0-9a-f]{16}/frame_[0-9]{4}")||zip.getEntry("assets/c-imagine/post_effect/"+effect.split(":",2)[1]+".json")==null)
                        throw new IOException("invalid or missing native surface effect");
                    List<Stack> stacks=new ArrayList<>();var seen=new java.util.HashSet<Integer>();
                    for(var st:a.getAsJsonArray("slots")){var v=st.getAsJsonArray();int i=v.get(0).getAsInt();if(!ids.contains(i)||!seen.add(i))throw new IOException("invalid native surface state slot");int count=v.get(2).getAsInt();
                        if(count>0&&v.size()<4)throw new IOException("occupied source state missing native components");
                        stacks.add(new Stack(i,v.get(1).getAsString(),count,v.size()>3?v.get(3).getAsJsonObject():new com.google.gson.JsonObject()));}
                    if(!seen.equals(ids))throw new IOException("incomplete source slot state");
                    int hover=a.get("hoveredSlot").getAsInt();if(hover!=-1&&!ids.contains(hover))throw new IOException("invalid hovered slot");
                    var cr=a.getAsJsonArray("carried");Stack carried=cr==null?new Stack(-1,"minecraft:air",0,new com.google.gson.JsonObject()):new Stack(-1,cr.get(0).getAsString(),cr.get(1).getAsInt(),cr.get(2).getAsJsonObject());
                    var mouse=a.get("mouse");Integer mouseX=null,mouseY=null;if(mouse!=null&&!mouse.isJsonNull()){mouseX=mouse.getAsJsonArray().get(0).getAsInt();mouseY=mouse.getAsJsonArray().get(1).getAsInt();}
                    if(carried.count>0&&mouseX==null)throw new IOException("carried source state missing exact pointer");
                    states.add(new State(hover,List.copyOf(stacks),carried,mouseX,mouseY,effect));
                }
                int width=gui.get(0).getAsInt(),height=gui.get(1).getAsInt();if(width<1||height<1||states.isEmpty())throw new IOException("invalid native surface dimensions or states");
                String menuClass=null;List<DeclarativeMenuLayout.RawSlot> rawSlots=new ArrayList<>();
                if(r.has("nativeIdentity")){
                    var identity=r.getAsJsonObject("nativeIdentity");menuClass=DeclarativeMenuLayout.sourceClass(identity.get("menuClass").getAsString());var rawIds=new java.util.HashSet<Integer>();
                    for(var raw:identity.getAsJsonArray("slots")){
                        var a=raw.getAsJsonArray();int index=a.get(0).getAsInt(),container=a.get(1).getAsInt();String owner=a.get(2).getAsString();
                        if(container<0||!rawIds.add(index)||!ids.contains(index)||(!owner.equals("player")&&!owner.equals("menu")))throw new IOException("invalid source native raw slot");
                        rawSlots.add(new DeclarativeMenuLayout.RawSlot(index,container,owner,DeclarativeMenuLayout.sourceClass(a.get(3).getAsString())));
                    }
                    if(!rawIds.equals(ids)||menuClass.isBlank())throw new IOException("incomplete source native identity");
                }
                var surface=new Surface(menu,screen,width,height,origin.get(0).getAsInt(),origin.get(1).getAsInt(),List.copyOf(slots),List.copyOf(widgets),List.copyOf(identities),List.copyOf(states),menuClass,List.copyOf(rawSlots));
                if(profiles.put(menu,surface)!=null)throw new IOException("duplicate native surface profile");
            }
            return new NativeSurfaceLibrary(profiles);
        }
    }
    private Surface verified(DeclarativeMenuLayout.Resolved layout,NativeContainerOpenEvent.View view){
        Surface s=byMenu.get(view.schema().type());
        if(s==null)return null;
        if(s.menuClass!=null){
            if(!s.menuClass.equals(DeclarativeMenuLayout.sourceClass(view.schema().menuClass()))||
               !s.rawSlots.equals(view.schema().rawSlots())||s.slots.size()!=view.slots().size())return null;
            if(layout==null)return s; // original source screen and raw native identity, no semantic family required
        }
        if(layout==null||!s.screen.replace('.','/').equals(layout.screenClass().replace('.','/'))||s.slots.size()!=layout.slots().size())return null;
        for(var slot:s.slots){
            if(!slot.active)return null; // no hidden custom slot semantics yet
            var target=layout.slots().stream().filter(x->x.menuIndex()==slot.index).findFirst().orElse(null);
            if(target==null||target.x()!=slot.x||target.y()!=slot.y)return null;
        }
        return s;
    }
    boolean supports(DeclarativeMenuLayout.Resolved layout,NativeContainerOpenEvent.View view){return verified(layout,view)!=null;}
    private static double x(Surface s,ScreenPointer p){return p.rawX()+s.width/2.0;}
    private static double y(Surface s,ScreenPointer p){return p.rawY()+s.height/2.0;}
    private static int hovered(Surface s,ScreenPointer p){
        double x=x(s,p)-s.originX,y=y(s,p)-s.originY;
        for(var slot:s.slots)if(slot.active&&x>=slot.x-1&&x<slot.x+17&&y>=slot.y-1&&y<slot.y+17)return slot.index;
        return -1;
    }
    String screenClass(DeclarativeMenuLayout.Resolved layout,NativeContainerOpenEvent.View view){var s=verified(layout,view);return s==null?null:s.screen;}
    WidgetIdentity widgetAt(DeclarativeMenuLayout.Resolved layout,NativeContainerOpenEvent.View view,ScreenPointer p){
        var s=verified(layout,view);if(s==null)return null;double px=x(s,p),py=y(s,p);
        var candidates=s.identities.stream().filter(w->w.bounds.contains(px,py)).toList();return candidates.size()==1?candidates.getFirst():null;
    }
    Integer hitSlot(DeclarativeMenuLayout.Resolved layout,NativeContainerOpenEvent.View view,ScreenPointer pointer){
        Surface s=verified(layout,view);if(s==null)return null;double px=x(s,pointer),py=y(s,pointer);if(s.widgets.stream().anyMatch(w->w.contains(px,py)))return null;int hovered=hovered(s,pointer);return hovered<0?null:hovered;
    }
    String effect(DeclarativeMenuLayout.Resolved layout,NativeContainerOpenEvent.View view,ScreenPointer p){
        Surface s=verified(layout,view);if(s==null)return null;
        if(view.slots().size()!=s.slots.size())return null;
        double px=x(s,p),py=y(s,p);if(s.widgets.stream().anyMatch(w->w.contains(px,py)))return null;
        int hover=hovered(s,p);
        for(var state:s.states){
            if(state.hovered!=hover||!stackMatches(state.carried,view.carried()))continue;
            if(state.mouseX!=null&&((int)Math.floor(px)!=state.mouseX||(int)Math.floor(py)!=state.mouseY))continue;
            boolean matches=true;
            for(var observed:state.stacks){
                var actual=view.slots().get(observed.index);
                if(!stackMatches(observed,actual)){matches=false;break;}
            }
            if(matches)return state.effect;
        }
        return null;
    }
    private static boolean stackMatches(Stack observed,NativeContainerOpenEvent.Stack actual){
        if(observed.count==0)return actual==null||actual.empty();
        return actual!=null&&observed.count==actual.count()&&observed.id.equals(actual.id())&&observed.components.equals(actual.components());
    }

}
