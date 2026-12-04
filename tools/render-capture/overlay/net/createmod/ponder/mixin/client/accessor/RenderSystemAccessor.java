package net.createmod.ponder.mixin.client.accessor;

import java.lang.reflect.Field;
import org.joml.Vector3f;

/**
 * Replacement for Ponder's Mixin accessor of the same name. In the shipped jar, the static method is a Mixin
 * placeholder whose body is {@code throw new AssertionError()}; Mixin rewrites it at class load into an
 * {@code @Accessor} read of RenderSystem.shaderLightDirections. Without Mixin in this JVM, this overlay does
 * the same read directly. It sits first on the classpath (build/overlay), so it shadows the jar's class.
 */
public interface RenderSystemAccessor {

    static Vector3f[] catnip$getShaderLightDirections() {
        try {
            Field f = com.mojang.blaze3d.systems.RenderSystem.class.getDeclaredField("shaderLightDirections");
            f.setAccessible(true);
            return (Vector3f[]) f.get(null);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("RenderSystem.shaderLightDirections is not readable", e);
        }
    }
}
