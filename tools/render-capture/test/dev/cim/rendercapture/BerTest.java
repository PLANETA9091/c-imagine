package dev.cim.rendercapture;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.world.level.block.RotatedPillarBlock;

/**
 * BER capture check. The kinetic renderer draws the shaft rotated about its own axis by the angle Create computes
 * for the block entity (a fixed per-position offset at speed 0 and clock 0). The captured quads must therefore be
 * the baked quads of the same state under one rotation about the vertical axis through the block centre. The
 * check finds that rotation from the data (candidates from the captured vertices) and then requires the whole
 * quad set to match under it. A rotation of the baked set alone is not enough to pass: the negative checks use a
 * rotation 0.3 rad away and the x-axis model.
 *
 * <p>Needs BAKE_JARS and natives. Run with {@code run.sh ber-test}.
 */
public final class BerTest {

    private static int checks;
    private static int failures;

    public static void main(String[] args) throws Exception {
        Locale.setDefault(Locale.ROOT);
        BerCaptureProbe.Setup s = BerCaptureProbe.setup();
        CaptureBufferSource buffers = BerCaptureProbe.render(s);
        List<List<CaptureVertexConsumer.Vertex>> captured = new ArrayList<>();
        for (CaptureVertexConsumer c : buffers.buffers().values()) {
            captured.addAll(c.quads());
        }
        List<float[]> bakedVerts = bakedVertices(s, axisOf(s));
        List<String> capturedKeys = keys(captured);

        check(captured.size() == 6, "BER emits the shaft's 6 quads (captured " + captured.size() + ")");
        Double theta = findRotation(bakedVerts, captured);
        check(theta != null, "captured vertices are a rigid rotation of the baked shaft about the block's vertical axis");
        if (theta != null) {
            System.out.printf("BER recovered rotation theta=%.4f rad (%.2f deg) about (0.5, 0.5)%n", theta, Math.toDegrees(theta));
            List<String> rotatedKeys = keys(rotate(bakedVerts, theta));
            check(new TreeSet<>(rotatedKeys).equals(new TreeSet<>(capturedKeys)),
                    "all 6 captured quads equal the baked quads under that rotation");
            check(!new TreeSet<>(keys(rotate(bakedVerts, theta + 0.3))).equals(new TreeSet<>(capturedKeys)),
                    "negative: a rotation 0.3 rad away does not match");
        }
        List<float[]> xVerts = bakedVertices(s, net.minecraft.core.Direction.Axis.X);
        check(findRotation(xVerts, captured) == null, "negative: the x-axis model does not match the captured y-axis quads");

        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) {
            System.exit(1);
        }
    }

    static net.minecraft.core.Direction.Axis axisOf(BerCaptureProbe.Setup s) {
        return s.state().getValue(RotatedPillarBlock.AXIS);
    }

    /** Vertices of the baked quads of the state (4 per quad, in quad order). */
    static List<float[]> bakedVertices(BerCaptureProbe.Setup s, net.minecraft.core.Direction.Axis axis) {
        net.minecraft.world.level.block.state.BlockState state = s.state().setValue(RotatedPillarBlock.AXIS, axis);
        List<float[]> out = new ArrayList<>();
        for (BakedQuad q : BerCaptureProbe.bakedQuads(s.baked(), state)) {
            for (int i = 0; i < 4; i++) {
                out.add(new float[] {
                    Float.intBitsToFloat(q.getVertices()[i * 8]),
                    Float.intBitsToFloat(q.getVertices()[i * 8 + 1]),
                    Float.intBitsToFloat(q.getVertices()[i * 8 + 2])});
            }
        }
        return out;
    }

    /** Finds theta such that rotating every baked vertex by theta about (0.5, 0.5) in XZ gives the captured vertex set. */
    static Double findRotation(List<float[]> baked, List<List<CaptureVertexConsumer.Vertex>> captured) {
        if (baked.isEmpty()) {
            return null;
        }
        List<String> target = new ArrayList<>(keys(captured));
        float[] b0 = baked.get(0);
        for (List<CaptureVertexConsumer.Vertex> q : captured) {
            for (CaptureVertexConsumer.Vertex c : q) {
                double theta = Math.atan2(c.z() - 0.5, c.x() - 0.5) - Math.atan2(b0[2] - 0.5, b0[0] - 0.5);
                if (new TreeSet<>(keys(rotate(baked, theta))).equals(new TreeSet<>(target))) {
                    return theta;
                }
            }
        }
        return null;
    }

    /** Rotates the baked vertices about the vertical axis through (0.5, *, 0.5) and returns them as 6 quads of 4 vertices. */
    static List<List<CaptureVertexConsumer.Vertex>> rotate(List<float[]> verts, double theta) {
        List<List<CaptureVertexConsumer.Vertex>> quads = new ArrayList<>();
        double c = Math.cos(theta), s = Math.sin(theta);
        for (int i = 0; i < verts.size(); i += 4) {
            List<CaptureVertexConsumer.Vertex> q = new ArrayList<>();
            for (int k = i; k < i + 4; k++) {
                float[] p = verts.get(k);
                double dx = p[0] - 0.5, dz = p[2] - 0.5;
                q.add(new CaptureVertexConsumer.Vertex((float) (0.5 + c * dx - s * dz), p[1], (float) (0.5 + s * dx + c * dz),
                        0f, 0f, 0f, 0f, 0f, 0, 0, 0));
            }
            quads.add(q);
        }
        return quads;
    }

    /** One key per quad: sorted, rounded corners. */
    static List<String> keys(List<List<CaptureVertexConsumer.Vertex>> quads) {
        List<String> keys = new ArrayList<>();
        for (List<CaptureVertexConsumer.Vertex> q : quads) {
            List<String> corners = new ArrayList<>();
            for (CaptureVertexConsumer.Vertex v : q) {
                corners.add(CubeOracle.r(v.x()) + "," + CubeOracle.r(v.y()) + "," + CubeOracle.r(v.z()));
            }
            Collections.sort(corners);
            keys.add(String.join(" ", corners));
        }
        return keys;
    }

    static void check(boolean ok, String msg) {
        checks++;
        if (!ok) {
            failures++;
            System.out.println("FAIL: " + msg);
        } else {
            System.out.println("ok: " + msg);
        }
    }
}
