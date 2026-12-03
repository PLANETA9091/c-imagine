package dev.cim.rig;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The rig table of the running pack: for each mod entity type, its parts in model order, each with the
 * item_model its display shows and its rest transform (the 4x4 column-major matrix from the model root,
 * model pixels, as {@code EntityRigGeometry.Rig.restTransform} gives it). Written by the pack build
 * ({@link #FILE}), read at boot. Pure: no Bukkit types.
 */
public final class RigTable {

    /** The pack's file name, next to the other visual TSVs in the f2v directory. */
    public static final String FILE = "visual-entity-rigs.tsv";
    /** Header row: the entity type, the part, its parent part ("" for a root), the item_model, then the 16 matrix values. */
    public static final String HEADER = "entity_type\tpart\tparent\titem_model\t"
            + "m0\tm1\tm2\tm3\tm4\tm5\tm6\tm7\tm8\tm9\tm10\tm11\tm12\tm13\tm14\tm15\n";

    private static final int COLUMNS = 4 + 16;

    /** One part of a rig: its name, parent name ("" for a root), item_model key and column-major rest matrix. */
    public record Part(String name, String parent, String itemModel, float[] rest) {
    }

    private RigTable() {
    }

    /** The table of {@code f2vDir}, or an empty map when the pack has none (a pack from before the rigs). */
    public static Map<String, List<Part>> load(Path f2vDir) throws IOException {
        Path file = f2vDir.resolve(FILE);
        if (!Files.isRegularFile(file)) {
            return Collections.emptyMap();
        }
        return parse(Files.readString(file, StandardCharsets.UTF_8));
    }

    /** Parses the table text; a malformed row is skipped and a header row is ignored. */
    public static Map<String, List<Part>> parse(String text) {
        Map<String, List<Part>> out = new LinkedHashMap<>();
        boolean first = true;
        for (String line : text.split("\n")) {
            if (first) {
                first = false;
                continue;
            }
            String[] c = line.split("\t", -1);
            if (c.length != COLUMNS || c[0].isEmpty() || c[1].isEmpty() || c[3].isEmpty()) {
                continue;
            }
            float[] rest = new float[16];
            boolean ok = true;
            for (int i = 0; i < 16 && ok; i++) {
                try {
                    rest[i] = Float.parseFloat(c[4 + i]);
                } catch (NumberFormatException ex) {
                    ok = false;
                }
            }
            if (ok) {
                out.computeIfAbsent(c[0], k -> new ArrayList<>()).add(new Part(c[1], c[2], c[3], rest));
            }
        }
        out.replaceAll((type, parts) -> List.copyOf(parts));
        return Collections.unmodifiableMap(out);
    }
}
