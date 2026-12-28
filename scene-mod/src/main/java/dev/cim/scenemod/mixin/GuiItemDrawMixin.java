package dev.cim.scenemod.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.cim.scenemod.NativeGuiDrawReceipt;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemRenderer.class)
public abstract class GuiItemDrawMixin {
    @Inject(method="render",at=@At("HEAD"),require=0)
    private void cimscene$nativeGuiItem(ItemStack stack,ItemDisplayContext context,boolean left,
                                        PoseStack pose,MultiBufferSource buffers,int light,int overlay,
                                        BakedModel model,CallbackInfo ci){
        NativeGuiDrawReceipt.item(stack,context,pose,light,overlay,model);
    }
}
