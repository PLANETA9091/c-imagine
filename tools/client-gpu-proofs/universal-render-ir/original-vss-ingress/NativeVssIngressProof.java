package dev.cim.vssproof;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParser;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.registries.BuiltInRegistries;
import dev.vox.lss.api.VoxelColumnData;
import dev.vox.lss.networking.server.SectionSerializer;
import dev.vox.lss.networking.payloads.VoxelColumnS2CPayload;
import io.netty.buffer.Unpooled;
import net.minecraft.client.Minecraft;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.block.Block;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import java.nio.file.*;import java.util.*;import java.security.*;
/** Actual locally installed original VSS native writer/decoder receipt.
 * It is VSS input to Voxy, NOT the Voxy LOD mesh renderer.
 * Observe only loaded private source chunks; no generation/world edit or network.
 */
@Mod("cim_vss_ingress_proof")
public final class NativeVssIngressProof {
 private final Path out;private boolean started;private int delay;
 public NativeVssIngressProof(){String p=System.getProperty("cim.nativeVssIngressProof");if(p==null)throw new IllegalStateException("private proof only");out=Path.of(p);NeoForge.EVENT_BUS.addListener(this::tick);}
 static void need(boolean b,String why){if(!b)throw new IllegalStateException(why);}
 static String hash(byte[] b)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}
 static byte[] bytes(FriendlyByteBuf b){byte[] a=new byte[b.readableBytes()];b.getBytes(b.readerIndex(),a);return a;}
 private void tick(ClientTickEvent.Post e){var mc=Minecraft.getInstance();if(started||mc.level==null||mc.getSingleplayerServer()==null||mc.player==null)return;if(++delay<80)return;started=true;var server=mc.getSingleplayerServer();server.execute(()->{try{capture(server.overworld());}catch(Throwable t){try{Files.createDirectories(out);Files.writeString(out.resolve("failure.txt"),t.toString());}catch(Exception ignored){}t.printStackTrace();}});}
 private void capture(ServerLevel l)throws Exception{
  Files.createDirectories(out);byte[] registryManifest=Files.readAllBytes(Path.of(System.getProperty("cim.nativeVssSourceRegistry")));need(hash(registryManifest).equals("a1b1eddc6f9a308cd1581daec40f0d7a2b654c352a90c910b609767cd96131f5"),"source registry authority hash");var byId=JsonParser.parseString(new String(registryManifest,java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonObject("byNativeId");int registryCount=0;for(var state:Block.BLOCK_STATE_REGISTRY){need(BlockStateParser.serialize(state).equals(byId.get(Integer.toString(Block.BLOCK_STATE_REGISTRY.getId(state))).getAsString()),"original native source registry mismatch");registryCount++;}need(registryCount==77600,"original mod registry count");
  need(l.dimension().location().toString().equals("minecraft:overworld"),"private overworld");
  var decoder=Class.forName("dev.vox.lss.networking.client.ClientColumnProcessor").getDeclaredMethod("decodeSections",byte[].class,int.class,net.minecraft.core.Registry.class);decoder.setAccessible(true);
  var registry=l.registryAccess().registryOrThrow(Registries.BIOME);var evidence=new ArrayList<Map<String,Object>>();long states=0,biomes=0,light=0,modStates=0;int decodedSections=0,wireBytes=0,localLoaded=0;
  // Actual live loaded chunk source, no getChunk/generate requests.
  for(int z=-1;z<=1;z++)for(int x=-1;x<=1;x++){
   LevelChunk source=l.getChunkSource().getChunkNow(x,z);if(source==null)continue;localLoaded++;
   byte[] nativeBody=SectionSerializer.nativeColumn(l,source,x,z);if(nativeBody==null)continue;need(Arrays.equals(nativeBody,SectionSerializer.nativeColumn(l,source,x,z)),"original stable native serializer");
   var decoded=(VoxelColumnData.SectionData[])decoder.invoke(null,nativeBody,source.getSections().length,registry);need(decoded.length>0,"actual decoded VSS sections");
   var pkt=new VoxelColumnS2CPayload(x,z,l.dimension(),l.getGameTime(),nativeBody);
   byte[] wire;var buf=new FriendlyByteBuf(Unpooled.buffer());try{VoxelColumnS2CPayload.CODEC.encode(buf,pkt);wire=bytes(buf);var rt=VoxelColumnS2CPayload.CODEC.decode(buf);need(buf.readableBytes()==0&&rt.chunkX()==x&&rt.chunkZ()==z&&rt.dimension().equals(l.dimension())&&rt.columnTimestamp()==pkt.columnTimestamp()&&Arrays.equals(rt.shippedSections(),pkt.shippedSections()),"original native VSS packet codec exact");}finally{buf.release();}
   long localStates=0,localBiomes=0,localLight=0;var syList=new ArrayList<Integer>();
   for(var s:decoded){int sy=s.sectionY();int i=sy-l.getMinSection();need(i>=0&&i<source.getSections().length,"original decoded section index");var actual=source.getSections()[i];need(actual!=null,"source absent");syList.add(sy);
    for(int y=0;y<16;y++)for(int z2=0;z2<16;z2++)for(int x2=0;x2<16;x2++){need(actual.getBlockState(x2,y,z2)==s.section().getBlockState(x2,y,z2),"actual source state mismatch "+x+","+sy+","+z+" "+x2+","+y+","+z2);if(!BuiltInRegistries.BLOCK.getKey(actual.getBlockState(x2,y,z2).getBlock()).getNamespace().equals("minecraft"))modStates++;localStates++;}
    for(int y=0;y<4;y++)for(int z2=0;z2<4;z2++)for(int x2=0;x2<4;x2++){need(actual.getNoiseBiome(x2,y,z2).equals(s.section().getNoiseBiome(x2,y,z2)),"actual source biome mismatch");localBiomes++;}
    for(var layer:LightLayer.values()){DataLayer target=layer==LightLayer.BLOCK?s.blockLight():s.skyLight(),raw=l.getLightEngine().getLayerListener(layer).getDataLayerData(SectionPos.of(x,sy,z));if(target!=null){need(raw!=null,"source light missing");need(Arrays.equals(target.getData(),raw.getData()),"original native light mismatch");localLight+=4096;}else if(raw!=null){byte[] n=raw.getData();for(byte b:n)need(b==0,"omitted source nonzero light");}}
   }
   String stem="source-column-"+x+"-"+z;Files.write(out.resolve(stem+".vss-native"),nativeBody);Files.write(out.resolve(stem+".vss-wire"),wire);
   evidence.add(Map.of("x",x,"z",z,"actualSourceSections",syList,"statesExact",localStates,"biomesExact",localBiomes,"presentLightNibblesExact",localLight,"nativeBodySHA256",hash(nativeBody),"originalWireSHA256",hash(wire),"wireBytes",wire.length));states+=localStates;biomes+=localBiomes;light+=localLight;decodedSections+=decoded.length;wireBytes+=wire.length;
  }
  need(localLoaded>0&&states>0,"no actual private loaded VSS source columns");var r=new LinkedHashMap<String,Object>();r.put("actualOriginalVssNativeWriterAndDecoder",true);r.put("actualOriginalVssWireRoundtrip",true);r.put("actualVoxyLodGenerated",false);r.put("scope","Actual locally installed original Voxy Server Side input column serializer/decoder on real source runtime, not original Voxy LOD generation or target visual parity.");r.put("columns",evidence);r.put("loadedColumns",localLoaded);r.put("decodedSections",decodedSections);r.put("actualSourceRegistryCount",registryCount);r.put("actualSourceModCellStatesExact",modStates);r.put("actualSourceStatesExact",states);r.put("actualSourceBiomesExact",biomes);r.put("actualSourcePresentLightNibblesExact",light);r.put("originalNativeWireBytes",wireBytes);
  Files.writeString(out.resolve("complete.json"),new GsonBuilder().setPrettyPrinting().create().toJson(r));
 }
}
