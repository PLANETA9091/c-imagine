package dev.cim.scenemod.mixin;

import dev.cim.scenemod.NativeGuiDrawReceipt;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.network.chat.Style;
import net.minecraft.util.StringDecomposer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Read actual source font draw calls without changing them. */
@Mixin(Font.class)
public abstract class GuiTextDrawMixin {
    @Inject(method="renderText(Lnet/minecraft/util/FormattedCharSequence;FFIZLorg/joml/Matrix4f;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/client/gui/Font$DisplayMode;II)F",at=@At("HEAD"),require=0)
    private void cimscene$nativeFormattedText(FormattedCharSequence sequence,float x,float y,int color,
            boolean shadow,Matrix4f matrix,MultiBufferSource buffers,Font.DisplayMode mode,
            int background,int light,CallbackInfoReturnable<Float> ci){
        NativeGuiDrawReceipt.text(sequence,x,y,color,shadow,matrix,mode,background,light);
    }
    @Inject(method="renderText(Ljava/lang/String;FFIZLorg/joml/Matrix4f;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/client/gui/Font$DisplayMode;II)F",at=@At("HEAD"),require=0)
    private void cimscene$nativeString(String text,float x,float y,int color,boolean shadow,Matrix4f matrix,
            MultiBufferSource buffers,Font.DisplayMode mode,int background,int light,
            CallbackInfoReturnable<Float> ci){
        // renderText already receives native bidi-shaped text and adjusted color.
        NativeGuiDrawReceipt.text(sink->StringDecomposer.iterateFormatted(text,Style.EMPTY,sink),
                x,y,color,shadow,matrix,mode,background,light);
    }
}
