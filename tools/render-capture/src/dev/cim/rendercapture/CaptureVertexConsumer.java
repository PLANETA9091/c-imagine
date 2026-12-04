package dev.cim.rendercapture;

import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;

/**
 * Records every vertex a vanilla renderer emits, without GL.
 *
 * <p>Positions arrive already transformed by the caller's PoseStack: the default
 * {@code VertexConsumer.addVertex(Pose, ...)} overloads apply the pose before calling
 * {@link #addVertex(float, float, float)}. Attributes set after {@code addVertex} belong to
 * that vertex. Overlay and light keep the packed (v &lt;&lt; 16 | u) form that vanilla uses.
 *
 * <p>Not thread-safe; one instance per capture.
 */
public final class CaptureVertexConsumer implements VertexConsumer {

    /** An immutable snapshot of one emitted vertex. */
    public record Vertex(
            float x, float y, float z,
            float u, float v,
            float nx, float ny, float nz,
            int argb,
            int overlay,
            int light) {}

    private static final class Mutable {
        float x, y, z, u, v, nx, ny, nz;
        int argb = -1;
        int overlay;
        int light;
    }

    private final List<Mutable> vertices = new ArrayList<>();

    @Override
    public VertexConsumer addVertex(float x, float y, float z) {
        Mutable m = new Mutable();
        m.x = x;
        m.y = y;
        m.z = z;
        vertices.add(m);
        return this;
    }

    @Override
    public VertexConsumer setColor(int r, int g, int b, int a) {
        current().argb = ((a & 0xFF) << 24) | ((r & 0xFF) << 16) | ((g & 0xFF) << 8) | (b & 0xFF);
        return this;
    }

    @Override
    public VertexConsumer setUv(float u, float v) {
        Mutable m = current();
        m.u = u;
        m.v = v;
        return this;
    }

    @Override
    public VertexConsumer setUv1(int u, int v) {
        current().overlay = ((v & 0xFFFF) << 16) | (u & 0xFFFF);
        return this;
    }

    @Override
    public VertexConsumer setUv2(int u, int v) {
        current().light = ((v & 0xFFFF) << 16) | (u & 0xFFFF);
        return this;
    }

    @Override
    public VertexConsumer setNormal(float x, float y, float z) {
        Mutable m = current();
        m.nx = x;
        m.ny = y;
        m.nz = z;
        return this;
    }

    private Mutable current() {
        if (vertices.isEmpty()) {
            throw new IllegalStateException("attribute set before addVertex");
        }
        return vertices.get(vertices.size() - 1);
    }

    /** Number of vertices recorded so far. */
    public int vertexCount() {
        return vertices.size();
    }

    /** Snapshot of all vertices in emission order. */
    public List<Vertex> vertices() {
        List<Vertex> out = new ArrayList<>(vertices.size());
        for (Mutable m : vertices) {
            out.add(new Vertex(m.x, m.y, m.z, m.u, m.v, m.nx, m.ny, m.nz, m.argb, m.overlay, m.light));
        }
        return out;
    }

    /** Vertices grouped as quads (4 consecutive vertices each). */
    public List<List<Vertex>> quads() {
        List<Vertex> all = vertices();
        List<List<Vertex>> quads = new ArrayList<>(all.size() / 4);
        for (int i = 0; i + 4 <= all.size(); i += 4) {
            quads.add(List.copyOf(all.subList(i, i + 4)));
        }
        return quads;
    }

    /** Vertices that do not complete a quad (0 for quad-only emitters such as ModelPart). */
    public int trailingVertexCount() {
        return vertices.size() % 4;
    }

    public void clear() {
        vertices.clear();
    }
}
