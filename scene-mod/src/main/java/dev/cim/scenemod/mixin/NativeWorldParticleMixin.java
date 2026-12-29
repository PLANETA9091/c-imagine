package dev.cim.scenemod.mixin;
import dev.cim.scenemod.NativeWorldParticleProbe;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.core.particles.ParticleOptions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
@Mixin(ParticleEngine.class)
public abstract class NativeWorldParticleMixin {
    @Inject(method="createParticle",at=@At("RETURN"),require=0)
    private void cimscene$nativeWorldParticle(ParticleOptions options,double x,double y,double z,double vx,double vy,double vz,CallbackInfoReturnable<Particle> cir){
        NativeWorldParticleProbe.spawn(options,x,y,z,vx,vy,vz,cir.getReturnValue());
    }
}
