package dev.cim.f2v;

import java.util.*;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.entity.Shulker;
import org.bukkit.event.*;
import org.bukkit.event.player.*;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.event.world.EntitiesUnloadEvent;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Spectators see invisible living entities at 38/255 alpha in an unmodified
 * 26.3 client. Collision proxy shells are not artwork. Only hide our own
 * explicitly registered nonpersistent collision shell from spectators; every
 * normal player still tracks its exact vanilla mounted collision.
 * No global shulker texture replacement, entity removal, or collision change.
 */
final class ProxySpectatorVisibility implements Listener {
    private static ProxySpectatorVisibility instance;
    private final JavaPlugin plugin;
    private final Map<UUID,Shulker> owned=new HashMap<>();
    private final Map<UUID,Set<UUID>> hidden=new HashMap<>();
    private ProxySpectatorVisibility(JavaPlugin plugin){this.plugin=plugin;}
    private static ProxySpectatorVisibility ensure(){
        if(instance!=null)return instance;
        JavaPlugin plugin=JavaPlugin.getPlugin(GalleryPlugin.class);
        var next=new ProxySpectatorVisibility(plugin);
        Bukkit.getPluginManager().registerEvents(next,plugin);instance=next;
        plugin.getLogger().info("[cim-proxy] spectator-only collision shell visibility enabled");
        return next;
    }
    static void register(Shulker shell){
        try{
            var v=ensure();
            if(shell.isPersistent()||!shell.isInvisible()||shell.getVehicle()==null)return;
            v.owned.put(shell.getUniqueId(),shell);
            for(Player p:shell.getWorld().getPlayers())if(p.getGameMode()==GameMode.SPECTATOR)v.apply(p,shell,true);
        }catch(RuntimeException|LinkageError failure){
            // Preserve the actual physical collision proxy even if optional
            // spectator presentation is unavailable.
            Bukkit.getLogger().warning("[cim-proxy] spectator visibility refused: "+failure);
        }
    }
    static void unregister(Shulker shell){
        if(instance==null)return;
        UUID id=shell.getUniqueId();instance.owned.remove(id,shell);
        for(var ids:instance.hidden.values())ids.remove(id);
        instance.hidden.entrySet().removeIf(e->e.getValue().isEmpty());
    }
    private void apply(Player p,Shulker shell,boolean spectator){
        if(!p.isOnline()||!shell.isValid())return;
        UUID player=p.getUniqueId(),id=shell.getUniqueId();
        boolean want=spectator&&p.getWorld().equals(shell.getWorld());var set=hidden.get(player);
        if(want){
            if(set!=null&&set.contains(id))return;
            p.hideEntity(plugin,shell);
            if(!p.canSee(shell))hidden.computeIfAbsent(player,k->new HashSet<>()).add(id);
        }else if(set!=null&&set.remove(id)){
            // The empty ItemDisplay mount stays tracked, not hidden. Actual
            // Paper 26.3 ServerEntity.sendPairingData sends the passenger
            // packet for a tracked rider as part of showEntity's re-pairing.
            p.showEntity(plugin,shell);
            if(set.isEmpty())hidden.remove(player);
        }
    }
    private void sync(Player p,boolean spectator){
        if(!p.isOnline()||!plugin.isEnabled())return;
        int before=hidden.getOrDefault(p.getUniqueId(),Set.of()).size();
        if(spectator){
            for(var shell:owned.values())apply(p,shell,true);
        }else{
            for(var id:List.copyOf(hidden.getOrDefault(p.getUniqueId(),Set.of()))){
                Shulker shell=owned.get(id);
                if(shell!=null)apply(p,shell,false);
            }
        }
        int after=hidden.getOrDefault(p.getUniqueId(),Set.of()).size();
        if(before!=after)plugin.getLogger().info("[cim-proxy] viewer="+p.getName()+" spectator="+spectator+" hidden="+after+" previously="+before);
    }
    private void reconcile(Player p){Bukkit.getScheduler().runTask(plugin,()->sync(p,p.getGameMode()==GameMode.SPECTATOR));}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void mode(PlayerGameModeChangeEvent event){
        // Restore pairing immediately before actual survival input resumes;
        // reconcile against committed game mode on the next owner tick.
        sync(event.getPlayer(),event.getNewGameMode()==GameMode.SPECTATOR);
        reconcile(event.getPlayer());
    }
    @EventHandler(priority=EventPriority.MONITOR)
    public void join(PlayerJoinEvent event){sync(event.getPlayer(),event.getPlayer().getGameMode()==GameMode.SPECTATOR);reconcile(event.getPlayer());}
    @EventHandler(priority=EventPriority.MONITOR)
    public void world(PlayerChangedWorldEvent event){sync(event.getPlayer(),event.getPlayer().getGameMode()==GameMode.SPECTATOR);reconcile(event.getPlayer());}
    @EventHandler(priority=EventPriority.MONITOR)
    public void entitiesUnload(EntitiesUnloadEvent event){
        for(var entity:event.getEntities())if(entity instanceof Shulker sh&&owned.get(sh.getUniqueId())==sh)unregister(sh);
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void chunkUnload(ChunkUnloadEvent event){
        // Some nonpersistent shells are absent from serialized entity lists;
        // prune only explicitly tracked shells, without loading any chunk.
        var chunk=event.getChunk();
        for(var shell:List.copyOf(owned.values())){
            if(!shell.getWorld().equals(chunk.getWorld()))continue;
            var at=shell.getLocation();
            if(at.getBlockX()>>4==chunk.getX()&&at.getBlockZ()>>4==chunk.getZ())unregister(shell);
        }
    }
    @EventHandler(priority=EventPriority.MONITOR)
    public void quit(PlayerQuitEvent event){hidden.remove(event.getPlayer().getUniqueId());}
}
