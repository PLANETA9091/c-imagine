package dev.cim.hud;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Private one-message input bridge for any translated native field.
 * Selecting a field arms only that actor. Normal chat is unaffected when
 * not armed; captured content never goes to the public chat renderer.
 * Native work always occurs on the server thread and is generation-bound.
 */
final class ChatInputCapture implements Listener {
    private record Ticket(BooleanSupplier alive,Consumer<String> input,Runnable ended){}
    private final JavaPlugin plugin;
    private final ConcurrentHashMap<UUID,Ticket> armed=new ConcurrentHashMap<>();
    ChatInputCapture(JavaPlugin plugin){
        this.plugin=plugin;plugin.getServer().getPluginManager().registerEvents(this,plugin);
    }
    void arm(Player p,BooleanSupplier alive,Consumer<String> accept,Runnable ended){
        Ticket ticket=new Ticket(alive,accept,ended);armed.put(p.getUniqueId(),ticket);
        plugin.getServer().getScheduler().runTaskLater(plugin,()->{
            if(armed.remove(p.getUniqueId(),ticket)&&p.isOnline()&&ticket.alive.getAsBoolean())ticket.ended.run();
        },1200L);
    }
    void cancel(Player p){armed.remove(p.getUniqueId());}
    @EventHandler(priority=EventPriority.LOWEST)
    public void chat(AsyncChatEvent event){
        Player p=event.getPlayer();UUID id=p.getUniqueId();
        Ticket ticket=armed.remove(id);
        if(ticket==null)return;
        event.setCancelled(true);
        String input=PlainTextComponentSerializer.plainText().serialize(event.message());
        plugin.getServer().getScheduler().runTask(plugin,()->{
            if(!p.isOnline()||armed.containsKey(id)||!ticket.alive.getAsBoolean())return;
            if(input.strip().equalsIgnoreCase("cancel")){ticket.ended.run();return;}
            ticket.input.accept(input);
        });
    }
}
