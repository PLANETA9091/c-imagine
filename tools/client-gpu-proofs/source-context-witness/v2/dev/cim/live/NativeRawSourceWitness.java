package dev.cim.live;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;

/** Versioned original-source raw witness; never invokes client rendering or creates new light fields.
 * Called in the same synchronized cached NativeLightBridge as existing legacy requests. */
final class NativeRawSourceWitness {
 static final int MAGIC=0x43495257,VERSION=1,MAX=1728;
 static final String REGISTRY_SHA="a1b1eddc6f9a308cd1581daec40f0d7a2b654c352a90c910b609767cd96131f5";
 static final String CANONICAL_SHA="4aeac836da76f4c47e897117a72ad445f93bfcdf681d99e7074134ff558c6c34";
 record Attestation(UUID nonce,int count,String canonicalSha){}
 private static final Map<NativeLightBridge,Attestation> ATTESTATIONS=new WeakHashMap<>();
 static boolean isRequest(byte[] b){return b!=null&&b.length>=4&&(b[0]&255)==0x43&&(b[1]&255)==0x49&&(b[2]&255)==0x52&&(b[3]&255)==0x57;}
 private static synchronized Attestation attest(NativeLightBridge bridge)throws Exception{
   var old=ATTESTATIONS.get(bridge);if(old!=null)return old;
   if(NativeRawRegistryMap.configured()){var a=new Attestation(UUID.randomUUID(),NativeRawRegistryMap.attestAtlas(),CANONICAL_SHA);ATTESTATIONS.put(bridge,a);return a;}
   MessageDigest h=MessageDigest.getInstance("SHA-256");int count=0;
   // Actual original registry contiguous IDs, no title-only assumption or external state mappings.
   var ordered=new ArrayList<BlockState>();for(BlockState state:Block.BLOCK_STATE_REGISTRY)ordered.add(state);ordered.sort(Comparator.comparingInt(Block.BLOCK_STATE_REGISTRY::getId));
   for(BlockState state:ordered){
     int id=Block.BLOCK_STATE_REGISTRY.getId(state);if(id!=count)throw new IOException("native registry noncontiguous");
     h.update((id+"\t"+BlockStateParser.serialize(state)+"\n").getBytes(StandardCharsets.UTF_8));count++;
   }
   String digest=HexFormat.of().formatHex(h.digest());
   if(count!=77600||!CANONICAL_SHA.equals(digest))throw new IOException("original source registry manifest mismatch");
   var a=new Attestation(UUID.randomUUID(),count,digest);ATTESTATIONS.put(bridge,a);return a;
 }
 static byte[] handle(NativeLightBridge bridge,byte[] request){
   try{
    if(!Boolean.getBoolean("cim.rawVoxelOwnerTrial"))throw new IOException("raw source trial disabled");
    if(request==null||request.length>64*1024)throw new IOException("raw source request bound");
    try(var d=new DataInputStream(new ByteArrayInputStream(request));var bytes=new ByteArrayOutputStream();var out=new DataOutputStream(bytes)){
      if(d.readInt()!=MAGIC||d.readInt()!=VERSION)throw new IOException("raw source protocol mismatch");
      int op=d.readUnsignedByte();out.writeInt(MAGIC);out.writeInt(VERSION);out.writeByte(1);out.writeByte(op);
      Attestation att=attest(bridge);
      if(op==0){
        if(!REGISTRY_SHA.equals(d.readUTF())||d.read()!=-1)throw new IOException("source registry request identity");
        nonce(out,att.nonce);out.writeInt(att.count);out.writeUTF(REGISTRY_SHA);out.writeUTF(att.canonicalSha);out.flush();return bytes.toByteArray();
      }
      if(op!=1&&op!=2)throw new IOException("unknown raw source opcode");
      UUID expected=new UUID(d.readLong(),d.readLong());if(!expected.equals(att.nonce))throw new IOException("source session stale");
      String world=d.readUTF();if(world.isBlank()||world.length()>128)throw new IOException("source world identity");
      int cx=d.readInt(),cz=d.readInt();long rev=d.readLong();if(rev<0)throw new IOException("source revision");
      int n=d.readInt();if(n<1||n>MAX)throw new IOException("raw source sample bound");
      var session=bridge.rawWitnessSession(world,cx,cz,rev);BlockGetter view=session.rawWitnessWorld();
      nonce(out,att.nonce);out.writeLong(rev);out.writeInt(n);var seen=new HashSet<BlockPos>();
      for(int i=0;i<n;i++){
        int x=d.readInt(),y=d.readInt(),z=d.readInt();var pos=new BlockPos(x,y,z);
        if(x>>4!=cx||z>>4!=cz||!seen.add(pos))throw new IOException("raw source sample outside column/duplicate");
        // Existing native sample validates source center/Y, actual cached engine and contextual emission.
        int[] light=session.sample(x,y,z);BlockState state=view.getBlockState(pos);
        int wire=NativeRawRegistryMap.wire(state);if(wire<=0||wire>att.count)throw new IOException("source state outside attested atlas registry");
        out.writeInt(wire);out.writeByte(light[0]);out.writeByte(light[1]);out.writeByte(light[2]);out.writeByte(light[3]);
        out.writeByte(shape(state,view,pos,light));
        if(op==2){Context c=context(state,view,pos,att.count,session);out.writeInt(c.materialWire);out.writeShort(c.flags);}
      }
      if(d.read()!=-1)throw new IOException("raw source request trailing data");out.flush();return bytes.toByteArray();
    }
   }catch(Throwable failure){
    try(var bytes=new ByteArrayOutputStream();var out=new DataOutputStream(bytes)){
      out.writeInt(MAGIC);out.writeInt(VERSION);out.writeByte(0);String s=failure.toString();out.writeUTF(s.length()>2048?s.substring(0,2048):s);out.flush();return bytes.toByteArray();
    }catch(IOException impossible){return new byte[0];}
   }
 }
 /** Native original state/material context. No visual quads, textures,
  * lighting calculation or client renderer invocation in this opcode. */
 private record Context(int materialWire,int flags){}
 private static final int UNKNOWN_CONTEXT=1<<13;
 private static Context context(BlockState s,BlockGetter v,BlockPos p,int registrySize,NativeSourceLightField.Session session){
   try{
    if(s.hasBlockEntity()&&(!session.rawWitnessHasOriginalEntity(p)||v.getBlockEntity(p)==null))return new Context(0,UNKNOWN_CONTEXT);
    int flags=0;var nativeShape=s.getShape(v,p,CollisionContext.empty());
    // Native Direction order stable, explicit for wire compatibility.
    Direction[] order={Direction.DOWN,Direction.UP,Direction.NORTH,Direction.SOUTH,Direction.WEST,Direction.EAST};
    for(int i=0;i<order.length;i++)if(Block.isFaceFull(nativeShape,order[i]))flags|=1<<i;
    if(s.canOcclude())flags|=1<<6;
    float shade=s.getShadeBrightness(v,p);
    if(Float.floatToIntBits(shade)==Float.floatToIntBits(.2f))flags|=1<<7;
    else if(Float.floatToIntBits(shade)!=Float.floatToIntBits(1f))return new Context(0,UNKNOWN_CONTEXT);
    int lightBlock=s.getLightBlock(v,p);if(lightBlock<0||lightBlock>15)return new Context(0,UNKNOWN_CONTEXT);
    flags|=lightBlock<<8;
    if(s.isViewBlocking(v,p))flags|=1<<12;
    if(s.isSolidRender(v,p))flags|=1<<14;
    int materialWire=0;
    // The source immutable ProtoChunk contains the original BE restored from
    // raw DynamicCell NBT. Missing BE is not proof of Copycat base material.
    if(s.getBlock() instanceof com.simibubi.create.content.decoration.copycat.CopycatBlock){
     if(!(v.getBlockEntity(p) instanceof com.simibubi.create.content.decoration.copycat.CopycatBlockEntity entity))return new Context(0,UNKNOWN_CONTEXT);
     BlockState material=entity.getMaterial();if(material==null)return new Context(0,UNKNOWN_CONTEXT);
     int wire=NativeRawRegistryMap.wire(material);
     if(wire<=0||wire>registrySize)return new Context(0,UNKNOWN_CONTEXT);
     materialWire=wire;
    }
    return new Context(materialWire,flags);
   }catch(RuntimeException unsupported){return new Context(0,UNKNOWN_CONTEXT);}
 }
 private static void nonce(DataOutputStream d,UUID n)throws IOException{d.writeLong(n.getMostSignificantBits());d.writeLong(n.getLeastSignificantBits());}
 private static boolean full(VoxelShape s){var boxes=s.toAabbs();if(boxes.size()!=1)return false;var b=boxes.getFirst();return b.minX==0&&b.minY==0&&b.minZ==0&&b.maxX==1&&b.maxY==1&&b.maxZ==1;}
 /** 0 unsupported, 1 actual source air/empty, 2 actual opaque full source geometry/occlusion.
  * World-context tests run on immutable original BlockGetter, not EmptyBlockGetter. */
 private static int shape(BlockState s,BlockGetter v,BlockPos p,int[] light){
   try{
    var ctx=CollisionContext.empty();
    if(s.isAir())return light[2]==0&&light[3]==0&&s.getFluidState().isEmpty()&&s.getShape(v,p,ctx).isEmpty()&&s.getCollisionShape(v,p,ctx).isEmpty()&&s.getOcclusionShape(v,p).isEmpty()?1:0;
    if(s.hasBlockEntity()||!s.getFluidState().isEmpty()||s.hasOffsetFunction()||!s.canOcclude()||s.useShapeForLightOcclusion()||light[2]!=1||light[3]!=0||
       !s.isCollisionShapeFullBlock(v,p)||s.getLightBlock(v,p)!=15||s.propagatesSkylightDown(v,p)||Float.floatToIntBits(s.getShadeBrightness(v,p))!=Float.floatToIntBits(.2f)||
       !full(s.getShape(v,p,ctx))||!full(s.getCollisionShape(v,p,ctx))||!full(s.getOcclusionShape(v,p)))return 0;
    for(Direction d:Direction.values())if(!full(s.getFaceOcclusionShape(v,p,d)))return 0;
    return 2;
   }catch(RuntimeException unsupported){return 0;}
 }
}
