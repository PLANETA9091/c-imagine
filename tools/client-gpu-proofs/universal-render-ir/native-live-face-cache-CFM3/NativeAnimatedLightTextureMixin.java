package dev.cim.nativelightingfixture.mixin;
import dev.cim.nativelightingfixture.NativeAnimatedLightRecipeWitness;
import net.minecraft.client.renderer.LightTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(LightTexture.class)
public abstract class NativeAnimatedLightTextureMixin {
 @Inject(method="updateLightTexture(F)V",at=@At("HEAD"),require=1,remap=false)
 private void cimOriginalLightPre(float partial,CallbackInfo ci){NativeAnimatedLightRecipeWitness.pre((LightTexture)(Object)this,partial);}
 @Inject(method="updateLightTexture(F)V",at=@At("RETURN"),require=1,remap=false)
 private void cimOriginalLightPost(float partial,CallbackInfo ci){NativeAnimatedLightRecipeWitness.post((LightTexture)(Object)this);}
}
