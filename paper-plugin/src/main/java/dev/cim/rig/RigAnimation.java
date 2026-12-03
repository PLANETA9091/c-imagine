package dev.cim.rig;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * The generic walk and look animation of a rig, from the mirrored walk position and speed and the head angles
 * (plan slice 3, fix 3). The formulas are vanilla's {@code QuadrupedModel} and {@code HumanoidModel} setupAnim,
 * applied to parts named by vanilla's conventions:
 * <ul>
 * <li>{@code head}: yRot = netHeadYaw, xRot = headPitch (degrees to radians);</li>
 * <li>quadruped legs {@code leg0} (right hind) and {@code leg3} (left front) swing with cos(p * 0.6662) * 1.4 * speed,
 *     {@code leg1} (left hind) and {@code leg2} (right front) with the opposite phase;</li>
 * <li>humanoid legs {@code right_leg}/{@code rightLeg} and {@code left_leg}/{@code leftLeg}: the same pair, 1.4 * speed;</li>
 * <li>humanoid arms {@code right_arm}/{@code rightArm} and {@code left_arm}/{@code leftArm}: opposite phase,
 *     2 * speed * 0.5.</li>
 * </ul>
 * Wings, tails and bodies are not animated here (no vanilla walk formula for them); model-specific setupAnim
 * emulation is the next step, through {@code ModelPartAnimationScanner}. Pure.
 */
public final class RigAnimation {

    private static final float DEG = 0.017453292f;
    private static final float LIMB_FREQUENCY = 0.6662f;
    private static final float LEG_AMPLITUDE = 1.4f;
    private static final float ARM_AMPLITUDE = 2.0f * 0.5f;

    private RigAnimation() {
    }

    /**
     * The overrides for the parts of a rig: part name -> {x, y, z} rotation in radians, NaN where the rest pose
     * stays. Only names the rig has are returned.
     */
    public static Map<String, float[]> overrides(Set<String> names, float walkPos, float walkSpeed,
                                                 float netHeadYawDeg, float headPitchDeg) {
        Map<String, float[]> out = new HashMap<>();
        float front = (float) Math.cos(walkPos * LIMB_FREQUENCY);
        float back = (float) Math.cos(walkPos * LIMB_FREQUENCY + (float) Math.PI);
        for (String name : names) {
            switch (name) {
                case "head" -> out.put(name, new float[] {headPitchDeg * DEG, netHeadYawDeg * DEG, Float.NaN});
                case "leg0", "right_leg", "rightLeg" -> out.put(name, x(front * LEG_AMPLITUDE * walkSpeed));
                case "leg3" -> out.put(name, x(front * LEG_AMPLITUDE * walkSpeed));
                case "leg1", "leg2", "left_leg", "leftLeg" -> out.put(name, x(back * LEG_AMPLITUDE * walkSpeed));
                case "right_arm", "rightArm" -> out.put(name, x(back * ARM_AMPLITUDE * walkSpeed));
                case "left_arm", "leftArm" -> out.put(name, x(front * ARM_AMPLITUDE * walkSpeed));
                default -> {
                }
            }
        }
        return out;
    }

    /** Wraps an angle in degrees into (-180, 180]. */
    public static float wrapDegrees(float degrees) {
        float d = degrees % 360f;
        if (d > 180f) {
            d -= 360f;
        } else if (d <= -180f) {
            d += 360f;
        }
        return d;
    }

    private static float[] x(float value) {
        return new float[] {value, Float.NaN, Float.NaN};
    }
}
