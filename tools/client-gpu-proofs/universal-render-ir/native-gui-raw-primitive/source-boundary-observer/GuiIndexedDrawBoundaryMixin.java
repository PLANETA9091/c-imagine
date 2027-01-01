package dev.cim.guiqa.mixin;
import dev.cim.guiqa.GuiSourceProviderCapture;
import com.mojang.blaze3d.platform.GlStateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(GlStateManager.class) public abstract class GuiIndexedDrawBoundaryMixin {
 @Inject(method="_drawElements(IIIJ)V",at=@At("HEAD"),remap=false) private static void cimDraw(int mode,int count,int type,long offset,CallbackInfo ci){GuiSourceProviderCapture.indexedDraw(mode,count,type,offset);}
}
