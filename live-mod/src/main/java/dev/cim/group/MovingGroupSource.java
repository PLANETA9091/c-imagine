package dev.cim.group;

import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.server.MinecraftServer;

/**
 * A mod's source of moving block groups. Mod-specific code lives only here: the engine ({@link MovingGroups})
 * turns what a source reports into wire lines, and nothing in it knows a mod.
 */
public interface MovingGroupSource {

    /** The kind tag written on the pose line (for logs and filtering). */
    String kind();

    /**
     * Reports every live group of this tick to {@code sink}. A group is reported once per tick, while it exists.
     * A group that stops being reported is ended on the wire.
     */
    void groups(MinecraftServer server, Consumer<Group> sink);

    /**
     * One live group: a stable id, its pose after this tick, and its cells. {@code cells} is called only on scan
     * ticks and must return cell keys from {@link GroupWire#cellKey} with state strings (air cells omitted).
     */
    record Group(String id, GroupWire.Pose pose, Supplier<Map<Long, String>> cells) {
    }
}
