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

/** Genuine START/ABORT (Paper BlockDamage events) for full-cell carriers
 * and certified partial-input transports. Never infer a hold from an
 * attack on a nontargetable LIGHT/interaction entity. */
final class NativeMining implements Listener {
    private final GalleryPlugin plugin;
    private final LiveLane lane;
    private final Map<UUID,Mining> active=new HashMap<>();
    private final NativeCrack cracks;
    private final PartialMiningTarget partial;
    private final Map<UUID,Long> cooldowns=new HashMap<>();
    private long clock;
    private static final int MAX_LOOK_SETTLE_TICKS=3;
    private static final class Mining {
        final Block block; final String state,id; final ItemStack tool; final int slot;
        LiveBridge.NativeMine source; boolean grounded; final UUID carrier; final long notBefore; float progress; int ticks,stage=-1,lookMisses;
        Mining(Block block,String state,String id,Player p,LiveBridge.NativeMine source,UUID carrier,long notBefore){
            this.block=block;this.state=state;this.id=id;this.source=source;this.carrier=carrier;this.notBefore=notBefore;
            tool=p.getInventory().getItemInMainHand().clone();slot=p.getInventory().getHeldItemSlot();grounded=p.isOnGround();
        }
    }
    NativeMining(GalleryPlugin plugin,LiveLane lane){this.plugin=plugin;this.lane=lane;this.cracks=new NativeCrack(plugin);this.partial=new PartialMiningTarget(plugin,lane);}
    boolean partialInputShown(Player p,Block b){return partial.matches(p,b);}
    void start(){
        lane.bindNativeMining(this);
        Bukkit.getPluginManager().registerEvents(this,plugin);
        Bukkit.getScheduler().runTaskTimer(plugin,this::tick,1,1);
    }
    private void log(String s){plugin.getLogger().info("[cim-mining] "+s);}
    private static boolean attr(Player p,Attribute attribute,double expected){
        var a=p.getAttribute(attribute);return a!=null&&Math.abs(a.getValue()-expected)<1e-6;
    }
    // Only the context the source-player bridge actually mirrors.
    private String contextGap(Player p){
        if(!p.isOnline()||p.getGameMode()!=GameMode.SURVIVAL)return "player-mode";
        if(p.isInWater())return "submerged-player-not-mirrored";
        if(p.isInsideVehicle())return "vehicle";
        if(!p.getActivePotionEffects().isEmpty())return "effects-not-mirrored";
        if(!attr(p,Attribute.BLOCK_BREAK_SPEED,1)||!attr(p,Attribute.MINING_EFFICIENCY,0))return "attributes-not-mirrored";
        if(plugin.widgetOpen(p))return "widget-open";
        if(!p.getInventory().getItemInMainHand().getEnchantments().isEmpty())return "enchantments-not-mirrored";
        return null;
    }
    static NativeMiningPermit.Key permit(Player p,Block block,String sourceState){
        UUID identity=DisplayCarriers.miningIdentity(block);
        if(sourceState==null||identity==null)return null;
        return new NativeMiningPermit.Key(p.getUniqueId(),block.getWorld().getUID(),block.getX(),block.getY(),block.getZ(),sourceState,identity);
    }
    private void stop(Player p,String reason){
        var m=active.remove(p.getUniqueId());if(m==null)return;
        if(p.isOnline()&&p.getWorld().equals(m.block.getWorld()))p.sendBlockDamage(m.block.getLocation(),0,-p.getEntityId());
        log(reason+" "+m.id+" ticks="+m.ticks+" progress="+m.progress);
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void begin(BlockDamageEvent event){
        Player p=event.getPlayer();Block b=event.getBlock();stop(p,"replaced");
        if(p.getGameMode()!=GameMode.SURVIVAL||!(b.getType()==Material.BARRIER||b.getType()==Material.LIGHT&&partial.matches(p,b)))return;
        String id=lane.carried(b);if(id==null)return;
        event.setCancelled(true); // the vanilla barrier has no legitimate progress
        String state=lane.stateAt(b);
        UUID identity=DisplayCarriers.miningIdentity(b);
        var bridge=lane.live();
        String gap=contextGap(p);
        if(gap==null&&(state==null||!(state.equals(id)||state.startsWith(id+"["))))gap="persisted-state-missing";
        if(gap==null&&identity==null)gap="display-identity-missing";
        if(gap==null&&(bridge==null||!LiveBridge.ready()))gap="source-offline";
        if(gap!=null){log("refused unverified context "+id+" reason="+gap);return;}
        long allowed=cooldowns.getOrDefault(p.getUniqueId(),0L);
        var mining=new Mining(b,state,id,p,null,identity,allowed);
        // A genuine START can precede the corresponding rotation packet.
        // Keep only that exact target pending; no progress/particles until
        // the authoritative ray confirms it, and real ABORT always wins.
        if(lane.sourceShapeHit(p,b)!=null){
            if(!resolveSource(p,mining))return;
        }else{
            log("DEFER "+id+" source-shape-miss at "+b.getX()+","+b.getY()+","+b.getZ()+" shapes="+NativeSelectionOutline.boxes(b).size());
        }
        active.put(p.getUniqueId(),mining);
    }
    private boolean resolveSource(Player p,Mining m){
        var bridge=lane.live();
        var result=bridge==null?null:bridge.miningProgress(p,m.block,m.state,lane::carried);
        if(result==null||result.progress()<=0)return false;
        m.source=result;m.grounded=p.isOnGround();
        log("START "+m.id+" progressPerTick="+result.progress()+" harvest="+result.harvest()+" sound="+result.hitSound()+" cooldownTicks="+Math.max(0,m.notBefore-clock));
        return true;
    }
    @EventHandler public void abort(BlockDamageAbortEvent e){var m=active.get(e.getPlayer().getUniqueId());if(m!=null&&m.block.equals(e.getBlock()))stop(e.getPlayer(),"ABORT");}
    @EventHandler public void slot(PlayerItemHeldEvent e){stop(e.getPlayer(),"held slot");partial.clear(e.getPlayer());}
    @EventHandler public void quit(PlayerQuitEvent e){stop(e.getPlayer(),"quit");partial.clear(e.getPlayer());cooldowns.remove(e.getPlayer().getUniqueId());}
    @EventHandler public void teleport(PlayerTeleportEvent e){stop(e.getPlayer(),"teleport");partial.clear(e.getPlayer());}
    @EventHandler public void mode(PlayerGameModeChangeEvent e){stop(e.getPlayer(),"mode");partial.clear(e.getPlayer());}
    @EventHandler public void menu(InventoryOpenEvent e){if(e.getPlayer() instanceof Player p){stop(p,"menu");partial.clear(p);}}
    @EventHandler public void disable(org.bukkit.event.server.PluginDisableEvent e){if(e.getPlugin()==plugin){partial.clearAll();cracks.clear();}}
    private void tick(){
        clock++;cooldowns.entrySet().removeIf(e->e.getValue()<=clock);
        for(Player p:Bukkit.getOnlinePlayers())partial.refresh(p,contextGap(p)==null);
        for(var id:List.copyOf(active.keySet())){
            Player p=Bukkit.getPlayer(id);var m=active.get(id);if(m==null)continue;
            if(p==null){active.remove(id);continue;}
            String gap=contextGap(p);
            if(gap!=null||!p.getWorld().equals(m.block.getWorld())
                    ||!m.block.getWorld().isChunkLoaded(m.block.getX()>>4,m.block.getZ()>>4)
                    ||m.block.getType()==Material.LIGHT&&!partial.matches(p,m.block)
                    ||!m.id.equals(lane.carried(m.block))||!m.state.equals(lane.stateAt(m.block))
                    ||!m.carrier.equals(DisplayCarriers.miningIdentity(m.block))
                    ||p.getInventory().getHeldItemSlot()!=m.slot||!m.tool.equals(p.getInventory().getItemInMainHand())){
                stop(p,"context changed"+(gap==null?"":" "+gap));continue;
            }
            var hit=lane.sourceShapeHit(p,m.block);
            if(hit==null){
                // No work accrues while the ray misses. Do not lose a real
                // held input merely because a motion packet arrived late.
                if(++m.lookMisses>MAX_LOOK_SETTLE_TICKS)stop(p,"look changed (not confirmed)");
                continue;
            }
            if(m.lookMisses>0){log("CONFIRMED "+m.id+" after "+m.lookMisses+" missed look ticks");m.lookMisses=0;}
            if(m.source==null){
                if(!resolveSource(p,m)){stop(p,"native source refused");continue;}
            }
            if(clock<=m.notBefore&&m.notBefore>0)continue;
            // Vanilla 1.21.1 reduces dig speed by five while airborne. Re-query
            // the actual source on the transition, preserving accrued work.
            if(m.grounded!=p.isOnGround()){
                var bridge=lane.live();
                var updated=bridge==null?null:bridge.miningProgress(p,m.block,m.state,lane::carried);
                if(updated==null||updated.progress()<=0){stop(p,"source context changed");continue;}
                m.source=updated;m.grounded=p.isOnGround();
            }
            m.progress+=m.source.progress();
            NativeDebris.hit(p,m.block,m.state,hit.getHitBlockFace());
            if(m.ticks++%4==0)NativeFeedback.miningHit(p,m.block.getLocation(),m.source);
            if(m.progress>=1){
                stop(p,"COMPLETE");
                var key=permit(p,m.block,m.state);
                if(key==null||!key.carrier().equals(m.carrier))continue;
                boolean removed;
                NativeMiningPermit.arm(key);
                try{removed=p.breakBlock(m.block);}finally{NativeMiningPermit.clear();}
                if(removed){partial.clear(p);cooldowns.put(p.getUniqueId(),clock+5);}
                log("Bukkit native transaction result="+removed+" at "+m.block.getLocation());
                continue;
            }
            int stage=Math.min(9,(int)(m.progress*10));
            if(stage!=m.stage){
                m.stage=stage;
                // Stock crack packets remain the baseline for clients; the
                // source-model material lane overrides only eligible displays.
                p.sendBlockDamage(m.block.getLocation(),stage==0?.01f:stage/9f,-p.getEntityId());
            }
        }
        // Native LevelRenderer chooses the maximum stage for a cell.
        Map<Block,Integer> stages=new HashMap<>();
        for(var m:active.values())if(m.stage>=0)stages.merge(m.block,m.stage,Math::max);
        cracks.refresh(stages);
    }
}
