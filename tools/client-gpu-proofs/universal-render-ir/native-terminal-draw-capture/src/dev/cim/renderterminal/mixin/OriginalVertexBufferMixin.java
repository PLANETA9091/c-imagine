package dev.cim.renderterminal.mixin;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import dev.cim.renderterminal.NativeTerminalMeshCapture;
import net.minecraft.client.renderer.ShaderInstance;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Actual terminal native GPU upload and draw return, including deferred batches. */
@Mixin(VertexBuffer.class)
public abstract class OriginalVertexBufferMixin {
 @Inject(method="upload",at=@At("HEAD"))private void cim$upload(MeshData mesh,CallbackInfo ci){NativeTerminalMeshCapture.upload((VertexBuffer)(Object)this,mesh);}
 @Inject(method="uploadIndexBuffer",at=@At("HEAD"))private void cim$index(ByteBufferBuilder.Result result,CallbackInfo ci){NativeTerminalMeshCapture.indexUpload((VertexBuffer)(Object)this,result);}
 @Redirect(method="_drawWithShader",at=@At(value="INVOKE",target="Lcom/mojang/blaze3d/vertex/VertexBuffer;draw()V"))private void cim$actualShaderDraw(VertexBuffer buffer,Matrix4f modelView,Matrix4f projection,ShaderInstance shader){
  // Native setDefaultUniforms and ShaderInstance.apply already ran. Invoke
  // the exact original draw once, and only observe a successful return.
  NativeTerminalMeshCapture.beginShaderDraw(buffer);
  try{buffer.draw();NativeTerminalMeshCapture.drawCompleted(buffer,shader,modelView,projection,true);}finally{NativeTerminalMeshCapture.endShaderDraw();}
 }
 @Inject(method="draw",at=@At("RETURN"))private void cim$actualDirectDraw(CallbackInfo ci){
  VertexBuffer buffer=(VertexBuffer)(Object)this;if(NativeTerminalMeshCapture.enabled()&&!NativeTerminalMeshCapture.isShaderDraw(buffer))NativeTerminalMeshCapture.drawCompleted(buffer,RenderSystem.getShader(),RenderSystem.getModelViewMatrix(),RenderSystem.getProjectionMatrix(),false);
 }
 @Inject(method="close",at=@At("HEAD"))private void cim$closed(CallbackInfo ci){NativeTerminalMeshCapture.closeBuffer((VertexBuffer)(Object)this);}
}
