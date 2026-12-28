package dev.cim.scenemod.mixin;

import net.minecraft.client.renderer.texture.TextureAtlas;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import java.util.List;

@Mixin(TextureAtlas.class)
public interface GuiAtlasAnimationAccessor {
    @Accessor("animatedTextures") List<?> cimscene$animatedTextures();
}
