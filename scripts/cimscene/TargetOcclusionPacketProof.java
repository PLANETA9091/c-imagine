package dev.cim.proof;
import io.netty.buffer.Unpooled;
import it.unimi.dsi.fastutil.shorts.Short2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.NoteBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.bukkit.Bukkit;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.plugin.java.JavaPlugin;
import java.lang.reflect.*;
import java.util.*;
import java.util.function.BiPredicate;
import java.nio.file.*;
/** Private isolated server probe. No live packet interceptor or global carrier allocation. */
public final class TargetOcclusionPacketProof extends JavaPlugin {
 static final BlockState BARRIER=Blocks.BARRIER.defaultBlockState();
 static final BlockState ALIAS=Blocks.NOTE_BLOCK.defaultBlockState().setValue(NoteBlock.NOTE,24).setValue(NoteBlock.POWERED,false);
 static final BlockState ESCAPE=ALIAS.setValue(NoteBlock.POWERED,true);
 static int assertions;
 static void check(boolean b,String what){if(!b)throw new AssertionError(what);assertions++;}
 static BlockState map(BlockPos p, BlockState original,BiPredicate<BlockPos,BlockState> certified){
   if(original==ALIAS)return ESCAPE;
   if(original==BARRIER&&certified.test(p,original))return ALIAS;
   return original;
 }
 record Rewritten(ClientboundLevelChunkWithLightPacket packet,int changed,int rawSections){}
 static byte[] bytes(FriendlyByteBuf b){byte[] a=new byte[b.readableBytes()];b.getBytes(b.readerIndex(),a);return a;}
 static Rewritten rewrite(ServerLevel level, ClientboundLevelChunkWithLightPacket packet,BiPredicate<BlockPos,BlockState> certified) throws Exception{
   var data=packet.chunkData();
   // Only fully processed, ordinary packets: never reconstruct anti-xray/incomplete or associated extra packets.
   if(!packet.isReady()||!packet.getExtraPackets().isEmpty())throw new IllegalStateException("unready/extra packets");
   var in=data.getReadBuffer();
   var out=new FriendlyByteBuf(Unpooled.buffer(in.readableBytes()));
   int changed=0,raw=0;
   try{
    for(int sy=level.getMinSectionY();sy<level.getMinSectionY()+level.getSectionsCount();sy++){
     var section=new LevelChunkSection(level.palettedContainerFactory());
     int start=in.readerIndex();
     section.read(in);
     int end=in.readerIndex(),count=0;
     if(section.maybeHas(s->s==BARRIER||s==ALIAS)){
      for(int y=0;y<16;y++)for(int z=0;z<16;z++)for(int x=0;x<16;x++){
       var original=section.getBlockState(x,y,z);
       if(original!=BARRIER&&original!=ALIAS)continue;
       var pos=new BlockPos(packet.x()*16+x,sy*16+y,packet.z()*16+z);
       var next=map(pos,original,certified);
       if(next!=original){section.setBlockState(x,y,z,next);count++;}
      }
     }
     if(count==0){out.writeBytes(in,start,end-start);raw++;}else section.write(out);
     changed+=count;
    }
    if(in.isReadable())throw new IllegalStateException("trailing raw bytes "+in.readableBytes());
    if(changed==0)return new Rewritten(packet,0,raw);
    Field tags=ClientboundLevelChunkPacketData.class.getDeclaredField("blockEntitiesData");tags.setAccessible(true);
    Constructor<ClientboundLevelChunkPacketData> ctor=ClientboundLevelChunkPacketData.class.getDeclaredConstructor(Map.class,byte[].class,List.class);ctor.setAccessible(true);
    var result=ctor.newInstance(data.getHeightmaps(),bytes(out),tags.get(data));
    result.setReady(true);
    return new Rewritten(new ClientboundLevelChunkWithLightPacket(packet.x(),packet.z(),result,packet.lightData()),changed,raw);
   }finally{in.release();out.release();}
 }
 static ClientboundLevelChunkWithLightPacket wire(ServerLevel level,ClientboundLevelChunkWithLightPacket p){
   var buf=new RegistryFriendlyByteBuf(Unpooled.buffer(),level.registryAccess());
   try{ClientboundLevelChunkWithLightPacket.STREAM_CODEC.encode(buf,p);var next=ClientboundLevelChunkWithLightPacket.STREAM_CODEC.decode(buf);check(!buf.isReadable(),"native stream consumed");return next;}finally{buf.release();}
 }
 static byte[] lightBytes(ClientboundLightUpdatePacketData data){
  var buf=Unpooled.buffer();try{ClientboundLightUpdatePacketData.STREAM_CODEC.encode(buf,data);byte[] bytes=new byte[buf.readableBytes()];buf.readBytes(bytes);return bytes;}finally{buf.release();}
 }
 static List<byte[]> sectionSpans(ServerLevel level,ClientboundLevelChunkWithLightPacket p){
  var spans=new ArrayList<byte[]>();var in=p.chunkData().getReadBuffer();try{
   for(int i=0;i<level.getSectionsCount();i++){int start=in.readerIndex();new LevelChunkSection(level.palettedContainerFactory()).read(in);var span=new byte[in.readerIndex()-start];in.getBytes(start,span);spans.add(span);}
   check(!in.isReadable(),"raw spans consumed");return spans;
  }finally{in.release();}
 }
 static List<LevelChunkSection> sections(ServerLevel level,ClientboundLevelChunkWithLightPacket p){
  var out=new ArrayList<LevelChunkSection>();var in=p.chunkData().getReadBuffer();try{
   for(int i=level.getMinSectionY();i<level.getMinSectionY()+level.getSectionsCount();i++){var sec=new LevelChunkSection(level.palettedContainerFactory());sec.read(in);out.add(sec);}
   check(!in.isReadable(),"all sections");return out;
  }finally{in.release();}
 }
 static Map<String,String> entities(ClientboundLevelChunkWithLightPacket p){
  var out=new TreeMap<String,String>();p.chunkData().forEachBlockEntityTag(p.x(),p.z(),(pos,type,tag)->out.put(pos.toString(),type.toString()+":"+tag));return out;
 }
 public void onEnable(){Bukkit.getScheduler().runTask(this,()->{
   try{
    ServerLevel level=((CraftWorld)Bukkit.getWorlds().getFirst()).getHandle();
    var chunk=(LevelChunk)level.getChunk(8,8);
    var marked=new BlockPos(130,100,130);var unmarked=new BlockPos(131,100,130);var genuine=new BlockPos(132,100,130);
    var originalEscape=new BlockPos(133,100,130);var ordinary=new BlockPos(134,100,130);var chest=new BlockPos(135,100,130);
    // Detached real native chunk shares live world's registry/factory, not its storage.
    var fixture=new LevelChunk(level,chunk.getPos());
    var sec=fixture.getSection(fixture.getSectionIndex(marked.getY()));
    for(var e:Map.of(marked,BARRIER,unmarked,BARRIER,genuine,ALIAS,originalEscape,ESCAPE,ordinary,Blocks.STONE.defaultBlockState(),chest,Blocks.CHEST.defaultBlockState()).entrySet()){
      var p=e.getKey();sec.setBlockState(p.getX()&15,p.getY()&15,p.getZ()&15,e.getValue());
    }
    var be=new net.minecraft.world.level.block.entity.ChestBlockEntity(chest,Blocks.CHEST.defaultBlockState());fixture.setBlockEntity(be);
    sec.setNoiseBiome(1,1,1,level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.BIOME).getOrThrow(net.minecraft.world.level.biome.Biomes.DESERT));
    sec.setNoiseBiome(2,1,1,level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.BIOME).getOrThrow(net.minecraft.world.level.biome.Biomes.FOREST));
    net.minecraft.world.level.levelgen.Heightmap.primeHeightmaps(fixture,EnumSet.allOf(net.minecraft.world.level.levelgen.Heightmap.Types.class));
    var original=new ClientboundLevelChunkWithLightPacket(fixture,level.getLightEngine(),null,null,false);
    original.setReady(true);
    var raw=bytes(original.chunkData().getReadBuffer());
    var certified=(BiPredicate<BlockPos,BlockState>)((p,s)->p.equals(marked)&&s==BARRIER);
    var r=rewrite(level,original,certified);
    check(r.changed()==2,"two exact mapped cells");check(r.rawSections()==fixture.getSectionsCount()-1,"only one section changed");
    check(Arrays.equals(raw,bytes(original.chunkData().getReadBuffer())),"input packet immutable");
    check(r.packet().lightData()==original.lightData(),"exact original light object");
    check(r.packet().chunkData().getHeightmaps()==original.chunkData().getHeightmaps(),"exact original heightmaps object");
    check(original.chunkData().getHeightmaps().size()>=2,"nonvacuous heightmaps");
    check(!original.lightData().skyYMask().isEmpty()||!original.lightData().emptySkyYMask().isEmpty(),"nonvacuous native light data");
    check(!sec.getNoiseBiome(1,1,1).equals(sec.getNoiseBiome(2,1,1)),"mixed native biome fixture");
    check(!entities(original).isEmpty(),"nonvacuous BE");check(entities(original).equals(entities(r.packet())),"exact BE tags");
    var nativeOriginal=wire(level,original);var nativeChanged=wire(level,r.packet());
    requireSections(level,fixture,nativeOriginal,nativeChanged,certified);
    check(entities(nativeOriginal).equals(entities(nativeChanged)),"wire BE parity");
    check(Arrays.equals(lightBytes(nativeOriginal.lightData()),lightBytes(nativeChanged.lightData())),"wire light bytes identical");
    check(nativeOriginal.chunkData().getHeightmaps().keySet().equals(nativeChanged.chunkData().getHeightmaps().keySet()),"wire heightmap keys equal");
    var spansA=sectionSpans(level,nativeOriginal);var spansB=sectionSpans(level,nativeChanged);int equal=0;
    for(int i=0;i<spansA.size();i++)if(Arrays.equals(spansA.get(i),spansB.get(i)))equal++;
    check(equal==r.rawSections(),"wire untouched raw spans identical");
    for(var key:nativeOriginal.chunkData().getHeightmaps().keySet())check(Arrays.equals(nativeOriginal.chunkData().getHeightmaps().get(key),nativeChanged.chunkData().getHeightmaps().get(key)),"wire heightmaps "+key);
    check(fixture.getBlockState(marked)==BARRIER&&fixture.getBlockState(genuine)==ALIAS,"authoritative fixture unchanged");
    check(level.getBlockState(marked)!=ALIAS,"actual world not edited");
    check(map(unmarked,BARRIER,certified)==BARRIER&&map(marked,Blocks.STONE.defaultBlockState(),certified)==Blocks.STONE.defaultBlockState(),"invalid source fail closed");
    check(ALIAS.getValue(NoteBlock.NOTE).equals(ESCAPE.getValue(NoteBlock.NOTE))&&ALIAS.getValue(NoteBlock.INSTRUMENT)==ESCAPE.getValue(NoteBlock.INSTRUMENT),"same note/instrument");
    original.setReady(false);boolean rejected=false;try{rewrite(level,original,certified);}catch(IllegalStateException expected){rejected=true;}check(rejected,"unready rejected");
    // Native section update encoding/decoding, same mapping, original untouched.
    var m=new Short2ObjectOpenHashMap<BlockState>();for(var p:List.of(marked,unmarked,genuine,originalEscape,ordinary,chest))m.put(SectionPos.sectionRelativePos(p),fixture.getBlockState(p));
    var update=new ClientboundSectionBlocksUpdatePacket(SectionPos.of(marked),m);var dest=new Short2ObjectOpenHashMap<BlockState>();
    update.runUpdates((p,s)->dest.put(SectionPos.sectionRelativePos(p),map(p.immutable(),s,certified)));
    var mapped=new ClientboundSectionBlocksUpdatePacket(SectionPos.of(marked),dest);
    var buf=new FriendlyByteBuf(Unpooled.buffer());try{ClientboundSectionBlocksUpdatePacket.STREAM_CODEC.encode(buf,mapped);var decoded=ClientboundSectionBlocksUpdatePacket.STREAM_CODEC.decode(buf);decoded.runUpdates((p,s)->check(s==map(p.immutable(),fixture.getBlockState(p),certified),"native update "+p));check(!buf.isReadable(),"section update consumed");}finally{buf.release();}
    var single=new ClientboundBlockUpdatePacket(marked,map(marked,BARRIER,certified));check(single.getPos().equals(marked)&&single.getBlockState()==ALIAS,"native single update");
    String proof="CIM PACKET PROOF PASS assertions="+assertions+" changed="+r.changed()+" byteExactSections="+r.rawSections()+" cells="+(fixture.getSectionsCount()*4096)+" biomeSamples="+(fixture.getSectionsCount()*64)+" blockEntities="+entities(original).size();
    Files.writeString(Path.of("packet-proof-result.txt"),proof+"\n");getLogger().info(proof);
   }catch(Throwable failure){failure.printStackTrace();getLogger().severe("CIM PACKET PROOF FAILED "+failure);}
   Bukkit.shutdown();
 });}
 static void requireSections(ServerLevel level,LevelChunk fixture,ClientboundLevelChunkWithLightPacket a,ClientboundLevelChunkWithLightPacket b,BiPredicate<BlockPos,BlockState> certified){
  var aa=sections(level,a);var bb=sections(level,b);
  for(int n=0;n<aa.size();n++){
   var x=aa.get(n);var y=bb.get(n);int sy=level.getMinSectionY()+n;
   for(int j=0;j<16;j++)for(int k=0;k<16;k++)for(int i=0;i<16;i++){
    var pos=new BlockPos(a.x()*16+i,sy*16+j,a.z()*16+k);
    check(x.getBlockState(i,j,k)==fixture.getBlockState(pos),"source cell "+pos);
    check(y.getBlockState(i,j,k)==map(pos,x.getBlockState(i,j,k),certified),"mapped cell "+pos);
   }
   for(int j=0;j<4;j++)for(int k=0;k<4;k++)for(int i=0;i<4;i++)check(x.getNoiseBiome(i,j,k).equals(y.getNoiseBiome(i,j,k)),"biome parity");
  }
 }
}
