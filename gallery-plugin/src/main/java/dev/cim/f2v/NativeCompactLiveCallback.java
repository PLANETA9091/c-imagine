package dev.cim.f2v;
import java.lang.reflect.*;
import java.util.*;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

/** Cross-plugin adapter for the exact raw source event lane. Only ordinary
 * JDK values cross the isolated renderer classloader. The gallery advances
 * its cache only after the companion publishes its original map cohort. */
public final class NativeCompactLiveCallback {
 private NativeCompactLiveCallback(){}
 public static NativeLiveRawNeighborEventIngress.Publish publisher(Plugin expectedCompanion)throws NoSuchMethodException{
  if(!Bukkit.isPrimaryThread()||expectedCompanion==null||!expectedCompanion.isEnabled()||
      expectedCompanion!=Bukkit.getPluginManager().getPlugin("cim-compact-renderer"))throw new IllegalArgumentException("Exact enabled native compact receiver required");
  Method method=expectedCompanion.getClass().getMethod("publishOriginalRawNeighborSnapshot",String.class,UUID.class,String.class,long.class,long.class,String.class,int[][].class,byte[].class);
  if(method.getReturnType()!=void.class)throw new IllegalArgumentException("Native compact snapshot ABI");
  return (group,cache,receipt)->cache.publish(receipt.delta(),receipt.exactSourceReceipt(),(state,exact)->{
   if(!expectedCompanion.isEnabled()||expectedCompanion!=Bukkit.getPluginManager().getPlugin("cim-compact-renderer"))throw new IllegalStateException("Native compact receiver lifetime changed");
   int[][] rows=new int[state.facts().size()][5];int i=0;
   for(var e:state.facts().entrySet()){var p=e.getKey();var v=e.getValue();rows[i++]=new int[]{p.x(),p.y(),p.z(),v.nativeStatePlusOne(),v.rawMaterialPlusOne()==null?0:v.rawMaterialPlusOne()};}
   try{method.invoke(expectedCompanion,group,state.lifetime(),state.registrySHA256(),state.revision(),state.nativeTick(),state.actualContextSHA256(),rows,exact);}
   catch(InvocationTargetException e){Throwable cause=e.getCause();if(cause instanceof Exception ex)throw ex;if(cause instanceof Error error)throw error;throw new IllegalStateException(cause);}
   return Boolean.TRUE;
  });
 }
}
