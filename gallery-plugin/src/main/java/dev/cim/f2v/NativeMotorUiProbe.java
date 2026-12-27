package dev.cim.f2v;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.List;
import dev.cim.hud.ValueWidgetOpenEvent;
import dev.cim.hud.ValueBoardLayout;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.ArrayList;
import java.util.UUID;
import java.util.function.Function;

/**
 * Test-only actual view ray / native motor value box front end.
 * The hover uses a true source icon, native anchor and actual native value.
 * The historical stock-dialog proof was rejected. Open requests go through
 * the shared HUD/widget framework contract, never a vanilla dialog.
 * The actual Create behaviour still performs the setting and propagation.
 */
final class NativeMotorUiProbe implements Listener {
    static final String FLAG="cim.f2v.motorUiProbe";
    static final String MOTOR="31\t-57\t9";
    static final NamespacedKey ICON=NamespacedKey.fromString("c-imagine:native_motor_hover");
    static final String LABEL="Generated Speed in RPM";
    private final GalleryPlugin plugin;
    private final Function<String,String> request;
    private Interaction clickTarget;
    private ItemDisplay outline;
    private TextDisplay number,label;
    private UUID viewerId;
    private boolean registered;
    private Hit previous;
    private long clock,dialogUntil;
    private long lifecycle;
    record Hit(String face,double x,double y,double z,float scale,float font,int rpm){}
    NativeMotorUiProbe(GalleryPlugin p,Function<String,String> request){plugin=p;this.request=request;}
    static boolean enabled(){return Boolean.getBoolean(FLAG);}
    void start(){
        if(!enabled())return;
        if(!NativeKineticFixture.enabled())throw new IllegalStateException("motor UI requires complete native fixture");
        if(clickTarget!=null)throw new IllegalStateException("motor UI already active");
        lifecycle++;
        var world=plugin.getServer().getWorlds().getFirst();
        clickTarget=world.spawn(new Location(world,31.5,-57,9.5),Interaction.class,e->{
            e.setInteractionWidth(1f);e.setInteractionHeight(1f);e.setResponsive(true);e.addScoreboardTag("cimgal");
        });
        // One listener for plugin lifetime, inactive whenever clickTarget is null.
        // Repeated unregisterAll on the engine's proxy listener may invoke
        // unsupported equals() during shutdown, so leave unregistration to Paper.
        if(!registered){plugin.getServer().getPluginManager().registerEvents(this,plugin);registered=true;}
    }
    void stop(){
        lifecycle++;clearVisuals();dialogUntil=0;
        if(clickTarget!=null){clickTarget.remove();clickTarget=null;}

    }
    private Player viewer(){
        var v=Bukkit.getPlayerExact("cimviewer");
        return v!=null&&v.isOp()&&v.getGameMode()==GameMode.CREATIVE&&clickTarget!=null&&
                v.getWorld().equals(clickTarget.getWorld())&&v.getEyeLocation().distanceSquared(clickTarget.getLocation())<36?v:null;
    }
    private String ray(Player p,String op){
        Location a=p.getEyeLocation(),b=a.clone().add(a.getDirection().multiply(5d));
        return "motor-control\t"+MOTOR+"\t"+op+"\t"+a.getX()+"\t"+a.getY()+"\t"+a.getZ()+"\t"+b.getX()+"\t"+b.getY()+"\t"+b.getZ();
    }
    static Hit parse(String answer){
        if(answer.equals("motor-miss\n"))return null;
        String line=answer.split("\n",2)[0];
        String[] f=line.split("\t");
        if(f.length!=8||!f[0].equals("motor-hit"))throw new IllegalStateException("invalid native motor hit receipt: "+line);
        Hit h=new Hit(f[1],Double.parseDouble(f[2]),Double.parseDouble(f[3]),Double.parseDouble(f[4]),
                      Float.parseFloat(f[5]),Float.parseFloat(f[6]),Integer.parseInt(f[7]));
        if(!Double.isFinite(h.x)||!Double.isFinite(h.y)||!Double.isFinite(h.z)||!Float.isFinite(h.scale)||!Float.isFinite(h.font)||
           h.scale<=0||h.scale>2||h.font<=0||h.font>1||h.rpm < -256||h.rpm>256||
           !List.of("north","south","up","down","east","west").contains(h.face))throw new IllegalArgumentException("native anchor/value out of scope");
        return h;
    }
    static ValueBoardLayout.Board parseBoard(String answer) {
        String[] f=answer.stripTrailing().split("\\t",-1);
        if(f.length<9||!f[0].equals("value-board"))throw new IllegalArgumentException("Invalid board receipt");
        int n=Integer.parseInt(f[7]);
        if(n<1||f.length!=8+n||(!f[3].equals("true")&&!f[3].equals("false")))
            throw new IllegalArgumentException("Invalid native board fields");
        List<String> rows=new ArrayList<>(n);
        for(int i=0;i<n;i++)rows.add(decode(f[8+i]));
        return new ValueBoardLayout.Board(decode(f[6]),rows,Integer.parseInt(f[1]),Integer.parseInt(f[2]),
                Boolean.parseBoolean(f[3]),new ValueBoardLayout.Selection(Integer.parseInt(f[4]),Integer.parseInt(f[5])));
    }
    private static String decode(String encoded){
        return new String(Base64.getDecoder().decode(encoded),StandardCharsets.UTF_8);
    }
    void tick(){
        if(!enabled()||clickTarget==null)return;
        clock++;
        if(clock%3!=0)return;
        Player p=viewer();
        if(p==null||plugin.widgetOpen(p)){clearVisuals();return;}
        Hit h=parse(request.apply(ray(p,"ray")));
        if(h==null){if(previous!=null)plugin.getLogger().info("native-motor-ui miss (hover cleared)");clearVisuals();return;}
        if(!h.equals(previous)||!p.getUniqueId().equals(viewerId)){
            clearVisuals();show(p,h);
            plugin.getLogger().info("native-motor-ui hover face="+h.face+" anchor="+h.x+","+h.y+","+h.z+" scale="+h.scale+" font="+h.font+" rpm="+h.rpm);
        }
    }
    private static Location anchor(Player p,Hit h,double normalOffset,double yShift){
        Location loc=new Location(p.getWorld(),h.x,h.y+yShift,h.z);
        switch(h.face){
            case "north"->loc.subtract(0,0,normalOffset);
            case "south"->loc.add(0,0,normalOffset);
            case "east"->loc.add(normalOffset,0,0);
            case "west"->loc.subtract(normalOffset,0,0);
            case "up"->loc.add(0,normalOffset,0);
            case "down"->loc.subtract(0,normalOffset,0);
        }
        return loc;
    }
    private static Transformation uniform(float size){
        return new Transformation(new Vector3f(),new Quaternionf(),new Vector3f(size),new Quaternionf());
    }
    private void show(Player p,Hit h){
        var world=p.getWorld();
        ItemStack paper=new ItemStack(Material.PAPER);paper.editMeta(m->m.setItemModel(ICON));
        outline=world.spawn(anchor(p,h,.033,0),ItemDisplay.class,e->{
            e.setVisibleByDefault(false);e.setItemStack(paper);e.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            e.setBillboard(Display.Billboard.CENTER);e.setBrightness(new Display.Brightness(15,15));
            e.setTransformation(uniform(h.scale*2.01f));e.addScoreboardTag("cimgal");
        });
        float width=String.valueOf(h.rpm).length()*6f;
        float nativeScale=h.scale*h.font*3f*Math.min(1,9f/width);
        number=text(p,anchor(p,h,.05,-.075),Component.text(h.rpm,NamedTextColor.WHITE),nativeScale/.025f,false);
        // Source label is a HUD overlay; vanilla text display is a world-space
        // approximation and must remain visible over the selected housing.
        label=text(p,anchor(p,h,.10,-.57),Component.text(LABEL,NamedTextColor.GOLD)
                .append(Component.newline()).append(Component.text("Right-click for selector",NamedTextColor.WHITE)),1.18f*h.scale,true);
        p.showEntity(plugin,outline);p.showEntity(plugin,number);p.showEntity(plugin,label);viewerId=p.getUniqueId();previous=h;
    }
    private TextDisplay text(Player p,Location loc,Component text,float size,boolean overlay){
        return p.getWorld().spawn(loc,TextDisplay.class,e->{
            e.setVisibleByDefault(false);e.text(text);e.setBillboard(Display.Billboard.CENTER);
            e.setLineWidth(400);e.setAlignment(TextDisplay.TextAlignment.CENTER);e.setDefaultBackground(false);
            e.setBackgroundColor(Color.fromARGB(0));e.setTextOpacity((byte)-1);e.setShadowed(true);e.setSeeThrough(overlay);
            e.setBrightness(new Display.Brightness(15,15));e.setTransformation(uniform(size));e.addScoreboardTag("cimgal");
        });
    }
    private void clearVisuals(){
        if(outline!=null){outline.remove();outline=null;}if(number!=null){number.remove();number=null;}if(label!=null){label.remove();label=null;}
        previous=null;viewerId=null;
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=false)
    public void interact(PlayerInteractEntityEvent e){
        if(clickTarget==null||!e.getRightClicked().getUniqueId().equals(clickTarget.getUniqueId()))return;
        e.setCancelled(true);Player p=viewer();
        if(p==null||!p.getUniqueId().equals(e.getPlayer().getUniqueId())||plugin.widgetOpen(p)||clock<dialogUntil)return;
        Hit h=parse(request.apply(ray(p,"ray")));if(h==null)return;
        dialogUntil=clock+15;long generation=lifecycle;UUID player=p.getUniqueId();
        // A provider describes a value control; the shared renderer owns its
        // appearance, pointer and confirmation gestures. No stock UI fallback.
        ValueBoardLayout.Board board=parseBoard(request.apply(ray(p,"describe")));
        Location originalEye=p.getEyeLocation();
        String originalSetRay=ray(p,"set");
        ValueWidgetOpenEvent open=new ValueWidgetOpenEvent(p,
                new ValueWidgetOpenEvent.Control("create:value_settings",board),
                selection -> {
                    Player actual=viewer();
                    if(generation!=lifecycle||actual==null||!actual.getUniqueId().equals(player)
                            ||!actual.getWorld().equals(originalEye.getWorld())
                            ||actual.getEyeLocation().distanceSquared(originalEye)>2.25)return false;
                    // CameraLock moves the virtual pointer using player look.
                    // Validate the originally selected native cell/face again,
                    // not the unrelated post-open pointer look ray.
                    Hit accepted=parse(request.apply(originalSetRay+"\t"+selection.row()+"\t"+Math.max(1,selection.value())));
                    if(accepted==null)return false;
                    plugin.getLogger().info("native-motor-ui shared widget applied rpm="+accepted.rpm+" face="+accepted.face);
                    return true;
                });
        plugin.getServer().getPluginManager().callEvent(open);
        if(!open.handled()){
            // Until restored menu renderer consumes this contract, explicitly
            // refuse an editor instead of presenting the rejected vanilla UI.
            p.sendActionBar(Component.text("Custom selector not connected yet",NamedTextColor.GOLD));
        }
    }
}
