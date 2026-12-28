package dev.cim.scenemod.mixin;
import com.mojang.blaze3d.platform.InputConstants;
import dev.cim.scenemod.NativeKeyInputProbe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(InputConstants.class)
public abstract class NativeKeyPollMixin {
    @Inject(method="isKeyDown",at=@At("HEAD"),cancellable=true)
    private static void cimscene$heldNativeKey(long window,int key,CallbackInfoReturnable<Boolean> ci){
        if(NativeKeyInputProbe.held(window,key))ci.setReturnValue(true);
    }
}
