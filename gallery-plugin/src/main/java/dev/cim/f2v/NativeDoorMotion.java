package dev.cim.f2v;

import com.google.gson.JsonParser;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Transformation;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.nio.file.*;
import java.util.*;
import java.util.zip.ZipFile;

/** Playback of source-certified native renderer assemblies. Native progress
 * comes from the actual original adopted block entity, not an animation timer. */
final class NativeDoorMotion {
    private static final String MANIFEST="assets/c-imagine/native_door/poses.json";
    private record Part(String item,float scale,float[] matrix){}
    private record Frame(float progress,List<Part> parts){}
    private record Key(String id,String facing,String hinge){}
    private final Map<Key,List<Frame>> catalog=new HashMap<>();
    private final Map<Block,Active> live=new HashMap<>();
    private final Set<Block> pendingOpen=new LinkedHashSet<>();
    private long clock;
    private final Plugin plugin;
    private final LiveLane lane;
    private static final class Active {
        final Block lower; final String id; final Key key; final List<ItemDisplay> parts=new ArrayList<>();
        final UUID lowerId,upperId; UUID actor;
        boolean settled; int steps; float progress=Float.NaN;
        Active(Block b,String id,Key key,UUID actor){lower=b;this.id=id;this.key=key;this.actor=actor;lowerId=DisplayCarriers.miningIdentity(b);upperId=DisplayCarriers.miningIdentity(b.getRelative(0,1,0));}
    }
    NativeDoorMotion(Plugin plugin,LiveLane lane){this.plugin=plugin;this.lane=lane;}
    void start(){
        Path pack=Path.of(System.getProperty("user.dir"),"c-imagine","f2v","pack.zip");
        try(ZipFile zip=new ZipFile(pack.toFile())){
            var entry=zip.getEntry(MANIFEST);if(entry==null)return;
            try(var in=zip.getInputStream(entry)){
                var root=JsonParser.parseString(new String(in.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
                if(root.get("version").getAsInt()!=1)throw new IllegalArgumentException("door pose schema");
                for(var row:root.getAsJsonObject("variants").entrySet()){
                    String[] k=row.getKey().split("\\|",-1);if(k.length!=3)throw new IllegalArgumentException("door variant");
                    List<Frame> frames=new ArrayList<>();int count=-1;
                    for(var raw:row.getValue().getAsJsonArray()){
                        var f=raw.getAsJsonObject();float progress=f.get("value").getAsFloat();List<Part> parts=new ArrayList<>();
                        for(var rp:f.getAsJsonArray("parts")){
                            var p=rp.getAsJsonObject();String item=p.get("itemModel").getAsString();float scale=p.get("scale").getAsFloat();
                            if(!item.matches("c-imagine:native_door/[0-9a-f]{64}")||!Float.isFinite(scale)||scale<1||scale>8||zip.getEntry("assets/c-imagine/items/"+item.substring(10)+".json")==null)
                                throw new IllegalArgumentException("door model asset absent");
                            var m=p.getAsJsonArray("matrix");if(m.size()!=16)throw new IllegalArgumentException("door transform");float[] matrix=new float[16];
                            for(int i=0;i<16;i++){matrix[i]=m.get(i).getAsFloat();if(!Float.isFinite(matrix[i]))throw new IllegalArgumentException("nonfinite door transform");}
                            parts.add(new Part(item,scale,matrix));
                        }
                        if(count!=-1&&count!=parts.size()||parts.isEmpty()||parts.size()>16||!Float.isFinite(progress)||progress<0||progress>1)throw new IllegalArgumentException("door pose part count");
                        count=parts.size();frames.add(new Frame(progress,List.copyOf(parts)));
                    }
                    if(frames.size()!=14)throw new IllegalArgumentException("uncertified door samples");
                    catalog.put(new Key(k[0],k[1],k[2]),List.copyOf(frames));
                }
            }
        }catch(Exception e){catalog.clear();plugin.getLogger().warning("[cim-door] pose pack unavailable: "+e);return;}
        if(!catalog.isEmpty()){
            plugin.getLogger().info("[cim-door] source-certified native runtime variants="+catalog.size());
            Bukkit.getScheduler().runTaskTimer(plugin,this::tick,1,1);
        }
    }
    private static String property(String state,String key){
        if(state==null)return "";int start=state.indexOf('[');if(start<0||!state.endsWith("]"))return "";
        for(String pair:state.substring(start+1,state.length()-1).split(","))if(pair.startsWith(key+"="))return pair.substring(key.length()+1);
        return "";
    }
    static boolean lower(String state){return property(state,"half").equals("lower");}
    static boolean open(String state){return property(state,"open").equals("true");}
    private static boolean visible(String state){return property(state,"visible").equals("true");}
    private static Key key(String id,String state){return new Key(id,property(state,"facing"),property(state,"hinge"));}
    void ensureBeforeUse(Block clicked,String id){
        if(id==null)return;String st=lane.stateAt(clicked);Block lower=lower(st)?clicked:clicked.getRelative(0,-1,0);
        String low=lane.stateAt(lower);if(!catalog.containsKey(key(id,low))||!id.equals(lane.carried(lower))||!id.equals(lane.carried(lower.getRelative(0,1,0))))return;
        var bridge=lane.live();if(bridge==null)return;
        bridge.ensureDoorTracked(lower,id);bridge.ensureDoorTracked(lower.getRelative(0,1,0),id);
    }
    void adopt(Chunk chunk){
        if(catalog.isEmpty())return;
        for(var slot:chunk.getPersistentDataContainer().getKeys()){
            if(!slot.getNamespace().equals("cim")||!slot.getKey().startsWith("disp_"))continue;
            String[] p=slot.getKey().split("_");if(p.length!=4)continue;
            try{
                Block at=chunk.getWorld().getBlockAt(Integer.parseInt(p[1]),Integer.parseInt(p[2]),Integer.parseInt(p[3]));
                String id=lane.carried(at),st=lane.stateAt(at);
                if(id!=null&&lower(st)&&open(st)&&catalog.containsKey(key(id,st))&&!live.containsKey(at))pendingOpen.add(at);
            }catch(NumberFormatException ignored){}
        }
    }
    void unload(Chunk chunk){
        pendingOpen.removeIf(b->b.getChunk().equals(chunk));
        for(var a:List.copyOf(live.values()))if(a.lower.getChunk().equals(chunk))remove(a,true);
    }
    void changed(Block lower,String id,String previous,String next,Player actor){
        if(!lower(next)||previous==null||open(previous)==open(next))return;
        Key key=key(id,next);if(!catalog.containsKey(key))return;
        pendingOpen.remove(lower);
        Active a=live.get(lower);
        if(a==null||!a.key.equals(key)){if(a!=null)remove(a,true);a=new Active(lower,id,key,actor.getUniqueId());}
        a.actor=actor.getUniqueId();a.settled=false;a.steps=0;
        if(!valid(a))return;
        var bridge=lane.live();var receipt=bridge==null?null:bridge.doorStep(lower,id,false);
        if(receipt==null){remove(a,true);return;}
        if((open(next)&&receipt.progress()>=1)||(!open(next)&&receipt.progress()<=0)){
            plugin.getLogger().warning("[cim-door] native chaser has no transition; retaining static carrier "+id);remove(a,true);return;
        }
        live.put(lower,a);apply(a,receipt,true);
    }
    private boolean valid(Active a){
        return a.lower.getWorld().isChunkLoaded(a.lower.getX()>>4,a.lower.getZ()>>4)&&a.lowerId!=null&&a.upperId!=null
                &&a.lowerId.equals(DisplayCarriers.miningIdentity(a.lower))&&a.upperId.equals(DisplayCarriers.miningIdentity(a.lower.getRelative(0,1,0)))
                &&a.id.equals(lane.carried(a.lower))&&a.id.equals(lane.carried(a.lower.getRelative(0,1,0)));
    }
    private Frame frame(Key key,float p){
        for(Frame f:catalog.getOrDefault(key,List.of()))if(Math.abs(f.progress-p)<.0001f)return f;
        return null;
    }
    private void tick(){
        clock++;
        if(!pendingOpen.isEmpty()&&LiveBridge.ready()){
            int budget=8;
            for(var lower:List.copyOf(pendingOpen)){
                if(budget--<=0)break;
                pendingOpen.remove(lower);
                if(!lower.getWorld().isChunkLoaded(lower.getX()>>4,lower.getZ()>>4))continue;
                String id=lane.carried(lower),st=lane.stateAt(lower);
                if(id==null||!open(st)||!catalog.containsKey(key(id,st))||live.containsKey(lower))continue;
                Active a=new Active(lower,id,key(id,st),null);if(!valid(a))continue;
                ensureBeforeUse(lower,id);
                var bridge=lane.live();var step=bridge==null?null:bridge.doorStep(lower,id,false);
                if(step!=null&&step.progress()>=1){live.put(lower,a);apply(a,step,true);}
            }
        }
        for(Active a:List.copyOf(live.values())){
            if(!valid(a)){remove(a,true);continue;}
            if(a.settled){
                if(!open(lane.stateAt(a.lower))){remove(a,true);continue;}
                DisplayCarriers.maskNativeAssembly(a.lower,a.id);DisplayCarriers.maskNativeAssembly(a.lower.getRelative(0,1,0),a.id);
                if(clock%10==0){int[] light=LiveLight.sample(a.lower);for(var part:a.parts)part.setBrightness(new Display.Brightness(light[0],light[1]));}
                continue;
            }
            if(++a.steps>18){plugin.getLogger().warning("[cim-door] native transition did not settle "+a.id);remove(a,true);continue;}
            var bridge=lane.live();var step=bridge==null?null:bridge.doorStep(a.lower,a.id,true);
            if(step==null){remove(a,true);continue;}
            apply(a,step,false);
        }
    }
    private void apply(Active a,LiveBridge.DoorStep step,boolean first){
        Frame pose=frame(a.key,step.progress());if(pose==null){remove(a,true);return;}
        String lowerState=null;
        for(var cell:step.cells()){
            Block at=a.lower.getWorld().getBlockAt(cell.x(),cell.y(),cell.z());
            if(!a.id.equals(cell.id())||!a.id.equals(lane.carried(at))){remove(a,true);return;}
            String old=lane.stateAt(at);
            if(!cell.state().equals(old)){
                boolean changed=!NativeSelectionOutline.boxes(at).equals(cell.selection());
                NativeSelectionOutline.put(at,cell.selection(),cell.edges());CarrierCollision.place(at,cell.collision(),changed);
                lane.live().keepPlacedState(at,cell.state());
            }
            if(at.equals(a.lower))lowerState=cell.state();
        }
        Player actor=a.actor==null?null:Bukkit.getPlayer(a.actor);if(actor!=null)NativeFeedback.emit(actor,step.feedback(),plugin.getLogger());
        if(lowerState==null){remove(a,true);return;}
        if(step.settled()&&!open(lowerState)&&visible(lowerState)){
            plugin.getLogger().info("[cim-door] native close settled "+a.id+" progress="+step.progress());remove(a,true);return;
        }
        while(a.parts.size()<pose.parts.size()){
            ItemDisplay d=a.lower.getWorld().spawn(a.lower.getLocation(),ItemDisplay.class,e->{e.setPersistent(false);e.addScoreboardTag("cim_native_door_motion");e.setBillboard(Display.Billboard.FIXED);e.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);e.setViewRange(2);});
            a.parts.add(d);
        }
        if(a.parts.size()!=pose.parts.size()||!DisplayCarriers.maskNativeAssembly(a.lower,a.id)||!DisplayCarriers.maskNativeAssembly(a.lower.getRelative(0,1,0),a.id)){remove(a,true);return;}
        int[] light=LiveLight.sample(a.lower);
        for(int i=0;i<pose.parts.size();i++){
            Part p=pose.parts.get(i);ItemDisplay display=a.parts.get(i);
            if(!display.isValid()){remove(a,true);return;}
            var item=DisplayCarriers.stack(a.id,p.item);if(!item.equals(display.getItemStack()))display.setItemStack(item);
            display.setBrightness(new Display.Brightness(light[0],light[1]));
            // Source vertices are in block space, model is normalized about
            // block centre. Restore original centre/scale, then fixed-item
            // yaw reversal, then native independent rigid leaf pose.
            Matrix4f m=new Matrix4f().set(p.matrix);
            Vector3f center=m.transformPosition(new Vector3f(.5f,.5f,.5f));
            Quaternionf rotation=m.getNormalizedRotation(new Quaternionf()).rotateY((float)Math.PI);
            display.setInterpolationDelay(0);display.setInterpolationDuration(first?0:1);
            display.setTransformation(new Transformation(center,rotation,new Vector3f(p.scale),new Quaternionf()));
        }
        a.progress=step.progress();a.settled=step.settled()&&open(lowerState)&&step.progress()>=1;
        plugin.getLogger().info("[cim-door] native pose "+a.id+" facing="+a.key.facing+" hinge="+a.key.hinge+" progress="+a.progress+" settled="+a.settled+" parts="+a.parts.size());
    }
    private void remove(Active a,boolean restore){
        live.remove(a.lower,a);for(var d:a.parts)d.remove();a.parts.clear();
        if(restore&&a.lower.getWorld().isChunkLoaded(a.lower.getX()>>4,a.lower.getZ()>>4))for(Block b:List.of(a.lower,a.lower.getRelative(0,1,0)))
            if(a.id.equals(lane.carried(b)))DisplayCarriers.updateState(b,a.id,lane.stateAt(b));
    }
    void stop(){pendingOpen.clear();for(Active a:List.copyOf(live.values()))remove(a,true);}
}
