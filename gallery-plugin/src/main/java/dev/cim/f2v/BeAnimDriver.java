package dev.cim.f2v;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.joml.Vector3f;

import java.util.Map;
import java.util.logging.Logger;

/**
 * 15-e91 THE BE-ANIM DRIVER — one per BE-ANIM gallery cell. The jar's own
 * law (the dig's receipt, scripts/f2v/dig/adopt-surface-dig-e91.json):
 * {@code period = 78 - (power-1)*3} ticks, {@code height = 0.0625*cos(2PI*
 * ((t-t0)/period mod 1)) - 0.0625} BLOCK units, the boards close
 * {@code dh_m = 16*dh} model units each, the leather breathes
 * {@code s = 1 + 3.2*dh}.
 *
 * <p>THE DISPLAY-SPACE LAW (the dig's sigma-free contract): the boards
 * animate the entity TRANSLATION along the fitted axis, board_low
 * {@code delta(t) = (dh_m_class - dh_m(t))/16} blocks, board_high the
 * negation — the ABSOLUTE law minus the baked pose, zero at arm time; the
 * leather rides the entity SCALE {@code s(t)/s_class} on the axis about the
 * entity origin with the centre compensation
 * {@code T' = T_rest + R_left*((1 - s(t)/s_class) * 0.5)} on the axis (the
 * leather's centre is the capture centre (8,8,8) — the model centre sits
 * 0.5 blocks from the entity origin at GALLERY_SCALE 1.0). The R_left
 * counter-yaw (rotateY(PI)) flips x/z between the model frame and the world
 * frame — both deltas ride the same flip.
 *
 * <p>One setTransformation per server tick with interpolationDuration 1: the
 * client lerps the affine components at 20 Hz; the truth's BER renders per
 * frame via partialTicks — the sampling-rate difference is an
 * instrument-owned difference, named; the MOTION LAW (period, amplitude, the
 * parts' relative motion) is the parity contract. The clock arms at spawn
 * (the truth's t0 is per-BE and unknowable — the phase difference rides as
 * the same instrument-owned difference). Power 0 = the honest rest (the
 * jar's own law: the BE relaxes; the driver never starts).
 */
final class BeAnimDriver {

    /** The sampled dh receipt (the falsifier's own evidence). */
    record Sample(long ticks, float minDh, float maxDh) {
    }

    private final Map<String, org.bukkit.entity.ItemDisplay> displays;
    private final Transformation rest;
    private final BeAnimParts.DisplaySet set;
    private final String axis;
    private final long period;
    private final double sClass;
    private final double dhClass;
    private final String cellKey;
    private final Plugin plugin;
    private final Logger log;
    private final String lawLine;

    private BukkitTask task;
    private long tick;
    private float minDh = Float.MAX_VALUE;
    private float maxDh = -Float.MAX_VALUE;

    BeAnimDriver(Plugin plugin, Logger log, String cellKey,
                 Map<String, org.bukkit.entity.ItemDisplay> displays,
                 Transformation rest, BeAnimParts.DisplaySet set,
                 String axis, long period, double sClass) {
        this.plugin = plugin;
        this.log = log;
        this.cellKey = cellKey;
        this.displays = displays;
        this.rest = rest;
        this.set = set;
        this.axis = axis;
        this.period = period;
        this.sClass = sClass;
        this.dhClass = 5.0 * (sClass - 1.0);
        this.lawLine = "height=0.0625*cos(2PI*((t-t0)/" + period + " mod 1))-0.0625"
                + ", period=" + period + " (78-(power-1)*3), leather scale 1+3.2*dh"
                + ", boards close dh_m=16*dh in [-2,0] each, the drop 0.8125 blocks"
                + " = 13 model units";
    }

    /** Arms the per-tick task (t0 = the first tick). */
    void start() {
        if (task != null) {
            return;
        }
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tickOnce, 1L, 1L);
    }

    /** Cancels the task and receipts the sampled dh range. */
    Sample stop() {
        if (task != null) {
            task.cancel();
            task = null;
            log.info("f2v gallery: beanim driver stopped cell=" + cellKey
                    + " after " + tick + " tick(s), sampled dh=[" + minDh + ", " + maxDh
                    + "] (the law's own amplitude [-0.125, 0])");
        }
        return new Sample(tick, minDh, maxDh);
    }

    long ticks() {
        return tick;
    }

    String lawLine() {
        return lawLine;
    }

    private void tickOnce() {
        tick++;
        float dh = BeAnimParts.height(tick, period);
        minDh = Math.min(minDh, dh);
        maxDh = Math.max(maxDh, dh);
        float dhm = BeAnimParts.dhModel(dh);
        float s = BeAnimParts.leatherScale(dh);
        applyBoards(dhm);
        applyLeather(s);
        if (tick % 200 == 0) {
            log.info("f2v gallery: beanim driver sample cell=" + cellKey + " t=" + tick
                    + " dh=" + dh + " s=" + s + " (running; the law's own amplitude"
                    + " [-0.125, 0])");
        }
    }

    /** The boards: the entity translation along the fitted axis, R_left-flipped. */
    private void applyBoards(float dhm) {
        // board_low delta on the axis, model units -> blocks: (dh_m_class - dh_m)/16
        float dLow = (float) ((dhClass - dhm) / 16.0);
        Vector3f worldLow = worldDelta(axis, dLow);
        setTranslation("board_low", rest.getTranslation().add(worldLow, new Vector3f()));
        setTranslation("board_high", rest.getTranslation().sub(worldLow, new Vector3f()));
    }

    /** The leather: the entity scale s/s_class on the axis + the centre compensation. */
    private void applyLeather(float s) {
        float sRel = (float) (s / sClass);
        Vector3f scale = new Vector3f(
                "x".equals(axis) ? sRel : 1f,
                "y".equals(axis) ? sRel : 1f,
                "z".equals(axis) ? sRel : 1f);
        setScale("leather", scale);
        // T' = T_rest + R_left*((1 - s')*0.5) on the axis: the model centre sits
        // 0.5 blocks from the entity origin; R_left (rotateY(PI)) flips x/z
        float comp = (float) ((1.0 - sRel) * BeAnimParts.LEATHER_CENTRE_BLOCKS);
        Vector3f worldComp = worldDelta(axis, comp);
        setTranslation("leather", rest.getTranslation().add(worldComp, new Vector3f()));
    }

    /** The model->world delta under the R_left counter-yaw (x/z flip). */
    private static Vector3f worldDelta(String axis, float d) {
        return switch (axis) {
            case "x" -> new Vector3f(-d, 0f, 0f);
            case "y" -> new Vector3f(0f, d, 0f);
            default -> new Vector3f(0f, 0f, -d);
        };
    }

    private void setTranslation(String name, Vector3f translation) {
        org.bukkit.entity.ItemDisplay d = displays.get(name);
        if (d == null || !d.isValid()) {
            return;
        }
        Transformation cur = d.getTransformation();
        d.setTransformation(new Transformation(translation, cur.getLeftRotation(),
                cur.getScale(), cur.getRightRotation()));
        d.setInterpolationDuration(1);
    }

    private void setScale(String name, Vector3f scale) {
        org.bukkit.entity.ItemDisplay d = displays.get(name);
        if (d == null || !d.isValid()) {
            return;
        }
        Transformation cur = d.getTransformation();
        d.setTransformation(new Transformation(cur.getTranslation(), cur.getLeftRotation(),
                scale, cur.getRightRotation()));
        d.setInterpolationDuration(1);
    }
}
