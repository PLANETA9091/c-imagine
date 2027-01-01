package dev.cim.guiqa.mixin;
import dev.cim.guiqa.GuiSourceProviderCapture;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.Entity;
import com.mojang.blaze3d.vertex.PoseStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(EntityRenderDispatcher.class) public abstract class GuiEntityRenderProviderMixin {
 @Inject(method="render(Lnet/minecraft/world/entity/Entity;DDDFFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",at=@At("HEAD")) private void cimEntity(Entity e,double x,double y,double z,float yaw,float partial,PoseStack pose,MultiBufferSource buffers,int light,CallbackInfo ci){GuiSourceProviderCapture.entity((EntityRenderDispatcher)(Object)this,e,x,y,z,yaw,partial,pose,light);}
}
