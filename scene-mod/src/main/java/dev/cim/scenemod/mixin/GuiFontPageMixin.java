package dev.cim.scenemod.mixin;

import com.mojang.blaze3d.font.SheetGlyphInfo;
import dev.cim.scenemod.NativeGuiGlyphMeshReceipt;
import net.minecraft.client.gui.font.FontTexture;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(FontTexture.class)
public abstract class GuiFontPageMixin {
    @Inject(method="add",at=@At("RETURN"),require=0)
    private void cimscene$glyphAdded(SheetGlyphInfo glyph,CallbackInfoReturnable<BakedGlyph> ci){
        if(ci.getReturnValue()!=null)NativeGuiGlyphMeshReceipt.glyphAdded((FontTexture)(Object)this);
    }
    @Inject(method="close",at=@At("HEAD"),require=0)
    private void cimscene$pageClosed(CallbackInfo ci){NativeGuiGlyphMeshReceipt.pageClosed((FontTexture)(Object)this);}
}
