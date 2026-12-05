package dev.cim.spin;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.kyori.adventure.key.Key;
import io.papermc.paper.datacomponent.DataComponentTypes;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Paper side of the spin runtime: one translation-only ItemDisplay per kinetic block, showing the spin
 * model that matches its speed and axis. Reply lines come from the layer's tick ({@code kinetic} and
 * {@code kinetic-gone}, see KineticLines). A speed or axis change swaps the display's item model
 * ({@code item_model} component); the display is not respawned.
 *
 * Phase: the shader turns by client GameTime, not by the server's kinetic angle, so the on-screen phase
 * differs from the server's by a constant per client. Speed is exact for integer RPM; a fractional speed is
 * rounded to the nearest integer (SpinTint.quantize), an error of at most 0.5 RPM, which is recorded in
 * {@link #maxQuantizationError()}.
 */
public final class SpinManager {

    /** One parsed reply line. */
    public record Line(boolean gone, int x, int y, int z, String blockId, double speed, String axis) {
    }

    private static final Map<String, UUID> DISPLAYS = new HashMap<>();
    private static final Set<String> PARTS = new HashSet<>();
    private static double maxError;

    private SpinManager() {
    }

    /** Registers a part (namespace/path, for example create/shaft) whose spin items the pack serves. */
    public static void registerPart(String part) {
        PARTS.add(part);
    }

    /** The part for a block id: "create:shaft" is "create/shaft". */
    public static String partOf(String blockId) {
        int colon = blockId.indexOf(':');
        if (colon <= 0 || colon == blockId.length() - 1) {
            throw new IllegalArgumentException("block id needs a namespace: " + blockId);
        }
        return blockId.substring(0, colon) + "/" + blockId.substring(colon + 1);
    }

    /** Registers every part listed in a parts file written by the pack build (one namespace/path per line). */
    public static int loadParts(java.nio.file.Path file) throws java.io.IOException {
        if (!java.nio.file.Files.isRegularFile(file)) {
            return 0;
        }
        int n = 0;
        for (String line : java.nio.file.Files.readAllLines(file, java.nio.charset.StandardCharsets.UTF_8)) {
            if (!line.isBlank()) {
                registerPart(line.trim());
                n++;
            }
        }
        return n;
    }

    /** Parses a "kinetic" or "kinetic-gone" reply line, or returns null for any other line. */
    public static Line parse(String line) {
        String[] p = line.split("\t");
        try {
            if (p[0].equals("kinetic-gone") && p.length == 4) {
                return new Line(true, Integer.parseInt(p[1]), Integer.parseInt(p[2]), Integer.parseInt(p[3]), null, 0, null);
            }
            if (p[0].equals("kinetic") && p.length == 7) {
                return new Line(false, Integer.parseInt(p[1]), Integer.parseInt(p[2]), Integer.parseInt(p[3]),
                        p[4], Double.parseDouble(p[5]), p[6]);
            }
        } catch (NumberFormatException e) {
            return null;
        }
        return null;
    }

    /** The item id for a kinetic block at a speed and axis, or null when its part is not in the pack. */
    public static String itemIdFor(String blockId, String axis, double speed) {
        String part = partOf(blockId);
        if (!PARTS.contains(part)) {
            return null;
        }
        int axisIndex = switch (axis) {
            case "x" -> 0;
            case "y" -> 1;
            case "z" -> 2;
            default -> -1;
        };
        if (axisIndex < 0) {
            return null;
        }
        SpinTint.Quantized q = SpinTint.quantize(speed);
        return SpinPack.itemId(part, axisIndex, q.rpm());
    }

    /** Largest |speed - rpm| quantization error seen so far (RPM). */
    public static double maxQuantizationError() {
        return maxError;
    }

    /** Applies one reply line on the server thread. Returns true when the line was a kinetic line. */
    public static boolean accept(String line, World world) {
        Line l = parse(line);
        if (l == null || world == null) {
            return l != null;
        }
        String key = world.getName() + "|" + l.x() + "|" + l.y() + "|" + l.z();
        if (l.gone()) {
            UUID id = DISPLAYS.remove(key);
            Entity e = id == null ? null : world.getEntity(id);
            if (e != null) {
                e.remove();
            }
            return true;
        }
        String itemId = itemIdFor(l.blockId(), l.axis(), l.speed());
        if (itemId == null) {
            return true;
        }
        double err = Math.abs(l.speed() - SpinTint.quantize(l.speed()).rpm());
        maxError = Math.max(maxError, err);
        ItemStack stack = modelStack(itemId);
        UUID id = DISPLAYS.get(key);
        Entity existing = id == null ? null : world.getEntity(id);
        if (existing instanceof ItemDisplay display) {
            display.setItemStack(stack);
            return true;
        }
        Location at = new Location(world, l.x() + 0.5, l.y() + 0.5, l.z() + 0.5);
        ItemDisplay display = world.spawn(at, ItemDisplay.class, d -> {
            d.setItemStack(stack);
            // Translation-only: identity rotation and scale (the shader's rule; see the design doc).
            d.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(1, 1, 1),
                    new Quaternionf()));
        });
        DISPLAYS.put(key, display.getUniqueId());
        return true;
    }

    /** The stack that shows a spin item: a base item whose item_model is the spin model. */
    static ItemStack modelStack(String itemId) {
        ItemStack stack = new ItemStack(Material.PAPER);
        stack.setData(DataComponentTypes.ITEM_MODEL, Key.key(itemId));
        return stack;
    }
}
