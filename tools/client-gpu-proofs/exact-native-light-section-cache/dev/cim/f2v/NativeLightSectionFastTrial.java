package dev.cim.f2v;
import org.bukkit.craftbukkit.CraftChunkSnapshot;
import org.bukkit.craftbukkit.block.data.CraftBlockData;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.block.state.BlockState;
import java.io.*;
import java.lang.reflect.*;
import java.util.*;
/** Exact section palette encoding over Paper's immutable CraftChunkSnapshot.
 * Pure vanilla noncarrier cells use the same native state/asBlockData as the
 * public snapshot API; marker/allocated carrier resolution remains the exact
 * original method. No world cache, stale data, guessed air, or light change. */
final class NativeLightSectionFastTrial {
 static final byte[] ZERO_IDS=new byte[8192];
 static final class Layout {
  final Field blockIds,snapshot,states,displays,doors,px,py,pz;
  final Method sectionIndex,original;
  Layout()throws ReflectiveOperationException{
   Class<?> col=Class.forName("dev.cim.f2v.NativeLightSnapshots$Column"),pos=Class.forName("dev.cim.f2v.NativeLightSnapshots$Pos");
   blockIds=field(CraftChunkSnapshot.class,"blockIds");snapshot=field(col,"snapshot");
   states=field(col,"states");displays=field(col,"displays");doors=field(col,"doors");
   px=field(pos,"x");py=field(pos,"y");pz=field(pos,"z");
   sectionIndex=CraftChunkSnapshot.class.getDeclaredMethod("getSectionIndex",int.class);sectionIndex.setAccessible(true);
   original=NativeLightSnapshots.class.getDeclaredMethod("original",col,int.class,int.class,int.class,Map.class);original.setAccessible(true);
  }
  static Field field(Class<?> t,String n)throws ReflectiveOperationException{var f=t.getDeclaredField(n);f.setAccessible(true);return f;}
 }
 private static volatile Layout layout;
 record FastResult(byte[] data,boolean uniform,int canonicalStates,int fallbackCells){}
 private record Cached(String state,int id,boolean fallback){}
 static byte[] tryEncode(Object column,int y,Map<String,String> carriers)throws IOException{
  if(!Boolean.getBoolean("cim.rawRendererPrivateTrial")||!Boolean.getBoolean("cim.nativeLightSectionFastTrial")||org.bukkit.Bukkit.getPort()!=25580)return null;
  var result=encode(column,y,carriers);return result==null?null:result.data();
 }
 static FastResult encode(Object column,int y,Map<String,String> carriers)throws IOException{
  try{
   var l=layout;if(l==null){synchronized(NativeLightSectionFastTrial.class){l=layout;if(l==null)layout=l=new Layout();}}
   Object snapshot=l.snapshot.get(column);
   if(snapshot==null||snapshot.getClass()!=CraftChunkSnapshot.class||(y&15)!=0)return null;
   var snap=(CraftChunkSnapshot)snapshot;var blocks=(PalettedContainer<?>[])l.blockIds.get(snap);
   int section=(Integer)l.sectionIndex.invoke(snap,y);
   if(section<0||section>=blocks.length||blocks[section]==null)return null;
   @SuppressWarnings("unchecked") var palette=(PalettedContainer<BlockState>)blocks[section];
   // Only globally paletted/high-cardinality immutable snapshots need this
   // fast cardinality census. Dense pathological sections made the memoized
   // route slower than baseline in real native registry synthetic controls.
   // Revert to exactly the original encoder, not a second approximate route.
   if(excessDensity(palette))return null;
   var marked=new BitSet(4096);
   for(Field f:List.of(l.states,l.displays,l.doors))for(Object q:((Map<?,?>)f.get(column)).keySet()){
    int py=l.py.getInt(q);if(py<y||py>=y+16)continue;
    int x=l.px.getInt(q)&15,z=l.pz.getInt(q)&15;
    marked.set(((py-y)<<8)|(z<<4)|x);
   }
   BlockState first=palette.get(0,0,0);
   if(first==null)return null;
   var firstData=snap.getBlockData(0,y,0);
   if(!(firstData instanceof CraftBlockData c)||c.getState()!=first)return null;
   // FALSE means the actual native palette contains no other possible state,
   // including cave_air/void_air; do not use isSectionEmpty as an air heuristic.
   if(marked.isEmpty()&&!LiveLane.isCarrierType(firstData.getMaterial())&&!palette.maybeHas(v->v!=first)){
    return new FastResult(serializeUniform(firstData.getAsString()),true,1,0);
   }
   var outputPalette=new LinkedHashMap<String,Integer>();short[] ids=new short[4096];
   var cache=new IdentityHashMap<BlockState,Cached>();int cursor=0,fallbackCells=0;
   for(int ly=0;ly<16;ly++)for(int z=0;z<16;z++)for(int x=0;x<16;x++){
    if(marked.get(cursor)){
     ids[cursor++]=(short)index(outputPalette,old(l,column,x,y+ly,z,carriers));fallbackCells++;continue;
    }
    BlockState state=palette.get(x,ly,z);if(state==null)return null;
    Cached hit=cache.get(state);
    if(hit==null){
     // Use actual public API for each new immutable native state identity.
     var data=snap.getBlockData(x,y+ly,z);if(!(data instanceof CraftBlockData cbd)||cbd.getState()!=state)return null;
     boolean fallback=LiveLane.isCarrierType(data.getMaterial());
     hit=fallback?new Cached(null,-1,true):new Cached(data.getAsString(),-1,false);cache.put(state,hit);
    }
    if(hit.fallback()){
     ids[cursor++]=(short)index(outputPalette,old(l,column,x,y+ly,z,carriers));fallbackCells++;
    }else{
     if(hit.id()<0){hit=new Cached(hit.state(),index(outputPalette,hit.state()),false);cache.put(state,hit);}
     ids[cursor++]=(short)hit.id();
    }
   }
   return new FastResult(serialize(outputPalette,ids),false,cache.size(),fallbackCells);
  }catch(ReflectiveOperationException|ClassCastException|LinkageError mismatch){return null;}
 }
 static boolean excessDensity(PalettedContainer<BlockState> palette){
  var data=palette.data;var storage=data.storage();
  if(storage.getSize()!=4096||storage.getBits()<=8||data.palette().getSize()<=2048)return false;
  var seen=new BitSet();storage.getAll(seen::set);
  return seen.cardinality()>2048;
 }
 private static String old(Layout l,Object column,int x,int y,int z,Map<String,String> carriers)throws IOException,ReflectiveOperationException{
  try{return (String)l.original.invoke(null,column,x,y,z,carriers);}
  catch(InvocationTargetException e){Throwable cause=e.getCause();if(cause instanceof IOException io)throw io;if(cause instanceof RuntimeException r)throw r;if(cause instanceof Error er)throw er;throw new IOException("original source mapping refused",cause);}
 }
 private static int index(LinkedHashMap<String,Integer> palette,String state){Integer i=palette.get(state);if(i==null){i=palette.size();palette.put(state,i);}return i;}
 static byte[] serializeUniform(String state)throws IOException{
  var buf=new ByteArrayOutputStream(8220);try(var d=new DataOutputStream(buf)){d.writeInt(0x43494d53);d.writeInt(1);d.writeShort(1);d.writeUTF(state);d.write(ZERO_IDS);}return buf.toByteArray();
 }
 static byte[] serialize(LinkedHashMap<String,Integer> palette,short[] ids)throws IOException{
  var buf=new ByteArrayOutputStream(8256);try(var d=new DataOutputStream(buf)){d.writeInt(0x43494d53);d.writeInt(1);d.writeShort(palette.size());for(var s:palette.keySet())d.writeUTF(s);for(short i:ids)d.writeShort(i);}return buf.toByteArray();
 }
}
