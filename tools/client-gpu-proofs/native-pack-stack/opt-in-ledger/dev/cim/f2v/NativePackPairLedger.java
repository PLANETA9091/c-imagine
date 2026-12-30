package dev.cim.f2v;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.lang.ref.WeakReference;
import java.util.*;
import java.util.zip.ZipFile;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.player.*;
import org.bukkit.plugin.Plugin;
import org.bukkit.event.player.PlayerResourcePackStatusEvent.Status;

/** Opt-in separately identified native raw renderer pack. Base V54 stays
 * exact, and existing receipts remain base-bound. No world/renderer activation
 * occurs here; the raw receiver must independently require rawReady. */
final class NativePackPairLedger {
    static final String BASE="e772b5c95217387f134486b6473bcfeac557bed8";
    static final UUID BASE_ID=UUID.nameUUIDFromBytes(("cim-audio:"+BASE).getBytes(StandardCharsets.UTF_8));
    private static final Map<UUID,Viewer> viewers=new HashMap<>();
    private static Plugin owner;
    private static Overlay active;
    private record Overlay(PackHttp base,String hash,String url,String path){}
    private static class Viewer {
        final WeakReference<Player> player;
        Status baseStatus;
        UUID overlayId;
        Status overlayStatus;
        boolean offerPending;
        Viewer(Player p){player=new WeakReference<>(p);}
    }
    private static Viewer current(Player p){Viewer v=viewers.get(p.getUniqueId());return v!=null&&v.player.get()==p&&p.isOnline()?v:null;}
    static Status baseStatus(Player p){Viewer v=current(p);return v==null?vLegacy(p):v.baseStatus;}
    private static Status vLegacy(Player p){return p.getResourcePackStatus();}
    static boolean rawReady(Player p){Viewer v=current(p);return v!=null&&v.baseStatus==Status.SUCCESSFULLY_LOADED&&v.overlayStatus==Status.SUCCESSFULLY_LOADED&&active!=null;}
    static void baseOffered(Plugin plugin,Player p,PackHttp base){
        if(!Boolean.getBoolean("cim.rawRendererOverlayEnabled")||!BASE.equals(base.sha1())||!BASE_ID.toString().equals(System.getProperty("cim.nativeCarrierAudio.ready")))return;
        if(!Bukkit.isPrimaryThread())return;
        try{
            if(owner!=plugin||active==null||active.base!=base){
                stop(plugin);
                active=prepare(base);
                owner=plugin;Bukkit.getPluginManager().registerEvents(new Listener(){
                    @EventHandler public void quit(PlayerQuitEvent e){viewers.remove(e.getPlayer().getUniqueId());}
                },plugin);
            }
            // Existing exact base offer already happened. A reoffer resets
            // optional overlay, with new ID and current connection identity.
            Viewer old=current(p);if(old!=null&&old.overlayId!=null)p.removeResourcePack(old.overlayId);
            viewers.put(p.getUniqueId(),new Viewer(p));
        }catch(Exception|LinkageError failure){
            plugin.getLogger().warning("[cim-overlay] optional raw overlay refused: "+failure);
            // Old native base offer already went through. Never stop base HTTP.
        }
    }
    private static Overlay prepare(PackHttp base)throws Exception{
        String expected=System.getProperty("cim.rawRendererOverlayVerifiedSha1",""),path=System.getProperty("cim.rawRendererOverlayPath","");
        if(!expected.matches("[0-9a-f]{40}")||path.isBlank())throw new IllegalArgumentException("exact certified overlay SHA/path missing");
        Path file=Path.of(path);long size=Files.size(file);if(size<1||size>8*1024*1024)throw new IllegalArgumentException("overlay extent");
        // Both ZIP paths and content are bounded and exact. No owner world files.
        try(var zip=new ZipFile(file.toFile())){
            if(zip.getEntry("pack.mcmeta")==null||zip.size()>1024)throw new IllegalArgumentException("overlay zip envelope");
            var paths=new HashSet<String>();
            for(var i=zip.entries();i.hasMoreElements();){var e=i.nextElement();String n=e.getName();
                if(!paths.add(n)||(!n.equals("pack.mcmeta")&&!n.startsWith("assets/"))||n.contains("..")||n.contains("\\")||e.getSize()<0||e.getSize()>8*1024*1024)throw new IllegalArgumentException("overlay zip path/extent");
            }
        }
        byte[] bytes=Files.readAllBytes(file);String actual=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(bytes));if(!actual.equals(expected)||bytes.length!=size)throw new IllegalArgumentException("overlay bytes not certified");
        String endpoint="/cim-raw-overlay-"+actual+".zip";
        URI original=URI.create(base.url());if(original.getHost()==null||original.getUserInfo()!=null||original.getQuery()!=null||original.getFragment()!=null||!original.getPath().equals(PackHttp.PACK_PATH))throw new IllegalArgumentException("overlay URL scope");
        URI url=original.resolve(endpoint);
        // Same immutable already-owned HTTP listener; no optional unrelated port.
        base.rawOverlayHttpServer().createContext(endpoint,exchange->{
            try{if(!exchange.getRequestURI().getPath().equals(endpoint)){exchange.sendResponseHeaders(404,-1);return;}
                String method=exchange.getRequestMethod();if(!method.equals("GET")&&!method.equals("HEAD")){exchange.sendResponseHeaders(405,-1);return;}
                exchange.getResponseHeaders().set("Content-Type","application/zip");exchange.getResponseHeaders().set("Content-Length",Integer.toString(bytes.length));
                if(method.equals("HEAD")){exchange.sendResponseHeaders(200,-1);return;}
                exchange.sendResponseHeaders(200,bytes.length);try(var out=exchange.getResponseBody()){out.write(bytes);}
            }finally{exchange.close();}
        });return new Overlay(base,actual,url.toString(),endpoint);
    }
    static void onStatus(PlayerResourcePackStatusEvent event){
        Player p=event.getPlayer();Viewer v=current(p);if(v==null||active==null||owner==null||!Bukkit.isPrimaryThread())return;
        Status next=event.getStatus();if(BASE_ID.equals(event.getID())){
            Status previous=v.baseStatus;v.baseStatus=advance(v.baseStatus,next);
            if(v.baseStatus==Status.SUCCESSFULLY_LOADED&&previous!=Status.SUCCESSFULLY_LOADED&&!v.offerPending&&v.overlayId==null){
                v.offerPending=true;Bukkit.getScheduler().runTask(owner,()->{
                    if(active==null||current(p)!=v||v.baseStatus!=Status.SUCCESSFULLY_LOADED){v.offerPending=false;return;}
                    v.offerPending=false;v.overlayId=UUID.nameUUIDFromBytes(("cim-raw-overlay:"+active.hash+":"+p.getUniqueId()+":"+UUID.randomUUID()).getBytes(StandardCharsets.UTF_8));v.overlayStatus=null;
                    p.addResourcePack(v.overlayId,active.url,HexFormat.of().parseHex(active.hash),(String)null,false);
                    owner.getLogger().info("[cim-overlay] offered separately "+active.hash+" id="+v.overlayId);
                });
            }else if(failed(v.baseStatus)){invalidateOverlay(p);}
        }else if(v.overlayId!=null&&v.overlayId.equals(event.getID())&&v.baseStatus==Status.SUCCESSFULLY_LOADED){
            v.overlayStatus=advance(v.overlayStatus,next);
            if(v.overlayStatus==Status.SUCCESSFULLY_LOADED)owner.getLogger().info("[cim-overlay] raw pack pair loaded id="+v.overlayId);
        }
    }
    static void invalidateOverlay(Player p){
        Viewer v=current(p);if(v==null)return;UUID overlay=v.overlayId;v.offerPending=false;v.overlayId=null;v.overlayStatus=null;
        if(overlay!=null&&p.isOnline())p.removeResourcePack(overlay); // never remove unrelated/base pack
    }
    static boolean failed(Status s){return s!=null&&s!=Status.ACCEPTED&&s!=Status.DOWNLOADED&&s!=Status.SUCCESSFULLY_LOADED;}
    static Status advance(Status before,Status next){
        if(next==Status.ACCEPTED)return before==null?next:before;
        if(next==Status.DOWNLOADED)return before==Status.ACCEPTED?next:before;
        if(next==Status.SUCCESSFULLY_LOADED)return before==Status.ACCEPTED||before==Status.DOWNLOADED||before==Status.SUCCESSFULLY_LOADED?next:before;
        return next;
    }
    static void stop(Plugin plugin){
        if(owner!=null&&owner!=plugin)return;
        for(var v:List.copyOf(viewers.values())){Player p=v.player.get();if(p!=null&&p.isOnline()&&v.overlayId!=null)p.removeResourcePack(v.overlayId);}
        viewers.clear();owner=null;active=null;
    }
}
