package dev.cim.group;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.neoforged.fml.ModList;
import org.joml.Quaterniondc;
import org.joml.Vector3dc;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The Sable adapter: reads the layer's Sable sub-levels (Create Aeronautics ships) as moving block groups.
 *
 * <p>Sable is not a compile-time dependency: its classes are reached by reflection, and this class is only
 * registered when the {@code sable} mod is loaded ({@link #available()}). Read-only; it changes no Sable state.
 *
 * <ul>
 *   <li>Sub-levels: {@code SubLevelContainer.getContainer(ServerLevel).getAllSubLevels()} per level, skipping
 *       removed ones.</li>
 *   <li>Pose: {@code SubLevel.logicalPose()} (a {@code Pose3dc}): position (the world position of the rotation
 *       point), orientation, rotation point, scale. The pivot sent is the rotation point minus the plot centre.</li>
 *   <li>Cells: the blocks of the sub-level's loaded plot chunks ({@code LevelPlot.getLoadedChunks()},
 *       {@code PlotChunkHolder.getChunk()}), as local minimum corners relative to the plot centre block
 *       ({@code LevelPlot.getCenterBlock()}). Air is skipped. At most {@link #MAX_CELLS} cells per group.</li>
 * </ul>
 */
final class SableGroups implements MovingGroupSource {

    private static final Logger LOG = LoggerFactory.getLogger("cimlive");
    /** Cells per sub-level sent to Paper; beyond this the group is truncated (logged once). */
    static final int MAX_CELLS = Integer.getInteger("cim.group.maxCells", 2048);
    private static final String KIND = "sable";

    private final Method getContainer;
    private final Method getAllSubLevels;
    private final Method isRemoved;
    private final Method getUniqueId;
    private final Method logicalPose;
    private final Method getPlot;
    private final Method getCenterBlock;
    private final Method getLoadedChunks;
    private final Method getChunk;
    private final Method position;
    private final Method orientation;
    private final Method rotationPoint;
    private final Method scale;
    private final Set<String> capped = new HashSet<>();

    /** Gate: {@code -Dcim.sable.mirror} (default true) and the sable mod loaded. */
    static boolean available() {
        if (!Boolean.parseBoolean(System.getProperty("cim.sable.mirror", "true"))) {
            return false;
        }
        try {
            return ModList.get().isLoaded("sable");
        } catch (RuntimeException e) {
            return false;
        }
    }

    SableGroups() throws ReflectiveOperationException {
        Class<?> container = Class.forName("dev.ryanhcode.sable.api.sublevel.SubLevelContainer");
        Class<?> sub = Class.forName("dev.ryanhcode.sable.sublevel.SubLevel");
        Class<?> pose = Class.forName("dev.ryanhcode.sable.companion.math.Pose3dc");
        Class<?> plot = Class.forName("dev.ryanhcode.sable.sublevel.plot.LevelPlot");
        Class<?> holder = Class.forName("dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder");
        this.getContainer = container.getMethod("getContainer", ServerLevel.class);
        this.getAllSubLevels = container.getMethod("getAllSubLevels");
        this.isRemoved = sub.getMethod("isRemoved");
        this.getUniqueId = sub.getMethod("getUniqueId");
        this.logicalPose = sub.getMethod("logicalPose");
        this.getPlot = sub.getMethod("getPlot");
        this.getCenterBlock = plot.getMethod("getCenterBlock");
        this.getLoadedChunks = plot.getMethod("getLoadedChunks");
        this.getChunk = holder.getMethod("getChunk");
        this.position = pose.getMethod("position");
        this.orientation = pose.getMethod("orientation");
        this.rotationPoint = pose.getMethod("rotationPoint");
        this.scale = pose.getMethod("scale");
    }

    @Override
    public String kind() {
        return KIND;
    }

    @Override
    public void groups(MinecraftServer server, Consumer<Group> sink) {
        for (ServerLevel level : server.getAllLevels()) {
            Object container = call(getContainer, null, level);
            if (container == null) {
                continue;
            }
            List<?> subs = (List<?>) call(getAllSubLevels, container);
            for (Object sub : subs) {
                if ((Boolean) call(isRemoved, sub)) {
                    continue;
                }
                Group group = describe(level, sub);
                if (group != null) {
                    sink.accept(group);
                }
            }
        }
    }

    /** The group of one live sub-level, or null when it has no plot yet. */
    private Group describe(ServerLevel level, Object sub) {
        Object plot = call(getPlot, sub);
        if (plot == null) {
            return null;
        }
        String id = call(getUniqueId, sub).toString();
        BlockPos center = (BlockPos) call(getCenterBlock, plot);
        Object pose = call(logicalPose, sub);
        Vector3dc pos = (Vector3dc) call(position, pose);
        Quaterniondc q = (Quaterniondc) call(orientation, pose);
        Vector3dc rp = (Vector3dc) call(rotationPoint, pose);
        Vector3dc s = (Vector3dc) call(scale, pose);
        String dim = level.dimension().location().getPath();
        GroupWire.Pose p = new GroupWire.Pose(dim,
                pos.x(), pos.y(), pos.z(),
                q.x(), q.y(), q.z(), q.w(),
                rp.x() - center.getX(), rp.y() - center.getY(), rp.z() - center.getZ(),
                s.x(), s.y(), s.z());
        return new Group(id, p, () -> cells(plot, center, id));
    }

    /** The sub-level's blocks in its loaded plot chunks, as local minimum corners relative to the plot centre. */
    private Map<Long, String> cells(Object plot, BlockPos center, String id) {
        Map<Long, String> out = new HashMap<>();
        Collection<?> holders = (Collection<?>) call(getLoadedChunks, plot);
        int n = 0;
        scan:
        for (Object holder : holders) {
            LevelChunk chunk = (LevelChunk) call(getChunk, holder);
            if (chunk == null) {
                continue;
            }
            ChunkPos cp = chunk.getPos();
            int minY = chunk.getMinBuildHeight();
            LevelChunkSection[] sections = chunk.getSections();
            for (int i = 0; i < sections.length; i++) {
                LevelChunkSection section = sections[i];
                if (section.hasOnlyAir()) {
                    continue;
                }
                int baseY = minY + (i << 4);
                for (int y = 0; y < 16; y++) {
                    for (int z = 0; z < 16; z++) {
                        for (int x = 0; x < 16; x++) {
                            BlockState state = section.getBlockState(x, y, z);
                            if (state.isAir()) {
                                continue;
                            }
                            if (n >= MAX_CELLS) {
                                if (capped.add(id)) {
                                    LOG.warn("[cimlive] sable sub-level {} has more than {} blocks; truncated",
                                            id, MAX_CELLS);
                                }
                                break scan;
                            }
                            int lx = cp.getMinBlockX() + x - center.getX();
                            int ly = baseY + y - center.getY();
                            int lz = cp.getMinBlockZ() + z - center.getZ();
                            out.put(GroupWire.cellKey(lx, ly, lz), BlockStateParser.serialize(state));
                            n++;
                        }
                    }
                }
            }
        }
        return out;
    }

    /** Invokes a reflected Sable method; failures surface as IllegalStateException (the engine logs them). */
    private static Object call(Method m, Object target, Object... args) {
        try {
            return m.invoke(target, args);
        } catch (IllegalAccessException | InvocationTargetException e) {
            throw new IllegalStateException("sable " + m.getName() + " failed", e);
        }
    }
}
