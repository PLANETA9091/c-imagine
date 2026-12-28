package dev.cim.scenemod.mixin;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.cim.scenemod.NativeGuiDrawReceipt;
import net.minecraft.client.renderer.ShaderInstance;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(VertexBuffer.class)
public abstract class GuiCachedVertexBufferMixin {
    @Shadow private int vertexBufferId;
    @Shadow private VertexFormat format;
    @Shadow private int indexCount;
    @Shadow private VertexFormat.IndexType indexType;
    @Shadow private RenderSystem.AutoStorageIndexBuffer sequentialIndices;
    @Inject(method="_drawWithShader",at=@At("HEAD"))
    private void cimscene$observeCachedNativeDraw(Matrix4f modelView,Matrix4f projection,ShaderInstance shader,CallbackInfo ci){NativeGuiDrawReceipt.cachedDraw(vertexBufferId,indexCount,format,sequentialIndices==null?indexType:sequentialIndices.type(),shader,modelView,projection);}
}
