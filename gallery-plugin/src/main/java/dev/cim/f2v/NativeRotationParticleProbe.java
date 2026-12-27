package dev.cim.f2v;

import com.google.gson.JsonObject;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

/** Explicit fixture-only consumer. No guessed production world mapping.
 * Actual goggles gate is represented by an explicit equipped test marker.
 */
final class NativeRotationParticleProbe {
    static final String FLAG="cim.f2v.rotationParticleProbe";
    static final NamespacedKey GOGGLES=NamespacedKey.fromString("c-imagine:rotation_goggles_marker");
    static final NamespacedKey MODEL=NamespacedKey.fromString("c-imagine:rotation_indicator");
    private record Active(NativeRotationParticle state,ItemDisplay display){}
    private final GalleryPlugin plugin;
    private final List<Active> active=new ArrayList<>();
    private int clock;
    NativeRotationParticleProbe(GalleryPlugin p){plugin=p;}
    void accept(String[] f,JsonObject n){
        if(!Boolean.getBoolean(FLAG)||!"create:rotation_indicator".equals(n.get("type").getAsString()))return;
        if(!"*".equals(f[1])||!"false".equals(f[2])||Double.parseDouble(f[7])!=0||Double.parseDouble(f[8])!=0||
           Double.parseDouble(f[9])!=0||Double.parseDouble(f[10])!=1)
            throw new IllegalArgumentException("unsupported native particle packet distribution");
        int count=Integer.parseInt(f[6]);
        if(count<1||count>100)throw new IllegalArgumentException("unsupported probe particle count");
        var world=plugin.getServer().getWorlds().getFirst();
        double x=Double.parseDouble(f[3]),y=Double.parseDouble(f[4]),z=Double.parseDouble(f[5]);
        if(x!=31.5||y!=-56.5||z!=9.5)throw new IllegalArgumentException("wrong particle fixture");
        var viewer=Bukkit.getPlayerExact("cimviewer");
        var helmet=viewer==null?null:viewer.getInventory().getHelmet();
        var meta=helmet==null?null:helmet.getItemMeta();
        boolean eligible=viewer!=null&&viewer.getWorld().equals(world)&&meta!=null&&GOGGLES.equals(meta.getItemModel());
        plugin.getLogger().info("native-rotation-visual event count="+count+" eligible="+eligible+" clock="+clock);
        if(!eligible)return;
        int life=n.get("life_span").getAsInt();float speed=n.get("speed").getAsFloat();
        float from=n.get("radius1").getAsFloat(),to=n.get("radius2").getAsFloat();
        int rgb=n.get("color").getAsInt();String axis=n.get("axis").getAsString();
        if(life!=10)throw new IllegalArgumentException("outside supported alpha pack range");
        for(int i=0;i<count;i++){
            // Same distribution as source factory; independent random draws.
            var rng=ThreadLocalRandom.current();
            float size=.1f*(rng.nextFloat()*.5f+.5f)*2*.75f;
            var state=new NativeRotationParticle(x,y,z,speed,from,to,rgb,life+rng.nextInt(32),size,axis);
            var pose=state.start(clock);
            ItemDisplay display=world.spawn(new Location(world,pose.x(),pose.y(),pose.z()),ItemDisplay.class,e->{
                e.setVisibleByDefault(false);e.setBillboard(Display.Billboard.CENTER);e.setBrightness(new Display.Brightness(15,15));
                e.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);e.setTeleportDuration(1);
                e.setTransformation(new Transformation(new Vector3f(),new Quaternionf(),new Vector3f(2*size),new Quaternionf()));
                e.addScoreboardTag("cimgal");
                stack(e,pose);
            });
            viewer.showEntity(plugin,display);
            active.add(new Active(state,display));
        }
        plugin.getLogger().info("native-rotation-visual spawned="+count+" active="+active.size());
    }
    private static void stack(ItemDisplay display,NativeRotationParticle.Pose p){
        ItemStack item=new ItemStack(Material.PAPER);
        item.editMeta(meta->{
            meta.setItemModel(MODEL);
            var cmd=meta.getCustomModelDataComponent();
            int alpha=Math.round(255*p.alpha());
            if(alpha<110||alpha>255)throw new IllegalArgumentException("particle alpha outside overlay");
            cmd.setFloats(List.of((float)(p.sprite()*256+alpha)));
            cmd.setColors(List.of(Color.fromRGB(Math.round(p.r()*255),Math.round(p.g()*255),Math.round(p.b()*255))));
            meta.setCustomModelDataComponent(cmd);
        });
        display.setItemStack(item);
    }
    void tick(){
        if(!Boolean.getBoolean(FLAG))return;
        clock++;
        int expired=0;
        for(var it=active.iterator();it.hasNext();){
            var a=it.next();var p=a.state.step(clock);
            if(p==null||!a.display.isValid()){
                a.display.remove();it.remove();expired++;continue;
            }
            a.display.teleport(new Location(a.display.getWorld(),p.x(),p.y(),p.z()));
            stack(a.display,p);
        }
        if(expired>0)plugin.getLogger().info("native-rotation-visual expired="+expired+" active="+active.size());
    }
    void stop(){for(var a:active)a.display.remove();active.clear();}
}
