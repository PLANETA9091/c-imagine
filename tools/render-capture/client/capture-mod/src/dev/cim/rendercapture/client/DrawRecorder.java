package dev.cim.rendercapture.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.cim.rendercapture.CaptureBufferSource;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;

/**
 * Records every baked-quad draw, the structure of a block-entity render rather than its triangles.
 *
 * <p>In 1.21.1 {@code VertexConsumer.putBulkData(Pose, BakedQuad, ...)} is the single entry where a model quad
 * meets the pose: the quad's own vertices are model space (the vertices the bake produced), and the pose is applied
 * inside the call. This recorder wraps the capture consumers, reads the quad's untransformed vertices, its sprite
 * name and sprite rectangle, and the pose matrix at that moment, then forwards the call unchanged. Quads that do not
 * come through putBulkData (ModelPart cubes, direct addVertex) are not recorded and stay raw.
 *
 * <p>Recorded per draw: the render type, the sprite (name, getU0/getV0/getU1/getV1 as the client reports them), the
 * model-space quad (four {@code [x,y,z]} positions and four absolute atlas UV {@code [u,v]}), the pose matrix as 16
 * floats in JOML's column-major order, the face direction, shade and tint.
 */
final class DrawRecorder {

    /** One baked-quad draw. */
    static final class Draw {
        final String rt;
        final String sprite;
        final float[] rect;       // u0, v0, u1, v1 as the sprite reports them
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

    /** A buffer source that hands out recording consumers over the capture consumers. */
    MultiBufferSource wrap(CaptureBufferSource bs) {
        return rt -> new Rec(bs.getBuffer(rt), String.valueOf(rt));
    }

    private void record(PoseStack.Pose pose, BakedQuad quad, String rt) {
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
        float[] m = new float[16];
        Matrix4f mat = pose.pose();
        mat.get(m);
        draws.add(new Draw(rt, sp.contents().name().toString(), rect, m, pos, uv,
                quad.getDirection() == null ? "null" : quad.getDirection().getName(), quad.isShade(), quad.getTintIndex()));
    }

    /** Forwards every call to the capture consumer; the two putBulkData overloads are recorded first. */
    private final class Rec implements VertexConsumer {
        private final VertexConsumer d;
        private final String rt;

        Rec(VertexConsumer d, String rt) {
            this.d = d;
            this.rt = rt;
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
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
            record(pose, quad, rt);
            d.putBulkData(pose, quad, r, g, b, a, light, overlay);
        }

        @Override
        public void putBulkData(PoseStack.Pose pose, BakedQuad quad, float[] brightness, float r, float g, float b, float a,
                                int[] light, int overlay, boolean readAlpha) {
            record(pose, quad, rt);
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

    /** True when every sample records the same draws (count, pose, model-space vertices) as sample 0. */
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
            if (Math.abs(a[i] - b[i]) > 1e-5f) {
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
