package dev.cim.nativeentity.next;
import com.google.gson.*;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.MeshData;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.HexFormat;

/** Source native actual separate shadow draw state after original setupRenderState,
 * before drawWithShader, then completion at return. No extra draw; all vertex
 * output is forensic only. Caster order/count must reconcile exactly. */
@Mixin(RenderType.class)
public abstract class NativeShadowBatchObserverMixin{
 private static final String cimOutput=System.getProperty("cim.nativeShadowObserver");
 private static final ThreadLocal<JsonObject> cimPending=new ThreadLocal<>();
 private static long cimSequence;
 private static JsonArray cimF(float[] a){var r=new JsonArray();for(float x:a)r.add(Float.floatToRawIntBits(x));return r;}
 private static JsonArray cimD(double... a){var r=new JsonArray();for(double x:a)r.add(String.format("%016x",Double.doubleToRawLongBits(x)));return r;}
 private boolean cimShadow(){return (Object)this==RenderType.entityShadow(ResourceLocation.withDefaultNamespace("textures/misc/shadow.png"));}
 @Inject(method="draw(Lcom/mojang/blaze3d/vertex/MeshData;)V",at=@At(value="INVOKE",target="Lcom/mojang/blaze3d/vertex/BufferUploader;drawWithShader(Lcom/mojang/blaze3d/vertex/MeshData;)V"),require=1,remap=false)
 private void cimOriginalShadowBefore(MeshData m,CallbackInfo ci){
  if(cimOutput==null||!NativeShadowObserver.active()||!cimShadow()||cimSequence>=512)return;
  try{
   var dir=Path.of(cimOutput).toRealPath();if(!Files.isRegularFile(dir.resolve(".cim-private-shadow-observer")))return;
   var caster=NativeShadowObserver.takePendingDrawCasters();int expected=0;for(var c:caster)expected+=c.getAsJsonObject().get("vertexCount").getAsInt();
   var ds=m.drawState();var bb=m.vertexBuffer().asReadOnlyBuffer();if(bb.remaining()>8*1024*1024)return;
   MessageDigest h=MessageDigest.getInstance("SHA-256");h.update(bb);
   var r=new JsonObject();r.addProperty("captureKind","actual-native-shadow-buffer-draw-state");r.addProperty("sourceObserverLifetime",NativeShadowObserver.sourceObserverLifetime());r.addProperty("nativeShadowDrawSequence",++cimSequence);
   r.addProperty("actualSourceBatchVertexCount",ds.vertexCount());r.addProperty("actualSourceBatchIndexCount",ds.indexCount());r.addProperty("actualSourceBatchMode",ds.mode().name());r.addProperty("actualVertexBufferSHA256OracleOnly",HexFormat.of().formatHex(h.digest()));
   r.add("actualSourceCasterOrder",caster);r.addProperty("sourceCasterVertexCountMatchesActualBatch",expected==ds.vertexCount()&&expected>0);
   var mc=Minecraft.getInstance();var camera=mc.gameRenderer.getMainCamera().getPosition();
   r.add("sourceCameraF64",cimD(camera.x,camera.y,camera.z));r.addProperty("sourceLocalPlayerTick",mc.player==null?-1:mc.player.tickCount);r.addProperty("sourceGameTime",mc.level==null?-1:mc.level.getGameTime());
   r.add("actualNativePostLayeringModelViewF32",cimF(RenderSystem.getModelViewMatrix().get(new float[16])));r.add("actualNativeProjectionF32",cimF(RenderSystem.getProjectionMatrix().get(new float[16])));
   r.add("actualNativeFogColorF32",cimF(RenderSystem.getShaderFogColor()));r.addProperty("actualNativeFogStartF32",Float.floatToRawIntBits(RenderSystem.getShaderFogStart()));r.addProperty("actualNativeFogEndF32",Float.floatToRawIntBits(RenderSystem.getShaderFogEnd()));r.addProperty("actualNativeFogShape",RenderSystem.getShaderFogShape().name());r.add("actualNativeColorModulatorF32",cimF(RenderSystem.getShaderColor()));
   cimPending.set(r);
  }catch(Exception e){cimPending.remove();}
 }
 @Inject(method="draw(Lcom/mojang/blaze3d/vertex/MeshData;)V",at=@At(value="INVOKE",target="Lcom/mojang/blaze3d/vertex/BufferUploader;drawWithShader(Lcom/mojang/blaze3d/vertex/MeshData;)V",shift=At.Shift.AFTER),require=1,remap=false)
 private void cimOriginalShadowAfter(MeshData m,CallbackInfo ci){
  if(cimOutput==null||!NativeShadowObserver.active()||!cimShadow())return;var r=cimPending.get();cimPending.remove();if(r==null)return;
  r.addProperty("actualNativeBufferDrawReturned",true);
  try{var dir=Path.of(cimOutput).toRealPath();if(Files.isRegularFile(dir.resolve(".cim-private-shadow-observer")))Files.writeString(dir.resolve("native-shadow-batch-draw.jsonl"),new Gson().toJson(r)+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);}catch(Exception e){}
 }
}
