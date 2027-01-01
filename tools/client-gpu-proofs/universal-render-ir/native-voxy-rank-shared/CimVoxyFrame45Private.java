import java.io.*;import java.util.*;import java.nio.file.*;import java.security.*;
import org.bukkit.*;import org.bukkit.command.*;import org.bukkit.entity.Player;import org.bukkit.plugin.java.JavaPlugin;import org.bukkit.craftbukkit.CraftWorld;import org.bukkit.craftbukkit.entity.CraftPlayer;
import net.minecraft.core.BlockPos;import net.minecraft.core.Direction;import net.minecraft.core.component.DataComponents;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.entity.decoration.ItemFrame;import net.minecraft.network.protocol.game.*;import net.minecraft.network.protocol.Packet;import net.minecraft.world.item.ItemStack;import net.minecraft.world.item.Items;import net.minecraft.world.level.material.MapColor;import net.minecraft.world.level.saveddata.maps.*;import net.minecraft.world.level.saveddata.maps.MapItemSavedData.MapPatch;
/** Bounded original source Voxy frame45 diagnostic. Private world only,
 * original source packed maps are uploaded unchanged; never generate LODs. */
public final class CimVoxyFrame45Private extends JavaPlugin {
 byte[] raw;Player viewer;ServerLevel level;boolean prepared,shown;List<ItemFrame> frames=new ArrayList<>();List<MapId> maps=new ArrayList<>();
 static void need(boolean b,String why)throws IOException{if(!b)throw new IOException(why);}
 static String hash(byte[] a)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(a));}
 byte[] page(int i)throws Exception{byte[] b=Arrays.copyOfRange(raw,i*16384,(i+1)*16384);need(hash(b).equals(VoxyFixturePages.SHAS[i]),"exact original source rank page");return b;}
 @Override public void onEnable(){try{
  need(Boolean.getBoolean("cim.nativeVisibleMapPrivateFixture")&&Files.exists(Path.of(".cim-combined-native-fixture"))&&Bukkit.getIp().equals("127.0.0.1")&&Bukkit.getPort()==25581,"private bounded combined fixture only");
  try(var in=getResource("voxy-frame45-rank-pages.bin")){need(in!=null,"missing source rank bank");raw=in.readAllBytes();}
  need(raw.length==9*16384&&hash(raw).equals(VoxyFixturePages.SHA),"exact private original source Voxy frame45 bank");
  for(int i=0;i<192;i++){int c=MapColor.getColorFromPackedId(VoxyFixturePages.PACKET[i]);need(c>>>24==255&&(c&0xffffff)==VoxyFixturePages.RGB[i],"actual stock native rank palette");}
  for(int i=0;i<9;i++)page(i);
  getLogger().info("CIM_VOXY_FRAME45_READY sourceLife="+VoxyFixturePages.LIFE+" maps=9 quads=333 sha="+VoxyFixturePages.SHA+" sourceOnly=true");
 }catch(Exception e){throw new IllegalStateException(e);}}
 @Override public boolean onCommand(CommandSender who,Command c,String l,String[] args){
  if(!(who instanceof ConsoleCommandSender)||args.length!=1)return true;
  try {
   Player p=Bukkit.getPlayerExact("cimviewer");need(p!=null&&Bukkit.getOnlinePlayers().size()==1,"private sole viewer");World w=p.getWorld();
   need(w.getName().equals("qa-world")&&w.getUID().toString().equals("a2435f5c-a2c9-4c1a-812f-ca6cf7dbd951"),"private actual native world identity");
   switch(args[0]){
    case "camera" -> {
     need(!prepared&&!shown,"one private source camera");
     viewer=p;level=((CraftWorld)w).getHandle();p.setGameMode(GameMode.SPECTATOR);
     int cx=257>>4,cz=101>>4;for(int x=cx-1;x<=cx+1;x++)for(int z=cz-1;z<=cz+1;z++){w.getChunkAt(x,z);w.setChunkForceLoaded(x,z,true);}
     for(var e:w.getNearbyEntities(new Location(w,257.5,64,105),4,4,4))if(e instanceof org.bukkit.entity.ItemFrame f&&f.getScoreboardTags().contains("cim_voxy_frame45_private"))e.remove();
     for(int x=255;x<=259;x++)for(int y=62;y<=66;y++)for(int z=103;z<=106;z++)w.getBlockAt(x,y,z).setType(Material.AIR,false);
     w.setGameRule(GameRule.DO_DAYLIGHT_CYCLE,false);w.setGameRule(GameRule.DO_WEATHER_CYCLE,false);w.setStorm(false);w.setThundering(false);w.setTime(6000);
     need(p.teleport(new Location(w,257.5,63.0,101.5,0f,0f)),"actual private camera teleport");
     Location eye=p.getEyeLocation();need(Math.abs(eye.getX()-257.5)<1e-5&&Math.abs(eye.getY()-64.61999988555908)<1e-5&&Math.abs(eye.getZ()-101.5)<1e-5&&eye.getYaw()==0f&&eye.getPitch()==0f,"source/target native held camera xyz and orientation");
     prepared=true;getLogger().info("CIM_VOXY_CAMERA_READY sourceOriginalFrame=45 eye="+eye+" sourceViewport=720x405 sourceFOV=70");
    }
    case "show" -> {
     need(prepared&&!shown&&p==viewer,"private source camera before show");List<Packet<? super ClientGamePacketListener>> packets=new ArrayList<>();
     packets.add(level.clockManager().createFullSyncPacket(((CraftPlayer)p).getHandle()));
     for(int i=0;i<9;i++){
      byte[] bytes=page(i);MapId id=level.getFreeMapId();var md=MapItemSavedData.createFresh(0,0,(byte)0,false,false,level.dimension());md.locked=true;md.trackingPosition=false;level.setMapData(id,md);maps.add(id);System.arraycopy(bytes,0,md.colors,0,bytes.length);md.setDirty();
      // Physical near-camera map carriers solely for target draw invocation;
      // true original Voxy section geometry/LOD coordinates are in raw page.
      BlockPos anchor=new BlockPos(256+i%3,63+i/3,105);ItemFrame f=new ItemFrame(level,anchor,Direction.NORTH);f.fixed=true;f.setInvisible(true);f.addTag("cim_voxy_frame45_private");
      var item=new ItemStack(Items.FILLED_MAP);item.set(DataComponents.MAP_ID,id);f.setItem(item,false);f.setRotation(0);frames.add(f);need(level.addFreshEntity(f),"actual native map carrier added");
      packets.add(new ClientboundMapItemDataPacket(id,(byte)0,true,Optional.empty(),Optional.of(new MapPatch(0,0,128,128,bytes))));
      getLogger().info("CIM_VOXY_MAP sourceFrame=45 slot="+i+" map="+id.id()+" frame="+f.getId()+" anchor="+anchor+" rankSha="+hash(bytes));
     }
     ((CraftPlayer)p).getHandle().connection.send(new ClientboundBundlePacket(packets));shown=true;getLogger().info("CIM_VOXY_SHOW_DONE maps=9 originalPackedQuads=333 nativeBytes="+(9*16384)+" bundle=1");
    }
    case "hide" -> {
     need(prepared&&shown&&p==viewer&&frames.size()==9&&maps.size()==9,"private exact carrier lineage");
     for(ItemFrame f:frames){need(!f.isRemoved(),"native carrier exists");f.discard();}
     shown=false;getLogger().info("CIM_VOXY_HIDE_DONE nativeFrames=9");
    }
    default -> {return false;}
   }
  }catch(Exception|LinkageError failure){getLogger().severe("CIM_VOXY_FAILED "+failure);failure.printStackTrace();}
  return true;
 }
}
