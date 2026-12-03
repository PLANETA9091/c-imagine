package dev.cim.rig;

import java.util.UUID;

/**
 * One {@code entity} line of the layer's tick response: the state of a layer-only mod entity after the
 * tick (see {@code LiveProtocol.appendEntityLine} in live-mod). Pure: no Bukkit types.
 *
 * <p>Columns, tab-separated after the {@code entity} tag: uuid, registry key, x, y, z, yRot, xRot, headYRot,
 * bodyYRot, walk position, walk speed, health, bounding box width, height, removed (0/1), custom name.
 * Positions are layer world coordinates (the same blocks Paper holds); rotations are degrees.
 */
public record RigState(UUID uuid, String type, double x, double y, double z, float yaw, float pitch,
                       float headYaw, float bodyYaw, float walkPos, float walkSpeed, float health,
                       float width, float height, boolean removed, String name) {

    private static final int COLUMNS = 17;

    /** Parses one line; null when it is not an entity line or a column is malformed (the line is skipped). */
    public static RigState parse(String line) {
        if (line == null || !line.startsWith("entity\t")) {
            return null;
        }
        String[] p = line.split("\t", -1);
        if (p.length != COLUMNS) {
            return null;
        }
        try {
            return new RigState(UUID.fromString(p[1]), p[2],
                    Double.parseDouble(p[3]), Double.parseDouble(p[4]), Double.parseDouble(p[5]),
                    Float.parseFloat(p[6]), Float.parseFloat(p[7]), Float.parseFloat(p[8]), Float.parseFloat(p[9]),
                    Float.parseFloat(p[10]), Float.parseFloat(p[11]), Float.parseFloat(p[12]),
                    Float.parseFloat(p[13]), Float.parseFloat(p[14]),
                    "1".equals(p[15]), p[16]);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
