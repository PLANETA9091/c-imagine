package dev.cim.f2v;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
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
import javax.imageio.ImageIO;

/**
 * Mod particles on the vanilla 26.3 client: how each particle id the mods define is drawn.
 *
 * <p>A mod particle is {@code assets/<ns>/particles/<id>.json} (its frame list) plus
 * {@code assets/<ns>/textures/particle/<name>.png} (the frames). The vanilla client has no such type, so each
 * particle gets one of two routes ({@link Route}):
 * <ul>
 *   <li>{@link Type#VANILLA}: a vanilla particle type that draws the same sprite (the {@link #ALIASES} table),
 *       spawned with the vanilla physics, with the tint the mod sets when it has one;</li>
 *   <li>{@link Type#ITEM}: an item particle whose stack names an item model under the pack's namespace,
 *       {@code c-imagine:_particle/<ns>/<path>}, whose {@code particle} texture is the sprite. Built here
 *       for every MOD_SPRITE particle, and for the aliases no vanilla type draws (the vanilla sprite is copied
 *       from the vanilla assets jar when the build has one).</li>
 * </ul>
 * The item model files are an items def {@code assets/c-imagine/items/_particle/<ns>/<path>.json}, a model
 * {@code assets/c-imagine/models/_particle/<ns>/<path>.json} ({@code item/generated}, layer0 and particle =
 * the texture), and the texture {@code assets/c-imagine/textures/item/_particle/<ns>/<path>.png}. The items atlas
 * auto-atlases {@code textures/item/} of any namespace, so no atlas edit is needed.
 *
 * <p>Pure apart from {@link #emit} (zip reads); {@link #selftest()} covers the pure parts and the emit over
 * temporary jars.
 */
public final class ParticleSprites {

    /** The pack namespace of every particle item model. */
    public static final String NS = "c-imagine";
    /** The underscore path segment that keeps particle keys out of every mod's namespace (cf. {@code _display}). */
    public static final String DIR = "_particle";
    /** The index the pack build writes: one row per particle the server relay can spawn. */
    public static final String INDEX = "visual-particles.sprites.tsv";
    private static final String INDEX_HEADER = "# c-imagine F2V mod particle routes (one row per relayed particle id)\n"
            + "# moddedId <TAB> ITEM|VANILLA <TAB> target <TAB> data — ITEM: target is the carrier item_model;\n"
            + "# VANILLA: target is a vanilla particle id; data is - or a tint (dust,RRGGBB,scale) — written by the pack build, do not edit\n";
    /** The data column when a route carries no tint. */
    public static final String NO_DATA = "-";
    /**
     * The lifetime, in ticks, an animated carrier spreads its frames over: the frame time is this divided by the
     * frame count. The mod's own lifetime is not in the particle JSON and is not read (unverified per mod); 20 is
     * the vanilla SpriteSet default this stands in for.
     */
    public static final int DEFAULT_LIFETIME_TICKS = 20;

    /** A plain particle id: {@code ns:path} with lowercase segments, as the item model key needs. */
    private static final Pattern PARTICLE_ID = Pattern.compile(
            "[a-z0-9_.-]+:[a-z0-9_.-]+(?:/[a-z0-9_.-]+)*");

    /**
     * What a particle's frames are: {@link #VANILLA_ALIAS} when every frame is a vanilla sprite,
     * {@link #MOD_SPRITE} when a mod texture is a frame, {@link #NO_SPRITE} when the particle has no frames
     * (the mod draws it with its own renderer).
     */
    public enum Kind { VANILLA_ALIAS, MOD_SPRITE, NO_SPRITE }

    /** How a route is spawned on Paper: a vanilla particle type, or an item particle naming an item model. */
    public enum Type { ITEM, VANILLA }

    /**
     * One particle definition: its kind, its frame refs ({@code ns:name}, in JSON order), and the mod texture an
     * item carrier draws (frame 0 when it is a mod texture, else null).
     */
    public record Sprite(String moddedId, Kind kind, List<String> frames, String carrierTexture) {
    }

    /**
     * A vanilla alias: the vanilla particle id that draws the same sprite, and the data it needs (a dust tint,
     * or null). A null {@code vanilla} means no vanilla type draws this sprite: the vanilla sprite is carried
     * as an item model instead.
     */
    public record Alias(String vanilla, String data) {
    }

    /** One route: how Paper spawns the particle. ITEM: target is the item_model key. VANILLA: the particle id. */
    public record Route(Type type, String target, String data) {
    }

    /**
     * The vanilla aliases, verified against the 26.3 client jar: each mod sprite list is the vanilla
     * particle's list (the exact-list matches), except where noted. Several vanilla types share one sprite set;
     * the choice is the closest by look. {@code create:air}, {@code create:air_flow}: cloud (generic sprites).
     * {@code mekanism:radiation}: dust with the tint Mekanism's RadiationParticle sets (setColor 0.2, 0.66, 0.32
     * read from the bytecode); its scale 1.0 is not verified. The three ae2 lightning/vibrant types use the single
     * vanilla sprite generic_0, which no vanilla particle type draws alone: they are carried as item models.
     */
    public static final Map<String, Alias> ALIASES = Map.ofEntries(
            Map.entry("biomesoplenty:landing_blood", new Alias("minecraft:landing_lava", null)),
            Map.entry("biomesoplenty:dripping_blood", new Alias("minecraft:dripping_lava", null)),
            Map.entry("biomesoplenty:falling_blood", new Alias("minecraft:falling_lava", null)),
            Map.entry("mekanism:jetpack_flame", new Alias("minecraft:flame", null)),
            Map.entry("mekanism:jetpack_smoke", new Alias("minecraft:large_smoke", null)),
            Map.entry("mekanism:radiation", new Alias("minecraft:dust", "dust,33a852,1.0")),
            Map.entry("mekanism:scuba_bubble", new Alias("minecraft:bubble", null)),
            Map.entry("create:air", new Alias("minecraft:cloud", null)),
            Map.entry("create:air_flow", new Alias("minecraft:cloud", null)),
            Map.entry("create:rotation_indicator", new Alias("minecraft:end_rod", null)),
            Map.entry("sophisticatedcore:jukebox_note", new Alias("minecraft:note", null)),
            Map.entry("ae2:lightning_arc_fx", new Alias(null, null)),
            Map.entry("ae2:lightning_fx", new Alias(null, null)),
            Map.entry("ae2:vibrant_fx", new Alias(null, null)));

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
     * Null for a vanilla ({@code minecraft:}) frame: see {@link #vanillaTexturePath}.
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

    /** The assets path of a vanilla frame texture ({@code minecraft:name} -> {@code assets/minecraft/textures/particle/name.png}). */
    public static String vanillaTexturePath(String ref) {
        String name = ref.startsWith("minecraft:") ? ref.substring("minecraft:".length()) : ref;
        return "assets/minecraft/textures/particle/" + name + ".png";
    }

    /** Ticks per frame for an animated carrier of {@code frames} frames (at least 1). */
    public static int frametime(int frames) {
        return Math.max(1, (int) Math.round(DEFAULT_LIFETIME_TICKS / (double) Math.max(1, frames)));
    }

    /** The {@code .mcmeta} of a vertical strip of square-or-not frames: each frame is {@code width x height}. */
    public static String stripMeta(int width, int height, int frametime) {
        return "{\n  \"animation\": {\n    \"width\": " + width + ",\n    \"height\": " + height
                + ",\n    \"frametime\": " + frametime + ",\n    \"interpolate\": false\n  }\n}\n";
    }

    /** A stacked strip: the PNG and its {@code .mcmeta}. */
    public record Strip(byte[] png, String mcmeta) {
    }

    /**
     * The frames stacked top to bottom, in order, as one strip. Null when a frame does not decode or the frames
     * differ in size (a strip needs one frame size).
     */
    public static Strip strip(List<byte[]> framePngs) throws IOException {
        List<BufferedImage> frames = new ArrayList<>();
        for (byte[] png : framePngs) {
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(png));
            if (img == null) {
                return null;
            }
            frames.add(img);
        }
        if (frames.isEmpty()) {
            return null;
        }
        int w = frames.get(0).getWidth();
        int h = frames.get(0).getHeight();
        for (BufferedImage img : frames) {
            if (img.getWidth() != w || img.getHeight() != h) {
                return null;
            }
        }
        BufferedImage out = new BufferedImage(w, h * frames.size(), BufferedImage.TYPE_INT_ARGB);
        for (int i = 0; i < frames.size(); i++) {
            int[] px = frames.get(i).getRGB(0, 0, w, h, null, 0, w);
            out.setRGB(0, i * h, w, h, px, 0, w);
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ImageIO.write(out, "png", bytes);
        return new Strip(bytes.toByteArray(), stripMeta(w, h, frametime(frames.size())));
    }

    /** The mod's own frame refs of a particle (the vanilla ones are not carried), in order. */
    static List<String> modFrameRefs(List<String> frames) {
        List<String> out = new ArrayList<>();
        for (String f : frames) {
            if (frameTexturePath(f) != null) {
                out.add(f);
            }
        }
        return out;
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
     * The routes of every particle the jars define, written into {@code entries} (the pack's path -> bytes map)
     * for the item carriers. A jar that defines a particle id already seen keeps the first one (jars sorted by file
     * name, so the build is deterministic). A frame texture missing from its jar is a warning and the particle has
     * no route. Particles with no route (no sprite, or an alias that cannot be drawn) are not in the result.
     */
    public static Map<String, Route> emit(List<Path> jars, TreeMap<String, byte[]> entries, List<String> warnings)
            throws IOException {
        TreeMap<String, Route> out = new TreeMap<>();
        List<Path> sorted = sortedJars(jars);
        for (Path jar : sorted) {
            if (!Files.isRegularFile(jar)) {
                continue;
            }
            try (ZipFile zip = new ZipFile(jar.toFile())) {
                for (String name : zip.stream().map(ZipEntry::getName).sorted().toList()) {
                    String id = particleIdOf(name);
                    if (id == null || out.containsKey(id)) {
                        continue;
                    }
                    Sprite sprite = describe(id, new String(read(zip, zip.getEntry(name)), StandardCharsets.UTF_8));
                    Alias alias = ALIASES.get(id);
                    if (alias != null && alias.vanilla() != null) {
                        out.put(id, new Route(Type.VANILLA, alias.vanilla(), alias.data()));
                        continue;
                    }
                    if (alias != null) {
                        // an alias no vanilla type draws: the vanilla sprite it names is carried as an item model
                        byte[] png = sprite.frames().isEmpty() ? null
                                : findInJars(sorted, vanillaTexturePath(sprite.frames().get(0)));
                        if (png == null) {
                            warnings.add("particle " + id + ": no vanilla sprite to carry (the build has no assets jar)");
                            continue;
                        }
                        writeCarrier(entries, id, png);
                        out.put(id, new Route(Type.ITEM, itemModelKey(id), NO_DATA));
                        continue;
                    }
                    if (sprite.kind() != Kind.MOD_SPRITE) {
                        continue;
                    }
                    String png = frameTexturePath(sprite.carrierTexture());
                    ZipEntry frame = zip.getEntry(png);
                    if (frame == null) {
                        warnings.add("particle " + id + ": frame " + png + " is not in " + jar.getFileName());
                        continue;
                    }
                    ZipEntry meta = zip.getEntry(png + ".mcmeta");
                    if (meta != null) {
                        // the mod already ships an animated strip (its own .mcmeta): carry it as it is
                        writeCarrier(entries, id, read(zip, frame));
                        entries.put(texturePath(id) + ".mcmeta", read(zip, meta));
                    } else {
                        Strip strip = animatedStrip(zip, id, modFrameRefs(sprite.frames()), warnings);
                        if (strip != null) {
                            writeCarrier(entries, id, strip.png());
                            entries.put(texturePath(id) + ".mcmeta", strip.mcmeta().getBytes(StandardCharsets.UTF_8));
                        } else {
                            writeCarrier(entries, id, read(zip, frame));
                        }
                    }
                    out.put(id, new Route(Type.ITEM, itemModelKey(id), NO_DATA));
                }
            }
        }
        return out;
    }

    /**
     * All of a particle's frames from one jar as a strip, or null (a single frame, a missing frame, or frames
     * that do not stack): the carrier then shows frame 0, and a warning says why when frames were lost.
     */
    private static Strip animatedStrip(ZipFile zip, String id, List<String> refs, List<String> warnings)
            throws IOException {
        if (refs.size() < 2) {
            return null;
        }
        List<byte[]> pngs = new ArrayList<>();
        for (String ref : refs) {
            ZipEntry e = zip.getEntry(frameTexturePath(ref));
            if (e == null) {
                warnings.add("particle " + id + ": animated frame " + ref + " is missing; carrying frame 0");
                return null;
            }
            pngs.add(read(zip, e));
        }
        Strip strip = strip(pngs);
        if (strip == null) {
            warnings.add("particle " + id + ": frames do not stack into one strip; carrying frame 0");
        }
        return strip;
    }

    /** The three files of one item carrier: the texture, the model and the items def. */
    private static void writeCarrier(TreeMap<String, byte[]> entries, String id, byte[] texture) {
        entries.put(texturePath(id), texture);
        entries.put(modelPath(id), modelJson(id).getBytes(StandardCharsets.UTF_8));
        entries.put(itemDefPath(id), itemDef(id).getBytes(StandardCharsets.UTF_8));
    }

    private static List<Path> sortedJars(List<Path> jars) {
        List<Path> sorted = new ArrayList<>(jars);
        Collections.sort(sorted, (a, b) -> a.getFileName().toString().compareTo(b.getFileName().toString()));
        return sorted;
    }

    /** The bytes of an entry in the first jar (in the given order) that has it, or null. */
    private static byte[] findInJars(List<Path> jars, String name) throws IOException {
        for (Path jar : jars) {
            if (!Files.isRegularFile(jar)) {
                continue;
            }
            try (ZipFile zip = new ZipFile(jar.toFile())) {
                ZipEntry e = zip.getEntry(name);
                if (e != null) {
                    return read(zip, e);
                }
            }
        }
        return null;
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

    /** The index text: a header, then one {@code moddedId TAB type TAB target TAB data} row per route, sorted. */
    public static String indexText(Map<String, Route> routes) {
        StringBuilder sb = new StringBuilder(INDEX_HEADER);
        for (Map.Entry<String, Route> e : new TreeMap<>(routes).entrySet()) {
            Route r = e.getValue();
            sb.append(e.getKey()).append('\t').append(r.type()).append('\t').append(r.target()).append('\t')
                    .append(r.data() == null ? NO_DATA : r.data()).append('\n');
        }
        return sb.toString();
    }

    /** The index read back; a comment or a malformed row is skipped. */
    public static Map<String, Route> parseIndex(String text) {
        TreeMap<String, Route> out = new TreeMap<>();
        for (String line : text.split("\n")) {
            String t = line.trim();
            if (t.isEmpty() || t.startsWith("#")) {
                continue;
            }
            String[] cols = t.split("\t", -1);
            if (cols.length != 4 || !isParticleId(cols[0])) {
                continue;
            }
            if (cols[1].equals("ITEM") && cols[2].equals(itemModelKey(cols[0]))) {
                out.put(cols[0], new Route(Type.ITEM, cols[2], NO_DATA));
            } else if (cols[1].equals("VANILLA") && cols[2].startsWith("minecraft:") && !cols[3].isEmpty()) {
                out.put(cols[0], new Route(Type.VANILLA, cols[2], cols[3].equals(NO_DATA) ? null : cols[3]));
            }
        }
        return out;
    }

    /** The index the last pack build wrote, or an empty map when the file is absent. */
    public static Map<String, Route> readIndex(Path f2vDir) throws IOException {
        Path file = f2vDir.resolve(INDEX);
        if (!Files.isRegularFile(file)) {
            return Map.of();
        }
        return parseIndex(Files.readString(file, StandardCharsets.UTF_8));
    }

    /** Self-test of the pure parts and of {@link #emit} over temporary jars. Returns true when all pass. */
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
        check(fails, frameTexturePath("minecraft:flame") == null, "vanilla frame has no mod texture path");
        check(fails, "assets/minecraft/textures/particle/generic_0.png".equals(vanillaTexturePath("minecraft:generic_0")),
                "vanilla frame texture path");
        check(fails, classify(List.of("minecraft:flame")) == Kind.VANILLA_ALIAS, "all vanilla frames: alias");
        check(fails, classify(List.of()) == Kind.NO_SPRITE, "no frames: no sprite");
        check(fails, classify(List.of("minecraft:generic_0", "ae2:energy")) == Kind.MOD_SPRITE, "one mod frame: sprite");
        check(fails, describe("ae2:energy_fx", "{\"textures\":[\"ae2:energy\"]}").carrierTexture().equals("ae2:energy"),
                "carrier texture is the first mod frame");
        check(fails, particleIdOf("assets/create/particles/steam_jet.json").equals("create:steam_jet"), "particle id of an entry");
        check(fails, particleIdOf("assets/create/textures/particle/steam_jet_0.png") == null, "a texture is no particle");
        check(fails, particleIdOf("assets/create/particles/sub/dir.json").equals("create:sub/dir"), "nested particle path");
        check(fails, !isParticleId("Create:Steam") && isParticleId("create:steam_jet"), "particle id shape");
        check(fails, ALIASES.size() == 14, "fourteen vanilla aliases");
        check(fails, ALIASES.values().stream().allMatch(a -> a.vanilla() == null || a.vanilla().startsWith("minecraft:")),
                "alias targets are vanilla ids");
        Map<String, Route> routes = Map.of(
                "create:steam_jet", new Route(Type.ITEM, itemModelKey("create:steam_jet"), NO_DATA),
                "mekanism:radiation", new Route(Type.VANILLA, "minecraft:dust", "dust,33a852,1.0"));
        check(fails, parseIndex(indexText(routes)).equals(routes), "index round trip");
        check(fails, parseIndex("create:x\tITEM\tvanilla:thing\t-\n").isEmpty(), "an ITEM row with a foreign key is skipped");
        check(fails, parseIndex("create:x\tVANILLA\tminecraft:flame\n").isEmpty(), "a short row is skipped");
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
                put(zos, "assets/fakemod/particles/anim.json", "{\"textures\":[\"fakemod:anim_a\",\"fakemod:anim_b\",\"fakemod:anim_c\"]}");
                put(zos, "assets/fakemod/textures/particle/anim_a.png", png2x2(0xFFFF0000));
                put(zos, "assets/fakemod/textures/particle/anim_b.png", png2x2(0xFF00FF00));
                put(zos, "assets/fakemod/textures/particle/anim_c.png", png2x2(0xFF0000FF));
                put(zos, "assets/fakemod/particles/lost.json", "{\"textures\":[\"fakemod:missing\"]}");
                put(zos, "assets/fakemod/particles/void.json", "{\"textures\":[]}");
                put(zos, "assets/fakemod/particles/strip.json", "{\"textures\":[\"fakemod:strip\"]}");
                put(zos, "assets/fakemod/textures/particle/strip.png", "STRIP");
                put(zos, "assets/fakemod/textures/particle/strip.png.mcmeta", "{\"animation\":{}}");
                // real ids the alias table names: a vanilla type (create:air), and a carried vanilla sprite (ae2)
                put(zos, "assets/create/particles/air.json", "{\"textures\":[\"minecraft:generic_7\",\"minecraft:generic_6\"]}");
                put(zos, "assets/ae2/particles/lightning_fx.json", "{\"textures\":[\"minecraft:generic_0\"]}");
            }
            Path vanilla = dir.resolve("client.jar");
            try (var zos = new java.util.zip.ZipOutputStream(Files.newOutputStream(vanilla))) {
                put(zos, "assets/minecraft/textures/particle/generic_0.png", "GENERIC0");
            }
            TreeMap<String, byte[]> entries = new TreeMap<>();
            List<String> warnings = new ArrayList<>();
            Map<String, Route> routes = emit(List.of(jar, vanilla), entries, warnings);
            check(fails, routes.keySet().equals(java.util.Set.of("fakemod:spark", "fakemod:strip", "fakemod:anim",
                    "create:air", "ae2:lightning_fx")), "emit routes the mod sprites, the aliases and the carried vanilla sprite");
            check(fails, routes.get("create:air").equals(new Route(Type.VANILLA, "minecraft:cloud", null)),
                    "an alias routes to its vanilla type");
            check(fails, routes.get("ae2:lightning_fx").type() == Type.ITEM
                    && new String(entries.get(texturePath("ae2:lightning_fx")), StandardCharsets.UTF_8).equals("GENERIC0"),
                    "a carried vanilla sprite is copied into the carrier texture");
            check(fails, entries.containsKey("assets/c-imagine/textures/item/_particle/fakemod/spark.png")
                    && !entries.containsKey("assets/c-imagine/textures/item/_particle/fakemod/spark_1.png"),
                    "frames that do not decode fall back to frame 0 (no strip)");
            check(fails, warnings.stream().anyMatch(w -> w.startsWith("particle fakemod:spark: frames do not stack")),
                    "a non-decoding animation is warned about");
            byte[] stripPng = entries.get("assets/c-imagine/textures/item/_particle/fakemod/anim.png");
            check(fails, stripPng != null, "a decodable animation is carried as one strip");
            try {
                java.awt.image.BufferedImage img = stripPng == null ? null
                        : ImageIO.read(new ByteArrayInputStream(stripPng));
                check(fails, img != null && img.getWidth() == 2 && img.getHeight() == 6,
                        "three 2x2 frames stack to a 2x6 strip");
                check(fails, img != null && img.getRGB(0, 0) == img.getRGB(1, 1) && img.getRGB(0, 2) != img.getRGB(0, 0)
                        && img.getRGB(0, 4) != img.getRGB(0, 2), "the frames stack in order, top to bottom");
            } catch (IOException e) {
                fails.add("strip does not decode: " + e);
            }
            check(fails, new String(entries.get("assets/c-imagine/textures/item/_particle/fakemod/anim.png.mcmeta"),
                    StandardCharsets.UTF_8).contains("\"frametime\": " + frametime(3))
                    && frametime(3) == 7, "the strip's mcmeta carries the frame time for three frames");
            check(fails, entries.containsKey("assets/c-imagine/textures/item/_particle/fakemod/strip.png.mcmeta"),
                    "emit copies the mcmeta of an animated strip");
            check(fails, entries.containsKey("assets/c-imagine/models/_particle/fakemod/strip.json")
                    && entries.containsKey("assets/c-imagine/items/_particle/fakemod/strip.json"),
                    "emit writes the model and the items def");
            check(fails, warnings.stream().anyMatch(w -> w.startsWith("particle fakemod:lost:")),
                    "a missing frame is warned about");
            check(fails, warnings.size() == 2, "the missing frame and the non-stacking spark are the two warnings");
        } finally {
            Files.walk(dir).sorted(Collections.reverseOrder()).forEach(p -> p.toFile().delete());
        }
    }

    private static byte[] png2x2(int argb) throws IOException {
        BufferedImage img = new BufferedImage(2, 2, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 2; y++) {
            for (int x = 0; x < 2; x++) {
                img.setRGB(x, y, argb);
            }
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ImageIO.write(img, "png", bytes);
        return bytes.toByteArray();
    }

    private static void put(java.util.zip.ZipOutputStream zos, String name, String body) throws IOException {
        put(zos, name, body.getBytes(StandardCharsets.UTF_8));
    }

    private static void put(java.util.zip.ZipOutputStream zos, String name, byte[] body) throws IOException {
        zos.putNextEntry(new ZipEntry(name));
        zos.write(body);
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
