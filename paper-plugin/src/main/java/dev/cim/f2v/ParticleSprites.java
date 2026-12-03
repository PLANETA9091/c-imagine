package dev.cim.f2v;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Mod particle sprites as item models, so a vanilla 26.3 client can draw a mod particle.
 *
 * <p>A mod particle is {@code assets/<ns>/particles/<id>.json} (its frame list) plus
 * {@code assets/<ns>/textures/particle/<name>.png} (the frames). The vanilla client has no such
 * type, but its item particle ({@code Particle.ITEM}) draws the {@code particle} texture of the
 * item model its stack names. So each mod particle gets an item model under the pack's own
 * namespace, {@code c-imagine:_particle/<ns>/<path>}:
 * <ul>
 *   <li>{@code assets/c-imagine/items/_particle/<ns>/<path>.json} — the items/ definition;</li>
 *   <li>{@code assets/c-imagine/models/_particle/<ns>/<path>.json} — {@code item/generated} with
 *       {@code layer0} and {@code particle} both set to the sprite;</li>
 *   <li>{@code assets/c-imagine/textures/item/_particle/<ns>/<path>.png} — frame 0, plus its
 *       {@code .mcmeta} when the mod's PNG has one (an animated strip, e.g. AE2's energy). The
 *       items atlas auto-atlases {@code textures/item/} of any namespace, so no atlas edit.</li>
 * </ul>
 * Frames other than frame 0 are not carried (a vanilla item particle shows one icon); see
 * docs of the mod particles design.
 *
 * <p>Pure apart from {@link #emit} (zip reads); {@link #selftest()} covers the pure parts and the emit
 * over a temporary jar.
 */
public final class ParticleSprites {

    /** The pack namespace of every particle item model. */
    public static final String NS = "c-imagine";
    /** The underscore path segment that keeps particle keys out of every mod's namespace (cf. {@code _display}). */
    public static final String DIR = "_particle";
    /** The index the pack build writes: moddedId TAB item_model, one row per carried particle. */
    public static final String INDEX = "visual-particles.sprites.tsv";
    private static final String INDEX_HEADER = "# c-imagine F2V mod particle sprites (carrier item_model per particle)\n"
            + "# moddedId <TAB> item_model (c-imagine:_particle/<ns>/<path>) — written by the pack build, do not edit\n";

    /** A plain particle id: {@code ns:path} with lowercase segments, as the item model key needs. */
    private static final Pattern PARTICLE_ID = Pattern.compile(
            "[a-z0-9_.-]+:[a-z0-9_.-]+(?:/[a-z0-9_.-]+)*");

    /**
     * What a particle carries: {@link #VANILLA_ALIAS} when every frame is a vanilla sprite (the vanilla type
     * already draws it), {@link #MOD_SPRITE} when a mod texture is a frame, {@link #NO_SPRITE} when the
     * particle has no frames at all (the mod draws it with its own renderer).
     */
    public enum Kind { VANILLA_ALIAS, MOD_SPRITE, NO_SPRITE }

    /**
     * One particle definition: its kind and frame refs ({@code ns:name}, in JSON order), and the mod
     * texture the carrier draws (frame 0 when it is a mod texture, else null).
     */
    public record Sprite(String moddedId, Kind kind, List<String> frames, String carrierTexture) {}

    private ParticleSprites() {
    }

    /** True for a particle id the item model key can carry ({@code ns:path}, lowercase). */
    public static boolean isParticleId(String moddedId) {
        return moddedId != null && PARTICLE_ID.matcher(moddedId).matches();
    }

    /** The item_model key of a particle carrier: {@code c-imagine:_particle/<ns>/<path>}. */
    public static String itemModelKey(String moddedId) {
        int colon = moddedId.indexOf(':');
        return NS + ":" + DIR + "/" + moddedId.substring(0, colon) + "/" + moddedId.substring(colon + 1);
    }

    /** The items/ definition path of a particle carrier. */
    public static String itemDefPath(String moddedId) {
        return "assets/" + NS + "/items/" + DIR + "/" + relative(moddedId) + ".json";
    }

    /** The model path of a particle carrier. */
    public static String modelPath(String moddedId) {
        return "assets/" + NS + "/models/" + DIR + "/" + relative(moddedId) + ".json";
    }

    /** The texture path of a particle carrier's frame 0 (its {@code .mcmeta} sits beside it). */
    public static String texturePath(String moddedId) {
        return "assets/" + NS + "/textures/item/" + DIR + "/" + relative(moddedId) + ".png";
    }

    /** {@code ns/path} of a particle id, the shared tail of the carrier paths. */
    private static String relative(String moddedId) {
        int colon = moddedId.indexOf(':');
        return moddedId.substring(0, colon) + "/" + moddedId.substring(colon + 1);
    }

    /** The items/ definition: the model node, as the vanilla items/ schema takes it. */
    public static String itemDef(String moddedId) {
        return "{\n  \"model\": {\n    \"type\": \"minecraft:model\",\n    \"model\": \"" + itemModelKey(moddedId) + "\"\n  }\n}\n";
    }

    /** The model: {@code item/generated} whose layer0 and particle are the carrier texture. */
    public static String modelJson(String moddedId) {
        String texture = NS + ":item/" + DIR + "/" + relative(moddedId);
        return "{\n  \"parent\": \"minecraft:item/generated\",\n  \"textures\": {\n    \"layer0\": \"" + texture
                + "\",\n    \"particle\": \"" + texture + "\"\n  }\n}\n";
    }

    /** The frame refs of a particle JSON ({@code "textures": [...]}), in order; empty when absent or unreadable. */
    public static List<String> frameRefs(String particleJson) {
        List<String> out = new ArrayList<>();
        try {
            JsonElement root = JsonParser.parseString(particleJson);
            if (!root.isJsonObject() || !root.getAsJsonObject().has("textures")) {
                return out;
            }
            JsonElement textures = root.getAsJsonObject().get("textures");
            if (!textures.isJsonArray()) {
                return out;
            }
            for (JsonElement e : textures.getAsJsonArray()) {
                if (e.isJsonPrimitive() && e.getAsJsonPrimitive().isString()) {
                    out.add(e.getAsString());
                }
            }
        } catch (RuntimeException bad) {
            out.clear();
        }
        return out;
    }

    /**
     * The jar path of a mod frame texture: {@code ns:name} -> {@code assets/ns/textures/particle/name.png}.
     * Null for a vanilla ({@code minecraft:}) frame: the vanilla client already has it.
     */
    public static String frameTexturePath(String ref) {
        int colon = ref.indexOf(':');
        String ns = colon < 0 ? "minecraft" : ref.substring(0, colon);
        String name = colon < 0 ? ref : ref.substring(colon + 1);
        if (ns.equals("minecraft") || name.isEmpty()) {
            return null;
        }
        return "assets/" + ns + "/textures/particle/" + name + ".png";
    }

    /** The kind of a particle from its frame refs. */
    public static Kind classify(List<String> frames) {
        if (frames.isEmpty()) {
            return Kind.NO_SPRITE;
        }
        for (String f : frames) {
            if (frameTexturePath(f) != null) {
                return Kind.MOD_SPRITE;
            }
        }
        return Kind.VANILLA_ALIAS;
    }

    /** The description of one particle definition from its JSON. */
    public static Sprite describe(String moddedId, String particleJson) {
        List<String> frames = frameRefs(particleJson);
        Kind kind = classify(frames);
        String carrier = null;
        if (kind == Kind.MOD_SPRITE) {
            for (String f : frames) {
                if (frameTexturePath(f) != null) {
                    carrier = f;
                    break;
                }
            }
        }
        return new Sprite(moddedId, kind, List.copyOf(frames), carrier);
    }

    /**
     * Emit the carriers of every MOD_SPRITE particle the jars define into {@code entries} (the pack's
     * path -> bytes map). Returns moddedId -> item_model key for the index. A jar that defines a particle
     * id already seen keeps the first one (jars sorted by file name, so the build is deterministic).
     * A frame texture missing from its jar is a warning and the particle is left out.
     */
    public static Map<String, String> emit(List<Path> jars, TreeMap<String, byte[]> entries, List<String> warnings)
            throws IOException {
        TreeMap<String, String> out = new TreeMap<>();
        List<Path> sorted = new ArrayList<>(jars);
        Collections.sort(sorted, (a, b) -> a.getFileName().toString().compareTo(b.getFileName().toString()));
        for (Path jar : sorted) {
            if (!Files.isRegularFile(jar)) {
                continue;
            }
            try (ZipFile zip = new ZipFile(jar.toFile())) {
                var names = zip.stream().map(ZipEntry::getName).sorted().toList();
                for (String name : names) {
                    String id = particleIdOf(name);
                    if (id == null || out.containsKey(id)) {
                        continue;
                    }
                    Sprite sprite = describe(id, new String(read(zip, zip.getEntry(name)), StandardCharsets.UTF_8));
                    if (sprite.kind() != Kind.MOD_SPRITE) {
                        continue;
                    }
                    String png = frameTexturePath(sprite.carrierTexture());
                    ZipEntry frame = zip.getEntry(png);
                    if (frame == null) {
                        warnings.add("particle " + id + ": frame " + png + " is not in " + jar.getFileName());
                        continue;
                    }
                    entries.put(texturePath(id), read(zip, frame));
                    ZipEntry meta = zip.getEntry(png + ".mcmeta");
                    if (meta != null) {
                        entries.put(texturePath(id) + ".mcmeta", read(zip, meta));
                    }
                    entries.put(modelPath(id), modelJson(id).getBytes(StandardCharsets.UTF_8));
                    entries.put(itemDefPath(id), itemDef(id).getBytes(StandardCharsets.UTF_8));
                    out.put(id, itemModelKey(id));
                }
            }
        }
        return out;
    }

    private static byte[] read(ZipFile zip, ZipEntry entry) throws IOException {
        try (var in = zip.getInputStream(entry)) {
            return in.readAllBytes();
        }
    }

    /** The particle id of a {@code assets/<ns>/particles/<path>.json} entry, or null. */
    static String particleIdOf(String entry) {
        if (!entry.startsWith("assets/") || !entry.endsWith(".json")) {
            return null;
        }
        int particles = entry.indexOf("/particles/");
        if (particles < 0) {
            return null;
        }
        String ns = entry.substring("assets/".length(), particles);
        if (ns.isEmpty() || ns.contains("/")) {
            return null;
        }
        String path = entry.substring(particles + "/particles/".length(), entry.length() - ".json".length());
        String id = ns + ":" + path;
        return isParticleId(id) ? id : null;
    }

    /** The index text: a header, then one {@code moddedId TAB item_model} row per carried particle, sorted. */
    public static String indexText(Map<String, String> carriers) {
        StringBuilder sb = new StringBuilder(INDEX_HEADER);
        for (Map.Entry<String, String> e : new TreeMap<>(carriers).entrySet()) {
            sb.append(e.getKey()).append('\t').append(e.getValue()).append('\n');
        }
        return sb.toString();
    }

    /** The index read back: moddedId -> item_model key; a comment or malformed row is skipped. */
    public static Map<String, String> parseIndex(String text) {
        TreeMap<String, String> out = new TreeMap<>();
        for (String line : text.split("\n")) {
            String t = line.trim();
            if (t.isEmpty() || t.startsWith("#")) {
                continue;
            }
            String[] cols = t.split("\t", -1);
            if (cols.length == 2 && isParticleId(cols[0]) && cols[1].equals(itemModelKey(cols[0]))) {
                out.put(cols[0], cols[1]);
            }
        }
        return out;
    }

    /** The index the last pack build wrote, or an empty map when the file is absent. */
    public static Map<String, String> readIndex(Path f2vDir) throws IOException {
        Path file = f2vDir.resolve(INDEX);
        if (!Files.isRegularFile(file)) {
            return Map.of();
        }
        return parseIndex(Files.readString(file, StandardCharsets.UTF_8));
    }

    /** Self-test of the pure parts and of {@link #emit} over a temporary jar. Returns true when all pass. */
    public static boolean selftest() {
        List<String> fails = new ArrayList<>();
        check(fails, itemModelKey("create:steam_jet").equals("c-imagine:_particle/create/steam_jet"), "item model key");
        check(fails, itemDefPath("create:steam_jet").equals("assets/c-imagine/items/_particle/create/steam_jet.json"),
                "items def path");
        check(fails, modelPath("create:steam_jet").equals("assets/c-imagine/models/_particle/create/steam_jet.json"),
                "model path");
        check(fails, texturePath("create:steam_jet").equals("assets/c-imagine/textures/item/_particle/create/steam_jet.png"),
                "texture path");
        check(fails, itemDef("create:steam_jet").contains("\"model\": \"c-imagine:_particle/create/steam_jet\""),
                "items def names the model key");
        check(fails, modelJson("create:steam_jet").contains("\"layer0\": \"c-imagine:item/_particle/create/steam_jet\""),
                "model layer0 is the carrier texture");
        check(fails, modelJson("create:steam_jet").contains("\"parent\": \"minecraft:item/generated\""),
                "model parent is item/generated");
        String json = "{\"textures\":[\"create:steam_jet_0\",\"create:steam_jet_1\"]}";
        check(fails, frameRefs(json).equals(List.of("create:steam_jet_0", "create:steam_jet_1")), "frame refs in order");
        check(fails, frameRefs("{\"textures\":\"nope\"}").isEmpty() && frameRefs("not json").isEmpty(),
                "malformed or non-array textures give no frames");
        check(fails, "assets/create/textures/particle/steam_jet_0.png".equals(frameTexturePath("create:steam_jet_0")),
                "mod frame texture path");
        check(fails, frameTexturePath("minecraft:flame") == null, "vanilla frame has no jar texture");
        check(fails, classify(List.of("minecraft:flame")) == Kind.VANILLA_ALIAS, "all vanilla frames: alias");
        check(fails, classify(List.of()) == Kind.NO_SPRITE, "no frames: no sprite");
        check(fails, classify(List.of("minecraft:generic_0", "ae2:energy")) == Kind.MOD_SPRITE, "one mod frame: sprite");
        check(fails, describe("ae2:energy_fx", "{\"textures\":[\"ae2:energy\"]}").carrierTexture().equals("ae2:energy"),
                "carrier texture is the first mod frame");
        check(fails, particleIdOf("assets/create/particles/steam_jet.json").equals("create:steam_jet"), "particle id of an entry");
        check(fails, particleIdOf("assets/create/textures/particle/steam_jet_0.png") == null, "a texture is no particle");
        check(fails, particleIdOf("assets/create/particles/sub/dir.json").equals("create:sub/dir"), "nested particle path");
        check(fails, !isParticleId("Create:Steam") && isParticleId("create:steam_jet"), "particle id shape");
        String index = indexText(Map.of("create:steam_jet", itemModelKey("create:steam_jet")));
        check(fails, parseIndex(index).equals(Map.of("create:steam_jet", "c-imagine:_particle/create/steam_jet")),
                "index round trip");
        check(fails, parseIndex("create:x\tvanilla:thing\n").isEmpty(), "a row naming a foreign key is skipped");
        try {
            selftestEmit(fails);
        } catch (IOException e) {
            fails.add("emit threw " + e);
        }
        for (String f : fails) {
            System.err.println("ParticleSprites selftest FAIL: " + f);
        }
        if (fails.isEmpty()) {
            System.out.println("ParticleSprites selftest OK");
        }
        return fails.isEmpty();
    }

    private static void selftestEmit(List<String> fails) throws IOException {
        Path dir = Files.createTempDirectory("particle-sprites-selftest");
        try {
            Path jar = dir.resolve("fake-mod.jar");
            try (var zos = new java.util.zip.ZipOutputStream(Files.newOutputStream(jar))) {
                put(zos, "assets/fakemod/particles/spark.json", "{\"textures\":[\"fakemod:spark_0\",\"fakemod:spark_1\"]}");
                put(zos, "assets/fakemod/textures/particle/spark_0.png", "PNG0");
                put(zos, "assets/fakemod/textures/particle/spark_1.png", "PNG1");
                put(zos, "assets/fakemod/particles/glow.json", "{\"textures\":[\"minecraft:flame\"]}");
                put(zos, "assets/fakemod/particles/void.json", "{\"textures\":[]}");
                put(zos, "assets/fakemod/particles/lost.json", "{\"textures\":[\"fakemod:missing\"]}");
                put(zos, "assets/fakemod/particles/strip.json", "{\"textures\":[\"fakemod:strip\"]}");
                put(zos, "assets/fakemod/textures/particle/strip.png", "STRIP");
                put(zos, "assets/fakemod/textures/particle/strip.png.mcmeta", "{\"animation\":{}}");
            }
            TreeMap<String, byte[]> entries = new TreeMap<>();
            List<String> warnings = new ArrayList<>();
            Map<String, String> carriers = emit(List.of(jar), entries, warnings);
            check(fails, carriers.keySet().equals(java.util.Set.of("fakemod:spark", "fakemod:strip")),
                    "emit carries the mod-sprite particles only");
            check(fails, entries.containsKey("assets/c-imagine/textures/item/_particle/fakemod/spark.png"),
                    "emit writes frame 0 texture");
            check(fails, !entries.containsKey("assets/c-imagine/textures/item/_particle/fakemod/spark_1.png"),
                    "emit does not carry frame 1 as its own texture");
            check(fails, entries.containsKey("assets/c-imagine/textures/item/_particle/fakemod/strip.png.mcmeta"),
                    "emit copies the mcmeta of an animated strip");
            check(fails, entries.containsKey("assets/c-imagine/models/_particle/fakemod/strip.json")
                    && entries.containsKey("assets/c-imagine/items/_particle/fakemod/strip.json"),
                    "emit writes the model and the items def");
            check(fails, warnings.size() == 1 && warnings.get(0).startsWith("particle fakemod:lost:"),
                    "a missing frame is one warning");
        } finally {
            Files.walk(dir).sorted(Collections.reverseOrder()).forEach(p -> p.toFile().delete());
        }
    }

    private static void put(java.util.zip.ZipOutputStream zos, String name, String body) throws IOException {
        zos.putNextEntry(new ZipEntry(name));
        zos.write(body.getBytes(StandardCharsets.UTF_8));
        zos.closeEntry();
    }

    private static void check(List<String> fails, boolean ok, String what) {
        if (!ok) {
            fails.add(what);
        }
    }

    /** CLI: {@code --selftest} runs {@link #selftest()}. */
    public static void main(String[] args) {
        if (args.length == 1 && args[0].equals("--selftest")) {
            System.exit(selftest() ? 0 : 1);
        }
        System.err.println("usage: ParticleSprites --selftest");
        System.exit(2);
    }
}
