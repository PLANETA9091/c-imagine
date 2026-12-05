package dev.cim.f2v;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.ZipFile;

/**
 * Builds a catalog slice for the pack: the block-entity companion table and the files it references.
 *
 * <ul>
 * <li>Exact draw groups ({@link DrawPackBuild}, exact groups only) go into {@link BerTable#FILE}, with their
 * {@code _ber} item models.</li>
 * <li>Flywheel static instances (speed-less, model JSON present in the mod jars) are appended to the same table: each
 * becomes a companion whose item points at the mod's own partial model id, and that model JSON is copied into the
 * slice. The instance's transform is the handoff transform.</li>
 * <li>Speed-driven instances are not companions: they go to {@link #SPIN_FILE} for the spin runtime.</li>
 * </ul>
 * Usage: {@code BerPackBuild <catalogDir> <modsDir> <sliceOutDir>}. The pack reads the slice through
 * {@link BerPack} when {@code -Dcim.catalog.slice} names it.
 */
public final class BerPackBuild {

    /** Speed-driven instances for the spin runtime, in the handoff shape, keyed by block entity id. */
    public static final String SPIN_FILE = "flywheel-spin.json";

    /** One planned companion: the item id it gets, the partial model it shows, and the transform. */
    record Companion(String host, String itemId, String partialModel, JsonObject group) {
    }

    private BerPackBuild() {
    }

    /** The block id of a handoff {@code block_state} ({@code "Block{ns:name}[props]"}), or "". */
    static String hostOf(String blockState) {
        int open = blockState.indexOf('{');
        int close = blockState.indexOf('}', open + 1);
        return open >= 0 && close > open ? blockState.substring(open + 1, close) : "";
    }

    /** Result of planning: the companion table (draw groups plus Flywheel companions), the spin table, and counts. */
    record Plan(JsonObject table, JsonObject spin, List<Companion> companions, Map<String, Integer> counts) {
    }

    /**
     * Plans the Flywheel part: every named, model-backed, speed-less instance becomes a companion of its host block (after
     * the draw groups already in {@code table}); every speed-driven one goes to the spin table.
     */
    static Plan plan(JsonObject handoff, JsonObject table, Map<String, Integer> counts) {
        JsonObject spin = new JsonObject();
        List<Companion> companions = new java.util.ArrayList<>();
        for (Map.Entry<String, JsonElement> be : handoff.entrySet()) {
            JsonObject entry = be.getValue().getAsJsonObject();
            String host = hostOf(entry.has("block_state") ? entry.get("block_state").getAsString() : "");
            if (host.isEmpty()) {
                counts.merge("block_entities_without_host", 1, Integer::sum);
                continue;
            }
            for (JsonElement ie : entry.getAsJsonArray("instancers")) {
                JsonObject ins = ie.getAsJsonObject();
                if (!"model".equals(ins.get("status").getAsString())) {
                    continue;
                }
                String partial = ins.get("model").getAsString();
                for (JsonElement fe : ins.getAsJsonArray("instances")) {
                    JsonObject inst = fe.getAsJsonObject();
                    if (inst.get("speed_driven").getAsBoolean()) {
                        counts.merge("spin_instances", 1, Integer::sum);
                        JsonObject s = inst.deepCopy();
                        s.addProperty("model", partial);
                        JsonObject hostSpin = spin.has(be.getKey()) ? spin.getAsJsonObject(be.getKey()) : new JsonObject();
                        hostSpin.addProperty("host", host);
                        if (!hostSpin.has("entries")) {
                            hostSpin.add("entries", new JsonArray());
                        }
                        hostSpin.getAsJsonArray("entries").add(s);
                        spin.add(be.getKey(), hostSpin);
                        continue;
                    }
                    JsonObject hostEntry = table.has(host) ? table.getAsJsonObject(host) : newHost(table, host);
                    JsonArray groups = hostEntry.getAsJsonArray("groups");
                    int k = groups.size();
                    String itemId = "c-imagine:_ber/flw/" + partial.replace(':', '/') + "/" + k;
                    JsonObject group = new JsonObject();
                    group.addProperty("model", itemId);
                    group.add("translation", inst.getAsJsonArray("translation"));
                    group.add("left_rotation", inst.getAsJsonArray("left_rotation"));
                    group.add("scale", inst.getAsJsonArray("scale"));
                    group.add("right_rotation", inst.getAsJsonArray("right_rotation"));
                    group.add("mirrored", inst.get("mirrored"));
                    groups.add(group);
                    companions.add(new Companion(host, itemId, partial, group));
                    counts.merge("companions", 1, Integer::sum);
                }
            }
        }
        return new Plan(table, spin, companions, counts);
    }

    private static JsonObject newHost(JsonObject table, String host) {
        JsonObject h = new JsonObject();
        h.add("groups", new JsonArray());
        table.add(host, h);
        return h;
    }

    /** The bytes of a mod jar's {@code assets/ns/models/path.json} for a model id, or null. */
    static byte[] modelJson(Path modsDir, String modelId) throws IOException {
        int colon = modelId.indexOf(':');
        String entry = "assets/" + modelId.substring(0, colon) + "/models/" + modelId.substring(colon + 1) + ".json";
        try (java.util.stream.Stream<Path> s = Files.list(modsDir)) {
            for (Path jar : s.filter(p -> p.toString().endsWith(".jar")).toList()) {
                try (ZipFile z = new ZipFile(jar.toFile())) {
                    if (z.getEntry(entry) != null) {
                        return z.getInputStream(z.getEntry(entry)).readAllBytes();
                    }
                }
            }
        }
        return null;
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 3) {
            System.err.println("usage: BerPackBuild <catalogDir> <modsDir> <sliceOutDir>");
            System.exit(2);
        }
        Path catalog = Path.of(args[0]);
        Path modsDir = Path.of(args[1]);
        Path out = Path.of(args[2]);
        Files.createDirectories(out);
        // 1. exact draw groups: the table and their _ber models
        DrawPackBuild.main(new String[] {args[0], args[2]});
        Path tableFile = out.resolve(BerTable.FILE);
        JsonObject table = Files.isRegularFile(tableFile)
                ? JsonParser.parseString(Files.readString(tableFile, StandardCharsets.UTF_8)).getAsJsonObject()
                : new JsonObject();
        // 2. Flywheel handoff: companions and the spin table
        Map<String, Integer> counts = new TreeMap<>();
        JsonObject handoff = FlywheelHandoff.buildAll(catalog, FlywheelHandoff.modelIndex(modsDir), counts);
        Plan plan = plan(handoff, table, counts);
        var gson = new GsonBuilder().setPrettyPrinting().create();
        Files.writeString(tableFile, gson.toJson(plan.table()) + "\n", StandardCharsets.UTF_8);
        Files.writeString(out.resolve(SPIN_FILE), gson.toJson(plan.spin()) + "\n", StandardCharsets.UTF_8);
        // 3. item definitions for the companions, and the mod model JSON they reference
        int copied = 0, missing = 0;
        for (Companion c : plan.companions()) {
            Path item = out.resolve("assets/c-imagine/items/" + c.itemId().substring("c-imagine:".length()) + ".json");
            Files.createDirectories(item.getParent());
            Files.writeString(item, CatalogPack.itemDefinition(c.partialModel()), StandardCharsets.UTF_8);
            int colon = c.partialModel().indexOf(':');
            Path model = out.resolve("assets/" + c.partialModel().substring(0, colon) + "/models/"
                    + c.partialModel().substring(colon + 1) + ".json");
            if (Files.exists(model)) {
                continue;
            }
            byte[] bytes = modelJson(modsDir, c.partialModel());
            if (bytes == null) {
                missing++;
                continue;
            }
            Files.createDirectories(model.getParent());
            Files.write(model, bytes);
            copied++;
        }
        System.out.println("companion table: " + table.size() + " host blocks with draw groups plus Flywheel companions");
        System.out.println("flywheel: " + counts);
        System.out.println("companion item models: " + plan.companions().size() + "; mod model JSON copied " + copied
                + ", not found in the jars " + missing);
        System.out.println("out=" + out);
    }
}
