package dev.cim.rendercapture;

import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;

/**
 * A MultiBufferSource that gives each RenderType its own {@link CaptureVertexConsumer}.
 * The RenderType is the grouping key the renderer chose (texture plus blend and cull state),
 * so each group maps to one texture in the exported pack.
 */
public final class CaptureBufferSource implements MultiBufferSource {

    private final Map<RenderType, CaptureVertexConsumer> buffers = new LinkedHashMap<>();

    @Override
    public VertexConsumer getBuffer(RenderType renderType) {
        return buffers.computeIfAbsent(renderType, k -> new CaptureVertexConsumer());
    }

    /** Buffers in first-use order. */
    public Map<RenderType, CaptureVertexConsumer> buffers() {
        return Collections.unmodifiableMap(buffers);
    }
}
