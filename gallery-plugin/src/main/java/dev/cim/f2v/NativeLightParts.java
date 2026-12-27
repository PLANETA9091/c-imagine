package dev.cim.f2v;

import java.util.BitSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Proof-oriented static-capture pilot. A source polygon can belong to exactly
 * one packed-light group only when every captured vertex has that light.
 * Not a gradient renderer, animation driver, or dynamic-world light solution.
 */
final class NativeLightParts {
    static final String SUFFIX = "#lightpart:";
    static final String FLAG = "cim.f2v.nativeLightParts";
    private NativeLightParts() {}

    static boolean part(String state) {
        return state.contains(SUFFIX);
    }

    static String parent(String state) {
        return state.substring(0, state.indexOf(SUFFIX));
    }

    /**
     * Return an exact partition, or empty for a capture whose layer/gradient
     * needs more capable rendering. Restrict pilot to final unshaded chunk
     * colors and opaque/cutout geometry; reordering translucency is unsafe.
     */
    static Map<Integer, BitSet> partition(List<String> rows) {
        Map<Integer, BitSet> result = new TreeMap<>();
        for (int i = 0; i < rows.size(); i++) {
            String[] c = rows.get(i).split("\t", -1);
            int n = c.length;
            if (n != 41 && n != 42 && n != 47 && n != 48) return Map.of();
            if (!c[1].equals("0") || !c[2].equals("-1")) return Map.of();
            if ((n == 42 || n == 48) && !c[39].equals("solid") && !c[39].equals("cutout")) {
                return Map.of();
            }
            int[] p = GalleryPack.rowLightPair(c);
            if (p == null || p[0] < 0 || p[0] > 15 || p[1] < 0 || p[1] > 15) return Map.of();
            if (n == 47 || n == 48) {
                int[] gradient = GalleryPack.rowLightGradient(c);
                if (gradient == null) return Map.of();
                for (int j = 0; j < gradient.length; j += 2) {
                    if (gradient[j] != p[0] || gradient[j + 1] != p[1]) return Map.of();
                }
            }
            result.computeIfAbsent(p[0] * 16 + p[1], ignored -> new BitSet()).set(i);
        }
        // Every source row exactly once, including rows later rejected by
        // ordinary zero-area geometry hygiene.
        return result;
    }
}
