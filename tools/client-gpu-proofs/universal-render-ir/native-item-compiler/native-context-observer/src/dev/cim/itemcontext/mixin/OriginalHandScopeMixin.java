package dev.cim.itemcontext.mixin;
import dev.cim.itemcontext.NativeItemContextFixtureDriver;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
/** Genuine native first-person hand renderer call, actual partial/packed light. */
@Mixin(ItemInHandRenderer.class) public class OriginalHandScopeMixin {
 @Inject(method="renderHandsWithItems",at=@At("HEAD")) private void cim$begin(float partial,PoseStack pose,MultiBufferSource.BufferSource sink,LocalPlayer player,int light,CallbackInfo ci){NativeItemContextFixtureDriver.handScope(true,partial,light);}
 @Inject(method="renderHandsWithItems",at=@At("RETURN")) private void cim$end(float partial,PoseStack pose,MultiBufferSource.BufferSource sink,LocalPlayer player,int light,CallbackInfo ci){NativeItemContextFixtureDriver.handScope(false,partial,light);}
}
