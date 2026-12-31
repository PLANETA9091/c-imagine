import com.google.gson.*;
import com.mojang.blaze3d.vertex.*;
import com.mojang.renderpearl.api.pipeline.*;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.*;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.client.renderer.entity.state.*;
import net.minecraft.client.renderer.rendertype.*;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import java.io.*;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;
import org.joml.Matrix4f;
import org.joml.Matrix3f;
import net.minecraft.server.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.vehicle.VehicleEntity;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.phys.Vec3;
import net.minecraft.network.*;
import net.minecraft.network.protocol.game.*;
import net.minecraft.network.syncher.*;
import io.netty.buffer.Unpooled;
import io.netty.buffer.ByteBufUtil;

public final class NativeDepthGeometryProbe {
  static int bits(float f){return Float.floatToRawIntBits(f);}
  static float number(JsonObject o,String key){return Float.intBitsToFloat(o.get(key).getAsInt());}
  static float[] values(JsonArray a){float[] f=new float[a.size()];for(int i=0;i<f.length;i++)f[i]=Float.intBitsToFloat(a.get(i).getAsInt());return f;}
  static void need(boolean b,String why){if(!b)throw new AssertionError(why);}
  static Object field(Object o,Class<?> c,String n)throws Exception{Field f=c.getDeclaredField(n);f.setAccessible(true);return f.get(o);}
  static final class Vertices implements VertexConsumer{
    List<int[]> xyz=new ArrayList<>(); List<int[]> uv=new ArrayList<>(); List<int[]> normals=new ArrayList<>();
    public VertexConsumer addVertex(float x,float y,float z){xyz.add(new int[]{bits(x),bits(y),bits(z)});return this;}
    public VertexConsumer setColor(int r,int g,int b,int a){return this;}
    public VertexConsumer setColor(int x){return this;}
    public VertexConsumer setUv(float u,float v){uv.add(new int[]{bits(u),bits(v)});return this;}
    public VertexConsumer setUv1(int u,int v){return this;}
    public VertexConsumer setUv2(int u,int v){return this;}
    public VertexConsumer setUv3(float u,float v){return this;}
    public VertexConsumer setNormal(float x,float y,float z){normals.add(new int[]{bits(x),bits(y),bits(z)});return this;}
    public VertexConsumer setLineWidth(float w){return this;}
  }
  static List<Map<String,Object>> capture(BoatRenderer renderer, BoatRenderState s, PoseStack stack)throws Exception{
    Object mask=field(renderer,BoatRenderer.class,"waterPatchModel");
    List<Map<String,Object>> result=new ArrayList<>();
    SubmitNodeCollector collector=(SubmitNodeCollector)Proxy.newProxyInstance(SubmitNodeCollector.class.getClassLoader(),new Class[]{SubmitNodeCollector.class},(p,m,a)->{
      if(m.getName().equals("submitModel")&&a.length==7&&a[3] instanceof Identifier ident){
        var model=(Model<Object>)a[0];var state=a[1];var pose=(PoseStack)a[2];
        model.setupAnim(state);
        Vertices v=new Vertices(); model.renderToBuffer(pose,v,(int)a[4],(int)a[5],-1);
        Map<String,Object> r=new LinkedHashMap<>();
        r.put("isExactNativeMaskModel",model==mask);r.put("nativeModelClass",model.getClass().getName());
        r.put("nativeTextureArgument",ident.toString());r.put("positionsF32Bits",v.xyz);r.put("uvF32Bits",v.uv);r.put("normalsF32Bits",v.normals);
        if(model!=mask){var pipeline=model.renderType(ident).pipeline();r.put("nativeBodyPipeline",pipeline.getLocation().toString());r.put("nativeBodyShaderDefines",pipeline.getShaderDefines().values());}
        result.add(r);
        return null;
      }
      throw new AssertionError("Unexpected native submit "+m);
    });
    renderer.submit(s,stack,collector,null);return result;
  }
  static BoatRenderState state(JsonObject j){
    BoatRenderState s=new BoatRenderState(); s.yRot=number(j,"actualNativeRendererYawBits");s.isUnderWater=false;
    // Exact fixture actual original source synched data and branch values are checked by Python.
    s.hurtTime=-number(j,"sourcePartialBits");s.damageTime=0;s.hurtDir=1;s.bubbleAngle=0;
    s.lightCoords=j.get("actualNativeRendererPackedLight").getAsInt();
    s.outlineColor=EntityRenderState.NO_OUTLINE; return s;
  }
  static PoseStack input(JsonObject j){
    PoseStack p=new PoseStack();p.last().pose().set(values(j.getAsJsonArray("actualNativeDispatcherInputPoseBits")));
    p.last().normal().set(values(j.getAsJsonArray("actualNativeDispatcherInputNormalBits")));return p;
  }
  static Map<String,Object> desc(String route,RenderType r)throws Exception{
    RenderPipeline p=r.pipeline();var s=field(r,RenderType.class,"state");
    Map<?,?> textures=(Map<?,?>)field(s,s.getClass(),"textures");
    Object oit=field(s,s.getClass(),"oitPipelineSet");
    return Map.of("route",route,"pipeline",p.getLocation().toString(),"depthWrite",p.getDepthStencilState().writeDepth(),"depthTest",p.getDepthStencilState().depthTest().toString(),"colorStates",p.getColorTargetStates().toString(),"cull",p.isCull(),"hasOIT",oit!=null,"textures",textures.keySet().toString(),"solidModelPhase",r.forceSolidModelPhase());
  }
  static <T> SynchedEntityData.DataValue<T> data(Class<?> c,String key,T value)throws Exception{
    var a=(EntityDataAccessor<T>)field(null,c,key);return SynchedEntityData.DataValue.create(a,value);
  }
  static Map<String,Object> packet(JsonObject j,EntityType<?> type, int eid)throws Exception{
    var xyz=j.getAsJsonArray("sourceCurrentPosition");
    var pos=new Vec3(xyz.get(0).getAsDouble(),xyz.get(1).getAsDouble(),xyz.get(2).getAsDouble());
    float yaw=number(j,"actualNativeRendererYawBits");
    UUID uuid=UUID.nameUUIDFromBytes(("CIM-private-depth-probe:"+j.get("sourceUUID").getAsString()).getBytes(java.nio.charset.StandardCharsets.UTF_8));
    RegistryAccess access=RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
    var buf=new RegistryFriendlyByteBuf(Unpooled.buffer(),access);
    var add=new ClientboundAddEntityPacket(eid,uuid,pos.x,pos.y,pos.z,0,yaw,type,0,Vec3.ZERO,yaw);
    ClientboundAddEntityPacket.STREAM_CODEC.encode(buf,add);
    String addHex=ByteBufUtil.hexDump(buf);
    var add2=ClientboundAddEntityPacket.STREAM_CODEC.decode(buf);
    need(add2.getId()==eid&&add2.getUUID().equals(uuid)&&add2.getType()==type&&add2.getX()==pos.x&&add2.getY()==pos.y&&add2.getZ()==pos.z,"native add packet");
    need(Math.abs(Math.IEEEremainder(add2.getYRot()-yaw,360))<1e-6&&buf.readableBytes()==0,"native add exact yaw/packet extent");
    buf.clear();
    var flags=List.<SynchedEntityData.DataValue<?>>of(data(Entity.class,"DATA_SHARED_FLAGS_ID",(byte)0x20),data(Entity.class,"DATA_SILENT",true),data(Entity.class,"DATA_NO_GRAVITY",true),data(VehicleEntity.class,"DATA_ID_HURT",0),data(VehicleEntity.class,"DATA_ID_HURTDIR",1),data(VehicleEntity.class,"DATA_ID_DAMAGE",0f),data(AbstractBoat.class,"DATA_ID_PADDLE_LEFT",false),data(AbstractBoat.class,"DATA_ID_PADDLE_RIGHT",false),data(AbstractBoat.class,"DATA_ID_BUBBLE_TIME",0));
    var packet=new ClientboundSetEntityDataPacket(eid,flags);
    ClientboundSetEntityDataPacket.STREAM_CODEC.encode(buf,packet);
    String metadataHex=ByteBufUtil.hexDump(buf);
    var decoded=ClientboundSetEntityDataPacket.STREAM_CODEC.decode(buf);
    need(decoded.id()==eid&&decoded.packedItems().equals(flags)&&buf.readableBytes()==0,"native metadata packet roundtrip");
    buf.clear();
    var remove=new ClientboundRemoveEntitiesPacket(eid);ClientboundRemoveEntitiesPacket.STREAM_CODEC.encode(buf,remove);
    String removeHex=ByteBufUtil.hexDump(buf);var remove2=ClientboundRemoveEntitiesPacket.STREAM_CODEC.decode(buf);
    need(remove2.entityIds().contains(eid)&&remove2.entityIds().size()==1&&buf.readableBytes()==0,"native remove packet");buf.release();
    var box=type.getDimensions().makeBoundingBox(pos);
    return Map.of("nativeType",BuiltInRegistries.ENTITY_TYPE.getKey(type).toString(),"nativeTypeId",BuiltInRegistries.ENTITY_TYPE.getId(type),"privateTestId",eid,"privateTestUUID",uuid.toString(),"addPacketBodyHex",addHex,"metadataPacketBodyHex",metadataHex,"removePacketBodyHex",removeHex,"nativeAabb",List.of(box.minX,box.minY,box.minZ,box.maxX,box.maxY,box.maxZ),"nativeMetadataInvisibleSilentNoGravity",true);
  }
  public static void main(String[] args)throws Exception{
    SharedConstants.tryDetectVersion();Bootstrap.bootStrap();
    // Dummy context owns only original baked model layers. No Minecraft instance, graphics device, window or game world.
    var ctx=new EntityRendererProvider.Context(null,null,null,null,null,EntityModelSet.vanilla(),null,null,null,null,null);
    var types=List.<EntityType<?>>of(EntityTypes.POPLAR_BOAT,EntityTypes.POPLAR_CHEST_BOAT);
    Map<?,?> providers=(Map<?,?>)field(null,EntityRenderers.class,"PROVIDERS");
    List<BoatRenderer> routes=new ArrayList<>();for(var t:types){var provider=(EntityRendererProvider<?>)providers.get(t);need(provider!=null,"native reserved type has registered renderer");routes.add((BoatRenderer)provider.create(ctx));}
    var rows=JsonParser.parseString(Files.readString(Path.of(args[0]))).getAsJsonArray();
    List<Object> out=new ArrayList<>();Map<String,Integer> stableIds=new LinkedHashMap<>();
    for(JsonElement e:rows){var j=e.getAsJsonObject();boolean hasDepth=false;
      for(var b:j.getAsJsonArray("actualNativeSourceRendererOracles")){var o=b.getAsJsonObject();if(o.get("sourceRawVertexStride").getAsInt()==12&&o.get("sourceRenderType").getAsString().contains("writeColor=false, writeDepth=true"))hasDepth=true;}
      if(!hasDepth)continue;List<Object> candidates=new ArrayList<>();
      for(int i=0;i<routes.size();i++){var s=state(j);var a=capture(routes.get(i),s,input(j));need(a.size()==2,"normal exact native draw sequence");
        s.isInvisible=true;var inv=capture(routes.get(i),s,input(j));need(a.size()==inv.size()&&inv.size()==2,"invisibility does not remove extra hull");
        s.isUnderWater=true;var submerged=capture(routes.get(i),s,input(j));need(submerged.size()==1&&!((boolean)submerged.get(0).get("isExactNativeMaskModel")),"submerged must not submit mask");
        candidates.add(Map.of("nativeCandidate",i,"nativeNormalDraws",a,"invisibleDrawCount",inv.size(),"submergedDrawCount",submerged.size(),"actualNativeCodecPacketProof",packet(j,types.get(i),2000000+stableIds.computeIfAbsent(j.get("sourceUUID").getAsString(),key->stableIds.size())*2+i)));
      }
      out.add(Map.of("sourceUUID",j.get("sourceUUID").getAsString(),"sourceFrame",j.get("sourceFrame").getAsInt(),"candidates",candidates));
    }
    Identifier test=Identifier.withDefaultNamespace("map/27");
    List<Object> d=new ArrayList<>();
    for(String n:List.of("WATER_MASK","OIT_WATER_MASK"))d.add(desc(n,(RenderType)field(null,RenderTypes.class,n)));
    d.add(desc("map text",RenderTypes.text(test)));
    d.add(desc("item cutout",RenderTypes.itemCutout(test)));d.add(desc("item translucent",RenderTypes.itemTranslucent(test)));
    d.add(desc("entity translucent",RenderTypes.entityTranslucent(test)));d.add(desc("entity translucent cull",RenderTypes.entityTranslucentCull(test)));
    // Exact native POST_PROCESSING_SNIPPET pipeline default depth state. PostChain only adds color state, uniforms and shader ids.
    RenderPipeline post=RenderPipeline.builder(RenderPipelines.POST_PROCESSING_SNIPPET).withLocation(Identifier.withDefaultNamespace("private_cpu_post_probe")).withVertexShader(Identifier.withDefaultNamespace("core/screenquad")).withFragmentShader(Identifier.withDefaultNamespace("post/blit")).withColorTargetState(ColorTargetState.DEFAULT).build();
    Map<String,Object> output=Map.of("actualNativeCpuRendererProbes",out,"targetDescriptors",d,"postDepthState",String.valueOf(post.getDepthStencilState()),"postColorState",post.getColorTargetStates().toString());
    Files.writeString(Path.of(args[1]),new Gson().toJson(output));
    System.out.println("PASS stock native CPU BoatRenderer.submit: "+out.size()+" source depth cohorts, 2 candidate routes, normal/invisible/submerged controls; native descriptors "+d.size()+" post="+post.getDepthStencilState());
  }
}
