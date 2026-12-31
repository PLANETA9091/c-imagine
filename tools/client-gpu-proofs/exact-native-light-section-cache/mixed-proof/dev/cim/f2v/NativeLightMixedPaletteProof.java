package dev.cim.f2v;
import org.bukkit.craftbukkit.CraftChunkSnapshot;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.PalettedContainer;
import java.lang.reflect.*;
import java.util.*;
import java.io.IOException;
/** Synthetic state-distribution controls using actual native Paper registry,
 * actual CraftChunkSnapshot API and isolated copied palette only. No world write. */
final class NativeLightMixedPaletteProof {
 static String run(Object column,Method original)throws Exception{
  Class<?> col=column.getClass(),pos=Class.forName("dev.cim.f2v.NativeLightSnapshots$Pos");
  Constructor<?> colCtor=col.getDeclaredConstructors()[0];colCtor.setAccessible(true);
  Constructor<?> posCtor=pos.getDeclaredConstructor(int.class,int.class,int.class);posCtor.setAccessible(true);
  var snapshot=(CraftChunkSnapshot)get(col,column,"snapshot");
  var snapCtor=CraftChunkSnapshot.class.getDeclaredConstructors()[0];snapCtor.setAccessible(true);
  var idx=CraftChunkSnapshot.class.getDeclaredMethod("getSectionIndex",int.class);idx.setAccessible(true);
  int y=96,section=(Integer)idx.invoke(snapshot,y);
  @SuppressWarnings("unchecked") var source=(PalettedContainer<BlockState>[])get(CraftChunkSnapshot.class,snapshot,"blockIds");
  Random rand=new Random(9091);int checks=0,denseFallback=0;var metrics=new ArrayList<String>();long totalOld=0,totalNew=0;
  for(int distinct:new int[]{1,8,64,256,1024,4096}){
   long oldNs=0,newNs=0;
   for(int iteration=0;iteration<3;iteration++){
    var states=new ArrayList<BlockState>();var unique=Collections.newSetFromMap(new IdentityHashMap<BlockState,Boolean>());
    if(distinct==1){var single=iteration==0?Blocks.AIR.defaultBlockState():iteration==1?Blocks.CAVE_AIR.defaultBlockState():Blocks.VOID_AIR.defaultBlockState();states.add(single);}
    else while(states.size()<distinct){var v=Block.BLOCK_STATE_REGISTRY.byId(rand.nextInt(Block.BLOCK_STATE_REGISTRY.size()));if(v!=null&&unique.add(v))states.add(v);}
    var copied=source.clone();var palette=source[section].copy();copied[section]=palette;
    int count=0;for(int yy=0;yy<16;yy++)for(int z=0;z<16;z++)for(int x=0;x<16;x++){int i=count<distinct?count:rand.nextInt(distinct);palette.set(x,yy,z,states.get(i));count++;}
    var s=cloneSnapshot(snapshot,snapCtor,copied);
    Object synthetic=colCtor.newInstance(get(col,column,"cx"),get(col,column,"cz"),s,Map.of(),Map.of(),Map.of(),List.of());
    byte[] expected,routed;NativeLightSectionFastTrial.FastResult found;
    if((iteration&1)==0){long t=System.nanoTime();expected=(byte[])original.invoke(null,synthetic,y,Map.of());oldNs+=System.nanoTime()-t;t=System.nanoTime();found=NativeLightSectionFastTrial.encode(synthetic,y,Map.of());routed=found==null?(byte[])original.invoke(null,synthetic,y,Map.of()):found.data();newNs+=System.nanoTime()-t;}
    else{long t=System.nanoTime();found=NativeLightSectionFastTrial.encode(synthetic,y,Map.of());routed=found==null?(byte[])original.invoke(null,synthetic,y,Map.of()):found.data();newNs+=System.nanoTime()-t;t=System.nanoTime();expected=(byte[])original.invoke(null,synthetic,y,Map.of());oldNs+=System.nanoTime()-t;}
    if(!Arrays.equals(expected,routed))throw new AssertionError("routed native bytes mismatch "+distinct+" "+iteration);
    if(distinct==4096){if(found!=null)throw new AssertionError("high-cardinality native section did not return exact baseline fallback");denseFallback++;}
    else if(found==null)throw new AssertionError("unexpected mixed fallback "+distinct+" "+iteration);
    checks++;
   }
   metrics.add(distinct+":"+String.format(Locale.ROOT,"%.3f/%.3f",oldNs/3e6,newNs/3e6));totalOld+=oldNs;totalNew+=newNs;
  }
  var copied=source.clone();var palette=source[section].copy();copied[section]=palette;
  palette.set(0,0,0,Blocks.AIR.defaultBlockState());
  var s=cloneSnapshot(snapshot,snapCtor,copied);
  var at=posCtor.newInstance(((Integer)get(col,column,"cx")<<4),y,((Integer)get(col,column,"cz")<<4));
  Object badMarker=colCtor.newInstance(get(col,column,"cx"),get(col,column,"cz"),s,Map.of(at,"create:andesite_casing"),Map.of(),Map.of(),List.of());
  checkRefusedBoth(original,badMarker,y,Map.of());
  palette.set(0,0,0,Blocks.NOTE_BLOCK.defaultBlockState());
  String key=F2vPack.carrierKeyOf(s.getBlockData(0,y,0).getAsString());if(key==null)throw new AssertionError("native carrier key unavailable");
  Object carrier=colCtor.newInstance(get(col,column,"cx"),get(col,column,"cz"),s,Map.of(),Map.of(),Map.of(),List.of());
  checkRefusedBoth(original,carrier,y,Map.of(key,"create:andesite_casing"));
  return " mixedSyntheticNativeSections="+checks+" denseFallback="+denseFallback+" invalidControls=2/2 mixedMsPerCaseOld/New="+String.join(",",metrics)+" mixedTotalMs="+totalOld/1e6+"/"+totalNew/1e6;
 }
 static Object get(Class<?> c,Object o,String field)throws Exception{var f=c.getDeclaredField(field);f.setAccessible(true);return f.get(o);}
 static CraftChunkSnapshot cloneSnapshot(CraftChunkSnapshot s,Constructor<?> ctor,PalettedContainer<BlockState>[] blocks)throws Exception{
  Class<?> c=CraftChunkSnapshot.class;
  Object[] args={get(c,s,"x"),get(c,s,"z"),get(c,s,"minHeight"),get(c,s,"maxHeight"),get(c,s,"seaLevel"),get(c,s,"worldName"),get(c,s,"worldKey"),get(c,s,"captureFullTime"),blocks,get(c,s,"skylight"),get(c,s,"emitLight"),get(c,s,"empty"),get(c,s,"heightmap"),get(c,s,"biome")};
  return (CraftChunkSnapshot)ctor.newInstance(args);
 }
 static void checkRefusedBoth(Method original,Object col,int y,Map<String,String> carriers)throws Exception{
  String baseline=null,newer=null;
  try{original.invoke(null,col,y,carriers);}catch(InvocationTargetException e){if(e.getCause() instanceof IOException io)baseline=io.getMessage();else throw e;}
  try{NativeLightSectionFastTrial.encode(col,y,carriers);}catch(IOException io){newer=io.getMessage();}
  if(baseline==null||!baseline.equals(newer))throw new AssertionError("unknown carrier/marker control mismatch "+baseline+" / "+newer);
 }
}
