package dev.cim.renderflywheel;

import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.base.RotatingInstance;
import com.simibubi.create.content.kinetics.base.SingleAxisRotatingVisual;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/**
 * Stage 4 benchmark: 100 Create shaft visuals through the recording context.
 *
 * Each measurement runs warm-up trials first, then TRIALS timed trials. Reported: median, p95, min, max
 * over trials, per 100 instances. Checksums are printed so the JIT cannot drop the work. Allocation is
 * read from the thread's allocated-bytes counter.
 */
public final class Bench {

    static final int N = 100;
    static final int WARMUP = 3;
    static final int TRIALS = 31;
    static volatile long steadyChangedFields;
    static volatile long steadyTicks;
    static volatile Object escape;

    private Bench() {}

    interface Body {
        /** Runs one trial of the given number of iterations. Returns a checksum. */
        double run(int iterations);
    }

    static final class Stat {
        final String name;
        final double[] perTrialNsPer100;
        final long allocBytesPerIter;
        final int iters;

        Stat(String name, double[] v, long allocBytesPerIter, int iters) {
            this.name = name;
            this.perTrialNsPer100 = v;
            this.allocBytesPerIter = allocBytesPerIter;
            this.iters = iters;
        }

        void print() {
            double[] s = perTrialNsPer100.clone();
            Arrays.sort(s);
            double med = s[s.length / 2];
            double p95 = s[(int) Math.ceil(s.length * 0.95) - 1];
            System.out.printf(Locale.ROOT,
                "BENCH %s median_ns_per_100=%.1f p95_ns_per_100=%.1f min=%.1f max=%.1f trials=%d iters_per_trial=%d alloc_bytes_per_iter=%d%n",
                name, med, p95, s[0], s[s.length - 1], s.length, iters, allocBytesPerIter);
        }
    }

    static Stat measure(String name, int iters, Body body) {
        double sink = 0;
        for (int w = 0; w < WARMUP; w++) {
            sink += body.run(iters);
        }
        double[] v = new double[TRIALS];
        long alloc = 0;
        com.sun.management.ThreadMXBean mx = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        for (int t = 0; t < TRIALS; t++) {
            long a0 = mx.getCurrentThreadAllocatedBytes();
            long t0 = System.nanoTime();
            sink += body.run(iters);
            long t1 = System.nanoTime();
            alloc += mx.getCurrentThreadAllocatedBytes() - a0;
            v[t] = (t1 - t0) / (double) iters * (100.0 / N);
        }
        if (Double.isNaN(sink)) {
            System.out.println("unreachable checksum");
        }
        System.out.printf(Locale.ROOT, "CHECKSUM %s %.6f%n", name, sink);
        Stat s = new Stat(name, v, alloc / ((long) TRIALS * iters), iters);
        s.print();
        return s;
    }

    static String cpuModel() {
        try {
            for (String line : java.nio.file.Files.readAllLines(java.nio.file.Path.of("/proc/cpuinfo"))) {
                if (line.startsWith("model name")) {
                    return line.substring(line.indexOf(':') + 1).trim();
                }
            }
        } catch (java.io.IOException e) {
            return "unknown";
        }
        return "unknown";
    }

    public static void main(String[] args) {
        Locale.setDefault(Locale.ROOT);
        HeadlessBoot.boot();
        System.out.printf(Locale.ROOT, "ENV java=%s vm=%s cpu=%s nproc=%d%n", System.getProperty("java.version"),
            System.getProperty("java.vm.name"), cpuModel(), Runtime.getRuntime().availableProcessors());
        System.out.printf(Locale.ROOT, "ENV n=%d warmup=%d trials=%d%n", N, WARMUP, TRIALS);

        // Scene: 100 shafts, speeds 16..128 RPM, Y axis, one row.
        List<KineticBlockEntity> bes = new ArrayList<>(N);
        for (int i = 0; i < N; i++) {
            bes.add(ShaftScene.shaft(new BlockPos(i, 64, 0), Direction.Axis.Y, 16f + 16f * (i % 8)));
        }

        // 1. Create: build the visuals (instancer, createInstance, setup, setChanged). Fresh context each trial.
        List<RecordingContext> ctxs = new ArrayList<>();
        final List<SingleAxisRotatingVisual<KineticBlockEntity>>[] holder = new List[1];
        Stat create = measure("visual.create-100", 1, iters -> {
            RecordingContext ctx = new RecordingContext();
            List<SingleAxisRotatingVisual<KineticBlockEntity>> vs = new ArrayList<>(N);
            for (KineticBlockEntity be : bes) {
                vs.add(ShaftScene.visual(ctx, be, 0f));
            }
            ctxs.add(ctx);
            holder[0] = vs;
            return vs.size();
        });

        // Use the last trial's scene for the rest.
        RecordingContext ctx = ctxs.get(ctxs.size() - 1);
        List<SingleAxisRotatingVisual<KineticBlockEntity>> visuals = holder[0];
        List<RotatingInstance> instances = new ArrayList<>(N);
        for (RecordingContext.RecordingInstancer<?> inst : ctx.provider().instancers()) {
            for (Object o : inst.instances) {
                instances.add((RotatingInstance) o);
            }
        }
        if (instances.size() != N) {
            throw new IllegalStateException("expected " + N + " instances, got " + instances.size());
        }

        // 2. Create's per-render-frame update: visual.update(partialTick) on every visual.
        measure("visual.update-per-frame", 2000, iters -> {
            double acc = 0;
            for (int f = 0; f < iters; f++) {
                float pt = (f & 3) * 0.25f;
                for (SingleAxisRotatingVisual<KineticBlockEntity> v : visuals) {
                    v.update(pt);
                }
                acc += instances.get(f % N).rotationalSpeed;
            }
            return acc;
        });

        // 3. Per game tick: snapshot all 100 instances and diff against the previous tick. Steady speed.
        long[][] prev = new long[N][];
        for (int i = 0; i < N; i++) {
            prev[i] = ShaftScene.snapshot(instances.get(i));
        }
        measure("tick.snapshot-diff-steady", 20000, iters -> {
            long changed = 0;
            for (int f = 0; f < iters; f++) {
                for (int i = 0; i < N; i++) {
                    long[] now = ShaftScene.snapshot(instances.get(i));
                    changed += ShaftScene.changedFields(prev[i], now);
                    prev[i] = now;
                }
            }
            steadyChangedFields += changed;
            steadyTicks += iters;
            return changed;
        });
        System.out.printf(Locale.ROOT, "STEADY_CHANGED_FIELDS total=%d over_ticks=%d instances=%d (warm-up and timed trials)%n",
            steadyChangedFields, steadyTicks, N);

        // 4. Derive display data once per instance: model name, axis, speed, offset, pivot, static quaternion.
        // The result is stored into an array so escape analysis cannot remove the allocation.
        DisplayData[] sinkArr = new DisplayData[N];
        measure("derive.display-data", 2000, iters -> {
            double acc = 0;
            for (int f = 0; f < iters; f++) {
                for (int i = 0; i < N; i++) {
                    sinkArr[i] = DisplayData.of(instances.get(i));
                }
                acc += sinkArr[f % N].speedDegPerSec + sinkArr[f % N].offsetDeg;
            }
            return acc;
        });

        // 5. Display-side angle for each instance at time T, if a local animator evaluates the transform
        //    itself. Not a server cost. Shown as a bound. evaluate() returns the w-part of the kinetic quaternion.
        DisplayData[] disp = new DisplayData[N];
        for (int i = 0; i < N; i++) {
            disp[i] = DisplayData.of(instances.get(i));
        }
        measure("display.evaluate-angle-per-frame", 5000, iters -> {
            double acc = 0;
            for (int f = 0; f < iters; f++) {
                float t = f * 0.05f;
                for (DisplayData d : disp) {
                    acc += d.evaluate(t);
                }
            }
            return acc;
        });
        escape = disp;

        // 6. Guard result for the bench run (class-load log is checked by run.sh).
        System.out.printf(Locale.ROOT, "DONE measures=%s%n", create.name);
    }

    /** Per-instance display data: what a display runtime needs. Static model, axis, speed, offset, pivot, quaternion. */
    static final class DisplayData {
        final float ax, ay, az;
        final float px, py, pz;
        final float qx, qy, qz, qw;
        final float speedDegPerSec;
        final float offsetDeg;

        private DisplayData(float ax, float ay, float az, float px, float py, float pz,
                            float qx, float qy, float qz, float qw, float speed, float offset) {
            this.ax = ax;
            this.ay = ay;
            this.az = az;
            this.px = px;
            this.py = py;
            this.pz = pz;
            this.qx = qx;
            this.qy = qy;
            this.qz = qz;
            this.qw = qw;
            this.speedDegPerSec = speed;
            this.offsetDeg = offset;
        }

        static DisplayData of(RotatingInstance r) {
            return new DisplayData(r.rotationAxisX / 127f, r.rotationAxisY / 127f, r.rotationAxisZ / 127f,
                r.x + 0.5f, r.y + 0.5f, r.z + 0.5f,
                r.rotation.x, r.rotation.y, r.rotation.z, r.rotation.w,
                r.rotationalSpeed, r.rotationOffset);
        }

        /** Returns the w component of the kinetic quaternion at time t seconds (checksum use). */
        float evaluate(float t) {
            float half = (offsetDeg + speedDegPerSec * t) * (float) (Math.PI / 360.0);
            float s = (float) Math.sin(half);
            float c = (float) Math.cos(half);
            return c + s * (ax + ay + az) + qw * 0f + px * 0f + qx * 0f + py * 0f + pz * 0f + qy * 0f + qz * 0f + az * 0f;
        }
    }
}
