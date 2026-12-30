package dev.cim.f2v;
import org.bukkit.Bukkit;import org.bukkit.plugin.Plugin;import org.bukkit.event.*;import org.bukkit.event.player.PlayerQuitEvent;import org.bukkit.entity.Player;import org.bukkit.event.player.PlayerResourcePackStatusEvent;import org.bukkit.event.player.PlayerResourcePackStatusEvent.Status;import java.nio.charset.StandardCharsets;import java.lang.ref.WeakReference;import java.util.*;
/** Exact combined release pack receipt for a single normal join offer.
 * No set/add/removeResourcePack call anywhere in this ledger. Raw updates
 * must only be native map packets after this connection's pack loaded. */
final class NativePackSingleLedger {
 static final String PACK="532930f59497ef3a20a0ae2eeb3abab9d0c79856";
 static final UUID ID=UUID.nameUUIDFromBytes(("cim-audio:"+PACK).getBytes(StandardCharsets.UTF_8));
 private record Viewer(WeakReference<Player> player,PackHttp pack,Status status){}
 private static final Map<UUID,Viewer> viewers=new HashMap<>();private static Plugin owner;
 static void offered(Plugin plugin,Player p,PackHttp pack){
  if(!Bukkit.isPrimaryThread())return;
  viewers.remove(p.getUniqueId());
  if(!Boolean.getBoolean("cim.rawRendererSinglePackEnabled")||!PACK.equals(pack.sha1())||!ID.toString().equals(System.getProperty("cim.nativeCarrierAudio.ready")))return;
  if(owner!=plugin){viewers.clear();owner=plugin;Bukkit.getPluginManager().registerEvents(new Listener(){@EventHandler public void quitEvent(PlayerQuitEvent e){quit(e.getPlayer());}},plugin);}
  viewers.put(p.getUniqueId(),new Viewer(new WeakReference<>(p),pack,null));
 }
 static void status(PlayerResourcePackStatusEvent e){
  if(!Bukkit.isPrimaryThread())return;Player p=e.getPlayer();var v=viewers.get(p.getUniqueId());
  if(v==null||v.player.get()!=p||!ID.equals(e.getID())||!PACK.equals(v.pack.sha1()))return;
  Status next=advance(v.status,e.getStatus());viewers.put(p.getUniqueId(),new Viewer(v.player,v.pack,next));
 }
 static Status advance(Status before,Status next){
  if(next==Status.ACCEPTED)return before==null?next:before;
  if(next==Status.DOWNLOADED)return before==Status.ACCEPTED?next:before;
  if(next==Status.SUCCESSFULLY_LOADED)return before==Status.ACCEPTED||before==Status.DOWNLOADED||before==Status.SUCCESSFULLY_LOADED?next:before;
  return next;
 }
 static boolean rawReady(Player p){
  if(!Bukkit.isPrimaryThread()||!Boolean.getBoolean("cim.rawRendererSinglePackEnabled"))return false;
  Viewer v=viewers.get(p.getUniqueId());return v!=null&&v.player.get()==p&&p.isOnline()&&PACK.equals(v.pack.sha1())&&v.status==Status.SUCCESSFULLY_LOADED;
 }
 static void quit(Player p){if(Bukkit.isPrimaryThread()){var v=viewers.get(p.getUniqueId());if(v!=null&&v.player.get()==p)viewers.remove(p.getUniqueId());}}
 static void stop(Plugin plugin){if(Bukkit.isPrimaryThread()&&owner==plugin){viewers.clear();owner=null;}}
}
