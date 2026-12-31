package dev.cim.wrappercapture;
import java.nio.file.*;import java.nio.charset.StandardCharsets;import java.security.*;import java.io.*;import java.util.*;import java.lang.reflect.*;import com.google.gson.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import com.mojang.blaze3d.systems.RenderSystem;
/** Actual original source wrapper graph + deduplicated neutral leaf resources.
 * One original native client lifetime and graph object identity map, no world
 * final selected quads, no graphics commands or source world edits. */
@Mod("cim_native_lighting_fixture")
public final class NativeWrapperLeafProof {
 static final Gson JSON=new Gson();final String base=System.getProperty("cim.wrapperLeafCaptureOutput",System.getProperty("cim.nativeAnimationTickerProof"));Path out;NativeWrapperCaptureAll.Job graph;List<NativeWrapperResourceSnapshot.Leaf> leaves;NativeNeutralLeafGeometry helper;BufferedWriter stream;int index;boolean done,leafFinished,oracleComplete;long started,leafStarted,leafElapsed;List<Map<String,Object>> leafRows=new ArrayList<>();NativeSourceWrapperOrderOracle oracle;
 public NativeWrapperLeafProof(){if(base!=null&&net.neoforged.fml.loading.FMLEnvironment.dist.isClient())NeoForge.EVENT_BUS.addListener(this::frame);}
 static Path prop(String k){String x=System.getProperty(k);if(x==null)throw new IllegalArgumentException("missing source capture property "+k);return Path.of(x);}
 static String sha(Path p)throws Exception{try(var in=Files.newInputStream(p)){var md=MessageDigest.getInstance("SHA-256");byte[] b=new byte[1<<16];for(int n;(n=in.read(b))>=0;)if(n>0)md.update(b,0,n);return HexFormat.of().formatHex(md.digest());}}
 void recordOracleFailure(Throwable f)throws IOException{Files.writeString(out.resolve("source-root-native-order-failure.txt"),f.toString(),StandardOpenOption.CREATE_NEW);org.slf4j.LoggerFactory.getLogger("cim-wrapper-leaf-proof").error("source native wrapper order oracle failed",f);}
 void frame(RenderFrameEvent.Post evt){if(done||base==null)return;Minecraft mc=Minecraft.getInstance();if(mc.level==null||mc.player==null||mc.getOverlay()!=null||!RenderSystem.isOnRenderThread())return;try{
  if(out==null){out=Path.of(base).toAbsolutePath();Files.createDirectory(out);started=System.nanoTime();graph=new NativeWrapperCaptureAll.Job(mc,out.resolve("wrapper-resources"),prop("cim.wrapperCapturePlan"),prop("cim.wrapperCaptureRegistry"),prop("cim.wrapperCaptureMetadata"));}
  if(leaves==null){if(!graph.step(2048))return;leaves=graph.leaves();if(leaves.isEmpty())throw new IllegalStateException("source original wrapper graph contains no leaves");leafStarted=System.nanoTime();
   // Exact reusable source helper class supplied with same private source jar.
   helper=new NativeNeutralLeafGeometry(graph.generation(),prop("cim.wrapperNeutralProof"));
   stream=Files.newBufferedWriter(out.resolve("actual-native-neutral-leaves.jsonl"),StandardCharsets.UTF_8,StandardOpenOption.CREATE_NEW);Files.writeString(out.resolve("leaf-open.json"),JSON.toJson(Map.of("sourceGeneration",graph.generation(),"sameRuntimeSourceGraphSHA256",sha(out.resolve("wrapper-resources/actual-native-wrapper-resources.json")),"expectedActualSourceLeafIdentities",leaves.size(),"sourceNeutralProofSHA256",sha(prop("cim.wrapperNeutralProof")),"sourceWorldModified",false)),StandardOpenOption.CREATE_NEW);return;
  }
  if(!leafFinished){int end=Math.min(leaves.size(),index+64);while(index<end){var leaf=leaves.get(index++);Map<String,Object> actual=helper.capture(leaf.sourceChildId(),leaf.actualModel(),leaf.representativeState());var compact=new HashMap<String,Object>();for(String k:List.of("sourceChildId","sourceNeutralLeafComplete","sourceRenderLayerPolicy","sourceRepresentativeNativeLayers"))if(actual.containsKey(k))compact.put(k,actual.get(k));leafRows.add(compact);stream.write(JSON.toJson(actual));stream.newLine();}stream.flush();if(index<leaves.size())return;
   stream.close();stream=null;leafFinished=true;leafElapsed=System.nanoTime()-leafStarted;
   try{oracle=new NativeSourceWrapperOrderOracle(graph,helper,leafRows,out);}catch(Throwable f){recordOracleFailure(f);}return;
  }
  if(oracle!=null){try{if(!oracle.step(256))return;oracleComplete=true;}catch(Throwable f){recordOracleFailure(f);}oracle=null;}
  var result=new LinkedHashMap<String,Object>();result.put("sourceRegistryVerified",true);result.put("sourceGeneration",graph.generation());result.put("sourceRegistryGeneration",graph.generation());result.put("sameRuntimeSourceGraphSHA256",sha(out.resolve("wrapper-resources/actual-native-wrapper-resources.json")));result.put("actualSourceLeafResources",index);result.put("sourceNeutralLeafRows",index);result.put("sourceNeutralLeavesSHA256",sha(out.resolve("actual-native-neutral-leaves.jsonl")));result.put("sourceLeafCaptureElapsedMs",leafElapsed/1e6);result.put("sourceAllCaptureElapsedMs",(System.nanoTime()-started)/1e6);result.put("sourceWorldModified",false);result.put("sourceActualWorldRenderInvocations",0);result.put("sourceNeutralAdmittedLeaves",helper.sourceAdmittedLeafCount());result.put("sourceNeutralRefusedLeaves",helper.sourceRefusedLeafCount());result.put("sourceNeutralQuadOccurrences",helper.sourceNeutralQuadOccurrences());result.put("sourceResourceIdentityCount",helper.sourceResourceIdentityCount());result.put("sourceMaterialSpriteCount",helper.sourceMaterialSpriteCount());result.put("sourceOriginalMaterialPixelsHashed",helper.sourceOriginalMaterialPixelsHashed());result.put("sourceRootNativeOrderProofComplete",oracleComplete);if(oracleComplete){result.put("sourceRootNativeOrderProofSHA256",sha(out.resolve("actual-source-wrapper-native-order-proof.json")));result.put("sourceNativeStateDefaultLayersSHA256",sha(out.resolve("actual-native-state-default-layers.json")));}Files.writeString(out.resolve("complete.json"),JSON.toJson(result),StandardOpenOption.CREATE_NEW);done=true;

 }catch(Throwable failure){done=true;try{if(stream!=null)stream.close();if(out==null){out=Path.of(base);Files.createDirectory(out);}Files.writeString(out.resolve("failure.txt"),failure.toString(),StandardOpenOption.CREATE_NEW);}catch(Exception ignored){}org.slf4j.LoggerFactory.getLogger("cim-wrapper-leaf-proof").error("source original wrapper neutral leaf resource capture failed",failure);}}
}
