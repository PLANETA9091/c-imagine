package dev.cim.renderterminal.mixin;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import dev.cim.renderterminal.NativeTerminalMeshCapture;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Actual native vertex allocation and finalized native mesh boundary. */
@Mixin(BufferBuilder.class)
public abstract class OriginalBufferBuilderMixin {
 @Shadow private int vertices;
 @Inject(method="beginVertex",at=@At("RETURN"))private void cim$beginVertex(CallbackInfoReturnable<Long> cir){NativeTerminalMeshCapture.vertexStarted(this,vertices-1);}
 @Inject(method="storeMesh",at=@At("RETURN"))private void cim$mesh(CallbackInfoReturnable<MeshData> cir){NativeTerminalMeshCapture.meshCompleted(this,cir.getReturnValue());}
}
