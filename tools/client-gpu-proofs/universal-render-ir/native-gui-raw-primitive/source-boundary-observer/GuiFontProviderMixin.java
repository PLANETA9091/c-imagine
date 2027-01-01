package dev.cim.guiqa.mixin;
import dev.cim.guiqa.GuiSourceProviderCapture;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import com.mojang.blaze3d.font.GlyphInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
@Mixin(FontSet.class) public abstract class GuiFontProviderMixin {
 @Inject(method="getGlyphInfo",at=@At("RETURN")) private void cimInfo(int cp,boolean filter,CallbackInfoReturnable<GlyphInfo> ci){GuiSourceProviderCapture.fontInfo((FontSet)(Object)this,cp,filter,ci.getReturnValue());}
 @Inject(method="getGlyph",at=@At("RETURN")) private void cimGlyph(int cp,CallbackInfoReturnable<BakedGlyph> ci){GuiSourceProviderCapture.fontGlyph((FontSet)(Object)this,cp,ci.getReturnValue());}
}
