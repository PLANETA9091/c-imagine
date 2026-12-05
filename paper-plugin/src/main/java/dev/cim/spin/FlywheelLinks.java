package dev.cim.spin;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Reads the capture's Flywheel link file (flywheel_links.json, one per mod) and gives, for a block entity, the rotating
 * instances it draws (spin runtime, round 5). Data-driven: keys are the block ids and the instance fields as the
 * capture writes them; nothing here names a mod.
 *
 * Conventions taken from the file and from Create:
 * <ul>
 *   <li>rotationalSpeed is 6 * RPM (Create's RotatingInstance; degrees per second = 6 * RPM). The capture ran at
 *       speed 0, so the file's speed is 0; the live speed is the layer's.</li>
 *   <li>The axis is the largest-magnitude component of rotationAxisX/Y/Z; its sign gives the direction.</li>
 *   <li>The pivot is the block centre (Create rotates kinetic parts about it). The instance x/y/z are not used as
 *       the pivot: in the capture they are the same (7, -60, 7) for every block entity, so they do not locate the pivot.
 *       This is unverified and is listed in the report.</li>
 * </ul>
 */
public final class FlywheelLinks {

    /** One rotating instance of a block entity. */
    public record Rotating(String partialModel, int axis, double rpm, double offsetDeg) {
    }

    private FlywheelLinks() {
    }

    /** Instancers skipped because they have no partial model id, in the last read. */
    public static int unnamed;

    /** The rotating instances of each block id in a link file. */
    public static java.util.Map<String, List<Rotating>> read(Path file) throws IOException {
        JsonObject root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
        java.util.Map<String, List<Rotating>> out = new java.util.HashMap<>();
        unnamed = 0;
        for (java.util.Map.Entry<String, JsonElement> e : root.entrySet()) {
            List<Rotating> list = new ArrayList<>();
            JsonObject be = e.getValue().getAsJsonObject();
            if (be.has("instancers")) {
                for (JsonElement inst : be.getAsJsonArray("instancers")) {
                    JsonObject i = inst.getAsJsonObject();
                    JsonObject mo = i.has("model") ? i.getAsJsonObject("model") : null;
                    if (mo == null || !mo.has("partial_model")) {
                        // Unnamed instancer (the capture names 105 of 115): no model id, so nothing to draw from it.
                        unnamed++;
                        continue;
                    }
                    String model = mo.get("partial_model").getAsString();
                    JsonArray rows = i.getAsJsonArray("instances");
                    for (JsonElement r : rows) {
                        JsonObject row = r.getAsJsonObject();
                        if (!row.has("rotationalSpeed")) {
                            continue;
                        }
                        double speed = Double.parseDouble(row.get("rotationalSpeed").getAsString());
                        // The capture ran at speed 0, so rotationalSpeed is 0 here; axis and offset are still the data.
                        // The live speed comes from the layer (kinetic lines), not from this file.
                        int axis = axisOf(row);
                        if (axis < 0) {
                            continue;
                        }
                        double offset = Double.parseDouble(row.get("rotationOffset").getAsString());
                        list.add(new Rotating(model, axis, speed / 6.0, offset));
                    }
                }
            }
            if (!list.isEmpty()) {
                out.put(e.getKey(), list);
            }
        }
        return out;
    }

    /** Index of the dominant axis (0 X, 1 Y, 2 Z) with its sign folded into the RPM by the caller; -1 if none. */
    static int axisOf(JsonObject row) {
        double x = Math.abs(Double.parseDouble(row.get("rotationAxisX").getAsString()));
        double y = Math.abs(Double.parseDouble(row.get("rotationAxisY").getAsString()));
        double z = Math.abs(Double.parseDouble(row.get("rotationAxisZ").getAsString()));
        if (x == 0 && y == 0 && z == 0) {
            return -1;
        }
        if (x >= y && x >= z) {
            return 0;
        }
        return y >= z ? 1 : 2;
    }
}
