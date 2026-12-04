package dev.cim.rendercapture;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

/**
 * Checks the ModelPart capture against {@link CubeOracle}, which computes the expected quads from the declared
 * boxes alone. The model is synthetic: a body box at the origin and an arm box with a translation offset and a
 * grow. Needs the vanilla bootstrap (RenderType); run with {@code run.sh oracle-test}.
 *
 * <p>Negative checks: a 1 px change in the declared arm offset, and a change in its grow, must each produce a
 * non-empty diff. Without them a check that always passes would look the same.
 */
public final class CubeOracleTest {

    private static final int TW = 64;
    private static final int TH = 32;
    private static final CubeOracle.Box BODY = new CubeOracle.Box(-4, -8, -4, 8, 8, 8, 0f, 0, 0);
    private static final CubeOracle.Box ARM = new CubeOracle.Box(-1, 0, -1, 2, 6, 2, 0.25f, 40, 16);
    private static final float[] ARM_OFFSET = {3, 4, 0};

    private static int checks;
    private static int failures;

    public static void main(String[] args) {
        HeadlessBoot.boot();
        ModelPart root = bake(ARM_OFFSET, ARM.grow());
        List<String> actual = capture(root);
        List<String> expected = expected(BODY, ARM, ARM_OFFSET);

        check(actual.size() == 12, "capture emits 12 quads (2 boxes x 6 faces), got " + actual.size());
        List<String> diff = CubeOracle.diff(expected, actual);
        check(diff.isEmpty(), "capture matches oracle: " + head(diff));

        List<String> offByOne = CubeOracle.diff(expected(BODY, ARM, new float[] {4, 4, 0}), actual);
        check(!offByOne.isEmpty(), "negative: arm offset +1 px is detected");

        CubeOracle.Box grown = new CubeOracle.Box(-1, 0, -1, 2, 6, 2, 0.5f, 40, 16);
        List<String> growDiff = CubeOracle.diff(expected(BODY, grown, ARM_OFFSET), actual);
        check(!growDiff.isEmpty(), "negative: arm grow 0.25 -> 0.5 is detected");

        List<String> uvDiff = CubeOracle.diff(expected(BODY, new CubeOracle.Box(-1, 0, -1, 2, 6, 2, 0.25f, 41, 16), ARM_OFFSET), actual);
        check(!uvDiff.isEmpty(), "negative: arm texU 40 -> 41 is detected");

        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) {
            System.exit(1);
        }
    }

    static List<String> expected(CubeOracle.Box body, CubeOracle.Box arm, float[] armOffset) {
        List<String> keys = new ArrayList<>(CubeOracle.quadKeys(body, 0, 0, 0, TW, TH));
        keys.addAll(CubeOracle.quadKeys(arm, armOffset[0], armOffset[1], armOffset[2], TW, TH));
        return keys;
    }

    /** Bakes the synthetic model with the given arm offset (pixels) and grow. */
    static ModelPart bake(float[] armOffset, float grow) {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        root.addOrReplaceChild("body", CubeListBuilder.create().texOffs(0, 0)
                .addBox(-4, -8, -4, 8, 8, 8, CubeDeformation.NONE), PartPose.ZERO);
        root.addOrReplaceChild("arm", CubeListBuilder.create().texOffs(40, 16)
                .addBox(-1, 0, -1, 2, 6, 2, new CubeDeformation(grow)),
                PartPose.offset(armOffset[0], armOffset[1], armOffset[2]));
        LayerDefinition def = LayerDefinition.create(mesh, TW, TH);
        return def.bakeRoot();
    }

    static List<String> capture(ModelPart root) {
        RenderType rt = RenderType.entityCutoutNoCull(ResourceLocation.parse("headless:oracle.png"));
        CaptureBufferSource buffers = new CaptureBufferSource();
        root.render(new PoseStack(), buffers.getBuffer(rt), CapturePoc.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        return CubeOracle.capturedKeys(buffers.buffers().get(rt));
    }

    static String head(List<String> diff) {
        return diff.isEmpty() ? "" : diff.get(0) + (diff.size() > 1 ? " (+" + (diff.size() - 1) + " more)" : "");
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
