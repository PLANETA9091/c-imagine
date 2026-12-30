package dev.cim.qa;
import io.netty.channel.*;
import net.minecraft.network.protocol.game.*;
import org.bukkit.Bukkit;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.event.*;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.java.JavaPlugin;
import java.nio.file.*;
import java.util.concurrent.ArrayBlockingQueue;

/** Passive loopback fixture timing only. No packet changes, source gameplay,
 * collision, owner server or personal traffic access. */
public final class PrivateInputWireTiming extends JavaPlugin implements Listener {
 private record Entry(long epochMs,long monoNs,String name,String packet,int sequence) {}
 private final ArrayBlockingQueue<Entry> entries=new ArrayBlockingQueue<>(512);
 private final java.util.concurrent.atomic.AtomicLong lost=new java.util.concurrent.atomic.AtomicLong();
 @Override public void onEnable(){
  if(!Boolean.getBoolean("cim.rawRendererPrivateTrial") || Bukkit.getPort()!=25580 || !Files.isRegularFile(Path.of("cim-private-embedded-raw-trial"))){
   getLogger().warning("Refused outside private loopback fixture");Bukkit.getPluginManager().disablePlugin(this);return;
  }
  Bukkit.getPluginManager().registerEvents(this,this);
  Bukkit.getScheduler().runTaskTimer(this,()->{
   for(int i=0;i<512;i++){var e=entries.poll();if(e==null)break;getLogger().info("CIM_PRIVATE_WIRE name="+e.name+" packet="+e.packet+" sequence="+e.sequence+" timeMs="+e.epochMs+" monoNs="+e.monoNs);}
   long n=lost.getAndSet(0);if(n!=0)getLogger().warning("CIM_PRIVATE_WIRE dropped="+n);
  },1,1);
 }
 @EventHandler(priority=EventPriority.MONITOR) public void join(PlayerJoinEvent event){
  var p=event.getPlayer();String n=p.getName();if(!n.equals("cimviewer")&&!n.equals("cimactor"))return;
  if(p.getAddress()==null||!p.getAddress().getAddress().isLoopbackAddress())return;
  var c=((CraftPlayer)p).getHandle().connection.connection.channel;
  c.eventLoop().execute(()->{
   if(c.pipeline().get("packet_handler")==null||c.pipeline().get("cim_private_wire")!=null)return;
   c.pipeline().addBefore("packet_handler","cim_private_wire",new ChannelInboundHandlerAdapter(){
    @Override public void channelRead(ChannelHandlerContext ctx,Object msg){
     long epoch=System.currentTimeMillis(),mono=System.nanoTime();String type=null;int sequence=-1;
     if(msg instanceof ServerboundUseItemOnPacket use){type="use_on";sequence=use.sequence();}
     else if(msg instanceof ServerboundPlayerActionPacket dig){type="player_action_"+dig.getAction().name();sequence=dig.getSequence();}
     else if(msg instanceof ServerboundInteractPacket){type="interact";}
     if(type!=null&&!entries.offer(new Entry(epoch,mono,n,type,sequence)))lost.incrementAndGet();
     ctx.fireChannelRead(msg);
    }
   });
   getLogger().info("CIM_PRIVATE_WIRE passive hook ready "+n);
  });
 }
}
