package dev.cim.particleproof.mixin;
import dev.cim.particleproof.NativeParticleLiveProof;
import net.minecraft.client.particle.*;import net.minecraft.core.particles.ParticleOptions;import net.minecraft.client.Camera;import com.mojang.blaze3d.vertex.VertexConsumer;import org.spongepowered.asm.mixin.Mixin;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
@Mixin(ParticleEngine.class) public class ParticleEngineReadbackMixin {
 @Inject(method="createParticle",at=@At("RETURN")) private void cim$created(ParticleOptions o,double x,double y,double z,double vx,double vy,double vz,CallbackInfoReturnable<Particle> cir){NativeParticleLiveProof.created(o,x,y,z,vx,vy,vz,cir.getReturnValue());}
 @Inject(method="add",at=@At("HEAD")) private void cim$added(Particle p,CallbackInfo ci){NativeParticleLiveProof.added(p);}
 @Inject(method="destroy",at=@At("HEAD")) private void cim$destroy(net.minecraft.core.BlockPos pos,net.minecraft.world.level.block.state.BlockState state,CallbackInfo ci){NativeParticleLiveProof.action("actualSourceNativeBlockDestroy",pos,state);}
 @Inject(method="destroy",at=@At("RETURN")) private void cim$destroyDone(net.minecraft.core.BlockPos pos,net.minecraft.world.level.block.state.BlockState state,CallbackInfo ci){NativeParticleLiveProof.actionEnd();}
 @Inject(method="tickParticle",at=@At("HEAD")) private void cim$beforeTick(Particle p,CallbackInfo ci){NativeParticleLiveProof.tickBefore(p);}
 @Inject(method="tickParticle",at=@At("RETURN")) private void cim$afterTick(Particle p,CallbackInfo ci){NativeParticleLiveProof.tickAfter(p);}
 @Redirect(method="render(Lnet/minecraft/client/renderer/LightTexture;Lnet/minecraft/client/Camera;FLnet/minecraft/client/renderer/culling/Frustum;Ljava/util/function/Predicate;)V",at=@At(value="INVOKE",target="Lnet/minecraft/client/particle/Particle;render(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/client/Camera;F)V")) private void cim$actualRender(Particle p,VertexConsumer sink,Camera cam,float partial){NativeParticleLiveProof.render(p,sink,cam,partial);}
}
