package dev.cim.f2v;

import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.event.ClickCallback;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

/**
 * Test-only actual view ray / native motor value box front end.
 * The hover uses a true source icon, native anchor and actual native value.
 * The stock client cannot execute Create's client-only hold-release screen:
 * use a real native vanilla dialog with direction, magnitude and Apply.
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
    void tick(){
        if(!enabled()||clickTarget==null)return;
        clock++;
        if(clock%3!=0)return;
        Player p=viewer();
        if(p==null){clearVisuals();return;}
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
                .append(Component.newline()).append(Component.text("Right-click to edit",NamedTextColor.WHITE)),1.18f*h.scale,true);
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
        if(p==null||!p.getUniqueId().equals(e.getPlayer().getUniqueId())||clock<dialogUntil)return;
        Hit h=parse(request.apply(ray(p,"ray")));if(h==null)return;
        dialogUntil=clock+15;long generation=lifecycle;UUID player=p.getUniqueId();
        DialogAction apply=DialogAction.customClick((resp,audience)->{
            if(!(audience instanceof Player actual)||!actual.getUniqueId().equals(player))return;
            Runnable change=()->{
                if(generation!=lifecycle||viewer()==null||!viewer().getUniqueId().equals(player))return;
                Float amount=resp.getFloat("rpm");Boolean reverse=resp.getBoolean("reverse");
                if(amount==null||reverse==null||!Float.isFinite(amount)||amount<1||amount>256||Math.round(amount)!=amount)return;
                Hit accepted=parse(request.apply(ray(actual,"set")+"\t"+(reverse?0:1)+"\t"+Math.round(amount)));
                if(accepted!=null){
                    plugin.getLogger().info("native-motor-ui real dialog applied rpm="+accepted.rpm+" face="+accepted.face);
                    actual.playSound(actual.getLocation(),"minecraft:entity.item_frame.add_item",SoundCategory.BLOCKS,.25f,2f);
                }
            };
            if(Bukkit.isPrimaryThread())change.run();else Bukkit.getScheduler().runTask(plugin,change);
        },ClickCallback.Options.builder().uses(1).lifetime(Duration.ofMinutes(2)).build());
        var base=DialogBase.builder(Component.text(LABEL)).pause(false).canCloseWithEscape(true)
                .inputs(List.of(DialogInput.bool("reverse",Component.text("Reverse direction")).initial(h.rpm<0).build(),
                        DialogInput.numberRange("rpm",Component.text("RPM"),1,256).width(300).initial((float)Math.max(1,Math.abs(h.rpm))).step(1f).build())).build();
        var dialog=Dialog.create(factory->factory.empty().base(base).type(DialogType.confirmation(
                ActionButton.builder(Component.text("Apply")).action(apply).build(),
                ActionButton.builder(Component.text("Cancel")).build())));
        p.showDialog(dialog);
        plugin.getLogger().info("native-motor-ui actual vanilla dialog opened rpm="+h.rpm);
    }
}
