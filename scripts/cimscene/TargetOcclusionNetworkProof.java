package dev.cim.proof;
import io.netty.channel.*;
import it.unimi.dsi.fastutil.shorts.Short2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import org.bukkit.*;
import org.bukkit.block.data.BlockData;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.event.*;
import org.bukkit.event.player.*;
import org.bukkit.event.block.NotePlayEvent;
import org.bukkit.plugin.java.JavaPlugin;
import java.util.*;
import java.util.function.BiPredicate;
/** Native live wire QA only: scope is a disposable standalone world and viewer. */
public final class TargetOcclusionNetworkProof extends JavaPlugin implements Listener {
 private static final BlockPos MARK=new BlockPos(130,100,130), NOTE=new BlockPos(132,100,130), NOTE2=new BlockPos(134,100,130);
 private static final String HANDLER="cim_private_occlusion_wire_proof";
 private static final String ALIAS_SPEC="minecraft:note_block[instrument=harp,note=24,powered=false]";
 private static final String ESCAPE_SPEC="minecraft:note_block[instrument=harp,note=24,powered=true]";
 private volatile boolean certified=true;
 private ServerLevel level;
 private World fixture;
 public void onEnable(){
   fixture=Bukkit.getWorlds().getFirst();level=((CraftWorld)fixture).getHandle();
   Bukkit.getPluginManager().registerEvents(this,this);
   Bukkit.getScheduler().runTask(this,()->{
    fixture.getChunkAt(8,8).load();
    for(int x=126;x<=140;x++)for(int z=126;z<=140;z++){
     fixture.getBlockAt(x,99,z).setType(Material.DIRT,false);
     for(int y=100;y<=107;y++)fixture.getBlockAt(x,y,z).setType(Material.AIR,false);
    }
    fixture.getBlockAt(MARK.getX(),MARK.getY(),MARK.getZ()).setType(Material.BARRIER,false);
    set(NOTE,ALIAS_SPEC);set(NOTE2,ESCAPE_SPEC);
    fixture.setTime(6000);fixture.setStorm(false);
    getLogger().info("CIM WIRE QA fixture ready physical="+get(MARK)+" note="+get(NOTE)+" note2="+get(NOTE2));
   });
 }
 String get(BlockPos p){return fixture.getBlockAt(p.getX(),p.getY(),p.getZ()).getBlockData().getAsString();}
 void set(BlockPos p,String spec){fixture.getBlockAt(p.getX(),p.getY(),p.getZ()).setBlockData(Bukkit.createBlockData(spec),false);}
 @EventHandler public void join(PlayerJoinEvent e){
   var p=e.getPlayer();
   if(!p.getName().equals("cimviewer"))return;
   var channel=((CraftPlayer)p).getHandle().connection.connection.channel;
   // Snapshot test certificate is immutable and only applies to exact test cell, no asynchronous world access.
   // Production needs world/revision lifecycle from source coordinator, not this fixture flag.
   BiPredicate<BlockPos,BlockState> cert=(pos,s)->certified&&pos.equals(MARK)&&s==TargetOcclusionPacketProof.BARRIER;
   channel.eventLoop().execute(()->{
    if(channel.pipeline().get(HANDLER)!=null)channel.pipeline().remove(HANDLER);
    channel.pipeline().addBefore("packet_handler",HANDLER,new ChannelOutboundHandlerAdapter(){
     @Override public void write(ChannelHandlerContext ctx,Object msg,ChannelPromise promise)throws Exception{
      Object out=msg;
      try{
       if(msg instanceof ClientboundLevelChunkWithLightPacket chunk&&chunk.x()==8&&chunk.z()==8){
        var r=TargetOcclusionPacketProof.rewrite(level,chunk,cert);out=r.packet();
        getLogger().info("CIM WIRE chunk mapped="+r.changed()+" rawSections="+r.rawSections());
       }else if(msg instanceof ClientboundBlockUpdatePacket packet){
        var pos=packet.getPos();var s=packet.getBlockState();var n=TargetOcclusionPacketProof.map(pos,s,cert);
        if(n!=s){out=new ClientboundBlockUpdatePacket(pos,n);getLogger().info("CIM WIRE single "+pos+" "+s+" => "+n);}
       }else if(msg instanceof ClientboundSectionBlocksUpdatePacket packet){
        var dest=new Short2ObjectOpenHashMap<BlockState>();var section=new SectionPos[1];var changes=new int[1];
        packet.runUpdates((pos,s)->{section[0]=SectionPos.of(pos);var n=TargetOcclusionPacketProof.map(pos.immutable(),s,cert);dest.put(SectionPos.sectionRelativePos(pos),n);if(n!=s){changes[0]++;getLogger().info("CIM WIRE section "+pos+" "+s+" => "+n);}});
        if(changes[0]>0)out=new ClientboundSectionBlocksUpdatePacket(section[0],dest);
       }else if(msg instanceof ClientboundSoundPacket packet&&packet.getSound().value().location().toString().contains("note_block")){
        getLogger().info("CIM WIRE authentic note sound "+packet.getSound().value().location()+" xyz="+packet.getX()+","+packet.getY()+","+packet.getZ()+" pitch="+packet.getPitch()+" volume="+packet.getVolume());
       }else if(msg instanceof ClientboundBlockEventPacket packet&&packet.getBlock()==net.minecraft.world.level.block.Blocks.NOTE_BLOCK){
        getLogger().info("CIM WIRE native note event "+packet.getPos()+" data="+packet.getB0()+","+packet.getB1());
       }
      }catch(Exception|LinkageError failure){getLogger().severe("CIM WIRE REFUSED "+failure);out=msg;}
      ctx.write(out,promise);
     }
    });
    getLogger().info("CIM WIRE outbound installed");
   });
   Bukkit.getScheduler().runTaskLater(this,()->{
    if(!p.isOnline())return;
    if(p.isDead())p.spigot().respawn();
    p.setGameMode(GameMode.SURVIVAL);
    p.teleport(new Location(fixture,132.5,100,133.2,180,25));
   },20L);
 }
 @EventHandler public void note(NotePlayEvent e){
  getLogger().info("CIM NATIVE NOTE event "+e.getBlock().getLocation()+" state="+e.getBlock().getBlockData().getAsString()+" instrument="+e.getInstrument()+" pitchId="+e.getNote().getId());
 }
 @Override public boolean onCommand(org.bukkit.command.CommandSender sender,org.bukkit.command.Command c,String label,String[] args){
  if(!(sender instanceof org.bukkit.command.ConsoleCommandSender||sender instanceof org.bukkit.command.RemoteConsoleCommandSender))return false;
  if(args.length!=1)return false;
  switch(args[0]){
   case "inspect"->sender.sendMessage("CIM WIRE server state barrier="+get(MARK)+" note="+get(NOTE)+" note2="+get(NOTE2));
   case "redstone"->{ fixture.getBlockAt(133,100,130).setType(Material.REDSTONE_BLOCK,true);sender.sendMessage("CIM WIRE redstone placed");}
   case "clear"->{fixture.getBlockAt(133,100,130).setType(Material.AIR,true);sender.sendMessage("CIM WIRE redstone cleared");}
   case "reset"->{set(NOTE,ALIAS_SPEC);set(NOTE2,ESCAPE_SPEC);sender.sendMessage("CIM WIRE real notes reset");}
   case "revoke"->{certified=false;var p=Bukkit.getPlayerExact("cimviewer");if(p!=null)p.sendBlockChange(new Location(fixture,130,100,130),Bukkit.createBlockData("minecraft:barrier"));sender.sendMessage("CIM WIRE test certificate revoked");}
   default->{return false;}
  }return true;
 }
}
