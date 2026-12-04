package dev.cim.rendercapture;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.model.geom.ModelPart;
import samebutdifferent.ecologics.client.model.SquirrelModel;

/**
 * Cost of one pose update per instance: {@code setupAnim} (real Ecologics code) plus pose
 * extraction ({@link PoseMath}: 12 parts, each local transform and a composition down the tree).
 *
 * <p>Method: {@value #INSTANCES} distinct models with their own stubs and part trees, cycled
 * round-robin so caches see several instances. Warm-up runs first and is discarded. Then
 * {@code BATCHES} timed batches of {@value #BATCH} instance-ticks each; each batch gives one
 * sample of ns per instance-tick. Median and p95 are taken over the samples. Three modes run in
 * one JVM: setupAnim only, extraction only (on already-animated models), and both.
 *
 * <p>Usage: {@code SquirrelPoseBench <outFile>}. Also checks the extraction once against vanilla
 * matrices, so the timed code is the verified code.
 */
public final class SquirrelPoseBench {

    static final int INSTANCES = 64;
    static final int BATCH = 256;
    static final int WARM_BATCHES = 800;
    static final int BATCHES = 2000;

    record Inst(SquirrelModel model, SquirrelStub stub, ModelPart[] parts, int[] parent, double[][] world) {}

    private SquirrelPoseBench() {}

    public static void main(String[] args) throws Exception {
        Locale.setDefault(Locale.ROOT);
        HeadlessBoot.boot();
        Inst[] insts = new Inst[INSTANCES];
        for (int i = 0; i < INSTANCES; i++) {
            ModelPart root = SquirrelPoseCheck.bake();
            List<SquirrelPoseCheck.Part> tree = SquirrelPoseCheck.traverse(root);
            ModelPart[] parts = new ModelPart[tree.size()];
            int[] parent = new int[tree.size()];
            for (int k = 0; k < parts.length; k++) {
                parts[k] = tree.get(k).part();
                parent[k] = tree.get(k).parent();
            }
            insts[i] = new Inst(new SquirrelModel(root), SquirrelStub.allocate(i % 4 == 3), parts, parent,
                    new double[parts.length][PoseMath.STRIDE]);
        }

        // Correctness of the timed code path, once, against vanilla.
        Inst probe = insts[0];
        probe.model().setupAnim(probe.stub(), 1.25f, 0.6f, 40f, 15f, -20f);
        extract(probe);
        double maxDiff = 0;
        for (int k = 0; k < probe.parts().length; k++) {
            // Vanilla chain on the probe's own parts: translateAndRotate root to part.
            com.mojang.blaze3d.vertex.PoseStack ps = new com.mojang.blaze3d.vertex.PoseStack();
            java.util.ArrayList<Integer> chain = new java.util.ArrayList<>();
            for (int c = k; c >= 0; c = probe.parent()[c]) {
                chain.add(0, c);
            }
            for (int c : chain) {
                probe.parts()[c].translateAndRotate(ps);
            }
            float[] v = new float[16];
            ps.last().pose().get(v);
            float[] m = new float[16];
            PoseMath.toMatrix(probe.world()[k], m);
            for (int e = 0; e < 16; e++) {
                maxDiff = Math.max(maxDiff, Math.abs(m[e] - v[e]));
            }
        }
        System.out.printf(Locale.ROOT, "bench correctness: extraction vs vanilla matrices, maxAbsDiff=%.3e (%s)%n",
                maxDiff, maxDiff <= SquirrelPoseCheck.TOL ? "PASS" : "FAIL");
        if (maxDiff > SquirrelPoseCheck.TOL) {
            System.exit(1);
        }

        String[] modes = {"setupAnim", "extract", "both"};
        System.out.printf(Locale.ROOT, "config: instances=%d batch=%d warmBatches=%d batches=%d parts=%d jvm=%s%n",
                INSTANCES, BATCH, WARM_BATCHES, BATCHES, insts[0].parts().length, System.getProperty("java.version"));
        StringBuilder out = new StringBuilder();
        for (String mode : modes) {
            double[] samples = run(insts, mode);
            Arrays.sort(samples);
            double median = pct(samples, 0.50);
            double p95 = pct(samples, 0.95);
            double mean = Arrays.stream(samples).average().orElse(Double.NaN);
            String line = String.format(Locale.ROOT,
                    "mode=%-9s ns_per_instance_tick median=%8.1f p95=%8.1f mean=%8.1f min=%8.1f max=%8.1f samples=%d",
                    mode, median, p95, mean, samples[0], samples[samples.length - 1], samples.length);
            System.out.println(line);
            out.append(line).append('\n');
        }
        System.out.println("sink=" + sink);
        if (args.length > 0) {
            java.nio.file.Files.writeString(java.nio.file.Path.of(args[0]), out.toString());
        }
    }

    static volatile double sink;

    /** Runs one mode: warm-up batches (discarded), then timed batches. Returns ns per instance-tick per batch. */
    static double[] run(Inst[] insts, String mode) {
        double[] samples = new double[BATCHES];
        long n = 0;
        if (mode.equals("extract")) {
            // Extraction is timed on animated poses (non-zero angles), not on the rest pose.
            for (int i = 0; i < INSTANCES; i++) {
                Inst in = insts[i];
                in.model().setupAnim(in.stub(), 1.0f + i * 0.05f, 0.5f, 0f, 10f, -5f);
            }
        }
        double acc = 0;
        for (int b = 0; b < WARM_BATCHES + BATCHES; b++) {
            long t0 = System.nanoTime();
            for (int k = 0; k < BATCH; k++, n++) {
                Inst in = insts[(int) (n % INSTANCES)];
                float limbSwing = (n & 1023) * 0.0061f;
                float limbSwingAmount = ((n * 7) & 255) / 255f;
                float ageInTicks = (float) n;
                float netHeadYaw = ((n * 3) & 63) - 31f;
                float headPitch = ((n * 5) & 31) - 15f;
                if (!mode.equals("extract")) {
                    in.model().setupAnim(in.stub(), limbSwing, limbSwingAmount, ageInTicks, netHeadYaw, headPitch);
                }
                if (!mode.equals("setupAnim")) {
                    extract(in);
                    acc += in.world()[in.world().length - 1][3];
                }
            }
            long t1 = System.nanoTime();
            if (b >= WARM_BATCHES) {
                samples[b - WARM_BATCHES] = (t1 - t0) / (double) BATCH;
            }
        }
        sink = acc;
        return samples;
    }

    /** Local transform of each part and composition down the tree into in.world. */
    static void extract(Inst in) {
        ModelPart[] parts = in.parts();
        int[] parent = in.parent();
        double[][] world = in.world();
        double[] loc = new double[PoseMath.STRIDE];
        double[] scratch = PoseMath.newScratch();
        for (int k = 0; k < parts.length; k++) {
            PoseMath.local(parts[k], loc, scratch);
            if (parent[k] < 0) {
                System.arraycopy(loc, 0, world[k], 0, PoseMath.STRIDE);
            } else {
                PoseMath.compose(world[parent[k]], loc, world[k]);
            }
        }
    }

    static double pct(double[] sorted, double p) {
        int idx = (int) Math.ceil(p * sorted.length) - 1;
        return sorted[Math.max(0, Math.min(sorted.length - 1, idx))];
    }
}
