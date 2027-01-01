package dev.cim.particleproof.mixin;
import dev.cim.particleproof.NativeOriginalParticleLifetimeObserver;
import net.minecraft.client.multiplayer.*;import net.minecraft.core.particles.ParticleOptions;import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import org.spongepowered.asm.mixin.*;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(ClientPacketListener.class) public class OriginalParticleListenerMixin {
 @Redirect(method="handleParticleEvent",at=@At(value="INVOKE",target="Lnet/minecraft/client/multiplayer/ClientLevel;addParticle(Lnet/minecraft/core/particles/ParticleOptions;ZDDDDDD)V"),require=2)
 private void cim$attempt(ClientLevel level,ParticleOptions o,boolean override,double x,double y,double z,double vx,double vy,double vz,ClientboundLevelParticlesPacket packet){
  NativeOriginalParticleLifetimeObserver.originalAttempt((ClientPacketListener)(Object)this,packet,level,o,override,x,y,z,vx,vy,vz);
 }
 @Inject(method="handleParticleEvent",at=@At("RETURN")) private void cim$handled(ClientboundLevelParticlesPacket p,CallbackInfo ci){NativeOriginalParticleLifetimeObserver.packetHandled(p);}
}
