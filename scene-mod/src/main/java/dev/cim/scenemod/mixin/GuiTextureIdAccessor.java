package dev.cim.scenemod.mixin;

import net.minecraft.client.renderer.texture.AbstractTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(AbstractTexture.class)
public interface GuiTextureIdAccessor {
    @Accessor("id") int cimscene$existingId();
}
