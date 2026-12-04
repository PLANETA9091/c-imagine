package dev.cim.group;

import dev.cim.hud.GroupCarriers;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Marker;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The Paper side of moving block groups: draws the layer's groups ({@link GroupLine}) with display entities.
 *
 * <p>Each group has one {@link Marker} root at its pivot's world position. Each cell is one display, a passenger
 * of the root: a vanilla block state is a {@link BlockDisplay}; a mod block is an {@link ItemDisplay} of its
 * carrier ({@link GroupCarriers}); a multipart mod block is skipped and logged once. A pose move is one teleport
 * of the root. A turn (orientation, scale or pivot change) re-sends each display's transformation
 * ({@link GroupTransform}); nothing else is sent. Displays interpolate over {@link #INTERPOLATION} ticks.
 *
 * <p>Limits of this slice: no distance culling (every cell is a display for every viewer), a group is capped at
 * {@link #MAX_CELLS} cells, and entities of a group are not reclaimed after a restart or chunk reload.
 * Main thread only (the tick answer is applied there).
 */
public final class MovingGroupRenderer {

    private static final Logger LOG = Logger.getLogger("cim.group");
    /** Cells per group drawn; more cells are dropped (logged once). */
    static final int MAX_CELLS = Integer.getInteger("cim.group.maxCells", 2048);
    /** Ticks over which a display interpolates to its new transformation or position. */
    static final int INTERPOLATION = 2;
    /** Pose components closer than this are the same (no re-send). */
    private static final double EPS = 1e-9;

    private static final boolean RENDER = Boolean.parseBoolean(System.getProperty("cim.group.render", "true"));
    private static final Map<String, Group> GROUPS = new HashMap<>();
    private static final Set<String> LOGGED = new HashSet<>();

    private MovingGroupRenderer() {
    }

    /** One group: its world, root, last pose, cells from the layer and the displays drawn for them. */
    private static final class Group {
        final String id;
        final World world;
        GroupLine.Pose pose;
        Marker root;
        final Map<Long, GroupLine.Cell> cells = new HashMap<>();
        final Map<Long, Member> members = new HashMap<>();
        boolean membersDirty;

        Group(String id, World world) {
            this.id = id;
            this.world = world;
        }
    }

    /** One drawn cell: its display, the cell it draws and, for a mod block, the carrier's rotations. */
    private static final class Member {
        final Display display;
        final GroupLine.Cell cell;
        final boolean item;
        final double[] left;
        final double[] right;
        boolean unmounted;

        Member(Display display, GroupLine.Cell cell, boolean item, double[] left, double[] right) {
            this.display = display;
            this.cell = cell;
            this.item = item;
            this.left = left;
            this.right = right;
        }
    }

    /** Whether the renderer draws group lines ({@code -Dcim.group.render}, default true). */
    public static boolean enabled() {
        return RENDER;
    }

    /** Applies one {@code group} or {@code groupblock} line of the tick answer. Main thread only. */
    public static void accept(String line) {
        if (line.startsWith(GroupLine.POSE_PREFIX)) {
            pose(line);
        } else if (line.startsWith(GroupLine.CELL_PREFIX)) {
            cell(line);
        }
    }

    /** Removes every group and its displays (plugin disable). */
    public static void clear() {
        for (String id : new ArrayList<>(GROUPS.keySet())) {
            destroy(id);
        }
    }

    private static void pose(String line) {
        GroupLine.Pose p = GroupLine.pose(line);
        if (p == null) {
            logOnce("bad-group:" + line.length(), "malformed group line dropped");
            return;
        }
        if (p.removed()) {
            destroy(p.id());
            return;
        }
        World world = worldFor(p.dim());
        if (world == null) {
            logOnce("dim:" + p.dim(), "no Paper world for dimension " + p.dim() + "; group " + p.id() + " not drawn");
            return;
        }
        Group g = GROUPS.get(p.id());
        if (g != null && !g.world.equals(world)) {
            destroy(p.id());
            g = null;
        }
        if (g == null) {
            g = new Group(p.id(), world);
            GROUPS.put(p.id(), g);
        }
        if (g.root != null && !g.root.isValid()) {
            // unloaded with its chunk: the displays went with it
            g.root = null;
            g.members.clear();
            g.membersDirty = true;
        }
        if (g.root == null) {
            g.root = spawnRoot(world, p);
            if (g.root == null) {
                g.pose = p;
                return;
            }
            g.membersDirty = true;
        }
        boolean moved = g.pose == null || !samePosition(g.pose, p);
        boolean turned = g.pose == null || !sameTurn(g.pose, p);
        g.pose = p;
        if (moved) {
            g.root.teleport(location(world, p.px(), p.py(), p.pz()));
            for (Member m : g.members.values()) {
                if (m.unmounted && m.display.isValid()) {
                    m.display.teleport(g.root.getLocation());
                }
            }
        }
        if (turned) {
            for (Member m : g.members.values()) {
                apply(g, m);
            }
        }
        if (g.membersDirty) {
            syncMembers(g);
        }
    }

    private static void cell(String line) {
        GroupLine.Cell c = GroupLine.cell(line);
        if (c == null) {
            logOnce("bad-cell", "malformed groupblock line dropped");
            return;
        }
        Group g = GROUPS.get(c.id());
        if (g == null) {
            logOnce("cell-before-group:" + c.id(), "cell for unknown group " + c.id() + " dropped");
            return;
        }
        long k = GroupLine.key(c.x(), c.y(), c.z());
        Member old = g.members.get(k);
        if (GroupLine.AIR.equals(c.state())) {
            g.cells.remove(k);
            if (old != null) {
                g.members.remove(k);
                remove(old);
            }
            return;
        }
        if (!g.cells.containsKey(k) && g.cells.size() >= MAX_CELLS) {
            logOnce("cap:" + c.id(), "group " + c.id() + " has more than " + MAX_CELLS + " cells; extra cells dropped");
            return;
        }
        g.cells.put(k, c);
        if (old != null && !old.cell.state().equals(c.state())) {
            g.members.remove(k);
            remove(old);
            g.membersDirty = true;
        } else if (old == null) {
            g.membersDirty = true;
        }
        if (g.root != null && g.membersDirty) {
            syncMembers(g);
        }
    }

    /** Draws the cells that have no display yet, and removes the displays of cells that are gone. */
    private static void syncMembers(Group g) {
        g.membersDirty = false;
        Iterator<Map.Entry<Long, Member>> it = g.members.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Long, Member> e = it.next();
            if (!g.cells.containsKey(e.getKey())) {
                remove(e.getValue());
                it.remove();
            }
        }
        for (Map.Entry<Long, GroupLine.Cell> e : g.cells.entrySet()) {
            if (!g.members.containsKey(e.getKey())) {
                Member m = draw(g, e.getValue());
                if (m != null) {
                    g.members.put(e.getKey(), m);
                }
            }
        }
    }

    /** One display for {@code c}, mounted on the root and posed; null when the cell cannot be drawn. */
    private static Member draw(Group g, GroupLine.Cell c) {
        String state = c.state();
        Location at = g.root.getLocation();
        Member m;
        if (state.startsWith("minecraft:")) {
            BlockData data;
            try {
                data = Bukkit.createBlockData(state);
            } catch (IllegalArgumentException e) {
                logOnce("state:" + state, "bad block state " + state + " skipped");
                return null;
            }
            BlockDisplay d = g.world.spawn(at, BlockDisplay.class, disp -> {
                disp.setBlock(data);
                disp.setInterpolationDuration(INTERPOLATION);
                disp.setTeleportDuration(INTERPOLATION);
            });
            m = new Member(d, c, false, null, null);
        } else {
            double[] w = GroupTransform.toWorld(g.pose, c.x() + 0.5, c.y() + 0.5, c.z() + 0.5);
            GroupCarriers.Visual v = GroupCarriers.visual(g.world, state,
                    (int) Math.floor(w[0]), (int) Math.floor(w[1]), (int) Math.floor(w[2]));
            if (v == null) {
                logOnce("carrier:" + state, "no single-display carrier for " + state + "; skipped");
                return null;
            }
            ItemDisplay d = g.world.spawn(at, ItemDisplay.class, disp -> {
                disp.setItemStack(v.stack());
                disp.setInterpolationDuration(INTERPOLATION);
                disp.setTeleportDuration(INTERPOLATION);
            });
            m = new Member(d, c, true, v.left(), v.right());
        }
        if (!g.root.addPassenger(m.display)) {
            m.unmounted = true;
            logOnce("unmounted:" + g.id, "display for group " + g.id + " could not ride its root; it follows by teleport");
        }
        apply(g, m);
        return m;
    }

    /** Sends one display's transformation for the group's current pose. */
    private static void apply(Group g, Member m) {
        float[] a;
        if (m.item) {
            a = GroupTransform.itemDisplay(g.pose, m.cell.x(), m.cell.y(), m.cell.z(), m.left, m.right);
            if (a == null) {
                logOnce("scale:" + g.id, "group " + g.id + " has a non-uniform scale; mod blocks not drawn");
                return;
            }
        } else {
            a = GroupTransform.blockDisplay(g.pose, m.cell.x(), m.cell.y(), m.cell.z());
        }
        m.display.setTransformation(new Transformation(
                new Vector3f(a[0], a[1], a[2]),
                new Quaternionf(a[3], a[4], a[5], a[6]),
                new Vector3f(a[7], a[8], a[9]),
                new Quaternionf(a[10], a[11], a[12], a[13])));
    }

    private static void remove(Member m) {
        if (m.display.isValid()) {
            m.display.remove();
        }
    }

    private static void destroy(String id) {
        Group g = GROUPS.remove(id);
        if (g == null) {
            return;
        }
        for (Member m : g.members.values()) {
            remove(m);
        }
        if (g.root != null && g.root.isValid()) {
            g.root.remove();
        }
    }

    private static Marker spawnRoot(World world, GroupLine.Pose p) {
        int cx = (int) Math.floor(p.px()) >> 4;
        int cz = (int) Math.floor(p.pz()) >> 4;
        if (!world.isChunkLoaded(cx, cz)) {
            return null;
        }
        return world.spawn(location(world, p.px(), p.py(), p.pz()), Marker.class);
    }

    private static Location location(World world, double x, double y, double z) {
        return new Location(world, x, y, z);
    }

    private static boolean samePosition(GroupLine.Pose a, GroupLine.Pose b) {
        return Math.abs(a.px() - b.px()) <= EPS && Math.abs(a.py() - b.py()) <= EPS
                && Math.abs(a.pz() - b.pz()) <= EPS && a.dim().equals(b.dim());
    }

    private static boolean sameTurn(GroupLine.Pose a, GroupLine.Pose b) {
        return Math.abs(a.qx() - b.qx()) <= EPS && Math.abs(a.qy() - b.qy()) <= EPS
                && Math.abs(a.qz() - b.qz()) <= EPS && Math.abs(a.qw() - b.qw()) <= EPS
                && Math.abs(a.pivX() - b.pivX()) <= EPS && Math.abs(a.pivY() - b.pivY()) <= EPS
                && Math.abs(a.pivZ() - b.pivZ()) <= EPS
                && Math.abs(a.sx() - b.sx()) <= EPS && Math.abs(a.sy() - b.sy()) <= EPS
                && Math.abs(a.sz() - b.sz()) <= EPS;
    }

    /** The Paper world of a layer dimension path, or null. */
    private static World worldFor(String dim) {
        org.bukkit.World.Environment env = switch (dim) {
            case "overworld" -> org.bukkit.World.Environment.NORMAL;
            case "the_nether" -> org.bukkit.World.Environment.NETHER;
            case "the_end" -> org.bukkit.World.Environment.THE_END;
            default -> null;
        };
        if (env == null) {
            return null;
        }
        for (World w : Bukkit.getWorlds()) {
            if (w.getEnvironment() == env) {
                return w;
            }
        }
        return null;
    }

    private static void logOnce(String key, String message) {
        if (LOGGED.add(key)) {
            LOG.warning("[cim.group] " + message);
        }
    }
}
