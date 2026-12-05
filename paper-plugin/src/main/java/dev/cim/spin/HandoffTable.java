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
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads the Flywheel handoff table (flywheel_handoff.json, written by the capture's FlywheelHandoff generator): per block
 * entity, its rotating instances with a model JSON (spin runtime, round 5). Data-driven; nothing names a mod.
 *
 * Only instancers with status "model" are returned: the mod's model JSON exists and is reused as-is. Each instance gives
 * the pivot in block units relative to the block corner (the capture's block_pos is subtracted), the unit axis, whether it
 * is speed-driven (its speed is supplied at runtime, not by the file), and the offset in degrees.
 */
public final class HandoffTable {

    /** One rotating instance of a block entity. */
    public record Instance(String model, double[] pivot, double[] axis, boolean speedDriven, double offsetDeg) {
    }

    /** Models whose instancers the table lists as unnamed or missing, for the report. */
    public static final class Counts {
        public int named;
        public int missing;
        public int unnamed;
    }

    private HandoffTable() {
    }

    /** The instances per block id (for example "create:simple_kinetic"). */
    public static Map<String, List<Instance>> read(Path file, Counts counts) throws IOException {
        JsonObject root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
        Map<String, List<Instance>> out = new HashMap<>();
        for (Map.Entry<String, JsonElement> e : root.entrySet()) {
            List<Instance> list = new ArrayList<>();
            for (JsonElement ie : e.getValue().getAsJsonObject().getAsJsonArray("instancers")) {
                JsonObject inst = ie.getAsJsonObject();
                String status = inst.get("status").getAsString();
                if (status.equals("unnamed")) {
                    counts.unnamed++;
                    continue;
                }
                if (!status.equals("model")) {
                    counts.missing++;
                    continue;
                }
                counts.named++;
                String model = inst.get("model").getAsString();
                JsonArray rows = inst.getAsJsonArray("instances");
                for (JsonElement r : rows) {
                    JsonObject row = r.getAsJsonObject();
                    if (!row.has("pivot") || !row.has("axis")) {
                        continue;
                    }
                    boolean speed = row.has("speed_driven") && row.get("speed_driven").getAsBoolean();
                    double offset = row.has("offset") ? row.get("offset").getAsDouble() : 0.0;
                    double[] axis = vec(row.getAsJsonArray("axis"));
                    if (axis[0] == 0.0 && axis[1] == 0.0 && axis[2] == 0.0) {
                        continue; // a static instance (no rotation axis): nothing to spin
                    }
                    list.add(new Instance(model, vec(row.getAsJsonArray("pivot")), unit(axis), speed, offset));
                }
            }
            if (!list.isEmpty()) {
                out.put(e.getKey(), list);
            }
        }
        return out;
    }

    static double[] vec(JsonArray a) {
        return new double[] {a.get(0).getAsDouble(), a.get(1).getAsDouble(), a.get(2).getAsDouble()};
    }

    static double[] unit(double[] v) {
        double l = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
        if (l == 0.0) {
            throw new IllegalArgumentException("zero axis");
        }
        return new double[] {v[0] / l, v[1] / l, v[2] / l};
    }
}
