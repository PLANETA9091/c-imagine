package dev.cim.f2v;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.server.TabCompleteEvent;
import org.bukkit.inventory.ItemStack;

/** Native registry plus actual served item definitions. Vanilla commands
 * and their permissions are not replaced. Unrendered IDs fail closed. */
final class GalleryCommandBridge implements Listener {
    private final GalleryPlugin plugin;
    private volatile Set<String> nativeItems=Set.of();
    private final LiveBridge live;
    GalleryCommandBridge(GalleryPlugin plugin) {
        this.plugin=plugin;
        live=new LiveBridge(plugin,this::carrier,stack->{
            var meta=stack.getItemMeta();
            String id=meta!=null&&meta.hasItemModel()?F2vPack.moddedIdOfItemModel(meta.getItemModel().toString()):null;
            return id==null?stack.getType().getKey().toString():id;
        });
        Bukkit.getPluginManager().registerEvents(this,plugin);
        Bukkit.getScheduler().runTaskTimerAsynchronously(plugin,this::refresh,20,100);
    }
    private void refresh(){
        var entry=LiveBridge.entry();if(entry==null)return;
        try{
            String result=entry.apply("item-ids");
            if(result.startsWith("item-ids\n"))nativeItems=Set.copyOf(result.lines().skip(1).toList());
        }catch(RuntimeException failure){plugin.getLogger().warning("Native registry query failed: "+failure);}
    }
    private ItemStack carrier(String id){
        String host=plugin.commandItems().get(id);
        Material type=host==null?null:Material.matchMaterial(host);
        if(type==null||type.isAir()||!type.isItem())return new ItemStack(Material.AIR);
        var item=new ItemStack(LiveLane.itemCarrierHost(type));
        item.editMeta(meta->{
            meta.setItemModel(NamespacedKey.fromString(F2vPack.allocatedItemModel(id)));
            meta.itemName(net.kyori.adventure.text.Component.text(F2vPack.allocatedItemName(id)));
        });
        return item;
    }
    private List<String> renderedItems(){
        return plugin.commandItems().keySet().stream().filter(nativeItems::contains)
            .filter(id->!id.startsWith("minecraft:")).sorted().toList();
    }
    static List<String> prefix(List<String> choices,String raw){
        return choices.stream().filter(s->s.toLowerCase(Locale.ROOT).startsWith(raw.toLowerCase(Locale.ROOT))).distinct().sorted().toList();
    }
    List<String> complete(CommandSender sender,String[] args){
        if(args.length==0)return List.of();
        if(args.length==1)return prefix(sender.isOp()?List.of("help","viewport","give","pack","guiclose","gallerypage","galleryisopage","gallerypage-entity","gallerypage-item","gallerypage-particle","gallerypage-fluid","gallerypage-sound","gallerypage-gui","gallerypage-biome","gallerypage-held","gallerypage-inv","galleryclear","gallerypin","lightpoke"):List.of("help","viewport","guiclose"),args[0]);
        if(args[0].equalsIgnoreCase("viewport")&&args.length==2)return prefix(List.of("auto","1","2","3","4","5","6","7","8"),args[1]);
        if(!sender.isOp())return List.of();
        if(args[0].equalsIgnoreCase("give")){
            if(args.length==2){var targets=new ArrayList<String>();targets.add("@s");Bukkit.getOnlinePlayers().forEach(p->targets.add(p.getName()));return prefix(targets,args[1]);}
            if(args.length==3)return prefix(renderedItems(),args[2]);
            if(args.length==4)return prefix(List.of("1","16","64"),args[3]);
        }
        if(args[0].equalsIgnoreCase("pack")&&args.length==2)return prefix(Bukkit.getOnlinePlayers().stream().map(Player::getName).toList(),args[1]);
        if(args[0].equalsIgnoreCase("gallerypin")&&args.length==2)return prefix(List.of("live"),args[1]);
        if(args[0].startsWith("gallery")&&args.length==2){var namespaces=new TreeSet<String>();nativeItems.forEach(id->{if(id.contains(":"))namespaces.add(id.substring(0,id.indexOf(':')));});return prefix(List.copyOf(namespaces),args[1]);}
        return List.of();
    }
    boolean give(CommandSender sender,String target,String id,String countText,boolean vanilla){
        if(vanilla?!sender.hasPermission("minecraft.command.give"):!sender.isOp()){sender.sendMessage("You don't have permission to give items.");return true;}
        if(!nativeItems.contains(id)){sender.sendMessage("CIM: item is not in the live mod registry: "+id);return true;}
        if(!plugin.commandItems().containsKey(id)){sender.sendMessage("CIM: item is registered but its rendered carrier is not in the served pack: "+id);return true;}
        int count;try{count=Integer.parseInt(countText);}catch(NumberFormatException e){count=0;}
        if(count<1||count>4096){sender.sendMessage("CIM: count must be 1..4096.");return true;}
        List<Player> players;
        try{
            if(target.startsWith("@"))players=Bukkit.selectEntities(sender,target).stream().filter(Player.class::isInstance).map(Player.class::cast).toList();
            else {Player p=Bukkit.getPlayerExact(target);players=p==null?List.of():List.of(p);}
        }catch(IllegalArgumentException ex){sender.sendMessage("CIM: invalid player selector.");return true;}
        if(players.isEmpty()){sender.sendMessage("CIM: no matching online players.");return true;}
        ItemStack template=live.fresh(id);
        if(template==null||template.getType().isAir()||!template.getItemMeta().hasItemModel()){
            sender.sendMessage("CIM: original item data or rendered model unavailable.");return true;
        }
        for(Player p:players){
            int remaining=count,inserted=0;
            while(remaining>0){
                int n=Math.min(remaining,template.getMaxStackSize());ItemStack item=template.clone();item.setAmount(n);
                int notFit=p.getInventory().addItem(item).values().stream().mapToInt(ItemStack::getAmount).sum();
                inserted+=n-notFit;remaining-=n;if(notFit>0)break;
            }
            sender.sendMessage("CIM: gave "+inserted+" × "+id+" to "+p.getName()+(inserted<count?" (inventory full)":""));
        }
        return true;
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void command(PlayerCommandPreprocessEvent event){
        String[] parts=event.getMessage().substring(1).trim().split("\\s+");
        if(parts.length<3||!(parts[0].equals("give")||parts[0].equals("minecraft:give")))return;
        String id=parts[2];
        if(!id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")||id.startsWith("minecraft:"))return;
        // Don't intercept another plugin's root and don't silently discard NBT/options.
        if(!nativeItems.contains(id))return;
        event.setCancelled(true);
        if(parts.length>4){event.getPlayer().sendMessage("CIM: supported form /give <player> <mod:item> [count].");return;}
        give(event.getPlayer(),parts[1],id,parts.length==4?parts[3]:"1",true);
    }
    @EventHandler
    public void completeNative(TabCompleteEvent event){
        String[] parts=event.getBuffer().split(" ",-1);
        if(parts.length==3&&(parts[0].equals("/give")||parts[0].equals("/minecraft:give"))&&event.getSender().hasPermission("minecraft.command.give")){
            var all=new TreeSet<>(event.getCompletions());all.addAll(prefix(renderedItems(),parts[2]));event.setCompletions(List.copyOf(all));
        }
    }
}
