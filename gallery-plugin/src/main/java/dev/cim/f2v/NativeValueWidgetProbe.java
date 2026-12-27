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
 * Test-only actual view ray / native value widget family front end.
 * The hover uses a true source icon, native anchor and actual native value.
 * The historical stock-dialog proof was rejected. Open requests go through
 * the shared HUD/widget framework contract, never a vanilla dialog.
 * The actual provider discovers the native control and applies the selection.
 */
final class NativeValueWidgetProbe implements Listener {
    static final String FLAG="cim.f2v.motorUiProbe";
    static final NamespacedKey ICON=NamespacedKey.fromString("c-imagine:native_motor_hover");
    private final GalleryPlugin plugin;
    private final Function<String,String> request;
    private Interaction clickTarget;
    private int cellX,cellY,cellZ;
    private ItemDisplay outline;
    private TextDisplay number,label;
    private UUID viewerId;
    private boolean registered;
    private Hit previous;
    private long clock,dialogUntil;
    private long lifecycle;
    record Hit(String provider,String behaviour,String face,double x,double y,double z,float scale,float font,
               String token,boolean applied,ValueBoardLayout.Board board){}
    NativeValueWidgetProbe(GalleryPlugin p,Function<String,String> request){plugin=p;this.request=request;}
    static boolean enabled(){return Boolean.getBoolean(FLAG);}
    void start(int x,int y,int z){
        if(!enabled())return;
        if(clickTarget!=null)throw new IllegalStateException("widget UI already active");
        cellX=x;cellY=y;cellZ=z;
        lifecycle++;
        var world=plugin.getServer().getWorlds().getFirst();
        clickTarget=world.spawn(new Location(world,x+.5,y,z+.5),Interaction.class,e->{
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
                v.getWorld().equals(clickTarget.getWorld())&&v.getEyeLocation().distanceSquared(clickTarget.getLocation())<36&&
                v.getInventory().getItemInMainHand().isEmpty()&&v.getInventory().getItemInOffHand().isEmpty()?v:null;
    }
    private String prefix(Player p,String op){return "widget-native\t"+p.getUniqueId()+"\t"+p.getName()+"\t"+op+"\t";}
    private String rayFields(Player p){
        Location a=p.getEyeLocation(),b=a.clone().add(a.getDirection().multiply(5d));
        return cellX+"\t"+cellY+"\t"+cellZ+"\t"+a.getX()+"\t"+a.getY()+"\t"+a.getZ()+
                "\t"+b.getX()+"\t"+b.getY()+"\t"+b.getZ()+"\tcreative\t0";
    }
    private String ray(Player p,String op){return prefix(p,op)+rayFields(p);}
    static Hit parse(String answer){
        if(answer.startsWith("widget-miss")||answer.startsWith("widget-stale")||
                answer.startsWith("widget-unsupported")||answer.startsWith("widget-invalid"))return null;
        String[] lines=answer.split("\n");
        if(lines.length<2)throw new IllegalStateException("invalid native widget receipt");
        String[] f=lines[0].split("\t");
        if(f.length!=11||!f[0].equals("widget-hit"))throw new IllegalStateException("invalid native widget hit receipt: "+lines[0]);
        Hit h=new Hit(f[1],f[2],f[3],Double.parseDouble(f[4]),Double.parseDouble(f[5]),Double.parseDouble(f[6]),
               Float.parseFloat(f[7]),Float.parseFloat(f[8]),f[9],Boolean.parseBoolean(f[10]),parseBoard(lines[1]));
        if(!Double.isFinite(h.x)||!Double.isFinite(h.y)||!Double.isFinite(h.z)||!Float.isFinite(h.scale)||!Float.isFinite(h.font)||
           h.scale<=0||h.scale>2||h.font<=0||h.font>1||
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
        Hit h=parse(request.apply(ray(p,"probe")));
        if(h==null){if(previous!=null)plugin.getLogger().info("native-motor-ui miss (hover cleared)");clearVisuals();return;}
        if(!h.equals(previous)||!p.getUniqueId().equals(viewerId)){
            clearVisuals();show(p,h);
            plugin.getLogger().info("native-motor-ui hover face="+h.face+" anchor="+h.x+","+h.y+","+h.z+" scale="+h.scale+" font="+h.font+" value="+h.board.initial());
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
        String value=String.valueOf(h.board.initial().value());
        float width=value.length()*6f;
        float nativeScale=h.scale*h.font*3f*Math.min(1,9f/width);
        number=text(p,anchor(p,h,.05,-.075),Component.text(value,NamedTextColor.WHITE),nativeScale/.025f,false);
        // Source label is a HUD overlay; vanilla text display is a world-space
        // approximation and must remain visible over the selected housing.
        label=text(p,anchor(p,h,.10,-.57),Component.text(h.board.title(),NamedTextColor.GOLD)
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
        String fields=rayFields(p);
        Hit h=parse(request.apply(prefix(p,"open")+fields));
        if(h==null||h.token.equals("-"))return;
        dialogUntil=clock+15;long generation=lifecycle;UUID player=p.getUniqueId();
        Location originalEye=p.getEyeLocation();
        String originalSetRay=prefix(p,"apply")+fields;
        String cancel=prefix(p,"cancel")+h.token;
        ValueWidgetOpenEvent open=new ValueWidgetOpenEvent(p,
                new ValueWidgetOpenEvent.Control(h.provider,h.board),
                selection -> {
                    Player actual=viewer();
                    if(generation!=lifecycle||actual==null||!actual.getUniqueId().equals(player)
                            ||!actual.getWorld().equals(originalEye.getWorld())
                            ||actual.getEyeLocation().distanceSquared(originalEye)>2.25)return false;
                    Hit accepted=parse(request.apply(originalSetRay+"\t"+h.token+"\t"+selection.row()+"\t"+selection.value()));
                    if(accepted==null||!accepted.applied)return false;
                    plugin.getLogger().info("native-widget-ui accepted behaviour="+accepted.behaviour+" value="+accepted.board.initial()+" face="+accepted.face);
                    return true;
                },()->request.apply(cancel));
        plugin.getServer().getPluginManager().callEvent(open);
        if(!open.handled()){
            open.finish();
            p.sendActionBar(Component.text("Custom selector not connected yet",NamedTextColor.GOLD));
        }
    }
}
