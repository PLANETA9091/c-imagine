package dev.cim.f2v;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * Offline driver for {@link DrawPack} over a captured catalog that carries {@code draws} (the structure capture).
 * For each block entity whose draws are static across samples it writes one item model and one items/ definition
 * per pose group, and a display record per group, under {@code <out>/assets/c-imagine/} and {@code <out>/groups.json}.
 * A block entity with non-static draws is counted and not emitted.
 *
 * <p>Usage: {@code DrawPackBuild <catalogDir> <outDir>}.
 */
public final class DrawPackBuild {

    private DrawPackBuild() {
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 2) {
            System.err.println("usage: DrawPackBuild <catalogDir> <outDir>");
            System.exit(2);
        }
        long t0 = System.currentTimeMillis();
        Path catalog = Path.of(args[0]);
        Path out = Path.of(args[1]);
        List<Path> mods = new ArrayList<>();
        try (Stream<Path> s = Files.list(catalog)) {
            s.filter(Files::isDirectory).sorted().forEach(mods::add);
        }
        // sprite index from every mod's blocks.json: names the draws that come from the addVertex path
        CatalogPack.SpriteIndex.Builder sprites = new CatalogPack.SpriteIndex.Builder();
        for (Path mod : mods) {
            Path blocks = mod.resolve("blocks.json");
            if (Files.isRegularFile(blocks)) {
                try (java.io.Reader r = Files.newBufferedReader(blocks, StandardCharsets.UTF_8)) {
                    CatalogPack.SpriteIndex.readBlocks(r, sprites);
                }
            }
        }
        CatalogPack.SpriteIndex spriteIndex = sprites.build();
        System.out.println("sprite index: " + spriteIndex.size() + " sprites");
        var gson = new GsonBuilder().setPrettyPrinting().create();
        JsonObject index = new JsonObject();
        int bes = 0, besWithDraws = 0, besStatic = 0, besEmitted = 0, hostCollisions = 0, partialGroups = 0;
        long draws = 0, drawQuads = 0, converted = 0, rawQuads = 0, staticDrawQuads = 0, staticConverted = 0;
        long staticRaw = 0;
        long reexp = 0, reexpFail = 0, tChecked = 0, tFail = 0, mirrored = 0, groups = 0;
        Map<String, Integer> outcomes = new TreeMap<>();
        StringBuilder tsv = new StringBuilder("mod\tblock_entity\tstatic\tdraws\tdraw_quads\tconverted\traw_quads"
                + "\tgroups\treexpanded\treexpand_fail\ttransform_checked\ttransform_fail\tmirrored\n");
        for (Path mod : mods) {
            Path beFile = mod.resolve("block_entities.json");
            if (!Files.isRegularFile(beFile)) {
                continue;
            }
            String modName = mod.getFileName().toString();
            JsonObject entries = JsonParser.parseString(Files.readString(beFile, StandardCharsets.UTF_8)).getAsJsonObject();
            for (Map.Entry<String, JsonElement> e : entries.entrySet()) {
                String beId = e.getKey();
                JsonObject entry = e.getValue().getAsJsonObject();
                bes++;
                if (!entry.has("draws")) {
                    continue;
                }
                JsonArray arr = entry.getAsJsonArray("draws");
                boolean isStatic = entry.has("draws_static") && entry.get("draws_static").getAsBoolean();
                int raw = entry.has("quads_raw") ? entry.get("quads_raw").getAsInt() : 0;
                if (arr.size() == 0 && raw == 0) {
                    continue;
                }
                besWithDraws += arr.size() > 0 ? 1 : 0;
                List<DrawPack.Draw> draw = new ArrayList<>();
                for (DrawPack.Draw d : DrawPack.parse(arr)) {
                    draw.add(DrawPack.withSprite(d, spriteIndex));
                }
                DrawPack.Result r = DrawPack.convert(beId, draw, raw);
                draws += r.draws();
                drawQuads += r.drawQuads();
                converted += r.converted();
                rawQuads += raw;
                reexp += r.reexpanded();
                reexpFail += r.reexpandFailed();
                tChecked += r.transformChecked();
                tFail += r.transformFailed();
                mirrored += r.mirrored() ? 1 : 0;
                groups += r.groups().size();
                for (Map.Entry<CatalogPack.Outcome, Integer> oc : r.byOutcome().entrySet()) {
                    outcomes.merge(oc.getKey().name(), oc.getValue(), Integer::sum);
                }
                if (isStatic) {
                    besStatic++;
                    staticDrawQuads += r.drawQuads();
                    staticConverted += r.converted();
                    staticRaw += raw;
                    JsonArray gl = new JsonArray();
                    String bare = beId.substring(beId.indexOf(':') + 1);
                    for (DrawPack.Group g : r.groups()) {
                        if (g.model() == null) {
                            continue;
                        }
                        // exact only: a group whose every quad converted (partial groups are counted, not emitted)
                        if (g.converted() != g.quads().size()) {
                            partialGroups++;
                            continue;
                        }
                        String modelId = "c-imagine:_ber/" + modName + "/" + bare + "/" + g.index();
                        Path model = out.resolve("assets/c-imagine/models/_ber/" + modName + "/" + bare + "/" + g.index() + ".json");
                        Path item = out.resolve("assets/c-imagine/items/_ber/" + modName + "/" + bare + "/" + g.index() + ".json");
                        Files.createDirectories(model.getParent());
                        Files.createDirectories(item.getParent());
                        Files.writeString(model, gson.toJson(g.model()) + "\n", StandardCharsets.UTF_8);
                        Files.writeString(item, CatalogPack.itemDefinition(modelId), StandardCharsets.UTF_8);
                        JsonObject rec = new JsonObject();
                        rec.addProperty("model", modelId);
                        rec.add("translation", vec(g.transform().translation()));
                        rec.add("left_rotation", vec(g.transform().leftRotation()));
                        rec.add("scale", vec(g.transform().scale()));
                        rec.add("right_rotation", vec(g.transform().rightRotation()));
                        rec.addProperty("mirrored", g.transform().mirrored());
                        rec.addProperty("quads", g.quads().size());
                        rec.addProperty("converted", g.converted());
                        gl.add(rec);
                    }
                    if (gl.size() > 0) {
                        besEmitted++;
                        // keyed by the host block: the runtime table is per placed block (BerTable)
                        String host = entry.has("host_block") ? entry.get("host_block").getAsString() : beId;
                        if (index.has(host)) {
                            hostCollisions++;
                        } else {
                            JsonObject be = new JsonObject();
                            be.addProperty("block_entity", beId);
                            be.add("groups", gl);
                            index.add(host, be);
                        }
                    }
                }
                tsv.append(modName).append('\t').append(beId).append('\t').append(isStatic ? 1 : 0)
                        .append('\t').append(r.draws()).append('\t').append(r.drawQuads()).append('\t').append(r.converted())
                        .append('\t').append(raw).append('\t').append(r.groups().size())
                        .append('\t').append(r.reexpanded()).append('\t').append(r.reexpandFailed())
                        .append('\t').append(r.transformChecked()).append('\t').append(r.transformFailed())
                        .append('\t').append(r.mirrored() ? 1 : 0).append('\n');
            }
        }
        Files.createDirectories(out);
        Files.writeString(out.resolve(BerTable.FILE), gson.toJson(index) + "\n", StandardCharsets.UTF_8);
        Files.writeString(out.resolve("conversion-draws.tsv"), tsv.toString(), StandardCharsets.UTF_8);
        System.out.println("block entities read: " + bes + "; with draws: " + besWithDraws + "; static: " + besStatic
                + "; emitted: " + besEmitted);
        System.out.println("draws: " + draws + " (quads " + drawQuads + "); groups: " + groups + "; raw (not draws): " + rawQuads);
        System.out.println("converted draw quads: " + converted + " of " + drawQuads + " ("
                + pct(converted, drawQuads) + ")");
        System.out.println("static block entities: converted " + staticConverted + " of " + (staticDrawQuads + staticRaw)
                + " static quads (" + pct(staticConverted, staticDrawQuads + staticRaw) + "); raw static quads "
                + staticRaw + " not drawn through putBulkData");
        System.out.println("outcomes: " + outcomes);
        System.out.println("element re-expansion: " + (reexp - reexpFail) + " of " + reexp + " (failures " + reexpFail + ")");
        System.out.println("transform vs captured pose: " + (tChecked - tFail) + " of " + tChecked + " quads (failures "
                + tFail + "); mirrored groups: " + mirrored);
        System.out.println("host blocks in groups.json: " + index.size() + "; host collisions skipped: " + hostCollisions);
        System.out.println("groups emitted exact only; partial groups not emitted: " + partialGroups);
        System.out.println("built in " + (System.currentTimeMillis() - t0) + " ms; out=" + out);
    }

    private static String pct(long a, long b) {
        return b == 0 ? "n/a" : String.format("%.1f%%", 100.0 * a / b);
    }

    private static JsonArray vec(double[] v) {
        JsonArray a = new JsonArray();
        for (double x : v) {
            a.add(Math.round(x * 1e9) / 1e9);
        }
        return a;
    }
}
