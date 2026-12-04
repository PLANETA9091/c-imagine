package dev.cim.group;

/**
 * The wire format of moving block groups on the layer's tick channel (tab separated, one line per change).
 *
 * <p>A group is a rigid set of block states that moves and turns as one (a Sable sub-level, later a Create
 * contraption). Its pose maps local points to the layer's world:
 *
 * <pre>
 * world(p) = position + orientation * (scale * (p - pivot))
 * </pre>
 *
 * <p>{@code position} is the world position of the pivot. Cells and the pivot share one local frame (the layer
 * picks it; the Sable adapter uses the plot's centre block as origin). A cell is named by the integer minimum
 * corner of its block; the block occupies {@code [x, x+1] x [y, y+1] x [z, z+1]} in local space.
 *
 * <pre>
 * group       TAB id TAB kind TAB dim TAB px py pz TAB qx qy qz qw TAB pivx pivy pivz TAB sx sy sz TAB removed
 * groupblock  TAB id TAB x TAB y TAB z TAB state        (state = minecraft:air removes the cell)
 * </pre>
 *
 * <p>{@code dim} is the level's dimension path ({@code overworld}, {@code the_nether}, {@code the_end}). A
 * {@code group} line is sent before the block lines of the same tick. A line with {@code removed = 1} ends
 * the group and everything in it. The Paper side is {@code dev.cim.group.GroupLine} in paper-plugin.
 */
public final class GroupWire {

    /** The pose line's prefix (tab included, so {@code groupblock} does not match). */
    public static final String POSE_PREFIX = "group\t";
    /** The cell line's prefix. */
    public static final String CELL_PREFIX = "groupblock\t";
    /** The state that removes a cell. */
    public static final String AIR = "minecraft:air";

    /** Packed cell coordinates are 21 bits each, biased by 2^20. */
    private static final int BIAS = 1 << 20;
    private static final long MASK = (1L << 21) - 1;

    private GroupWire() {
    }

    /** A pose: the world position of the pivot, the orientation quaternion (x, y, z, w), pivot and scale. */
    public record Pose(String dim, double px, double py, double pz, double qx, double qy, double qz, double qw,
                       double pivX, double pivY, double pivZ, double sx, double sy, double sz) {

        /** True when every component differs by at most {@code eps}. */
        public boolean same(Pose o, double eps) {
            return Math.abs(px - o.px) <= eps && Math.abs(py - o.py) <= eps && Math.abs(pz - o.pz) <= eps
                    && Math.abs(qx - o.qx) <= eps && Math.abs(qy - o.qy) <= eps && Math.abs(qz - o.qz) <= eps
                    && Math.abs(qw - o.qw) <= eps && Math.abs(pivX - o.pivX) <= eps
                    && Math.abs(pivY - o.pivY) <= eps && Math.abs(pivZ - o.pivZ) <= eps
                    && Math.abs(sx - o.sx) <= eps && Math.abs(sy - o.sy) <= eps && Math.abs(sz - o.sz) <= eps
                    && dim.equals(o.dim);
        }
    }

    /** The {@code group} line for {@code pose} (removed = true ends the group; the pose is still written). */
    public static String poseLine(String id, String kind, Pose p, boolean removed) {
        return POSE_PREFIX + id + '\t' + kind + '\t' + p.dim() + '\t'
                + p.px() + '\t' + p.py() + '\t' + p.pz() + '\t'
                + p.qx() + '\t' + p.qy() + '\t' + p.qz() + '\t' + p.qw() + '\t'
                + p.pivX() + '\t' + p.pivY() + '\t' + p.pivZ() + '\t'
                + p.sx() + '\t' + p.sy() + '\t' + p.sz() + '\t'
                + (removed ? 1 : 0);
    }

    /** The {@code groupblock} line for the cell at local (x, y, z) in {@code state}. */
    public static String cellLine(String id, int x, int y, int z, String state) {
        return CELL_PREFIX + id + '\t' + x + '\t' + y + '\t' + z + '\t' + state;
    }

    /** Packs a cell's local minimum corner into a map key. */
    public static long cellKey(int x, int y, int z) {
        return (((long) (x + BIAS) & MASK) << 42) | (((long) (y + BIAS) & MASK) << 21) | ((long) (z + BIAS) & MASK);
    }

    /** The x of a key from {@link #cellKey}. */
    public static int cellX(long key) {
        return (int) ((key >>> 42) & MASK) - BIAS;
    }

    /** The y of a key from {@link #cellKey}. */
    public static int cellY(long key) {
        return (int) ((key >>> 21) & MASK) - BIAS;
    }

    /** The z of a key from {@link #cellKey}. */
    public static int cellZ(long key) {
        return (int) (key & MASK) - BIAS;
    }
}
