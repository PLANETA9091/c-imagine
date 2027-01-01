package dev.cim.renderterminal.mixin;
import com.mojang.blaze3d.vertex.MeshData;
import dev.cim.renderterminal.NativeTerminalMeshCapture;
import net.minecraft.client.renderer.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(RenderType.class)
public abstract class OriginalRenderTypeMixin {
 @Inject(method="draw",at=@At("HEAD"))private void cim$actualRenderType(MeshData mesh,CallbackInfo ci){NativeTerminalMeshCapture.renderType(mesh,(RenderType)(Object)this);}
}
