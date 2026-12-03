package dev.cim.rig;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.inventory.ItemStack;
import org.joml.Matrix4f;

/**
 * The Paper side of the entity rigs (plan step 4): one invisible {@link Interaction} per layer-only mod
 * entity, sized to its bounding box (clicks land on it), with one {@link ItemDisplay} per model part.
 *
 * <p>The parts ride the base as passengers, so a move is one teleport of the base and the server carries the
 * parts with it. Passenger placement is tried on the base first, then on the previous part (a single-passenger
 * base gives a chain); a part that cannot be mounted is teleported with the base instead. A riding display sits
 * at the attachment point of its vehicle, so its offset from the base is measured once, two ticks after
 * mounting, and folded into its transform ({@link RigPose#compensate}). A part's transform is sent only when
 * it changed ({@link RigPose#same}).
 *
 * <p>Input: the layer's {@code entity} lines, once per Paper tick ({@link RigState}). A removed line drops the
 * rig; a rig whose base was removed by Paper (chunk unload) is rebuilt on the next line. Main thread only.
 */
public final class RigManager {

    /** Body yaw change (degrees) that re-poses the parts; smaller changes are not applied. */
    static final float YAW_EPS = 0.5f;
    private static final float POS_EPS = 1e-4f;
    private static final float MATRIX_EPS = 1e-5f;
    /** Ticks after mounting before the riding offset is measured (the server settles the riders first). */
    static final int CALIBRATE_AFTER = 2;
    private static final Logger LOG = Logger.getLogger("cim.rig");

    private static volatile Map<String, List<RigTable.Part>> table = Map.of();
    private static final Map<UUID, Rig> RIGS = new HashMap<>();

    private RigManager() {
    }

    /** One tracked entity: its base, its part displays (parallel to the table's parts) and what was last sent. */
    private static final class Rig {
        final Interaction base;
        final List<ItemDisplay> parts;
        final boolean[] mounted;
        final float[][] sent;
        final double[][] offset;
        final Set<String> names;
        double x;
        double y;
        double z;
        float bodyYaw;
        int ticksSinceMount;
        boolean calibrated;

        Rig(Interaction base, List<ItemDisplay> parts, boolean[] mounted, Set<String> names, RigState s) {
            this.base = base;
            this.parts = parts;
            this.mounted = mounted;
            this.names = names;
            this.sent = new float[parts.size()][];
            this.offset = new double[parts.size()][3];
            this.x = s.x();
            this.y = s.y();
            this.z = s.z();
            this.bodyYaw = s.bodyYaw();
        }
    }

    /** The rig table of the running pack (read at boot). An empty table turns the rigs off. */
    public static void setTable(Map<String, List<RigTable.Part>> rigTable) {
        table = rigTable == null ? Map.of() : rigTable;
    }

    /** Whether any entity type has a rig in the running pack. */
    public static boolean enabled() {
        return !table.isEmpty();
    }

    /** Applies one {@code entity} line of the layer's tick response in {@code world}. */
    public static void accept(String line, World world) {
        RigState s = RigState.parse(line);
        if (s == null || world == null) {
            return;
        }
        if (s.removed()) {
            remove(s.uuid());
            return;
        }
        List<RigTable.Part> parts = table.get(s.type());
        if (parts == null || parts.isEmpty()) {
            return;
        }
        Rig rig = RIGS.get(s.uuid());
        if (rig != null && (!rig.base.isValid() || !rig.base.getWorld().equals(world))) {
            remove(s.uuid());
            rig = null;
        }
        if (rig == null) {
            rig = spawn(s, parts, world);
            RIGS.put(s.uuid(), rig);
        }
        update(rig, s, parts);
    }

    /** Removes every rig (plugin disable or pack reload). */
    public static void clear() {
        for (UUID id : List.copyOf(RIGS.keySet())) {
            remove(id);
        }
    }

    /** Number of live rigs (diagnostics). */
    public static int size() {
        return RIGS.size();
    }

    private static Rig spawn(RigState s, List<RigTable.Part> parts, World world) {
        Location at = new Location(world, s.x(), s.y(), s.z());
        Interaction base = world.spawn(at, Interaction.class, i -> {
            i.setInteractionWidth(Math.max(s.width(), 0.1f));
            i.setInteractionHeight(Math.max(s.height(), 0.1f));
            i.setResponsive(true);
            i.setPersistent(false);
        });
        List<ItemDisplay> displays = new ArrayList<>(parts.size());
        for (RigTable.Part part : parts) {
            ItemDisplay display = world.spawn(at, ItemDisplay.class, d -> {
                d.setItemStack(stack(part.itemModel()));
                d.setBillboard(Display.Billboard.FIXED);
                d.setInterpolationDuration(1);
                d.setTeleportDuration(1);
                d.setPersistent(false);
            });
            displays.add(display);
        }
        boolean[] mounted = mount(base, displays);
        Set<String> names = new HashSet<>();
        for (RigTable.Part part : parts) {
            for (RigTable.Link link : part.chain()) {
                names.add(link.name());
            }
        }
        int riders = 0;
        for (boolean m : mounted) {
            riders += m ? 1 : 0;
        }
        LOG.fine("[cim-rig] spawned " + s.type() + " " + s.uuid() + " with " + displays.size() + " parts, "
                + riders + " mounted");
        return new Rig(base, displays, mounted, names, s);
    }

    /** Mounts each part on the base, or on the part mounted before it when the base takes no more passengers. */
    private static boolean[] mount(Interaction base, List<ItemDisplay> displays) {
        boolean[] mounted = new boolean[displays.size()];
        ItemDisplay previous = null;
        for (int i = 0; i < displays.size(); i++) {
            ItemDisplay display = displays.get(i);
            if (base.addPassenger(display) || (previous != null && previous.addPassenger(display))) {
                mounted[i] = true;
                previous = display;
            }
        }
        return mounted;
    }

    private static void update(Rig rig, RigState s, List<RigTable.Part> parts) {
        rig.ticksSinceMount++;
        boolean moved = Math.abs(rig.x - s.x()) > POS_EPS || Math.abs(rig.y - s.y()) > POS_EPS
                || Math.abs(rig.z - s.z()) > POS_EPS;
        if (Math.abs(rig.bodyYaw - s.bodyYaw()) > YAW_EPS) {
            rig.bodyYaw = s.bodyYaw();
        }
        if (moved) {
            Location at = new Location(rig.base.getWorld(), s.x(), s.y(), s.z());
            rig.base.teleport(at);
            for (int i = 0; i < rig.parts.size(); i++) {
                if (!rig.mounted[i]) {
                    rig.parts.get(i).teleport(at);
                }
            }
            rig.x = s.x();
            rig.y = s.y();
            rig.z = s.z();
        }
        if (!rig.calibrated && rig.ticksSinceMount >= CALIBRATE_AFTER) {
            calibrate(rig);
        }
        Map<String, float[]> animation = RigAnimation.overrides(rig.names, s.walkPos(), s.walkSpeed(),
                RigAnimation.wrapDegrees(s.headYaw() - s.bodyYaw()), s.pitch());
        for (int i = 0; i < rig.parts.size(); i++) {
            float[] pose = pose(parts.get(i), rig.bodyYaw, rig.offset[i], animation);
            if (!RigPose.same(pose, rig.sent[i], MATRIX_EPS)) {
                rig.parts.get(i).setTransformationMatrix(new Matrix4f().set(pose));
                rig.sent[i] = pose;
            }
        }
    }

    /** Measures each mounted part's offset from the base: the server's attachment point for riders. */
    private static void calibrate(Rig rig) {
        Location base = rig.base.getLocation();
        for (int i = 0; i < rig.parts.size(); i++) {
            if (!rig.mounted[i]) {
                continue;
            }
            Location at = rig.parts.get(i).getLocation();
            rig.offset[i][0] = at.getX() - base.getX();
            rig.offset[i][1] = at.getY() - base.getY();
            rig.offset[i][2] = at.getZ() - base.getZ();
        }
        rig.calibrated = true;
        LOG.fine("[cim-rig] calibrated riding offsets at " + base);
    }

    private static void remove(UUID id) {
        Rig rig = RIGS.remove(id);
        if (rig == null) {
            return;
        }
        if (rig.base.isValid()) {
            rig.base.remove();
        }
        for (ItemDisplay display : rig.parts) {
            if (display.isValid()) {
                display.remove();
            }
        }
    }

    /**
     * The part's display transformation: its chain with the animated rotations, shrunk by its scale, placed for the
     * body yaw, and moved by its riding offset (see {@link RigPose}).
     */
    private static float[] pose(RigTable.Part part, float bodyYaw, double[] offset, Map<String, float[]> animation) {
        float[] rest = RigPose.scaledLinear(RigPose.chainMatrix(part.chain(), animation), part.scale());
        float[] display = RigPose.displayMatrix(rest, bodyYaw, RigPose.MOB_FEET_OFFSET);
        return RigPose.compensate(display, offset);
    }

    /** The part's stack: paper with the part's item_model, as the display family builds its items. */
    private static ItemStack stack(String itemModel) {
        ItemStack stack = new ItemStack(Material.PAPER);
        NamespacedKey model = NamespacedKey.fromString(itemModel);
        if (model != null) {
            stack.editMeta(meta -> meta.setItemModel(model));
        }
        return stack;
    }
}
