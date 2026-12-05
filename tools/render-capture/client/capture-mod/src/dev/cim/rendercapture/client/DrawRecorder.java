package dev.cim.rendercapture.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.cim.rendercapture.CaptureBufferSource;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.List;

/**
 * Records every quad a block-entity render emits, as structure: the model-space quad and the pose it was drawn with.
 *
 * <p>Two emission paths, both generic (no per-mod code):
 * <ul>
 * <li>{@code putBulkData(Pose, BakedQuad, ...)}: the quad's own vertices are model space and the pose is applied inside
 * the call. The sprite name and rectangle are exact. Recorded directly.</li>
 * <li>{@code addVertex} (ModelPart cubes, Catnip SuperByteBuffer and other direct writers): the positions arrive already
 * transformed by the renderer's pose. That pose is the top of the {@link PoseStack} the renderer draws under, which the
 * capture owns, so the pose at emission is {@code ms.last().pose()}. The model-space quad is the inverse of that matrix
 * applied to the four vertices. The sprite is not known on this path (empty), and the UV stays absolute atlas UV.</li>
 * </ul>
 * Each draw carries the pose (16 floats, JOML column-major), the model-space quad (four {@code [x,y,z]} and four
 * absolute {@code [u,v]}), the render type and the sprite data.
 */
final class DrawRecorder {

    /** One recorded quad. */
    static final class Draw {
        final String rt;
        final String sprite;
        final float[] rect;       // u0, v0, u1, v1 as the sprite reports them; zeros when unknown
        final float[] pose;       // 16 floats, JOML column-major
        final float[][] pos;      // 4 x 3, model space
        final float[][] uv;       // 4 x 2, absolute atlas UV
        final String dir;
        final boolean shade;
        final int tint;

        Draw(String rt, String sprite, float[] rect, float[] pose, float[][] pos, float[][] uv, String dir,
             boolean shade, int tint) {
            this.rt = rt;
            this.sprite = sprite;
            this.rect = rect;
            this.pose = pose;
            this.pos = pos;
            this.uv = uv;
            this.dir = dir;
            this.shade = shade;
            this.tint = tint;
        }
    }

    final List<Draw> draws = new ArrayList<>();
    private final PoseStack ms;
    private final List<Rec> recs = new ArrayList<>();

    /** @param ms the PoseStack the renderer draws under; its top is the pose of every addVertex write. */
    DrawRecorder(PoseStack ms) {
        this.ms = ms;
    }

    /** A buffer source that hands out recording consumers over the capture consumers. */
    MultiBufferSource wrap(CaptureBufferSource bs) {
        return rt -> {
            Rec r = new Rec(bs.getBuffer(rt), String.valueOf(rt));
            recs.add(r);
            return r;
        };
    }

    /** Completes the last vertex of every consumer (call once after the renderer returns). */
    void finish() {
        for (Rec r : recs) {
            r.finishCurrent();
        }
    }

    private static float[] snapshot(Matrix4f m) {
        float[] out = new float[16];
        m.get(out);
        return out;
    }

    /** Model-space positions of a quad drawn with {@code pose}: inverse(pose) applied to each transformed vertex. */
    private static float[][] toModel(float[] pose, float[][] world) {
        Matrix4f inv = new Matrix4f();
        inv.set(pose);
        inv.invert();
        float[][] out = new float[4][3];
        for (int i = 0; i < 4; i++) {
            Vector4f v = inv.transform(new Vector4f(world[i][0], world[i][1], world[i][2], 1));
            out[i][0] = v.x();
            out[i][1] = v.y();
            out[i][2] = v.z();
        }
        return out;
    }

    private void recordBaked(PoseStack.Pose pose, BakedQuad quad, String rt) {
        int[] vs = quad.getVertices();
        int stride = vs.length / 4;
        float[][] pos = new float[4][3];
        float[][] uv = new float[4][2];
        for (int i = 0; i < 4; i++) {
            int b = i * stride;
            pos[i][0] = Float.intBitsToFloat(vs[b]);
            pos[i][1] = Float.intBitsToFloat(vs[b + 1]);
            pos[i][2] = Float.intBitsToFloat(vs[b + 2]);
            uv[i][0] = Float.intBitsToFloat(vs[b + 4]);
            uv[i][1] = Float.intBitsToFloat(vs[b + 5]);
        }
        TextureAtlasSprite sp = quad.getSprite();
        float[] rect = {sp.getU0(), sp.getV0(), sp.getU1(), sp.getV1()};
        draws.add(new Draw(rt, sp.contents().name().toString(), rect, snapshot(pose.pose()), pos, uv,
                quad.getDirection() == null ? "null" : quad.getDirection().getName(), quad.isShade(), quad.getTintIndex()));
    }

    /** Forwards every call to the capture consumer; records putBulkData quads and addVertex quads with their pose. */
    private final class Rec implements VertexConsumer {
        private final VertexConsumer d;
        private final String rt;
        private final List<float[]> pending = new ArrayList<>(4);   // x, y, z, u, v per vertex
        private float[] pendingPose;
        private float[] cur;                                          // the vertex being written
        private float[] curPose;

        Rec(VertexConsumer d, String rt) {
            this.d = d;
            this.rt = rt;
        }

        void finishCurrent() {
            if (cur == null) {
                return;
            }
            if (pending.isEmpty()) {
                pendingPose = curPose;
            }
            pending.add(cur);
            cur = null;
            if (pending.size() == 4) {
                float[][] world = new float[4][3];
                float[][] uv = new float[4][2];
                for (int i = 0; i < 4; i++) {
                    float[] v = pending.get(i);
                    world[i][0] = v[0];
                    world[i][1] = v[1];
                    world[i][2] = v[2];
                    uv[i][0] = v[3];
                    uv[i][1] = v[4];
                }
                draws.add(new Draw(rt, "", new float[4], pendingPose, toModel(pendingPose, world), uv, "null", true, -1));
                pending.clear();
                pendingPose = null;
            }
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            finishCurrent();
            cur = new float[] {x, y, z, 0, 0};
            curPose = snapshot(ms.last().pose());
            d.addVertex(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            d.setColor(r, g, b, a);
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            if (cur != null) {
                cur[3] = u;
                cur[4] = v;
            }
            d.setUv(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            d.setUv1(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            d.setUv2(u, v);
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            d.setNormal(x, y, z);
            return this;
        }

        @Override
        public void putBulkData(PoseStack.Pose pose, BakedQuad quad, float r, float g, float b, float a, int light, int overlay) {
            recordBaked(pose, quad, rt);
            d.putBulkData(pose, quad, r, g, b, a, light, overlay);
        }

        @Override
        public void putBulkData(PoseStack.Pose pose, BakedQuad quad, float[] brightness, float r, float g, float b, float a,
                                int[] light, int overlay, boolean readAlpha) {
            recordBaked(pose, quad, rt);
            d.putBulkData(pose, quad, brightness, r, g, b, a, light, overlay, readAlpha);
        }
    }

    /** The draws as JSON: model-space quads plus the pose, one object per draw, in call order. */
    static JsonArray json(List<Draw> draws) {
        JsonArray out = new JsonArray();
        for (Draw d : draws) {
            JsonObject o = new JsonObject();
            o.addProperty("rt", d.rt);
            o.addProperty("sprite", d.sprite);
            o.add("rect", floats(d.rect));
            o.add("pose", floats(d.pose));
            JsonArray q = new JsonArray();
            for (int i = 0; i < 4; i++) {
                JsonArray v = new JsonArray();
                v.add(d.pos[i][0]);
                v.add(d.pos[i][1]);
                v.add(d.pos[i][2]);
                v.add(d.uv[i][0]);
                v.add(d.uv[i][1]);
                q.add(v);
            }
            o.add("v", q);
            o.addProperty("dir", d.dir);
            o.addProperty("shade", d.shade);
            o.addProperty("tint", d.tint);
            out.add(o);
        }
        return out;
    }

    /** True when every sample records the same draws (count, pose, model-space vertices, sprite) as sample 0. */
    static boolean sameDraws(List<List<Draw>> samples) {
        List<Draw> a = samples.get(0);
        for (List<Draw> b : samples) {
            if (b.size() != a.size()) {
                return false;
            }
            for (int i = 0; i < a.size(); i++) {
                if (!close(a.get(i).pose, b.get(i).pose) || !closeQuad(a.get(i).pos, b.get(i).pos)
                        || !a.get(i).sprite.equals(b.get(i).sprite)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean close(float[] a, float[] b) {
        for (int i = 0; i < a.length; i++) {
            if (Math.abs(a[i] - b[i]) > 1e-4f) {
                return false;
            }
        }
        return true;
    }

    private static boolean closeQuad(float[][] a, float[][] b) {
        for (int i = 0; i < a.length; i++) {
            if (!close(a[i], b[i])) {
                return false;
            }
        }
        return true;
    }

    private static JsonArray floats(float[] xs) {
        JsonArray a = new JsonArray();
        for (float x : xs) {
            a.add(x);
        }
        return a;
    }
}
