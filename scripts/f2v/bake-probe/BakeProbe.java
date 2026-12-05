package net.cim.probe;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * 14-e332 THE CLIENT BAKE PROBE (the slice-24 P2's instrument): the ours
 * client's per-model cuboid bake, counted. The 26.3 client is unobfuscated,
 * so the agent weaves {@code UnbakedCuboidGeometry.bake(...)} directly and
 * this probe receives (result, elements, name) in the bytecode's push order.
 * The reflective read keeps the agent compile-time-free of client classes:
 * {@code QuadCollection.all} = the baked quad list, {@code ModelDebugName
 * .debugName()} = the model ref. The filter (-Dcim.bakeProbe.regex, default
 * {@code c-imagine:gallery/}) keeps the 73k-wrapper boot log sane; every
 * internal error is swallowed — the probe never breaks the boot.
 */
public final class BakeProbe {
    private static final long START = System.currentTimeMillis();
    private static volatile Field allField;
    private static volatile boolean allFieldResolved;
    private static volatile java.lang.reflect.Method debugNameMethod;
    private static volatile boolean debugNameResolved;
    private static volatile Pattern filter;
    /** 14-e334 THE NAME-DIAGNOSTIC RECEIPT: the first few model names print
     *  REGARDLESS of the filter — the actual debugName spelling lands in the
     *  client.out and the filter's correctness becomes measurable (the #683
     *  run's receipt: the filter matched against String.valueOf(the lambda)
     *  and zero lines landed — the debugName() read must come FIRST). */
    private static volatile int diagnosticPrinted;
    private static final Map<String, long[]> BAKES = new ConcurrentHashMap<>();
    /** The baked models whose quad count differs between two bake calls, or
     *  whose bake threw — the honest-anomaly classes. */
    private static final Map<String, String> ANOMALIES = new ConcurrentHashMap<>();

    private BakeProbe() {
    }

    /** The model's debug name: the ModelDebugName functional interface's
     *  debugName() when the object carries it, the toString fallback when
     *  not. Cached — the read runs once per class shape. */
    static String nameOf(Object name) {
        if (name == null) {
            return "null";
        }
        if (!debugNameResolved) {
            try {
                debugNameMethod = name.getClass().getMethod("debugName");
            } catch (Throwable ignore) {
                debugNameMethod = null;
            }
            debugNameResolved = true;
        }
        java.lang.reflect.Method m = debugNameMethod;
        if (m != null) {
            try {
                return String.valueOf(m.invoke(name));
            } catch (Throwable ignore) {
                // fall through to the toString
            }
        }
        return String.valueOf(name);
    }

    /** The weave's single injected call: the stack order is (result, elements, name). */
    public static void hit(Object quads, Object elements, Object name) {
        try {
            String ref = nameOf(name);
            if (diagnosticPrinted < 3) {
                System.out.println("[cim-bake] name-diag " + diagnosticPrinted + ": " + ref);
                diagnosticPrinted++;
            }
            if (filter == null) {
                String regex = System.getProperty("cim.bakeProbe.regex", "c-imagine:gallery/");
                filter = Pattern.compile(regex);
            }
            long elementCount = elements instanceof List<?> l ? l.size() : -1;
            long quadCount = -1;
            if (!allFieldResolved) {
                try {
                    Class<?> qc = Class.forName(
                            "net.minecraft.client.resources.model.geometry.QuadCollection");
                    Field f = qc.getDeclaredField("all");
                    f.setAccessible(true);
                    allField = f;
                } catch (Throwable ignore) {
                    // the client shape drifted: the probe degrades to name-only lines
                }
                allFieldResolved = true;
            }
            Field f = allField;
            if (f != null && quads != null) {
                try {
                    Object list = f.get(quads);
                    quadCount = list instanceof List<?> l ? l.size() : -1;
                } catch (Throwable ignore) {
                    quadCount = -1;
                }
            }
            if (!filter.matcher(ref).find()) {
                return;
            }
            long[] agg = BAKES.computeIfAbsent(ref, k -> new long[3]);
            synchronized (agg) {
                if (agg[2] == 0) {
                    agg[0] = elementCount;
                    agg[1] = quadCount;
                } else if (agg[1] != quadCount || agg[0] != elementCount) {
                    ANOMALIES.putIfAbsent(ref,
                            "bake drift: elements " + agg[0] + "->" + elementCount
                                    + " quads " + agg[1] + "->" + quadCount);
                }
                agg[2]++;
            }
            System.out.println("[cim-bake] " + ref + " elements=" + elementCount
                    + " quads=" + quadCount);
        } catch (Throwable ignore) {
            // the probe never breaks the boot
        }
    }

    /** The shutdown dump: the aggregate + the anomalies + the totals. */
    public static void dump() {
        try {
            long models = 0;
            long quads = 0;
            for (Map.Entry<String, long[]> e : BAKES.entrySet()) {
                models++;
                quads += e.getValue()[1] * e.getValue()[2];
            }
            System.out.println("[cim-bake] SUMMARY models=" + models
                    + " quads=" + quads + " ms=" + (System.currentTimeMillis() - START));
            for (Map.Entry<String, String> e : ANOMALIES.entrySet()) {
                System.out.println("[cim-bake] ANOMALY " + e.getKey() + " " + e.getValue());
            }
            System.out.println("[cim-bake] END");
        } catch (Throwable ignore) {
            // the probe never breaks the boot
        }
    }
}
