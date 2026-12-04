package dev.cim.f2v;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.cim.f2v.CatalogPack.BlockEntityModel;
import dev.cim.f2v.CatalogPack.Converted;
import dev.cim.f2v.CatalogPack.Counts;
import dev.cim.f2v.CatalogPack.Outcome;
import dev.cim.f2v.CatalogPack.SpriteIndex;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * Offline driver for {@link CatalogPack} over a captured catalog directory (one subdirectory per mod with
 * {@code blocks.json} and {@code block_entities.json}). Writes the item models and their items/ definitions under
 * {@code <out>/assets/c-imagine/} and one TSV row per block entity with a static quad to {@code <out>/conversion.tsv}.
 * Each converted element is re-expanded from the JSON file it was written to and compared with its captured quad.
 *
 * <p>Usage: {@code CatalogPackBuild <catalogDir> <outDir>}.
 */
public final class CatalogPackBuild {

    private static final String HEADER = "mod\tblock_entity\ttotal\texact\tuv_outside_sprite\trotated\tin_plane_rotated"
            + "\tnot_rectangle\tuv_not_affine\tnon_block_atlas\tno_sprite\tout_of_range\tdegenerate\tpartial"
            + "\treexpanded\treexpand_fail\n";

    private CatalogPackBuild() {
    }

    public static void main(String[] args) throws IOException {
        if (args.length != 2) {
            System.err.println("usage: CatalogPackBuild <catalogDir> <outDir>");
            System.exit(2);
        }
        long t0 = System.currentTimeMillis();
        Path catalog = Path.of(args[0]);
        Path out = Path.of(args[1]);
        List<Path> mods = new ArrayList<>();
        try (Stream<Path> s = Files.list(catalog)) {
            s.filter(Files::isDirectory).sorted().forEach(mods::add);
        }

        SpriteIndex.Builder builder = new SpriteIndex.Builder();
        for (Path mod : mods) {
            Path blocks = mod.resolve("blocks.json");
            if (Files.isRegularFile(blocks)) {
                try (Reader r = Files.newBufferedReader(blocks, StandardCharsets.UTF_8)) {
                    SpriteIndex.readBlocks(r, builder);
                }
            }
        }
        SpriteIndex index = builder.build();
        System.out.println("sprites indexed: " + index.size() + " (" + (System.currentTimeMillis() - t0) + " ms)");

        var gson = new GsonBuilder().setPrettyPrinting().create();
        Counts all = new Counts();
        Map<String, Integer> resolvedBy = new TreeMap<>();
        StringBuilder tsv = new StringBuilder(HEADER);
        int entries = 0, withModel = 0, partial = 0, checked = 0, reexpandFail = 0;
        for (Path mod : mods) {
            Path beFile = mod.resolve("block_entities.json");
            if (!Files.isRegularFile(beFile)) {
                continue;
            }
            JsonObject bes = JsonParser.parseString(Files.readString(beFile, StandardCharsets.UTF_8)).getAsJsonObject();
            String modName = mod.getFileName().toString();
            for (Map.Entry<String, JsonElement> e : bes.entrySet()) {
                String beId = e.getKey();
                BlockEntityModel bem = CatalogPack.blockEntity(beId, e.getValue().getAsJsonObject(), index);
                entries++;
                all.merge(bem.counts());
                if (bem.counts().total == 0) {
                    continue; // no static quads: nothing to convert (dynamic, or no renderer)
                }
                int reexpanded = 0, failed = 0;
                if (bem.model() != null) {
                    withModel++;
                    if (bem.partial()) {
                        partial++;
                    }
                    JsonObject emitted = bem.model();
                    int ei = 0;
                    for (int i = 0; i < bem.converted().size(); i++) {
                        Converted c = bem.converted().get(i);
                        if (c.element() == null) {
                            continue;
                        }
                        checked++;
                        JsonObject element = emitted.getAsJsonArray("elements").get(ei++).getAsJsonObject();
                        if (CatalogPack.reexpands(element, bem.sources().get(i), c.resolved())) {
                            reexpanded++;
                        } else {
                            failed++;
                            reexpandFail++;
                        }
                        resolvedBy.merge(c.resolved().exactBox() ? "exact_box" : "origin_rule", 1, Integer::sum);
                    }
                    Path file = out.resolve(CatalogPack.modelPath(beId).substring("assets/".length()));
                    Path item = out.resolve(CatalogPack.itemPath(beId).substring("assets/".length()));
                    Files.createDirectories(file.getParent());
                    Files.createDirectories(item.getParent());
                    Files.writeString(file, gson.toJson(emitted) + "\n", StandardCharsets.UTF_8);
                    Files.writeString(item, CatalogPack.itemDefinition(bem.modelId()), StandardCharsets.UTF_8);
                }
                Counts c = bem.counts();
                tsv.append(modName).append('\t').append(beId).append('\t').append(c.total)
                        .append('\t').append(c.count(Outcome.EXACT))
                        .append('\t').append(c.count(Outcome.UV_OUTSIDE_SPRITE))
                        .append('\t').append(c.count(Outcome.ROTATED))
                        .append('\t').append(c.count(Outcome.IN_PLANE_ROTATED))
                        .append('\t').append(c.count(Outcome.NOT_RECTANGLE))
                        .append('\t').append(c.count(Outcome.UV_NOT_AFFINE))
                        .append('\t').append(c.count(Outcome.NON_BLOCK_ATLAS))
                        .append('\t').append(c.count(Outcome.NO_SPRITE))
                        .append('\t').append(c.count(Outcome.OUT_OF_RANGE))
                        .append('\t').append(c.count(Outcome.DEGENERATE))
                        .append('\t').append(bem.model() != null && bem.partial() ? 1 : 0)
                        .append('\t').append(reexpanded).append('\t').append(failed).append('\n');
            }
        }
        Files.createDirectories(out);
        Files.writeString(out.resolve("conversion.tsv"), tsv.toString(), StandardCharsets.UTF_8);

        System.out.println("block entities read: " + entries + "; with static quads and a model: " + withModel
                + "; partial: " + partial);
        System.out.println("static (S) quads: " + all.total + "; converted: " + all.converted()
                + " (exact " + all.exact() + ", uv beyond sprite " + all.count(Outcome.UV_OUTSIDE_SPRITE) + ")");
        for (Outcome o : Outcome.values()) {
            if (!o.converted() && all.count(o) > 0) {
                System.out.println("  not converted, " + o + ": " + all.count(o));
            }
        }
        System.out.println("elements re-expanded from written JSON: " + (checked - reexpandFail) + " of " + checked
                + " (failures " + reexpandFail + ")");
        System.out.println("resolved by: " + resolvedBy);
        System.out.println("built in " + (System.currentTimeMillis() - t0) + " ms; out=" + out);
    }
}
