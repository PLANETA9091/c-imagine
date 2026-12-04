package dev.cim.group;

/**
 * Parses the layer's moving-group lines (the formats are documented in the layer's {@code dev.cim.group.GroupWire}
 * and in its package-info). Pure: no Bukkit types, so {@link GroupSelftest} runs it without a server.
 */
public final class GroupLine {

    /** The pose line's prefix (tab included, so the cell prefix does not match). */
    public static final String POSE_PREFIX = "group\t";
    /** The cell line's prefix. */
    public static final String CELL_PREFIX = "groupblock\t";
    /** The state that removes a cell. */
    public static final String AIR = "minecraft:air";

    private static final int POSE_FIELDS = 18;
    private static final int CELL_FIELDS = 6;
    private static final int BIAS = 1 << 20;
    private static final long MASK = (1L << 21) - 1;

    private GroupLine() {
    }

    /**
     * A group's pose: the world position of its pivot, the orientation quaternion (x, y, z, w), the pivot and the
     * scale, all in the layer's world frame; {@code world(p) = position + Q * (S * (p - pivot))}.
     */
    public record Pose(String id, String kind, String dim,
                       double px, double py, double pz,
                       double qx, double qy, double qz, double qw,
                       double pivX, double pivY, double pivZ,
                       double sx, double sy, double sz,
                       boolean removed) {
    }

    /** A cell: the integer local minimum corner of a block and its state string. */
    public record Cell(String id, int x, int y, int z, String state) {
    }

    /** Parses a {@code group} line, or returns null when it is malformed. */
    public static Pose pose(String line) {
        String[] f = line.split("\t", -1);
        if (f.length != POSE_FIELDS || !"group".equals(f[0])) {
            return null;
        }
        try {
            double[] d = new double[13];
            for (int i = 0; i < d.length; i++) {
                d[i] = Double.parseDouble(f[4 + i]); // px py pz qx qy qz qw pivx pivy pivz sx sy sz
            }
            return new Pose(f[1], f[2], f[3],
                    d[0], d[1], d[2],
                    d[3], d[4], d[5], d[6],
                    d[7], d[8], d[9],
                    d[10], d[11], d[12],
                    "1".equals(f[17]));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Parses a {@code groupblock} line, or returns null when it is malformed. */
    public static Cell cell(String line) {
        String[] f = line.split("\t", CELL_FIELDS);
        if (f.length != CELL_FIELDS || !"groupblock".equals(f[0])) {
            return null;
        }
        try {
            return new Cell(f[1], Integer.parseInt(f[2]), Integer.parseInt(f[3]), Integer.parseInt(f[4]), f[5]);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** The packed map key of a local cell (the same packing as the layer's {@code GroupWire.cellKey}). */
    public static long key(int x, int y, int z) {
        return (((long) (x + BIAS) & MASK) << 42) | (((long) (y + BIAS) & MASK) << 21) | ((long) (z + BIAS) & MASK);
    }
}
