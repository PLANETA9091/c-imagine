package dev.cim.f2v;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.player.*;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.protocol.game.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.NoteBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import io.netty.channel.*;
import it.unimi.dsi.fastutil.shorts.Short2ObjectOpenHashMap;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
/** Private native-mesh lane. Exact immutable full-cube source models only.
 * Transmits native block-state IDs, not generated geometry/color.
 * Physical original source carriers and all gameplay remain authoritative.
 * Only actual private registered viewer; chunk rejoin/wider allocator NOT qualified. */
final class NativeStaticProjectionTrial implements Listener {
 private static NativeStaticProjectionTrial instance;
 private final Plugin plugin;private final OwnerRawContextGate gate;
 private final Map<Long,BlockState> projection=new ConcurrentHashMap<>();
 private final Map<Long,UUID> hidden=new HashMap<>();
 private Player viewer;
 private static final String HANDLER="cim-native-static-private";
 private static BlockState reserved(NoteBlockInstrument instrument){
  return Blocks.NOTE_BLOCK.defaultBlockState().setValue(NoteBlock.INSTRUMENT,instrument).setValue(NoteBlock.NOTE,0).setValue(NoteBlock.POWERED,true);
 }
 private final BlockState calcite=reserved(NoteBlockInstrument.HARP),andesite=reserved(NoteBlockInstrument.BASS);
 private NativeStaticProjectionTrial(Plugin p,OwnerRawContextGate g){plugin=p;gate=g;}
 static void start(Plugin p,OwnerRawContextGate g){
  if(instance!=null||!Boolean.getBoolean("cim.rawRendererPrivateTrial")||!Boolean.getBoolean("cim.nativeStaticPrivateTrial"))return;
  instance=new NativeStaticProjectionTrial(p,g);Bukkit.getPluginManager().registerEvents(instance,p);
  p.getLogger().info("CIM_NATIVE_STATIC_PRIVATE_READY");
 }
 static void stop(Plugin p){if(instance==null||instance.plugin!=p)return;instance.detach();instance=null;}
 private boolean qualified(Player p){return p!=null&&p.isOnline()&&p.getName().equals("cimviewer")&&p.getWorld().getName().equals("RawTrialWorld")&&NativePackSingleLedger.rawReady(p);}
 @EventHandler public void join(PlayerJoinEvent e){
  Player p=e.getPlayer();if(!p.getName().equals("cimviewer")||!p.getWorld().getName().equals("RawTrialWorld"))return;
  viewer=p;var level=((CraftPlayer)p).getHandle().level();
  var chunks=new NativeStaticChunkSnapshot(level.palettedContainerFactory(),level.getMinSectionY(),level.getSectionsCount(),calcite,andesite);
  Channel channel=((CraftPlayer)p).getHandle().connection.connection.channel;
  channel.eventLoop().execute(()->{if(channel.pipeline().get(HANDLER)==null)channel.pipeline().addBefore("packet_handler",HANDLER,new ChannelDuplexHandler(){
   @Override public void write(ChannelHandlerContext context,Object msg,ChannelPromise promise)throws Exception{
    if(msg instanceof ClientboundLevelChunkWithLightPacket chunk){
     try {var result=chunks.project(chunk,Map.copyOf(projection));msg=result.packet();
      if(result.sections()>0)plugin.getLogger().info("CIM_NATIVE_STATIC_CHUNK_SNAPSHOT chunk="+chunk.x()+","+chunk.z()+" sections="+result.sections()+" projected="+result.projected()+" ordinaryNotes="+result.ordinaryNotes());
     } catch(RuntimeException e){plugin.getLogger().warning("CIM_NATIVE_STATIC_CHUNK_REFUSED "+e);throw e;}
    }
    else if(msg instanceof ClientboundBlockUpdatePacket b){BlockState st=project(b.getPos(),b.getBlockState());if(st!=b.getBlockState())msg=new ClientboundBlockUpdatePacket(b.getPos(),st);}
    else if(msg instanceof ClientboundSectionBlocksUpdatePacket section){
     Short2ObjectOpenHashMap<BlockState> states=new Short2ObjectOpenHashMap<>();SectionPos[] sp={null};boolean[] changes={false};
     section.runUpdates((pos,st)->{if(sp[0]==null)sp[0]=SectionPos.of(pos);BlockState s=project(pos,st);changes[0]|=s!=st;states.put(SectionPos.sectionRelativePos(pos),s);});
     if(changes[0]&&sp[0]!=null)msg=new ClientboundSectionBlocksUpdatePacket(sp[0],states);
    }
    super.write(context,msg,promise);
   }
  });});
 }
 private BlockState project(BlockPos pos,BlockState real){
  var st=projection.get(pos.asLong());
  if(st!=null&&real.is(Blocks.BARRIER))return st;
  // Actual non-project-owned powered note state renders its ordinary model.
  if(st==null&&(real==calcite||real==andesite))return real.setValue(NoteBlock.POWERED,false);
  return real;
 }
 @EventHandler public void quit(PlayerQuitEvent e){if(viewer==e.getPlayer())detach();}
 private void detach(){
  Player p=viewer;projection.clear();hidden.clear();viewer=null;
  if(p!=null){Channel c=((CraftPlayer)p).getHandle().connection.connection.channel;c.eventLoop().execute(()->{if(c.pipeline().get(HANDLER)!=null)c.pipeline().remove(HANDLER);});}
 }
 private static boolean fullSource(LiveBridge.Placement p){
  if(p.collision()==null||p.collision().size()!=1)return false;var b=p.collision().getFirst();
  return b.getMinX()==0&&b.getMinY()==0&&b.getMinZ()==0&&b.getMaxX()==1&&b.getMaxY()==1&&b.getMaxZ()==1;
 }
 static void accepted(Block clicked,LiveBridge.UseOn r,boolean placed){
  var trial=instance;if(trial==null||!placed||r.state().error()!=null||!trial.qualified(trial.viewer)||trial.viewer.getWorld()!=clicked.getWorld())return;
  for(var p:r.placements())try{trial.place(clicked.getWorld(),p);}catch(RuntimeException refused){trial.plugin.getLogger().warning("CIM_NATIVE_STATIC_REFUSED "+refused);}
 }
 private void place(World world,LiveBridge.Placement p){
  BlockState fake=p.id().equals("create:cut_calcite_bricks")?calcite:p.id().equals("create:cut_andesite_bricks")?andesite:null;if(fake==null)return;
  var cert=gate.source(p.state());if(cert==null||!cert.full()||cert.copycat()||!fullSource(p))throw new IllegalStateException("unknown original static full geometry");
  Block at=world.getBlockAt(p.x(),p.y(),p.z());if(at.getType()!=Material.BARRIER||!p.id().equals(DisplayCarriers.idAt(at))||!p.state().equals(LiveBridge.placedState(plugin,at)))throw new IllegalStateException("actual accepted carrier identity");
  String suffix=p.x()+"_"+p.y()+"_"+p.z();String id=at.getChunk().getPersistentDataContainer().get(new NamespacedKey("cim","disp_"+suffix),PersistentDataType.STRING);
  if(id==null||!id.startsWith(p.id()+"|"))throw new IllegalStateException("missing actual display marker");
  UUID uuid=UUID.fromString(id.substring(id.indexOf('|')+1));Entity display=Bukkit.getEntity(uuid);
  if(!(display instanceof ItemDisplay)||!display.isValid()||!viewer.canSee(display))throw new IllegalStateException("actual display not tracked");
  var blockPos=new BlockPos(p.x(),p.y(),p.z());
  projection.put(blockPos.asLong(),fake);hidden.put(blockPos.asLong(),uuid);
  var c=((CraftPlayer)viewer).getHandle().connection;c.send(new ClientboundBundlePacket(List.of(new ClientboundBlockUpdatePacket(blockPos,fake),new ClientboundRemoveEntitiesPacket(display.getEntityId()))));viewer.hideEntity(plugin,display);
  plugin.getLogger().info("CIM_NATIVE_STATIC_ACTUAL_PLACE "+p.id()+" at="+blockPos+" state="+net.minecraft.world.level.block.Block.getId(fake)+" sentMs="+System.currentTimeMillis()+" physical="+at.getType());
 }
 static void removed(Block b,boolean accepted){
  var trial=instance;if(trial==null||!accepted||!trial.qualified(trial.viewer)||b.getWorld()!=trial.viewer.getWorld())return;
  var pos=new BlockPos(b.getX(),b.getY(),b.getZ());if(!trial.projection.containsKey(pos.asLong()))return;
  Bukkit.getScheduler().runTask(trial.plugin,()->{if(!trial.qualified(trial.viewer)||!b.getType().isAir())return;trial.projection.remove(pos.asLong());trial.hidden.remove(pos.asLong());
   ((CraftPlayer)trial.viewer).getHandle().connection.send(new ClientboundBlockUpdatePacket(pos,Blocks.AIR.defaultBlockState()));
   trial.plugin.getLogger().info("CIM_NATIVE_STATIC_ACTUAL_REMOVE at="+pos+" sentMs="+System.currentTimeMillis()+" physical="+b.getType());
  });
 }
}
