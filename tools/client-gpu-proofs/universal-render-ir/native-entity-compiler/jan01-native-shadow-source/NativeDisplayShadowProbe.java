import com.google.gson.*;
import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Transformation;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.client.renderer.entity.state.*;
import net.minecraft.client.renderer.feature.ShadowFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.server.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.network.*;
import net.minecraft.network.protocol.game.*;
import net.minecraft.network.syncher.*;
import io.netty.buffer.Unpooled;
import io.netty.buffer.ByteBufUtil;
import java.lang.reflect.*;
import java.util.*;
import java.nio.file.*;
import org.joml.Matrix4f;
public final class NativeDisplayShadowProbe {
 static void need(boolean b,String m){if(!b)throw new AssertionError(m);}
 static Field f(Class<?> c,String n)throws Exception{var f=c.getDeclaredField(n);f.setAccessible(true);return f;}
 static float value(JsonObject j,String k){return Float.intBitsToFloat(j.get(k).getAsInt());}
 static <T> SynchedEntityData.DataValue<T> data(Class<?> c,String n,T v)throws Exception{return SynchedEntityData.DataValue.create((EntityDataAccessor<T>)f(c,n).get(null),v);}
 static class Vert implements VertexConsumer{
  int vertices=0;List<Integer> colors=new ArrayList<>();List<List<Float>> pos=new ArrayList<>(),uv=new ArrayList<>();
  public VertexConsumer addVertex(float x,float y,float z){vertices++;pos.add(List.of(x,y,z));return this;}
  public VertexConsumer setColor(int r,int g,int b,int a){colors.add(a);return this;}
  public VertexConsumer setColor(int x){colors.add((x>>>24)&255);return this;}
  public VertexConsumer setUv(float u,float v){uv.add(List.of(u,v));return this;}
  public VertexConsumer setUv1(int u,int v){return this;}public VertexConsumer setUv2(int u,int v){return this;}public VertexConsumer setUv3(float u,int v){return this;}public VertexConsumer setUv3(float u,float v){return this;}
  public VertexConsumer setNormal(float x,float y,float z){return this;}public VertexConsumer setLineWidth(float x){return this;}
 }
 public static void main(String[] args)throws Exception{
  SharedConstants.tryDetectVersion();Bootstrap.bootStrap();
  var ctx=new EntityRendererProvider.Context(null,null,null,null,null,EntityModelSet.vanilla(),null,null,null,null,null);
  var type=EntityTypes.ITEM_DISPLAY;
  var providers=(Map<?,?>)f(EntityRenderers.class,"PROVIDERS").get(null);
  var renderer=(DisplayRenderer.ItemDisplayRenderer)((EntityRendererProvider<?>)providers.get(type)).create(ctx);
  var dispatcher=new EntityRenderDispatcher(null,null,null,null,null,null,null,null,null,null,null);f(EntityRenderDispatcher.class,"renderers").set(dispatcher,Map.of(type,renderer));
  var getRadius=DisplayRenderer.class.getDeclaredMethod("getShadowRadius",DisplayEntityRenderState.class);getRadius.setAccessible(true);
  var getStrength=DisplayRenderer.class.getDeclaredMethod("getShadowStrength",DisplayEntityRenderState.class);getStrength.setAccessible(true);
  var feature=new ShadowFeatureRenderer();var prepare=ShadowFeatureRenderer.class.getDeclaredMethod("prepare",ShadowFeatureRenderer.Submit.class,VertexConsumer.class);prepare.setAccessible(true);
  var radiusRows=JsonParser.parseString(Files.readString(Path.of(args[0]))).getAsJsonObject().getAsJsonArray("rows");
  var actorRows=JsonParser.parseString(Files.readString(Path.of(args[1]))).getAsJsonArray();
  var records=new ArrayList<Map<String,Object>>();var ids=new HashMap<String,Integer>();int nativeGeometry=0;
  for(var je:radiusRows){var row=je.getAsJsonObject();if(row.has("refusal"))continue;
   String uuid0=row.get("sourceUUID").getAsString();int frame=row.get("sourceFrame").getAsInt();
   JsonObject actor=null;for(var a:actorRows){var v=a.getAsJsonObject();if(v.get("sourceUUID").getAsString().equals(uuid0)&&v.get("sourceFrame").getAsInt()==frame){actor=v;break;}}need(actor!=null,"source frame");
   int program=row.get("program").getAsInt();float radius=value(row,"rawStaticRadiusF32"),scale=value(row,"rawScaleF32");boolean baby=row.get("rawBaby").getAsBoolean();if(program>=1)radius*=scale;if(program==2)radius*=baby?.5f:1f;radius=Math.min(radius,32f);
   need(Float.floatToRawIntBits(radius)==row.get("sourceEffectiveRadiusPredictionF32").getAsInt(),"source native radius compiler");
   var s=renderer.createRenderState();s.entityType=type;s.renderState=new Display.RenderState(Display.GenericInterpolator.constant(new Transformation(new Matrix4f())),Display.BillboardConstraints.FIXED,-1,Display.FloatInterpolator.constant(radius),Display.FloatInterpolator.constant(1f),-1);s.interpolationProgress=.5f;s.isInvisible=false;s.outlineColor=EntityRenderState.NO_OUTLINE;
   need(s.item.isEmpty()&&!s.hasSubState(),"native empty display has no body");
   need(Float.floatToRawIntBits((float)getRadius.invoke(renderer,s))==Float.floatToRawIntBits(radius),"native radius getter");
   need((float)getStrength.invoke(renderer,s)==1f,"native strength getter");
   // Synthetic receiver only: demonstrate actual dispatcher and native feature submit independent of body.
   // Native Level/extractShadow is not executed (no world/game/GPU).
   s.shadowRadius=radius;if(radius>0)s.shadowPieces.add(new EntityRenderState.ShadowPiece(-.25f,0f,-.25f,Shapes.block(),113f/255f));
   int[] shadowCalls={0};var collector=(SubmitNodeCollector)Proxy.newProxyInstance(SubmitNodeCollector.class.getClassLoader(),new Class[]{SubmitNodeCollector.class},(p,m,a)->{
    need(m.getName().equals("submitShadow"),"unexpected non-shadow draw "+m);shadowCalls[0]++;
    var v=new Vert();prepare.invoke(feature,new ShadowFeatureRenderer.Submit(new Matrix4f(((PoseStack)a[0]).last().pose()),(float)a[1],(List<EntityRenderState.ShadowPiece>)a[2]),v);
    need(v.vertices==4&&v.colors.size()==4&&v.uv.size()==4,"native one stock shadow quad");return null;});
   dispatcher.submit(s,new CameraRenderState(),0,0,0,new PoseStack(),collector);need(shadowCalls[0]==(radius>0?1:0),"native shadow draw independent of empty display");nativeGeometry+=shadowCalls[0]*4;
   int eid=2100000+ids.computeIfAbsent(uuid0,x->ids.size());UUID uuid=UUID.nameUUIDFromBytes(("CIM-shadow-private:"+uuid0).getBytes(java.nio.charset.StandardCharsets.UTF_8));var xyz=actor.getAsJsonArray("sourceCurrentPosition");
   var buf=new RegistryFriendlyByteBuf(Unpooled.buffer(),RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));
   var add=new ClientboundAddEntityPacket(eid,uuid,xyz.get(0).getAsDouble(),xyz.get(1).getAsDouble(),xyz.get(2).getAsDouble(),0f,0f,type,0,Vec3.ZERO,0d);ClientboundAddEntityPacket.STREAM_CODEC.encode(buf,add);String addHex=ByteBufUtil.hexDump(buf);
   var a2=ClientboundAddEntityPacket.STREAM_CODEC.decode(buf);need(a2.getType()==type&&a2.getId()==eid&&a2.getUUID().equals(uuid)&&buf.readableBytes()==0,"native packet add");buf.clear();
   var metadata=List.<SynchedEntityData.DataValue<?>>of(data(Entity.class,"DATA_SHARED_FLAGS_ID",(byte)0),data(Entity.class,"DATA_SILENT",true),data(Entity.class,"DATA_NO_GRAVITY",true),data(Display.class,"DATA_SHADOW_RADIUS_ID",radius),data(Display.class,"DATA_SHADOW_STRENGTH_ID",1f),data(Display.class,"DATA_VIEW_RANGE_ID",1f),data(Display.class,"DATA_WIDTH_ID",0f),data(Display.class,"DATA_HEIGHT_ID",0f),data(Display.class,"DATA_POS_ROT_INTERPOLATION_DURATION_ID",0),data(Display.ItemDisplay.class,"DATA_ITEM_STACK_ID",ItemStack.EMPTY));
   var md=new ClientboundSetEntityDataPacket(eid,metadata);ClientboundSetEntityDataPacket.STREAM_CODEC.encode(buf,md);String mdHex=ByteBufUtil.hexDump(buf);
   var m2=ClientboundSetEntityDataPacket.STREAM_CODEC.decode(buf);need(m2.id()==eid&&m2.packedItems().size()==metadata.size()&&buf.readableBytes()==0,"metadata codec");for(int i=0;i<metadata.size();i++){var expect=metadata.get(i);var got=m2.packedItems().get(i);need(expect.id()==got.id(),"metadata id");if(expect.value() instanceof ItemStack st){need(st.isEmpty()&&((ItemStack)got.value()).isEmpty(),"empty metadata item");}else need(expect.value().equals(got.value()),"metadata exact value");}buf.clear();
   var remove=new ClientboundRemoveEntitiesPacket(eid);ClientboundRemoveEntitiesPacket.STREAM_CODEC.encode(buf,remove);String removeHex=ByteBufUtil.hexDump(buf);need(ClientboundRemoveEntitiesPacket.STREAM_CODEC.decode(buf).entityIds().contains(eid)&&buf.readableBytes()==0,"remove");buf.release();
   var rec=new LinkedHashMap<String,Object>();rec.put("sourceUUID",uuid0);rec.put("frame",frame);rec.put("sourceProgram",program);rec.put("radius",radius);rec.put("sourceRawPosition",xyz);rec.put("nativeBodySubState",s.hasSubState());rec.put("nativeIndependentShadowSubmitCalls",shadowCalls[0]);rec.put("privateTestId",eid);rec.put("privateTestUUID",uuid.toString());rec.put("addHex",addHex);rec.put("metadataHex",mdHex);rec.put("removeHex",removeHex);records.add(rec);
  }
  var fields=new TreeMap<String,Integer>();for(var c:List.of(Entity.class,Display.class,Display.ItemDisplay.class))for(var field:c.getDeclaredFields())if(EntityDataAccessor.class.isAssignableFrom(field.getType())){field.setAccessible(true);fields.put(c.getSimpleName()+"."+field.getName(),((EntityDataAccessor<?>)field.get(null)).id());}
  var out=new LinkedHashMap<String,Object>();out.put("nativeTarget",BuiltInRegistries.ENTITY_TYPE.getKey(type).toString());out.put("nativeTypeId",BuiltInRegistries.ENTITY_TYPE.getId(type));out.put("nativeMetadataIndices",fields);out.put("nativeSourceRows",records.size());out.put("nativeShadowSyntheticReceiverVertices",nativeGeometry);out.put("nativeTargetRealWorldExtractionTest",false);out.put("nativeTargetGPUVisualTest",false);out.put("rows",records);
  Files.writeString(Path.of(args[2]),new Gson().toJson(out));System.out.println("PASS "+records.size()+" actual source rows: native empty display no body, independent actual native shadow feature "+nativeGeometry+" synthetic receiver vertices; native packet Add/metadata/Remove roundtrip");
 }
}
