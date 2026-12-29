package dev.cim.f2v;

import java.util.*;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Source selection geometry, distinct from physical collision. Private
 * world-space line rendering; not a claim of exact source screen-space AA. */
final class NativeSelectionOutline {
    record Edge(double x1,double y1,double z1,double x2,double y2,double z2){}
    record Shape(List<BoundingBox> boxes,List<Edge> edges){}
    record Key(UUID world,int x,int y,int z){}
    private record Visible(Key key,Location anchor,List<ItemDisplay> lines,float width,List<Edge> edges){}
    private static NativeOutlinePackets packets;
    private record Selected(Key key,Shape shape,double distance2){}
    private static NativeVanillaOutline vanilla;
    private static boolean unified;
    private static final Map<Key,Shape> SHAPES=new HashMap<>();
    private static final Map<UUID,Visible> VISIBLE=new HashMap<>();
    private static JavaPlugin plugin;
    private static final java.util.regex.Pattern PDC=java.util.regex.Pattern.compile("sel_(-?\\d+)_(-?\\d+)_(-?\\d+)");
    private static NamespacedKey pdc(Block b){return new NamespacedKey("cim","sel_"+b.getX()+"_"+b.getY()+"_"+b.getZ());}
    private static Key key(Block b){return new Key(b.getWorld().getUID(),b.getX(),b.getY(),b.getZ());}
    static void start(JavaPlugin owner){
        plugin=owner;
        try{packets=new NativeOutlinePackets();}catch(ReflectiveOperationException e){plugin.getLogger().warning("[cim-selection] atomic outline transport unavailable: "+e);return;}
        if(Boolean.getBoolean("cim.f2v.unifiedOutlines")){
            try(var z=new java.util.zip.ZipFile(java.nio.file.Path.of(System.getProperty("user.dir"),"c-imagine","f2v","pack.zip").toFile())){
                if(z.getEntry("assets/cimhud/unified-outlines.json")==null)throw new IllegalStateException("pack lacks normal-outline replacement marker");
                vanilla=new NativeVanillaOutline();unified=true;plugin.getLogger().info("[cim-selection] unified native source and vanilla outline enabled");
            }catch(Exception e){plugin.getLogger().warning("[cim-selection] unified outlines refused: "+e);}
        }
        Bukkit.getScheduler().runTaskTimer(owner,NativeSelectionOutline::tick,1,1);
    }
    static void stop(){for(UUID id:List.copyOf(VISIBLE.keySet()))clear(id);SHAPES.clear();}
    static void remove(Block at){
        Key k=key(at);SHAPES.remove(k);at.getChunk().getPersistentDataContainer().remove(pdc(at));
        for(UUID id:List.copyOf(VISIBLE.keySet()))if(VISIBLE.get(id).key().equals(k))clear(id);
    }
    static List<BoundingBox> boxes(Block at){Shape s=SHAPES.get(key(at));return s==null?List.of():s.boxes();}
    static void put(Block at,List<BoundingBox> boxes,List<Edge> edges){
        if(boxes.isEmpty()||edges.isEmpty()||boxes.size()>256||edges.size()>256)return;
        Shape s=new Shape(List.copyOf(boxes),List.copyOf(edges));Key k=key(at);
        if(s.equals(SHAPES.get(k)))return;
        SHAPES.put(k,s);
        for(UUID id:List.copyOf(VISIBLE.keySet()))if(VISIBLE.get(id).key().equals(k))clear(id);
        StringBuilder text=new StringBuilder();
        for(BoundingBox b:boxes)text.append("b,").append(b.getMinX()).append(',').append(b.getMinY()).append(',').append(b.getMinZ()).append(',').append(b.getMaxX()).append(',').append(b.getMaxY()).append(',').append(b.getMaxZ()).append(';');
        for(Edge e:edges)text.append("e,").append(e.x1()).append(',').append(e.y1()).append(',').append(e.z1()).append(',').append(e.x2()).append(',').append(e.y2()).append(',').append(e.z2()).append(';');
        at.getChunk().getPersistentDataContainer().set(pdc(at),PersistentDataType.STRING,text.toString());
    }
    static void adopt(Chunk c){
        var p=c.getPersistentDataContainer();
        for(var k:p.getKeys()){
            if(!k.getNamespace().equals("cim"))continue;
            var m=PDC.matcher(k.getKey());if(!m.matches())continue;
            Block b=c.getWorld().getBlockAt(Integer.parseInt(m.group(1)),Integer.parseInt(m.group(2)),Integer.parseInt(m.group(3)));
            if(!DisplayCarriers.isDisplayCarrier(b.getType())){p.remove(k);continue;}
            List<BoundingBox> boxes=new ArrayList<>();List<Edge> edges=new ArrayList<>();
            String data=p.get(k,PersistentDataType.STRING);if(data==null)continue;
            try{
                for(String r:data.split(";")){
                    String[] v=r.split(",");if(v.length!=7)continue;
                    double[] a=Arrays.stream(v).skip(1).mapToDouble(Double::parseDouble).toArray();
                    if(v[0].equals("b"))boxes.add(new BoundingBox(a[0],a[1],a[2],a[3],a[4],a[5]));
                    else if(v[0].equals("e"))edges.add(new Edge(a[0],a[1],a[2],a[3],a[4],a[5]));
                }
                if(!boxes.isEmpty()&&!edges.isEmpty())SHAPES.put(key(b),new Shape(List.copyOf(boxes),List.copyOf(edges)));
            }catch(RuntimeException malformed){plugin.getLogger().warning("Invalid persisted native outline "+k);}
        }
    }
    static void unload(Chunk c){
        SHAPES.keySet().removeIf(k->k.world().equals(c.getWorld().getUID())&&(k.x()>>4)==c.getX()&&(k.z()>>4)==c.getZ());
    }
    /** The nearest source shape selected this tick, not its collision holder. */
    static Block selected(Player p){
        Visible v=VISIBLE.get(p.getUniqueId());Key k=v==null?null:v.key();
        if(k==null||!k.world().equals(p.getWorld().getUID())||!p.getWorld().isChunkLoaded(k.x()>>4,k.z()>>4))return null;
        return p.getWorld().getBlockAt(k.x(),k.y(),k.z());
    }
    /** Recompute the nearest exact native source target at action time. A
     * previous tick's visible outline is never proof of a user's current ray. */
    static Block currentSourceSelection(Player p){
        Selected hit=select(p);if(hit==null||hit.shape().boxes().isEmpty())return null;
        Key k=hit.key();if(!SHAPES.containsKey(k)||!k.world().equals(p.getWorld().getUID())||
                !p.getWorld().isChunkLoaded(k.x()>>4,k.z()>>4))return null;
        return p.getWorld().getBlockAt(k.x(),k.y(),k.z());
    }
    private static void clear(UUID id){
        Visible old=VISIBLE.remove(id);Player p=Bukkit.getPlayer(id);
        if(old==null||p==null||packets==null)return;
        try{var out=new ArrayList<Object>();packets.remove(out,old.lines());packets.send(p,out);}
        catch(ReflectiveOperationException|RuntimeException e){plugin.getLogger().warning("[cim-selection] outline clear failed: "+e);}
    }
    private static Selected select(Player p){
        Location eye=p.getEyeLocation();Vector a=eye.toVector(),dir=eye.getDirection();
        double maximum=p.getGameMode()==GameMode.CREATIVE?5.0:4.5;
        var obstruction=p.getWorld().rayTraceBlocks(eye,dir,maximum,FluidCollisionMode.NEVER,true);
        double best=obstruction==null?maximum*maximum:obstruction.getHitPosition().distanceSquared(a)+1e-6;
        Key result=null;Set<Key> visited=new HashSet<>();
        UUID w=p.getWorld().getUID();
        for(double d=0;d<=maximum;d+=.5){
            Vector point=a.clone().add(dir.clone().multiply(d));
            int x=point.getBlockX(),y=point.getBlockY(),z=point.getBlockZ();
            for(int i=-1;i<=1;i++)for(int j=-1;j<=1;j++)for(int k=-1;k<=1;k++){
                Key key=new Key(w,x+i,y+j,z+k);
                if(!visited.add(key))continue;Shape shape=SHAPES.get(key);if(shape==null)continue;
                for(BoundingBox box:shape.boxes()){
                    var hit=box.clone().shift(key.x(),key.y(),key.z()).rayTrace(a,dir,maximum);
                    if(hit==null)continue;double dist=hit.getHitPosition().distanceSquared(a);
                    if(dist<best){best=dist;result=key;}
                }
            }
        }
        Selected source=result==null?null:new Selected(result,SHAPES.get(result),best);
        if(!unified)return source;
        try{
            var hit=vanilla.select(p,maximum,b->!SHAPES.containsKey(key(b)));
            if(hit==null||source!=null&&source.distance2()<=hit.distance2())return source;
            if(hit.edges().isEmpty()||hit.edges().size()>256)return null;
            return new Selected(key(hit.block()),new Shape(List.of(),hit.edges()),hit.distance2());
        }catch(Exception e){plugin.getLogger().warning("[cim-selection] native outline query failed: "+e);return source;}
    }
    private static ItemStack lineItem(){
        ItemStack item=new ItemStack(Material.PAPER);
        item.editMeta(m->m.setItemModel(NamespacedKey.fromString("cim-native-placed:selection_line")));
        return item;
    }
    private static float thickness(Player p,Key k){
        double dist=p.getEyeLocation().toVector().distance(new Vector(k.x()+.5,k.y()+.5,k.z()+.5));
        return (float)(Math.round(Math.max(.0015,Math.min(.012,dist*.0022))*2000)/2000.0);
    }
    private static Transformation transform(Edge e,float t,Key k,Location anchor){
        return new Transformation(new Vector3f(
            (float)(k.x()+(e.x1()+e.x2())/2-anchor.getX()),
            (float)(k.y()+(e.y1()+e.y2())/2-anchor.getY()),
            (float)(k.z()+(e.z1()+e.z2())/2-anchor.getZ())),new Quaternionf(),
            new Vector3f((float)Math.max(t,Math.abs(e.x2()-e.x1())+t),(float)Math.max(t,Math.abs(e.y2()-e.y1())+t),(float)Math.max(t,Math.abs(e.z2()-e.z1())+t)),new Quaternionf());
    }
    private static void tick(){
        for(UUID id:List.copyOf(VISIBLE.keySet()))if(Bukkit.getPlayer(id)==null)clear(id);
        for(Player p:Bukkit.getOnlinePlayers()){
            if(p.isInsideVehicle()||p.getGameMode()==GameMode.SPECTATOR){clear(p.getUniqueId());continue;}
            var choice=select(p);Visible old=VISIBLE.get(p.getUniqueId());
            if(choice==null){clear(p.getUniqueId());continue;}
            Key selected=choice.key();Shape s=choice.shape();float t=thickness(p,selected);
            if(old!=null&&old.key().equals(selected)&&old.edges().equals(s.edges())&&old.width()==t)continue;
            var center=new Location(p.getWorld(),selected.x()+.5,selected.y()+.5,selected.z()+.5);
            // Maintain an anchor within eight blocks. No position packet for
            // nearby target transitions; even width/position changes are a
            // single metadata record, then one batch for the whole outline.
            boolean reuse=old!=null&&old.anchor().getWorld().equals(p.getWorld())&&old.anchor().distanceSquared(center)<=64;
            Location anchor=reuse?old.anchor():center;
            var prior=reuse?old.lines():List.<ItemDisplay>of();
            var out=new ArrayList<Object>();var lines=new ArrayList<ItemDisplay>();
            try{
                if(old!=null&&!reuse)packets.remove(out,old.lines());
                int i=0;
                for(Edge e:s.edges()){
                    ItemDisplay line;
                    if(i<prior.size()){
                        line=prior.get(i);line.setTransformation(transform(e,t,selected,anchor));packets.change(out,line);
                    }else{
                        // createEntity allocates a native id without tracking or
                        // adding a physical entity to the server world.
                        line=p.getWorld().createEntity(anchor,ItemDisplay.class);
                        line.setPersistent(false);line.setBrightness(new ItemDisplay.Brightness(15,15));
                        line.setTeleportDuration(0);line.setInterpolationDuration(0);line.setInterpolationDelay(0);
                        line.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);line.setItemStack(lineItem());
                        line.setTransformation(transform(e,t,selected,anchor));
                        packets.spawn(out,line,anchor);
                    }
                    lines.add(line);i++;
                }
                if(i<prior.size())packets.remove(out,prior.subList(i,prior.size()));
                packets.send(p,out);
                VISIBLE.put(p.getUniqueId(),new Visible(selected,anchor,List.copyOf(lines),t,s.edges()));
                if(Boolean.getBoolean("cim.f2v.outlineAudit"))plugin.getLogger().info("[cim-selection] atomic selected="+selected.x()+","+selected.y()+","+selected.z()+" edges="+lines.size()+" reused="+Math.min(prior.size(),lines.size())+" packets="+out.size());
            }catch(ReflectiveOperationException|RuntimeException e){
                clear(p.getUniqueId());
                plugin.getLogger().warning("[cim-selection] atomic outline transition failed: "+e);
            }
        }
    }
}
