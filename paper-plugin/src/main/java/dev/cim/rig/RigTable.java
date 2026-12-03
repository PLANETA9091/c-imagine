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
 * The rig table of the running pack: for each entity type registered by its client renderer, its parts in
 * model order. Each part has the item_model its display shows, its scale (1, 2 or 4: the shrink of
 * {@code EntityRigPack}) and its chain: the ModelPart links from the model root to the part, each with its
 * name, pivot (model pixels, parent-relative) and rest rotation (radians). Written by the pack build
 * ({@link #FILE}), read at boot. Pure: no Bukkit types.
 */
public final class RigTable {

    /** The pack's file name, next to the other visual TSVs in the f2v directory. */
    public static final String FILE = "visual-entity-rigs.tsv";
    /** Header row: entity type, part, parent, item_model, scale, chain (links root to part, ';'-separated). */
    public static final String HEADER = "entity_type\tpart\tparent\titem_model\tscale\tchain\n";

    private static final int COLUMNS = 6;

    /** One ModelPart on the way from the root: name, pivot (px, parent-relative) and rest rotation (radians). */
    public record Link(String name, float px, float py, float pz, float rx, float ry, float rz) {
    }

    /** One rendered part: its name, parent name ("" for a root), item_model, shrink scale and chain. */
    public record Part(String name, String parent, String itemModel, int scale, List<Link> chain) {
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

    /** Parses the table text; a malformed row is skipped and the header row is ignored. */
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
            Part part = part(c[1], c[2], c[3], c[4], c[5]);
            if (part != null) {
                out.computeIfAbsent(c[0], k -> new ArrayList<>()).add(part);
            }
        }
        out.replaceAll((type, parts) -> List.copyOf(parts));
        return Collections.unmodifiableMap(out);
    }

    /** One table row's part, or null when a column is malformed. */
    static Part part(String name, String parent, String itemModel, String scale, String chain) {
        int s;
        try {
            s = Integer.parseInt(scale);
        } catch (NumberFormatException ex) {
            return null;
        }
        if (s != 1 && s != 2 && s != 4) {
            return null;
        }
        List<Link> links = new ArrayList<>();
        for (String link : chain.split(";", -1)) {
            String[] v = link.split(",", -1);
            if (v.length != 7 || v[0].isEmpty()) {
                return null;
            }
            try {
                links.add(new Link(v[0], Float.parseFloat(v[1]), Float.parseFloat(v[2]), Float.parseFloat(v[3]),
                        Float.parseFloat(v[4]), Float.parseFloat(v[5]), Float.parseFloat(v[6])));
            } catch (NumberFormatException ex) {
                return null;
            }
        }
        if (links.isEmpty()) {
            return null;
        }
        return new Part(name, parent, itemModel, s, List.copyOf(links));
    }
}
