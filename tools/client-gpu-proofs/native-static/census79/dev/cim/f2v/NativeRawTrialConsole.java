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
 private static final Set<String> ALLOWED=Set.of("forceload add -2 -2 9 9","cimqa fixture_loaded","cimqa fixture_slot_air",
 "gamerule minecraft:advance_time false","time set noon","weather clear",
 "gamemode creative cimviewer","tp cimviewer 3.5 100 0.5 90 24.1","tp cimviewer 512.5 100 512.5 90 24.1","setblock 0 101 0 minecraft:note_block[instrument=harp,note=0,powered=true]",
 "fill -2 94 -2 9 105 9 minecraft:air","fill -2 99 -2 9 99 9 minecraft:stone",
 "setblock 0 100 0 minecraft:stone","clear cimviewer","cim give cimviewer create:andesite_casing 2",
 "cim give cimviewer create:copycat_panel 2","cim give cimviewer ae2:flawless_budding_quartz 2","cim give cimviewer ae2:flawed_budding_quartz 2","cim give cimviewer ae2:chipped_budding_quartz 2","cim give cimviewer ae2:damaged_budding_quartz 2","cim give cimviewer ae2:quartz_block 2","cim give cimviewer ae2:cut_quartz_block 2","cim give cimviewer ae2:smooth_quartz_block 2","cim give cimviewer ae2:quartz_bricks 2","cim give cimviewer ae2:sky_stone_block 2","cim give cimviewer ae2:smooth_sky_stone_block 2","cim give cimviewer ae2:sky_stone_brick 2","cim give cimviewer ae2:sky_stone_small_brick 2","cim give cimviewer create:zinc_ore 2","cim give cimviewer create:deepslate_zinc_ore 2","cim give cimviewer create:raw_zinc_block 2","cim give cimviewer create:zinc_block 2","cim give cimviewer create:andesite_alloy_block 2","cim give cimviewer create:brass_block 2","cim give cimviewer create:rose_quartz_tiles 2","cim give cimviewer create:small_rose_quartz_tiles 2","cim give cimviewer create:cut_granite 2","cim give cimviewer create:polished_cut_granite 2","cim give cimviewer create:cut_granite_bricks 2","cim give cimviewer create:small_granite_bricks 2","cim give cimviewer create:cut_diorite 2","cim give cimviewer create:polished_cut_diorite 2","cim give cimviewer create:cut_diorite_bricks 2","cim give cimviewer create:small_diorite_bricks 2","cim give cimviewer create:cut_andesite 2","cim give cimviewer create:polished_cut_andesite 2","cim give cimviewer create:cut_andesite_bricks 2","cim give cimviewer create:small_andesite_bricks 2","cim give cimviewer create:cut_calcite 2","cim give cimviewer create:polished_cut_calcite 2","cim give cimviewer create:cut_calcite_bricks 2","cim give cimviewer create:small_calcite_bricks 2","cim give cimviewer create:cut_dripstone 2","cim give cimviewer create:polished_cut_dripstone 2","cim give cimviewer create:cut_dripstone_bricks 2","cim give cimviewer create:small_dripstone_bricks 2","cim give cimviewer create:cut_deepslate 2","cim give cimviewer create:polished_cut_deepslate 2","cim give cimviewer create:cut_deepslate_bricks 2","cim give cimviewer create:small_deepslate_bricks 2","cim give cimviewer create:cut_tuff 2","cim give cimviewer create:polished_cut_tuff 2","cim give cimviewer create:cut_tuff_bricks 2","cim give cimviewer create:small_tuff_bricks 2","cim give cimviewer create:cut_asurine 2","cim give cimviewer create:polished_cut_asurine 2","cim give cimviewer create:cut_asurine_bricks 2","cim give cimviewer create:small_asurine_bricks 2","cim give cimviewer create:cut_crimsite 2","cim give cimviewer create:polished_cut_crimsite 2","cim give cimviewer create:cut_crimsite_bricks 2","cim give cimviewer create:small_crimsite_bricks 2","cim give cimviewer create:limestone 2","cim give cimviewer create:cut_limestone 2","cim give cimviewer create:polished_cut_limestone 2","cim give cimviewer create:cut_limestone_bricks 2","cim give cimviewer create:small_limestone_bricks 2","cim give cimviewer create:cut_ochrum 2","cim give cimviewer create:polished_cut_ochrum 2","cim give cimviewer create:cut_ochrum_bricks 2","cim give cimviewer create:small_ochrum_bricks 2","cim give cimviewer create:scoria 2","cim give cimviewer create:cut_scoria 2","cim give cimviewer create:polished_cut_scoria 2","cim give cimviewer create:cut_scoria_bricks 2","cim give cimviewer create:small_scoria_bricks 2","cim give cimviewer create:scorchia 2","cim give cimviewer create:cut_scorchia 2","cim give cimviewer create:polished_cut_scorchia 2","cim give cimviewer create:cut_scorchia_bricks 2","cim give cimviewer create:small_scorchia_bricks 2","cim give cimviewer create:cut_veridium 2","cim give cimviewer create:polished_cut_veridium 2","cim give cimviewer create:cut_veridium_bricks 2","cim give cimviewer create:small_veridium_bricks 2","cimrawqa cimviewer 0 96 0");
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
  if(command.equals("cimqa fixture_slot_air")){var w=Bukkit.getWorld("RawTrialWorld");return w!=null&&w.getBlockAt(2,100,0).getType().isAir()?"Fixture slot air":"Fixture slot occupied";}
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
