package dev.cim.scenemod.mixin;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.cim.scenemod.NativeGuiDrawReceipt;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(RenderSystem.class)
public abstract class GuiDepthClearMixin {
    @Inject(method="clear",at=@At("HEAD"))
    private static void cimscene$observeNativeSceneClear(int mask,boolean onMac,CallbackInfo ci){NativeGuiDrawReceipt.cachedClear(mask);}
}
