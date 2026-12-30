package dev.cim.live;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.io.*;

/** Explicit atlas wire namespace. Native registration order is not universal.
 * Opt-in only: verified immutable canonical atlas dictionary and actual local
 * registry state mapping. A state absent from the atlas is never guessed. */
final class NativeRawRegistryMap {
 static final int ATLAS_COUNT=77600;
 static final String ATLAS_CANONICAL="4aeac836da76f4c47e897117a72ad445f93bfcdf681d99e7074134ff558c6c34";
 private record Mapping(int[] wires,int matched,int unknown){}
 private static Mapping mapping;
 static boolean configured(){return System.getProperty("cim.rawRegistryCanonicalMap")!=null;}
 private static synchronized Mapping load(){
  if(mapping!=null)return mapping;
  try{
   Path file=Path.of(System.getProperty("cim.rawRegistryCanonicalMap"));
   if(!Boolean.getBoolean("cim.rawVoxelOwnerTrial")||Files.size(file)>8_000_000)throw new IOException("mapped trial unavailable");
   byte[] input=Files.readAllBytes(file);
   String digest=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(input));
   if(!ATLAS_CANONICAL.equals(digest))throw new IOException("atlas canonical dictionary SHA mismatch");
   var atlas=new HashMap<String,Integer>();int n=0;
   for(String line:new String(input,StandardCharsets.UTF_8).split("\n")){
    int sep=line.indexOf('\t');if(sep<=0||Integer.parseInt(line.substring(0,sep))!=n||atlas.put(line.substring(sep+1),n+1)!=null)throw new IOException("atlas canonical dictionary order or duplicate");n++;
   }
   if(n!=ATLAS_COUNT)throw new IOException("atlas canonical dictionary count");
   int max=-1;var states=new ArrayList<BlockState>();for(BlockState state:Block.BLOCK_STATE_REGISTRY){states.add(state);max=Math.max(max,Block.BLOCK_STATE_REGISTRY.getId(state));}
   if(max<0||max>1_000_000)throw new IOException("local native state index bound");
   int[] wires=new int[max+1];var known=new HashSet<String>();int matched=0,unknown=0;
   for(var s:states){int raw=Block.BLOCK_STATE_REGISTRY.getId(s);if(raw<0||raw>=wires.length)throw new IOException("local raw id");
    String canonical=BlockStateParser.serialize(s);if(!known.add(canonical))throw new IOException("ambiguous local state identity");
    Integer wire=atlas.get(canonical);if(wire!=null){wires[raw]=wire;matched++;}else unknown++;
   }
   if(matched==0)throw new IOException("no atlas states match local source");
   mapping=new Mapping(wires,matched,unknown);
   System.out.println("CIM_RAW_REGISTRY_MAP atlas="+ATLAS_COUNT+" actualLocal="+states.size()+" matched="+matched+" unknown="+unknown+" canonical="+digest);
   return mapping;
  }catch(Exception e){throw new IllegalStateException("verified atlas registry mapping refused",e);}
 }
 static void warmAtServerStart(){
  if(!configured()||!Boolean.getBoolean("cim.rawVoxelOwnerTrial"))return;
  long now=System.nanoTime();
  try{load();System.out.println("CIM_RAW_REGISTRY_STARTUP_WARM ns="+(System.nanoTime()-now));}
  catch(RuntimeException e){System.err.println("CIM_RAW_REGISTRY_STARTUP_WARM_REFUSED "+e);}
 }
 static int attestAtlas(){load();return ATLAS_COUNT;}
 static int wire(BlockState s){
  int raw=Block.BLOCK_STATE_REGISTRY.getId(s);
  if(!configured())return raw>=0&&raw<ATLAS_COUNT?raw+1:0;
  var m=load();return raw>=0&&raw<m.wires.length?m.wires[raw]:0;
 }
}
