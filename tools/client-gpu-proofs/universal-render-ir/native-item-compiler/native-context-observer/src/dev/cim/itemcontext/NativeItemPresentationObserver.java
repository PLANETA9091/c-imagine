package dev.cim.itemcontext;

import com.google.gson.Gson;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.common.Mod;
import java.nio.file.*;
import java.util.*;
import java.security.*;

/** Source-only, private opt-in capture at ORIGINAL native item presentation
 * input boundary. No render/provider invocation twice; original model/quad
 * identity and actual source context matrices, pose/partial light inputs only.
 * Actual native positional input is not source framebuffer or target authority. */
@Mod("cim_native_item_context_observer")
public final class NativeItemPresentationObserver {
 private static final String OUTPUT=System.getProperty("cim.nativeItemContextPrivateFile");
 private static final int CAP_ROWS=16384,CAP_QUADS=4096;
 private static final Gson JSON=new Gson();
 private static long nextContext,rows;private static boolean refused;private static Path output;
 private static final ThreadLocal<ArrayDeque<Context>> scopes=ThreadLocal.withInitial(ArrayDeque::new);
 private static final Map<Class<?>,String> classHashes=new HashMap<>();
 private static final class Context {
  final long id;final ItemStack stack;final ItemDisplayContext display;final boolean left;final PoseStack pose;final boolean observe;
  final IdentityHashMap<BakedQuad,Integer> quadIDs=new IdentityHashMap<>();final IdentityHashMap<BakedModel,Integer> models=new IdentityHashMap<>();final IdentityHashMap<VertexConsumer,Integer> sinks=new IdentityHashMap<>();int submissions,passOrdinal,layerOrdinal,bucketOrdinal,unknownInputs;boolean custom;String bucket="unbound";
  Context(long id,ItemStack stack,ItemDisplayContext display,boolean left,PoseStack pose,boolean observe){this.id=id;this.stack=stack;this.display=display;this.left=left;this.pose=pose;this.observe=observe;}
 }
 public NativeItemPresentationObserver(){if(OUTPUT!=null&&net.neoforged.fml.loading.FMLEnvironment.dist.isClient()){net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(this::postFrame);if(NativeItemContextFixtureDriver.configured()){var driver=new NativeItemContextFixtureDriver();net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(driver::frame);}}}
 private void postFrame(net.neoforged.neoforge.client.event.RenderFrameEvent.Post e){if(enabled()&&!scopes.get().isEmpty())fail();}
 private static boolean enabled(){return OUTPUT!=null&&!refused&&RenderSystem.isOnRenderThread();}
 private static boolean contextSelected(ItemDisplayContext c){return c==ItemDisplayContext.GUI||c.firstPerson();}
 private static void fail(){refused=true;scopes.remove();}
 private static Context current(){return enabled()?scopes.get().peek():null;}
 private static String hash(Class<?> k)throws Exception{
  String known=classHashes.get(k);if(known!=null)return known;
  try(var in=k.getResourceAsStream("/"+k.getName().replace('.','/')+".class")){String digest=in==null?"unavailable":HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(in.readAllBytes()));classHashes.put(k,digest);return digest;}
 }
 private static long[] bits(float[] values){long[] r=new long[values.length];for(int i=0;i<values.length;i++)r[i]=Integer.toUnsignedLong(Float.floatToRawIntBits(values[i]));return r;}
 private static Map<String,Object> matrix(PoseStack.Pose p){float[] m=new float[16],n=new float[9];p.pose().get(m);p.normal().get(n);return Map.of("poseF32Bits",bits(m),"normalF32Bits",bits(n));}
 private static Map<String,Object> row(Context c,String kind){
  var m=new LinkedHashMap<String,Object>();m.put("kind",kind);m.put("sourceContextLifetimeLocal",c.id);m.put("sourceDisplayContext",c.display.name());m.put("sourceLeftHand",c.left);
  m.put("sourceItemId",String.valueOf(BuiltInRegistries.ITEM.getKey(c.stack.getItem())));m.put("sourceActualStackCount",c.stack.getCount());m.put("sourceStackBoundByActualObjectIdentityWithinContext",true);m.put("sourceFullComponentsAuthority",false);
  var mc=Minecraft.getInstance();if(mc.level!=null)m.put("sourceClientGameTime",mc.level.getGameTime());if(mc.player!=null)m.put("sourceClientViewerUUID",mc.player.getUUID().toString());
  m.put("targetPresentationAuthority",false);NativeItemContextFixtureDriver.attach(m,c.stack);return m;
 }
 private static void emit(Map<String,Object> r){
  if(!enabled())return;
  try{
   if(rows>=CAP_ROWS)throw new IllegalStateException("private source presentation receipt limit");
   if(output==null){Path p=Path.of(OUTPUT).toAbsolutePath();if(!Files.isDirectory(p.getParent()))throw new IllegalStateException("existing private parent");output=Files.createFile(p,java.nio.file.attribute.PosixFilePermissions.asFileAttribute(java.nio.file.attribute.PosixFilePermissions.fromString("rw-------")));}
   Files.writeString(output,JSON.toJson(r)+"\n",StandardOpenOption.APPEND);rows++;
  }catch(Exception e){fail();}
 }
 private static void modelFields(Map<String,Object> row,String prefix,BakedModel model)throws Exception{
  row.put(prefix+"Class",model.getClass().getName());row.put(prefix+"ClassResourceSHA256",hash(model.getClass()));
  // Object identity, not a guessed model registry ID.
  Context context=current();if(context==null)throw new IllegalStateException("missing original model scope");row.put(prefix+"ObjectLocal",context.models.computeIfAbsent(model,k->context.models.size()+1));
 }
 public static void begin(ItemStack stack,ItemDisplayContext context,boolean left,PoseStack pose,int light,int overlay,BakedModel incoming){
  if(!enabled())return;
  try{
   var q=scopes.get();if(q.size()>=16)throw new IllegalStateException("unadmitted nested original item render");
   var c=new Context(++nextContext,stack,context,left,pose,contextSelected(context)&&!stack.isEmpty()&&NativeItemContextFixtureDriver.shouldObserve(stack,context));q.push(c);if(!c.observe)return;
   var r=row(c,"actualOriginalItemRendererEntry");modelFields(r,"sourceIncomingModel",incoming);r.put("actualOriginalIncomingPose",matrix(pose.last()));r.put("sourceModelRegistration",NativeItemContextFixtureDriver.registration(stack,incoming));
   r.put("sourcePackedLight",Integer.toUnsignedLong(light));r.put("sourcePackedOverlay",Integer.toUnsignedLong(overlay));emit(r);
  }catch(Exception e){fail();}
 }
 public static void end(ItemStack stack,ItemDisplayContext context,boolean left,PoseStack pose){
  if(!enabled())return;
  try{
   var q=scopes.get();var c=q.poll();if(c==null||c.stack!=stack||c.display!=context||c.left!=left||c.pose!=pose)throw new IllegalStateException("original item render scope mismatch");
   if(c.observe){var r=row(c,"actualOriginalItemRendererReturn");r.put("sourceActualOriginalSuccessfulBulkSubmissions",c.submissions);r.put("sourceCustomRendererUnqualified",c.custom||c.submissions==0);r.put("fullOriginalFramebufferVisibilityProven",false);boolean complete=!c.custom&&c.submissions>0&&c.unknownInputs==0;r.put("sourceOriginalObservedBakedInputsComplete",complete);r.put("sourceOriginalUnknownRawInputs",c.unknownInputs);emit(r);if(enabled())NativeItemContextFixtureDriver.observed(c.stack,c.display,c.submissions,c.custom,complete);}if(q.isEmpty())scopes.remove();
  }catch(Exception e){fail();}
 }
 public static BakedModel camera(PoseStack stack,BakedModel input,ItemDisplayContext display,boolean left){
  var c=current();Map<String,Object> before=null;
  try{if(c!=null&&c.observe&&c.pose==stack&&c.display==display&&c.left==left)before=matrix(stack.last());}catch(Exception e){fail();}
  BakedModel actual=net.neoforged.neoforge.client.ClientHooks.handleCameraTransforms(stack,input,display,left);
  if(before!=null&&enabled())try{
   var r=row(c,"actualOriginalCameraTransformReturn");modelFields(r,"sourceModelBeforeHook",input);modelFields(r,"sourceEffectiveModelAfterHook",actual);r.put("actualPoseBeforeSourceHook",before);r.put("actualPoseAfterSourceHook",matrix(stack.last()));emit(r);
  }catch(Exception e){fail();}
  return actual;
 }
 public static boolean custom(BakedModel model){
  boolean result=model.isCustomRenderer();
  var c=current();if(c!=null&&c.observe)try{c.custom=result;var r=row(c,"actualOriginalItemCustomRendererDecision");modelFields(r,"sourceEffectiveModel",model);r.put("sourceOriginalNativeCustomRenderer",result);emit(r);}catch(Exception e){fail();}
  return result;
 }
 public static List<BakedModel> passes(BakedModel model,ItemStack stack,boolean direct){
  List<BakedModel> result=model.getRenderPasses(stack,direct);
  var c=current();if(c!=null&&c.observe&&c.stack==stack)try{
   var r=row(c,"actualOriginalItemPassListReturn");r.put("sourceDirectNativeFlag",direct);r.put("actualOriginalPassListClass",result.getClass().getName());emit(r);
  }catch(Exception e){fail();}
  return result;
 }
 public static List<RenderType> layers(BakedModel model,ItemStack stack,boolean direct){
  List<RenderType> result=model.getRenderTypes(stack,direct);
  var c=current();if(c!=null&&c.observe&&c.stack==stack)try{var r=row(c,"actualOriginalItemRenderTypesReturn");modelFields(r,"sourceNativePass",model);r.put("sourceDirectNativeFlag",direct);r.put("actualOriginalPassOrdinal",++c.passOrdinal);r.put("actualOriginalLayerListClass",result.getClass().getName());emit(r);}catch(Exception e){fail();}
  return result;
 }
 public static List<BakedQuad> quads(BakedModel model,net.minecraft.world.level.block.state.BlockState state,Direction face,net.minecraft.util.RandomSource rnd){
  List<BakedQuad> result=model.getQuads(state,face,rnd);
  var c=current();if(c!=null&&c.observe)try{
   var r=row(c,"actualOriginalItemGetQuadsReturn");modelFields(r,"sourceNativePass",model);c.bucket=face==null?"unculled":face.getName();r.put("actualNativeBucket",c.bucket);r.put("actualNativeBucketOrdinal",++c.bucketOrdinal);r.put("actualOriginalQuadListClass",result.getClass().getName());emit(r);
  }catch(Exception e){fail();}
  return result;
 }
 public static VertexConsumer actualLayer(VertexConsumer sink,RenderType type,String originalRoute,boolean foil){
  var c=current();if(c!=null&&c.observe)try{
   var r=row(c,"actualOriginalItemLayerConsumerReturn");r.put("actualOriginalPassOrdinal",c.passOrdinal);r.put("actualOriginalLayerOrdinal",++c.layerOrdinal);r.put("actualNativeLayerClass",type.getClass().getName());
   if(type.getClass().getName().equals("net.minecraft.client.renderer.RenderType$CompositeRenderType"))r.put("actualNativeLayerDescription",type.toString());else r.put("sourceLayerDescriptionRefusal","custom native RenderType");
   r.put("actualNativeSourceSinkID",c.sinks.computeIfAbsent(sink,k->c.sinks.size()+1));r.put("actualNativeSinkClass",sink.getClass().getName());r.put("sourceOriginalBufferRoute",originalRoute);r.put("sourceOriginalFoilPath",foil);emit(r);
  }catch(Exception e){fail();}
  return sink;
 }
 private static AutoCloseable terminal(Context c,String callback){if(c==null||!c.observe||!NativeItemContextFixtureDriver.terminalRequired())return ()->{};try{return NativeItemContextFixtureDriver.terminalScope(c.stack,c.display,c.id,callback);}catch(RuntimeException failure){fail();return ()->{};}}
 private static void closeTerminal(AutoCloseable lease){try{lease.close();}catch(Exception failure){fail();}}
 public static void customRenderer(BlockEntityWithoutLevelRenderer renderer,ItemStack stack,ItemDisplayContext context,PoseStack pose,MultiBufferSource buffer,int light,int overlay){
  var before=current();var lease=terminal(before,"custom-renderer");try{renderer.renderByItem(stack,context,pose,buffer,light,overlay);}finally{closeTerminal(lease);} // original callback exactly once
  var c=current();if(c!=null&&c.observe)try{c.custom=true;var r=row(c,"actualOriginalCustomRendererReturn");r.put("actualConcreteCustomRendererClass",renderer.getClass().getName());r.put("sourceOriginalCustomRendererClassResourceSHA256",hash(renderer.getClass()));r.put("customRenderGeometryAuthority",false);emit(r);}catch(Exception e){fail();}
 }
 public static void bulk(VertexConsumer sink,PoseStack.Pose pose,BakedQuad quad,float r,float g,float b,float a,int light,int overlay,boolean baked){
  var before=current();var lease=terminal(before,"bulk-"+(before==null?0:before.submissions+1));try{sink.putBulkData(pose,quad,r,g,b,a,light,overlay,baked);}finally{closeTerminal(lease);} // original operation exactly once
  var c=current();if(c!=null&&c.observe)try{
   if(c.bucketOrdinal==0||!c.sinks.containsKey(sink)||++c.submissions>CAP_QUADS)throw new IllegalStateException("original unbound quad submission");
   int id=c.quadIDs.computeIfAbsent(quad,k->c.quadIDs.size()+1);var m=row(c,"actualOriginalItemSuccessfulQuadInput");m.put("actualNativeQuadID",id);m.put("actualNativeSubmissionOrdinal",c.submissions);m.put("actualOriginalBucket",c.bucket);m.put("actualOriginalBucketOrdinal",c.bucketOrdinal);m.put("actualSourceNativeSinkID",c.sinks.get(sink));
   m.put("sourceConcreteQuadClass",quad.getClass().getName());m.put("sourceQuadClassResourceSHA256",hash(quad.getClass()));if(quad.getClass()!=BakedQuad.class){c.unknownInputs++;m.put("rawQuadRefusal","custom subclass; avoid duplicate custom getters");emit(m);return;}int[] nativeVertices=quad.getVertices();if(nativeVertices.length!=32)throw new IllegalStateException("unknown original native quad format");m.put("sourceRawBakedQuadVertices",Arrays.stream(nativeVertices).mapToLong(Integer::toUnsignedLong).toArray());m.put("sourceTintIndex",quad.getTintIndex());m.put("sourceBakedShade",quad.isShade());m.put("sourceQuadDirection",quad.getDirection().getName());
   var sprite=quad.getSprite();if(sprite.getClass()!=net.minecraft.client.renderer.texture.TextureAtlasSprite.class){c.unknownInputs++;m.put("rawSpriteRefusal","custom sprite subclass; avoid duplicate custom getters");emit(m);return;}m.put("actualOriginalSprite",sprite.contents().name().toString());m.put("actualOriginalAtlas",sprite.atlasLocation().toString());m.put("actualOriginalAtlasBoundsF32Bits",bits(new float[]{sprite.getU0(),sprite.getV0(),sprite.getU1(),sprite.getV1()}));var sourceMaterial=NativeItemContextFixtureDriver.material(sprite);if(NativeItemContextFixtureDriver.configured()&&!Boolean.TRUE.equals(sourceMaterial.get("sameLaunchSourceMaterialAuthority")))c.unknownInputs++;m.put("sourceActualMaterialAuthority",sourceMaterial);
   m.put("actualNativeBulkTintF32Bits",bits(new float[]{r,g,b,a}));m.put("actualNativePackedLight",Integer.toUnsignedLong(light));m.put("actualNativePackedOverlay",Integer.toUnsignedLong(overlay));m.put("sourceOriginalBakedLightFlag",baked);m.put("actualNativeBulkPose",matrix(pose));m.put("sourceNativeSinkClass",sink.getClass().getName());emit(m);
  }catch(Exception e){fail();}
 }
}
