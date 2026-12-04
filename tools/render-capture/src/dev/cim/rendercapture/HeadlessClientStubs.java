package dev.cim.rendercapture;

import com.mojang.blaze3d.systems.RenderSystem;
import java.lang.reflect.Field;

/**
 * Stubs for the two client GL checks that the bake path reaches, with no GL context.
 *
 * <ul>
 *   <li>Render-thread assert: {@code RenderSystem.assertOnRenderThread} compares the caller with the
 *       thread set by {@code initRenderThread}. Calling it on the bake thread makes the bake thread the
 *       "render thread" for the JVM's lifetime. Nothing in the bake path touches GL, so this only
 *       satisfies the check.</li>
 *   <li>Texture size: {@code RenderSystem.maxSupportedTextureSize} reads {@code GL_MAX_TEXTURE_SIZE}
 *       through {@code GlStateManager._getInteger} when the static cache is -1. The cache is set to a
 *       fixed value, 16384 (the common minimum for desktop GPUs). It sizes the atlas stitch, so it is a
 *       real input to the bake; the value is a stub and the sprites' UV rects depend on it only when a
 *       sprite is larger than the atlas.</li>
 * </ul>
 *
 * <p>Not stubbed: {@code TextureAtlas.upload} (GL upload). The bake never calls it, because
 * {@code AtlasSet.StitchResult.upload} is not on the bake path.
 */
public final class HeadlessClientStubs {

    /** The stub value for GL_MAX_TEXTURE_SIZE. */
    public static final int MAX_TEXTURE_SIZE = 16384;

    private static boolean installed;

    private HeadlessClientStubs() {}

    public static synchronized void install() {
        if (installed) {
            return;
        }
        RenderSystem.initRenderThread();
        try {
            Field f = RenderSystem.class.getDeclaredField("MAX_SUPPORTED_TEXTURE_SIZE");
            f.setAccessible(true);
            f.setInt(null, MAX_TEXTURE_SIZE);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("cannot set RenderSystem.MAX_SUPPORTED_TEXTURE_SIZE", e);
        }
        installed = true;
    }
}
