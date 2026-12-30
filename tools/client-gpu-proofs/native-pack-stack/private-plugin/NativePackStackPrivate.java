import java.nio.charset.StandardCharsets;
import java.util.*;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.player.*;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.command.*;

public class NativePackStackPrivate extends JavaPlugin implements Listener,CommandExecutor{
 static final String BASE="e772b5c95217387f134486b6473bcfeac557bed8",OVER="88d7a906b3ba6e35834b7fe5aae66c9ca2c73809";
 static final UUID BASE_ID=UUID.nameUUIDFromBytes(("cim-audio:"+BASE).getBytes(StandardCharsets.UTF_8));
 final Map<UUID,Viewer> viewers=new HashMap<>();
 enum Stage {OFFERED,ACCEPTED,DOWNLOADED,LOADED,FAILED}
 static class Viewer {Stage base=Stage.OFFERED,overlay=Stage.OFFERED;UUID overlayId;int count;boolean baseOffered;}
 public void onEnable(){if(!Boolean.getBoolean("cim.privatePackStackFixture")){getServer().getPluginManager().disablePlugin(this);return;}getServer().getPluginManager().registerEvents(this,this);getCommand("cimpackqa").setExecutor(this);getLogger().info("CIM_PACK_STACK_READY");}
 @EventHandler public void join(PlayerJoinEvent e){Player p=e.getPlayer();var v=new Viewer();viewers.put(p.getUniqueId(),v);Bukkit.getScheduler().runTaskLater(this,()->{
  if(!p.isOnline()||viewers.get(p.getUniqueId())!=v)return;v.baseOffered=true;
  p.setResourcePack(BASE_ID,"http://127.0.0.1:25594/base.zip",HexFormat.of().parseHex(BASE),(String)null,true);
  getLogger().info("CIM_PACK_BASE_OFFER "+BASE_ID+" "+BASE);
 },10);}
 @EventHandler public void quit(PlayerQuitEvent e){viewers.remove(e.getPlayer().getUniqueId());}
 static Stage advance(Stage before,PlayerResourcePackStatusEvent.Status s){
  return switch(s.name()){
    case "ACCEPTED"->before==Stage.OFFERED?Stage.ACCEPTED:before;
    case "DOWNLOADED"->before==Stage.ACCEPTED?Stage.DOWNLOADED:before;
    case "SUCCESSFULLY_LOADED"->before==Stage.ACCEPTED||before==Stage.DOWNLOADED||before==Stage.LOADED?Stage.LOADED:before;
    case "DECLINED","FAILED_DOWNLOAD","INVALID_URL","FAILED_RELOAD","DISCARDED"->Stage.FAILED;
    default->before;
  };
 }
 void offer(Player p,Viewer v){if(v.base!=Stage.LOADED)throw new IllegalStateException("base not loaded");v.count++;
  v.overlayId=UUID.nameUUIDFromBytes(("cim-particle-overlay:"+OVER+":"+p.getUniqueId()+":"+v.count+":"+UUID.randomUUID()).getBytes(StandardCharsets.UTF_8));
  v.overlay=Stage.OFFERED;p.addResourcePack(v.overlayId,"http://127.0.0.1:25594/overlay.zip",HexFormat.of().parseHex(OVER),(String)null,false);
  getLogger().info("CIM_PACK_OVERLAY_OFFER "+v.count+" "+v.overlayId+" "+OVER);
 }
 @EventHandler public void status(PlayerResourcePackStatusEvent e){
  Player p=e.getPlayer();Viewer v=viewers.get(p.getUniqueId());if(v==null||!v.baseOffered)return;
  getLogger().info("CIM_PACK_NATIVE_STATUS id="+e.getID()+" stage="+e.getStatus()+" generic="+p.getResourcePackStatus());
  if(e.getID().equals(BASE_ID)){
   Stage prior=v.base;v.base=advance(v.base,e.getStatus());if(v.base==Stage.LOADED&&prior!=Stage.LOADED){getLogger().info("CIM_PACK_BASE_ACTUAL_LOADED "+BASE_ID);Bukkit.getScheduler().runTaskLater(this,()->{if(p.isOnline()&&viewers.get(p.getUniqueId())==v&&v.base==Stage.LOADED&&v.count==0)offer(p,v);},10);}
   if(v.base==Stage.FAILED){v.overlay=Stage.FAILED;getLogger().warning("CIM_PACK_BASE_FAILED no overlay eligibility");}
  }else if(v.overlayId!=null&&v.overlayId.equals(e.getID())&&v.base==Stage.LOADED){
    v.overlay=advance(v.overlay,e.getStatus());if(v.overlay==Stage.LOADED)getLogger().info("CIM_PACK_BOTH_ACTUAL_LOADED count="+v.count+" base="+BASE_ID+" overlay="+v.overlayId);
    if(v.overlay==Stage.FAILED)getLogger().info("CIM_PACK_LEGACY_RETAINED overlay="+v.overlayId+" base="+BASE_ID);
  }
 }
 public boolean onCommand(CommandSender s,Command c,String l,String[] a){
  if(!(s instanceof ConsoleCommandSender)||a.length!=2)return false;Player p=Bukkit.getPlayerExact(a[1]);if(p==null)return false;Viewer v=viewers.get(p.getUniqueId());if(v==null||v.base!=Stage.LOADED)return false;
  if(a[0].equals("pop")&&v.overlay==Stage.LOADED){UUID id=v.overlayId;p.removeResourcePack(id);v.overlay=Stage.FAILED;getLogger().info("CIM_PACK_SPECIFIC_POP "+id+" legacy="+(v.base==Stage.LOADED));return true;}
  if(a[0].equals("readd")&&v.overlay==Stage.FAILED){offer(p,v);return true;}
  return false;
 }
}
