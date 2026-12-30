package dev.cim.f2v;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import java.util.*;
import org.bukkit.persistence.PersistentDataType;
/** Bounded, private real-input fixture: 16 original Copycat panels across
 * spaced independent positions. Vanilla anchors only; actual mod placements
 * and removals must arrive via original gameplay. */
final class InteractionStressGrid {
 static final int COUNT=16;
 static Block target(World w,int i){return w.getBlockAt((i%4)*4+2,100,(i/4)*4);}
 static String command(String sub){
  if(Bukkit.getPort()!=25580||!Boolean.getBoolean("cim.rawRendererPrivateTrial"))return "Stress refused";
  World w=Bukkit.getWorld("RawTrialWorld");Player viewer=Bukkit.getPlayerExact("cimviewer");if(w==null||viewer==null||!viewer.getWorld().equals(w))return "Stress unavailable";
  if(sub.equals("setup")){
   for(int i=0;i<COUNT;i++){var b=target(w,i);if(!b.getType().isAir()||DisplayCarriers.idAt(b)!=null)return "Stress target not air";}
   for(int x=-2;x<=16;x++)for(int z=-2;z<=14;z++){w.getChunkAt(x>>4,z>>4).setForceLoaded(true);w.getBlockAt(x,99,z).setType(Material.STONE,false);}
   for(int i=0;i<COUNT;i++)target(w,i).getRelative(org.bukkit.block.BlockFace.WEST).setType(Material.STONE,false);
   return "Stress setup OK";
  }
  if(sub.startsWith("pos ")){
   int i=Integer.parseInt(sub.substring(4));if(i<0||i>=COUNT)return "Stress refused";
   var b=target(w,i);viewer.teleport(new Location(w,b.getX()+1.5,100,b.getZ()+.5,90,24.1f));return "Stress positioned "+i;
  }
  if(sub.startsWith("state ")){
   int i=Integer.parseInt(sub.substring(6));if(i<0||i>=COUNT)return "Stress refused";
   var b=target(w,i);return "Stress state "+i+" "+b.getType()+" "+DisplayCarriers.idAt(b)+" shells="+CarrierCollision.proxyCount(b);
  }
  if(sub.equals("stats")){
   try{
    var tf=CarrierCollision.class.getDeclaredField("TARGETS");tf.setAccessible(true);var m=(Map<?,?>)tf.get(null);
    int panels=0,shells=0,interactions=0;for(int i=0;i<COUNT;i++){var b=target(w,i);if("create:copycat_panel".equals(DisplayCarriers.idAt(b)))panels++;shells+=CarrierCollision.proxyCount(b);if(m.get(b) instanceof List<?> rows)interactions+=rows.size();}
    return "Stress panels="+panels+" shells="+shells+" interactions="+interactions;
   }catch(Exception e){return "Stress refused "+e.getClass().getName();}
  }
  if(sub.equals("ticks")){
   var vals=Bukkit.getServer().getTickTimes().clone();Arrays.sort(vals);long sum=0;int n=0;for(long x:vals)if(x>0){sum+=x;n++;}
   if(n<50)return "Stress timing unavailable";
   int at=vals.length-n;return String.format(Locale.ROOT,"Stress tick=%d count=%d meanMs=%.4f medianMs=%.4f p95Ms=%.4f maxMs=%.4f",Bukkit.getCurrentTick(),n,sum/(double)n/1e6,vals[at+n/2]/1e6,vals[at+(int)Math.floor((n-1)*.95)]/1e6,vals[vals.length-1]/1e6);
  }
  return "Stress refused";
 }
}
