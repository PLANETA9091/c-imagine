package dev.cim.f2v;

import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.UUID;

/** Isolated actual vanilla viewer fixture. Real source model display and
 * actual native open/click/close paths, never a fake menu state. */
final class NativeContainerHudProbe implements Listener {
    static final String FLAG="cim.f2v.nativeContainerHudProbe";
    static final String BLOCK=System.getProperty("cim.nativeContainerFixture.block","ae2:drive");
    static final String ITEM=System.getProperty("cim.nativeContainerFixture.item","ae2:item_storage_cell_1k");
    private static final String CELL="c-imagine:native_menu_fixture/cell",MODEL=System.getProperty("cim.nativeContainerFixture.model","c-imagine:native_menu_fixture/drive");
    private final GalleryPlugin plugin;
    private LiveBridge bridge;
    private ItemDisplay display;
    private Interaction target;
    private org.bukkit.block.Block block;
    private UUID owner;
    NativeContainerHudProbe(GalleryPlugin p){plugin=p;plugin.getServer().getPluginManager().registerEvents(this,plugin);}
    private ItemStack item(String id){
        if(ITEM.equals(id)){
            ItemStack paper=new ItemStack(Material.PAPER);
            paper.editMeta(m->m.setItemModel(NamespacedKey.fromString(CELL)));
            return paper;
        }
        String host=plugin.commandItems().get(id);
        Material type=host==null?null:Material.matchMaterial(host);
        if(type==null||type.isAir()||!type.isItem())return new ItemStack(Material.AIR);
        ItemStack carrier=new ItemStack(LiveLane.itemCarrierHost(type));
        carrier.editMeta(m->m.setItemModel(NamespacedKey.fromString(F2vPack.allocatedItemModel(id))));
        return carrier;
    }
    private String itemId(ItemStack s){
        if(s.hasItemMeta()&&s.getItemMeta().hasItemModel()){
            String model=s.getItemMeta().getItemModel().toString();
            if(model.equals(CELL))return ITEM;
            String id=F2vPack.moddedIdOfItemModel(model);
            if(id!=null&&plugin.commandItems().containsKey(id))return id;
        }
        return s.getType().getKey().toString();
    }
    String start(){
        if(!Boolean.getBoolean(FLAG)||!LiveBridge.ready()||target!=null)throw new IllegalStateException("fixture unavailable");
        var p=Bukkit.getPlayerExact(System.getProperty("cim.nativeContainerFixture.viewer","cimviewer"));
        if(p==null||!p.isOp()||p.getGameMode()!=GameMode.CREATIVE)throw new IllegalStateException("isolated viewer required");
        owner=p.getUniqueId();
        var world=p.getWorld();block=world.getBlockAt(38,-57,9);
        if(!block.getType().isAir())throw new IllegalStateException("occupied fixture cell");
        bridge=new LiveBridge(plugin,this::item,this::itemId);
        if(!Boolean.getBoolean("cim.nativeContainerFixture.preserveInventory")){p.getInventory().clear();if(!ITEM.isBlank())p.getInventory().setItem(9,bridge.stackOf(ITEM,1));}
        ItemStack paper=new ItemStack(Material.PAPER);paper.editMeta(m->m.setItemModel(NamespacedKey.fromString(MODEL)));
        display=world.spawn(block.getLocation().add(.5,.5,.5),ItemDisplay.class,it->{
            it.setItemStack(paper);it.setBillboard(Display.Billboard.FIXED);it.setBrightness(new Display.Brightness(0,15));
            it.setTransformation(new Transformation(new Vector3f(),new Quaternionf().rotateY((float)Math.PI),new Vector3f(1,1,1),new Quaternionf()));
            it.setPersistent(false);it.addScoreboardTag("cimgal");
        });
        target=world.spawn(block.getLocation().add(.5,0,.5),Interaction.class,it->{
            it.setInteractionHeight(1f);it.setInteractionWidth(1f);it.setResponsive(true);it.setPersistent(false);it.addScoreboardTag("cimgal");
        });
        return "native container fixture ready "+block.getLocation();
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void use(PlayerInteractEntityEvent e){
        if(target==null||!target.equals(e.getRightClicked())||!e.getPlayer().getUniqueId().equals(owner))return;
        Player p=e.getPlayer();
        if(e.getHand()!=org.bukkit.inventory.EquipmentSlot.HAND)return;
        e.setCancelled(true);
        if(plugin.widgetOpen(p)||!p.isOp()||p.getGameMode()!=GameMode.CREATIVE||p.getEyeLocation().distanceSquared(target.getLocation())>36)return;
        var before=p.getInventory().getStorageContents();
        var state=bridge.openBlock(p,block,BLOCK);
        if(!NativeContainerBridge.open(bridge,p,state,before)){
            bridge.keepBlockEntity(p,bridge.close(p));
            plugin.getLogger().warning("[cim-container] test open refused "+state.error());
        }
    }
    String status(){
        if(block==null)return "no fixture";
        String cell=block.getX()+"\t"+block.getY()+"\t"+block.getZ();
        String be=LiveBridge.entry().apply("save\t"+cell);
        Player p=Bukkit.getPlayer(owner);
        return "native save="+be+" PaperSlot9="+(p==null?"offline":p.getInventory().getItem(9))+" modal="+(p!=null&&plugin.widgetOpen(p));
    }
    String stop(){
        if(target==null)return "no fixture";
        var p=Bukkit.getPlayer(owner);
        if(p!=null&&plugin.widgetOpen(p))plugin.closeWidget(p);
        if(p!=null&&!Boolean.getBoolean("cim.nativeContainerFixture.preserveInventory"))p.getInventory().clear();
        // Clear only the private reserved fixture PDC, not the owner's worlds.
        var chunk=block.getChunk().getPersistentDataContainer();
        chunk.remove(new NamespacedKey(plugin,"be_"+block.getX()+"_"+block.getY()+"_"+block.getZ()+"_"+BLOCK.replace(':','_')));
        String release=LiveBridge.entry().apply("release\t"+block.getX()+"\t"+block.getY()+"\t"+block.getZ()+"\tgone");
        target.remove();display.remove();target=null;display=null;block=null;
        return release;
    }
}
