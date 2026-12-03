package dev.cim.rig;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
 * entity, sized to its bounding box (clicks land on it), with one {@link ItemDisplay} per model part. The
 * displays show the part's item_model at its rest pose, turned by the body yaw ({@link RigPose}).
 *
 * <p>Input: the layer's {@code entity} lines, once per Paper tick ({@link RigState}). A line moves the rig,
 * a removed line drops it, and a rig whose base was removed by Paper (chunk unload) is rebuilt on the next
 * line. Main thread only. The mirror is one line per entity per tick; a rig is only touched when its
 * position or body yaw moved, so a standing entity costs no packets.
 */
public final class RigManager {

    /** Body yaw change (degrees) that re-poses the parts; smaller changes are not sent. */
    static final float YAW_EPS = 0.5f;
    private static final float POS_EPS = 1e-4f;
    private static final Logger LOG = Logger.getLogger("cim.rig");

    private static volatile Map<String, List<RigTable.Part>> table = Map.of();
    private static final Map<UUID, Rig> RIGS = new HashMap<>();

    private RigManager() {
    }

    /** One tracked entity: its base, its part displays (parallel to the table's parts) and the last pose. */
    private static final class Rig {
        final Interaction base;
        final List<ItemDisplay> parts;
        double x, y, z;
        float bodyYaw;

        Rig(Interaction base, List<ItemDisplay> parts, RigState s) {
            this.base = base;
            this.parts = parts;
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
            Matrix4f pose = pose(part, s.bodyYaw());
            ItemDisplay display = world.spawn(at, ItemDisplay.class, d -> {
                d.setItemStack(stack(part.itemModel()));
                d.setBillboard(Display.Billboard.FIXED);
                d.setInterpolationDuration(1);
                d.setTeleportDuration(1);
                d.setPersistent(false);
                d.setTransformationMatrix(pose);
            });
            displays.add(display);
        }
        LOG.fine("[cim-rig] spawned " + s.type() + " " + s.uuid() + " with " + displays.size() + " parts");
        return new Rig(base, displays, s);
    }

    private static void update(Rig rig, RigState s, List<RigTable.Part> parts) {
        boolean moved = Math.abs(rig.x - s.x()) > POS_EPS || Math.abs(rig.y - s.y()) > POS_EPS
                || Math.abs(rig.z - s.z()) > POS_EPS;
        boolean turned = Math.abs(rig.bodyYaw - s.bodyYaw()) > YAW_EPS;
        if (moved) {
            Location at = new Location(rig.base.getWorld(), s.x(), s.y(), s.z());
            rig.base.teleport(at);
            for (ItemDisplay display : rig.parts) {
                display.teleport(at);
            }
            rig.x = s.x();
            rig.y = s.y();
            rig.z = s.z();
        }
        if (turned) {
            for (int i = 0; i < rig.parts.size(); i++) {
                rig.parts.get(i).setTransformationMatrix(pose(parts.get(i), s.bodyYaw()));
            }
            rig.bodyYaw = s.bodyYaw();
        }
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

    /** The part's display transformation for a body yaw (see {@link RigPose#displayMatrix}). */
    private static Matrix4f pose(RigTable.Part part, float bodyYaw) {
        return new Matrix4f().set(RigPose.displayMatrix(part.rest(), bodyYaw, RigPose.MOB_FEET_OFFSET));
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
