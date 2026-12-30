package dev.cim.f2v;
import org.bukkit.*;
import org.bukkit.plugin.Plugin;
import java.util.*;
import java.lang.reflect.*;
/** Private proof only; no source field publication or renderer changes. */
final class NativeLightPaletteProbe {
 private static volatile String status="Palette not started";
 private static volatile boolean running;
 static String run(Plugin plugin,boolean start){
  if(Bukkit.getPort()!=25580||!Boolean.getBoolean("cim.rawRendererPrivateTrial")||!Bukkit.isPrimaryThread())return "Palette refused";
  if(!start||running)return status;
  try{
   var w=Bukkit.getWorld("RawTrialWorld");if(w==null)return "Palette world unavailable";
   var af=NativeLightCoordinator.class.getDeclaredField("active");af.setAccessible(true);Object coordinator=af.get(null);if(coordinator==null)return "Palette coordinator unavailable";
   var cf=NativeLightCoordinator.class.getDeclaredField("carrierKeys");cf.setAccessible(true);
   @SuppressWarnings("unchecked") var provider=(java.util.function.Supplier<Map<String,String>>)cf.get(coordinator);
   var keys=Map.copyOf(provider.get());var snapshot=NativeLightSnapshots.capture(plugin,w,0,0,true,1,keys);
   var colField=snapshot.getClass().getDeclaredField("columns");colField.setAccessible(true);var cols=List.copyOf((List<?>)colField.get(snapshot));
   if(cols.size()!=9)return "Palette incomplete boundary";
   var original=NativeLightSnapshots.class.getDeclaredMethod("encodeSection",Class.forName("dev.cim.f2v.NativeLightSnapshots$Column"),int.class,Map.class);original.setAccessible(true);
   running=true;status="Palette running immutable 9 columns";
   Thread worker=new Thread(()->{
    try{
     long old=0,newer=0,bytes=0;int sections=0,uniform=0,canonical=0,fallback=0;
     for(Object col:cols)for(int y=-64;y<320;y+=16){
      if(Runtime.getRuntime().freeMemory()<8*1024*1024&&Runtime.getRuntime().totalMemory()>=Runtime.getRuntime().maxMemory())throw new IllegalStateException("private encoder heap bound");
      byte[] expected;NativeLightSectionFastTrial.FastResult actual;
      if((sections&1)==0){long a=System.nanoTime();expected=(byte[])original.invoke(null,col,y,keys);old+=System.nanoTime()-a;a=System.nanoTime();actual=NativeLightSectionFastTrial.encode(col,y,keys);newer+=System.nanoTime()-a;}
      else {long a=System.nanoTime();actual=NativeLightSectionFastTrial.encode(col,y,keys);newer+=System.nanoTime()-a;a=System.nanoTime();expected=(byte[])original.invoke(null,col,y,keys);old+=System.nanoTime()-a;}
      if(actual==null||!Arrays.equals(expected,actual.data()))throw new AssertionError("exact section mismatch "+sections+" y="+y);
      sections++;bytes+=expected.length;if(actual.uniform())uniform++;canonical+=actual.canonicalStates();fallback+=actual.fallbackCells();
     }
     status="Palette verified sections="+sections+" cells="+(sections*4096)+" encodedBytes="+bytes+" uniform="+uniform+" canonicalStates="+canonical+" fallbackCells="+fallback+" baselineMs="+old/1e6+" candidateMs="+newer/1e6+NativeLightMixedPaletteProof.run(cols.get(4),original);
    }catch(Exception|LinkageError|AssertionError ex){status="Palette failed "+ex;}
    finally{running=false;}
   },"private-source-palette-proof");worker.setDaemon(true);worker.start();
   return status;
  }catch(Exception|LinkageError ex){return "Palette gap "+ex;}
 }
}
