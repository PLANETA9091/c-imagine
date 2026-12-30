package dev.cim.f2v;
import com.sun.net.httpserver.*;
import org.bukkit.*;
import org.bukkit.event.server.ServerCommandEvent;
import org.bukkit.plugin.Plugin;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
/** Private fixture-only loopback control. Never enabled on an owner server.
 * Explicit command allowlist, random local token, actual main-thread dispatch.
 * Avoids the launcher's RCON fallback binding race. */
final class NativeRawTrialConsole implements AutoCloseable{
 private static NativeRawTrialConsole instance;
 private final HttpServer server;private final Plugin plugin;private final byte[] token;
 private final ExecutorService executor;
 private static final Set<String> ALLOWED=Set.of("cimqa arch palette start","cimqa arch palette status","cimqa arch extra","cimqa arch cimactor casinghit 0","cimqa arch cimactor casinghit 1","cimqa arch cimactor casinghit 2","cimqa arch cimactor casinghit 3","cimqa arch cimactor casinghit 4","cimqa arch cimactor casinghit 5","cimqa arch cimactor casinghit 6","cimqa arch cimviewer survival","cimqa arch cimviewer inventory","cimqa arch cimviewer kit","cimqa arch cimviewer panelhit 0","cimqa arch cimviewer panelhit 1","cimqa arch cimviewer casinghit 0","cimqa arch cimviewer casinghit 1","cimqa arch cimviewer casinghit 2","cimqa arch cimviewer casinghit 3","cimqa arch cimviewer casinghit 4","cimqa arch cimviewer casinghit 5","cimqa arch cimviewer casinghit 6","cimqa arch cimactor panelhit 0","cimqa arch cimactor panelhit 1","cimqa arch cimactor survival","cimqa arch cimactor inventory","cimqa arch cimactor kit","cimqa arch cimactor hide","cimqa arch setup","cimqa arch stats","cimqa arch cimviewer observer","cimqa arch cimactor observer","cimqa arch cimviewer casing 0","cimqa arch cimviewer casing 1","cimqa arch cimviewer casing 2","cimqa arch cimviewer casing 3","cimqa arch cimviewer casing 4","cimqa arch cimviewer casing 5","cimqa arch cimviewer casing 6","cimqa arch cimviewer panel 0","cimqa arch cimviewer panel 1","cimqa arch cimactor casing 0","cimqa arch cimactor casing 1","cimqa arch cimactor casing 2","cimqa arch cimactor casing 3","cimqa arch cimactor casing 4","cimqa arch cimactor casing 5","cimqa arch cimactor casing 6","cimqa arch cimactor panel 0","cimqa arch cimactor panel 1","cimqa interaction_columns on","cimqa interaction_columns off","cimqa collision_speed on","cimqa collision_speed off","cimqa collision_state","forceload add -2 -2 9 9","cimqa fixture_loaded","cimqa election on","cimqa election off","cimqa face_status","cimqa faces on","cimqa faces off","fill 10 99 0 29 99 0 minecraft:stone", "setblock 19 99 0 minecraft:stone","setblock 28 99 0 minecraft:stone","tp cimviewer 19.5 100 0.5 90 3.6","tp cimviewer 2.5 100 -18.5 0 3.6","setblock 2 99 -19 minecraft:stone","setblock -14 99 9 minecraft:stone","tp cimactor -13.5 100 9.5 0 0","tp cimviewer 28.5 100 0.5 90 2.4","gamemode creative cimactor","tp cimactor 3.5 100 0.5 90 24.1","clear cimactor","cim give cimactor create:copycat_panel 2","cim give cimactor create:andesite_casing 2",
 "gamerule minecraft:advance_time false","time set noon","weather clear",
 "gamemode creative cimviewer","tp cimviewer 3.5 100 0.5 90 24.1","tp cimviewer 6.5 100 0.5 90 24.1","tp cimviewer 2.5 100 -1.5 0 29.3","tp cimviewer 2.5 100 2.5 180 29.3","tp cimviewer -0.5 100 0.5 270 20.5","tp cimviewer 4.5 100 2.5 135 21.6","tp cimviewer 4.5 100 -1.5 45 21.6","tp cimviewer 512.5 100 512.5 90 24.1","setblock 0 101 0 minecraft:note_block[instrument=harp,note=0,powered=true]",
 "fill -2 94 -2 9 105 9 minecraft:air","fill -2 99 -2 9 99 9 minecraft:stone",
 "setblock 0 100 0 minecraft:stone","clear cimviewer","cim give cimviewer create:andesite_casing 2",
 "cim give cimviewer create:copycat_panel 2","cim give cimviewer create:cut_calcite_bricks 2","cim give cimviewer create:cut_andesite_bricks 2","cimrawqa cimviewer 0 96 0");
 private NativeRawTrialConsole(Plugin p,Path root,int port)throws IOException{
  plugin=p;if(!Files.isRegularFile(root.resolve("cim-private-embedded-raw-trial")))throw new IOException("missing private fixture marker");
  String secret=Files.readString(root.resolve("cim-private-qa-token")).strip();
  if(secret.length()!=64||!secret.matches("[0-9a-f]+"))throw new IOException("missing private token");
  token=("Bearer "+secret).getBytes(StandardCharsets.UTF_8);
  server=HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"),port),2);
  executor=Executors.newSingleThreadExecutor(r->{var t=new Thread(r,"cim-raw-private-qa");t.setDaemon(true);return t;});
  server.setExecutor(executor);server.createContext("/qa",this::handle);server.start();
 }
 static void start(Plugin p){
  if(instance!=null||!Boolean.getBoolean("cim.rawRendererPrivateTrial")||!Boolean.getBoolean("cim.rawTrialPrivateConsole"))return;
  try{instance=new NativeRawTrialConsole(p,Path.of(System.getProperty("user.dir")),Integer.getInteger("cim.rawTrialPrivateConsolePort",25581));p.getLogger().info("CIM_RAW_TRIAL_PRIVATE_CONSOLE_READY loopback-only");}
  catch(Exception e){p.getLogger().warning("CIM_RAW_TRIAL_PRIVATE_CONSOLE_REFUSED "+e);}
 }
 static void stop(Plugin p){if(instance!=null&&instance.plugin==p){instance.close();instance=null;}}
 private void handle(HttpExchange exchange)throws IOException{
  try(exchange){
   String auth=Objects.toString(exchange.getRequestHeaders().getFirst("Authorization"),"");
   if(!"POST".equals(exchange.getRequestMethod())||!MessageDigest.isEqual(token,auth.getBytes(StandardCharsets.UTF_8))){send(exchange,403,"forbidden");return;}
   byte[] body=exchange.getRequestBody().readNBytes(513);if(body.length>512){send(exchange,400,"request too long");return;}
   String command=new String(body,StandardCharsets.UTF_8).strip();
   if(!command.equals("list")&&!command.equals("execute if block 1 100 0 minecraft:barrier")&&!ALLOWED.contains(command)){send(exchange,403,"command not in private fixture allowlist");return;}
   try{String result=Bukkit.getScheduler().callSyncMethod(plugin,()->run(command)).get(8,TimeUnit.SECONDS);send(exchange,200,result);}
   catch(Exception failure){send(exchange,503,"fixture main thread unavailable");}
  }
 }
 private String run(String command){
  if(command.equals("cimqa arch palette start")||command.equals("cimqa arch palette status"))return NativeLightPaletteProbe.run(plugin,command.endsWith("start"));
  if(command.startsWith("cimqa arch "))return ArchFixture.command(plugin,command.substring("cimqa arch ".length()));
  if(command.equals("cimqa collision_state"))return ShulkerCollisionProbe.run();
  if(command.equals("cimqa interaction_columns on")||command.equals("cimqa interaction_columns off")){if(Bukkit.getPort()!=25580||!Boolean.getBoolean("cim.rawRendererPrivateTrial"))return "Columns refused";System.setProperty("cim.interactionColumnTrial",Boolean.toString(command.endsWith("on")));return "Columns changed";}
  if(command.equals("cimqa collision_speed on")||command.equals("cimqa collision_speed off")){if(Bukkit.getPort()!=25580||!Boolean.getBoolean("cim.rawRendererPrivateTrial"))return "Speed refused";System.setProperty("cim.shulkerPlacementSpeedTrial",Boolean.toString(command.endsWith("on")));return "Speed changed";}
  if(command.equals("cimqa faces on")||command.equals("cimqa faces off"))return NativeFarPacketMapRelay.setFacesForPrivateViewer(command.endsWith("on"))?"Face route changed":"Face route refused";
  if(command.equals("cimqa face_status"))return NativeFarPacketMapRelay.privateFaceStatus();
  if(command.equals("cimqa election on")||command.equals("cimqa election off"))return NativeFarPacketMapRelay.setElectionForPrivateViewer(command.endsWith("on"))?"Election changed":"Election refused";
  if(command.equals("cimqa fixture_loaded")){var w=Bukkit.getWorld("RawTrialWorld");if(w==null)return "Fixture not loaded";for(int x=-1;x<=0;x++)for(int z=-1;z<=0;z++)if(!w.isChunkLoaded(x,z))return "Fixture not loaded";return "Fixture loaded";}
  if(command.equals("list")){return "There are "+Bukkit.getOnlinePlayers().size()+" of a max of "+Bukkit.getMaxPlayers()+" players online: "+String.join(",",Bukkit.getOnlinePlayers().stream().map(p->p.getName()).toList());}
  if(command.equals("execute if block 1 100 0 minecraft:barrier")){var w=Bukkit.getWorld("RawTrialWorld");return w!=null&&w.getBlockAt(1,100,0).getType()==Material.BARRIER?"Test passed":"Test failed";}
  var sender=Bukkit.getConsoleSender();var event=new ServerCommandEvent(sender,command);Bukkit.getPluginManager().callEvent(event);
  if(event.isCancelled())return "accepted private event";
  return Bukkit.dispatchCommand(sender,event.getCommand())?"accepted command":"command refused";
 }
 private static void send(HttpExchange e,int status,String message)throws IOException{byte[] body=message.getBytes(StandardCharsets.UTF_8);e.sendResponseHeaders(status,body.length);e.getResponseBody().write(body);}
 public void close(){server.stop(0);executor.shutdownNow();}
}
