package dev.cim.rendercapture;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Independent expected geometry for box cubes, for checking a capture.
 *
 * <p>This computes the six faces of a box from its declared size (origin, size, grow, UV origin) with the
 * standard entity box UV layout. It does not call ModelPart, Cube or Polygon, so it can disagree with them.
 * The layout is written from the documented entity box convention (recalled, not read from the vanilla
 * source here), so a mismatch can mean the oracle is wrong; the negative test shows that it is sensitive.
 *
 * <p>Each quad becomes one key: sorted corner positions, outward normal, and the UV rectangle. Units are
 * model units (pixels / 16). Only identity poses and translations are covered; child rotations and mirrored
 * boxes are not (see README).
 */
public final class CubeOracle {

    /** A box as declared in a CubeListBuilder: pixels, with the grow (inflate) and the texture UV origin. */
    public record Box(float x, float y, float z, float w, float h, float d, float grow, int texU, int texV) {}

    private CubeOracle() {}

    /** Expected quad keys for one box, translated by (tx, ty, tz) in pixels (a PartPose offset), for a tw x th texture. */
    public static List<String> quadKeys(Box b, float tx, float ty, float tz, int tw, int th) {
        float x0 = b.x() - b.grow(), x1 = b.x() + b.w() + b.grow();
        float y0 = b.y() - b.grow(), y1 = b.y() + b.h() + b.grow();
        float z0 = b.z() - b.grow(), z1 = b.z() + b.d() + b.grow();
        float u = b.texU(), v = b.texV(), w = b.w(), h = b.h(), d = b.d();
        List<String> keys = new ArrayList<>(6);
        // +X face at x1: u-rect right of the depth band.
        keys.add(quad(x1 + tx, y0 + ty, z0 + tz, x1 + tx, y1 + ty, z0 + tz, x1 + tx, y1 + ty, z1 + tz, x1 + tx, y0 + ty, z1 + tz,
                1, 0, 0, u + d + w, v + d, u + 2 * d + w, v + d + h, tw, th));
        // -X face at x0.
        keys.add(quad(x0 + tx, y0 + ty, z0 + tz, x0 + tx, y0 + ty, z1 + tz, x0 + tx, y1 + ty, z1 + tz, x0 + tx, y1 + ty, z0 + tz,
                -1, 0, 0, u, v + d, u + d, v + d + h, tw, th));
        // +Y face at y0 (top in model space, the one with the lower y value in this layout).
        keys.add(quad(x0 + tx, y0 + ty, z0 + tz, x1 + tx, y0 + ty, z0 + tz, x1 + tx, y0 + ty, z1 + tz, x0 + tx, y0 + ty, z1 + tz,
                0, -1, 0, u + d, v, u + d + w, v + d, tw, th));
        // -Y face at y1.
        keys.add(quad(x0 + tx, y1 + ty, z0 + tz, x0 + tx, y1 + ty, z1 + tz, x1 + tx, y1 + ty, z1 + tz, x1 + tx, y1 + ty, z0 + tz,
                0, 1, 0, u + d + w, v, u + d + 2 * w, v + d, tw, th));
        // -Z face at z0.
        keys.add(quad(x0 + tx, y0 + ty, z0 + tz, x1 + tx, y0 + ty, z0 + tz, x1 + tx, y1 + ty, z0 + tz, x0 + tx, y1 + ty, z0 + tz,
                0, 0, -1, u + d, v + d, u + d + w, v + d + h, tw, th));
        // +Z face at z1.
        keys.add(quad(x1 + tx, y0 + ty, z1 + tz, x0 + tx, y0 + ty, z1 + tz, x0 + tx, y1 + ty, z1 + tz, x1 + tx, y1 + ty, z1 + tz,
                0, 0, 1, u + 2 * d + w, v + d, u + 2 * d + 2 * w, v + d + h, tw, th));
        return keys;
    }

    /** Quad keys of a captured consumer, in the same key format as {@link #quadKeys}. */
    public static List<String> capturedKeys(CaptureVertexConsumer c) {
        List<String> keys = new ArrayList<>();
        for (List<CaptureVertexConsumer.Vertex> q : c.quads()) {
            List<float[]> pos = new ArrayList<>();
            float umin = Float.MAX_VALUE, vmin = Float.MAX_VALUE, umax = -Float.MAX_VALUE, vmax = -Float.MAX_VALUE;
            for (CaptureVertexConsumer.Vertex v : q) {
                pos.add(new float[] {v.x(), v.y(), v.z()});
                umin = Math.min(umin, v.u());
                vmin = Math.min(vmin, v.v());
                umax = Math.max(umax, v.u());
                vmax = Math.max(vmax, v.v());
            }
            CaptureVertexConsumer.Vertex first = q.get(0);
            keys.add(positionsKey(pos) + " n=" + r(first.nx()) + "," + r(first.ny()) + "," + r(first.nz())
                    + " uv=" + r(umin) + "," + r(vmin) + "," + r(umax) + "," + r(vmax));
        }
        return keys;
    }

    /** Sorted multiset comparison: returns the keys that differ (expected minus actual, and actual minus expected). */
    public static List<String> diff(List<String> expected, List<String> actual) {
        List<String> e = new ArrayList<>(expected);
        List<String> a = new ArrayList<>(actual);
        Collections.sort(e);
        Collections.sort(a);
        List<String> out = new ArrayList<>();
        for (String k : e) {
            if (!a.remove(k)) {
                out.add("expected-only " + k);
            }
        }
        for (String k : a) {
            out.add("actual-only " + k);
        }
        return out;
    }

    private static String quad(float ax, float ay, float az, float bx, float by, float bz, float cx, float cy, float cz,
            float dx, float dy, float dz, float nx, float ny, float nz, float u0, float v0, float u1, float v1, int tw, int th) {
        float[][] p = {{ax / 16, ay / 16, az / 16}, {bx / 16, by / 16, bz / 16}, {cx / 16, cy / 16, cz / 16}, {dx / 16, dy / 16, dz / 16}};
        return positionsKey(List.of(p[0], p[1], p[2], p[3]))
                + " n=" + r(nx) + "," + r(ny) + "," + r(nz)
                + " uv=" + r(u0 / tw) + "," + r(v0 / th) + "," + r(u1 / tw) + "," + r(v1 / th);
    }

    private static String positionsKey(List<float[]> pos) {
        List<String> parts = new ArrayList<>();
        for (float[] p : pos) {
            parts.add(r(p[0]) + "," + r(p[1]) + "," + r(p[2]));
        }
        Collections.sort(parts);
        return String.join(" ", parts);
    }

    /** Rounds to 1e-3 so float noise does not split equal keys. */
    static String r(float f) {
        return String.format(Locale.ROOT, "%.3f", f);
    }
}
