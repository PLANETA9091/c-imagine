package dev.cim.scenemod.mixin;

import dev.cim.scenemod.NativeGuiDrawReceipt;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public abstract class GuiFinalFlushMixin {
    @Inject(method="render",at=@At(value="INVOKE",target="Lnet/minecraft/client/gui/GuiGraphics;flush()V",shift=At.Shift.AFTER))
    private void cimscene$observeDeferredNativeGui(DeltaTracker tracker,boolean renderLevel,CallbackInfo ci){
        NativeGuiDrawReceipt.afterNativeGuiFlush();
    }
}
