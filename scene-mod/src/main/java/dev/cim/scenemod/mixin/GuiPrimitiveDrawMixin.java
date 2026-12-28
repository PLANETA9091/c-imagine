package dev.cim.scenemod.mixin;

import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.MeshData;
import dev.cim.scenemod.NativeGuiDrawReceipt;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BufferUploader.class)
public abstract class GuiPrimitiveDrawMixin {
    @Inject(method="drawWithShader",at=@At("HEAD"),require=0)
    private static void cimscene$nativeGuiPrimitive(MeshData mesh,CallbackInfo ci){
        NativeGuiDrawReceipt.primitive(mesh);
    }
}
