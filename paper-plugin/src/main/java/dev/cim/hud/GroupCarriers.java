package dev.cim.hud;

import dev.cim.f2v.BlockLooks;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.inventory.ItemStack;
import org.joml.Quaternionf;

/**
 * The carrier of a mod block for a moving group: the same item display and rotations {@link DisplayCarriers}
 * gives a placed mod block, handed out for displays that move with a group. Public so that
 * {@code dev.cim.group} can use it; the carrier rules stay in {@link DisplayCarriers}.
 */
public final class GroupCarriers {

    /**
     * A carrier visual: the display item, the carrier's left rotation and its right (look) rotation, each as
     * {@code x y z w}. The carrier's model is centred on the block, as {@code DisplayCarriers} draws it.
     */
    public record Visual(ItemStack stack, double[] left, double[] right) {
    }

    private GroupCarriers() {
    }

    /**
     * The visual of the mod block in {@code state} (a {@code BlockStateParser} string) at world block (x, y, z),
     * or null when the block has no single-display carrier (a multipart block; it is skipped for now).
     */
    public static Visual visual(World world, String state, int x, int y, int z) {
        int bracket = state.indexOf('[');
        String moddedId = bracket < 0 ? state : state.substring(0, bracket);
        if (DisplayCarriers.isMultipart(moddedId)) {
            return null;
        }
        Block at = world.getBlockAt(x, y, z);
        BlockLooks.Look look = DisplayCarriers.lookAt(at, moddedId, state);
        ItemStack stack = DisplayCarriers.stack(moddedId, look == null ? null : look.itemModel());
        Quaternionf right = look == null ? new Quaternionf() : BlockLooks.rotation(look.rotX(), look.rotY());
        Quaternionf left = new Quaternionf().rotateY((float) Math.PI);
        return new Visual(stack, xyzw(left), xyzw(right));
    }

    private static double[] xyzw(Quaternionf q) {
        return new double[]{q.x, q.y, q.z, q.w};
    }
}
