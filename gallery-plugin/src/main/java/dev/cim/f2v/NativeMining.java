package dev.cim.f2v;

import java.util.*;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.*;
import org.bukkit.inventory.ItemStack;

/** Native targetable full-cell carriers receive genuine START/ABORT
 * (Paper BlockDamage events). Never infer a hold from an attack on a
 * nontargetable LIGHT/interaction entity: that client has no release packet. */
final class NativeMining implements Listener {
    private final GalleryPlugin plugin;
    private final LiveLane lane;
    private final Map<UUID,Mining> active=new HashMap<>();
    private static final class Mining {
        final Block block; final String state,id; final ItemStack tool; final int slot;
        final LiveBridge.NativeMine source; float progress; int ticks,stage=-1;
        Mining(Block block,String state,String id,Player p,LiveBridge.NativeMine source){
            this.block=block;this.state=state;this.id=id;this.source=source;
            tool=p.getInventory().getItemInMainHand().clone();slot=p.getInventory().getHeldItemSlot();
        }
    }
    NativeMining(GalleryPlugin plugin,LiveLane lane){this.plugin=plugin;this.lane=lane;}
    void start(){
        Bukkit.getPluginManager().registerEvents(this,plugin);
        Bukkit.getScheduler().runTaskTimer(plugin,this::tick,1,1);
    }
    private void log(String s){plugin.getLogger().info("[cim-mining] "+s);}
    private static boolean attr(Player p,Attribute attribute,double expected){
        var a=p.getAttribute(attribute);return a!=null&&Math.abs(a.getValue()-expected)<1e-6;
    }
    // Only the context the source-player bridge actually mirrors.
    private boolean context(Player p){
        return p.isOnline()&&p.getGameMode()==GameMode.SURVIVAL&&p.isOnGround()
            &&!p.isInWater()&&!p.isInsideVehicle()&&p.getActivePotionEffects().isEmpty()
            &&attr(p,Attribute.BLOCK_BREAK_SPEED,1)&&attr(p,Attribute.MINING_EFFICIENCY,0)
            &&!plugin.widgetOpen(p)&&p.getInventory().getItemInMainHand().getEnchantments().isEmpty();
    }
    private void stop(Player p,String reason){
        var m=active.remove(p.getUniqueId());if(m==null)return;
        if(p.isOnline()&&p.getWorld().equals(m.block.getWorld()))p.sendBlockDamage(m.block.getLocation(),0,-p.getEntityId());
        log(reason+" "+m.id+" ticks="+m.ticks+" progress="+m.progress);
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void begin(BlockDamageEvent event){
        Player p=event.getPlayer();Block b=event.getBlock();stop(p,"replaced");
        if(p.getGameMode()!=GameMode.SURVIVAL||b.getType()!=Material.BARRIER)return;
        String id=lane.carried(b);if(id==null)return;
        event.setCancelled(true); // the vanilla barrier has no legitimate progress
        String state=lane.stateAt(b);
        var bridge=lane.live();
        if(!context(p)||lane.sourceShapeHit(p,b)==null||state==null||bridge==null||!LiveBridge.ready()){
            log("refused unverified context "+id);return;
        }
        var result=bridge.miningProgress(p,b,state);
        if(result==null||result.progress()<=0)return;
        active.put(p.getUniqueId(),new Mining(b,state,id,p,result));
        log("START "+id+" progressPerTick="+result.progress()+" harvest="+result.harvest()+" sound="+result.hitSound());
    }
    @EventHandler public void abort(BlockDamageAbortEvent e){stop(e.getPlayer(),"ABORT");}
    @EventHandler public void slot(PlayerItemHeldEvent e){stop(e.getPlayer(),"held slot");}
    @EventHandler public void quit(PlayerQuitEvent e){stop(e.getPlayer(),"quit");}
    @EventHandler public void teleport(PlayerTeleportEvent e){stop(e.getPlayer(),"teleport");}
    @EventHandler public void mode(PlayerGameModeChangeEvent e){stop(e.getPlayer(),"mode");}
    @EventHandler public void menu(InventoryOpenEvent e){if(e.getPlayer() instanceof Player p)stop(p,"menu");}
    private void tick(){
        for(var id:List.copyOf(active.keySet())){
            Player p=Bukkit.getPlayer(id);var m=active.get(id);if(m==null)continue;
            if(p==null){active.remove(id);continue;}
            if(!context(p)||!p.getWorld().equals(m.block.getWorld())
                    ||!m.block.getWorld().isChunkLoaded(m.block.getX()>>4,m.block.getZ()>>4)
                    ||!m.id.equals(lane.carried(m.block))||!m.state.equals(lane.stateAt(m.block))
                    ||p.getInventory().getHeldItemSlot()!=m.slot||!m.tool.equals(p.getInventory().getItemInMainHand())
                    ||lane.sourceShapeHit(p,m.block)==null){stop(p,"context changed");continue;}
            m.progress+=m.source.progress();
            if(m.ticks++%4==0)NativeFeedback.miningHit(p,m.block.getLocation(),m.source);
            if(m.progress>=1){
                stop(p,"COMPLETE");
                boolean removed=p.breakBlock(m.block);
                log("Bukkit native transaction result="+removed+" at "+m.block.getLocation());
                continue;
            }
            int stage=Math.min(9,(int)(m.progress*10));
            if(stage!=m.stage){
                m.stage=stage;
                // Stock crack packet; actual crack geometry on the invisible
                // carrier is not yet a demonstrated visual match.
                p.sendBlockDamage(m.block.getLocation(),stage==0?.01f:stage/9f,-p.getEntityId());
            }
        }
    }
}
