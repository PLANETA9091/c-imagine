package dev.cim.particleproof.mixin;
import dev.cim.particleproof.NativeOriginalParticleLifetimeObserver;
import com.mojang.blaze3d.vertex.BufferBuilder;import com.mojang.blaze3d.vertex.VertexConsumer;
import org.spongepowered.asm.mixin.*;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(BufferBuilder.class) public class OriginalParticlePositionMixin {
 @Inject(method="addVertex(FFF)Lcom/mojang/blaze3d/vertex/VertexConsumer;",at=@At("RETURN")) private void cim$position(float x,float y,float z,CallbackInfoReturnable<VertexConsumer> c){NativeOriginalParticleLifetimeObserver.submittedPosition();}
 // Fast full-vertex overload may bypass positional method. This witnesses call success, not GPU framebuffer.
 @Inject(method="addVertex(FFFIFFIIFFF)V",at=@At("RETURN")) private void cim$full(float x,float y,float z,int color,float u,float v,int overlay,int light,float nx,float ny,float nz,CallbackInfo c){NativeOriginalParticleLifetimeObserver.submittedPosition();}
}
