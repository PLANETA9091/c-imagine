package dev.cim.rendercapture;

import com.mojang.blaze3d.vertex.PoseStack;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Proof of concept: capture a mod's ModelPart geometry without a window or GL.
 *
 * <p>Steps: bake the model's LayerDefinition, render it through a RenderType-keyed
 * MultiBufferSource, capture each cube's local quads once together with its cumulative
 * model-space pose (ModelPart.visit), self-check that local-quads-times-pose reproduces the
 * whole-model render, then measure the two costs the runtime design depends on: the one-time
 * capture, and the per-tick pose-only update.
 */
public final class CapturePoc {

    /** Full-bright packed light (block 15, sky 15). */
    static final int FULL_BRIGHT = 0x00F000F0;

    /** Bytes per changed part on the wire: 1 part id + 6 int16 (3 position, 3 rotation). */
    static final int BYTES_PER_PART_UPDATE = 13;

    /** Local quads of one cube, plus the cube's cumulative model-space transform. */
    record CubeGroup(String path, int index, Matrix4f model, CaptureVertexConsumer local) {}

    /**
     * Usage: {@code poc <modelClass> <textureId>}. The texture id is required and is taken as supplied: it is
     * not derived from the model or the mod (see README). The RenderType is built from it, so reading it back
     * from the RenderType only shows that the RenderType carries the id that was passed in.
     */
    public static void main(String[] args) throws Exception {
        if (args.length < 2) {
            System.err.println("usage: poc <modelClass> <textureId>   (texture is supplied, not derived)");
            System.exit(2);
        }
        String modelClass = args[0];
        String texture = args[1];
        Locale.setDefault(Locale.ROOT);
        boolean dump = Boolean.getBoolean("capture.dump");

        HeadlessBoot.boot();
        ModelPart root = bakeRoot(modelClass);
        System.out.println("model=" + modelClass + " partsInTree=" + root.getAllParts().count()
                + " geometryParts=" + geometryParts(root));

        // 1. Whole-model capture, grouped by RenderType (texture + state).
        RenderType rt = RenderType.entityCutoutNoCull(ResourceLocation.parse(texture));
        CaptureBufferSource buffers = new CaptureBufferSource();
        root.render(new PoseStack(), buffers.getBuffer(rt), FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        CaptureVertexConsumer whole = buffers.buffers().get(rt);
        System.out.println("renderType=" + rt + " textureRefsInRenderType(round trip of the supplied id)=" + textureRefs(rt));
        System.out.println("whole-model: vertices=" + whole.vertexCount()
                + " quads=" + whole.quads().size() + " trailing=" + whole.trailingVertexCount());
        printQuads(whole, dump ? Integer.MAX_VALUE : 2);

        // 2. Per-cube capture: local quads once, cumulative pose from visit.
        List<CubeGroup> groups = captureCubes(root);
        System.out.println("cube groups=" + groups.size());
        for (CubeGroup g : groups) {
            Vector3f origin = new Vector3f(0, 0, 0);
            g.model().transformPosition(origin);
            System.out.printf("  [%s] index=%d quads=%d origin=(%.3f, %.3f, %.3f)%n",
                    g.path(), g.index(), g.local().quads().size(), origin.x, origin.y, origin.z);
        }

        // 3. Self-check: local quads transformed by the cube pose must match the whole render.
        selfCheck(groups, whole);

        // 4. Oracle: the capture of the model's cubes must equal the cubes' own geometry (see CubeOracleTest for the
        // independent oracle; the squirrel uses the self-check above, since its child rotations are outside the oracle).

        // 5. Costs: one-time capture (offline or lazy), then runtime pose-only update.
        benchCapture(root, rt);
        benchPoseUpdate(root, groups.size());
    }

    /** Parts that carry at least one cube, counted from the visit (a part with no cubes emits nothing). */
    static int geometryParts(ModelPart root) {
        Set<String> paths = new LinkedHashSet<>();
        root.visit(new PoseStack(), (pose, path, index, cube) -> paths.add(path));
        return paths.size();
    }

    static ModelPart bakeRoot(String modelClass) throws ReflectiveOperationException {
        Class<?> cls = Class.forName(modelClass, true, CapturePoc.class.getClassLoader());
        LayerDefinition def = (LayerDefinition) cls.getMethod("createBodyLayer").invoke(null);
        return def.bakeRoot();
    }

    static List<CubeGroup> captureCubes(ModelPart root) {
        List<CubeGroup> groups = new ArrayList<>();
        root.visit(new PoseStack(), (pose, path, index, cube) -> {
            CaptureVertexConsumer local = new CaptureVertexConsumer();
            cube.compile(new PoseStack().last(), local, FULL_BRIGHT, OverlayTexture.NO_OVERLAY, -1);
            groups.add(new CubeGroup(path, index, new Matrix4f(pose.pose()), local));
        });
        return groups;
    }

    static void selfCheck(List<CubeGroup> groups, CaptureVertexConsumer whole) {
        Map<String, Integer> expected = new HashMap<>();
        int total = 0;
        for (CubeGroup g : groups) {
            for (CaptureVertexConsumer.Vertex v : g.local().vertices()) {
                Vector3f p = new Vector3f(v.x(), v.y(), v.z());
                g.model().transformPosition(p);
                expected.merge(key(p.x, p.y, p.z), 1, Integer::sum);
                total++;
            }
        }
        Map<String, Integer> actual = new HashMap<>();
        for (CaptureCheckVertex v : CaptureCheckVertex.of(whole)) {
            actual.merge(key(v.x, v.y, v.z), 1, Integer::sum);
        }
        int matched = 0;
        for (Map.Entry<String, Integer> e : expected.entrySet()) {
            matched += Math.min(e.getValue(), actual.getOrDefault(e.getKey(), 0));
        }
        System.out.println("self-check: cube-local vertices x cube pose matched whole render: "
                + matched + "/" + total + (matched == total ? " (exact)" : " (MISMATCH)"));
    }

    /** Position-only view of a captured vertex, used by the self-check. */
    record CaptureCheckVertex(float x, float y, float z) {
        static List<CaptureCheckVertex> of(CaptureVertexConsumer c) {
            List<CaptureCheckVertex> out = new ArrayList<>(c.vertexCount());
            for (CaptureVertexConsumer.Vertex v : c.vertices()) {
                out.add(new CaptureCheckVertex(v.x(), v.y(), v.z()));
            }
            return out;
        }
    }

    /** Percentile of a sorted array, nearest-rank. */
    static double percentile(long[] sorted, double p) {
        int idx = (int) Math.min(sorted.length - 1, Math.ceil(p * sorted.length) - 1);
        return sorted[Math.max(0, idx)];
    }

    static void benchCapture(ModelPart root, RenderType rt) {
        int warmup = 300;
        int runs = 2000;
        for (int i = 0; i < warmup; i++) {
            root.render(new PoseStack(), new CaptureBufferSource().getBuffer(rt), FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        }
        long[] ns = new long[runs];
        for (int i = 0; i < runs; i++) {
            CaptureBufferSource b = new CaptureBufferSource();
            long t = System.nanoTime();
            root.render(new PoseStack(), b.getBuffer(rt), FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
            ns[i] = System.nanoTime() - t;
        }
        Arrays.sort(ns);
        System.out.printf("BUDGET capture_whole_model_us median=%.1f p95=%.1f (warmup=%d runs=%d, steady state, per model)%n",
                ns[ns.length / 2] / 1000.0, percentile(ns, 0.95) / 1000.0, warmup, runs);
    }

    static void benchPoseUpdate(ModelPart root, int cubeCount) {
        ModelPart animated = root.getAllParts().skip(1).findFirst().orElse(root);
        float[][] sink = new float[1][16 * cubeCount];
        int[] cursor = new int[1];
        ModelPart.Visitor store = (pose, path, index, cube) -> {
            float[] m = sink[0];
            pose.pose().get(m, cursor[0]);
            cursor[0] += 16;
        };
        int instances = 100;
        int ticks = 2000;
        int warmBatches = 5;
        int batches = 30;
        long checksum = 0;
        long[] batchNs = new long[batches];
        for (int b = 0; b < warmBatches + batches; b++) {
            long t0 = System.nanoTime();
            for (int tick = 0; tick < ticks; tick++) {
                for (int i = 0; i < instances; i++) {
                    animated.xRot = (tick + i) * 0.001f;
                    cursor[0] = 0;
                    root.visit(new PoseStack(), store);
                    checksum += Float.floatToIntBits(sink[0][0]);
                }
            }
            long elapsed = System.nanoTime() - t0;
            if (b >= warmBatches) {
                batchNs[b - warmBatches] = elapsed;
            }
        }
        long[] sorted = batchNs.clone();
        Arrays.sort(sorted);
        double medNs = sorted[sorted.length / 2] / ((double) ticks * instances);
        double p95Ns = percentile(sorted, 0.95) / ((double) ticks * instances);
        int parts = geometryParts(root);
        System.out.printf("BUDGET pose_update_ns_per_instance_tick median=%.0f p95=%.0f cubes=%d geometryParts=%d "
                + "(%d batches of %d ticks x %d instances, after %d warm batches)%n",
                medNs, p95Ns, cubeCount, parts, batches, ticks, instances, warmBatches);
        System.out.printf("BUDGET wire_bytes_per_instance_tick_all_parts=%d changed_1_part=%d%n",
                parts * BYTES_PER_PART_UPDATE, BYTES_PER_PART_UPDATE);
        System.out.printf("BUDGET wire_bytes_per_tick_100_instances_1_changed_part=%d (checksum %d)%n",
                100 * BYTES_PER_PART_UPDATE, checksum);
    }

    static void printQuads(CaptureVertexConsumer c, int max) {
        List<List<CaptureVertexConsumer.Vertex>> quads = c.quads();
        for (int q = 0; q < Math.min(max, quads.size()); q++) {
            StringBuilder sb = new StringBuilder("  quad " + q + ":");
            for (CaptureVertexConsumer.Vertex v : quads.get(q)) {
                sb.append(String.format(" [p=(%.3f,%.3f,%.3f) uv=(%.4f,%.4f) n=(%.2f,%.2f,%.2f) argb=%08x]",
                        v.x(), v.y(), v.z(), v.u(), v.v(), v.nx(), v.ny(), v.nz(), v.argb()));
            }
            System.out.println(sb);
        }
    }

    static String key(float x, float y, float z) {
        return Math.round(x * 1000) + "," + Math.round(y * 1000) + "," + Math.round(z * 1000);
    }

    /** Finds ResourceLocations reachable from a RenderType's state (texture is stored there, not in the name). */
    static List<String> textureRefs(Object o) {
        List<String> out = new ArrayList<>();
        collect(o, 4, out);
        return new ArrayList<>(new LinkedHashSet<>(out));
    }

    private static void collect(Object o, int depth, List<String> out) {
        if (o == null || depth < 0) {
            return;
        }
        if (o instanceof ResourceLocation rl) {
            out.add(rl.toString());
            return;
        }
        if (o instanceof Optional<?> opt) {
            opt.ifPresent(v -> collect(v, depth, out));
            return;
        }
        if (!o.getClass().getName().startsWith("net.minecraft.")) {
            return;
        }
        for (Class<?> c = o.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive()) {
                    continue;
                }
                try {
                    f.setAccessible(true);
                    collect(f.get(o), depth - 1, out);
                } catch (ReflectiveOperationException | RuntimeException e) {
                    // Not every field is reflectable on a given JDK; skip it.
                }
            }
        }
    }
}
