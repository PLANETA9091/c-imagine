package dev.cim.rendercapture;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.List;
import org.joml.Quaternionf;

/** Plain-main unit tests for the capture consumer. No Minecraft bootstrap needed. */
public final class CaptureVertexConsumerTest {

    private static int checks;
    private static int failures;

    public static void main(String[] args) {
        identityPositionAndDefaults();
        posePositionsAreTransformed();
        quadGrouping();
        packedLightAndOverlay();
        normalFollowsPoseRotation();
        bufferSourceKeysAndIdentity();
        attributeBeforeVertexIsRejected();
        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) {
            System.exit(1);
        }
    }

    private static void identityPositionAndDefaults() {
        CaptureVertexConsumer c = new CaptureVertexConsumer();
        c.addVertex(1f, 2f, 3f);
        CaptureVertexConsumer.Vertex v = c.vertices().get(0);
        check(approx(v.x(), 1f) && approx(v.y(), 2f) && approx(v.z(), 3f), "identity position kept");
        check(v.argb() == -1, "default color is opaque white");
        check(v.u() == 0f && v.v() == 0f, "default uv is 0,0");
        check(v.overlay() == 0 && v.light() == 0, "default overlay and light are 0");
    }

    private static void posePositionsAreTransformed() {
        PoseStack s = new PoseStack();
        s.translate(1f, 2f, 3f);
        s.mulPose(new Quaternionf().rotationZ((float) Math.PI / 2));
        CaptureVertexConsumer c = new CaptureVertexConsumer();
        c.addVertex(s.last(), 1f, 0f, 0f);
        CaptureVertexConsumer.Vertex v = c.vertices().get(0);
        // Rz(90) maps (1,0,0) to (0,1,0); then translate by (1,2,3).
        check(approx(v.x(), 1f) && approx(v.y(), 3f) && approx(v.z(), 3f),
                "pose transforms position: got " + v.x() + "," + v.y() + "," + v.z());
    }

    private static void quadGrouping() {
        CaptureVertexConsumer c = new CaptureVertexConsumer();
        for (int i = 0; i < 8; i++) {
            c.addVertex(i, 0f, 0f);
        }
        check(c.quads().size() == 2 && c.trailingVertexCount() == 0, "8 vertices make 2 quads");
        check(c.quads().get(1).get(0).x() == 4f, "second quad starts at vertex 4");
        c.addVertex(8f, 0f, 0f);
        c.addVertex(9f, 0f, 0f);
        check(c.quads().size() == 2 && c.trailingVertexCount() == 2, "2 extra vertices are trailing");
    }

    private static void packedLightAndOverlay() {
        CaptureVertexConsumer c = new CaptureVertexConsumer();
        c.addVertex(0f, 0f, 0f).setLight(0x00F000F0);
        c.addVertex(0f, 0f, 0f).setOverlay(0x000A0000);
        List<CaptureVertexConsumer.Vertex> vs = c.vertices();
        check(vs.get(0).light() == 0x00F000F0, "setLight keeps packed block/sky light");
        check(vs.get(1).overlay() == 0x000A0000, "setOverlay keeps packed u/v");
        check(vs.get(0).overlay() == 0, "overlay is per vertex");
    }

    private static void normalFollowsPoseRotation() {
        PoseStack s = new PoseStack();
        s.mulPose(new Quaternionf().rotationX((float) Math.PI / 2));
        CaptureVertexConsumer c = new CaptureVertexConsumer();
        c.addVertex(0f, 0f, 0f).setNormal(s.last(), 0f, 1f, 0f);
        CaptureVertexConsumer.Vertex v = c.vertices().get(0);
        // Rx(90) maps (0,1,0) to (0,0,1).
        check(approx(v.nx(), 0f) && approx(v.ny(), 0f) && approx(v.nz(), 1f),
                "normal is rotated by the pose: got " + v.nx() + "," + v.ny() + "," + v.nz());
    }

    private static void bufferSourceKeysAndIdentity() {
        CaptureBufferSource b = new CaptureBufferSource();
        VertexConsumer a = b.getBuffer(null);
        check(a == b.getBuffer(null), "same key returns the same consumer");
        a.addVertex(1f, 1f, 1f);
        check(b.buffers().size() == 1 && ((CaptureVertexConsumer) a).vertexCount() == 1,
                "buffer source records into its consumer");
    }

    private static void attributeBeforeVertexIsRejected() {
        CaptureVertexConsumer c = new CaptureVertexConsumer();
        boolean threw = false;
        try {
            c.setUv(0f, 0f);
        } catch (IllegalStateException e) {
            threw = true;
        }
        check(threw, "attribute before addVertex is rejected");
    }

    private static void check(boolean ok, String what) {
        checks++;
        if (!ok) {
            failures++;
            System.out.println("FAIL: " + what);
        }
    }

    private static boolean approx(float a, float b) {
        return Math.abs(a - b) < 1e-5f;
    }
}
