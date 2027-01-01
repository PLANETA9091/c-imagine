package dev.cim.guiqa.mixin;
import dev.cim.guiqa.GuiSourceProviderCapture;
import net.minecraft.client.gui.GuiSpriteManager;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.resources.metadata.gui.GuiSpriteScaling;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
@Mixin(GuiSpriteManager.class) public abstract class GuiSpriteProviderMixin {
 @Inject(method="getSprite",at=@At("RETURN")) private void cimSprite(ResourceLocation id,CallbackInfoReturnable<TextureAtlasSprite> ci){GuiSourceProviderCapture.spriteLookup(id,ci.getReturnValue());}
 @Inject(method="getSpriteScaling",at=@At("RETURN")) private void cimScaling(TextureAtlasSprite s,CallbackInfoReturnable<GuiSpriteScaling> ci){GuiSourceProviderCapture.spriteScaling(s,ci.getReturnValue());}
}
