package dev.cim.renderterminal;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexFormat;
import it.unimi.dsi.fastutil.ints.IntConsumer;
import java.security.*;
import java.util.*;
import java.lang.reflect.*;

/** Read actual native index generator object without binding/allocating GL
 * storage. Verify its emitted ordered index template against every owned
 * primitive group, not a guessed quad winding or mod-specific path. */
public final class NativeSequentialIndexProgram {
 private NativeSequentialIndexProgram(){}
 private static List<Integer> emit(Method method,Object generator,int base,int expected)throws ReflectiveOperationException{
  ArrayList<Integer> result=new ArrayList<>(expected);IntConsumer out=x->{if(result.size()>=expected)throw new IllegalStateException("Original sequential index generator exceeded declared stride");result.add(x);};method.invoke(generator,out,base);if(result.size()!=expected)throw new IllegalStateException("Original sequential index count differs from declared stride");return result;
 }
 public static Map<String,Object> observe(VertexFormat.Mode mode,int vertices,int indexCount,List<TerminalRanges.Range> owned){
  try{
   Object buffer=RenderSystem.getSequentialBuffer(mode);Class<?> type=buffer.getClass();var v=type.getDeclaredField("vertexStride");var i=type.getDeclaredField("indexStride");var g=type.getDeclaredField("generator");v.setAccessible(true);i.setAccessible(true);g.setAccessible(true);int vs=v.getInt(buffer),is=i.getInt(buffer);Object generator=g.get(buffer);
   if(vs<1||vs>16||is<1||is>32||indexCount<1||indexCount%is!=0||Math.multiplyExact(indexCount/is,vs)!=vertices)throw new IllegalStateException("Original sequential draw stride/count not fully representable");
   Method accept=g.getType().getDeclaredMethod("accept",IntConsumer.class,int.class);accept.setAccessible(true);List<Integer> template=emit(accept,generator,0,is);for(int index:template)if(index<0||index>=vs)throw new IllegalStateException("Original sequential index escapes primitive group");
   long groups=0;for(var r:owned){if(r.first()%vs!=0||r.count()%vs!=0)throw new IllegalStateException("Original owned source range crosses native sequential group");for(int base=r.first();base<Math.addExact(r.first(),r.count());base+=vs){if(++groups>262144)throw new IllegalStateException("Original native sequential verification bound");var actual=emit(accept,generator,base,is);for(int k=0;k<is;k++)if(actual.get(k)!=base+template.get(k))throw new IllegalStateException("Original native sequential generator is not the observed relative template");}}
   String sourceSHA;try(var in=RenderSystem.class.getResourceAsStream("RenderSystem.class")){if(in==null)throw new IllegalStateException("Original source RenderSystem class bytes unavailable");sourceSHA=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(in.readAllBytes()));}
   return Map.of("known",true,"sourceMode",mode.name(),"nativeGeneratorVertexStride",vs,"nativeGeneratorIndexStride",is,"actualRelativeIndexTemplate",template,"actualOwnedGroupsVerified",groups,"originalSourceEngineClassResourceSHA256",sourceSHA,"actualNativeGeneratorClass",generator.getClass().getName(),"nativeGlStorageReadOrModified",false);
  }catch(Exception|LinkageError unavailable){return Map.of("known",false,"reason",unavailable.getClass().getName(),"nativeGlStorageReadOrModified",false);}
 }
}
