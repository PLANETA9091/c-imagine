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
 /** Initial source program admission, packet-only map/frame publication,
  * and registration of dirty-source callbacks are one explicit operation.
  * Caller has already authenticated original source compiler/halo receipt. */
 public static Map<String,Integer> bindStatic(Plugin companion,NativeLiveRawNeighborEventIngress ingress,NativeLiveRawNeighborIngress.Identity identity,org.bukkit.World world,UUID viewer,String group,
     UUID sourceLifetime,String registry,long revision,String expectedPack,NativeGikRankPaletteTransport.Generation generation,Set<NativeRawNeighborOperation.Position> roots,Set<NativeRawNeighborOperation.Position> required,
     NativeRawNeighborFactCache cache,String[] keys,byte[][] raw,int[][] mutable,String[] rawDigests,String[] immutableDigests,String[] receiptDigests,byte[][] receipts,
     NativeLiveRawNeighborEventIngress.Rebind rebind)throws Exception{
  var publish=publisher(companion);
  Method register=companion.getClass().getMethod("registerOriginalOperationCohortWire",org.bukkit.World.class,UUID.class,String.class,UUID.class,String.class,long.class,String.class,String.class,String.class,String[].class,byte[][].class,int[][].class,String[].class,String[].class,String[].class,byte[][].class);
  if(!world.getUID().equals(identity.world())||!sourceLifetime.equals(identity.lifetime())||!registry.equals(identity.registrySHA256())||revision!=cache.revision()||!cache.matchesSource(sourceLifetime,registry)||!cache.coversRequired(required)||roots.size()!=keys.length)throw new IllegalArgumentException("Unqualified original source initial callback scope");
  if(raw.length!=keys.length||mutable.length!=keys.length||rawDigests.length!=keys.length||immutableDigests.length!=keys.length||receiptDigests.length!=keys.length||receipts.length!=keys.length)throw new IllegalArgumentException("Unqualified source initial program extent");
  var scope=new NativeAuthenticatedRawOperationCohort.Scope(sourceLifetime,registry,expectedPack,generation.rankPaletteSHA256(),generation.fixedTailSHA256(),world.getUID(),viewer);
  Set<NativeRawNeighborOperation.Position> actualRoots=new HashSet<>();
  for(int i=0;i<keys.length;i++){for(int j=0;j+1<mutable[i].length;j+=2)if(mutable[i][j]<=NativeRawOpticalSidebandOperation.START&&mutable[i][j+1]>=NativeRawOpticalSidebandOperation.END)throw new IllegalArgumentException("Lit source cohort requires optical event admission");var e=new NativeAuthenticatedRawOperationCohort.Expected(scope,keys[i],revision,rawDigests[i],immutableDigests[i],receiptDigests[i],mutable[i]);var frame=NativeAuthenticatedRawOperationCohort.admit(e,raw[i],receipts[i],generation);var pos=NativeAuthenticatedRawOperationCohort.neighborRoot(frame,generation);if(!actualRoots.add(new NativeRawNeighborOperation.Position(pos[0],pos[1],pos[2])))throw new IllegalArgumentException("Duplicate source physical root");}
  if(!actualRoots.equals(roots))throw new IllegalArgumentException("Source event roots differ from admitted physical roots");
  @SuppressWarnings("unchecked") Map<String,Integer> maps=(Map<String,Integer>)register.invoke(companion,world,viewer,group,sourceLifetime,registry,revision,expectedPack,generation.rankPaletteSHA256(),generation.fixedTailSHA256(),keys,raw,mutable,rawDigests,immutableDigests,receiptDigests,receipts);
  try{ingress.bindStatic(group,identity,viewer,roots,required,cache,publish,rebind);return Map.copyOf(maps);}
  catch(RuntimeException failure){companion.getClass().getMethod("release",String.class).invoke(companion,group);throw failure;}
 }

 public static void releaseStatic(Plugin companion,NativeLiveRawNeighborEventIngress ingress,String group)throws Exception{
  publisher(companion);companion.getClass().getMethod("release",String.class).invoke(companion,group);ingress.release(group);
 }

 /** Original optical context receipt, admitted against the same source
  * state+material cache tick. No server brightness estimation or generated
  * pixel palette. Optional recipe is accepted only with original source
  * authority and equal method/frame/independent raw recipe hashes. */
 public static void publishLit(Plugin companion,String group,NativeRawNeighborFactCache cache,NativeRawNeighborFactCache.Delta delta,NativeLiveRawNeighborIngress.Identity identity,
       byte[] opticalReceipt,byte[] materialReceipt,byte[] directionalReceipt,List<Integer> direction,NativeRawSourceRecipeOperation.RecipeTick recipe)throws Exception{
  publisher(companion);
  Method method=companion.getClass().getMethod("publishOriginalLitSnapshot",String.class,UUID.class,String.class,long.class,long.class,String.class,int[][].class,int[][].class,int[].class,long.class,int[].class,String[].class,byte[].class,byte[].class);
  if(method.getReturnType()!=void.class)throw new IllegalArgumentException("Native compact lit snapshot ABI");
  byte[] compound=NativeLiveRawOpticalIngress.compoundReceipt(opticalReceipt,materialReceipt,directionalReceipt);
  byte[] previous=cache.currentReceipt();
  cache.publish(delta,compound,(state,exact)->{
   var tick=NativeLiveRawOpticalIngress.admit(identity,state,opticalReceipt,materialReceipt,directionalReceipt,direction);
   sendLit(method,companion,group,state,tick,recipe,previous,exact);
   return Boolean.TRUE;
  });
 }

 /** Broad source-native original client receipts, not an owner-specific
  * source server approximation. Exact same frame optical/directional/recipe
  * inputs are admitted from the generic BlockAndTintGetter capture. */
 public static void publishObservedLit(Plugin companion,String group,NativeRawNeighborFactCache cache,NativeRawNeighborFactCache.Delta delta,NativeObservedOpticalContextIngress.Expected expected,byte[] sourceReceipt,com.google.gson.JsonObject independentRecipe)throws Exception{
  publisher(companion);
  Method method=companion.getClass().getMethod("publishOriginalLitSnapshot",String.class,UUID.class,String.class,long.class,long.class,String.class,int[][].class,int[][].class,int[].class,long.class,int[].class,String[].class,byte[].class,byte[].class);
  if(method.getReturnType()!=void.class)throw new IllegalArgumentException("Native compact lit snapshot ABI");
  byte[] previous=cache.currentReceipt();
  cache.publish(delta,sourceReceipt,(state,exact)->{
   var tick=NativeObservedOpticalContextIngress.admit(expected,state,exact);
   NativeRawSourceRecipeOperation.RecipeTick recipe=independentRecipe==null?null:NativeObservedOpticalContextIngress.recipe(expected,state,exact,independentRecipe);
   sendLit(method,companion,group,state,tick,recipe,previous,exact);return Boolean.TRUE;
  });
 }
 private static void sendLit(Method method,Plugin companion,String group,NativeRawNeighborOperation.SourceTick state,NativeRawOpticalSidebandOperation.Tick tick,NativeRawSourceRecipeOperation.RecipeTick recipe,byte[] previous,byte[] exact)throws Exception{
   if(!companion.isEnabled()||companion!=Bukkit.getPluginManager().getPlugin("cim-compact-renderer"))throw new IllegalStateException("Native compact receiver lifetime changed");
   if(recipe!=null&&(!recipe.lifetime().equals(state.lifetime())||!recipe.registrySHA256().equals(state.registrySHA256())||recipe.revision()!=state.revision()||recipe.sourceEpoch()!=state.nativeTick()||!recipe.actualContextSHA256().equals(state.actualContextSHA256())))throw new IllegalArgumentException("Mixed source-era lighting recipe tick");
   int[][] rows=new int[state.facts().size()][5];int i=0;
   for(var e:state.facts().entrySet()){var p=e.getKey();var v=e.getValue();rows[i++]=new int[]{p.x(),p.y(),p.z(),v.nativeStatePlusOne(),v.rawMaterialPlusOne()==null?0:v.rawMaterialPlusOne()};}
   int[][] optical=new int[tick.facts().size()][10];i=0;
   for(var e:tick.facts().entrySet()){var p=e.getKey();var v=e.getValue();optical[i++]=new int[]{p.x(),p.y(),p.z(),v.nativeStatePlusOne(),v.sky(),v.block(),v.shadeBrightnessBits(),v.lightBlock(),v.lightEmission(),v.flags()};}
   int[] directions=tick.directionShadeBits().stream().mapToInt(Integer::intValue).toArray();
   int[] words=recipe==null?new int[0]:recipe.rawRecipeWords().stream().mapToInt(Integer::intValue).toArray();
   String[] hashes=recipe==null?new String[0]:new String[]{recipe.nativeUpdatePaletteRGBAHash(),recipe.sourceFramePaletteRGBAHash(),recipe.independentRecipePaletteRGBAHash()};
   try{method.invoke(companion,group,state.lifetime(),state.registrySHA256(),state.revision(),state.nativeTick(),state.actualContextSHA256(),rows,optical,directions,recipe==null?0L:recipe.nativeUpdateSerial(),words,hashes,previous,exact);}
   catch(InvocationTargetException e){Throwable cause=e.getCause();if(cause instanceof Exception ex)throw ex;if(cause instanceof Error error)throw error;throw new IllegalStateException(cause);}
 }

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
