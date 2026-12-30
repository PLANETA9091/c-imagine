package dev.cim.contextwitnessproof;
import com.google.gson.*;
import dev.cim.live.NativeLightBridge;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import java.io.*;
import java.util.*;
import java.nio.file.*;

@Mod("cim_context_witness_proof")
public final class SourceContextWitnessProbe {
 static final int LEGACY=0x43494d42,RAW=0x43495257,VERSION=1,MIN=-64,HEIGHT=16;
 static final String REG="a1b1eddc6f9a308cd1581daec40f0d7a2b654c352a90c910b609767cd96131f5";
 static final String DIGEST="4aeac836da76f4c47e897117a72ad445f93bfcdf681d99e7074134ff558c6c34";
 final String output=System.getProperty("cim.contextWitnessProof"),input=System.getProperty("cim.contextWitnessHistoricalInput");
 boolean started;static int checks;
 public SourceContextWitnessProbe(){if(output!=null&&input!=null&&net.neoforged.fml.loading.FMLEnvironment.dist.isClient())NeoForge.EVENT_BUS.addListener(this::tick);}
 void tick(ClientTickEvent.Post ignored){
  if(started||output==null)return;var mc=Minecraft.getInstance();if(mc.level==null||mc.getSingleplayerServer()==null||mc.player==null||mc.getOverlay()!=null)return;
  started=true;var registry=mc.level.registryAccess();Thread t=new Thread(()->{
   try{Path out=Path.of(output);Files.createDirectory(out);run(new NativeLightBridge(registry),registry,out,Path.of(input));}
   catch(Throwable e){try{var w=new StringWriter();e.printStackTrace(new PrintWriter(w));Files.writeString(Path.of(output,"failure.txt"),w.toString());}catch(Exception ignored2){}org.slf4j.LoggerFactory.getLogger("cim-context-witness-proof").error("native witness failure",e);}
  },"CIM-private-context-witness-CPU");t.setDaemon(true);t.start();
 }
 static void check(boolean yes,String msg){checks++;if(!yes)throw new AssertionError(msg);}
 record P(int x,int y,int z){int cx(){return x>>4;}int cz(){return z>>4;}}
 record Cell(P pos,String state,byte[] nativeBe){}
 record W(int wire,int block,int sky,int occ,int emission,int shape,int material,int flags){}
 static P pos(JsonArray x){return new P(x.get(0).getAsInt(),x.get(1).getAsInt(),x.get(2).getAsInt());}
 static byte[] section(int cx,int cz,Map<P,Cell> input)throws Exception{
  var palette=new LinkedHashMap<String,Integer>();short[] ids=new short[4096];int cursor=0;
  for(int y=MIN;y<MIN+HEIGHT;y++)for(int z=cz*16;z<cz*16+16;z++)for(int x=cx*16;x<cx*16+16;x++){
   var cell=input.get(new P(x,y,z));String name=cell==null?"minecraft:air":cell.state;
   Integer i=palette.get(name);if(i==null){i=palette.size();palette.put(name,i);}ids[cursor++]=(short)(int)i;
  }
  var bytes=new ByteArrayOutputStream();try(var d=new DataOutputStream(bytes)){d.writeInt(0x43494d53);d.writeInt(1);d.writeShort(palette.size());for(String s:palette.keySet())d.writeUTF(s);for(short i:ids)d.writeShort(i);}return bytes.toByteArray();
 }
 static DataInputStream raw(NativeLightBridge b,byte[] req,int op,boolean success)throws Exception{
  var d=new DataInputStream(new ByteArrayInputStream(b.call(req)));check(d.readInt()==RAW&&d.readInt()==VERSION,"raw header");int status=d.readUnsignedByte();
  if(!success){check(status==0,"invalid accepted");d.readUTF();return d;}
  if(status!=1)throw new IOException("raw context "+d.readUTF());check(d.readUnsignedByte()==op,"opcode");return d;
 }
 static UUID attest(NativeLightBridge b)throws Exception{
  var bytes=new ByteArrayOutputStream();try(var d=new DataOutputStream(bytes)){d.writeInt(RAW);d.writeInt(VERSION);d.writeByte(0);d.writeUTF(REG);}
  try(var d=raw(b,bytes.toByteArray(),0,true)){var nonce=new UUID(d.readLong(),d.readLong());check(d.readInt()==77600,"registry count");check(d.readUTF().equals(REG)&&d.readUTF().equals(DIGEST),"registry digest");check(d.read()==-1,"attestation tail");return nonce;}
 }
 static boolean full(NativeLightBridge b,String world,P center,long rev,Map<P,Cell> cells,P omit,boolean allowRefusal)throws Exception{
  var bytes=new ByteArrayOutputStream();try(var d=new DataOutputStream(bytes)){
   d.writeInt(LEGACY);d.writeInt(VERSION);d.writeByte(4);d.writeUTF(world);d.writeInt(center.cx());d.writeInt(center.cz());d.writeLong(rev);d.writeLong(-1);d.writeInt(MIN);d.writeInt(HEIGHT);d.writeBoolean(true);d.writeInt(9);
   for(int cz=center.cz()-1;cz<=center.cz()+1;cz++)for(int cx=center.cx()-1;cx<=center.cx()+1;cx++){
    d.writeInt(cx);d.writeInt(cz);d.writeInt(1);byte[] q=section(cx,cz,cells);d.writeInt(q.length);d.write(q);
    d.writeBoolean(true);var dynamic=new ArrayList<Cell>();for(var c:cells.values())if(c.nativeBe!=null&&!c.pos.equals(omit)&&c.pos.cx()==cx&&c.pos.cz()==cz)dynamic.add(c);
    d.writeInt(dynamic.size());for(var c:dynamic){d.writeInt(c.pos.x);d.writeInt(c.pos.y);d.writeInt(c.pos.z);d.writeInt(c.nativeBe.length);d.write(c.nativeBe);}
    d.writeBoolean(false); // no extra auxiliary NBT, historical input only native known BE records
   }
  }
  try(var d=new DataInputStream(new ByteArrayInputStream(b.call(bytes.toByteArray())))){
   check(d.readInt()==LEGACY&&d.readInt()==VERSION,"legacy context header");int status=d.readUnsignedByte();check(d.readLong()==rev,"context revision");
   if(status!=1){String failure=d.readUTF();if(allowRefusal)return false;throw new IOException("legacy full "+failure);}
   check(d.readBoolean(),"legacy full result");return true;
  }
 }
 static List<W> witness(NativeLightBridge b,int op,UUID nonce,String world,P center,long rev,List<P> positions,boolean success)throws Exception{
  var bytes=new ByteArrayOutputStream();try(var d=new DataOutputStream(bytes)){d.writeInt(RAW);d.writeInt(VERSION);d.writeByte(op);d.writeLong(nonce.getMostSignificantBits());d.writeLong(nonce.getLeastSignificantBits());d.writeUTF(world);d.writeInt(center.cx());d.writeInt(center.cz());d.writeLong(rev);d.writeInt(positions.size());for(var p:positions){d.writeInt(p.x);d.writeInt(p.y);d.writeInt(p.z);}}
  try(var d=raw(b,bytes.toByteArray(),op,success)){
   if(!success)return List.of();check(nonce.equals(new UUID(d.readLong(),d.readLong()))&&d.readLong()==rev&&d.readInt()==positions.size(),"source witness identity");
   var r=new ArrayList<W>();for(var p:positions){int w=d.readInt(),block=d.readUnsignedByte(),sky=d.readUnsignedByte(),occ=d.readUnsignedByte(),em=d.readUnsignedByte(),shape=d.readUnsignedByte();r.add(new W(w,block,sky,occ,em,shape,op==2?d.readInt():0,op==2?d.readUnsignedShort():0));}check(d.read()==-1,"raw witness tail");return List.copyOf(r);
  }
 }
 static void drop(NativeLightBridge b,String world,P center,long rev)throws Exception{
  var bytes=new ByteArrayOutputStream();try(var d=new DataOutputStream(bytes)){d.writeInt(LEGACY);d.writeInt(VERSION);d.writeByte(2);d.writeUTF(world);d.writeInt(center.cx());d.writeInt(center.cz());d.writeLong(rev);d.writeLong(rev);}
  try(var d=new DataInputStream(new ByteArrayInputStream(b.call(bytes.toByteArray())))){check(d.readInt()==LEGACY&&d.readInt()==VERSION&&d.readUnsignedByte()==1&&d.readLong()==rev,"legacy drop");}
 }
 static void run(NativeLightBridge b,net.minecraft.core.RegistryAccess access,Path out,Path input)throws Exception{
  check(Boolean.getBoolean("cim.rawVoxelOwnerTrial"),"private source trial");UUID nonce=attest(b);check(nonce.equals(attest(b)),"stable original registry session");
  var states=new HashMap<String,Integer>();for(BlockState s:Block.BLOCK_STATE_REGISTRY)states.put(BlockStateParser.serialize(s),Block.BLOCK_STATE_REGISTRY.getId(s)+1);
  var paths=Files.list(input).filter(x->x.getFileName().toString().endsWith(".requests.json")).sorted().toList();check(paths.size()==4,"four genuine historical owner raw contexts");
  var results=new JsonArray();int materialRows=0,allRows=0,knownContext=0;boolean testedMissing=false;
  for(Path file:paths){
   var q=JsonParser.parseString(Files.readString(file)).getAsJsonObject();P center=pos(q.getAsJsonArray("pos"));String world="CIM-private-context-"+q.get("request").getAsString();var cells=new LinkedHashMap<P,Cell>();
   for(var el:q.getAsJsonArray("cells")){var c=el.getAsJsonObject();P p=pos(c.getAsJsonArray("pos"));String state=c.get("state").getAsString();check(p.y>=MIN&&p.y<MIN+HEIGHT ,"known source historical cell height");var be=c.get("be");cells.put(p,new Cell(p,state,be==null||be.isJsonNull()?null:Base64.getDecoder().decode(be.getAsString())));}
   check(cells.size()==125,"historical exact source 125 cells");check(full(b,world,center,1,cells,null,false),"native actual context full");
   var positions=new ArrayList<>(cells.keySet());positions.removeIf(p->p.cx()!=center.cx()||p.cz()!=center.cz());check(positions.size()==125,"all raw known cells within original source column");
   var old=witness(b,1,nonce,world,center,1,positions,true);var now=witness(b,2,nonce,world,center,1,positions,true);var rows=new JsonArray();
   for(int i=0;i<positions.size();i++){P p=positions.get(i);var c=cells.get(p);W o=old.get(i),n=now.get(i);
    check(o.wire==n.wire&&o.block==n.block&&o.sky==n.sky&&o.occ==n.occ&&o.emission==n.emission&&o.shape==n.shape,"legacy opcode1 row exactly preserved");
    check(states.get(c.state)==n.wire,"actual source registry state exact");
    if((n.flags&(1<<13))==0)knownContext++;
    boolean copy=c.state.startsWith("create:copycat_panel")||c.state.startsWith("create:copycat_step");
    if(copy&&c.nativeBe!=null){
      var tag=NbtIo.read(new DataInputStream(new ByteArrayInputStream(c.nativeBe)),NbtAccounter.create(2097152));
      BlockState material=NbtUtils.readBlockState(access.lookupOrThrow(Registries.BLOCK),tag.getCompound("Material"));
      check(n.material==Block.BLOCK_STATE_REGISTRY.getId(material)+1,"actual immutable BE material exact");
      check((n.flags&(1<<13))==0,"actual Copycat contextual flags known");
      materialRows++;
    }else if(!copy){check(n.material==0,"noncopycat material sentinel");if(c.state.startsWith("create:cogwheel")&&c.nativeBe==null)check((n.flags&(1<<13))!=0,"unknown original cogwheel BE refuses");}
    JsonObject row=new JsonObject();row.add("position",new Gson().toJsonTree(List.of(p.x,p.y,p.z)));row.addProperty("state",c.state);row.addProperty("stateWire",n.wire);row.addProperty("materialWire",n.material);row.addProperty("flags",n.flags);rows.add(row);
    allRows++;
   }
   witness(b,2,nonce,world,center,2,positions,false);drop(b,world,center,1);
   if(!testedMissing){
    String missingWorld=world+"-missing-be";boolean accepted=full(b,missingWorld,center,1,cells,center,true);
    if(accepted){var neg=witness(b,2,nonce,missingWorld,center,1,List.of(center),true).getFirst();check(neg.material==0&&(neg.flags&(1<<13))!=0,"absent BE refuses, no guessed base");drop(b,missingWorld,center,1);}
    testedMissing=true;
   }
   var result=new JsonObject();result.addProperty("sourceRequest",q.get("request").getAsString());result.add("rows",rows);results.add(result);Files.writeString(out.resolve("partial.json"),new GsonBuilder().setPrettyPrinting().create().toJson(results)+"\n");
  }
  JsonObject r=new JsonObject();r.addProperty("checks",checks);r.addProperty("actualHistoricalSourceContexts",paths.size());r.addProperty("actualHistoricalSourceRows",allRows);r.addProperty("knownActualNativeContextFlags",knownContext);r.addProperty("actualNativeCopycatMaterialRows",materialRows);r.addProperty("missingBEControlFailClosed",testedMissing);r.addProperty("outsideHistorical5CubeIsControlledAir",true);r.addProperty("actualOwnerActivation",false);r.add("contexts",results);
  Files.writeString(out.resolve("complete.json"),new GsonBuilder().setPrettyPrinting().create().toJson(r)+"\n");
 }
}
