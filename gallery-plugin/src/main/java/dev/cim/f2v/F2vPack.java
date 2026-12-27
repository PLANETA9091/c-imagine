package dev.cim.f2v;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * F2V 2.0 visual pack builder (26.3 surface).
 *
 * <p>Turns modded item content (models + textures riding the mod jars in
 * {@code mods/}) into a vanilla 26.3 resource pack so a STOCK client renders
 * modded items identically to a modded client — the F2F v1 idea
 * (ItemsAdder/Oraxen-style {@code custom_model_data} hooks) expressed through
 * the new registry-based {@code items/} definition system instead of legacy
 * {@code models/item} overrides.
 *
 * <p>Every emitted shape is measured from the 26.3 client jar
 * (docs/runtime-analysis/f2v2-pack-synthesis-26-3.md):
 * <ul>
 *   <li>{@code pack.mcmeta} — {@code min_format}/{@code max_format} pairs,
 *       resource 97.1 (client {@code version.json}); legacy
 *       {@code pack_format} kept for parser tolerance (DFU ignores unknown
 *       keys);</li>
 *   <li>{@code assets/<host>/items/<host>.json} —
 *       {@code range_dispatch} over the {@code minecraft:custom_model_data}
 *       property (bytecode-proven optional {@code index} field, default 0),
 *       vanilla def preserved as the {@code fallback} branch;</li>
 *   <li>{@code custom_model_data} is referenced by ZERO vanilla defs — the
 *       hook is free;</li>
 *   <li>item textures under {@code textures/item/} or {@code textures/block/}
 *       of ANY namespace are auto-atlased by the vanilla
 *       {@code atlases/items.json} directory source — no atlas merge needed.</li>
 * </ul>
 *
 * <p>v1 constraints (deliberate, documented):
 * <ul>
 *   <li>manifest-driven mappings only ({@code visual-items.tsv}) — no
 *       auto-assign sweep over all mod jars (JEI-scale asset trees would
 *       bloat the pack);</li>
 *   <li>hosts must be simple vanilla items ({@code minecraft:model} defs) —
 *       the fallback branch is a plain model ref back to the host's own
 *       model, which is only correct for flat item defs;</li>
 *   <li>referenced textures outside {@code textures/item|block/} use explicit
 *       single sources appended to the block and item atlas stacks.</li>
 * </ul>
 *
 * <p>The zip is built deterministically (sorted entries, fixed timestamps,
 * fixed deflate level) so the sha1 is stable across builds — the CI
 * pre-boot build and the plugin's boot-time rebuild must agree, and the
 * server properties carry that sha1.
 */
public final class F2vPack {

    /** One manifest row: modded item id -> host vanilla item + CMD float. */
    public record VisualItem(String moddedId, String hostItem, float cmd,
                             String selectValue) {
        /** Float-dispatch row (range_dispatch on custom_model_data.floats). */
        public boolean isFloatDispatch() {
            return selectValue == null || selectValue.isBlank();
        }
    }

    /**
     * The item channel's tally for the build log: manifest rows that resolved to a model,
     * mod items allocated a definition of their own (no manifest row), and the candidates
     * or rows that found no model in any jar.
     */
    public record ItemTally(int manifest, int allocated, int failed) {
        public int resolved() {
            return manifest + allocated;
        }
    }

    /** Build outcome: resolved rows, sha1 hex, emitted entry count, warnings, item tally. */
    public record Result(List<VisualItem> items, List<VisualBlock> blocks,
                         String sha1, int entryCount, List<String> warnings,
                         List<GalleryPack.Resolved> gallery,
                         List<String[]> placeholders, ItemTally tally) {
    }

    /**
     * One FLUID TEXTURE row (round 2): the still texture a mod ships for a
     * fluid, synthesized into a flat item model on the 400000+i CMD space.
     * The plugin's fluid replay resolves the fluid walk's texture-model
     * rows through this manifest (fluidId -> cmd).
     */
    public record FluidTexture(String fluidId, float cmd, String modelRef) {
    }

    /** One FLUID CUBE row (14-cd): the ours leg's visible surface for the
     * fluid walk's channel=block SOURCE rows — a 14/16-tall box model on the
     * 410000+i CMD space carrying the fluid's still surface (a real texture
     * frame, or the calibrated flat color for the modded chemicals whose
     * appearance is code-tinted). The truth leg renders the real liquid; the
     * cube replays the same block space (the glass case frames both). */
    public record FluidCube(String fluidId, float cmd, String modelRef) {
    }

    /** fluid id derivation from the texture file name: strip .png, then a
     *  trailing {@code _still} or {@code _flow} — the SAME convention the
     *  scene-mod walk probes (both sides agree by construction). */
    static String fluidIdFromTexture(String ns, String fileName) {
        String name = fileName.endsWith(".png")
                ? fileName.substring(0, fileName.length() - 4) : fileName;
        if (name.endsWith("_still")) {
            name = name.substring(0, name.length() - "_still".length());
        } else if (name.endsWith("_flow")) {
            name = name.substring(0, name.length() - "_flow".length());
        }
        return ns + ":" + name;
    }

    /**
     * Scan the jars for still fluid textures and emit the synthesized
     * sprite models + the copied textures into the pack. Deterministic
     * (sorted keys, first jar wins per path). The minecraft namespace is
     * SKIPPED by construction: every vanilla fluid has a legacy block, so
     * surface (a) covers it and the texture channel never triggers — the
     * scan only feeds modded fluids.
     */
    static List<FluidTexture> scanFluidTextures(List<Path> jars,
                                                TreeMap<String, byte[]> entries,
                                                List<String> warnings) throws IOException {
        java.util.TreeSet<String> paths = new java.util.TreeSet<>();
        for (Path jar : jars) {
            try (ZipFile zf = new ZipFile(jar.toFile())) {
                java.util.Enumeration<? extends ZipEntry> en = zf.entries();
                while (en.hasMoreElements()) {
                    ZipEntry e = en.nextElement();
                    String n = e.getName();
                    if (e.isDirectory() || !n.startsWith("assets/") || !n.endsWith(".png")) {
                        continue;
                    }
                    String rest = n.substring("assets/".length());
                    int slash = rest.indexOf('/');
                    if (slash <= 0) {
                        continue;
                    }
                    String ns = rest.substring(0, slash);
                    if (ns.equals("minecraft")) {
                        continue;
                    }
                    String file = rest.substring(slash + 1);
                    // 14-cd the scan conventions widened: create ships
                    // textures/fluid/<p>_still.png, biomesoplenty ships
                    // textures/block/<p>_still.png, mekanism ships
                    // textures/liquid/<p>.png (the tinted chemical canvas —
                    // the color table overrides those ids below). The
                    // _still suffix keys the LIQUID surface textures; other
                    // block textures stay out.
                    boolean fluidPath = file.startsWith("textures/fluid/")
                            || (file.startsWith("textures/block/")
                                && file.endsWith("_still.png"))
                            || file.startsWith("textures/liquid/");
                    if (!fluidPath) {
                        continue;
                    }
                    paths.add(ns + ":" + file);
                    boolean animatedStrip = false;
                    int frames = 1;
                    // 14-dz2 THE FLUID ANIMATED RECEIPT: the still strips are
                    // animated (the 14-cf crop ships frame 0) and the fluid
                    // joins read the animation tsv (the 14-dx-f law) — but
                    // the fluid scan never recorded, so the bop/create/
                    // mekanism free-running-clock reds (liquid_null 439702
                    // on run 43395239790: above the gate this boot, 166594
                    // below it the boot before — the frame phase, not
                    // fidelity) stayed gated. A sibling .mcmeta IS the
                    // animation proof (zero pixel heuristics); the frame
                    // count rides the strip's own layout (16px frames).
                    try {
                        if (zf.getEntry(n + ".mcmeta") != null) {
                            java.awt.image.BufferedImage strip = javax.imageio.ImageIO.read(
                                    new java.io.ByteArrayInputStream(zf.getInputStream(e).readAllBytes()));
                            if (strip != null) {
                                int across = strip.getWidth() / 16;
                                int down = strip.getHeight() / 16;
                                frames = Math.max(across, down);
                                animatedStrip = frames >= 2;
                            }
                        }
                    } catch (Exception badStrip) {
                        animatedStrip = false; // an unreadable strip keeps the silent crop
                    }
                    if (!entries.containsKey(n)) {
                        // 14-cf: the strip NEVER enters the atlas raw. The
                        // still textures are animated strips (16xN: the
                        // mekanism liquid canvas 16x512, the create fluids
                        // 16x320) — hosting the raw strip grew the atlas
                        // layout and the mip generation bled the neighbours'
                        // pixels into the high-frequency faces (measured on
                        // run #238: the ae2 chiseled quartz pages, solid
                        // green on #231, corrupted into per-pixel RGB noise
                        // across 162 cells the moment the 16x512 canvases
                        // joined the atlas). The hosted sprite = the static
                        // 16x16 frame 0 under the SAME sprite id — the
                        // deterministic surface, the atlas keeps its size.
                        entries.put(n, stillFramePng(zf.getInputStream(e).readAllBytes()));
                    }
                    if (animatedStrip) {
                        String fluidId = fluidIdFromTexture(
                                ns, file.substring(file.lastIndexOf('/') + 1));
                        GalleryPack.recordAnimatedState(fluidId, frames);
                        // 14-e116 THE FLOWING-VARIANT LAW: the join's manifest
                        // rows carry the REGISTRY state id — the flowing
                        // variants read "flowing_" + the still's name
                        // (mekanism:flowing_sulfur_dioxide vs the recorded
                        // "mekanism:sulfur_dioxide"), so the 14-e16 bare-id
                        // match missed the whole flowing family and the
                        // flowing rows red-gated forever (the 525 read:
                        // 24 flowing REDs, ae 603K-930K, while every still
                        // row demoted to ANIMATED — the same free-running
                        // clock, the 14-bw law "animated by construction").
                        // The alias rides the SAME mcmeta proof (the fluid's
                        // animation exists; the flowing variant samples the
                        // same per-tick clock), no pixel heuristics; where a
                        // dedicated _flow strip is scanned, its own frame
                        // count merges max over this proxy.
                        String base = fluidId.substring(fluidId.indexOf(':') + 1);
                        GalleryPack.recordAnimatedState(ns + ":flowing_" + base, frames);
                    }
                }
            }
        }
        List<FluidTexture> out = new ArrayList<>();
        int i = 0;
        for (String key : paths) {
            String ns = key.substring(0, key.indexOf(':'));
            String file = key.substring(key.indexOf(':') + 1);   // textures/<dir>/<name>.png
            String rest2 = file.substring("textures/".length()); // <dir>/<name>.png
            int slash2 = rest2.indexOf('/');
            String dir = rest2.substring(0, slash2);             // fluid | block | liquid
            String base = rest2.substring(slash2 + 1);           // <name>.png
            String sprite = base.substring(0, base.length() - 4); // <name> (no .png)
            // Model identifiers are relative to models/: native
            // FileToIdConverter prepends that directory during lookup.
            String modelPath = "assets/c-imagine/models/fluid/f" + i + ".json";
            if (entries.containsKey(modelPath)) {
                continue;
            }
            // the texture ref keeps the file's OWN directory (fluid/, block/,
            // liquid/ — the hosted path mirrors the jar path verbatim)
            String texRef = ns + ":" + dir + "/" + sprite;
            String json = "{\"parent\": \"minecraft:item/generated\", "
                    + "\"textures\": {\"layer0\": \"" + texRef + "\"}}";
            entries.put(modelPath, json.getBytes(StandardCharsets.UTF_8));
            out.add(new FluidTexture(fluidIdFromTexture(ns, base),
                    400000f + i, "c-imagine:fluid/f" + i));
            i++;
        }
        return out;
    }

    /** The static 16x16 frame-0 crop of a still-texture strip, re-encoded:
     *  the atlas-safe hosting of the fluid sprites (14-cf — the raw strips
     *  grew the atlas and bled the neighbours, see the scan comment). */
    private static byte[] stillFramePng(byte[] raw) throws IOException {
        try {
            java.awt.image.BufferedImage img = javax.imageio.ImageIO.read(
                    new java.io.ByteArrayInputStream(raw));
            if (img == null) {
                return raw;
            }
            int w = Math.min(16, img.getWidth());
            int h = Math.min(16, img.getHeight());
            java.awt.image.BufferedImage frame = new java.awt.image.BufferedImage(
                    w, h, java.awt.image.BufferedImage.TYPE_INT_ARGB);
            java.awt.Graphics2D g = frame.createGraphics();
            g.drawImage(img, 0, 0, w, h, 0, 0, w, h, null);
            g.dispose();
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            javax.imageio.ImageIO.write(frame, "png", bos);
            return bos.toByteArray();
        } catch (Exception bad) {
            return raw; // an unreadable png keeps its bytes (the loader will name it)
        }
    }

    // ---- 15-e98 THE PARTICLE ADOPT SURFACE (the billboards) ----------------

    /**
     * One PARTICLE-BILLBOARD row (15-e98): an OWN-TEXTURE-BILLBOARD family
     * of the adopt surface's route ledger, served as a REAL camera-facing
     * quad of the family's OWN captured sprite. The frame-0 sprite rides
     * the pack byte-exact (the sha256 receipt re-verified at build time —
     * unverified bytes never ship) and the replay spawns the display at the
     * cell (billboard CENTER — the vanilla particle render law: every
     * particle IS a camera-facing quad of its sprite; the MOTION gap stays
     * the named gap, the 14-dr law, judged by the orbit shots, never a
     * pixel gate). The own-cmd law: the 420000+i space, above the fluid
     * texture (400000+i) and cube (410000+i) spaces.
     */
    public record ParticleBillboard(String moddedId, String frame0, float cmd,
                                    String modelRef) {
    }

    /** The loaded adopt wiring table (the verified OWN-TEXTURE-BILLBOARD
     * rows: id, frame0 sprite, frame0 sha256, host sprites csv, host
     * sha256s csv). */
    private static volatile List<String[]> particleBillboardTable = List.of();
    private static volatile List<String> particleBillboardWarnings = List.of();

    /** The adopt table's load paths, in order: the repo checkout's
     *  scripts/f2v/dig/ (the wiring leg's committed emit) then the pack dir
     *  (the CLI's carry — the boot's load path, where scripts/ may not
     *  sit). The beanim two-path law verbatim. The e99 table supersedes
     *  the e98 one (the 16 verified rows verbatim + the sugar row). */
    public static List<String> loadParticleBillboardTable(Path repoDigDir,
                                                          Path outDir) {
        List<String> tried = new ArrayList<>();
        for (Path p : new Path[]{repoDigDir, outDir}) {
            if (p == null) {
                continue;
            }
            Path tsv = p.resolve("particle-adopt-wiring-e99.tsv");
            tried.add(tsv.toString());
            if (Files.isRegularFile(tsv)) {
                try {
                    loadParticleBillboardTableFile(tsv);
                    return tried;
                } catch (IOException e) {
                    particleBillboardWarnings = List.of(
                            "pbillboard: adopt table read failed: " + tsv + ": " + e);
                    return tried;
                }
            }
        }
        particleBillboardWarnings = List.of();
        particleBillboardTable = List.of();
        return tried;
    }

    /** The loader's own warnings (empty when the load was clean or absent). */
    public static List<String> particleBillboardWarnings() {
        return particleBillboardWarnings;
    }

    /** True when an adopt table loaded (the pack pass's gate). */
    public static boolean hasParticleBillboardTable() {
        return !particleBillboardTable.isEmpty();
    }

    /** The loaded table's copy into the pack dir (the boot's own load path). */
    public static void copyParticleBillboardTable(Path target) throws IOException {
        // the table reloads from its source on copy (the loader keeps no
        // path state; the two-path law's caller knows the loaded file)
        List<String[]> t = particleBillboardTable;
        if (t.isEmpty()) {
            return;
        }
        writeParticleBillboardTable(target, t);
    }

    // ---- 15-e99 THE NULL-LOOK ROUTE TABLE (the render-class decompile's
    // own evidence): modded_id TAB evidence. The plugin consults it BEFORE
    // the mapping — a listed id sends NO packet (the family's own look at
    // the probe's zero-fill spec is NOTHING; the .subs ledger records the
    // route row; the stream join's MISSING row is the named evidence).

    /** The loaded null-look table (id, evidence rows). */
    private static volatile List<String[]> particleNulllookTable = List.of();

    /** The null-look table's load paths: the same two-path law (the dig
     *  dir's committed emit first, the pack dir's carried copy second). */
    public static List<String> loadParticleNulllookTable(Path repoDigDir,
                                                         Path outDir) {
        List<String> tried = new ArrayList<>();
        for (Path p : new Path[]{repoDigDir, outDir}) {
            if (p == null) {
                continue;
            }
            Path tsv = p.resolve("particle-nulllook-e99.tsv");
            tried.add(tsv.toString());
            if (Files.isRegularFile(tsv)) {
                try {
                    List<String[]> parsed = new ArrayList<>();
                    for (String line : Files.readAllLines(tsv,
                            StandardCharsets.UTF_8)) {
                        if (line.isEmpty() || line.startsWith("#")) {
                            continue;
                        }
                        String[] c = line.split("\t", 2);
                        if (c.length < 2 || c[0].isBlank()) {
                            continue;
                        }
                        parsed.add(new String[]{c[0], c[1]});
                    }
                    particleNulllookTable = parsed;
                    return tried;
                } catch (IOException e) {
                    particleNulllookTable = List.of();
                    return tried;
                }
            }
        }
        particleNulllookTable = List.of();
        return tried;
    }

    /** True when a null-look table loaded (the pack emit's gate). */
    public static boolean hasParticleNulllookTable() {
        return !particleNulllookTable.isEmpty();
    }

    /** The loaded table's copy into the pack dir (the carry law). */
    public static void copyParticleNulllookTable(Path target)
            throws IOException {
        List<String[]> t = particleNulllookTable;
        if (t.isEmpty()) {
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (String[] row : t) {
            sb.append(row[0]).append('\t').append(row[1]).append('\n');
        }
        Files.writeString(target, sb.toString(), StandardCharsets.UTF_8);
    }

    /** Read the null-look manifest (15-e99): the modded ids the replay
     *  serves with the honest absence (no packet). Absent file = an empty
     *  set (the route rides absent — the poof ledger's standing shape). */
    public static java.util.Set<String> readParticleNulllookManifest(Path tsv)
            throws IOException {
        if (!Files.isRegularFile(tsv)) {
            return java.util.Set.of();
        }
        java.util.Set<String> ids = new java.util.LinkedHashSet<>();
        for (String line : Files.readAllLines(tsv, StandardCharsets.UTF_8)) {
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            String[] c = line.split("\t", 2);
            if (c.length >= 1 && !c[0].isBlank()) {
                ids.add(c[0]);
            }
        }
        return java.util.Collections.unmodifiableSet(ids);
    }

    private static void writeParticleBillboardTable(Path target,
                                                    List<String[]> t) throws IOException {
        StringBuilder sb = new StringBuilder();
        for (String[] row : t) {
            sb.append(String.join("\t", row)).append('\n');
        }
        Files.writeString(target, sb.toString(), StandardCharsets.UTF_8);
    }

    static void loadParticleBillboardTableFile(Path tsv) throws IOException {
        List<String[]> parsed = new ArrayList<>();
        for (String line : Files.readAllLines(tsv, StandardCharsets.UTF_8)) {
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            String[] c = line.split("\t", -1);
            if (c.length < 5) {
                continue;
            }
            String[] shas = c[4].split(",");
            if (c[3].split(",").length != shas.length) {
                particleBillboardWarnings = List.of(
                        "pbillboard: row sprite/sha count mismatch: " + c[0]);
                continue;
            }
            parsed.add(new String[]{c[0], c[1], c[2], c[3], c[4]});
        }
        particleBillboardTable = parsed;
    }

    /**
     * 15-e98 THE PARTICLE-BILLBOARD PASS: for each verified adopt row,
     * extract every host sprite's PNG from the ladder jars (byte-exact,
     * sha256 re-verified against the wiring receipt — a mismatch DROPS the
     * row, the honest degradation, named), host the PNGs at their jar paths
     * (the mesh lane's hostSprite law — the hosted path mirrors the jar
     * path verbatim; particle frames are single-frame files, no strips, so
     * no crop law rides), and synthesize the frame-0 flat item model
     * (item/generated + layer0 — the fluid texture-model's own shape).
     * Deterministic (sorted rows, first jar wins per path). The absent
     * table = an empty list = a byte-identical build.
     */
    static List<ParticleBillboard> scanParticleBillboards(List<Path> jars,
                                                          TreeMap<String, byte[]> entries,
                                                          List<String> warnings) throws IOException {
        List<String[]> table = particleBillboardTable;
        if (table.isEmpty()) {
            return List.of();
        }
        // the jar path index (first jar wins per path — the fluid law)
        java.util.Map<String, Path> byPath = new java.util.HashMap<>();
        for (Path jar : jars) {
            try (ZipFile zf = new ZipFile(jar.toFile())) {
                java.util.Enumeration<? extends ZipEntry> en = zf.entries();
                while (en.hasMoreElements()) {
                    ZipEntry e = en.nextElement();
                    if (!e.isDirectory()) {
                        byPath.putIfAbsent(e.getName(), jar);
                    }
                }
            } catch (IOException openBad) {
                warnings.add("pbillboard: jar unreadable " + jar + ": " + openBad);
            }
        }
        List<ParticleBillboard> out = new ArrayList<>();
        int i = 0;
        for (String[] row : table) {
            String id = row[0];
            String frame0 = row[1];
            String[] sprites = row[3].split(",");
            String[] shas = row[4].split(",");
            String ns = id.split(":", 2)[0];
            // extract + verify every host sprite; a failure drops the row
            boolean ok = true;
            for (int s = 0; s < sprites.length && ok; s++) {
                String name = sprites[s].split(":", 2)[1];
                // 15-e99 the sprite-path generalization: a bare name rides
                // the particle dir (the e98 law unchanged); a path name
                // (contains '/') is the texture's OWN resource path under
                // textures/ — the TerrainParticle law's own source (the
                // BLOCK model's particle texture, e.g.
                // supplementaries:block/sugar). The hosted path mirrors
                // the jar path verbatim either way (the hostSprite law).
                String png = name.contains("/")
                        ? "assets/" + ns + "/textures/" + name + ".png"
                        : "assets/" + ns + "/textures/particle/" + name + ".png";
                Path jf = byPath.get(png);
                if (jf == null) {
                    warnings.add("pbillboard: " + id + " sprite PNG absent: "
                            + png + " — row dropped");
                    ok = false;
                    break;
                }
                byte[] blob;
                try (ZipFile zf = new ZipFile(jf.toFile())) {
                    ZipEntry e = zf.getEntry(png);
                    blob = e == null ? null : zf.getInputStream(e).readAllBytes();
                }
                if (blob == null) {
                    warnings.add("pbillboard: " + id + " sprite PNG absent: "
                            + png + " — row dropped");
                    ok = false;
                    break;
                }
                String sha = sha256Hex(blob);
                if (!sha.equalsIgnoreCase(shas[s])) {
                    warnings.add("pbillboard: " + id + " sprite sha256 mismatch "
                            + png + " (want " + shas[s] + ", got " + sha
                            + ") — row dropped");
                    ok = false;
                    break;
                }
                // the hostSprite law: the pack hosts the capture at the
                // jar's own path, byte-exact
                entries.putIfAbsent(png, blob);
            }
            if (!ok) {
                continue;
            }
            String fname = frame0.split(":", 2)[1];
            String texRef = fname.contains("/")
                    ? ns + ":" + fname
                    : ns + ":particle/" + fname;
            String modelPath = "assets/c-imagine/models/pbillboard/p" + i + ".json";
            if (entries.containsKey(modelPath)) {
                continue;
            }
            String json = "{\"parent\": \"minecraft:item/generated\", "
                    + "\"textures\": {\"layer0\": \"" + texRef + "\"}}";
            entries.put(modelPath, json.getBytes(StandardCharsets.UTF_8));
            out.add(new ParticleBillboard(id, frame0, 420000f + i,
                    "c-imagine:pbillboard/p" + i));
            warnings.add("pbillboard: " + id + " frame0=" + frame0
                    + " cmd=" + (420000f + i) + " sprites=" + sprites.length
                    + " (the sha256 receipts re-verified at build)");
            i++;
        }
        return out;
    }

    /** sha256 hex of a byte array (the receipt law). */
    private static String sha256Hex(byte[] blob) {
        try {
            java.security.MessageDigest md = java.security.MessageDigest
                    .getInstance("SHA-256");
            StringBuilder sb = new StringBuilder();
            for (byte b : md.digest(blob)) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    /** Read the particle-billboard manifest (15-e98): modded_id -> cmd.
     *  Absent file = an empty map (the billboard route rides absent — the
     *  honest backlog). */
    public static java.util.Map<String, Float> readParticleBillboardManifest(Path tsv)
            throws IOException {
        java.util.Map<String, Float> map = new java.util.HashMap<>();
        if (!Files.isRegularFile(tsv)) {
            return map;
        }
        for (String line : Files.readAllLines(tsv, StandardCharsets.UTF_8)) {
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            String[] c = line.split("\t");
            if (c.length >= 3) {
                try {
                    map.putIfAbsent(c[0], Float.parseFloat(c[2]));
                } catch (NumberFormatException nfe) {
                    // a malformed row keeps the manifest's other rows
                }
            }
        }
        return map;
    }

    /** Read the fluid-color manifest (14-cd): fluidId -> {r,g,b} 0..255.
     *  Absent file = an empty table (the chemical cube channel stays off —
     *  the pack stays byte-identical to today's build). */
    public static java.util.Map<String, int[]> readFluidColorTable(Path tsv)
            throws IOException {
        java.util.Map<String, int[]> map = new java.util.HashMap<>();
        if (!Files.isRegularFile(tsv)) {
            return map;
        }
        for (String line : Files.readAllLines(tsv, StandardCharsets.UTF_8)) {
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            String[] parts = line.split("\t");
            if (parts.length >= 4) {
                try {
                    map.putIfAbsent(parts[0].trim(), new int[]{
                            Integer.parseInt(parts[1].trim()),
                            Integer.parseInt(parts[2].trim()),
                            Integer.parseInt(parts[3].trim())});
                } catch (NumberFormatException nfe) {
                    // a malformed row is skipped, never fatal
                }
            }
        }
        return map;
    }

    /**
     * The 14-cd CUBE channel: for every walked fluid id (the modded
     * namespace fluids the manifests name) synthesize the 14/16 box model
     * the channel=block SOURCE rows replay through. Two texture sources:
     * <ul>
     *   <li>the color-table ids (the modded chemicals whose appearance is
     *       code-tinted — mekanism): a uniform 16x16 PNG of the calibrated
     *       color (the L1-optimal flat surface);</li>
     *   <li>everything else with a scanned still texture (create,
     *       biomesoplenty): the texture's STATIC frame 0 (16x16) — the
     *       animation phase is exactly what the legs cannot share, so the
     *       cube ships deterministic pixels.</li>
     * </ul>
     * Writes {@code visual-fluid-cubes.tsv} (fluidId -> cmd, the 410000+i
     * space) beside the flat manifest. Deterministic (sorted ids).
     */
    static List<FluidCube> synthesizeFluidCubes(java.util.Set<String> fluidIds,
                                                java.util.Map<String, int[]> colorTable,
                                                TreeMap<String, byte[]> entries,
                                                List<String> warnings,
                                                java.nio.file.Path sampledFaces,
                                                java.util.Map<String, String> sampledIndex) throws IOException {
        List<FluidCube> out = new ArrayList<>();
        int i = 0;
        for (String fluidId : new java.util.TreeSet<>(fluidIds)) {
            String texPath;
            String texRef = "c-imagine:fluidcube/"
                    + fluidId.replace(':', '_');
            int[] color = colorTable.get(fluidId);
            // 14-ea THE SAMPLED FACE: when the truth-measured surface sample
            // exists (fluidfaces/<id>.png, written by fluid-face-sample.py
            // from the truth leg's own fluid page shots), the cube's
            // south/north faces draw it — the truth renders the real fluid
            // through the translucent pipeline (the backdrop shows through)
            // and the opaque tinted canvas cannot reproduce that residual;
            // the head-on camera makes the south face L1-optimal by
            // construction. The remaining faces keep the shaded canvas.
            // A sampled face ALSO rescues a fluid whose still texture the
            // jar scan cannot host (supplementaries' code-tinted lumisene
            // rendered the ours cell EMPTY — the 723K ae red): the sampled
            // surface becomes the cube's whole texture set.
            // 14-ea THE SAMPLED FACE: when the truth-measured surface sample
            // exists (fluidfaces/<id>.png, written by fluid-face-sample.py
            // from the truth leg's own fluid page shots), the cube's
            // south/north faces draw it - the truth renders the real fluid
            // through the translucent pipeline (the backdrop shows through)
            // and the opaque tinted canvas cannot reproduce that residual;
            // the head-on camera makes the south face L1-optimal by
            // construction. The remaining faces keep the shaded canvas.
            // A sampled face ALSO rescues a fluid whose still texture the
            // jar scan cannot host (supplementaries' code-tinted lumisene
            // rendered the ours cell EMPTY - the 723K ae red): the sampled
            // surface becomes the cube's whole texture set.
            String faceTexRef = null;
            byte[] faceBytes = null;
            String facePath = null;
            String faceRel = sampledIndex.get(fluidId);
            if (faceRel != null) {
                // the index paths are relative to the OUT dir (the f2v dir),
                // not to the fluidfaces subdir
                java.nio.file.Path fp = sampledFaces.getParent() == null
                        ? sampledFaces.resolve(faceRel)
                        : sampledFaces.getParent().resolve(faceRel);
                if (java.nio.file.Files.isRegularFile(fp)) {
                    facePath = "assets/c-imagine/textures/fluidcube/"
                            + fluidId.replace(':', '_') + "_face.png";
                    faceBytes = java.nio.file.Files.readAllBytes(fp);
                    faceTexRef = "c-imagine:fluidcube/"
                            + fluidId.replace(':', '_') + "_face";
                }
            }
            if (color == null) {
                // the real still texture's static frame 0, re-hosted under
                // the cube namespace (the frame extraction keeps the cube
                // deterministic - the strip's later frames never enter)
                byte[] frame = stillFrameZero(entries, fluidId);
                if (frame == null) {
                    if (faceBytes == null) {
                        continue;
                    }
                    // no hostable still canvas: the sampled face IS the
                    // cube's texture (all faces draw it; the head-on crop
                    // sees only the south face anyway)
                    texPath = facePath;
                    entries.put(texPath, faceBytes);
                    texRef = faceTexRef;
                } else {
                    texPath = "assets/c-imagine/textures/fluidcube/"
                            + fluidId.replace(':', '_') + ".png";
                    entries.put(texPath, frame);
                }
            } else {
                // 14-ch THE SHADED SURFACE SET: the truth's liquid renders
                // through the chunk pipeline's DIRECTIONAL face shading (the
                // top 1.0, the north/south 0.8, the east/west 0.6, the
                // bottom 0.5) while the item_display pipeline renders the
                // model FLAT - the #250 measured the unshaded cube at ae
                // 246-421K against the 240K gate with IDENTICAL ae on the
                // run before the gate flip (the structure, not the pixels).
                // The shading bakes into four per-face textures; the model
                // picks them per face and the fit absorbs the rest.
                // 14-dm THE CANVAS SURFACE: the uniform flat fill measured
                // 249-484K against the pinned truth (the #310 chemical
                // giants' self_ae measured 0.6-4K - the truth surface is
                // STATIC once the 14-dl pin holds, and the flat fill's
                // residual is the canvas's spatial detail, not phase). The
                // mod's still canvas is hosted frame-0 under its own sprite
                // path (mekanism ships textures/liquid/liquid.png for the
                // chemicals, steam.png for steam; create/bop ship
                // _still.png), so the cube texture becomes the REAL canvas
                // pixels scaled per channel by (calibrated color / canvas
                // mean) - the L1-optimal tint is preserved as the scale, the
                // spatial detail survives, and truth (pinned frame 0 of the
                // same canvas, tinted by the mod's code) meets ours at the
                // pipeline gap. The uniform fill stays the fallback when no
                // canvas is hosted.
                String id = fluidId.replace(':', '_');
                byte[] canvas = canvasFrameZero(entries, fluidId);
                texPath = "assets/c-imagine/textures/fluidcube/" + id + ".png";
                if (!entries.containsKey(texPath)) {
                    entries.put(texPath, canvas != null
                            ? tintedCanvasPng(canvas, color)
                            : uniformPng(color[0], color[1], color[2]));
                }
                String nsPath = "assets/c-imagine/textures/fluidcube/" + id + "_ns.png";
                if (!entries.containsKey(nsPath)) {
                    int[] ns = shade(color, 0.8);
                    entries.put(nsPath, canvas != null
                            ? tintedCanvasPng(canvas, ns)
                            : uniformPng(ns[0], ns[1], ns[2]));
                }
                String ewPath = "assets/c-imagine/textures/fluidcube/" + id + "_ew.png";
                if (!entries.containsKey(ewPath)) {
                    int[] ew = shade(color, 0.6);
                    entries.put(ewPath, canvas != null
                            ? tintedCanvasPng(canvas, ew)
                            : uniformPng(ew[0], ew[1], ew[2]));
                }
                String bPath = "assets/c-imagine/textures/fluidcube/" + id + "_b.png";
                if (!entries.containsKey(bPath)) {
                    int[] bb = shade(color, 0.5);
                    entries.put(bPath, canvas != null
                            ? tintedCanvasPng(canvas, bb)
                            : uniformPng(bb[0], bb[1], bb[2]));
                }
            }
            if (faceTexRef != null) {
                entries.put(facePath, faceBytes);
            }
            // the 14/16 liquid surface box: the vanilla source block with a
            // non-fluid above renders its top at 14/16 — the sides show the
            // texture's lower 14 rows (uv v 2..16). Model and sprite ids
            // omit the models/ and textures/ archive roots, respectively.
            // 14-ch: the color-route faces carry the per-face shaded
            // textures (the item_display pipeline applies no directional
            // shade of its own — the #250 structure gap).
            String textures = color != null
                    ? "\"all\": \"" + texRef + "\", \"ns\": \"" + texRef + "_ns\", "
                      + "\"ew\": \"" + texRef + "_ew\", \"b\": \"" + texRef + "_b\""
                    : "\"all\": \"" + texRef + "\"";
            if (faceTexRef != null) {
                textures += ", \"face\": \"" + faceTexRef + "\"";
            }
            String sideTex = color != null ? "#ns" : "#all";
            String ewTex = color != null ? "#ew" : "#all";
            String downTex = color != null ? "#b" : "#all";
            String frontTex = faceTexRef != null ? "#face" : sideTex;
            String faces = "\"north\": {\"texture\": \"" + frontTex + "\", \"uv\": [0, 2, 16, 16]},"
                    + "\"south\": {\"texture\": \"" + frontTex + "\", \"uv\": [0, 2, 16, 16]},"
                    + "\"west\": {\"texture\": \"" + ewTex + "\", \"uv\": [0, 2, 16, 16]},"
                    + "\"east\": {\"texture\": \"" + ewTex + "\", \"uv\": [0, 2, 16, 16]},"
                    + "\"up\": {\"texture\": \"#all\", \"uv\": [0, 0, 16, 16]},"
                    + "\"down\": {\"texture\": \"" + downTex + "\", \"uv\": [0, 0, 16, 16]}";
            String modelPath = "assets/c-imagine/models/fluidcube/f" + i + ".json";
            if (entries.containsKey(modelPath)) {
                continue;
            }
            String json = "{\"parent\": \"minecraft:block/block\", "
                    + "\"textures\": {" + textures + "}, "
                    + "\"elements\": [{\"from\": [0, 0, 0], \"to\": [16, 14, 16], "
                    + "\"faces\": {" + faces + "}}]}";
            entries.put(modelPath, json.getBytes(StandardCharsets.UTF_8));
            out.add(new FluidCube(fluidId, 410000f + i,
                    "c-imagine:fluidcube/f" + i));
            i++;
        }
        return out;
    }

    /** The static frame texture for a fluid id: the scan already hosts the
     *  16x16 frame-0 crops under the jar paths (14-cf), so this just looks
     *  the id up among the hosted entries under the three scan conventions.
     *  Null when the id has no hosted still texture. */
    private static byte[] stillFrameZero(TreeMap<String, byte[]> entries,
                                         String fluidId) {
        int colon = fluidId.indexOf(':');
        if (colon <= 0) {
            return null;
        }
        String ns = fluidId.substring(0, colon);
        String name = fluidId.substring(colon + 1);
        for (String dir : new String[]{"fluid/", "block/", "liquid/"}) {
            for (String suffix : new String[]{"_still", ""}) {
                byte[] raw = entries.get("assets/" + ns + "/textures/" + dir
                        + name + suffix + ".png");
                if (raw != null) {
                    return raw;
                }
            }
        }
        return null;
    }

    /** The still canvas for a color-route fluid id: the direct-name lookups
     *  (the three scan conventions) first, then the mod's GENERIC liquid
     *  canvas — mekanism ships one shared textures/liquid/liquid.png that
     *  its chemical fluids render tinted by code (the 14-cd derivation's
     *  "generic gray canvas"; steam rides its own steam.png via the direct
     *  lookup). Null when neither exists. */
    private static byte[] canvasFrameZero(TreeMap<String, byte[]> entries,
                                          String fluidId) {
        byte[] direct = stillFrameZero(entries, fluidId);
        if (direct != null) {
            return direct;
        }
        int colon = fluidId.indexOf(':');
        if (colon <= 0) {
            return null;
        }
        String ns = fluidId.substring(0, colon);
        return entries.get("assets/" + ns + "/textures/liquid/liquid.png");
    }

    /** The canvas surface scaled per channel by (target color / canvas
     *  mean): the 14-dm chemical cube texture. The spatial detail of the
     *  real canvas survives; the calibrated L1-optimal tint rides as the
     *  scale so the measured calibration (the 14-cd derivation) is kept
     *  exactly. Alpha is preserved; unreadable PNGs fall back to the raw
     *  bytes (the loader names it). Deterministic: ImageIO's PNG encode is
     *  byte-stable for the same input pixels. */
    private static byte[] tintedCanvasPng(byte[] canvas, int[] color)
            throws IOException {
        java.awt.image.BufferedImage img;
        try {
            img = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(canvas));
        } catch (Exception bad) {
            return canvas;
        }
        if (img == null) {
            return canvas;
        }
        int w = Math.min(16, img.getWidth());
        int h = Math.min(16, img.getHeight());
        double[] sum = new double[3];
        int n = 0;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int argb = img.getRGB(x, y);
                if (((argb >>> 24) & 0xFF) == 0) {
                    continue;
                }
                sum[0] += (argb >> 16) & 0xFF;
                sum[1] += (argb >> 8) & 0xFF;
                sum[2] += argb & 0xFF;
                n++;
            }
        }
        if (n == 0) {
            return canvas;
        }
        double[] scale = new double[3];
        for (int c = 0; c < 3; c++) {
            double mean = sum[c] / n;
            scale[c] = mean < 1.0 ? 1.0 : color[c] / mean;
        }
        java.awt.image.BufferedImage out = new java.awt.image.BufferedImage(
                w, h, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int argb = img.getRGB(x, y);
                int a = (argb >>> 24) & 0xFF;
                if (a == 0) {
                    out.setRGB(x, y, 0);
                    continue;
                }
                int r = (int) Math.max(0, Math.min(255,
                        Math.round(((argb >> 16) & 0xFF) * scale[0])));
                int g = (int) Math.max(0, Math.min(255,
                        Math.round(((argb >> 8) & 0xFF) * scale[1])));
                int b = (int) Math.max(0, Math.min(255,
                        Math.round((argb & 0xFF) * scale[2])));
                out.setRGB(x, y, (a << 24) | (r << 16) | (g << 8) | b);
            }
        }
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(out, "png", bos);
        return bos.toByteArray();
    }

    /** A uniform opaque 16x16 PNG of one RGB color (the calibrated chemical
     *  surface). */
    private static byte[] uniformPng(int r, int g, int b) throws IOException {
        java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(
                16, 16, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                img.setRGB(x, y, 0xFF000000 | (r << 16) | (g << 8) | b);
            }
        }
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(img, "png", bos);
        return bos.toByteArray();
    }

    /** One color's channel-wise shade multiply, rounded and clamped — the
     *  14-ch per-face shading bake (the liquid renderer's directional
     *  shades: top 1.0, north/south 0.8, east/west 0.6, bottom 0.5). */
    private static int[] shade(int[] color, double k) {
        return new int[]{
                (int) Math.round(Math.min(255, color[0] * k)),
                (int) Math.round(Math.min(255, color[1] * k)),
                (int) Math.round(Math.min(255, color[2] * k))};
    }

    /** Read the fluid-texture manifest the build wrote (fluidId -> cmd). */
    public static java.util.Map<String, Float> readFluidManifest(Path tsv) throws IOException {
        java.util.Map<String, Float> map = new java.util.HashMap<>();
        for (String line : Files.readAllLines(tsv, StandardCharsets.UTF_8)) {
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            String[] parts = line.split("\t");
            if (parts.length >= 2) {
                try {
                    map.putIfAbsent(parts[0], Float.parseFloat(parts[1]));
                } catch (NumberFormatException nfe) {
                    // a malformed row is skipped, never fatal
                }
            }
        }
        return map;
    }

    /**
     * 14-e325 THE ITEM BAR TABLE ({@code visual-bars-items.tsv}): the modded
     * items whose truth inventory render carries the vanilla durability-bar
     * BACKGROUND sprite with no fill (the uncharged energy-item law measured
     * across mekanism/ae2/create at the #676 run: ~190 dark px per slot at
     * gui y 13-15). The fill-time consumer ({@code CimPlugin#galleryPageInv}
     * and the held lane) gives the carrier {@code max_damage == damage} so
     * the vanilla bar law renders the same background sprite with width 0 —
     * pixel-exact, no pack bytes. One id per line, {@code #} comments, blank
     * lines skipped; a malformed row is skipped, never fatal. Absent file =
     * an empty set (the fill stays byte-identical — the mirror contract of
     * the tint tables).
     */
    public static java.util.Set<String> readBarManifest(Path tsv) throws IOException {
        java.util.Set<String> set = new java.util.HashSet<>();
        for (String line : Files.readAllLines(tsv, StandardCharsets.UTF_8)) {
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            String id = line.split("\t", -1)[0].trim();
            if (!id.isEmpty()) {
                set.add(id);
            }
        }
        return set;
    }

    /**
     * One equipment-asset manifest row (M6 pull-forward — the armor channel
     * of the parity matrix): a 1.21.1-style mod armor texture pair mapped to
     * the 26.3 equipment surface.
     *
     * <p>Legacy locations (measured in the 1.21.1 client/NeoForge era):
     * {@code assets/<ns>/textures/models/armor/<name>_layer_1.png} (helmet /
     * chestplate / boots) and {@code ..._<name>_layer_2.png} (leggings).
     * 26.3 surface (javap + vanilla asset schema):
     * {@code assets/<ns>/equipment/<name>.json} with
     * {@code layers.humanoid[].texture = <ns>:<name>} resolving to
     * {@code textures/entity/equipment/humanoid/<ns>/<name>.png}, and
     * {@code layers.humanoid_leggings} to {@code .../humanoid_leggings/...}.
     * The item side points at the asset via the {@code equippable} component
     * ({@code asset_id} / paper-api {@code EquippableComponent#setModel}).
     */
    public record EquipmentAsset(String assetId, String legacyLayer1,
                                 String legacyLayer2) {
    }

    /**
     * One block-standin manifest row (the parity matrix "blocks" channel):
     * a modded block id -> the note_block slot its IN-WORLD form renders
     * through on a stock client. Measured surface:
     * docs/runtime-analysis/block-channel-26-3.md (structure_void/barrier
     * are RenderShape.INVISIBLE in CODE — note_block is the measured
     * stand-in: MODEL-rendered full cube, 27-instrument x 25-note slot
     * space, partial variant keys are wildcards, graceful vanilla
     * degradation). The slot rides vanilla blockstate ids — no CMD, no
     * component codec, nothing per-instance.
     */
    public record VisualBlock(String moddedBlockId, String instrument, int note) {

        /**
         * True for a mushroom-family carrier: {@code instrument} then names the host block
         * ({@link #MUSHROOM_HOSTS}) and {@code note} carries the six face bits (bit i =
         * {@link #MUSHROOM_FACES} i). Note-family rows (the default) keep their meaning.
         */
        public boolean isMushroom() {
            return MUSHROOM_HOSTS.contains(instrument);
        }

        /**
         * True for a display-family row: no slot at all. The block stands in Paper's world as a
         * barrier with an ItemDisplay of its model on top (see {@link #DISPLAY_FAMILY}); {@code note}
         * is unused and 0.
         */
        public boolean isDisplay() {
            return DISPLAY_FAMILY.equals(instrument);
        }

        /**
         * The carrier's allocation key: {@code harp:5} for a note slot, {@code brown_mushroom_block:101010}
         * for a mushroom slot, {@code display:<id>} for a display row (one per block, never a slot).
         */
        public String key() {
            if (isDisplay()) {
                return DISPLAY_FAMILY + ":" + moddedBlockId;
            }
            return isMushroom() ? instrument + ":" + mushroomBits(note) : instrument + ":" + note;
        }
    }

    /**
     * The display family: the unbounded overflow after the note and mushroom slots. A display block
     * is a barrier (the collision and the invisible host) with an {@code ItemDisplay} at its centre
     * whose item_model names the block's own model ({@link #displayItemModel}). Ledger and resolved
     * rows spell it {@code <id> TAB display TAB 0}; the third column is unused for this family.
     */
    public static final String DISPLAY_FAMILY = "display";
    /** The display family's host block in Paper's world: invisible, full collision, unbreakable by a survival dig (see DisplayCarriers). */
    public static final String DISPLAY_HOST = "barrier";
    /** The namespace of the display items' item_model keys: {@code c-imagine:_display/<ns>/<path>}; the underscore keeps it out of every mod's namespace. */
    static final String DISPLAY_PATH = "_display";

    /** The item_model key of a display block's item (its items/ definition in the pack). */
    public static String displayItemModel(String moddedId) {
        int colon = moddedId.indexOf(':');
        return ALLOCATED_NS + ":" + DISPLAY_PATH + "/" + moddedId.substring(0, colon) + "/" + moddedId.substring(colon + 1);
    }

    /** The mod block id a display item_model key names, or null when it is not a display key (the inverse of {@link #displayItemModel}). */
    public static String moddedIdOfDisplayItemModel(String key) {
        String prefix = ALLOCATED_NS + ":" + DISPLAY_PATH + "/";
        if (key == null || !key.startsWith(prefix)) {
            return null;
        }
        String rest = key.substring(prefix.length());
        int slash = rest.indexOf('/');
        if (slash <= 0 || slash == rest.length() - 1) {
            return null;
        }
        return rest.substring(0, slash) + ":" + rest.substring(slash + 1);
    }

    /** The items/ definition path of a display block's item. */
    static String displayItemDefPath(String moddedId) {
        return "assets/" + displayItemModel(moddedId).replaceFirst(":", "/items/") + ".json";
    }

    /**
     * The mushroom-block carrier family (overflow capacity, after the note slots). Three host
     * blocks, each a six-boolean blockstate (64 states). Vanilla's placed default (all faces
     * true) and its all-false interior are never handed out.
     */
    public static final List<String> MUSHROOM_HOSTS = List.of("brown_mushroom_block", "red_mushroom_block",
            "mushroom_stem");
    /** The six face properties, in the bit order of a mushroom slot's mask and bit string. */
    public static final List<String> MUSHROOM_FACES = List.of("north", "east", "south", "west", "up", "down");
    static final int MUSHROOM_MASK_MIN = 1;
    static final int MUSHROOM_MASK_MAX = 62;
    static final int MUSHROOM_CAPACITY = MUSHROOM_HOSTS.size() * (MUSHROOM_MASK_MAX - MUSHROOM_MASK_MIN + 1);

    /** The six bits of a mushroom mask as the blockstate string {@code 101010} (face order of {@link #MUSHROOM_FACES}). */
    public static String mushroomBits(int mask) {
        StringBuilder sb = new StringBuilder(MUSHROOM_FACES.size());
        for (int i = 0; i < MUSHROOM_FACES.size(); i++) {
            sb.append((mask >> i & 1) == 1 ? '1' : '0');
        }
        return sb.toString();
    }

    /** The mask of a six-character bit string, or -1 when it is not one. */
    static int parseMushroomBits(String bits) {
        if (bits.length() != MUSHROOM_FACES.size()) {
            return -1;
        }
        int mask = 0;
        for (int i = 0; i < bits.length(); i++) {
            char c = bits.charAt(i);
            if (c != '0' && c != '1') {
                return -1;
            }
            mask |= (c - '0') << i;
        }
        return mask;
    }

    /**
     * The block state a carrier of this row is placed as in Paper's world: the note block
     * ({@code minecraft:note_block[instrument=..,note=..]}) or the mushroom host with its six
     * faces ({@code minecraft:brown_mushroom_block[down=true,east=false,...]}).
     */
    public static String carrierState(VisualBlock row) {
        if (row.isDisplay()) {
            return "minecraft:" + DISPLAY_HOST;
        }
        if (!row.isMushroom()) {
            return "minecraft:note_block[instrument=" + row.instrument() + ",note=" + row.note() + "]";
        }
        StringBuilder sb = new StringBuilder("minecraft:").append(row.instrument()).append('[');
        for (int i = 0; i < MUSHROOM_FACES.size(); i++) {
            sb.append(i == 0 ? "" : ",").append(MUSHROOM_FACES.get(i)).append('=')
                    .append((row.note() >> i & 1) == 1 ? "true" : "false");
        }
        return sb.append(']').toString();
    }

    /**
     * The carrier key of a placed block's state string: {@code harp:5} for a note block,
     * {@code brown_mushroom_block:101010} for a mushroom host, null for anything else (or a
     * state that does not parse).
     */
    public static String carrierKeyOf(String state) {
        int open = state.indexOf('[');
        String name = open < 0 ? state : state.substring(0, open);
        name = name.startsWith("minecraft:") ? name.substring("minecraft:".length()) : name;
        if (name.equals("note_block")) {
            Map<String, String> props = stateProperties(state);
            return props.get("instrument") + ":" + props.get("note");
        }
        if (MUSHROOM_HOSTS.contains(name)) {
            Map<String, String> props = stateProperties(state);
            StringBuilder bits = new StringBuilder();
            for (String face : MUSHROOM_FACES) {
                String v = props.get(face);
                if (v == null) {
                    return null;
                }
                bits.append(v.equals("true") ? '1' : '0');
            }
            return name + ":" + bits;
        }
        return null;
    }

    private static Map<String, String> stateProperties(String state) {
        Map<String, String> props = new HashMap<>();
        int open = state.indexOf('[');
        int close = state.lastIndexOf(']');
        if (open < 0 || close <= open) {
            return props;
        }
        for (String pair : state.substring(open + 1, close).split(",")) {
            int eq = pair.indexOf('=');
            if (eq > 0) {
                props.put(pair.substring(0, eq).trim(), pair.substring(eq + 1).trim());
            }
        }
        return props;
    }

    /**
     * One palette-manifest row (M6 palette channel — the 26.3-native
     * replacement for F2F v1's ModTintScanner/ColorAtlas family): recolor =
     * two small PNGs + one atlas source, ZERO code. Measured 26.3 shape
     * (f2v2-pack-synthesis-26-3.md §12): {@code paletted_permutations} is an
     * ATLAS SOURCE now (the standalone file format is gone) — pack
     * {@code atlases/items.json} files APPEND their sources to the vanilla
     * stack ({@code SpriteSourceList.load} = getResourceStack + addAll), so
     * the pack carries ONLY its own sources and vanilla trims keep working.
     *
     * <p>Semantics: every pixel of the base sprite matching a palette-key
     * color (exact ARGB) is remapped through the permutation PNG's colors;
     * the output sprite id is {@code <baseSprite><separator><suffix>} and a
     * generated variant item model references exactly that sprite.
     *
     * @param moddedItem the base manifest item id ({@code ns:path}) whose
     *                   variant rows ({@code ns:path@<suffix>}) ride the same
     *                   host's range_dispatch
     * @param baseSprite the TEXTURE sprite id the permutations recolor
     *                   ({@code ns:item/test_gem})
     * @param paletteKey full jar resource path of the palette-key PNG
     *                   ({@code ns:textures/palettes/gem_key.png})
     * @param separator  permutation sprite-name separator (vanilla default "_")
     * @param variants   suffix -&gt; permutation PNG jar path (sorted —
     *                   deterministic emit order)
     */
    public record PaletteRow(String moddedItem, String baseSprite, String paletteKey,
                             String separator, Map<String, String> variants) {
    }

    /** Resource pack format for 26.3 (client version.json — measured). */
    public static final int PACK_FORMAT_MAJOR = 97;
    public static final int PACK_FORMAT_MINOR = 1;
    /** First auto-assigned custom_model_data float (manifest may override). */
    public static final float CMD_BASE = 1000.0f;

    /**
     * THE GALLERY-ITEMS CMD SPACE (scripts/f2v/gallery-items-manifest.py
     * CMD_BASE): that generator assigns 300000+i over each namespace's OWN
     * sorted rows, and the CI pack step CONCATENATES the per-ns files into
     * one visual-items.tsv — every namespace's i-th item then collides on
     * the same cmd (measured #114 forensics, reproduced by a local
     * F2vPack build over the real jars: create+bop+dynamictrees produced 77
     * duplicated thresholds in one range_dispatch, and the client renders
     * ONE arbitrary winner per cmd — create:analog_lever measured rendering
     * dynamictrees:item/azalea_seed, create:acacia_window_pane rendering
     * dynamictrees:item/acacia_seed — the item wall was a per-index
     * lottery). The space is OWNED by the generated rows: {@link #assignCmds}
     * re-assigns it sequentially over the concatenated (moddedId-sorted)
     * rows; pinned rows below the base keep their explicit cmds, and the
     * fluid channel's space (400000+i) sits above the range.
     */
    public static final float GALLERY_ITEM_CMD_BASE = 300_000f;
    /** Exclusive end of the re-assigned gallery space (the fluid channel's base). */
    public static final float GALLERY_ITEM_CMD_END = 400_000f;
    /** DOS/zip epoch (1980-01-01) — the earliest representable zip time. */
    private static final long FIXED_EPOCH = 315532800000L;

    /**
     * The modded post-effect chain the pack contributes (F2V 2.0 "render
     * through post effects"): a sepia tint composed PURELY from vanilla
     * programs (color_convolve + blit) — zero shader files shipped, exactly
     * the measured vanilla composition vocabulary (post-effect-schema-26-3.md
     * §2 creeper/invert shapes). The client resolves
     * {@code assets/<ns>/post_effect/<id>.json} from the pack when the server
     * requests the id over ClientboundPostEffectsPacket.
     */
    public static final String MODDED_CHAIN_ID = "c-imagine:cimsepia";
    static final String MODDED_CHAIN_JSON = "{\n"
            + "  \"targets\": {\"swap\": {}},\n"
            + "  \"passes\": [\n"
            + "    {\n"
            + "      \"vertex_shader\": \"minecraft:core/screenquad\",\n"
            + "      \"fragment_shader\": \"minecraft:post/color_convolve\",\n"
            + "      \"inputs\": [{\"sampler_name\": \"In\", \"target\": \"minecraft:main\"}],\n"
            + "      \"output\": \"swap\",\n"
            + "      \"uniforms\": {\n"
            + "        \"ColorConfig\": [\n"
            + "          {\"name\": \"RedMatrix\",   \"type\": \"vec3\", \"value\": [0.393, 0.769, 0.189]},\n"
            + "          {\"name\": \"GreenMatrix\", \"type\": \"vec3\", \"value\": [0.349, 0.686, 0.168]},\n"
            + "          {\"name\": \"BlueMatrix\",  \"type\": \"vec3\", \"value\": [0.272, 0.534, 0.131]}\n"
            + "        ]\n"
            + "      }\n"
            + "    },\n"
            + "    {\n"
            + "      \"vertex_shader\": \"minecraft:core/screenquad\",\n"
            + "      \"fragment_shader\": \"minecraft:post/blit\",\n"
            + "      \"inputs\": [{\"sampler_name\": \"In\", \"target\": \"swap\"}],\n"
            + "      \"output\": \"minecraft:main\",\n"
            + "      \"uniforms\": {\n"
            + "        \"BlitConfig\": [\n"
            + "          {\"name\": \"ColorModulate\", \"type\": \"vec4\", \"value\": [1.0, 1.0, 1.0, 1.0]}\n"
            + "        ]\n"
            + "      }\n"
            + "    }\n"
            + "  ]\n"
            + "}\n";

    private F2vPack() {
    }

    // ---- manifest ------------------------------------------------------------

    /**
     * Read {@code visual-items.tsv}: {@code moddedId<TAB>host<TAB>cmd[
     * <TAB>select:value]} — cmd blank/-1 for auto-assignment (1000 + index,
     * sorted-id order); an optional 4th column {@code select:<string>}
     * switches the row to the 26.3 select-dispatch surface (javap-proven
     * {@code select.CustomModelDataProperty}: index optional, when = STRING)
     * riding {@code custom_model_data.strings} instead of floats. {@code #}
     * comments and blank lines are ignored.
     */
    public static List<VisualItem> readManifest(Path tsv) throws IOException {
        List<VisualItem> rows = new ArrayList<>();
        for (String line : Files.readAllLines(tsv, StandardCharsets.UTF_8)) {
            String t = line.trim();
            if (t.isEmpty() || t.startsWith("#")) {
                continue;
            }
            String[] parts = t.split("\t", -1);
            if (parts.length < 2) {
                continue;
            }
            float cmd = -1f;
            if (parts.length >= 3 && !parts[2].isBlank()) {
                try {
                    cmd = Float.parseFloat(parts[2].trim());
                } catch (NumberFormatException ignored) {
                    cmd = -1f;
                }
            }
            String select = null;
            if (parts.length >= 4 && !parts[3].isBlank()) {
                String v = parts[3].trim();
                select = v.startsWith("select:") ? v.substring("select:".length()) : v;
            }
            // HOST NORMALIZATION (measured #49 forensics): the gallery-items
            // manifest writes the host BARE ("paper") — a bare host skipped
            // the WHOLE group at the minecraft:-guard ("host paper is not
            // vanilla"), and every item cell rendered the fallback paper
            // sprite instead of its model. Bare = minecraft namespace.
            String host = parts[1].trim();
            if (!host.isEmpty() && !host.contains(":")) {
                host = "minecraft:" + host;
            }
            rows.add(new VisualItem(parts[0].trim(), host, cmd, select));
        }
        rows.sort(Comparator.comparing(VisualItem::moddedId));
        return rows;
    }

    /** Write the RESOLVED manifest (final cmds) for the plugin's give leg. */
    public static void writeResolvedManifest(Path tsv, List<VisualItem> rows)
            throws IOException {
        StringBuilder sb = new StringBuilder("# resolved by F2vPack — final "
                + "custom_model_data floats / select strings (do not edit; regenerate instead)\n");
        for (VisualItem r : rows) {
            sb.append(r.moddedId()).append('\t').append(r.hostItem())
              .append('\t').append(r.cmd());
            if (!r.isFloatDispatch()) {
                sb.append("\tselect:").append(r.selectValue());
            }
            sb.append('\n');
        }
        Files.createDirectories(tsv.getParent());
        Files.writeString(tsv, sb.toString(), StandardCharsets.UTF_8);
    }

    /**
     * Assign commands: explicit values pass through EXCEPT the gallery-items
     * space [{@link #GALLERY_ITEM_CMD_BASE}, {@link #GALLERY_ITEM_CMD_END})
     * which is re-assigned sequentially over the concatenated rows (see the
     * base constant's javadoc — the per-ns manifests each start at 300000
     * and collide when concatenated, #114); the rest get 1000+i. Rows arrive
     * moddedId-sorted ({@link #readManifest}), so the re-assignment is
     * deterministic and the icon legs' pinned cmds (&lt; 300000) never shift.
     */
    static List<VisualItem> assignCmds(List<VisualItem> rows) {
        List<VisualItem> out = new ArrayList<>();
        int next = 0;
        int galleryNext = 0;
        for (VisualItem r : rows) {
            float cmd;
            if (r.cmd() >= GALLERY_ITEM_CMD_BASE && r.cmd() < GALLERY_ITEM_CMD_END) {
                cmd = GALLERY_ITEM_CMD_BASE + galleryNext;
                galleryNext++;
            } else {
                cmd = r.cmd() >= 0f ? r.cmd() : CMD_BASE + next;
            }
            next++;
            out.add(new VisualItem(r.moddedId(), r.hostItem(), cmd, r.selectValue()));
        }
        return out;
    }

    // ---- build -----------------------------------------------------------------

    /**
     * Build the pack zip from the mod jars in {@code modsDir} for the given
     * manifest rows. Writes {@code pack.zip} + {@code pack.sha1} +
     * {@code build-report.txt} + {@code visual-items.resolved.tsv} into
     * {@code outDir} and returns the result.
     */
    public static Result build(Path modsDir, Path outDir, List<VisualItem> manifestRows)
            throws IOException {
        CarrierPlan plan = carrierPlan(outDir, modsDir,
                readBlockManifest(outDir.resolve("visual-blocks.tsv")), true);
        Result r = withNotes(build(modsDir, outDir, manifestRows,
                readEquipmentManifest(outDir.resolve("visual-equipment.tsv")),
                plan.effective()), plan.notes());
        writeResolvedBlocks(outDir, r.blocks());
        return r;
    }

    /**
     * Extra ASSETS jars for the pack builder: the VANILLA client jar — the
     * gallery pack builder resolves VANILLA parents ({@code block/cube_all},
     * {@code block/cube_column}, ...) from the SAME client that will render
     * the pack, so a self-contained composite can be synthesized for the
     * most common mod model shape (own textures + a vanilla element parent).
     * Measured (run 41126658261 + selftest 12-af): without it every
     * vanilla-parent model has no in-jar elements and its row DROPS.
     *
     * <p>Read from {@code -Dcim.f2v.assetsJars="a.jar:b.jar"} when no
     * explicit list is threaded (the server-side rebuild path; CI pins the
     * property on the Paper boot line). Mod jars keep precedence: the
     * client jar is appended LAST and only fills gaps (first-match-wins).
     */
    static List<Path> extraAssets() {
        List<Path> out = new ArrayList<>();
        String prop = System.getProperty("cim.f2v.assetsJars", "");
        for (String s : prop.split(":")) {
            if (!s.isBlank()) {
                out.add(Path.of(s));
            }
        }
        return out;
    }

    /** Rebuild all source inputs in scratch without modifying the served pack. */
    public static Result rebuildForVerification(Path mods, Path base) throws IOException {
        return rebuildForVerification(mods, base, extraAssets());
    }

    private static Result rebuildForVerification(Path mods, Path base, List<Path> assets) throws IOException {
        Path scratch = Files.createTempDirectory(base, "verify-");
        try {
            for (String name : List.of("visual-gallery.tsv", "visual-tints.tsv",
                    "visual-emissive.tsv", "visual-rings.tsv", "quads", "overlay")) {
                Path source = base.resolve(name);
                if (!Files.exists(source)) {
                    continue;
                }
                try (var paths = Files.walk(source)) {
                    for (Path path : (Iterable<Path>) paths::iterator) {
                        Path target = scratch.resolve(base.relativize(path));
                        if (Files.isDirectory(path)) {
                            Files.createDirectories(target);
                        } else {
                            Files.copy(path, target);
                        }
                    }
                }
            }
            Path items = base.resolve("visual-items.tsv");
            // the same carrier plan the pre-boot build persisted (read-only here)
            return build(mods, scratch, Files.isRegularFile(items) ? readManifest(items) : List.of(),
                    readEquipmentManifest(base.resolve("visual-equipment.tsv")),
                    carrierPlan(base, mods, readBlockManifest(base.resolve("visual-blocks.tsv")), false).effective(),
                    readPaletteManifest(base.resolve("visual-palettes.tsv")), assets);
        } finally {
            deleteRecursively(scratch);
        }
    }

    /**
     * Read {@code visual-blocks.tsv}: {@code moddedBlockId<TAB>instrument[
     * <TAB>note]} — one note_block stand-in slot per row, or a mushroom row
     * {@code moddedBlockId<TAB>host<TAB>NESWUD bits} (measured surface:
     * block-channel-26-3.md). Optional; missing file = no block overrides.
     * Note defaults to 13 (a deliberate non-default pick so a vanilla
     * note=0 note block elsewhere can never collide with the slot).
     */
    public static List<VisualBlock> readBlockManifest(Path tsv) throws IOException {
        if (!Files.isRegularFile(tsv)) {
            return new ArrayList<>();
        }
        return parseBlockRows(Files.readAllLines(tsv, StandardCharsets.UTF_8));
    }

    /** The rows of a block manifest or ledger text (see {@link #readBlockManifest}). */
    static List<VisualBlock> parseBlockRows(List<String> lines) {
        List<VisualBlock> rows = new ArrayList<>();
        for (String line : lines) {
            String t = line.trim();
            if (t.isEmpty() || t.startsWith("#")) {
                continue;
            }
            String[] parts = t.split("\t", -1);
            if (parts.length < 2) {
                continue;
            }
            String host = parts[1].trim();
            if (DISPLAY_FAMILY.equals(host)) {
                // display family row: no slot, the third column is unused
                if (parts[0].trim().indexOf(':') > 0) {
                    rows.add(new VisualBlock(parts[0].trim(), DISPLAY_FAMILY, 0));
                }
                continue;
            }
            if (MUSHROOM_HOSTS.contains(host)) {
                // mushroom family row: the third column is the six face bits (NESWUD order)
                int mask = parts.length >= 3 ? parseMushroomBits(parts[2].trim()) : -1;
                if (mask >= MUSHROOM_MASK_MIN && mask <= MUSHROOM_MASK_MAX) {
                    rows.add(new VisualBlock(parts[0].trim(), host, mask));
                }
                continue;
            }
            int note = 13;
            if (parts.length >= 3 && !parts[2].isBlank()) {
                try {
                    note = Integer.parseInt(parts[2].trim());
                } catch (NumberFormatException e) {
                    continue; // malformed note — row dropped
                }
            }
            rows.add(new VisualBlock(parts[0].trim(), host, note));
        }
        rows.sort(Comparator.comparing(VisualBlock::moddedBlockId)
                .thenComparing(VisualBlock::instrument)
                .thenComparingInt(VisualBlock::note));
        return rows;
    }

    // ---- allocated mod items (boot-time, no manifest row) ------------------------

    /** The item_model namespace of an allocated mod item: {@code c-imagine:<ns>/<path>}. */
    public static final String ALLOCATED_NS = "c-imagine";
    /** The allocated items the last build emitted (moddedId TAB item_model); the HUD reads them. */
    public static final String ALLOCATED_ITEMS = "visual-items.allocated.tsv";
    private static final String ALLOCATED_HEADER = "# c-imagine F2V allocated mod items (no manifest row)\n"
            + "# moddedId <TAB> item_model (c-imagine:<ns>/<path>) — written by the pack build, do not edit\n";
    /** A plain mod id: lowercase segments, no empty or dot-only segment, so the item def path stays inside its folder. */
    private static final java.util.regex.Pattern ALLOCATABLE = java.util.regex.Pattern.compile(
            "[a-z0-9_-]+(?:\\.[a-z0-9_-]+)*:[a-z0-9_-]+(?:\\.[a-z0-9_-]+)*(?:/[a-z0-9_-]+(?:\\.[a-z0-9_-]+)*)*");

    /** The item_model key of an allocated mod item (its items/ definition, namespace-less path). */
    public static String allocatedItemModel(String moddedId) {
        int colon = moddedId.indexOf(':');
        return ALLOCATED_NS + ":" + moddedId.substring(0, colon) + "/" + moddedId.substring(colon + 1);
    }

    /** The mod id an item_model key names when it is an allocated key, else null (the inverse of {@link #allocatedItemModel}). */
    public static String moddedIdOfItemModel(String key) {
        String prefix = ALLOCATED_NS + ":";
        if (key == null || !key.startsWith(prefix) || key.startsWith(prefix + DISPLAY_PATH + "/")) {
            return null; // a display key is not an allocated item
        }
        String rest = key.substring(prefix.length());
        int slash = rest.indexOf('/');
        if (slash <= 0 || slash == rest.length() - 1) {
            return null;
        }
        return rest.substring(0, slash) + ":" + rest.substring(slash + 1);
    }

    /** The name a Paper stack of an allocated item shows: the id's leaf, title-cased ("brass_ingot" -> "Brass Ingot"). */
    public static String allocatedItemName(String moddedId) {
        String path = moddedId.substring(moddedId.indexOf(':') + 1);
        String leaf = path.substring(path.lastIndexOf('/') + 1);
        StringBuilder sb = new StringBuilder();
        for (String word : leaf.split("[_-]+")) {
            if (word.isEmpty()) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append(' ');
            }
            sb.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return sb.isEmpty() ? moddedId : sb.toString();
    }

    /** Lang-entry suffixes that name a text under an item/block id, never an item itself
     *  (a {@code <id>.tooltip} or {@code <id>.description} key read as an id). */
    private static final java.util.Set<String> LANG_SUFFIXES = java.util.Set.of(
            "tooltip", "tooltips", "description", "desc", "summary", "subtitle", "title",
            "label", "name", "category", "hint", "tip");

    /** 14-pg: true for a manifest id that is a translation key rather than a registry item id:
     *  its last dotted segment is a lang suffix ({@code ns:thing.tooltip}), or it has a lang
     *  root ({@code item.}, {@code block.}, {@code key.}, {@code entity.}) before its path. */
    static boolean isNonItemRowId(String moddedId) {
        int colon = moddedId.indexOf(':');
        if (colon <= 0 || colon == moddedId.length() - 1) {
            return false;
        }
        String path = moddedId.substring(colon + 1);
        String[] segments = path.split("\\.");
        for (int i = 1; i < segments.length; i++) {
            if (LANG_SUFFIXES.contains(segments[i])) {
                return true; // <id>.tooltip, <id>.tooltip.empty, <id>.description
            }
        }
        for (String root : List.of("item.", "block.", "key.", "entity.")) {
            if (path.startsWith(root)) {
                return true;
            }
        }
        return false;
    }

    /** The candidates: discovered mod ids that are plain, not vanilla, not ours, and not a manifest row; sorted. */
    static List<String> itemCandidates(Collection<String> discovered, Collection<String> manifestIds) {
        Set<String> manifest = new HashSet<>(manifestIds);
        TreeSet<String> out = new TreeSet<>();
        for (String id : discovered) {
            if (id.startsWith("minecraft:") || id.startsWith(ALLOCATED_NS + ":") || manifest.contains(id)) {
                continue;
            }
            if (ALLOCATABLE.matcher(id).matches()) {
                out.add(id);
            }
        }
        return new ArrayList<>(out);
    }

    /** Every mod item a jar ships an item model for ({@code assets/<ns>/models/item/<path>.json}), as {@code ns:path}. */
    static Set<String> discoverItemIds(List<Path> jars) throws IOException {
        Set<String> out = new TreeSet<>();
        for (Path jar : jars) {
            try (ZipFile zf = new ZipFile(jar.toFile())) {
                var entries = zf.entries();
                while (entries.hasMoreElements()) {
                    String name = entries.nextElement().getName();
                    if (!name.startsWith("assets/") || !name.endsWith(".json")) {
                        continue;
                    }
                    int slash = name.indexOf('/', "assets/".length());
                    if (slash < 0) {
                        continue;
                    }
                    String ns = name.substring("assets/".length(), slash);
                    String prefix = "assets/" + ns + "/models/item/";
                    if (ns.equals("minecraft") || !name.startsWith(prefix)) {
                        continue;
                    }
                    String path = name.substring(prefix.length(), name.length() - ".json".length());
                    if (!path.isEmpty()) {
                        out.add(ns + ":" + path);
                    }
                }
            }
        }
        return out;
    }

    /** The items/ definition path of an allocated item: {@code assets/c-imagine/items/<ns>/<path>.json}. */
    static String allocatedItemDefPath(String moddedId) {
        return "assets/" + allocatedItemModel(moddedId).replaceFirst(":", "/items/") + ".json";
    }

    /** The items/ definition of an allocated item: the mod's own model (or its composite), as the model node. */
    private static void emitDoorOutlineAsset(Map<String, byte[]> entries) throws IOException {
        String asset = "c-imagine:_door/outline";
        var texture = new java.awt.image.BufferedImage(16, 16, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        var pixels = new int[16 * 16];
        java.util.Arrays.fill(pixels, 0xff181818);
        texture.setRGB(0, 0, 16, 16, pixels, 0, 16);
        var png = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(texture, "png", png);
        entries.put("assets/c-imagine/textures/block/_door/outline.png", png.toByteArray());
        // Dedicated dye variant used by the invisible shulker collision entities.
        png.reset();
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(1, 1,
                java.awt.image.BufferedImage.TYPE_INT_ARGB), "png", png);
        entries.put("assets/minecraft/textures/entity/shulker/shulker_magenta.png", png.toByteArray());
        entries.put("assets/c-imagine/models/_door/outline.json", """
                {"parent":"minecraft:block/cube_all","textures":{"all":"c-imagine:block/_door/outline"},
                "ambientocclusion":false,"gui_light":"front"}
                """.getBytes(StandardCharsets.UTF_8));
        entries.put("assets/c-imagine/items/_door/outline.json",
                allocatedItemDef(asset).getBytes(StandardCharsets.UTF_8));
    }

    static String allocatedItemDef(String ref) {
        return allocatedItemDef(ref, (double[]) null);
    }

    /** 14-e309 THE NODE TINT, the allocated form: the item's def model node
     *  carries the measured constant multiply — the quads route's honest
     *  lever (the captured meshes' textures are the SHARED hosted copies,
     *  the sprite multiply cannot touch them without corrupting every
     *  other consumer; the node tint = per-item, per-context, the client
     *  multiplies the node's rendering everywhere). The tintindex faces
     *  (the captured sign meshes) receive the tint ON TOP of the client's
     *  own tintindex resolution — the measured rows already carry the
     *  residual. Null tint = byte-identical. */
    static String allocatedItemDef(String ref, double[] nodeTint) {
        JsonObject node = GalleryPack.itemNode(ref);
        if (node == null) {
            return "{\n  \"model\": " + itemModelNode(ref) + "\n}\n";
        }
        if (nodeTint != null && !node.has("tints")) {
            GalleryPack.applyShadeTint(node, nodeTint);
        }
        return "{\n  \"model\": " + node + "\n}\n";
    }

    /**
     * docs/bugs.md #13 THE LIVE BIOME TINT, the display-def form: the def's model node names
     * the custom_model_data tint sources for {@code liveTintIndices} (the model's own
     * tintindex'd faces) — the plugin's stack colors ride the LIVE biome color, the
     * vanilla-grass default is the fallback. Null/empty indices = byte-identical.
     */
    static String allocatedItemDef(String ref, java.util.Set<Integer> liveTintIndices) {
        if (liveTintIndices == null || liveTintIndices.isEmpty()) {
            return allocatedItemDef(ref);
        }
        JsonObject node = GalleryPack.itemNode(ref);
        if (node == null) {
            // the plain composite rides the minimal model node — the tint sources ride it too
            JsonObject minimal = itemModelNode(ref);
            GalleryPack.applyLiveTintSources(minimal, liveTintIndices);
            return "{\n  \"model\": " + minimal + "\n}\n";
        }
        if (!node.has("tints")) {
            GalleryPack.applyLiveTintSources(node, liveTintIndices);
        }
        return "{\n  \"model\": " + node + "\n}\n";
    }

    /** The distinct face tintindex values of an emitted composite model (the pack's live-tint scan). */
    static java.util.Set<Integer> emittedTintIndices(TreeMap<String, byte[]> entries, String compositeRef,
                                                     List<String> warnings) {
        try {
            String file = "assets/c-imagine/models/items/"
                    + compositeRef.substring(compositeRef.lastIndexOf('/') + 1) + ".json";
            byte[] body = entries.get(file);
            if (body == null) {
                warnings.add("live tint scan: no composite file " + file + " for " + compositeRef);
                return java.util.Set.of();
            }
            JsonObject model = com.google.gson.JsonParser.parseString(
                    new String(body, StandardCharsets.UTF_8)).getAsJsonObject();
            if (!model.has("elements") || !model.get("elements").isJsonArray()) {
                return java.util.Set.of();
            }
            return GalleryPack.elementTintIndices(model.getAsJsonArray("elements"));
        } catch (RuntimeException malformed) {
            return java.util.Set.of();
        }
    }

    private static String allocatedText(List<String> ids) {
        StringBuilder sb = new StringBuilder(ALLOCATED_HEADER);
        for (String id : ids) {
            sb.append(id).append('\t').append(allocatedItemModel(id)).append('\n');
        }
        return sb.toString();
    }

    /** The allocated items the last build emitted (the HUD's stand-in for the rows it has no CMD for). */
    public static List<String> readAllocatedItems(Path f2vDir) throws IOException {
        List<String> out = new ArrayList<>();
        Path file = f2vDir.resolve(ALLOCATED_ITEMS);
        if (!Files.isRegularFile(file)) {
            return out;
        }
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            String t = line.trim();
            if (t.isEmpty() || t.startsWith("#")) {
                continue;
            }
            String id = t.split("\t", -1)[0].trim();
            if (!id.isEmpty()) {
                out.add(id);
            }
        }
        return out;
    }

    // ---- carrier allocation (boot-time fallback for every mod block) --------------

    /**
     * The 27 NoteBlockInstrument serialized names in the vanilla 26.3 enum order
     * (the 23 1.21.x instruments plus the trumpet family). The slot order is this
     * list, instrument-major, so the allocation is a pure function of the inputs.
     */
    static final List<String> CARRIER_INSTRUMENTS = List.of("harp", "basedrum", "snare", "hat", "bass",
            "flute", "bell", "guitar", "chime", "xylophone", "iron_xylophone", "cow_bell", "didgeridoo",
            "bit", "banjo", "pling", "trumpet", "trumpet_exposed", "trumpet_oxidized", "trumpet_weathered",
            "zombie", "skeleton", "creeper", "dragon", "wither_skeleton", "piglin", "custom_head");
    /**
     * Note 0 is vanilla's placed default: never handed out, so a freshly placed vanilla
     * note block can never read as a carrier. The pack variant key pins instrument +
     * note and leaves powered a wildcard, so 27 x 24 = 648 slots is the render space.
     */
    static final int CARRIER_NOTE_MIN = 1;
    static final int CARRIER_NOTE_MAX = 24;
    /** The allocation ledger: every auto-allocated carrier, kept across restarts. */
    static final String CARRIER_LEDGER = "carriers.tsv";
    /** The rows the last build used (manifest + allocation); the HUD reads these. */
    static final String RESOLVED_BLOCKS = "visual-blocks.resolved.tsv";
    static final int CARRIER_CAPACITY = CARRIER_INSTRUMENTS.size()
            * (CARRIER_NOTE_MAX - CARRIER_NOTE_MIN + 1);
    private static final String LEDGER_HEADER = "# c-imagine F2V carrier ledger (auto-allocated; never reassigned)\n"
            + "# modded_block_id <TAB> instrument <TAB> note — written by the pack build, do not edit\n";
    private static final String RESOLVED_HEADER = "# c-imagine F2V resolved block carriers (manifest + allocation)\n"
            + "# written by the pack build; the HUD and the pack read the same rows\n";

    /** The planner's output: the rows the pack emits, the ledger to keep, notes for the build log. */
    public record CarrierPlan(List<VisualBlock> effective, List<VisualBlock> ledger, List<String> notes) {
    }

    /**
     * Pure carrier planner. The manifest is authoritative: its rows keep their slots and
     * block their ids from auto allocation. A ledger row keeps its slot across restarts;
     * it only moves when a manifest row now holds that slot (logged). Every other
     * discovered mod block takes the lowest free slot in sorted id order; once the slot
     * families are full it joins the display family (unbounded, see {@link #DISPLAY_FAMILY}).
     * A display row never moves (it holds no slot). Ledger rows
     * of blocks no jar carries any more are reserved, never reissued, and not emitted.
     */
    static CarrierPlan planCarriers(Collection<String> discovered, List<VisualBlock> manifest,
                                    List<VisualBlock> ledgerRows) {
        return planCarriers(discovered, manifest, ledgerRows, false);
    }

    /**
     * The planner with the mushroom family switched on or off. Ledger rows are honoured either
     * way (a slot once issued is never taken back); the switch only gates NEW mushroom slots,
     * which open after the note slots are full.
     */
    static CarrierPlan planCarriers(Collection<String> discovered, List<VisualBlock> manifest,
                                    List<VisualBlock> ledgerRows, boolean mushroom) {
        return planCarriers(discovered, manifest, ledgerRows, mushroom, Set.of());
    }

    /**
     * The planner with the display-only ids (S5): a multipart block shows one display per part, so it
     * never holds a note slot. A ledger note row of such an id keeps its slot reserved (a placed carrier
     * of an older world is never reissued) but the effective row is the display family.
     */
    static CarrierPlan planCarriers(Collection<String> discovered, List<VisualBlock> manifest,
                                    List<VisualBlock> ledgerRows, boolean mushroom, Set<String> displayOnly) {
        final int capacity = mushroom ? CARRIER_CAPACITY + MUSHROOM_CAPACITY : CARRIER_CAPACITY;
        Set<String> found = new TreeSet<>(discovered);
        List<String> notes = new ArrayList<>();
        Set<String> used = new HashSet<>();
        Set<String> placed = new HashSet<>();
        Set<String> manifestIds = new HashSet<>();
        List<VisualBlock> effective = new ArrayList<>();
        for (VisualBlock row : manifest) {
            if (row.isDisplay()) {
                notes.add("carrier manifest: display rows are automatic, dropped " + row.moddedBlockId());
                continue;
            }
            effective.add(displayOnly.contains(row.moddedBlockId())
                    ? new VisualBlock(row.moddedBlockId(), DISPLAY_FAMILY, 0) : row);
            used.add(slotKey(row));
            placed.add(row.moddedBlockId());
            manifestIds.add(row.moddedBlockId());
        }
        List<VisualBlock> ledger = new ArrayList<>();
        Set<String> ledgerIds = new HashSet<>();
        for (VisualBlock row : ledgerRows) {
            String id = row.moddedBlockId();
            if (!validSlot(row)) {
                notes.add("carrier ledger: dropped malformed row " + id + " " + slotKey(row));
                continue;
            }
            if (!ledgerIds.add(id)) {
                continue; // duplicate ledger row: the first one owns the id
            }
            if (manifestIds.contains(id)) {
                ledger.add(row); // reserved while the manifest owns the id
                if (!row.isDisplay()) {
                    used.add(slotKey(row));
                }
                continue;
            }
            if (row.isDisplay()) {
                // a display row holds no slot: it stays on the family while the block is still here
                ledger.add(row);
                if (found.contains(id)) {
                    effective.add(row);
                    placed.add(id);
                }
                continue;
            }
            if (used.contains(slotKey(row))) {
                notes.add("carrier " + id + " lost " + slotKey(row) + " to another row: reallocated");
                continue;
            }
            used.add(slotKey(row));
            ledger.add(row);
            if (found.contains(id)) {
                effective.add(displayOnly.contains(id) ? new VisualBlock(id, DISPLAY_FAMILY, 0) : row);
                placed.add(id);
            }
        }
        int displayed = 0;
        int cursor = 0;
        List<String> order = new ArrayList<>(found);
        order.sort(Comparator.comparingInt(F2vPack::carrierRank).thenComparing(Comparator.naturalOrder()));
        for (String id : order) {
            if (placed.contains(id)) {
                continue;
            }
            while (cursor < capacity && used.contains(slotKey(slotAt(cursor)))) {
                cursor++;
            }
            VisualBlock row;
            if (displayOnly.contains(id) || cursor >= capacity) {
                // the slot families are full: the display family takes it, unbounded
                row = new VisualBlock(id, DISPLAY_FAMILY, 0);
                displayed++;
            } else {
                VisualBlock slot = slotAt(cursor);
                row = new VisualBlock(id, slot.instrument(), slot.note());
                used.add(slotKey(slot));
            }
            effective.add(row);
            ledger.add(row);
            placed.add(id);
        }
        effective.sort(BLOCK_ORDER);
        ledger.sort(BLOCK_ORDER);
        return new CarrierPlan(effective, ledger, notes);
    }

    /**
     * Fresh allocations favour the owner's Tier 0 mods (docs/MODPACK.md, the parity law:
     * Create first), then the rest by id. Plain alphabetical order would starve create:
     * behind ae2 and alexsmobs in a full pack. Ledger rows are never re-ranked.
     */
    static final List<String> CARRIER_PRIORITY = List.of("create", "biomesoplenty", "dynamictrees", "combat_roll");

    static int carrierRank(String moddedId) {
        int colon = moddedId.indexOf(':');
        int rank = colon > 0 ? CARRIER_PRIORITY.indexOf(moddedId.substring(0, colon)) : -1;
        return rank < 0 ? CARRIER_PRIORITY.size() : rank;
    }

    private static final Comparator<VisualBlock> BLOCK_ORDER = Comparator
            .comparing(VisualBlock::moddedBlockId)
            .thenComparing(VisualBlock::instrument)
            .thenComparingInt(VisualBlock::note);

    /** The slot at a dense index: instrument-major over CARRIER_INSTRUMENTS, notes 1..24. */
    static VisualBlock slotAt(int index) {
        if (index >= CARRIER_CAPACITY) {
            int m = index - CARRIER_CAPACITY;
            int masks = MUSHROOM_MASK_MAX - MUSHROOM_MASK_MIN + 1;
            return new VisualBlock("", MUSHROOM_HOSTS.get(m / masks), MUSHROOM_MASK_MIN + m % masks);
        }
        int notes = CARRIER_NOTE_MAX - CARRIER_NOTE_MIN + 1;
        return new VisualBlock("", CARRIER_INSTRUMENTS.get(index / notes), CARRIER_NOTE_MIN + index % notes);
    }

    private static String slotKey(VisualBlock row) {
        return row.key();
    }

    private static boolean validSlot(VisualBlock row) {
        if (row.isDisplay()) {
            return row.moddedBlockId().indexOf(':') > 0;
        }
        if (row.isMushroom()) {
            return row.note() >= MUSHROOM_MASK_MIN && row.note() <= MUSHROOM_MASK_MAX;
        }
        return CARRIER_INSTRUMENTS.contains(row.instrument()) && row.note() >= 0 && row.note() <= CARRIER_NOTE_MAX;
    }

    /**
     * Every mod block a jar ships a blockstate for, as {@code ns:path}. The minecraft
     * namespace is vanilla, never a carrier candidate. A block with no blockstate JSON
     * cannot be discovered this way (documented limit).
     */
    static Set<String> discoverBlockIds(List<Path> jars) throws IOException {
        Set<String> out = new TreeSet<>();
        for (Path jar : jars) {
            try (ZipFile zf = new ZipFile(jar.toFile())) {
                var entries = zf.entries();
                while (entries.hasMoreElements()) {
                    String name = entries.nextElement().getName();
                    if (!name.startsWith("assets/") || !name.endsWith(".json")) {
                        continue;
                    }
                    int slash = name.indexOf('/', "assets/".length());
                    if (slash < 0) {
                        continue;
                    }
                    String ns = name.substring("assets/".length(), slash);
                    String prefix = "assets/" + ns + "/blockstates/";
                    if (ns.equals("minecraft") || !name.startsWith(prefix)) {
                        continue;
                    }
                    String path = name.substring(prefix.length(), name.length() - ".json".length());
                    if (!path.isEmpty()) {
                        out.add(ns + ":" + path);
                    }
                }
            }
        }
        return out;
    }

    /**
     * Plans the carriers over the mod jars in {@code modsDir}. With {@code persist}, writes
     * the ledger ({@code carriers.tsv}, kept across restarts) into {@code f2vDir}; it is
     * rewritten only when its content changes.
     */
    /**
     * The mushroom family is OFF unless {@code -Dcim.f2v.mushroomCarriers=true}: vanilla
     * placement and neighbour updates can reach all 64 face states, and worldgen (huge
     * mushrooms, mushroom islands) produces some of them, so a mushroom carrier would re-draw
     * vanilla terrain that shares its state. Enabling it is blocked on a worldgen state census.
     */
    static boolean mushroomCarriersEnabled() {
        return Boolean.getBoolean("cim.f2v.mushroomCarriers");
    }

    /** The ids of the jars' multipart blockstates (S5): they take the display family, one display per part. */
    static Set<String> multipartIds(List<Path> jars, Collection<String> ids) throws IOException {
        Set<String> out = new TreeSet<>();
        try (JarCache cache = new JarCache(jars)) {
            for (String id : ids) {
                if (KIND_MULTIPART.equals(resolveBlockVisuals(cache, id).kind())) {
                    out.add(id);
                }
            }
        }
        return out;
    }

    static CarrierPlan carrierPlan(Path f2vDir, Path modsDir, List<VisualBlock> manifest,
                                   boolean persist) throws IOException {
        Path ledgerFile = f2vDir.resolve(CARRIER_LEDGER);
        List<Path> jars = listJars(modsDir);
        Set<String> discovered = new TreeSet<>(discoverBlockIds(jars));
        CarrierPlan plan = planCarriers(discovered, manifest, readBlockManifest(ledgerFile),
                mushroomCarriersEnabled(), multipartIds(jars, discovered));
        if (persist) {
            Files.createDirectories(f2vDir);
            writeIfChanged(ledgerFile, blockRowsText(LEDGER_HEADER, plan.ledger()));
        }
        return plan;
    }

    /** Writes the rows a build emitted ({@link Result#blocks()}) for the HUD to read. */
    static void writeResolvedBlocks(Path f2vDir, List<VisualBlock> emitted) throws IOException {
        Files.createDirectories(f2vDir);
        writeIfChanged(f2vDir.resolve(RESOLVED_BLOCKS), blockRowsText(RESOLVED_HEADER, emitted));
    }

    /**
     * The block rows the running pack was built from: the resolved plan when a build wrote
     * it, else the manifest. The HUD and the boot fast path read through this.
     */
    public static List<VisualBlock> readEffectiveBlocks(Path f2vDir) throws IOException {
        Path resolved = f2vDir.resolve(RESOLVED_BLOCKS);
        return Files.isRegularFile(resolved)
                ? readBlockManifest(resolved)
                : readBlockManifest(f2vDir.resolve("visual-blocks.tsv"));
    }

    private static String blockRowsText(String header, List<VisualBlock> rows) {
        StringBuilder sb = new StringBuilder(header);
        for (VisualBlock r : rows) {
            sb.append(r.moddedBlockId()).append('\t').append(r.instrument())
                    .append('\t').append(r.isMushroom() ? mushroomBits(r.note()) : Integer.toString(r.note()))
                    .append('\n');
        }
        return sb.toString();
    }

    private static void writeIfChanged(Path file, String text) throws IOException {
        if (Files.isRegularFile(file) && Files.readString(file, StandardCharsets.UTF_8).equals(text)) {
            return;
        }
        Files.writeString(file, text, StandardCharsets.UTF_8);
    }

    private static Result withNotes(Result r, List<String> notes) {
        if (notes.isEmpty()) {
            return r;
        }
        List<String> warnings = new ArrayList<>(r.warnings());
        warnings.addAll(notes);
        return new Result(r.items(), r.blocks(), r.sha1(), r.entryCount(), warnings, r.gallery(), r.placeholders(), r.tally());
    }

    /**
     * The block model a note-block carrier renders: the mod's own blockstate DEFAULT
     * variant (the "" key, else the first sorted key; a multipart's first part), copied
     * with its parent graph. A block without a usable blockstate falls back to the
     * models/block/&lt;path&gt; probe that manifest rows always used.
     */
    private static String resolveBlockModel(JarCache cache, List<Path> jars, String moddedId,
                                            TreeMap<String, byte[]> entries, List<String> warnings)
            throws IOException {
        int colon = moddedId.indexOf(':');
        if (colon > 0) {
            byte[] bs = cache.read("assets/" + moddedId.substring(0, colon) + "/blockstates/"
                    + moddedId.substring(colon + 1) + ".json");
            String model = bs == null ? null : defaultBlockstateModel(new String(bs, StandardCharsets.UTF_8));
            if (model != null) {
                String ref = copyModelRef(cache, model, entries, warnings);
                if (ref != null) {
                    return ref;
                }
                warnings.add("blockstate model missing in jars: " + model + " (" + moddedId + ")");
            }
        }
        return resolveAndCopyBlockGraph(jars, moddedId, entries, warnings);
    }

    /** Copies a {@code ns:path} model's parent graph from the first jar carrying it; vanilla refs pass through. */
    private static String copyModelRef(JarCache cache, String ref, TreeMap<String, byte[]> entries,
                                       List<String> warnings) throws IOException {
        int colon = ref.indexOf(':');
        String ns = colon > 0 ? ref.substring(0, colon) : "minecraft";
        String path = colon > 0 ? ref.substring(colon + 1) : ref;
        if (ns.equals("minecraft")) {
            return ref; // vanilla model: the client carries it
        }
        String file = "assets/" + ns + "/models/" + path + ".json";
        for (Path jar : cache.paths()) {
            ZipFile zf = cache.zip(jar);
            ZipEntry e = zf.getEntry(file);
            if (e != null) {
                byte[] bytes = zf.getInputStream(e).readAllBytes();
                entries.putIfAbsent(file, bytes);
                copyParentGraph(zf, cache.paths(), file, bytes, entries, warnings, 0);
                return ref;
            }
        }
        return null;
    }

    /** The default state's model ref in a blockstate JSON, or null when there is none or it does not parse. */
    static String defaultBlockstateModel(String json) {
        try {
            JsonObject obj = JsonParser.parseString(json).getAsJsonObject();
            if (obj.has("variants") && obj.get("variants").isJsonObject()) {
                JsonObject variants = obj.getAsJsonObject("variants");
                JsonElement pick = variants.get("");
                if (pick == null) {
                    List<String> keys = new ArrayList<>(variants.keySet());
                    if (keys.isEmpty()) {
                        return null;
                    }
                    Collections.sort(keys);
                    pick = variants.get(keys.get(0));
                }
                return modelOf(pick);
            }
            if (obj.has("multipart") && obj.get("multipart").isJsonArray()) {
                for (JsonElement part : obj.getAsJsonArray("multipart")) {
                    if (part.isJsonObject() && part.getAsJsonObject().has("apply")) {
                        String model = modelOf(part.getAsJsonObject().get("apply"));
                        if (model != null) {
                            return model;
                        }
                    }
                }
            }
            return null;
        } catch (RuntimeException e) {
            return null; // malformed JSON or wrong shape: the caller falls back
        }
    }

    private static String modelOf(JsonElement e) {
        if (e == null) {
            return null;
        }
        if (e.isJsonArray()) {
            return e.getAsJsonArray().isEmpty() ? null : modelOf(e.getAsJsonArray().get(0));
        }
        if (e.isJsonObject() && e.getAsJsonObject().has("model")
                && e.getAsJsonObject().get("model").isJsonPrimitive()) {
            return e.getAsJsonObject().get("model").getAsString();
        }
        return null;
    }

    /** Blockstate visual kinds (per-state visuals, S1). */
    static final String KIND_SINGLE = "single";
    static final String KIND_ROTATION = "rotation";
    static final String KIND_MULTI = "multi";
    static final String KIND_MULTIPART = "multipart";
    static final String KIND_NONE = "none";

    /**
     * One look entry of a blockstate. For a variants entry {@code variantKey} is the
     * normalized property key ("" for the single key); for a multipart apply alternative it
     * is the canonical {@code when} JSON ("" when the part is unconditional). {@code model}
     * is {@code ns:path}; a bare model id is in the minecraft namespace, as the pack reads it.
     */
    record BlockstateLook(String variantKey, String model, int x, int y, boolean uvlock, int weight, int part) {
    }

    /** The looks of one blockstate; {@code kind} is single, rotation, multi, multipart or none. */
    record BlockstateVisuals(String kind, List<BlockstateLook> looks) {
        /** Distinct (model, x, y, uvlock) looks: how many different renders the block can show. */
        int lookCount() {
            Set<String> distinct = new HashSet<>();
            for (BlockstateLook l : looks) {
                distinct.add(l.model() + "|" + l.x() + "|" + l.y() + "|" + l.uvlock());
            }
            return distinct.size();
        }
    }

    /**
     * The looks of a modded block, read from its blockstate JSON in the first jar that
     * carries it. A block without a blockstate, or one that does not parse, is kind none.
     */
    static BlockstateVisuals resolveBlockVisuals(JarCache cache, String moddedId) throws IOException {
        int colon = moddedId.indexOf(':');
        if (colon <= 0) {
            return new BlockstateVisuals(KIND_NONE, List.of());
        }
        byte[] bs = cache.read("assets/" + moddedId.substring(0, colon) + "/blockstates/"
                + moddedId.substring(colon + 1) + ".json");
        return bs == null ? new BlockstateVisuals(KIND_NONE, List.of())
                : parseBlockstateVisuals(new String(bs, StandardCharsets.UTF_8));
    }

    /**
     * Parses a blockstate JSON into its looks and classifies it. A {@code variants} object
     * wins over {@code multipart}, as in the vanilla loader. Pure: no jars, no server classes.
     */
    static BlockstateVisuals parseBlockstateVisuals(String json) {
        try {
            JsonObject obj = JsonParser.parseString(json).getAsJsonObject();
            List<BlockstateLook> looks = new ArrayList<>();
            if (obj.has("variants") && obj.get("variants").isJsonObject()) {
                // keys normalized (props sorted) and merged, then sorted: deterministic order
                TreeMap<String, List<JsonElement>> byKey = new TreeMap<>();
                for (Map.Entry<String, JsonElement> v : obj.getAsJsonObject("variants").entrySet()) {
                    byKey.computeIfAbsent(normalizeVariantKey(v.getKey()), k -> new ArrayList<>())
                            .addAll(alternatives(v.getValue()));
                }
                for (Map.Entry<String, List<JsonElement>> k : byKey.entrySet()) {
                    for (JsonElement e : k.getValue()) {
                        BlockstateLook look = look(k.getKey(), e);
                        if (look != null) {
                            looks.add(look);
                        }
                    }
                }
                return new BlockstateVisuals(variantKind(looks), looks);
            }
            if (obj.has("multipart") && obj.get("multipart").isJsonArray()) {
                int applicable = 0;
                for (JsonElement p : obj.getAsJsonArray("multipart")) {
                    if (!p.isJsonObject() || !p.getAsJsonObject().has("apply")) {
                        continue;
                    }
                    JsonObject part = p.getAsJsonObject();
                    String when = part.has("when") ? canonicalJson(part.get("when")) : "";
                    int partIndex = applicable++; // the part's index among the parts that apply
                    for (JsonElement e : alternatives(part.get("apply"))) {
                        BlockstateLook look = look(when, e, partIndex);
                        if (look != null) {
                            looks.add(look);
                        }
                    }
                }
                return new BlockstateVisuals(looks.isEmpty() ? KIND_NONE : KIND_MULTIPART, looks);
            }
            return new BlockstateVisuals(KIND_NONE, List.of());
        } catch (RuntimeException e) {
            return new BlockstateVisuals(KIND_NONE, List.of()); // malformed JSON or wrong shape
        }
    }

    /** single: one model, one x/y; rotation: one model, several x/y; multi: several models. */
    private static String variantKind(List<BlockstateLook> looks) {
        if (looks.isEmpty()) {
            return KIND_NONE;
        }
        Set<String> models = new HashSet<>();
        Set<String> rotations = new HashSet<>();
        for (BlockstateLook l : looks) {
            models.add(l.model());
            rotations.add(l.x() + "," + l.y());
        }
        if (models.size() > 1) {
            return KIND_MULTI;
        }
        return rotations.size() > 1 ? KIND_ROTATION : KIND_SINGLE;
    }

    /** Property key with its {@code k=v} pairs sorted; "" stays "" (the single key). */
    static String normalizeVariantKey(String key) {
        if (key.isEmpty()) {
            return "";
        }
        List<String> props = new ArrayList<>(List.of(key.split(",")));
        Collections.sort(props);
        return String.join(",", props);
    }

    /** A variant value or multipart apply: one object, or an array of weighted alternatives. */
    private static List<JsonElement> alternatives(JsonElement e) {
        List<JsonElement> out = new ArrayList<>();
        if (e == null) {
            return out;
        }
        if (e.isJsonArray()) {
            e.getAsJsonArray().forEach(out::add);
        } else {
            out.add(e);
        }
        return out;
    }

    private static BlockstateLook look(String variantKey, JsonElement e) {
        return look(variantKey, e, 0);
    }

    private static BlockstateLook look(String variantKey, JsonElement e, int part) {
        if (!e.isJsonObject()) {
            return null;
        }
        JsonObject o = e.getAsJsonObject();
        String model = modelOf(o);
        if (model == null) {
            return null;
        }
        return new BlockstateLook(variantKey, model.indexOf(':') < 0 ? "minecraft:" + model : model,
                intField(o, "x", 0), intField(o, "y", 0), boolField(o, "uvlock"), intField(o, "weight", 1), part);
    }

    private static int intField(JsonObject o, String name, int dflt) {
        JsonElement v = o.get(name);
        return v != null && v.isJsonPrimitive() && v.getAsJsonPrimitive().isNumber() ? v.getAsInt() : dflt;
    }

    private static boolean boolField(JsonObject o, String name) {
        JsonElement v = o.get(name);
        return v != null && v.isJsonPrimitive() && v.getAsBoolean();
    }

    /** Deterministic JSON: object keys sorted, arrays in author order, no whitespace. */
    static String canonicalJson(JsonElement e) {
        if (e == null || e.isJsonNull()) {
            return "null";
        }
        if (e.isJsonObject()) {
            StringBuilder sb = new StringBuilder("{");
            boolean first = true;
            for (Map.Entry<String, JsonElement> m : new TreeMap<>(e.getAsJsonObject().asMap()).entrySet()) {
                if (!first) {
                    sb.append(',');
                }
                first = false;
                sb.append(jsonString(m.getKey())).append(':').append(canonicalJson(m.getValue()));
            }
            return sb.append('}').toString();
        }
        if (e.isJsonArray()) {
            StringBuilder sb = new StringBuilder("[");
            boolean first = true;
            for (JsonElement x : e.getAsJsonArray()) {
                if (!first) {
                    sb.append(',');
                }
                first = false;
                sb.append(canonicalJson(x));
            }
            return sb.append(']').toString();
        }
        return e.getAsJsonPrimitive().isString() ? jsonString(e.getAsString()) : e.getAsJsonPrimitive().toString();
    }

    private static String jsonString(String s) {
        StringBuilder sb = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\t' -> sb.append("\\t");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        return sb.append('"').toString();
    }

    /** The per-look TSV ({@link #BLOCK_VARIANTS}); one row per look, blocks in id order. */
    static final String BLOCK_VARIANTS = "visual-block-variants.tsv";
    static final String BLOCK_VARIANTS_HEADER = "block_id\tkind\tvariant_key\tmodel\tx\ty\tuvlock\n";

    static String blockVariantsText(Map<String, BlockstateVisuals> byBlock) {
        StringBuilder sb = new StringBuilder(BLOCK_VARIANTS_HEADER);
        for (Map.Entry<String, BlockstateVisuals> b : new TreeMap<>(byBlock).entrySet()) {
            for (BlockstateLook l : b.getValue().looks()) {
                sb.append(b.getKey()).append('\t').append(b.getValue().kind()).append('\t')
                        .append(l.variantKey()).append('\t').append(l.model()).append('\t')
                        .append(l.x()).append('\t').append(l.y()).append('\t')
                        .append(l.uvlock() ? "true" : "false").append('\n');
            }
        }
        return sb.toString();
    }

    /** The per-look runtime table (S2): {@link #BLOCK_LOOKS}; one row per look alternative of a multi-look block. */
    static final String BLOCK_LOOKS = "visual-block-looks.tsv";
    static final String BLOCK_LOOKS_HEADER = "block_id\tvariant_key\tweight\titem_model\trot_x\trot_y\n";

    /**
     * docs/bugs.md #13 THE LIVE BIOME TINT, the colormap artifact: the vanilla grass/foliage
     * colormap PNGs (the client jar's own 256x256 grids, base64) the plugin re-injects into
     * the vanilla {@code GrassColor.init}/{@code FoliageColor.init} on the server side —
     * the same common classes, the same pixels, so the plugin's biome color = the client's
     * own. Optional: a jar set without the client jar writes nothing (the display defs'
     * vanilla-grass defaults stand).
     */
    public static final String COLORMAPS = "visual-colormaps.tsv";
    public static final String COLORMAPS_HEADER = "# docs/bugs.md #13: the vanilla colormap PNGs (base64), the server-side tint tables\n"
            + "# table\tbase64\n";

    /** The colormap rows of {@code jars} (the client jar among them): grass + foliage base64. */
    static String colormapText(List<Path> jars) {
        StringBuilder sb = new StringBuilder(COLORMAPS_HEADER);
        for (String table : new String[]{"grass", "foliage"}) {
            for (Path jar : jars) {
                try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(jar.toFile())) {
                    java.util.zip.ZipEntry e = zip.getEntry(
                            "assets/minecraft/textures/colormap/" + table + ".png");
                    if (e == null) {
                        continue;
                    }
                    byte[] png = zip.getInputStream(e).readAllBytes();
                    if (png.length == 0) {
                        continue;
                    }
                    sb.append(table).append('\t')
                            .append(java.util.Base64.getEncoder().encodeToString(png)).append('\n');
                    break; // the first jar that carries the table (the client jar order rides)
                } catch (IOException readFailed) {
                    // the next jar rides
                }
            }
        }
        return sb.toString();
    }

    /**
     * The per-part runtime table (S5): {@link #BLOCK_PARTS}; one row per alternative of each applicable
     * part of a multipart block, parts in blockstate order. The when column is the canonical JSON ("" when
     * the part is unconditional); rot is 0/0 for baked looks, as in {@link #BLOCK_LOOKS}.
     */
    static final String BLOCK_PARTS = "visual-block-parts.tsv";
    static final String BLOCK_PARTS_HEADER = "block_id\tpart\twhen\tweight\titem_model\trot_x\trot_y\n";

    static String blockPartsText(Map<String, BlockstateVisuals> byBlock) {
        StringBuilder sb = new StringBuilder(BLOCK_PARTS_HEADER);
        for (Map.Entry<String, BlockstateVisuals> b : new TreeMap<>(byBlock).entrySet()) {
            if (!KIND_MULTIPART.equals(b.getValue().kind())) {
                continue;
            }
            for (BlockstateLook l : b.getValue().looks()) {
                boolean baked = isBakedLook(l);
                sb.append(b.getKey()).append('\t').append(l.part()).append('\t').append(l.variantKey()).append('\t')
                        .append(l.weight()).append('\t').append(lookItemModel(l)).append('\t')
                        .append(baked ? 0 : l.x()).append('\t').append(baked ? 0 : l.y()).append('\n');
            }
        }
        return sb.toString();
    }

    /** A uvlock look with an x or y rotation: its model is pre-baked (GalleryPack.bakeUvlockDisplayModel). */
    static boolean isBakedLook(BlockstateLook l) {
        return l.uvlock() && (l.x() != 0 || l.y() != 0);
    }

    /** The bake key of a baked look: {@code <ns>/<path>_x<X>_y<Y>} (the models/items path under _display_uv). */
    static String displayUvKey(String modelRef, int x, int y) {
        int colon = modelRef.indexOf(':');
        return modelRef.substring(0, colon) + "/" + modelRef.substring(colon + 1) + "_x" + x + "_y" + y;
    }

    /** The item_model key of a baked look: {@code c-imagine:_display_uv/<ns>/<path>_x<X>_y<Y>}. */
    public static String displayUvItemModel(String modelRef, int x, int y) {
        return ALLOCATED_NS + ":" + GalleryPack.DISPLAY_UV_DIR + "/" + displayUvKey(modelRef, x, y);
    }

    /** The items/ definition path of a baked look: {@code assets/c-imagine/items/_display_uv/<ns>/<path>_x<X>_y<Y>.json}. */
    static String displayUvItemDefPath(String modelRef, int x, int y) {
        return "assets/" + ALLOCATED_NS + "/items/" + GalleryPack.DISPLAY_UV_DIR + "/"
                + displayUvKey(modelRef, x, y) + ".json";
    }

    /** The item_model key a look renders with: the baked model, or its base model's display item. */
    static String lookItemModel(BlockstateLook l) {
        return isBakedLook(l) ? displayUvItemModel(l.model(), l.x(), l.y()) : displayItemModel(l.model());
    }

    /**
     * The look table text: one row per look of every rotation or multi block, in block id then
     * look order. Baked looks carry rot 0/0 (their geometry is already rotated); the rest carry the
     * runtime rotation the display transform applies (S3).
     */
    static String blockLooksText(Map<String, BlockstateVisuals> byBlock) {
        StringBuilder sb = new StringBuilder(BLOCK_LOOKS_HEADER);
        for (Map.Entry<String, BlockstateVisuals> b : new TreeMap<>(byBlock).entrySet()) {
            String kind = b.getValue().kind();
            if (!KIND_ROTATION.equals(kind) && !KIND_MULTI.equals(kind)) {
                continue;
            }
            for (BlockstateLook l : b.getValue().looks()) {
                boolean baked = isBakedLook(l);
                sb.append(b.getKey()).append('\t').append(l.variantKey()).append('\t')
                        .append(l.weight()).append('\t').append(lookItemModel(l)).append('\t')
                        .append(baked ? 0 : l.x()).append('\t').append(baked ? 0 : l.y()).append('\n');
            }
        }
        return sb.toString();
    }

    /**
     * S2: the display items of the multi-look blocks. Every base model a non-baked look uses gets an
     * items/ definition under {@code _display/} (composite when it carries elements, as the display
     * family does); every baked uvlock look gets its rotated model and an items/ definition under
     * {@code _display_uv/}. Deterministic: blocks in id order, looks in table order.
     */
    /** The kinds whose looks get display items and the look table: rotation, multi and multipart. */
    static boolean hasLooks(String kind) {
        return KIND_ROTATION.equals(kind) || KIND_MULTI.equals(kind) || KIND_MULTIPART.equals(kind);
    }

    private static void emitPerStateDisplays(List<Path> jars, JarCache blockJars, Map<String, BlockstateVisuals> looks,
                                             TreeMap<String, byte[]> entries, int[] compositeNo,
                                             Map<String, String> alphaBySprite, List<String> warnings)
            throws IOException {
        Set<String> done = new TreeSet<>();
        for (Map.Entry<String, BlockstateVisuals> b : new TreeMap<>(looks).entrySet()) {
            if (!hasLooks(b.getValue().kind())) {
                continue;
            }
            for (BlockstateLook l : b.getValue().looks()) {
                if (!done.add(lookItemModel(l))) {
                    continue;
                }
                String ref = copyModelRef(blockJars, l.model(), entries, warnings);
                if (ref == null) {
                    warnings.add("per-state look: model missing in jars: " + l.model() + " (" + b.getKey() + ")");
                    continue;
                }
                if (isBakedLook(l)) {
                    String baked = GalleryPack.bakeUvlockDisplayModel(jars, ref, l.x(), l.y(),
                            displayUvKey(ref, l.x(), l.y()), entries, warnings);
                    if (baked != null) {
                        putDisplayItem(entries, displayUvItemDefPath(ref, l.x(), l.y()),
                                allocatedItemDef(baked).getBytes(StandardCharsets.UTF_8), warnings);
                    }
                    continue;
                }
                String model = ref;
                String renderType = GalleryPack.blockAlphaRenderType(jars, ref, warnings, alphaBySprite);
                java.util.Set<Integer> liveTintIndices = java.util.Set.of();
                if (GalleryPack.chainHasElements(jars, ref, warnings)) {
                    // docs/bugs.md #5: the DISPLAY route's composite is world-lit — the plugin's
                    // live brightness lights it (the GUI/inv lanes keep the identity floor)
                    int no = compositeNo[0]++;
                    String composite = safeItemComposite(jars, ref, no, entries, warnings, true);
                    if (composite != null) {
                        model = composite;
                        // docs/bugs.md #13: the model's own tintindex'd faces ride the live biome tint
                        liveTintIndices = emittedTintIndices(entries, composite, warnings);
                        if (!renderType.equals("solid")) {
                            GalleryPack.setCompositeRenderType(entries, composite, renderType);
                        }
                    } else {
                        // 14-e263: the raw model rides — bind its unbound element
                        // refs the same way the item route does (the host def
                        // aborts on one unbound key otherwise)
                        GalleryPack.bindUnboundElementRefs(ref, jars, entries, warnings);
                    }
                }
                putDisplayItem(entries, displayItemDefPath(ref), allocatedItemDef(model, liveTintIndices).getBytes(StandardCharsets.UTF_8),
                        warnings);
            }
        }
    }

    /** Writes a display items/ definition unless one already holds a different body (then the collision is logged). */
    private static void putDisplayItem(TreeMap<String, byte[]> entries, String path, byte[] body, List<String> warnings) {
        byte[] prev = entries.get(path);
        if (prev == null) {
            entries.put(path, body);
        } else if (!Arrays.equals(prev, body)) {
            warnings.add("per-state display item collision: " + path + " (kept the first)");
        }
    }

    /**
     * Read {@code visual-equipment.tsv}: {@code assetId<TAB>layer1Path[
     * <TAB>layer2Path]} where the paths are relative to {@code assets/<ns>/}
     * inside a mod jar (legacy 1.21.1 armor texture locations). Optional;
     * missing file = no equipment assets.
     */
    public static List<EquipmentAsset> readEquipmentManifest(Path tsv) throws IOException {
        List<EquipmentAsset> rows = new ArrayList<>();
        if (!Files.isRegularFile(tsv)) {
            return rows;
        }
        for (String line : Files.readAllLines(tsv, StandardCharsets.UTF_8)) {
            String t = line.trim();
            if (t.isEmpty() || t.startsWith("#")) {
                continue;
            }
            String[] parts = t.split("\t", -1);
            if (parts.length < 2) {
                continue;
            }
            rows.add(new EquipmentAsset(parts[0].trim(), parts[1].trim(),
                    parts.length >= 3 && !parts[2].isBlank()
                            ? parts[2].trim() : null));
        }
        rows.sort(Comparator.comparing(EquipmentAsset::assetId));
        return rows;
    }

    /**
     * Read {@code visual-palettes.tsv}: {@code moddedItem<TAB>baseSprite<TAB>
     * paletteKeyPng<TAB>separator<TAB>variants} where {@code variants} is
     * {@code suffix=permPng[;suffix2=permPng2]}. Optional; missing file = no
     * palette recolors. The PNG paths are FULL jar resource paths
     * ({@code ns:textures/palettes/<name>.png}); in the atlas json they are
     * emitted as sprite-space ids ({@code ns:palettes/<name>}).
     */
    public static List<PaletteRow> readPaletteManifest(Path tsv) throws IOException {
        List<PaletteRow> rows = new ArrayList<>();
        if (!Files.isRegularFile(tsv)) {
            return rows;
        }
        for (String line : Files.readAllLines(tsv, StandardCharsets.UTF_8)) {
            String t = line.trim();
            if (t.isEmpty() || t.startsWith("#")) {
                continue;
            }
            String[] parts = t.split("\t", -1);
            if (parts.length < 5 || parts[3].isBlank()) {
                continue;
            }
            Map<String, String> variants = new TreeMap<>();
            for (String v : parts[4].split(";", -1)) {
                int eq = v.indexOf('=');
                if (eq <= 0) {
                    continue;
                }
                variants.put(v.substring(0, eq).trim(), v.substring(eq + 1).trim());
            }
            if (variants.isEmpty()) {
                continue;
            }
            rows.add(new PaletteRow(parts[0].trim(), parts[1].trim(), parts[2].trim(),
                    parts[3].trim(), variants));
        }
        rows.sort(Comparator.comparing(PaletteRow::moddedItem)
                .thenComparing(PaletteRow::paletteKey));
        return rows;
    }

    /**
     * Read {@code visual-tints.tsv} (the TINT-BAKE channel, produced by
     * scripts/f2v/tint-calibrate.py): {@code texRef<TAB>r<TAB>g<TAB>b[
     * <TAB>evidence]} — one calibrated per-channel MULTIPLY per modded
     * TEXTURE ref (the pack can only apply a tint at texture granularity,
     * so the calibrator keys the table by texture, with the source
     * block/item state carried in the ignored evidence column). 14-db: the
     * table also carries STATE-keyed rows ({@code ns:block[props]} — the
     * state-keyed fallback for the multi/unresolved-texture states whose
     * per-texture fold was refused); a state row's canonical property-order
     * spelling binds as an alias (the same rule readEmissiveManifest
     * carries), the raw key keeps priority. Optional;
     * MISSING FILE = empty table = today's behavior byte-for-byte (no bake,
     * no pack delta). Malformed rows are skipped. {@code #} comments blank.
     */
    public static Map<String, double[]> readTintManifest(Path tsv) throws IOException {
        Map<String, double[]> map = new TreeMap<>();
        if (!Files.isRegularFile(tsv)) {
            return map;
        }
        for (String line : Files.readAllLines(tsv, StandardCharsets.UTF_8)) {
            String t = line.trim();
            if (t.isEmpty() || t.startsWith("#")) {
                continue;
            }
            String[] parts = t.split("\t", -1);
            if (parts.length < 4 || parts[0].isBlank()) {
                continue;
            }
            try {
                double[] tint = new double[]{
                        Double.parseDouble(parts[1].trim()),
                        Double.parseDouble(parts[2].trim()),
                        Double.parseDouble(parts[3].trim())};
                boolean sane = true;
                for (double v : tint) {
                    if (!(v >= 0.0) || v > 4.0) {
                        sane = false;
                        break;
                    }
                }
                if (sane) {
                    String key = parts[0].trim();
                    map.putIfAbsent(key, tint);
                    // the CANONICAL spelling binds as an alias — the same rule
                    // readEmissiveManifest carries (14-db): the manifest walk
                    // and the table may order the same state's properties
                    // differently, and applyStateTint's lookup (exact, then
                    // canonical) needs both spellings present. The raw key
                    // keeps priority (putIfAbsent, first row wins —
                    // deterministic file order); a texture ref (no '[') maps
                    // to itself, so the texture rows are unaffected.
                    map.putIfAbsent(GalleryPack.canonicalState(key), tint);
                }
            } catch (NumberFormatException ignored) {
                // a malformed row is skipped, never fatal
            }
        }
        return map;
    }

    /**
     * Read {@code visual-emissive.tsv} (the EMISSIVE-BAKE channel, the gallery
     * LIGHTMAP class): {@code stateId<TAB>level[<TAB>evidence]} — one
     * {@code light_emission} level 0-15 per measured-RED blockstate string
     * (the 1.21.2+ block-model ELEMENT property, "defines the minimum light
     * level that the element can receive" — purely visual). The composite
     * emit bakes the level onto EVERY element of that state's emitted model
     * JSON. Optional; MISSING FILE = empty table = today's behavior
     * byte-for-byte (the mirror contract of {@link #readTintManifest}).
     * Malformed rows are skipped. {@code #} comments blank.
     */
    public static Map<String, Integer> readEmissiveManifest(Path tsv) throws IOException {
        Map<String, Integer> map = new TreeMap<>();
        if (!Files.isRegularFile(tsv)) {
            return map;
        }
        for (String line : Files.readAllLines(tsv, StandardCharsets.UTF_8)) {
            String t = line.trim();
            if (t.isEmpty() || t.startsWith("#")) {
                continue;
            }
            String[] parts = t.split("\t", -1);
            if (parts.length < 2 || parts[0].isBlank()) {
                continue;
            }
            try {
                int level = Integer.parseInt(parts[1].trim());
                if (level >= 0 && level <= 15) {
                    String key = parts[0].trim();
                    map.putIfAbsent(key, level);
                    // the CANONICAL spelling binds as an alias: the manifest
                    // walk and the table may order the same properties
                    // differently. The raw key keeps priority (putIfAbsent),
                    // first row wins — deterministic file order.
                    map.putIfAbsent(GalleryPack.canonicalState(key), level);
                }
            } catch (NumberFormatException ignored) {
                // a malformed row is skipped, never fatal
            }
        }
        return map;
    }

    /**
     * Emit the 26.3 equipment surface for one legacy armor texture pair:
     * the {@code equipment/<ns>/<name>.json} definition (humanoid +
     * humanoid_leggings layers) plus the textures at the NEW canonical
     * locations. Returns the entries added (also mutates {@code entries}).
     */
    static int emitEquipment(List<Path> jars, EquipmentAsset asset,
                             TreeMap<String, byte[]> entries,
                             List<String> warnings) throws IOException {
        int colon = asset.assetId().indexOf(':');
        if (colon <= 0) {
            warnings.add("malformed equipment asset id: " + asset.assetId());
            return 0;
        }
        String ns = asset.assetId().substring(0, colon);
        String name = asset.assetId().substring(colon + 1);
        int added = 0;
        // MEASURED (EquipmentClientInfo$Layer bootstrap): the client resolves
        // the layer texture id by KEEPING ITS NAMESPACE and rewriting the
        // path to "textures/entity/equipment/<layer-dir>/<path>.png" —
        // "cimtest:test_armor" lands at
        // assets/cimtest/textures/entity/equipment/humanoid/test_armor.png
        // (NO namespace subdirectory inside the texture tree).
        added += copyEquipmentTexture(jars, ns, asset.legacyLayer1(),
                "assets/" + ns + "/textures/entity/equipment/humanoid/"
                        + name + ".png", entries, warnings);
        if (asset.legacyLayer2() != null) {
            added += copyEquipmentTexture(jars, ns, asset.legacyLayer2(),
                    "assets/" + ns + "/textures/entity/equipment/humanoid_leggings/"
                            + name + ".png", entries, warnings);
        }
        if (added == 0) {
            warnings.add("no armor textures found for " + asset.assetId()
                    + " — equipment asset dropped");
            return 0;
        }
        String json = "{\n"
                + "  \"layers\": {\n"
                + "    \"humanoid\": [\n"
                + "      {\"texture\": \"" + ns + ":" + name + "\"}\n"
                + "    ],\n"
                + "    \"humanoid_leggings\": [\n"
                + "      {\"texture\": \"" + ns + ":" + name + "\"}\n"
                + "    ]\n"
                + "  }\n"
                + "}\n";
        entries.put("assets/" + ns + "/equipment/" + name + ".json",
                json.getBytes(StandardCharsets.UTF_8));
        return added + 1;
    }

    /** Copy one legacy armor texture to a 26.3 equipment texture location. */
    private static int copyEquipmentTexture(List<Path> jars, String ns,
                                            String legacyRelPath, String targetPath,
                                            TreeMap<String, byte[]> entries,
                                            List<String> warnings) throws IOException {
        String source = "assets/" + ns + "/" + legacyRelPath;
        for (Path jar : jars) {
            try (ZipFile zf = new ZipFile(jar.toFile())) {
                ZipEntry e = zf.getEntry(source);
                if (e == null) {
                    continue;
                }
                entries.putIfAbsent(targetPath,
                        zf.getInputStream(e).readAllBytes());
                return 1;
            }
        }
        warnings.add("equipment texture missing: " + source);
        return 0;
    }

    /** Full build with explicit equipment rows (selftest seam). */
    public static Result build(Path modsDir, Path outDir, List<VisualItem> manifestRows,
                               List<EquipmentAsset> equipmentRows)
            throws IOException {
        CarrierPlan plan = carrierPlan(outDir, modsDir,
                readBlockManifest(outDir.resolve("visual-blocks.tsv")), true);
        Result r = withNotes(build(modsDir, outDir, manifestRows, equipmentRows, plan.effective()), plan.notes());
        writeResolvedBlocks(outDir, r.blocks());
        return r;
    }

    /** Full build with explicit equipment + block rows (selftest seam). */
    public static Result build(Path modsDir, Path outDir, List<VisualItem> manifestRows,
                               List<EquipmentAsset> equipmentRows,
                               List<VisualBlock> blockRows)
            throws IOException {
        return build(modsDir, outDir, manifestRows, equipmentRows, blockRows,
                readPaletteManifest(outDir.resolve("visual-palettes.tsv")));
    }

    /** Full build with explicit equipment + block + palette rows (selftest
     *  seam; extra ASSETS jars come from {@code -Dcim.f2v.assetsJars}). */
    public static Result build(Path modsDir, Path outDir, List<VisualItem> manifestRows,
                               List<EquipmentAsset> equipmentRows,
                               List<VisualBlock> blockRows,
                               List<PaletteRow> paletteRows)
            throws IOException {
        return build(modsDir, outDir, manifestRows, equipmentRows, blockRows,
                paletteRows, extraAssets());
    }

    /** CORE build: explicit equipment + block + palette rows + the extra
     *  ASSETS jars (the vanilla client jar in CI). */
    public static Result build(Path modsDir, Path outDir, List<VisualItem> manifestRows,
                               List<EquipmentAsset> equipmentRows,
                               List<VisualBlock> blockRows,
                               List<PaletteRow> paletteRows,
                               List<Path> extraAssets)
            throws IOException {
        Files.createDirectories(outDir);
        List<String> warnings = new ArrayList<>();
        GalleryPack.resetModelScales();
        GalleryPack.resetJarCache();
        ObjMesh.resetBaker();
        GalleryPack.setQuadDir(outDir.resolve("quads"));
        // 14-dz2: the animated-sprite ledger's ONE reset — the build start.
        // The item quad section records before the gallery build runs, the
        // fluid scan records after it; the old clear inside the gallery
        // build wiped both (the animation tsv carried gallery states only).
        GalleryPack.resetAnimatedStates();
        // 15-e99 THE ADOPT TABLES' LAZY LOAD (the build's own two-path, the
        // CLI prelude's law verbatim): the in-process callers (the plugin's
        // rebuildForVerification + the boot-time build) ran with EMPTY
        // tables since e98 — the rebuilt pack silently lost the billboard
        // rows the seed pack carried (the verification sha's own mismatch
        // class) and the null-look route would ride absent the same way.
        // The dig dir carries the committed tables on CI; the outDir hit is
        // the boot's carried copy. An absent table stays the empty law.
        if (particleBillboardTable.isEmpty()) {
            loadParticleBillboardTable(
                    Path.of(System.getProperty("user.dir"), "scripts", "f2v", "dig"),
                    outDir);
        }
        if (particleNulllookTable.isEmpty()) {
            loadParticleNulllookTable(
                    Path.of(System.getProperty("user.dir"), "scripts", "f2v", "dig"),
                    outDir);
        }
        List<VisualItem> baseResolved = assignCmds(manifestRows);

        // PALETTE variant rows (M6 palette channel): one synthetic VisualItem
        // per suffix, riding the BASE row's host in the SAME range_dispatch.
        // Variant cmd = base cmd + 1 + sorted-suffix index (deterministic,
        // collision-checked — the icon legs' pinned cmds never shift). A row
        // with a missing base or ANY cmd collision is dropped WHOLE (a
        // half-emitted palette source would poison the client atlas).
        Map<String, PaletteRow> paletteByVariantId = new HashMap<>();
        List<VisualItem> rows = new ArrayList<>(baseResolved);
        List<Float> usedCmds = new ArrayList<>();
        for (VisualItem r : baseResolved) {
            usedCmds.add(r.cmd());
        }
        List<PaletteRow> validPalettes = new ArrayList<>();
        for (PaletteRow pr : paletteRows) {
            VisualItem base = null;
            for (VisualItem r : baseResolved) {
                if (r.moddedId().equals(pr.moddedItem())) {
                    base = r;
                    break;
                }
            }
            if (base == null) {
                warnings.add("palette row base item missing in items manifest: "
                        + pr.moddedItem());
                continue;
            }
            int vi = 0;
            List<VisualItem> variantRows = new ArrayList<>();
            boolean clean = true;
            for (Map.Entry<String, String> v : pr.variants().entrySet()) {
                float vcmd = base.cmd() + 1f + vi;
                vi++;
                if (usedCmds.contains(vcmd)) {
                    warnings.add("palette variant cmd collision " + vcmd
                            + " — palette row dropped: " + pr.moddedItem());
                    clean = false;
                    break;
                }
                usedCmds.add(vcmd);
                String vid = pr.moddedItem() + "@" + v.getKey();
                paletteByVariantId.put(vid, pr);
                variantRows.add(new VisualItem(vid, base.hostItem(), vcmd, null));
            }
        if (clean) {
            rows.addAll(variantRows);
            validPalettes.add(pr);
        }
    }

    // CMD-COLLISION GUARD (#114 forensics): a cmd claimed by TWO rows renders
    // ONE arbitrary winner on the client — never both, and the loser's item
    // shows the winner's model (the cross-wired item wall). assignCmds
    // re-owns the gallery-items space uniquely; any REMAINING duplicate (a
    // pinned row landing in another row's space, a palette variant riding a
    // gallery base, a hand-written overlap) drops the LATER row WHOLE — the
    // honest backlog (the join names the empty cell) instead of a
    // cross-wired render.
    Map<String, java.util.Set<Float>> seenCmds = new HashMap<>();
    List<VisualItem> deduped = new ArrayList<>(rows.size());
    for (VisualItem r : rows) {
        String key = r.hostItem() + "\t" + (r.isFloatDispatch() ? "float" : "select");
        java.util.Set<Float> used = seenCmds.computeIfAbsent(key, k -> new java.util.HashSet<>());
        if (!used.add(r.cmd())) {
            warnings.add("cmd collision on host " + r.hostItem() + ": " + r.cmd()
                    + " — later row dropped: " + r.moddedId());
            continue;
        }
        deduped.add(r);
    }
    rows = deduped;

        TreeMap<String, byte[]> entries = new TreeMap<>();
        entries.put("pack.mcmeta", packMcmeta().getBytes(StandardCharsets.UTF_8));
        if (!rows.isEmpty()) {
            // the F2V 2.0 modded post-effect chain rides every non-empty pack
            // 15-e77 THE HONEST ABSENCE (the gallery plugin port): the hud/gui
            // pack contributions rode dev.cim.hud.HudPack (the HUD channel's
            // shader/fonts/carrier) + dev.cim.hud.ScreenPack.contribute (the
            // scanned mod screens' glyph/scene entries) — the owner's engine
            // refactor 43ca41b deleted the whole dev.cim.hud package and no
            // replacement exists yet. The pack builds WITHOUT those entries:
            // the gui channel's screens are honestly absent (the named
            // scene-gap reds stay in the join, never staged away), the
            // post-effect chain itself rides unchanged. The absence rides the
            // pack's own warnings contract (the "f2v pack: warn ..." receipt).
            warnings.add("hud/gui pack contributions absent (the hud stack left"
                    + " the engine, 43ca41b) — the gui screens ride no pack"
                    + " entries, the post-effect chain rides");
            entries.put("assets/c-imagine/post_effect/cimsepia.json",
                    MODDED_CHAIN_JSON.getBytes(StandardCharsets.UTF_8));
        }

        // group rows by host, SPLIT by dispatch kind (one items/ def per host;
        // a mixed host would need a composite select-over-range tree — v2
        // keeps the kinds apart and warns)
        Map<String, List<VisualItem>> byHost = new TreeMap<>();
        for (VisualItem r : rows) {
            String key = r.hostItem() + "\t" + (r.isFloatDispatch() ? "float" : "select");
            byHost.computeIfAbsent(key, k -> new ArrayList<>()).add(r);
        }

        List<Path> jars = listJars(modsDir);
        // vanilla parents resolve from the ASSETS jars (client jar), never
        // shadowing mod jars (mods first, client last, first-match-wins)
        jars.addAll(extraAssets);
        // THE EMISSIVE TABLE loads here (before the item section): the
        // ITEM channel needs it too — the item composite for a glowing
        // modded item (measured: create:refined_radiance, the item-channel
        // join ae=63497) must carry light_emission on its elements the same
        // way the gallery block composite does. Absent file = empty table.
        Map<String, Integer> emissiveTable =
                readEmissiveManifest(outDir.resolve("visual-emissive.tsv"));
        List<String> itemEmissiveBakeLog = new ArrayList<>();
        // 14-e307 THE ITEM TINT-BAKE channel (visual-tints-items.tsv): rows
        // keyed by the MODDED ITEM ID (the state-keyed route, no [props]) or
        // the raw TEXTURE ref — the per-texture row wins over the item row
        // (one multiply per pixel, never two). The flat/composite routes
        // multiply their hosted PRIVATE copies; the quads route carries the
        // 14-e309 NODE TINT (the def's model node, the constant ARGB
        // multiply — the captured meshes' textures are the SHARED hosted
        // copies a sprite multiply cannot touch; the tint = per-item, the
        // client applies it in every context). Absent file = empty table =
        // byte-identical (the mirror contract of visual-tints.tsv).
        Map<String, double[]> itemTintTable =
                readTintManifest(outDir.resolve("visual-tints-items.tsv"));
        List<String> itemTintBakeLog = new ArrayList<>();
        // 14-e309 THE NODE TINT LEDGER: the table's own size rides the report —
        // the #667 receipt (the paper.json carried zero node tints while the
        // unit selftest passed) needs the read-vs-applied split named.
        warnings.add("item tint table rows: " + itemTintTable.size()
                + " (visual-tints-items.tsv)");
        List<Map.Entry<Float, String>> paperFloatEntries = new ArrayList<>();
        // 14-e311 THE RE-EMIT TINT CARRIER: the #669 receipt (the pack's paper.json
        // carried exactly the seed's own 267 tints while the build log printed 13
        // "node tint on" lines) named the third falsifier branch the e310 split
        // missed — the injection RAN and the FIRST itemDef write (the float host
        // branch below) carried tintsForHost, but the gallery/fluid re-emits later
        // in this method rebuild paper.json through the 3-arg itemDef overload,
        // which defaults the tint map to Map.of() — the payload was written once
        // and overwritten twice. The paper host's tint map rides every re-emit
        // now; the map stays empty (= byte-identical output) when the tsv is
        // absent, so the law holds: absent rows = the seed's own bytes only.
        Map<Float, double[]> paperNodeTints = new java.util.HashMap<>();
        int[] compositeNo = {0};
        int manifestResolved = 0;
        int manifestFailed = 0;
        for (Map.Entry<String, List<VisualItem>> host : byHost.entrySet()) {
            String[] keyParts = host.getKey().split("\t");
            String hostItem = keyParts[0];
            boolean floatKind = "float".equals(keyParts[1]);
            if (!hostItem.startsWith("minecraft:")) {
                warnings.add("host " + hostItem + " is not vanilla (minecraft:) — skipped");
                continue;
            }
            List<Map.Entry<Float, String>> entriesForHost = new ArrayList<>();
            List<Map.Entry<String, String>> casesForHost = new ArrayList<>();
            // 14-e309: the per-entry node tints (the quads route's rows — the
            // captured meshes' shared textures cannot take a sprite multiply)
            Map<Float, double[]> tintsForHost = new java.util.HashMap<>();
            for (VisualItem row : host.getValue()) {
                String found = itemModelRef(row.moddedId(), jars, entries, warnings,
                        paletteByVariantId, emissiveTable, itemEmissiveBakeLog, compositeNo,
                        itemTintTable, itemTintBakeLog);
                if (found == null) {
                    if (isNonItemRowId(row.moddedId())) {
                        // 14-pg: a lang-derived row (a description/tooltip key, not an item id)
                        // has no item model by construction: a note, not a failed item.
                        warnings.add("manifest row is a lang key, not an item id: "
                                + row.moddedId() + " — row skipped");
                        continue;
                    }
                    warnings.add("no item model found for " + row.moddedId()
                            + " in any mod jar — row dropped");
                    manifestFailed++;
                    continue;
                }
                manifestResolved++;
                if (ALLOCATABLE.matcher(row.moddedId()).matches()) {
                    entries.put(allocatedItemDefPath(row.moddedId()),
                            allocatedItemDef(found).getBytes(StandardCharsets.UTF_8));
                }
                if (floatKind) {
                    entriesForHost.add(Map.entry(row.cmd(), found));
                    double[] nodeTint = itemTintTable.get(row.moddedId());
                    if (nodeTint != null) {
                        tintsForHost.put(row.cmd(), nodeTint);
                        itemTintBakeLog.add("node tint on " + row.moddedId()
                                + " cmd=" + row.cmd());
                    }
                    if (hostItem.equals("minecraft:paper")) {
                        paperFloatEntries.add(Map.entry(row.cmd(), found));
                    }
                } else {
                    casesForHost.add(Map.entry(row.selectValue(), found));
                }
            }
            String hostPath = hostItem.substring("minecraft:".length());
            if (floatKind) {
                entriesForHost.sort(Map.Entry.comparingByKey());
                // 14-e311: capture the paper host's tint map BEFORE the later
                // re-emits — the gallery/fluid/fluid-cube rebuilds of paper.json
                // must carry the same per-entry tints the first write got.
                if (hostItem.equals("minecraft:paper") && !tintsForHost.isEmpty()) {
                    paperNodeTints.putAll(tintsForHost);
                }
                if (!entriesForHost.isEmpty()) {
                    entries.put("assets/minecraft/items/" + hostPath + ".json",
                            itemDef(hostPath, entriesForHost,
                                    fallbackComposite(hostPath, jars, entries, warnings),
                                    tintsForHost).getBytes(StandardCharsets.UTF_8));
                }
            } else {
                casesForHost.sort(Map.Entry.comparingByKey());
                if (!casesForHost.isEmpty()) {
                    entries.put("assets/minecraft/items/" + hostPath + ".json",
                            selectDef(hostPath, casesForHost,
                                    fallbackComposite(hostPath, jars, entries, warnings)).getBytes(StandardCharsets.UTF_8));
                }
            }
        }

        // ALLOCATED ITEMS (the item channel, no slot budget): every mod item a mod jar ships an
        // item model for, that no manifest row covers, gets its own items/ definition under
        // assets/c-imagine/items/<ns>/<path>.json (the same model chain a manifest row runs). A Paper
        // stack names that definition through item_model on a vanilla host material, so capacity is
        // the item count, not the custom_model_data float space. Sorted candidates keep the bytes and
        // the allocated ledger a pure function of the jars.
        Set<String> manifestIds = new HashSet<>();
        for (VisualItem r : baseResolved) {
            manifestIds.add(r.moddedId());
        }
        List<String> allocatedIds = new ArrayList<>();
        int allocFailed = 0;
        for (String id : itemCandidates(discoverItemIds(listJars(modsDir)), manifestIds)) {
            String found = itemModelRef(id, jars, entries, warnings, Map.of(),
                    emissiveTable, itemEmissiveBakeLog, compositeNo,
                    itemTintTable, itemTintBakeLog);
            if (found == null) {
                allocFailed++;
                continue;
            }
            entries.put(allocatedItemDefPath(id), allocatedItemDef(found,
                    itemTintTable.get(id)).getBytes(StandardCharsets.UTF_8));
            if (itemTintTable.get(id) != null) {
                itemTintBakeLog.add("node tint on allocated " + id);
            }
            allocatedIds.add(id);
        }
        ItemTally tally = new ItemTally(manifestResolved, allocatedIds.size(), manifestFailed + allocFailed);

        // equipment assets (M6 pull-forward): legacy armor textures -> the
        // 26.3 equipment surface, manifest-driven, zero vanilla overrides
        List<Path> equipJars = jars.isEmpty() ? listJars(modsDir) : jars;
        for (EquipmentAsset asset : equipmentRows) {
            // 14-dy: the placeholder ledger attributes equipment fallbacks
            // to the asset id
            GalleryPack.placeholderContext(asset.assetId());
            emitEquipment(equipJars, asset, entries, warnings);
        }

        // GALLERY channel (M5.5, the main pixel gate's ours leg): per-state
        // rows ride the SAME host (paper) range_dispatch as float entries.
        // The model refs resolve INSIDE GalleryPack (direct rows at original
        for (String bake : itemEmissiveBakeLog) {
            warnings.add("item emissive-bake applied: " + bake);
        }
        // 14-e307: the item tint-bake log — the same emit pattern, the absent
        // table = an empty log = zero lines (byte-identical warnings)
        for (String bake : itemTintBakeLog) {
            warnings.add("item tint-bake applied: " + bake);
        }
        // paths, multipart composites under c-imagine:models/gallery/).
        List<GalleryPack.Resolved> gallery = List.of();
        Path galleryManifest = outDir.resolve("visual-gallery.tsv");
        if (Files.isRegularFile(galleryManifest)) {
            List<GalleryPack.Input> galleryInputs =
                    GalleryPack.readManifest(galleryManifest);
            if (!galleryInputs.isEmpty()) {
                // TINT-BAKE channel (scripts/f2v/tint-calibrate.py): the
                // gallery composite emit rewrites tinted sprites to a baked
                // sibling (_cimtint) with the calibrated multiply applied.
                // Absent visual-tints.tsv = empty table = no rewrite, the
                // pack stays byte-identical to today's build.
                Map<String, double[]> tintTable =
                        readTintManifest(outDir.resolve("visual-tints.tsv"));
                // 14-e167 THE PER-CELL MEASURED CALIBRATION (the R-a
                // delivery): the calibrator's per-cell rows
                // (visual-tints-cells.tsv, keyed state@page:c,r) become the
                // per-cell wrapper variants. Absent file = empty table = the
                // byte-identical build (the honest absent-input contract).
                GalleryPack.resetPerCellTints();
                GalleryPack.setPerCellTints(
                        readTintManifest(outDir.resolve("visual-tints-cells.tsv")));
                // 14-df RING channel: the same row parser, a separate table
                // (the ring rows key the STATE to a corridor factor, not a
                // texture multiply — the ring never rewrites a sprite).
                // Absent visual-rings.tsv = empty table = byte-identical.
                Map<String, double[]> ringTable =
                        readTintManifest(outDir.resolve("visual-rings.tsv"));
                List<String> tintBakeLog = new ArrayList<>();
                // EMISSIVE-BAKE channel: the table loaded ABOVE (the item
                // section needs it too) — this block only carries the logs.
                List<String> emissiveBakeLog = new ArrayList<>();
                gallery = GalleryPack.build(jars, galleryInputs, entries, warnings,
                        tintTable, tintBakeLog, emissiveTable, emissiveBakeLog, ringTable);
                for (String bake : tintBakeLog) {
                    warnings.add("tint-bake applied: " + bake);
                }
                for (String bake : emissiveBakeLog) {
                    warnings.add("emissive-bake applied: " + bake);
                }
                GalleryPack.writeResolvedManifest(
                        outDir.resolve("visual-gallery.resolved.tsv"), gallery);
                // 14-e67: the page-composite overlay's unscale table (the
                // k>1 normalize compensations; the overlay JVM has no
                // MODEL_SCALE map and the composite-node refs never appear
                // in paper.json — this tsv is the only k source there)
                GalleryPack.writeScaleManifest(
                        outDir.resolve("visual-gallery-scales.tsv"));
                // 15-e91 THE ADOPT SURFACE: the BE-ANIM display registry rides
                // its own manifest (the fast boot restores it — the registry
                // is a build-JVM static, a fresh boot JVM has none)
                if (!GalleryPack.beAnimRows().isEmpty()) {
                    StringBuilder bb = new StringBuilder(
                            "facing\tdisplay\tcmd\tcx\tcy\tcz\ts_class\n");
                    for (Map.Entry<String, BeAnimParts.DisplaySet> e
                            : BeAnimParts.allDisplays().entrySet()) {
                        BeAnimParts.DisplaySet d = e.getValue();
                        bb.append(e.getKey()).append("\tcentre\t").append(d.centreCmd())
                                .append('\t').append(d.leatherCx()).append('\t')
                                .append(d.leatherCy()).append('\t').append(d.leatherCz())
                                .append('\t').append(d.sClass()).append('\n');
                        bb.append(e.getKey()).append("\tboard_low\t").append(d.lowCmd())
                                .append('\n');
                        bb.append(e.getKey()).append("\tboard_high\t").append(d.highCmd())
                                .append('\n');
                        bb.append(e.getKey()).append("\tleather\t").append(d.leatherCmd())
                                .append('\n');
                    }
                    Files.writeString(outDir.resolve("visual-gallery-beanim.displays.tsv"),
                            bb.toString());
                }
                // 14-dx-f: the animated-sprite states the build baked (the
                // 14-dr static-frame law's missing demotion half) — the join
                // reads this file and demotes the matching rows to ANIMATED
                // (the free-running animation clocks can never phase-match
                // across boots; the delta is the frame phase, not fidelity).
                // 14-dz2: the DRAIN moved below the fluid scan — the fluid
                // strip receipts (and any later producer) join the same
                // tsv; draining here lost them (the scan runs after this
                // line and the gallery build's own clear ran before the
                // item section's records ever landed).
                if (!gallery.isEmpty()) {
                    List<Map.Entry<Float, String>> paperEntries =
                            new ArrayList<>(paperFloatEntries);
                    // 14-e266 THE BISECT PROBE: -Dcim.f2v.paperSpaces=items builds the
                    // host def with the ITEM space ONLY (no gallery, no fluid rows) —
                    // one flight names which space mixes the tree (the measured
                    // paper-host abort survived every sprite-level fix; the decompiled
                    // one-atlas-per-tree law says SOME child set carries the other
                    // atlas's instances). DIAGNOSTIC ONLY: the wall's blockstates ride
                    // untouched (the block channel never read the def), the item pages
                    // = the honest probe shape. Absent property = the full def.
                    String spaces = System.getProperty("cim.f2v.paperSpaces", "all");
                    for (GalleryPack.Resolved r : gallery) {
                        if (spaces.equals("all") || spaces.contains("gallery")) {
                            paperEntries.add(Map.entry(r.cmd(), r.modelRef()));
                        }
                    }
                    for (GalleryPack.Resolved r : GalleryPack.beAnimRows()) {
                        paperEntries.add(Map.entry(r.cmd(), r.modelRef()));
                    }
                    paperEntries.sort(Map.Entry.comparingByKey());
                    entries.put("assets/minecraft/items/paper.json",
                            itemDef("paper", paperEntries,
                                    fallbackComposite("paper", jars, entries, warnings),
                                    paperNodeTints).getBytes(StandardCharsets.UTF_8));
                }
            }
        }

        // FLUID TEXTURE channel (round 2, 2026-11-04 — the fluid ladder's
        // surface (d)): scan the mod jars for still fluid textures
        // (assets/<ns>/textures/fluid/*.png) and synthesize ONE flat
        // item-model per texture (item/generated + layer0) riding the SAME
        // paper range_dispatch as the item/gallery channels, on the fresh
        // 400000+i CMD space. The scene-mod fluid walk records
        // channel=texture-model for exactly the fluids whose still texture
        // exists here (both sides probe the same resource tree, same
        // suffix-stripping convention) — the ours replay resolves the
        // manifest's fluid id through THIS manifest. The truth side has no
        // native surface for such fluids (its cell stays empty; the join
        // compares honestly, dyn class).
        List<FluidTexture> fluidTextures =
                scanFluidTextures(jars, entries, warnings);
        // 15-e98 THE PARTICLE-BILLBOARD PASS rides the build after the fluid
        // scan: the adopt table's verified rows extract + verify + host +
        // model here (the absent table = an empty list = byte-identical).
        // The rows join EVERY later paper.json re-emit (the dispatch must
        // carry the cmds wherever the last write happens).
        List<ParticleBillboard> particleBillboards =
                scanParticleBillboards(jars, entries, warnings);
        String spaces = System.getProperty("cim.f2v.paperSpaces", "all");
        if (!fluidTextures.isEmpty() || !particleBillboards.isEmpty()) {
            // re-emit paper.json with items + gallery + fluid + billboard
            // rows merged
            List<Map.Entry<Float, String>> paperEntries =
                    new ArrayList<>(paperFloatEntries);
            for (GalleryPack.Resolved r : gallery) {
                if (spaces.equals("all") || spaces.contains("gallery")) {
                    paperEntries.add(Map.entry(r.cmd(), r.modelRef()));
                }
            }
            for (GalleryPack.Resolved r : GalleryPack.beAnimRows()) {
                paperEntries.add(Map.entry(r.cmd(), r.modelRef()));
            }
            for (FluidTexture ft : fluidTextures) {
                paperEntries.add(Map.entry(ft.cmd(), ft.modelRef()));
            }
            for (ParticleBillboard p : particleBillboards) {
                paperEntries.add(Map.entry(p.cmd(), p.modelRef()));
            }
            paperEntries.sort(Map.Entry.comparingByKey());
            entries.put("assets/minecraft/items/paper.json",
                    itemDef("paper", paperEntries,
                            fallbackComposite("paper", jars, entries, warnings),
                            paperNodeTints).getBytes(StandardCharsets.UTF_8));
            StringBuilder fl = new StringBuilder();
            for (FluidTexture ft : fluidTextures) {
                fl.append(ft.fluidId()).append('\t').append(ft.cmd()).append('\n');
            }
            Files.writeString(outDir.resolve("visual-gallery-fluids.tsv"),
                    fl.toString(), StandardCharsets.UTF_8);
        }
        if (!particleBillboards.isEmpty()) {
            // 15-e98: the billboard manifest rides its own tsv (the replay's
            // readParticleBillboardMap resolves the probe-page cells through
            // it — the fluid manifest's own shape)
            StringBuilder pb = new StringBuilder();
            for (ParticleBillboard p : particleBillboards) {
                pb.append(p.moddedId()).append('\t').append(p.frame0())
                        .append('\t').append(p.cmd()).append('\t')
                        .append(p.modelRef()).append('\n');
            }
            Files.writeString(
                    outDir.resolve("visual-gallery-particles-billboard.tsv"),
                    pb.toString(), StandardCharsets.UTF_8);
        }
        if (!particleNulllookTable.isEmpty()) {
            // 15-e99: the null-look route table rides the pack beside the
            // billboard manifest (the replay's readParticleNulllookManifest
            // consults it before the mapping — the honest absence law)
            try {
                copyParticleNulllookTable(
                        outDir.resolve("visual-gallery-particles-nulllook.tsv"));
            } catch (IOException nlBad) {
                warnings.add("pnulllook: table emit failed: " + nlBad);
            }
        }

        // 14-dx-f + 14-dz2: the animated-sprite states — the gallery build's
        // model-graph bakes, the item quad section's item meshes (the item
        // id context rides placeholderContext) and the fluid scan's strips
        // (the mcmeta-proven frame counts) — ONE ledger drained ONCE at the
        // end. The join reads this file and demotes the matching rows to
        // ANIMATED (the free-running animation clocks can never phase-match
        // across boots; the delta is the frame phase, not fidelity).
        java.util.List<String[]> animated = GalleryPack.drainAnimatedStates();
        if (!animated.isEmpty()) {
            StringBuilder sb = new StringBuilder("state\tframes\n");
            for (String[] row : animated) {
                sb.append(row[0]).append('\t').append(row[1]).append('\n');
            }
            Files.writeString(outDir.resolve("visual-gallery-animation.tsv"),
                    sb.toString(), StandardCharsets.UTF_8);
            warnings.add("14-dx-f: " + animated.size()
                    + " state(s) sample animated atlas sprites — the join"
                    + " demotes their rows to ANIMATED (visual-gallery-animation.tsv)");
        }

        // 14-cd FLUID CUBE channel: the ours leg's visible surface for the
        // fluid walk's channel=block SOURCE rows (the modded liquids the
        // truth leg renders as real blocks — the stock 26.3 client cannot
        // draw those states, so the replay rides the item_display rig
        // grammar). The cube ids: the color table (the calibrated chemicals)
        // UNION the scanned still ids (create/biomesoplenty real textures).
        // The 410000+i CMD space joins the SAME paper.json range dispatch —
        // re-emitted when any cube landed.
        Map<String, int[]> fluidColors =
                readFluidColorTable(outDir.resolve("visual-fluid-colors.tsv"));
        java.util.Set<String> cubeIds = new java.util.HashSet<>(fluidColors.keySet());
        for (FluidTexture ft : fluidTextures) {
            cubeIds.add(ft.fluidId());
        }
        java.nio.file.Path sampledFaces = outDir.resolve("fluidfaces");
        java.util.Map<String, String> sampledIndex = new java.util.LinkedHashMap<>();
        java.nio.file.Path sampledIdx = sampledFaces.resolve("index.tsv");
        if (java.nio.file.Files.isRegularFile(sampledIdx)) {
            for (String l : java.nio.file.Files.readAllLines(sampledIdx)) {
                String[] parts = l.split("\t");
                if (parts.length == 2 && !parts[0].equals("fluid")) {
                    sampledIndex.put(parts[0], parts[1]);
                }
            }
        }
        // 14-ea: a sampled face rescues fluids the jar scan cannot host
        // (lumisene's code-tinted surface) — they enter the cube set here
        cubeIds.addAll(sampledIndex.keySet());
        List<FluidCube> fluidCubes =
                synthesizeFluidCubes(cubeIds, fluidColors, entries, warnings,
                        sampledFaces, sampledIndex);
        if (!fluidCubes.isEmpty()) {
            List<Map.Entry<Float, String>> paperEntries =
                    new ArrayList<>(paperFloatEntries);
            for (GalleryPack.Resolved r : gallery) {
                if (spaces.equals("all") || spaces.contains("gallery")) {
                    paperEntries.add(Map.entry(r.cmd(), r.modelRef()));
                }
            }
            for (GalleryPack.Resolved r : GalleryPack.beAnimRows()) {
                paperEntries.add(Map.entry(r.cmd(), r.modelRef()));
            }
            for (FluidTexture ft : fluidTextures) {
                paperEntries.add(Map.entry(ft.cmd(), ft.modelRef()));
            }
            for (ParticleBillboard p : particleBillboards) {
                paperEntries.add(Map.entry(p.cmd(), p.modelRef()));
            }
            for (FluidCube fc : fluidCubes) {
                paperEntries.add(Map.entry(fc.cmd(), fc.modelRef()));
            }
            paperEntries.sort(Map.Entry.comparingByKey());
            entries.put("assets/minecraft/items/paper.json",
                    itemDef("paper", paperEntries,
                            fallbackComposite("paper", jars, entries, warnings),
                            paperNodeTints).getBytes(StandardCharsets.UTF_8));
            StringBuilder cb = new StringBuilder();
            for (FluidCube fc : fluidCubes) {
                cb.append(fc.fluidId()).append('\t').append(fc.cmd()).append('\n');
            }
            Files.writeString(outDir.resolve("visual-fluid-cubes.tsv"),
                    cb.toString(), StandardCharsets.UTF_8);
        }

        // block channel (parity matrix "blocks", block-channel-26-3.md):
        // note_block stand-in slots -> the modded block models, ONE merged
        // blockstates override, manifest-driven slot allocation
        List<Map.Entry<String, String>> blockVariants = new ArrayList<>();
        Map<String, Map<Integer, String>> mushroomModels = new TreeMap<>();
        List<VisualBlock> emittedBlocks = new ArrayList<>();
        Map<String, BlockstateVisuals> blockLooks = new TreeMap<>();
        Map<String, String> alphaBySprite = new HashMap<>();
        try (JarCache blockJars = new JarCache(jars)) {
            for (String id : discoverBlockIds(jars)) {
                blockLooks.put(id, resolveBlockVisuals(blockJars, id));
            }
            for (VisualBlock block : blockRows) {
                String ref = resolveBlockModel(blockJars, jars, block.moddedBlockId(), entries, warnings);
                if (ref != null) {
                    String renderType = GalleryPack.blockAlphaRenderType(jars, ref, warnings, alphaBySprite);
                    if (block.isDisplay() || !renderType.equals("solid")) {
                        String model = ref;
                        java.util.Set<Integer> liveTintIndices = java.util.Set.of();
                        if (GalleryPack.chainHasElements(jars, ref, warnings)) {
                            // docs/bugs.md #5: the DISPLAY route's composite is world-lit (the live brightness)
                            int no = compositeNo[0]++;
                            String composite = safeItemComposite(jars, ref, no, entries, warnings, true);
                            if (composite != null) {
                                model = composite;
                                // docs/bugs.md #13: the model's own tintindex'd faces ride the live biome tint
                                liveTintIndices = emittedTintIndices(entries, composite, warnings);
                                if (!renderType.equals("solid")) {
                                    GalleryPack.setCompositeRenderType(entries, composite, renderType);
                                }
                            }
                        }
                        entries.put(displayItemDefPath(block.moddedBlockId()),
                                allocatedItemDef(model, liveTintIndices).getBytes(StandardCharsets.UTF_8));
                    }
                }
                if (block.isDisplay() && ref != null) {
                    emittedBlocks.add(block);
                    continue;
                }
                if (ref != null && block.isMushroom()) {
                    mushroomModels.computeIfAbsent(block.instrument(), h -> new TreeMap<>())
                            .put(block.note(), ref);
                    emittedBlocks.add(block);
                } else if (ref != null) {
                    blockVariants.add(Map.entry(
                            "instrument=" + block.instrument() + ",note=" + block.note(),
                            ref));
                    emittedBlocks.add(block);
                } else {
                    warnings.add("no block model found for " + block.moddedBlockId()
                            + " in any mod jar — block row dropped");
                }
            }
            for (Map.Entry<String, Map<Integer, String>> host : mushroomModels.entrySet()) {
                byte[] vanilla = blockJars.read("assets/minecraft/blockstates/" + host.getKey() + ".json");
                String state = vanilla == null ? null
                        : mushroomBlockState(new String(vanilla, StandardCharsets.UTF_8), host.getValue());
                if (state == null) {
                    warnings.add("mushroom carriers on " + host.getKey() + " dropped: its vanilla blockstate"
                            + " is missing or not a multipart (the pack cannot keep vanilla states)");
                    emittedBlocks.removeIf(b -> b.isMushroom() && b.instrument().equals(host.getKey()));
                    continue;
                }
                entries.put("assets/minecraft/blockstates/" + host.getKey() + ".json",
                        state.getBytes(StandardCharsets.UTF_8));
            }
        }
        try (JarCache cache = new JarCache(jars)) {
            StringBuilder doors = new StringBuilder();
            for (String id : emittedBlocks.stream().map(VisualBlock::moddedBlockId).distinct().sorted().toList()) {
                int colon = id.indexOf(':');
                String namespace = id.substring(0, colon);
                String path = id.substring(colon + 1);
                String asset = namespace + "/" + path;
                String modelPath = "assets/" + namespace + "/models/block/" + path + "/fold_";
                boolean folding = cache.read(modelPath + "left.json") != null
                        && cache.read(modelPath + "right.json") != null;
                byte[] source = cache.read("assets/" + namespace + "/blockstates/" + path + ".json");
                if (source == null) {
                    continue;
                }
                com.google.gson.JsonElement state;
                try {
                    state = JsonParser.parseString(new String(source, StandardCharsets.UTF_8));
                } catch (com.google.gson.JsonParseException invalidState) {
                    warnings.add("Invalid door blockstate: " + id);
                    continue;
                }
                if (!state.isJsonObject()) {
                    continue;
                }
                var variants = state.getAsJsonObject().get("variants");
                if (variants == null || !variants.isJsonObject() || variants.getAsJsonObject().keySet().stream()
                        .noneMatch(key -> key.contains("half=upper") && key.contains("open=true"))) {
                    continue;
                }
                var doorVariants = variants.getAsJsonObject();
                Map<String, String> models = new TreeMap<>();
                if (folding) {
                    String model = namespace + ":block/" + path + "/fold_";
                    models.put("left", model + "left");
                    models.put("right", model + "right");
                } else {
                    // The sliding renderer draws the closed, visible block model for each half.
                    for (String half : List.of("lower", "upper")) {
                        var required = List.of("facing=east", "half=" + half,
                                "hinge=left", "open=false", "visible=true");
                        var variant = doorVariants.entrySet().stream()
                                .filter(entry -> List.of(entry.getKey().split(",")).containsAll(required))
                                .map(Map.Entry::getValue).findFirst().orElse(null);
                        if (variant != null && variant.isJsonObject()) {
                            var model = variant.getAsJsonObject().get("model");
                            if (model != null && model.isJsonPrimitive() && model.getAsJsonPrimitive().isString()) {
                                models.put(half, model.getAsString());
                            }
                        }
                    }
                }
                if (models.size() != 2) {
                    continue;
                }
                Map<String, String> panels = new TreeMap<>();
                for (var model : models.entrySet()) {
                    String ref = copyModelRef(cache, model.getValue(), entries, warnings);
                    String panel = ref == null ? null : safeItemComposite(jars, ref, compositeNo[0]++, entries, warnings);
                    if (panel != null) {
                        GalleryPack.setCompositeRenderType(entries, panel, "cutout");
                        panels.put(model.getKey(), panel);
                    }
                }
                if (panels.size() == 2) {
                    doors.append(id).append('\t').append(folding ? "folding" : "sliding").append('\n');
                    for (var panel : panels.entrySet()) {
                        entries.put("assets/c-imagine/items/_door/" + asset + "/" + panel.getKey() + ".json",
                                allocatedItemDef(panel.getValue()).getBytes(StandardCharsets.UTF_8));
                    }
                }
            }
            byte[] vanilla = cache.read("assets/minecraft/blockstates/iron_door.json");
            if (!doors.isEmpty() && vanilla != null) {
                JsonObject iron = JsonParser.parseString(new String(vanilla, StandardCharsets.UTF_8))
                        .getAsJsonObject().getAsJsonObject("variants");
                String empty = "c-imagine:block/door_projection_empty";
                entries.put("assets/c-imagine/models/block/door_projection_empty.json",
                        "{\"elements\":[]}".getBytes(StandardCharsets.UTF_8));
                JsonObject variants = new JsonObject();
                for (var variant : iron.entrySet()) {
                    String key = variant.getKey();
                    boolean open = key.contains("open=true");
                    variants.add(key + ",powered=" + open, variant.getValue());
                    JsonObject hidden = new JsonObject();
                    hidden.addProperty("model", empty);
                    variants.add(key + ",powered=" + !open, hidden);
                }
                JsonObject merged = new JsonObject();
                merged.add("variants", variants);
                entries.put("assets/minecraft/blockstates/iron_door.json",
                        merged.toString().getBytes(StandardCharsets.UTF_8));
                emitDoorOutlineAsset(entries);
                entries.put("c-imagine/door-projections.tsv", doors.toString().getBytes(StandardCharsets.UTF_8));
            }
        }
        blockVariants.sort(Map.Entry.comparingByKey());
        if (!blockVariants.isEmpty()) {
            entries.put("assets/minecraft/blockstates/note_block.json",
                    blockStateDef(blockVariants).getBytes(StandardCharsets.UTF_8));
        }

        // palette channel (M6): the paletted_permutations ATLAS SOURCE + the
        // palette PNGs — the 26.3-native recolor surface (zero code, two
        // small PNGs per permutation; ModTintScanner/ColorAtlas family
        // replaced). The pack's atlases/items.json APPENDS its sources to the
        // vanilla stack (measured: SpriteSourceList.load = getResourceStack
        // + addAll) — only OUR sources live here, vanilla trims keep working.
        emitPaletteAtlas(jars, validPalettes, entries, warnings);

        // 14-cd THE FLUID ATLAS SOURCES + 14-e270 THE ATLAS SPLIT: the vanilla
        // block-atlas stack scans textures/block/ only — the fluid/liquid/
        // fluidcube directories the fluid channels host would never stitch
        // and the model renders the magenta checker. The directory sources
        // APPEND to whatever the palette channel put in items.json (the
        // measured SpriteSourceList merge — this emit runs AFTER
        // emitPaletteAtlas for exactly that). THE SPLIT LAW (the measured
        // twenty-sixth flight's 3,137 block-model rejects + the surviving
        // paper-host abort): MaterialBaker binds ITEMS-FIRST for BOTH
        // pipelines — a block-path sprite claimed by the ITEMS atlas binds
        // items.png and the block channel REJECTS the model (the mirror
        // law), while the item pipeline's blocks.png fallback never needed
        // the claim at all (decompiled bakeForAtlas: items null -> blocks).
        // The atlas files therefore stay in the VANILLA SPLIT: block-side
        // dirs ride blocks.json ONLY, item-path dirs ride items.json ONLY —
        // the def tree is 100% block-side (the e264 hosting law) so it bakes
        // uniform blocks.png (legal) and the block channel stops rejecting.
        if (!fluidTextures.isEmpty() || !fluidCubes.isEmpty()) {
            String fluidSources = "{\"sources\": ["
                    + "{\"type\": \"minecraft:directory\", \"source\": \"fluid\", \"prefix\": \"fluid/\"}, "
                    + "{\"type\": \"minecraft:directory\", \"source\": \"liquid\", \"prefix\": \"liquid/\"}, "
                    + "{\"type\": \"minecraft:directory\", \"source\": \"fluidcube\", \"prefix\": \"fluidcube/\"}"
                    + "]}";
            appendAtlasSources("assets/minecraft/atlases/blocks.json", fluidSources, entries);
        }

        // 14-e252 THE MOD-ATLAS CARRY (runs LAST so the pack's own atlas
        // emitters — the palette channel's items.json PUT, the fluid
        // appends — never overwrite it): a mod jar's
        // assets/<ns>/atlases/*.json files are the mod's own atlas sources —
        // sprites its item/block models reference are GENERATED by them
        // (create 6.0's trim overlay sprites
        // create:trims/items/card_<piece>_trim_<material> come from the
        // paletted_permutations source in create's
        // assets/minecraft/atlases/blocks.json; the base PNG
        // create:trims/items/card_chestplate_trim.png ships in the jar, the
        // permuted variants never do). Without the carry the vanilla 26.3
        // client cannot generate those sprites: the allocated trim item
        // models resolve layer0 from items.png and the missing overlay falls
        // to the blocks-atlas missing sprite — "Multiple atlases used in
        // model, expected minecraft:textures/atlas/items.png, but also got
        // minecraft:textures/atlas/blocks.png" — the WHOLE item def fails to
        // bake and the bake-warning gate reds every shard (measured runs
        // 44939613687 + 45427818778: 40 cardboard_*_trim bake failures per
        // shard, 16/16 ours shards + the verdict red). The real 1.21.1
        // client has ONE model atlas, so the mod's blocks.json works there;
        // the 26.3 atlas split means a carried source must ride BOTH the
        // blocks.json and the items.json stacks (the fluid-sources law,
        // 14-cd) — each model's sprite then resolves in whichever atlas
        // bakes it. Source-type filter: the stock client parses
        // single/directory/filter/unstitched_rectangle/paletted_permutations
        // (bare or minecraft:-prefixed); a mod-CUSTOM source type
        // (dynamictrees:thick_branch_rings) is unknown to the stock client
        // and would break the whole SpriteSourceList load — skipped with a
        // warning (the honest ledger, never silent).
        carryModAtlasSources(jars, entries, warnings);

        // 26.3 MODEL UV SANITIZER (run #46 forensics, measured): create-1.21.1
        // models carry element-face uv rects extending PAST the sprite
        // (creative_motor/block.json north face uv [14,4,20,10] — a legal
        // 1.21.1 texture-bleed). 26.3's FaceBakery.computeMaterialTransparency
        // samples that rect INSIDE the sprite image and THROWS
        // ("Cannot compute translucency out of bounds") — the exception aborts
        // the ENTIRE host item def bake (minecraft:paper: 21939 range
        // entries), and every gallery ItemDisplay then renders the missing
        // item model = the #46 universal missingno wall. Vanilla 26.3 models
        // never exceed the sprite; clamp every emitted model's face uv into
        // [0,16]. String-level surgery: models without an offending uv array
        // stay byte-identical (the pack sha1 moves only with real fixes).
        // 14-e257: the sanitizer runs LAST — the S2 per-state displays (the
        // creative_motor class, measured run 45662975972: the composite rode
        // the unclamped uv [14,4,20,10] and 26.3's
        // computeMaterialTransparency threw out of bounds) and the overlay
        // files all emit after the old pre-flush call site. Idempotent:
        // models without an offending uv array stay byte-identical.

        ObjMesh.flushBaker(GalleryPack.WRAPPER_NS, entries);
        // files generated beside the pack (scripts/f2v/entity-remap.py) ride it verbatim
        Path overlay = outDir.resolve("overlay");
        if (Files.isDirectory(overlay)) {
            try (java.util.stream.Stream<Path> files = Files.walk(overlay)) {
                for (Path f : (Iterable<Path>) files.filter(Files::isRegularFile)::iterator) {
                    entries.put(overlay.relativize(f).toString().replace('\\', '/'), Files.readAllBytes(f));
                }
            }
        }
        // S2 per-state displays run LAST: their composites and ObjMesh sheet cells come after every
        // other build step, so no existing entry is renumbered or re-packed by them.
        try (JarCache displayJars = new JarCache(jars)) {
            emitPerStateDisplays(jars, displayJars, blockLooks, entries, compositeNo, alphaBySprite, warnings);
        }
        // 26.3 MODEL UV SANITIZER (run #46 forensics, measured): create-1.21.1
        // models carry element-face uv rects extending PAST the sprite
        // (creative_motor/block.json north face uv [14,4,20,10] — a legal
        // 1.21.1 texture-bleed). 26.3's FaceBakery.computeMaterialTransparency
        // samples that rect INSIDE the sprite image and THROWS
        // ("Cannot compute translucency out of bounds") — the exception aborts
        // the ENTIRE host item def bake (minecraft:paper: 21939 range
        // entries), and every gallery ItemDisplay then renders the missing
        // item model = the #46 universal missingno wall. Vanilla 26.3 models
        // never exceed the sprite; clamp every emitted model's face uv into
        // [0,16]. String-level surgery: models without an offending uv array
        // stay byte-identical (the pack sha1 moves only with real fixes).
        sanitizeFaceUvs(entries, warnings);
        // Modded enchantment names and damage death messages: the stock client translates
        // enchantment.<ns>.<id> and death.attack.<message_id> from the pack's lang (the
        // mod jar is not on the client's classpath).
        putEnchantmentLang(jars, entries, warnings);
        byte[] zip = zip(entries);
        validateDownloadSize(zip.length);
        String sha1 = sha1Hex(zip);
        Files.write(outDir.resolve("pack.zip"), zip);
        Files.writeString(outDir.resolve("pack.sha1"), sha1 + "\n", StandardCharsets.UTF_8);
        writeResolvedManifest(outDir.resolve("visual-items.resolved.tsv"), rows);
        writeIfChanged(outDir.resolve(ALLOCATED_ITEMS), allocatedText(allocatedIds));
        // per-state visuals (S1): every modded block's blockstate looks, one TSV row per look.
        // Read-only over the jars and outside the zip, so the pack sha1 does not move.
        writeIfChanged(outDir.resolve(BLOCK_VARIANTS), blockVariantsText(blockLooks));
        writeIfChanged(outDir.resolve(BLOCK_LOOKS), blockLooksText(blockLooks));
        writeIfChanged(outDir.resolve(BLOCK_PARTS), blockPartsText(blockLooks));
        // docs/bugs.md #13: the vanilla colormap PNGs (the plugin's server-side tint tables;
        // read-only over the jars, outside the zip — the pack sha1 does not move)
        writeIfChanged(outDir.resolve(COLORMAPS), colormapText(jars));
        // 14-dy THE PLACEHOLDER LEDGER: the build's placeholder fallbacks
        // (sprite, context, uses) — the texture-fidelity audit's named
        // backlog, written next to the manifest and summarized in the
        // report; the pack zip itself carries NO ledger entry (assets only)
        java.util.List<String[]> placeholders = GalleryPack.drainPlaceholderUses();
        GalleryPack.writePlaceholderLedger(placeholders, outDir.resolve("placeholders.tsv"));
        // 15-e22 THE REBASE LEDGER + THE PACK-SIDE AUDIT (the e21 verifier
        // chain): the use rows = the derived tiles the mesh rows swapped to,
        // the skip rows = every mixed window a guard named. The audit then
        // scans the emitted gallery wrappers: every rect face riding a RAW
        // captured tile must carry a full-tile window, an opaque window, or
        // a derived ref — any other mixed sub-range window is a miss (the
        // honest residue the flight's verdicts judge).
        java.util.List<String[]> rebase = GalleryPack.drainRebaseRows();
        java.util.List<String[]> rebaseMisses = GalleryPack.auditRebaseCoverage(entries, rebase);
        for (String[] miss : rebaseMisses) {
            rebase.add(new String[]{"miss", miss[0], miss[1], miss[2], "1"});
        }
        GalleryPack.writeRebaseLedger(rebase, outDir.resolve("rebase.tsv"));
        long rebaseUses = 0;
        long rebaseSkipUses = 0;
        long rebaseTiles = 0;
        for (String[] r : rebase) {
            long uses = Long.parseLong(r[4]);
            if (r[0].equals("use")) {
                rebaseTiles++;
                rebaseUses += uses;
            } else if (r[0].equals("skip")) {
                rebaseSkipUses += uses;
            }
        }
        StringBuilder report = new StringBuilder("f2v pack build report\n")
                .append("model-space atlas pilot: ").append(Boolean.getBoolean("cim.f2v.modelSpaceAtlas")).append('\n')
                .append("native light group pilot: ").append(Boolean.getBoolean(NativeLightParts.FLAG)).append('\n')
                .append("items requested: ").append(rows.size()).append('\n')
                .append("zip entries:     ").append(entries.size()).append('\n')
                .append("zip bytes:       ").append(zip.length).append('\n')
                .append("mod items:       ").append(tally.resolved()).append(" resolved (")
                .append(tally.manifest()).append(" manifest, ").append(tally.allocated())
                .append(" allocated, ").append(tally.failed()).append(" failed)\n")
                .append("tile hash collisions resolved: ").append(ObjMesh.tileHashCollisions()).append('\n')
                .append("sha1:            ").append(sha1).append('\n')
                .append("warnings:        ").append(warnings.size()).append('\n')
                .append("placeholders:    ").append(placeholders.size())
                .append(" (see placeholders.tsv — a placeholder is NOT supported content)\n")
                .append("rebase:          ").append(rebaseTiles).append(" derived tile(s), ")
                .append(rebaseUses).append(" quad use(s), ").append(rebaseSkipUses)
                .append(" named skip use(s), ").append(rebaseMisses.size())
                .append(" audit miss(es) (see rebase.tsv — a miss = a mixed sub-range window that did not ride the rebase)\n");
        for (String[] miss : rebaseMisses) {
            report.append("  rebase miss: ").append(miss[0]).append(' ').append(miss[1])
                    .append(" rides ").append(miss[2]).append('\n');
        }
        for (String[] ph : placeholders) {
            report.append("  placeholder: ").append(ph[0]).append(" for ").append(ph[1])
                    .append(" x").append(ph[2]).append('\n');
        }
        for (String w : warnings) {
            report.append("  warn: ").append(w).append('\n');
        }
        Files.writeString(outDir.resolve("build-report.txt"), report.toString(),
                StandardCharsets.UTF_8);
        // only rows the pack emits: a carrier without a model would render as a plain note block
        return new Result(rows, emittedBlocks, sha1, entries.size(), warnings, gallery, placeholders, tally);
    }

    /** Any element-face uv array in a model json, 4 numbers. */
    /**
     * The item-channel model of one modded item ({@code ns:path}), copied into the pack: block-geometry
     * models ride a standalone composite, sprite models keep their vanilla shape (the emissive upgrade
     * when the table carries them). Shared by the manifest rows (host dispatch) and the allocated items
     * (their own definition). Null when no jar carries a model.
     */
    private static String itemModelRef(String moddedId, List<Path> jars, TreeMap<String, byte[]> entries,
                                       List<String> warnings, Map<String, PaletteRow> paletteByVariantId,
                                       Map<String, Integer> emissiveTable, List<String> emissiveBakeLog,
                                       int[] compositeNo, Map<String, double[]> itemTintTable,
                                       List<String> itemTintBakeLog) throws IOException {
        // 14-dy: the placeholder ledger attributes item-model fallbacks to the modded item id
        GalleryPack.placeholderContext(moddedId);
        // 14-e313 the quads route rides the same per-item tint table the
        // composite route has carried since 14-e307 — the state-keyed bake
        // re-hosts the item's captured mesh textures at their per-item
        // siblings (absent row = byte-identical).
        String quadModel = GalleryPack.synthesizeItemQuads(jars, moddedId, compositeNo[0], entries, warnings,
                itemTintTable);
        if (quadModel != null) {
            compositeNo[0]++;
        }
        String found = quadModel != null ? quadModel
                : resolveAndCopyModelGraph(jars, moddedId, entries, warnings, paletteByVariantId);
        // THE 26.3 ITEM-CHANNEL SHAPE (measured #49/#50, see GalleryPack.synthesizeItemComposite):
        // block-geometry item models ride a standalone composite; sprite-driven models stay vanilla-shaped.
        if (quadModel == null && found != null && GalleryPack.chainHasElements(jars, found, warnings)) {
            String comp = safeItemComposite(jars, found, compositeNo[0]++, entries, warnings,
                    itemTintTable, moddedId, itemTintBakeLog);
            if (comp != null) {
                // THE ITEM EMISSIVE-BAKE: a tabled modded item's composite carries light_emission
                found = GalleryPack.applyItemEmissive(moddedId, comp, emissiveTable, emissiveBakeLog);
            } else {
                // 14-e263 THE RAW-ROUTE BIND: the composite builder refused (an
                // exception) — the RAW model rides, and its unbound element refs
                // abort the whole host def at bake (the measured twentieth
                // flight: minecraft:paper died on one raw child's unbound ref).
                GalleryPack.bindUnboundElementRefs(found, jars, entries, warnings);
            }
        } else if (quadModel == null && found != null) {
            // 14-e264 THE UNIFORM-TREE LAW: a sprite-driven model's own item-path
            // sprites = the items-atlas instances INSIDE a tree whose other children
            // (the gallery composites) carry the blocks-atlas instances — the mixed
            // tree aborts the WHOLE host def (the measured paper-host abort). The
            // sprite model rides the flat-quad composite (the measured
            // synthesizeSpriteEmissive shape, no emissive): its sprite hosts
            // block-path = the blocks-atlas instances = the uniform tree.
            String sprite = GalleryPack.firstConcreteSprite(jars, found, warnings);
            // 14-e308 THE FLAT ROUTE'S GUI LIGHT: the chain-resolved value
            // (the same candidates walk the quad route's itemGuiLight
            // carries) — the measured x1.92 uniform class (the #663 inv
            // lane: memory_card, the bop cannon_boats/way_signs) dies when
            // the wrapper carries the chain's own light instead of
            // block/block's side inheritance. Null = no resolvable chain =
            // byte-identical.
            String chainLight = sprite != null
                    ? GalleryPack.itemGuiLight(jars, moddedId, warnings) : null;
            String flat = sprite != null
                    ? GalleryPack.synthesizeSpriteFlatComposite(jars, sprite,
                            "flat_" + compositeNo[0], "i" + compositeNo[0], entries, warnings,
                            itemTintTable, moddedId, itemTintBakeLog, chainLight)
                    : null;
            if (flat != null) {
                compositeNo[0]++;
                found = GalleryPack.applyItemEmissive(moddedId, flat, emissiveTable, emissiveBakeLog);
            } else {
                // the sprite never resolved: the raw model stays — bind its unbound
                // element refs the same way (the abort law still applies)
                GalleryPack.bindUnboundElementRefs(found, jars, entries, warnings);
            }
        }
        return found;
    }

    private static final java.util.regex.Pattern FACE_UV = java.util.regex.Pattern.compile(
            "\"uv\"\\s*:\\s*\\[\\s*(-?[0-9]+(?:\\.[0-9]+)?)\\s*,"
            + "\\s*(-?[0-9]+(?:\\.[0-9]+)?)\\s*,\\s*(-?[0-9]+(?:\\.[0-9]+)?)\\s*,"
            + "\\s*(-?[0-9]+(?:\\.[0-9]+)?)\\s*\\]");

    /**
     * Clamp every emitted model's element-face uv rects into [0,16] (see the
     * build-site comment for the measured #46 failure). Only offending
     * arrays are rewritten — the byte image of every other model (and every
     * clean coordinate inside a fixed array) is preserved verbatim.
     */
    static void sanitizeFaceUvs(TreeMap<String, byte[]> entries, List<String> warnings) {
        for (Map.Entry<String, byte[]> e : entries.entrySet()) {
            String name = e.getKey();
            if (!name.startsWith("assets/") || !name.contains("/models/")
                    || !name.endsWith(".json")) {
                continue;
            }
            String json = new String(e.getValue(), StandardCharsets.UTF_8);
            if (!json.contains("\"uv\"")) {
                continue;
            }
            java.util.regex.Matcher m = FACE_UV.matcher(json);
            StringBuilder out = new StringBuilder(json.length());
            boolean changed = false;
            int last = 0;
            while (m.find()) {
                out.append(json, last, m.start());
                StringBuilder repl = new StringBuilder("\"uv\": [");
                for (int i = 1; i <= 4; i++) {
                    double v = Double.parseDouble(m.group(i));
                    double c = Math.max(0.0, Math.min(16.0, v));
                    if (c != v) {
                        changed = true;
                    }
                    if (i > 1) {
                        repl.append(", ");
                    }
                    if (c == Math.rint(c) && Math.abs(c) < 1e9) {
                        repl.append((long) c);
                    } else {
                        repl.append(c);
                    }
                }
                repl.append(']');
                out.append(repl);
                last = m.end();
            }
            out.append(json, last, json.length());
            if (changed) {
                warnings.add("face uv clamped to [0,16] (26.3 bake-safety) in " + name);
                e.setValue(out.toString().getBytes(StandardCharsets.UTF_8));
            }
        }
    }

    /**
     * {@code assets/c-imagine/lang/en_us.json}: the {@code enchantment.<ns>.*} names
     * (and descriptions) of every mod namespace that declares an enchantment, and
     * the {@code death.attack.*} messages of every mod namespace that declares a
     * damage type, taken from that mod's own en_us.json. Writes nothing when no
     * mod declares either.
     */
    static void putEnchantmentLang(List<Path> jars, TreeMap<String, byte[]> entries, List<String> warnings) {
        java.util.Set<String> enchantNs = new java.util.TreeSet<>();
        java.util.Set<String> damageNs = new java.util.TreeSet<>();
        java.util.regex.Pattern decl =
                java.util.regex.Pattern.compile("data/([^/]+)/(enchantment|damage_type)/[^/]+\\.json");
        for (Path jar : jars) {
            try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(jar.toFile())) {
                var names = zip.entries();
                while (names.hasMoreElements()) {
                    java.util.regex.Matcher m = decl.matcher(names.nextElement().getName());
                    if (m.matches()) {
                        (m.group(2).equals("enchantment") ? enchantNs : damageNs).add(m.group(1));
                    }
                }
            } catch (IOException | RuntimeException e) {
                warnings.add("mod lang: cannot list " + jar.getFileName() + ": " + e.getMessage());
            }
        }
        // vanilla's own enchantment names and death messages ship with the client
        enchantNs.remove("minecraft");
        damageNs.remove("minecraft");
        java.util.Set<String> namespaces = new java.util.TreeSet<>(enchantNs);
        namespaces.addAll(damageNs);
        if (namespaces.isEmpty()) {
            return;
        }
        com.google.gson.JsonObject lang = new com.google.gson.JsonObject();
        for (Path jar : jars) {
            try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(jar.toFile())) {
                for (String ns : namespaces) {
                    var entry = zip.getEntry("assets/" + ns + "/lang/en_us.json");
                    if (entry == null) {
                        continue;
                    }
                    String raw = new String(zip.getInputStream(entry).readAllBytes(), StandardCharsets.UTF_8);
                    com.google.gson.JsonObject mine = com.google.gson.JsonParser.parseString(raw).getAsJsonObject();
                    for (String key : new java.util.TreeSet<>(mine.keySet())) {
                        boolean wanted = (enchantNs.contains(ns) && key.startsWith("enchantment." + ns + "."))
                                || (damageNs.contains(ns) && key.startsWith("death.attack."));
                        if (wanted && !lang.has(key)) {
                            lang.add(key, mine.get(key));
                        }
                    }
                }
            } catch (IOException | RuntimeException e) {
                warnings.add("mod lang: cannot read " + jar.getFileName() + ": " + e.getMessage());
            }
        }
        if (lang.size() == 0) {
            return;
        }
        entries.put("assets/c-imagine/lang/en_us.json",
                new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(lang)
                        .getBytes(StandardCharsets.UTF_8));
    }

    private static List<Path> listJars(Path modsDir) throws IOException {
        List<Path> jars = new ArrayList<>();
        if (!Files.isDirectory(modsDir)) {
            return jars;
        }
        try (var stream = Files.list(modsDir)) {
            for (Path p : stream.sorted().toList()) {
                if (p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".jar")) {
                    jars.add(p);
                }
            }
        }
        return jars;
    }

    /**
     * Resolve the item model for {@code moddedId} (ns:path) inside the mod
     * jars and copy its whole modded parent graph + modded textures into the
     * pack. Returns the model reference the items/ def must point at
     * ("ns:item/path" or "ns:path"), or null when nothing was found.
     */
    private static String resolveAndCopyModelGraph(List<Path> jars, String moddedId,
                                                   TreeMap<String, byte[]> entries,
                                                   List<String> warnings,
                                                   Map<String, PaletteRow> paletteByVariantId) throws IOException {
        // palette variant id form: "ns:path@<suffix>" — the base model is
        // resolved/copied normally, then a VARIANT model is emitted next to
        // it whose texture values that match the palette row's baseSprite
        // point at the permutated sprite (<sprite><separator><suffix>)
        PaletteRow paletteRow = null;
        String paletteSuffix = null;
        int at = moddedId.indexOf('@');
        if (at > 0) {
            paletteRow = paletteByVariantId.get(moddedId);
            if (paletteRow == null) {
                warnings.add("palette variant without a manifest row: " + moddedId);
                return null;
            }
            paletteSuffix = moddedId.substring(at + 1);
            moddedId = moddedId.substring(0, at);
        }
        int colon = moddedId.indexOf(':');
        if (colon <= 0) {
            warnings.add("malformed modded id: " + moddedId);
            return null;
        }
        String ns = moddedId.substring(0, colon);
        String path = moddedId.substring(colon + 1);
        // candidates: models/item/<path>.json (item model location), then
        // models/<path>.json (bare model)
        String[] candidates = {"assets/" + ns + "/models/item/" + path + ".json",
                "assets/" + ns + "/models/" + path + ".json"};
        for (Path jar : jars) {
            try (ZipFile zf = new ZipFile(jar.toFile())) {
                for (String cand : candidates) {
                    ZipEntry e = zf.getEntry(cand);
                    if (e == null) {
                        continue;
                    }
                    byte[] modelBytes = zf.getInputStream(e).readAllBytes();
                    entries.putIfAbsent(cand, modelBytes);
                    copyParentGraph(zf, jars, cand, modelBytes, entries, warnings, 0);
                    // the model ref matches the found location
                    String baseRef;
                    if (cand.startsWith("assets/" + ns + "/models/item/")) {
                        baseRef = ns + ":item/" + path;
                    } else {
                        baseRef = ns + ":" + path;
                    }
                    if (paletteRow != null) {
                        // variant model next to the base, textures retinted to
                        // the permutated sprite ids — the generated sprite rides
                        // the HOSTED block-path base (the 14-e270 split law)
                        String variantFile = cand.substring(0, cand.length() - ".json".length())
                                + paletteRow.separator() + paletteSuffix + ".json";
                        String variantJson = retintModelJson(
                                new String(modelBytes, StandardCharsets.UTF_8),
                                paletteRow.baseSprite(), hostedPaletteBase(paletteRow),
                                paletteRow.separator(), paletteSuffix);
                        entries.put(variantFile, variantJson.getBytes(StandardCharsets.UTF_8));
                        return baseRef + paletteRow.separator() + paletteSuffix;
                    }
                    return baseRef;
                }
            }
        }
        return null;
    }

    /**
     * Resolve the BLOCK model for {@code moddedId} (ns:path) inside the mod
     * jars and copy its whole parent graph + textures into the pack.
     * Candidates: models/block/&lt;path&gt;.json (block model location),
     * then models/&lt;path&gt;.json (bare model). Returns the model
     * reference the blockstate variant must point at ("ns:block/path" or
     * "ns:path"), or null when nothing was found.
     */
    private static String resolveAndCopyBlockGraph(List<Path> jars, String moddedId,
                                                   TreeMap<String, byte[]> entries,
                                                   List<String> warnings) throws IOException {
        int colon = moddedId.indexOf(':');
        if (colon <= 0) {
            warnings.add("malformed modded id: " + moddedId);
            return null;
        }
        String ns = moddedId.substring(0, colon);
        String path = moddedId.substring(colon + 1);
        String[] candidates = {"assets/" + ns + "/models/block/" + path + ".json",
                "assets/" + ns + "/models/" + path + ".json"};
        for (Path jar : jars) {
            try (ZipFile zf = new ZipFile(jar.toFile())) {
                for (String cand : candidates) {
                    ZipEntry e = zf.getEntry(cand);
                    if (e == null) {
                        continue;
                    }
                    byte[] modelBytes = zf.getInputStream(e).readAllBytes();
                    entries.putIfAbsent(cand, modelBytes);
                    copyParentGraph(zf, jars, cand, modelBytes, entries, warnings, 0);
                    if (cand.startsWith("assets/" + ns + "/models/block/")) {
                        return ns + ":block/" + path;
                    }
                    return ns + ":" + path;
                }
            }
        }
        return null;
    }

    /** The six face states of a mushroom mask as a blockstate {@code when} map (NESWUD order). */
    private static JsonObject mushroomWhen(int mask) {
        JsonObject when = new JsonObject();
        for (int i = 0; i < MUSHROOM_FACES.size(); i++) {
            when.addProperty(MUSHROOM_FACES.get(i), (mask >> i & 1) == 1 ? "true" : "false");
        }
        return when;
    }

    /**
     * The mushroom host's blockstate with its carrier states added, keeping every vanilla state
     * on its vanilla parts. Vanilla is multipart: each part matches a set of masks. A part that
     * meets a carrier mask is rewritten as an OR over its remaining masks (never the carriers),
     * and each carrier gets one part of its own. Null when the vanilla JSON is not a multipart
     * of plain property maps (the caller then drops the carriers instead).
     */
    static String mushroomBlockState(String vanillaJson, Map<Integer, String> carriers) {
        JsonObject root;
        try {
            root = JsonParser.parseString(vanillaJson).getAsJsonObject();
        } catch (RuntimeException e) {
            return null;
        }
        if (!root.has("multipart") || !root.get("multipart").isJsonArray()) {
            return null;
        }
        JsonArray out = new JsonArray();
        for (JsonElement el : root.getAsJsonArray("multipart")) {
            if (!el.isJsonObject() || !el.getAsJsonObject().has("apply")) {
                return null;
            }
            JsonObject part = el.getAsJsonObject();
            Map<String, String> want = new TreeMap<>();
            if (part.has("when")) {
                if (!part.get("when").isJsonObject()) {
                    return null; // combined conditions are not rewritten here
                }
                for (Map.Entry<String, JsonElement> c : part.getAsJsonObject("when").entrySet()) {
                    if (!MUSHROOM_FACES.contains(c.getKey()) || !c.getValue().isJsonPrimitive()) {
                        return null;
                    }
                    want.put(c.getKey(), c.getValue().getAsString());
                }
            }
            List<Integer> matches = new ArrayList<>();
            for (int mask = 0; mask < 64; mask++) {
                if (matchesWhen(mask, want) && !carriers.containsKey(mask)) {
                    matches.add(mask);
                }
            }
            boolean touched = false;
            for (int mask = 0; mask < 64; mask++) {
                if (carriers.containsKey(mask) && matchesWhen(mask, want)) {
                    touched = true;
                    break;
                }
            }
            if (!touched) {
                out.add(part);
                continue;
            }
            if (matches.isEmpty()) {
                continue;
            }
            JsonArray alts = new JsonArray();
            for (int mask : matches) {
                alts.add(mushroomWhen(mask));
            }
            JsonObject combined = new JsonObject();
            combined.add("OR", alts);
            JsonObject rewritten = new JsonObject();
            rewritten.add("when", combined);
            rewritten.add("apply", part.get("apply"));
            out.add(rewritten);
        }
        for (Map.Entry<Integer, String> carrier : new TreeMap<>(carriers).entrySet()) {
            JsonObject apply = new JsonObject();
            apply.addProperty("model", carrier.getValue());
            JsonObject part = new JsonObject();
            part.add("when", mushroomWhen(carrier.getKey()));
            part.add("apply", apply);
            out.add(part);
        }
        JsonObject root2 = new JsonObject();
        root2.add("multipart", out);
        return new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(root2) + "\n";
    }

    private static boolean matchesWhen(int mask, Map<String, String> want) {
        for (Map.Entry<String, String> w : want.entrySet()) {
            boolean bit = (mask >> MUSHROOM_FACES.indexOf(w.getKey()) & 1) == 1;
            if (bit != w.getValue().equals("true")) {
                return false;
            }
        }
        return true;
    }

    /**
     * The merged {@code assets/minecraft/blockstates/note_block.json}
     * override: one variant per manifest row, keys sorted (deterministic
     * zip). Partial selector keys are wildcards for unspecified properties
     * (VariantSelector measured, block-channel-26-3.md §3) — the note
     * property pins the slot, powered stays unspecified.
     */
    static String blockStateDef(List<Map.Entry<String, String>> variants) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\n  \"variants\": {\n");
        for (int i = 0; i < variants.size(); i++) {
            Map.Entry<String, String> e = variants.get(i);
            sb.append("    \"").append(e.getKey())
              .append("\": {\"model\": \"").append(e.getValue())
              .append("\"}");
            sb.append(i + 1 < variants.size() ? ",\n" : "\n");
        }
        sb.append("  }\n}\n");
        return sb.toString();
    }

    /**
     * The M6 palette channel atlas emit: ONE
     * {@code assets/minecraft/atlases/items.json} carrying every palette
     * row's {@code paletted_permutations} source (the pack file APPENDS to
     * the vanilla source stack — measured), plus the palette-key and
     * permutation PNGs copied from the mod jars at their original
     * {@code textures/palettes/} paths.
     */
    private static void emitPaletteAtlas(List<Path> jars, List<PaletteRow> paletteRows,
                                         TreeMap<String, byte[]> entries,
                                         List<String> warnings) throws IOException {
        if (paletteRows.isEmpty()) {
            return;
        }
        StringBuilder sb = new StringBuilder();
        sb.append("{\n  \"sources\": [\n");
        for (int i = 0; i < paletteRows.size(); i++) {
            PaletteRow pr = paletteRows.get(i);
            copyResourcePng(jars, pr.paletteKey(), entries, warnings);
            for (String perm : pr.variants().values()) {
                copyResourcePng(jars, perm, entries, warnings);
            }
            // 14-e270 THE PALETTE HOSTING: the base sprite re-hosts BLOCK-PATH
            // so the GENERATED permutation sprite (base + separator + suffix)
            // claims the blocks atlas — under the atlas split the def tree
            // must stay 100% block-side (an item-path palette sprite binds
            // items.png and mixes the whole host def).
            String hostedBase = hostedPaletteBase(pr);
            String baseNs = pr.baseSprite().substring(0, pr.baseSprite().indexOf(':'));
            String basePath = pr.baseSprite().substring(pr.baseSprite().indexOf(':') + 1);
            String hostedPng = "assets/" + GalleryPack.WRAPPER_NS + "/textures/block/palettes/"
                    + baseNs + "/" + basePath + ".png";
            if (!entries.containsKey(hostedPng)) {
                byte[] basePng = readJarResource(jars, pr.baseSprite());
                if (basePng != null) {
                    entries.put(hostedPng, basePng);
                } else {
                    warnings.add("palette hosting: base png missing in jars: "
                            + pr.baseSprite());
                }
            }
            sb.append("    {\"type\": \"minecraft:paletted_permutations\", ")
              .append("\"textures\": [\"").append(hostedBase).append("\"], ")
              .append("\"palette_key\": \"").append(paletteSpritePath(pr.paletteKey())).append("\", ")
              .append("\"permutations\": {");
            boolean first = true;
            for (Map.Entry<String, String> v : pr.variants().entrySet()) {
                if (!first) {
                    sb.append(", ");
                }
                first = false;
                sb.append("\"").append(v.getKey()).append("\": \"")
                  .append(paletteSpritePath(v.getValue())).append("\"");
            }
            sb.append("}, \"separator\": \"").append(pr.separator()).append("\"}");
            sb.append(i + 1 < paletteRows.size() ? ",\n" : "\n");
        }
        sb.append("  ]\n}\n");
        // 14-e270: APPEND (never PUT) — the item route's atlasReferencedTexture
        // singles already live in blocks.json and the append preserves them
        // (the old items.json PUT wiped whatever the earlier emitters wrote).
        appendAtlasSources("assets/minecraft/atlases/blocks.json",
                sb.toString(), entries);
    }

    /** 14-e270: the palette row's base sprite re-hosted under the block-path
     *  space ({@code c-imagine:block/palettes/<ns>/<path>}) — the generated
     *  permutation sprites inherit the path prefix and claim the blocks
     *  atlas (the def tree stays 100% block-side under the atlas split). */
    static String hostedPaletteBase(PaletteRow row) {
        String base = row.baseSprite();
        int c = base.indexOf(':');
        String ns = c > 0 ? base.substring(0, c) : "minecraft";
        String path = c > 0 ? base.substring(c + 1) : base;
        return GalleryPack.WRAPPER_NS + ":block/palettes/" + ns + "/" + path;
    }

    /** Raw bytes of one sprite's PNG from the jar stack (the sprite id's
     *  {@code assets/<ns>/textures/<path>.png} location). */
    private static byte[] readJarResource(List<Path> jars, String spriteId) {
        int c = spriteId.indexOf(':');
        if (c <= 0) {
            return null;
        }
        String file = "assets/" + spriteId.substring(0, c) + "/textures/"
                + spriteId.substring(c + 1) + ".png";
        for (Path jar : jars) {
            try (ZipFile zf = new ZipFile(jar.toFile())) {
                ZipEntry e = zf.getEntry(file);
                if (e != null) {
                    return zf.getInputStream(e).readAllBytes();
                }
            } catch (IOException bad) {
                // try the next jar
            }
        }
        return null;
    }

    /** Full jar resource path ({@code ns:textures/palettes/x.png}) -> sprite id. */
    static String spritePath(String fullResourcePath) {
        int c = fullResourcePath.indexOf(':');
        if (c <= 0) {
            return fullResourcePath;
        }
        String rest = fullResourcePath.substring(c + 1);
        if (rest.startsWith("textures/")) {
            rest = rest.substring("textures/".length());
        }
        if (rest.endsWith(".png")) {
            rest = rest.substring(0, rest.length() - ".png".length());
        }
        return fullResourcePath.substring(0, c) + ":" + rest;
    }

    /**
     * The 26.3 palette ATLAS reference ({@code ns:<name>}) from the manifest's
     * full jar path ({@code ns:textures/palettes/x.png}). 14-e26: the 26.3
     * client resolves paletted_permutations palette ids through the NEW
     * {@code Palette.ID_CONVERTER} — prefix {@code textures/palettes} — so the
     * reference must carry the path WITHOUT the palettes/ segment (the
     * vanilla 26.3 convention: {@code minecraft:trim_base}, file
     * textures/palettes/trim_base.png). The old 1.21.1 readImage used the
     * generic textures/ prefix and wanted {@code ns:palettes/x}; the old emit
     * produced that form, the 26.3 converter doubled it to
     * textures/palettes/palettes/x.png = the resource never found =
     * "Failed to load palette image" on every run since M6 (measured 26.3
     * client.jar bytecode + the vanilla items.json reference shape).
     */
    static String paletteSpritePath(String fullResourcePath) {
        String s = spritePath(fullResourcePath);
        int c = s.indexOf(':');
        if (c <= 0) {
            return s;
        }
        String rest = s.substring(c + 1);
        if (rest.startsWith("palettes/")) {
            return s.substring(0, c + 1) + rest.substring("palettes/".length());
        }
        return s;
    }

    /** Append one atlas-source JSON object's sources into the pack's existing
     *  atlas file (the SpriteSourceList merge is additive — two emitters may
     *  own sources in one file, the palette channel and the 14-cd fluid
     *  channel do). Absent file = create it. */
    private static void appendAtlasSources(String atlasPath, String sourcesJson,
                                           TreeMap<String, byte[]> entries) {
        JsonObject merged = new JsonObject();
        JsonArray sources = new JsonArray();
        byte[] existing = entries.get(atlasPath);
        if (existing != null) {
            try {
                JsonObject prev = JsonParser.parseString(
                        new String(existing, StandardCharsets.UTF_8)).getAsJsonObject();
                if (prev.has("sources") && prev.get("sources").isJsonArray()) {
                    for (JsonElement s : prev.getAsJsonArray("sources")) {
                        sources.add(s);
                    }
                }
            } catch (RuntimeException bad) {
                // an unparseable predecessor: the file is machine-built, the
                // fresh sources array replaces it (never fatal)
            }
        }
        JsonObject add = JsonParser.parseString(sourcesJson).getAsJsonObject();
        for (JsonElement s : add.getAsJsonArray("sources")) {
            boolean present = false;
            for (JsonElement previous : sources) {
                if (previous.equals(s)) { present = true; break; }
            }
            if (!present) sources.add(s);
        }
        merged.add("sources", sources);
        entries.put(atlasPath, merged.toString().getBytes(StandardCharsets.UTF_8));
    }

    /** Copy one raw PNG resource (full {@code ns:textures/...} path) from the jars. */
    private static void copyResourcePng(List<Path> jars, String resource,
                                        TreeMap<String, byte[]> entries,
                                        List<String> warnings) throws IOException {
        int c = resource.indexOf(':');
        if (c <= 0) {
            warnings.add("malformed palette resource path: " + resource);
            return;
        }
        String file = "assets/" + resource.substring(0, c) + "/" + resource.substring(c + 1);
        if (entries.containsKey(file)) {
            return;
        }
        for (Path jar : jars) {
            try (ZipFile zf = new ZipFile(jar.toFile())) {
                ZipEntry e = zf.getEntry(file);
                if (e != null) {
                    entries.put(file, zf.getInputStream(e).readAllBytes());
                    return;
                }
            }
        }
        warnings.add("palette resource missing in jars: " + resource);
    }

    /**
     * Variant model json: the base model with every texture value EQUAL to
     * {@code baseSprite} re-pointed at the permutated sprite
     * ({@code <baseSprite><separator><suffix>}); quoted-value-exact
     * replacement keeps #refs and vanilla textures untouched.
     */
    static String retintModelJson(String baseJson, String originalSprite,
                                  String hostedBase, String separator, String suffix) {
        // the model carries the ORIGINAL base sprite; the retint points it at
        // the HOSTED block-path generated permutation sprite (14-e270)
        String from = "\"" + originalSprite + "\"";
        String to = "\"" + hostedBase + separator + suffix + "\"";
        return baseJson.replace(from, to);
    }

    /** Depth-limited parent walk within the SAME jar as the entry model
     *  (package-visible: GalleryPack's direct-model rows reuse it). */
    static void copyParentGraph(ZipFile zf, List<Path> jars, String modelPath, byte[] modelBytes,
                                        TreeMap<String, byte[]> entries,
                                        List<String> warnings, int depth) throws IOException {
        if (depth > 16) {
            warnings.add("parent chain deeper than 16 at " + modelPath + " — stopped");
            return;
        }
        String json = new String(modelBytes, StandardCharsets.UTF_8);
        String parent = extractStringField(json, "parent");
        if (parent != null && !parent.startsWith("minecraft:")) {
            String parentNs = parent.contains(":")
                    ? parent.substring(0, parent.indexOf(':')) : "minecraft";
            String parentPath = parent.contains(":")
                    ? parent.substring(parent.indexOf(':') + 1) : parent;
            String parentFile = "assets/" + parentNs + "/models/" + parentPath + ".json";
            ZipEntry pe = zf.getEntry(parentFile);
            if (pe != null && !entries.containsKey(parentFile)) {
                byte[] pb = zf.getInputStream(pe).readAllBytes();
                entries.put(parentFile, pb);
                copyParentGraph(zf, jars, parentFile, pb, entries, warnings, depth + 1);
            } else if (pe == null && jars != null && !entries.containsKey(parentFile)
                    && !parentNs.equals("minecraft")) {
                // 14-e256: the parent may live in ANOTHER ladder jar than the
                // model that references it — the one-zip walk missed it and
                // the composite kept sprites the pack never carried. VANILLA
                // parents stay client-side (the bare "block/cube" form lands
                // here with parentNs=minecraft — never copied).
                byte[] pb = modelBytesAcrossJars(jars, parentFile);
                if (pb != null) {
                    entries.put(parentFile, pb);
                    copyParentGraph(zf, jars, parentFile, pb, entries, warnings, depth + 1);
                } else {
                    warnings.add("parent model missing in jar: " + parent
                            + " (referenced by " + modelPath + ")");
                }
            } else if (pe == null && jars == null) {
                warnings.add("parent model missing in jar: " + parent
                        + " (referenced by " + modelPath + ")");
            }
        } else if (parent == null) {
            // VANILLA RULE: a model with no parent is STANDALONE — its own
            // elements are the geometry (ModelBakery bakes it as-is). Nothing
            // to copy upward, so no warning. A parentless model with NO
            // elements (FD canvas_sign: textures only) renders no block quads
            // in vanilla either; its look comes from the block entity.
        }
        // textures owned by a modded namespace get copied into the pack
        Map<String, String> textures = extractTextures(json);
        for (String ref : textures.values()) {
            copyTextureRef(zf, ref, modelPath, entries, warnings);
        }
        // NEOFORGE:COMPOSITE children (14-o): create 6.0 ships nixie_tube /
        // display_link / stock_link as composite models — their texture refs
        // hide in "children" sub-models, and the gallery composite flattens
        // those children (GalleryPack.mergeModelGeometry), so the child
        // sprites must ride the pack exactly like the top-level ones.
        try {
            JsonObject obj = JsonParser.parseString(json).getAsJsonObject();
            if (obj.has("children") && obj.getAsJsonObject("children").isJsonObject()) {
                for (Map.Entry<String, JsonElement> ch : obj.getAsJsonObject("children")
                        .entrySet()) {
                    if (ch.getValue().isJsonObject()) {
                        JsonObject child = ch.getValue().getAsJsonObject();
                        if (child.has("textures") && child.getAsJsonObject("textures")
                                .isJsonObject()) {
                            for (Map.Entry<String, JsonElement> t : child.getAsJsonObject("textures")
                                    .entrySet()) {
                                copyTextureRef(zf, t.getValue().getAsString(),
                                        modelPath + " child " + ch.getKey(), entries, warnings);
                            }
                        }
                    }
                    // 14-e256 THE CHILD PARENT CHAIN: a composite child may be a
                    // PARENT-ONLY stub ({"parent": "..."} — the measured mekanism
                    // factory family: the child's real textures live one graph hop
                    // deeper, the flat walk never carried them, the item def bake
                    // aborted on the missing sprites) or a STRING model ref. Walk
                    // each child's parent graph exactly like the top-level one.
                    String childParent = null;
                    if (ch.getValue().isJsonObject()) {
                        JsonObject child = ch.getValue().getAsJsonObject();
                        if (child.has("parent") && child.get("parent").isJsonPrimitive()) {
                            childParent = child.get("parent").getAsString();
                        }
                    } else if (ch.getValue().isJsonPrimitive()) {
                        childParent = ch.getValue().getAsString();
                    }
                    if (childParent == null || childParent.startsWith("minecraft:")
                            || childParent.startsWith("#")) {
                        continue;
                    }
                    String childNs = childParent.contains(":")
                            ? childParent.substring(0, childParent.indexOf(':')) : "minecraft";
                    String childPath = childParent.contains(":")
                            ? childParent.substring(childParent.indexOf(':') + 1) : childParent;
                    String childFile = "assets/" + childNs + "/models/" + childPath + ".json";
                    if (childNs.equals("minecraft") || entries.containsKey(childFile)) {
                        continue; // vanilla parents resolve client-side; walked files are done
                    }
                    ZipEntry ce = zf.getEntry(childFile);
                    byte[] cb = ce != null ? zf.getInputStream(ce).readAllBytes()
                            : (jars != null ? modelBytesAcrossJars(jars, childFile) : null);
                    if (cb == null) {
                        warnings.add("composite child parent missing in jars: " + childParent
                                + " (referenced by " + modelPath + ")");
                        continue;
                    }
                    entries.put(childFile, cb);
                    copyParentGraph(zf, jars, childFile, cb, entries, warnings, depth + 1);
                }
            }
        } catch (Exception bad) {
            // not a JSON-object model — the string extractors above already
            // did their best; nothing to add for children
        }
    }

    /** The bytes of one model file across the ladder jars (first match
     *  wins, the same order the JarCache reads follow), or null when no
     *  jar carries it. The child-parent walk reads through this when the
     *  referencing model's own jar misses the parent. */
    private static byte[] modelBytesAcrossJars(List<Path> jars, String modelFile) throws IOException {
        if (jars == null) {
            return null;
        }
        for (Path jar : jars) {
            try (ZipFile jf = new ZipFile(jar.toFile())) {
                ZipEntry e = jf.getEntry(modelFile);
                if (e != null) {
                    return jf.getInputStream(e).readAllBytes();
                }
            }
        }
        return null;
    }

    /** Copy ONE concrete modded sprite (the PNG behind a texture ref) into
     *  the pack — the per-ref body shared by the top-level texture walk and
     *  the neoforge:composite children walk. Local ({@code #key}) and
     *  vanilla refs carry nothing to copy; referenced sprites outside the
     *  {@code item|block} directories get explicit atlas sources. */
    private static void copyTextureRef(ZipFile zf, String ref, String modelPath,
                                       TreeMap<String, byte[]> entries,
                                       List<String> warnings) throws IOException {
        if (ref.startsWith("#") || ref.startsWith("minecraft:")) {
            return; // local key or vanilla texture — nothing to copy
        }
        int c = ref.indexOf(':');
        if (c <= 0) {
            return;
        }
        String texNs = ref.substring(0, c);
        String texPath = ref.substring(c + 1);
        String texFile = "assets/" + texNs + "/textures/" + texPath + ".png";
        boolean automatic = texPath.startsWith("item/") || texPath.startsWith("block/");
        if (entries.containsKey(texFile)) {
            if (!automatic) atlasReferencedTexture(ref, entries);
            return;
        }
        ZipEntry te = zf.getEntry(texFile);
        if (te == null) {
            warnings.add("texture missing in jar: " + ref
                    + " (referenced by " + modelPath + ")");
            return;
        }
        byte[] bytes = zf.getInputStream(te).readAllBytes();
        // 14-dr THE STATIC-FRAME RULE: an animated source ships as its first
        // animation frame (cropped to the frame box, NO mcmeta). The item
        // sprite route previously shipped the raw strip with NO mcmeta at
        // all — the strip squashed into one smeared sprite on the client
        // (the measured 18-strip bug); the re-host routes shipped it WITH
        // the mcmeta and animated against the truth's pinned frame (run
        // 42839844310: mysterious_cube/singularity/anomaly crops).
        // GalleryPack.stillFrameCrop owns the rationale.
        byte[] meta = null;
        ZipEntry me = zf.getEntry(texFile + ".mcmeta");
        if (me != null) {
            meta = zf.getInputStream(me).readAllBytes();
        }
        GalleryPack.writeTexture(entries, texFile, ref, bytes, meta, warnings);
        if (!automatic) atlasReferencedTexture(ref, entries);
    }

    /**
     * Vanilla 26.3 uses single sources for model sprites outside directory scans.
     * 14-e270 THE SPLIT LAW: the single rides the BLOCKS stack ONLY — every
     * sprite the def tree resolves must bind blocks.png (uniform blocks is the
     * legal shape the decompiled validateAtlasUsage accepts, and the block
     * channel rejects any model whose sprite claims the items atlas). An
     * items.json claim here would bind the sprite items-first and mix the
     * whole host def.
     */
    private static void atlasReferencedTexture(String ref, TreeMap<String, byte[]> entries) {
        JsonObject source = new JsonObject();
        source.addProperty("type", "minecraft:single");
        source.addProperty("resource", ref);
        JsonArray sources = new JsonArray();
        sources.add(source);
        JsonObject definition = new JsonObject();
        definition.add("sources", sources);
        appendAtlasSources("assets/minecraft/atlases/blocks.json", definition.toString(), entries);
    }

    /** The source types the stock client's SpriteSourceList codec parses
     *  (bare or minecraft:-prefixed names are both accepted — the ladder's
     *  mod files use both spellings). Anything else is a mod-custom loader
     *  (dynamictrees:thick_branch_rings) the stock client cannot parse. */
    private static final java.util.Set<String> VANILLA_ATLAS_SOURCE_TYPES = java.util.Set.of(
            "single", "directory", "filter", "unstitched_rectangle", "paletted_permutations");

    /**
     * 14-e252 THE MOD-ATLAS CARRY (see the build() call site for the measured
     * failure): every {@code assets/<ns>/atlases/*.json} a MOD jar ships is
     * carried into the pack — filtered to the stock client's source types,
     * merged additively (never replacing the pack's own emitters), with every
     * mod-namespace PNG the accepted sources reference copied alongside.
     * The vanilla client jar (extraAssets) is NOT scanned: its own atlas
     * files always load from the client's resources — carrying them would
     * only duplicate the stack (appendAtlasSources dedupes, but the zip
     * grows for nothing).
     */
    static void carryModAtlasSources(List<Path> jars, TreeMap<String, byte[]> entries,
                                     List<String> warnings) throws IOException {
        for (Path jar : jars) {
            try (ZipFile zf = new ZipFile(jar.toFile())) {
                var en = zf.entries();
                while (en.hasMoreElements()) {
                    ZipEntry e = en.nextElement();
                    String name = e.getName();
                    int atlasMarker = name.indexOf("/atlases/");
                    if (e.isDirectory() || atlasMarker < 0 || !name.startsWith("assets/")
                            || !name.endsWith(".json")) {
                        continue;
                    }
                    JsonObject root;
                    try {
                        root = JsonParser.parseString(
                                new String(zf.getInputStream(e).readAllBytes(),
                                        StandardCharsets.UTF_8)).getAsJsonObject();
                    } catch (RuntimeException bad) {
                        warnings.add("mod atlas: unparseable json skipped: " + name
                                + " (" + jar.getFileName() + ")");
                        continue;
                    }
                    JsonArray sources = root.has("sources") && root.get("sources").isJsonArray()
                            ? root.getAsJsonArray("sources") : new JsonArray();
                    JsonArray accepted = new JsonArray();
                    for (JsonElement s : sources) {
                        if (!s.isJsonObject()) {
                            continue;
                        }
                        JsonObject src = s.getAsJsonObject();
                        String type = src.has("type") && src.get("type").isJsonPrimitive()
                                ? src.get("type").getAsString() : "";
                        String bare = type.startsWith("minecraft:")
                                ? type.substring("minecraft:".length()) : type;
                        if (!VANILLA_ATLAS_SOURCE_TYPES.contains(bare)) {
                            warnings.add("mod atlas: custom source type skipped: " + type
                                    + " (" + name + " in " + jar.getFileName() + ")");
                            continue;
                        }
                        if (bare.equals("paletted_permutations")) {
                            normalizeTrimPalettes(src, name, warnings);
                        }
                        copyModAtlasPngs(zf, jar, bare, src, entries, warnings);
                        accepted.add(src);
                    }
                    if (accepted.isEmpty()) {
                        continue;
                    }
                    String atlasFile = name.substring(atlasMarker + "/atlases/".length());
                    if (atlasFile.equals("blocks.json") || atlasFile.equals("items.json")) {
                        // THE ATLAS ID IS THE FILE NAME (SpriteSourceList
                        // getResourceStack reads atlases/<id>.json across ALL
                        // namespace directories) — every mod's blocks.json /
                        // items.json feeds the vanilla blocks / items atlas.
                        // 14-e270 THE SPLIT LAW (the measured twenty-sixth
                        // flight's 3,137 block-model rejects): a mod's
                        // blocks.json rides the BLOCKS stack and its
                        // items.json rides the ITEMS stack — the old
                        // both-stacks clone (the 14-cd fluid law) made
                        // MaterialBaker bind every block-path sprite
                        // items-first and the block channel rejected every
                        // model carrying one. The item pipeline reaches
                        // block-side sprites through the decompiled blocks
                        // fallback (items null -> blocks) — no cross-claim
                        // needed.
                        appendAtlasSources("assets/minecraft/atlases/" + atlasFile,
                                "{\"sources\": " + accepted.toString() + "}", entries);
                    } else {
                        // any other atlas file name (armor_trims.json = the
                        // worn-armor trim atlas) merges additively at its
                        // original path: THREE ladder mods ship armor_trims.json
                        // (create, biomesoplenty, supplementaries — different
                        // namespace directories) and every one's
                        // paletted_permutations must survive
                        appendAtlasSources(name,
                                "{\"sources\": " + accepted.toString() + "}", entries);
                    }
                    warnings.add("mod atlas carried: " + name + " ("
                            + accepted.size() + " source(s))");
                }
            }
        }
    }

    /** The 26.3 trim palette material set — measured from the 26.3 client
     *  jar's own items.json paletted_permutations source (16 materials).
     *  A carried 1.21.1-era permutation naming a material OUTSIDE this set
     *  cannot resolve on the 26.3 client and is dropped with a warning. */
    private static final java.util.Set<String> TRIM263_MATERIALS = java.util.Set.of(
            "amethyst", "copper", "copper_darker", "diamond", "diamond_darker",
            "emerald", "gold", "gold_darker", "iron", "iron_darker", "lapis",
            "netherite", "netherite_darker", "quartz", "redstone", "resin");

    /**
     * Rewrite a carried 1.21.1-era trim paletted_permutations source to the
     * 26.3 palette system. The 1.21.1 files referenced
     * {@code minecraft:trims/color_palettes/<name>} (palette_key
     * {@code .../trim_palette}); the 26.3 client ships
     * {@code minecraft:trim_base} + {@code minecraft:trim/<name>} instead
     * and carries NO color_palettes PNGs — a carried source keeping the old
     * refs would fail to resolve and generate nothing (the carry would be
     * dead bytes). PIXEL-PROVEN EQUIVALENCE (this receipt's offline probe):
     * trims/color_palettes/trim_palette.png (1.21.1 client jar) and
     * palettes/trim_base.png (26.3 client jar) share the identical 8-color
     * key set {(0,32,64,...,224) gray}, and quartz/emerald/amethyst/lapis/
     * copper/iron/gold/diamond/redstone/netherite palettes are pixel-identical
     * between the two jars — the rewrite is a faithful port, not a guess.
     * Mod-namespace palette refs (biomesoplenty:trims/color_palettes/*)
     * stay untouched: their PNGs ride the pack (copyModAtlasPngs).
     */
    static void normalizeTrimPalettes(JsonObject src, String atlasName, List<String> warnings) {
        if (src.has("palette_key") && src.get("palette_key").isJsonPrimitive()) {
            String key = src.get("palette_key").getAsString();
            if (isVanillaOldTrimPaletteRef(key)) {
                src.addProperty("palette_key", "minecraft:trim_base");
            }
        }
        if (src.has("permutations") && src.get("permutations").isJsonObject()) {
            JsonObject perms = src.getAsJsonObject("permutations");
            JsonObject rewritten = new JsonObject();
            for (var p : perms.entrySet()) {
                String ref = p.getValue().isJsonPrimitive() ? p.getValue().getAsString() : "";
                if (isVanillaOldTrimPaletteRef(ref)) {
                    String material = ref.substring(ref.lastIndexOf('/') + 1);
                    if (TRIM263_MATERIALS.contains(material)) {
                        rewritten.addProperty(p.getKey(), "minecraft:trim/" + material);
                    } else {
                        warnings.add("mod atlas: trim material missing on 26.3 dropped: "
                                + material + " (" + atlasName + ")");
                    }
                } else {
                    rewritten.add(p.getKey(), p.getValue());
                }
            }
            src.add("permutations", rewritten);
        }
    }

    /** TRUE for the 1.21.1-era vanilla trim palette refs: a bare or
     *  minecraft:-prefixed id whose path sits inside trims/color_palettes/
     *  (bare sprite ids in atlas jsons resolve to minecraft: — vanilla
     *  semantics). Any other minecraft-ns palette ref passes untouched. */
    private static boolean isVanillaOldTrimPaletteRef(String ref) {
        if (ref == null) {
            return false;
        }
        String path = ref.startsWith("minecraft:") ? ref.substring("minecraft:".length()) : ref;
        return !path.contains(":") && path.startsWith("trims/color_palettes/");
    }

    /** Copy the mod-namespace PNGs one accepted atlas source references:
     *  single's resource, paletted_permutations' base textures + palette
     *  PNGs. minecraft:-namespace refs stay uncarried — the client resolves
     *  them from its own resources (the trim palettes ride vanilla). */
    private static void copyModAtlasPngs(ZipFile zf, Path jar, String bareType, JsonObject src,
                                         TreeMap<String, byte[]> entries, List<String> warnings)
            throws IOException {
        List<String> refs = new ArrayList<>();
        if (bareType.equals("single")) {
            if (src.has("resource") && src.get("resource").isJsonPrimitive()) {
                refs.add(src.get("resource").getAsString());
            }
        } else if (bareType.equals("paletted_permutations")) {
            if (src.has("textures") && src.get("textures").isJsonArray()) {
                for (JsonElement t : src.getAsJsonArray("textures")) {
                    if (t.isJsonPrimitive()) {
                        refs.add(t.getAsString());
                    }
                }
            }
            if (src.has("palette_key") && src.get("palette_key").isJsonPrimitive()) {
                refs.add(src.get("palette_key").getAsString());
            }
            if (src.has("permutations") && src.get("permutations").isJsonObject()) {
                for (var p : src.getAsJsonObject("permutations").entrySet()) {
                    if (p.getValue().isJsonPrimitive()) {
                        refs.add(p.getValue().getAsString());
                    }
                }
            }
        }
        for (String ref : refs) {
            int c = ref.indexOf(':');
            String texNs = c > 0 ? ref.substring(0, c) : "minecraft";
            if (texNs.equals("minecraft")) {
                continue;
            }
            String texFile = "assets/" + texNs + "/textures/" + ref.substring(c + 1) + ".png";
            if (entries.containsKey(texFile)) {
                continue;
            }
            ZipEntry te = zf.getEntry(texFile);
            if (te == null) {
                warnings.add("mod atlas: texture missing in jar: " + ref
                        + " (" + jar.getFileName() + ")");
                continue;
            }
            byte[] bytes = zf.getInputStream(te).readAllBytes();
            GalleryPack.writeTexture(entries, texFile, ref, bytes, null, warnings);
        }
    }

    // ---- emitters ---------------------------------------------------------------

    static String packMcmeta() {
        return "{\n"
                + "  \"pack\": {\n"
                + "    \"description\": \"c-imagine F2V 2.0 visual pack (generated)\",\n"
                + "    \"pack_format\": " + PACK_FORMAT_MAJOR + ",\n"
                + "    \"min_format\": [" + PACK_FORMAT_MAJOR + ", " + PACK_FORMAT_MINOR + "],\n"
                + "    \"max_format\": [" + PACK_FORMAT_MAJOR + ", " + PACK_FORMAT_MINOR + "]\n"
                + "  }\n"
                + "}\n";
    }

    /**
     * One {@code items/<host>.json} definition: a range_dispatch over the
     * custom_model_data float property with the vanilla look as fallback.
     * Entries arrive sorted by threshold (vanilla defs list ascending).
     */
    /** The row's transformation (a row-major matrix) when its mesh shrank to fit. */
    private static String scaleField(String modelRef) {
        double k = GalleryPack.modelScale(modelRef);
        if (k == 1) {
            return "";
        }
        // the layer's local transform works on 0..1 model space: scale about the
        // block centre, not its corner (measured: a bare scale lands k=2 meshes half a block off)
        double t = (1 - k) / 2;
        return ", \"transformation\": [" + k + ",0,0," + t + ", 0," + k + ",0," + t + ", 0,0," + k + "," + t
                + ", 0,0,0,1]";
    }

    static String itemDef(String hostPath, List<Map.Entry<Float, String>> entries) {
        return itemDef(hostPath, entries, null, Map.of());
    }

    static String itemDef(String hostPath, List<Map.Entry<Float, String>> entries, String fallbackRef) {
        return itemDef(hostPath, entries, fallbackRef, Map.of());
    }

    /** 14-e264: the fallback = a PACK composite (the host's vanilla sprite hosted
     *  block-path) when given — the vanilla item sprite = an item-path sprite = the
     *  items-atlas instance inside a tree whose other children carry the
     *  blocks-atlas instances = the mixed tree the whole-def abort rides (the
     *  decompiled CuboidItemModelWrapper.validateAtlasUsage law: ONE atlas per
     *  tree). The fallback = the no-match render (cosmetic: every dispatched
     *  stack matches a threshold) — the honest paper-look tile keeps it.
     *
     *  <p>14-e309 THE NODE TINT, the range-dispatch form: the entries whose
     *  item carries a visual-tints-items.tsv row get the constant multiply on
     *  their model node (the quads route's honest lever — the captured
     *  textures are SHARED hosted copies the sprite multiply cannot touch
     *  without corrupting every other consumer). The injection = TEXTUAL on
     *  purpose (the e61 law: the seeded nodes ride byte-stable, a gson DOM
     *  would reflow the 315 MB host); the nodes that already carry tints
     *  (the seed's own tint nodes) are skipped verbatim — one tint source
     *  per node, never two. Absent map = byte-identical. */
    static String itemDef(String hostPath, List<Map.Entry<Float, String>> entries, String fallbackRef,
                          Map<Float, double[]> nodeTints) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\n  \"model\": {\n")
          .append("    \"type\": \"minecraft:range_dispatch\",\n")
          .append("    \"property\": \"minecraft:custom_model_data\",\n")
          .append("    \"entries\": [\n");
        for (int i = 0; i < entries.size(); i++) {
            Map.Entry<Float, String> e = entries.get(i);
            double[] tint = nodeTints.get(e.getKey());
            sb.append("      {\"threshold\": ").append(e.getKey()).append(", \"model\": ");
            JsonObject override = GalleryPack.itemNode(e.getValue());
            if (override != null) {
                if (tint != null && !override.has("tints")) {
                    GalleryPack.applyShadeTint(override, tint);
                }
                sb.append(override).append('}');
            } else {
                String plain = "{\"type\": \"minecraft:model\", \"model\": \""
                        + e.getValue() + '"' + scaleField(e.getValue()) + "}";
                sb.append(tint != null ? injectNodeTintTextual(plain, tint) : plain);
                sb.append('}');
            }
            sb.append(i + 1 < entries.size() ? ",\n" : "\n");
        }
        sb.append("    ],\n")
          .append("    \"fallback\": {\"type\": \"minecraft:model\", \"model\": \"")
          .append(fallbackRef != null ? fallbackRef : "minecraft:item/" + hostPath)
          .append("\"}\n")
          .append("  }\n}\n");
        return sb.toString();
    }

    /** 14-e309: the textual tint injection for the emitted plain nodes —
     *  one compact object, the tints array inserted before the node's own
     *  closing brace (the emitter's byte-stable style, the e61 law). A
     *  node that already carries tints = skipped (one tint source per
     *  node). */
    static String injectNodeTintTextual(String node, double[] tint) {
        if (node.contains("\"tints\"")) {
            return node;
        }
        int r = (int) Math.round(Math.min(1.0, Math.max(0.0, tint[0])) * 255);
        int g = (int) Math.round(Math.min(1.0, Math.max(0.0, tint[1])) * 255);
        int b = (int) Math.round(Math.min(1.0, Math.max(0.0, tint[2])) * 255);
        int argb = (255 << 24) | (r << 16) | (g << 8) | b;
        String tints = ", \"tints\": [{\"type\": \"minecraft:constant\", \"value\": " + argb + "}]";
        int cut = node.lastIndexOf('}');
        return node.substring(0, cut) + tints + "}";
    }

    /** 14-e264: the uniform-tree fallback for one host — the host's vanilla item
     *  sprite hosted block-path inside the flat-quad composite, or null (the
     *  caller keeps the vanilla fallback ref) when no jar carries the sprite. */
    private static String fallbackComposite(String hostPath, List<Path> jars,
                                            TreeMap<String, byte[]> entries,
                                            List<String> warnings) throws IOException {
        return GalleryPack.synthesizeSpriteFlatComposite(jars, "minecraft:item/" + hostPath,
                "fallback_" + hostPath, "fallback_" + hostPath, entries, warnings);
    }

    /**
     * 14-e61 THE PAGE-COMPOSITE OVERLAY MERGE: append the page rows to the
     * SERVED pack's {@code paper.json} in place. The merge is TEXTUAL on
     * purpose: the seeded definition carries ~96k rows (315 MB measured on
     * the run-496 seed) and a gson DOM would inflate it past every boot
     * heap — while the emitter's layout is byte-stable (the same writer
     * produced it), so the additions insert before the entries array's
     * closing marker. The page thresholds (900000+) sit ABOVE every
     * existing row (the gallery 100000+, the items 1798+, the fluids
     * 400000+, the fluid cubes 410000+), so appending keeps the ascending
     * order the range_dispatch semantics need. The emitter's per-entry model
     * nodes are untouched verbatim (the 14-cz tint nodes and the
     * transformation-carrying nodes keep their seed-baked shapes). A layout
     * mismatch = a warning, no merge (the page lane then never spawns — the
     * honest fallback to the per-cell path).
     */
    public static void mergeItemDefNodes(TreeMap<String, byte[]> entries,
                                    List<Map.Entry<Float, String>> nodeAdditions,
                                    List<String> warnings) throws IOException {
        if (nodeAdditions.isEmpty()) {
            return;
        }
        String host = "assets/minecraft/items/paper.json";
        byte[] raw = entries.get(host);
        if (raw == null) {
            warnings.add("gallerypage: no paper.json in the served pack — page rows dropped");
            return;
        }
        String body = new String(raw, StandardCharsets.UTF_8);
        StringBuilder rows = new StringBuilder();
        for (int i = 0; i < nodeAdditions.size(); i++) {
            Map.Entry<Float, String> a = nodeAdditions.get(i);
            rows.append("      {\"threshold\": ").append(a.getKey())
                .append(", \"model\": ").append(a.getValue()).append('}');
            if (i + 1 < nodeAdditions.size()) {
                rows.append(",\n");
            }
        }
        String marker = "\n    ],\n    \"fallback\"";
        int cut = body.lastIndexOf(marker);
        if (cut < 0 || !body.contains("\"entries\": [")) {
            warnings.add("gallerypage: paper.json is not the emitter's layout — "
                    + "the page rows dropped (the per-cell path rides)");
            return;
        }
        String merged = body.substring(0, cut) + ",\n" + rows + body.substring(cut);
        entries.put(host, merged.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * 14-e71 THE NODE TABLE FROM THE SERVED PACK: ONE pass over the seeded
     * {@code paper.json} extracts EVERY entry's model node verbatim
     * (ref -> the node JSON substring, the 14-cz tint nodes and the
     * minecraft:composite wrappers included). The page-composite assembly
     * composes the page entry from THESE nodes — the per-cell tint/complex
     * node structure survives byte-for-byte (the element-merge path could
     * not carry the per-mesh node tints: the 500 run's 37 door reds rode
     * that hole). The node key = the ref the entry dispatches to; a
     * composite entry's key = the threshold's OWN ref only if it appears as
     * the entry's "model" — composite refs (the node carries sub-models)
     * are keyed by their ref too (the entry text names the threshold, the
     * node carries the children — the caller detects them by the node
     * shape, not the key).
     */
    public static java.util.Map<Float, String> readEntryNodes(
            TreeMap<String, byte[]> entries) {
        java.util.Map<Float, String> out = new java.util.HashMap<>();
        String host = "assets/minecraft/items/paper.json";
        byte[] raw = entries.get(host);
        if (raw == null) {
            return out;
        }
        String body = new String(raw, StandardCharsets.UTF_8);
        int i = body.indexOf("\"entries\": [");
        if (i < 0) {
            return out;
        }
        int end = body.indexOf("\"fallback\"", i);
        if (end < 0) {
            end = body.length();
        }
        // walk entry by entry: {"threshold": X, "model": NODE}
        int pos = i;
        while (true) {
            int entryAt = body.indexOf("{\"threshold\":", pos);
            if (entryAt < 0 || entryAt >= end) {
                break;
            }
            int modelKey = body.indexOf("\"model\":", entryAt);
            if (modelKey < 0 || modelKey >= end) {
                break;
            }
            int objAt = body.indexOf('{', modelKey);
            if (objAt < 0) {
                break;
            }
            // the balanced object scan
            int depth = 0, objEnd = objAt, scan = objAt;
            boolean inStr = false, esc = false;
            while (scan < end) {
                char c = body.charAt(scan);
                if (inStr) {
                    if (esc) esc = false;
                    else if (c == '\\') esc = true;
                    else if (c == '"') inStr = false;
                } else if (c == '"') inStr = true;
                else if (c == '{') depth++;
                else if (c == '}') {
                    depth--;
                    if (depth == 0) { objEnd = scan; break; }
                }
                scan++;
            }
            String node = body.substring(objAt, objEnd + 1);
            // 14-e71: THE KEY = THE ENTRY'S THRESHOLD (the cmd float) — the
            // composite/tint nodes never name their parent ref (the first
            // "model" field inside = the first CHILD's ref), so the ref-keyed
            // table missed the whole quad-route class (the 500's 37 door
            // reds). The cmd = the universal key: the resolved rows carry it,
            // the entries dispatch by it.
            int tStart = body.indexOf(':', entryAt) + 1;
            int tEnd = body.indexOf(',', tStart);
            try {
                float threshold = Float.parseFloat(body.substring(tStart, tEnd).trim());
                out.putIfAbsent(threshold, node);
            } catch (NumberFormatException bad) {
                // the malformed entry rides
            }
            pos = objEnd + 1;
        }
        return out;
    }

    /**
     * 14-e67 THE REF-SCALE TABLE FROM THE SERVED PACK: extract the
     * normalize-compensation factor per model ref from the seeded
     * {@code paper.json}'s per-entry transformation matrices. The overlay
     * JVM never ran the pack build, so GalleryPack's MODEL_SCALE map is
     * EMPTY there and the page merge cannot ask it — the served definition
     * IS the client's own k table (the seed build baked the matrix into
     * every oversized ref's entry), so the overlay reads it back textually.
     * A ref with no entry or no transformation = 1.0 (the plain composite).
     * The needle carries the closing quote so a prefix ref (g21) never
     * matches g210's entry.
     */
    public static java.util.Map<String, Double> readRefScales(
            TreeMap<String, byte[]> entries, java.util.Collection<String> refs) {
        java.util.Map<String, Double> out = new java.util.HashMap<>();
        String host = "assets/minecraft/items/paper.json";
        byte[] raw = entries.get(host);
        if (raw == null || refs.isEmpty()) {
            return out;
        }
        String body = new String(raw, StandardCharsets.UTF_8);
        for (String ref : refs) {
            // the seeded entries mix TWO emitter formats: the plain branch
            // writes spaced JSON, the itemNode branch writes compact JSON —
            // match both or the gallery refs (the compact node entries, the
            // bulk of the picks) are missed (the 14-e67 lesson: the first
            // parse found 13/43 refs, k>1: 0, and the harness's own cell
            // check stayed empty)
            int at = body.indexOf("\"model\": \"" + ref + "\"");
            if (at < 0) {
                at = body.indexOf("\"model\":\"" + ref + "\"");
            }
            if (at < 0) {
                continue;
            }
            int tAt = body.indexOf("\"transformation\": [", at);
            if (tAt < 0) {
                tAt = body.indexOf("\"transformation\":[", at);
            }
            int entryEnd = body.indexOf("}}", at);
            if (tAt < 0 || (entryEnd >= 0 && tAt > entryEnd)) {
                out.put(ref, 1.0);
                continue;
            }
            int start = body.indexOf('[', tAt) + 1;
            int end = body.indexOf(']', start);
            if (end < 0) {
                out.put(ref, 1.0);
                continue;
            }
            try {
                String[] nums = body.substring(start, end).split(",");
                out.put(ref, Double.parseDouble(nums[0].trim()));
            } catch (NumberFormatException bad) {
                out.put(ref, 1.0);
            }
        }
        return out;
    }

    static JsonObject itemModelNode(String ref) {
        return JsonParser.parseString("{\"type\":\"minecraft:model\",\"model\":\"" + ref
                + "\"" + scaleField(ref) + "}").getAsJsonObject();
    }

    /**
     * One {@code items/<host>.json} SELECT definition: the 26.3
     * select-dispatch surface (javap-proven
     * {@code renderer.item.properties.select.CustomModelDataProperty}: the
     * property reads {@code custom_model_data.strings} at {@code index},
     * default 0; {@code when} is a plain STRING). The vanilla look stays the
     * fallback branch, exactly like the range_dispatch variant.
     */
    static String selectDef(String hostPath, List<Map.Entry<String, String>> cases) {
        return selectDef(hostPath, cases, null);
    }

    /** 14-e264: the select dispatch carries the uniform-tree fallback too (the
     *  same one-atlas-per-tree law — the brick def's tree = the flat composites). */
    static String selectDef(String hostPath, List<Map.Entry<String, String>> cases, String fallbackRef) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\n  \"model\": {\n")
          .append("    \"type\": \"minecraft:select\",\n")
          .append("    \"property\": \"minecraft:custom_model_data\",\n")
          .append("    \"index\": 0,\n")
          .append("    \"cases\": [\n");
        for (int i = 0; i < cases.size(); i++) {
            Map.Entry<String, String> e = cases.get(i);
            sb.append("      {\"when\": \"").append(e.getKey())
              .append("\", \"model\": {\"type\": \"minecraft:model\", \"model\": \"")
              .append(e.getValue()).append('"').append(scaleField(e.getValue())).append("}}");
            sb.append(i + 1 < cases.size() ? ",\n" : "\n");
        }
        sb.append("    ],\n")
          .append("    \"fallback\": {\"type\": \"minecraft:model\", \"model\": \"")
          .append(fallbackRef != null ? fallbackRef : "minecraft:item/" + hostPath)
          .append("\"}\n")
          .append("  }\n}\n");
        return sb.toString();
    }

    // ---- deterministic zip ------------------------------------------------------

    /** The stock client rejects even required server packs above 250 MiB. */
    public static void validateDownloadSize(long bytes) throws IOException {
        if (bytes > 262_144_000L) {
            throw new IOException("resource pack exceeds vanilla's 250 MiB download limit: " + bytes);
        }
    }

    /** Deterministic zip: sorted entries, fixed timestamps, fixed level. */
    public static byte[] zip(TreeMap<String, byte[]> entries) throws IOException {
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(bos, StandardCharsets.UTF_8)) {
            zos.setLevel(9);
            zos.setMethod(ZipOutputStream.DEFLATED);
            for (Map.Entry<String, byte[]> e : entries.entrySet()) {
                ZipEntry ze = new ZipEntry(e.getKey());
                // a constant is what matters for byte-identical builds
                ze.setTime(FIXED_EPOCH);
                zos.putNextEntry(ze);
                zos.write(e.getValue());
                zos.closeEntry();
            }
        }
        return bos.toByteArray();
    }

    public static String sha1Hex(byte[] data) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            return String.format("%040x", new BigInteger(1, md.digest(data)));
        } catch (Exception e) {
            throw new IllegalStateException("sha1 unavailable", e);
        }
    }

    // ---- minimal model-json scanning (no JSON library on the plugin side) -------

    /** First top-level {@code "field": "value"} string in a flat JSON body. */
    static String extractStringField(String json, String field) {
        String needle = "\"" + field + "\"";
        int k = json.indexOf(needle);
        if (k < 0) {
            return null;
        }
        int colon = json.indexOf(':', k + needle.length());
        if (colon < 0) {
            return null;
        }
        int open = json.indexOf('"', colon);
        if (open < 0) {
            return null;
        }
        int close = json.indexOf('"', open + 1);
        if (close < 0) {
            return null;
        }
        return json.substring(open + 1, close);
    }

    /**
     * The {@code "textures": {...}} object of a model json as key->value
     * strings (brace-balanced; values are plain resource strings).
     */
    static Map<String, String> extractTextures(String json) {
        Map<String, String> out = new HashMap<>();
        String needle = "\"textures\"";
        int k = json.indexOf(needle);
        if (k < 0) {
            return out;
        }
        int open = json.indexOf('{', k);
        if (open < 0) {
            return out;
        }
        int depth = 0;
        int i = open;
        for (; i < json.length(); i++) {
            char c = json.charAt(i);
            if (c == '{') {
                depth++;
            } else if (c == '}') {
                depth--;
                if (depth == 0) {
                    break;
                }
            }
        }
        if (depth != 0) {
            return out;
        }
        String body = json.substring(open + 1, i);
        // parse "key": "value" pairs
        int p = 0;
        while (true) {
            int keyOpen = body.indexOf('"', p);
            if (keyOpen < 0) {
                break;
            }
            int keyClose = body.indexOf('"', keyOpen + 1);
            if (keyClose < 0) {
                break;
            }
            int colon = body.indexOf(':', keyClose);
            if (colon < 0) {
                break;
            }
            int valOpen = body.indexOf('"', colon);
            if (valOpen < 0) {
                break;
            }
            int valClose = body.indexOf('"', valOpen + 1);
            if (valClose < 0) {
                break;
            }
            out.put(body.substring(keyOpen + 1, keyClose),
                    body.substring(valOpen + 1, valClose));
            p = valClose + 1;
        }
        return out;
    }

    // ---- CLI --------------------------------------------------------------------

    public static void main(String[] args) throws Exception {
        if (args.length == 1 && args[0].equals("--selftest")) {
            System.exit(selftest() ? 0 : 1);
            return;
        }
        if (args.length >= 3 && args[0].equals("--build")) {
            Path modsDir = Path.of(args[1]);
            Path outDir = Path.of(args[2]);
            // 15-e91: the BE-ANIM parts table loads in the CLI JVM too (the
            // seed-pack build = this main, the plugin's boot load never ran
            // here) — the absent table = the static replay, named
            List<String> beanimTried = BeAnimParts.load(
                    Path.of(System.getProperty("user.dir"), "scripts", "cimscene"), outDir);
            for (String w : BeAnimParts.warnings()) {
                System.out.println("f2v pack: warn " + w);
            }
            System.out.println("f2v beanim: parts table "
                    + (BeAnimParts.hasTable()
                            ? "loaded (" + BeAnimParts.families().size() + " family(ies), tried "
                                    + beanimTried + ")"
                            : "absent — the static replay rides (tried " + beanimTried + ")"));
            // 15-e91: the loaded table carries into the pack dir (the boot's
            // load tries base too — the replay's axis/s_class reads ride the
            // table at boot, where scripts/cimscene may not sit)
            if (BeAnimParts.hasTable()) {
                try {
                    BeAnimParts.copyTable(outDir.resolve(
                            "visual-gallery-beanim-parts.tsv"));
                } catch (Exception copyBad) {
                    System.out.println("f2v pack: warn beanim: table carry failed: "
                            + copyBad);
                }
            }
            // 15-e98: the particle adopt table loads in the CLI JVM too (the
            // same two-path law) and carries into the pack dir — the absent
            // table = the billboard route rides absent, named
            List<String> pbTried = loadParticleBillboardTable(
                    Path.of(System.getProperty("user.dir"), "scripts", "f2v", "dig"),
                    outDir);
            for (String w : particleBillboardWarnings()) {
                System.out.println("f2v pack: warn " + w);
            }
            System.out.println("f2v pbillboard: adopt table "
                    + (hasParticleBillboardTable()
                            ? "loaded (" + particleBillboardTable.size()
                                    + " row(s), tried " + pbTried + ")"
                            : "absent — the billboard route rides absent (tried "
                                    + pbTried + ")"));
            if (hasParticleBillboardTable()) {
                try {
                    copyParticleBillboardTable(outDir.resolve(
                            "particle-adopt-wiring-e99.tsv"));
                } catch (Exception copyBad) {
                    System.out.println("f2v pack: warn pbillboard: table carry failed: "
                            + copyBad);
                }
            }
            // 15-e99: the null-look route table loads by the same two-path
            // law and carries into the pack dir (the replay consults it
            // before the mapping — the absent table = the route rides
            // absent, the poof ledger's standing shape, named)
            loadParticleNulllookTable(
                    Path.of(System.getProperty("user.dir"), "scripts", "f2v", "dig"),
                    outDir);
            System.out.println("f2v pnulllook: route table "
                    + (hasParticleNulllookTable()
                            ? "loaded (" + particleNulllookTable.size()
                                    + " row(s))"
                            : "absent — the null-look route rides absent"));
            if (hasParticleNulllookTable()) {
                try {
                    copyParticleNulllookTable(outDir.resolve(
                            "visual-gallery-particles-nulllook.tsv"));
                } catch (Exception copyBad) {
                    System.out.println("f2v pack: warn pnulllook: table carry failed: "
                            + copyBad);
                }
            }
            Path manifest = outDir.resolve("visual-items.tsv");
            List<Path> extraAssets = new ArrayList<>();
            for (int i = 3; i < args.length - 1; i++) {
                if (args[i].equals("--manifest")) {
                    manifest = Path.of(args[i + 1]);
                }
                if (args[i].equals("--assets")) {
                    // 14-e256: ':'-separated list (the 26.3 client first, the
                    // 1.21.1 client-extra second — first-match-wins keeps the
                    // render target's art where both carry the sprite, and the
                    // 1.21.1 jar fills the gaps for the sprites 26.3 renamed,
                    // the measured chain class). The property form
                    // (-Dcim.f2v.assetsJars) already splits the same way.
                    for (String s : args[i + 1].split(":")) {
                        if (!s.isBlank()) {
                            extraAssets.add(Path.of(s));
                        }
                    }
                }
            }
            List<VisualItem> rows = Files.isRegularFile(manifest)
                    ? readManifest(manifest) : List.of();
            CarrierPlan plan = carrierPlan(outDir, modsDir,
                    readBlockManifest(outDir.resolve("visual-blocks.tsv")), true);
            Result r = withNotes(build(modsDir, outDir, rows,
                    readEquipmentManifest(outDir.resolve("visual-equipment.tsv")),
                    plan.effective(),
                    readPaletteManifest(outDir.resolve("visual-palettes.tsv")),
                    extraAssets), plan.notes());
            writeResolvedBlocks(outDir, r.blocks());
            System.out.println("f2v pack: built (" + r.items().size() + " item(s), "
                    + r.gallery().size() + " gallery state(s), "
                    + r.entryCount() + " zip entries, sha1=" + r.sha1() + ", "
                    + r.warnings().size() + " warning(s), "
                    + r.placeholders().size() + " placeholder sprite(s) — see placeholders.tsv)");
            // 14-e162 THE BUILD-RECEIPT CONTRACT: the warnings = the bake
            // provenance (the tint-bake/emissive/ao-tint receipts, the
            // placeholder attributions) — the CLI build = the CI's only
            // build path (the fast boot shards never rebuild), so the
            // warnings MUST land in pack-build.log or the provenance hole
            // eats the arbiter's evidence (the e161 landing's own lesson:
            // the bake fired, the receipts were invisible, the read went
            // through the pack pixels instead).
            for (String w : r.warnings()) {
                System.out.println("f2v pack: warn " + w);
            }
            return;
        }
        System.err.println("usage: F2vPack --build <modsDir> <outDir> [--manifest <tsv>]"
                + " [--assets <vanillaClientJar>]");
        System.err.println("       F2vPack --selftest");
        System.exit(2);
    }

    // ---- selftest -----------------------------------------------------------------

    /** Fixture model jsons (fakemod) — parent chain + modded textures. */
    private static final String MODEL_COOL_SWORD =
            "{\"parent\": \"fakemod:item/parent_model\", \"textures\": {\"layer0\": \"fakemod:item/cool_sword_tex\"}}";
    private static final String MODEL_PARENT =
            "{\"parent\": \"minecraft:item/handheld\", \"textures\": {\"layer0\": \"fakemod:item/parent_tex\"}}";
    private static final String MODEL_DEEP =
            "{\"parent\": \"minecraft:item/handheld\", \"textures\": {\"layer0\": \"fakemod:deep/custom_tex\"}}";
    private static final String MODEL_WAND =
            "{\"parent\": \"minecraft:item/handheld\", \"textures\": {\"layer0\": \"fakemod:item/wand_tex\"}}";
    private static final String MODEL_BLOCK =
            "{\"parent\": \"minecraft:block/cube_all\", \"textures\": {\"all\": \"fakemod:block/rock_tex\"}}";
    private static final String MODEL_GEM =
            "{\"parent\": \"minecraft:item/generated\", \"textures\": {\"layer0\": \"fakemod:item/gem_tex\"}}";

    /** Gallery fixtures: element models + blockstates (variants/multipart). */
    private static final String MODEL_PANE_POST =
            "{\"textures\": {\"tex\": \"fakemod:block/post_tex\"}, "
            + "\"elements\": [{\"from\": [7,0,7], \"to\": [9,16,9], "
            + "\"faces\": {\"north\": {\"uv\": [0,0,2,16], \"texture\": \"#tex\"}}}]}";
    private static final String MODEL_PANE_SIDE =
            "{\"textures\": {\"tex\": \"fakemod:block/side_tex\"}, "
            + "\"elements\": [{\"from\": [0,0,7], \"to\": [16,16,9], "
            + "\"faces\": {\"up\": {\"uv\": [0,0,16,2], \"texture\": \"#tex\"}}}]}";
    private static final String MODEL_ROCK_ARROW =
            "{\"parent\": \"fakemod:block/rock\", \"textures\": {\"all\": \"fakemod:block/arrow_tex\"}}";
    /** TINT-BAKE fixture: an own-elements block over a KNOWN grey texture —
     *  the visual-tints.tsv multiply must land on the baked sibling sprite,
     *  leaving the raw texture byte-identical for every other consumer. */
    private static final String MODEL_TINTED_BLOOM =
            "{\"textures\": {\"tex\": \"fakemod:block/bloom_tex\"}, "
            + "\"elements\": [{\"from\": [4,0,4], \"to\": [12,16,12], "
            + "\"faces\": {\"north\": {\"uv\": [0,0,8,16], \"texture\": \"#tex\"}}}]}";
    private static final String BS_TINTED_BLOOM =
            "{\"variants\": {\"\": {\"model\": \"fakemod:block/tinted_bloom\"}}}";
    /** The EMISSIVE-BAKE fixture: two elements so the "every element" contract
     *  is observable; the state carries its properties in a DIFFERENT order
     *  than the emissive table row keys it, so the canonical-state fallback
     *  binds. */
    private static final String MODEL_GLOW_BLOOM =
            "{\"textures\": {\"tex\": \"fakemod:block/glow_tex\"}, "
            + "\"elements\": ["
            + "{\"from\": [2,0,2], \"to\": [8,16,8], "
            + "\"faces\": {\"north\": {\"uv\": [0,0,6,16], \"texture\": \"#tex\"}}}, "
            + "{\"from\": [8,0,8], \"to\": [14,16,14], "
            + "\"faces\": {\"north\": {\"uv\": [0,0,6,16], \"texture\": \"#tex\"}}}]}";
    private static final String BS_GLOW_BLOOM =
            "{\"variants\": {\"\": {\"model\": \"fakemod:block/glow_bloom\"}}}";
    private static final String GALLERY_EMISSIVE_TSV =
            "fakemod:glow_bloom[lit=true,power=7]\n"
            + "fakemod:rock\n";
    /** The MEASURED #46 killer: create-1.21.1's creative_motor carries a face
     *  uv rect [14,4,20,10] — past the 16px sprite (a legal 1.21.1 texture
     *  bleed). 26.3's FaceBakery.computeMaterialTransparency samples the rect
     *  in the sprite image and THROWS, aborting the whole host item def bake
     *  (minecraft:paper) — every gallery display then renders the missing
     *  model = the #46 universal missingno. The sanitizer must clamp it. */
    private static final String MODEL_ZMOTOR =
            "{\"textures\": {\"tex\": \"fakemod:block/post_tex\"}, "
            + "\"elements\": [{\"from\": [0,0,0], \"to\": [16,16,16], "
            + "\"faces\": {\"north\": {\"uv\": [14,4,20,10], \"texture\": \"#tex\"}, "
            + "\"up\": {\"uv\": [0,0,16,16], \"texture\": \"#tex\"}}}]}";
    private static final String BS_ZMOTOR =
            "{\"variants\": {\"\": {\"model\": \"fakemod:block/zmotor\"}}}";
    /** The 14-o fixture: the {@code neoforge:composite} loader shape (create
     *  6.0 ships nixie_tube / display_link / stock_link this way) — geometry
     *  hides in "children" sub-models, the naive elements-only walk resolved
     *  the chain element-less and DROPPED the row (37 nixie gallery states
     *  never placed). The flatten must merge BOTH children, namespace their
     *  texture keys per child (both reference #0), and pull the child sprite
     *  PNGs into the pack. */
    private static final String MODEL_COMPOSITE =
            "{\"loader\": \"neoforge:composite\", \"parent\": \"block/block\", "
            + "\"textures\": {\"particle\": \"fakemod:block/comp_tex\"}, "
            + "\"children\": {"
            + "\"feet\": {\"render_type\": \"minecraft:solid\", "
            + "\"textures\": {\"0\": \"fakemod:block/feet_tex\"}, "
            + "\"elements\": [{\"from\": [5,0,9], \"to\": [11,3,15], "
            + "\"faces\": {\"north\": {\"uv\": [0,10,6,13], \"texture\": \"#0\"}}}]}, "
            + "\"tube\": {\"render_type\": \"minecraft:translucent\", "
            + "\"textures\": {\"0\": \"fakemod:block/comp_tex\"}, "
            + "\"elements\": [{\"from\": [5,3,9], \"to\": [11,12,15], "
            + "\"faces\": {\"north\": {\"uv\": [0,1,6,10], \"texture\": \"#0\"}}}]}}}";
    private static final String BS_COMPOSITE =
            "{\"variants\": {\"\": {\"model\": \"fakemod:block/comp\"}}}";
    /** 14-e256 THE STUB-CHILDREN FIXTURE (the measured mekanism factory
     *  shape): composite children are PARENT-ONLY stubs — the real textures
     *  live in the children's parent models, one graph hop deeper. The flat
     *  child walk never carried them: the pack shipped refs to absent
     *  sprites and the item def bake aborted on the mixed atlases (the
     *  mekanism factory class: 38 unique absent sprites, 460 bake failures
     *  per shard). The walk must descend into every child's parent chain. */
    private static final String MODEL_STUB_COMP =
            "{\"loader\": \"neoforge:composite\", \"parent\": \"block/block\", "
            + "\"textures\": {\"particle\": \"fakemod:block/comp_tex\"}, "
            + "\"children\": {"
            + "\"base\": {\"parent\": \"fakemod:block/stub_base\"}, "
            + "\"led\": {\"parent\": \"fakemod:block/stub_led\"}}}";
    private static final String MODEL_STUB_BASE =
            "{\"parent\": \"minecraft:block/block\", "
            + "\"textures\": {\"base_side\": \"fakemod:block/stub_base_tex\"}, "
            + "\"elements\": [{\"from\": [0,0,0], \"to\": [16,8,16], "
            + "\"faces\": {\"north\": {\"uv\": [0,8,16,16], \"texture\": \"#base_side\"}}}]}";
    private static final String MODEL_STUB_LED =
            "{\"parent\": \"minecraft:block/block\", "
            + "\"textures\": {\"front_led_led\": \"fakemod:block/stub_led_tex\"}, "
            + "\"elements\": [{\"from\": [2,8,2], \"to\": [14,10,14], "
            + "\"faces\": {\"north\": {\"uv\": [0,0,12,20], \"texture\": \"#front_led_led\"}}}]}";
    private static final String BS_STUB =
            "{\"variants\": {\"axis=y\": {\"model\": \"fakemod:block/stub_comp\"}, "
            + "\"axis=x\": {\"model\": \"fakemod:block/stub_comp\", \"x\": 90}}}";
    /** 14-e256 THE UNCARRIVABLE-SPRITE FIXTURES: (a) a cross-namespace ref
     *  NO ladder jar carries (the buzzier_bees candle class — the dep mod is
     *  outside the ladder and the truth leg renders the missing sprite
     *  there too); (b) a bare vanilla ref the assets jars lack (the chain
     *  class — 26.3 renamed block/chain.png). The composite must bind the
     *  model's keys at the bit-exact missing sprite instead of dropping
     *  them (an unbound key aborts the whole host def bake). */
    private static final String MODEL_GHOST =
            "{\"parent\": \"minecraft:block/cube_all\", "
            + "\"textures\": {\"all\": \"ghostmod:block/absent_tex\"}}";
    private static final String MODEL_CHAINISH =
            "{\"parent\": \"minecraft:block/cube_all\", "
            + "\"textures\": {\"all\": \"block/renamed_vanilla_tex\"}}";
    /** 14-e257 THE UNBOUND-ELEMENT FIXTURE: the ae2 quartz_fixture shape —
     *  the model's OWN elements reference a key no chain level binds (the
     *  deliberate unbound #missing / the runtime-bound part base class). The
     *  composite must bind the key at the bit-exact missing sprite instead
     *  of leaving the def to abort on the mixed-atlas validation. */
    private static final String MODEL_UNBOUND =
            "{\"textures\": {\"all\": \"fakemod:block/stub_base_tex\"}, "
            + "\"elements\": [{\"from\": [0,0,0], \"to\": [16,16,16], \"faces\": {"
            + "\"north\": {\"uv\": [0,0,16,16], \"texture\": \"#all\"}, "
            + "\"south\": {\"uv\": [0,0,16,16], \"texture\": \"#never_bound\"}}}, "
            + "{\"from\": [0,0,0], \"to\": [8,8,8], \"faces\": {"
            + "\"north\": {\"uv\": [0,0,8,8], \"texture\": \"#all\"}}}]}";
    /** docs/bugs.md #13 THE TINTED FIXTURE: the model's own JSON declares a biome tint —
     *  one face carries tintindex 0 (the vanilla grass_block overlay shape). The display
     *  def must name the custom_model_data tint source (the live biome color rides the
     *  stack's CMD colors); the untinted defs ride without the tints array. */
    private static final String MODEL_TINTED =
            "{\"textures\": {\"all\": \"fakemod:block/stub_base_tex\"}, "
            + "\"elements\": [{\"from\": [0,0,0], \"to\": [16,16,16], \"faces\": {"
            + "\"north\": {\"uv\": [0,0,16,16], \"texture\": \"#all\"}, "
            + "\"up\": {\"uv\": [0,0,16,16], \"texture\": \"#all\", \"tintindex\": 0}}}]}";
    private static final String BS_TINTED =
            "{\"variants\": {\"axis=y\": {\"model\": \"fakemod:block/tinted\"}, "
            + "\"axis=x\": {\"model\": \"fakemod:block/tinted\", \"x\": 90}}}";
    /** 14-e267 THE BROKEN-CHAIN FIXTURE (the measured twenty-third flight's
     *  72-wrapper class): the part's texture VALUE is a #ref the whole chain
     *  never defines — the wrapper carries "p0_up": "#top" with no "top" key
     *  and the client's slot chase dangles, stamping the BLOCKS-atlas missing
     *  sprite into the items-bound cuboid = the mixed tree = the whole
     *  minecraft:paper host def aborts at validateAtlasUsage. The same element
     *  carries the g2454 class: a face referencing a key NOTHING defines
     *  (#nowhere -> the renamed #p0_nowhere). The gallery composite's
     *  slot-closure bind must chase (a) and bind (b) at the placeholder tile. */
    private static final String MODEL_BROKENCHAIN =
            "{\"textures\": {\"up\": \"#top\"}, "
            + "\"elements\": [{\"from\": [0,0,0], \"to\": [16,16,16], \"faces\": {"
            + "\"north\": {\"uv\": [0,0,16,16], \"texture\": \"#up\"}, "
            + "\"south\": {\"uv\": [0,0,16,16], \"texture\": \"#nowhere\"}, "
            + "\"east\": {\"uv\": [0,0,16,16], \"texture\": \"up\"}, "
            + "\"west\": {\"uv\": [0,0,16,16], \"texture\": \"ghost_face\"}}}]}";
    private static final String BS_BROKENCHAIN =
            "{\"variants\": {\"\": {\"model\": \"fakemod:block/zz_broken_chain\"}}}";
    private static final String BS_UNBOUND =
            "{\"variants\": {\"\": {\"model\": \"fakemod:block/unbound\"}, "
            + "\"facing=north\": {\"model\": \"fakemod:block/unbound\", \"y\": 90}}}";
    private static final String BS_GHOST =
            "{\"variants\": {\"\": {\"model\": \"fakemod:block/ghost\"}, "
            + "\"facing=north\": {\"model\": \"fakemod:block/ghost\", \"y\": 90}}}";
    private static final String BS_CHAINISH =
            "{\"variants\": {\"\": {\"model\": \"fakemod:block/chainish\"}, "
            + "\"facing=north\": {\"model\": \"fakemod:block/chainish\", \"y\": 90}}}";
    private static final String BS_ROCK =
            "{\"variants\": {\"\": {\"model\": \"fakemod:block/rock\"}, "
            + "\"facing=north\": {\"model\": \"fakemod:block/rock_arrow\", \"y\": 90}}}";
    private static final String BS_PANE =
            "{\"multipart\": [{\"apply\": {\"model\": \"fakemod:block/pane_post\"}}, "
            + "{\"apply\": {\"model\": \"fakemod:block/pane_side\"}, \"when\": {\"north\": \"true\"}}, "
            // rotated unconditional part: covers the composite bake path
            // (y:90 element coords MUST come out sorted, from<=to per axis —
            // unsorted boxes render INVISIBLE on the stock client, measured
            // on the acacia_window_pane / chain-gearshift ours-leg run)
            + "{\"apply\": {\"model\": \"fakemod:block/pane_side\", \"y\": 90}}]}";
    private static final String GALLERY_TSV =
            "fakemod:pane[north=true]\n"
            + "fakemod:pane[north=false]\n"
            + "fakemod:rock\n"
            + "fakemod:rock[facing=north]\n"
            + "fakemod:zmotor\n"
            + "fakemod:zcomp\n"
            // 14-ak: the CT row — a synthetic create-namespace pillar state
            // (the fixtures below ship its palette sprites + connected
            // sheets); the ctx = the isolated-pillar indices (caps 0, the
            // RECTANGLE isolated tile 0+3*4=12)
            // the STATE rides the fakemod namespace (so the sorted order
            // of the existing index-based assertions holds); the CT remap
            // matches the SPRITE path shape (create:block/palettes/...)
            + "fakemod:stone_pillar[axis=y,east=false,north=false,south=false,"
            + "west=false]#0,0,12,12,12,12\n"
            // tint-bake fixture row: the composite must reference the BAKED
            // sibling sprite while the raw texture stays untouched
            + "fakemod:tinted_bloom\n"
            // 14-e267: the broken-chain row — the slot-closure bind's fixture
            // (zz_ = sorts LAST, the index-based asserts above stay stable)
            + "fakemod:zz_broken_chain\n";

    /**
     * The mod lang export: enchantment names come from enchantment namespaces,
     * death messages from damage_type namespaces, vanilla is never copied, and a
     * key of an unrelated namespace is left out.
     */
    static void modLangSelftest(List<String> failures) throws IOException {
        Path tmp = Files.createTempDirectory("f2v-modlang");
        try {
            Path jar = tmp.resolve("fakemod.jar");
            try (java.util.zip.ZipOutputStream zos = new java.util.zip.ZipOutputStream(Files.newOutputStream(jar))) {
                putZip(zos, "data/create/damage_type/mechanical_saw.json", "{}");
                putZip(zos, "data/combat_roll/enchantment/acrobat.json", "{}");
                putZip(zos, "assets/create/lang/en_us.json",
                        "{\"death.attack.create.mechanical_saw\":\"%1$s was sawn\",\"item.create.x\":\"X\"}");
                putZip(zos, "assets/combat_roll/lang/en_us.json",
                        "{\"enchantment.combat_roll.acrobat\":\"Acrobat\",\"death.attack.other\":\"no\"}");
            }
            TreeMap<String, byte[]> entries = new TreeMap<>();
            List<String> warnings = new ArrayList<>();
            putEnchantmentLang(List.of(jar), entries, warnings);
            String lang = new String(entries.getOrDefault("assets/c-imagine/lang/en_us.json", new byte[0]),
                    StandardCharsets.UTF_8);
            if (!lang.contains("death.attack.create.mechanical_saw")) {
                failures.add("mod lang: damage death message missing");
            }
            if (!lang.contains("enchantment.combat_roll.acrobat")) {
                failures.add("mod lang: enchantment name missing");
            }
            if (lang.contains("item.create.x")) {
                failures.add("mod lang: unrelated key copied");
            }
            if (lang.contains("death.attack.other")) {
                failures.add("mod lang: death key of a namespace without damage types copied");
            }
        } finally {
            try (var walk = Files.walk(tmp)) {
                walk.sorted(java.util.Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
            }
        }
    }

    private static void putZip(java.util.zip.ZipOutputStream zos, String name, String body) throws IOException {
        zos.putNextEntry(new java.util.zip.ZipEntry(name));
        zos.write(body.getBytes(StandardCharsets.UTF_8));
        zos.closeEntry();
    }

    static boolean selftest() throws Exception {
        List<String> failures = new ArrayList<>();
        // Per-cell and grouped block displays share this physical center.
        // No camera-dependent depth fit or raster phase may move the mesh.
        for (float rig : new float[]{0f, 1f}) {
            float[] local = GalleryPack.blockCellTranslation(rig);
            expect(failures, local[0] == 0.5f && local[1] == 0.5f
                            && local[2] - rig == 0.5f,
                    "block geometry is centered in its world cell (rig=" + rig + ")");
        }
        Path tmp = Files.createTempDirectory("f2v-selftest");
        try {
            // -- fixture mod jar ------------------------------------------------
            Path mods = tmp.resolve("mods");
            Files.createDirectories(mods);
            Path jar = mods.resolve("fakemod-1.0.0.jar");
            TreeMap<String, byte[]> jarEntries = new TreeMap<>();
            jarEntries.put("assets/fakemod/models/item/cool_sword.json",
                    MODEL_COOL_SWORD.getBytes(StandardCharsets.UTF_8));
            jarEntries.put("assets/fakemod/models/item/parent_model.json",
                    MODEL_PARENT.getBytes(StandardCharsets.UTF_8));
            jarEntries.put("assets/fakemod/models/item/deep_thing.json",
                    MODEL_DEEP.getBytes(StandardCharsets.UTF_8));
            jarEntries.put("assets/fakemod/models/item/wand_thing.json",
                    MODEL_WAND.getBytes(StandardCharsets.UTF_8));
            jarEntries.put("assets/fakemod/models/item/gem.json",
                    MODEL_GEM.getBytes(StandardCharsets.UTF_8));
            jarEntries.put("assets/fakemod/models/block/rock.json",
                    MODEL_BLOCK.getBytes(StandardCharsets.UTF_8));
            jarEntries.put("assets/fakemod/textures/item/wand_tex.png", testPng());
            jarEntries.put("assets/fakemod/textures/item/gem_tex.png", testPng());
            jarEntries.put("assets/fakemod/textures/palettes/gem_key.png", testPng());
            jarEntries.put("assets/fakemod/textures/palettes/gem_red.png", testPng());
            jarEntries.put("assets/fakemod/textures/block/rock_tex.png", testPng());
            jarEntries.put("assets/fakemod/textures/models/armor/shiny_layer_1.png", testPng());
            jarEntries.put("assets/fakemod/textures/models/armor/shiny_layer_2.png", testPng());
            jarEntries.put("assets/fakemod/textures/item/cool_sword_tex.png", testPng());
            jarEntries.put("assets/fakemod/textures/deep/custom_tex.png", testPng());
            jarEntries.put("assets/fakemod/textures/item/parent_tex.png", testPng());
            jarEntries.put("assets/fakemod/models/block/pane_post.json", MODEL_PANE_POST.getBytes(StandardCharsets.UTF_8));
            jarEntries.put("assets/fakemod/models/block/pane_side.json", MODEL_PANE_SIDE.getBytes(StandardCharsets.UTF_8));
            jarEntries.put("assets/fakemod/models/block/rock_arrow.json", MODEL_ROCK_ARROW.getBytes(StandardCharsets.UTF_8));
            jarEntries.put("assets/fakemod/blockstates/rock.json", BS_ROCK.getBytes(StandardCharsets.UTF_8));
            jarEntries.put("assets/fakemod/blockstates/tinted_bloom.json",
                    BS_TINTED_BLOOM.getBytes(StandardCharsets.UTF_8));
            jarEntries.put("assets/fakemod/models/block/tinted_bloom.json",
                    MODEL_TINTED_BLOOM.getBytes(StandardCharsets.UTF_8));
            jarEntries.put("assets/fakemod/blockstates/glow_bloom.json",
                    BS_GLOW_BLOOM.getBytes(StandardCharsets.UTF_8));
            jarEntries.put("assets/fakemod/models/block/glow_bloom.json",
                    MODEL_GLOW_BLOOM.getBytes(StandardCharsets.UTF_8));
            jarEntries.put("assets/fakemod/textures/block/glow_tex.png", testPng());
            jarEntries.put("assets/fakemod/textures/block/bloom_tex.png", testGreyPng());
            jarEntries.put("assets/fakemod/blockstates/pane.json", BS_PANE.getBytes(StandardCharsets.UTF_8));
            jarEntries.put("assets/fakemod/blockstates/zmotor.json", BS_ZMOTOR.getBytes(StandardCharsets.UTF_8));
            jarEntries.put("assets/fakemod/models/block/zmotor.json", MODEL_ZMOTOR.getBytes(StandardCharsets.UTF_8));
            jarEntries.put("assets/fakemod/blockstates/zcomp.json", BS_COMPOSITE.getBytes(StandardCharsets.UTF_8));
            jarEntries.put("assets/fakemod/models/block/comp.json", MODEL_COMPOSITE.getBytes(StandardCharsets.UTF_8));
            jarEntries.put("assets/fakemod/textures/block/comp_tex.png", testPng());
            jarEntries.put("assets/fakemod/textures/block/feet_tex.png", testPng());
            jarEntries.put("assets/fakemod/textures/block/post_tex.png", testPng());
            jarEntries.put("assets/fakemod/textures/block/side_tex.png", testPng());
            jarEntries.put("assets/fakemod/textures/block/arrow_tex.png", testPng());
            // 14-e256 fixtures: the stub-children composite + the uncarrivable
            // sprites (the def emit route rides the rotation-kind blockstates
            // — emitPerStateDisplays is what aborts on the missing sprites)
            jarEntries.put("assets/fakemod/blockstates/stub_comp.json", BS_STUB.getBytes(StandardCharsets.UTF_8));
            jarEntries.put("assets/fakemod/models/block/stub_comp.json", MODEL_STUB_COMP.getBytes(StandardCharsets.UTF_8));
            jarEntries.put("assets/fakemod/models/block/stub_base.json", MODEL_STUB_BASE.getBytes(StandardCharsets.UTF_8));
            jarEntries.put("assets/fakemod/models/block/stub_led.json", MODEL_STUB_LED.getBytes(StandardCharsets.UTF_8));
            jarEntries.put("assets/fakemod/textures/block/stub_base_tex.png", testPng());
            jarEntries.put("assets/fakemod/textures/block/stub_led_tex.png", testPng());
            jarEntries.put("assets/fakemod/blockstates/ghost.json", BS_GHOST.getBytes(StandardCharsets.UTF_8));
            jarEntries.put("assets/fakemod/models/block/ghost.json", MODEL_GHOST.getBytes(StandardCharsets.UTF_8));
            jarEntries.put("assets/fakemod/blockstates/chainish.json", BS_CHAINISH.getBytes(StandardCharsets.UTF_8));
            jarEntries.put("assets/fakemod/models/block/chainish.json", MODEL_CHAINISH.getBytes(StandardCharsets.UTF_8));
            jarEntries.put("assets/fakemod/blockstates/unbound.json", BS_UNBOUND.getBytes(StandardCharsets.UTF_8));
            jarEntries.put("assets/fakemod/models/block/unbound.json", MODEL_UNBOUND.getBytes(StandardCharsets.UTF_8));
            // docs/bugs.md #13 fixture: the biome-tinted model (the tintindex face)
            jarEntries.put("assets/fakemod/blockstates/tinted.json", BS_TINTED.getBytes(StandardCharsets.UTF_8));
            jarEntries.put("assets/fakemod/models/block/tinted.json", MODEL_TINTED.getBytes(StandardCharsets.UTF_8));
            // 14-e267 fixture: the broken-chain composite (the 72-wrapper class
            // + the g2454 undefined-key class, both shapes in one state)
            jarEntries.put("assets/fakemod/blockstates/zz_broken_chain.json",
                    BS_BROKENCHAIN.getBytes(StandardCharsets.UTF_8));
            jarEntries.put("assets/fakemod/models/block/zz_broken_chain.json",
                    MODEL_BROKENCHAIN.getBytes(StandardCharsets.UTF_8));
            // 14-ak CT fixture: a synthetic create-namespace pillar — the
            // blockstate + the cube_column model + the palette sprites AND
            // the connected sheets (the remap reads them from the jars)
            jarEntries.put("assets/fakemod/blockstates/stone_pillar.json",
                    "{\"variants\": {\"axis=y\": {\"model\": \"fakemod:block/stone_pillar\"}}}"
                            .getBytes(StandardCharsets.UTF_8));
            jarEntries.put("assets/fakemod/models/block/stone_pillar.json",
                    ("{\"parent\": \"minecraft:block/cube_column\", "
                    + "\"textures\": {\"end\": \"create:block/palettes/stone_types/cap/tuff_cut_cap\", "
                    + "\"side\": \"create:block/palettes/stone_types/pillar/tuff_cut_pillar\", "
                    + "\"particle\": \"#side\"}}")
                            .getBytes(StandardCharsets.UTF_8));
            for (String p : new String[]{
                    "assets/create/textures/block/palettes/stone_types/cap/tuff_cut_cap.png",
                    "assets/create/textures/block/palettes/stone_types/cap/tuff_cut_cap_connected.png",
                    "assets/create/textures/block/palettes/stone_types/pillar/tuff_cut_pillar.png",
                    "assets/create/textures/block/palettes/stone_types/pillar/tuff_cut_pillar_connected.png"}) {
                jarEntries.put(p, testPng());
            }
            // 14-e252 THE MOD-ATLAS CARRY fixture: the create cardboard-trim
            // shape — a paletted_permutations source whose base PNG ships in
            // the jar while the permuted overlays are atlas-generated, a trim
            // item model referencing the generated sprite, ONE custom-typed
            // source the stock client cannot parse, and one single source
            // whose PNG must ride the pack
            jarEntries.put("assets/fakemod/atlases/blocks.json", ("{\"sources\":["
                    + "{\"type\":\"paletted_permutations\","
                    + "\"textures\":[\"fakemod:trims/items/card_chestplate_trim\"],"
                    + "\"palette_key\":\"minecraft:trims/color_palettes/trim_palette\","
                    + "\"permutations\":{"
                    + "\"emerald\":\"minecraft:trims/color_palettes/emerald\","
                    + "\"resin\":\"minecraft:trims/color_palettes/resin\","
                    + "\"ruby\":\"minecraft:trims/color_palettes/ruby\"}},"
                    + "{\"type\":\"fakemod:custom_kind\",\"value\":1},"
                    + "{\"type\":\"single\",\"resource\":\"fakemod:entity/hat\"}"
                    + "]}").getBytes(StandardCharsets.UTF_8));
            jarEntries.put("assets/fakemod/textures/trims/items/card_chestplate_trim.png", testPng());
            jarEntries.put("assets/fakemod/textures/entity/hat.png", testPng());
            // 14-e270 the SPLIT fixture: the mod's own items.json rides the
            // ITEMS stack ONLY (its single must never cross-claim blocks.json)
            jarEntries.put("assets/fakemod/atlases/items.json",
                    ("{\"sources\":[{\"type\":\"single\","
                    + "\"resource\":\"fakemod:items/carried_item_tex\"}]}")
                            .getBytes(StandardCharsets.UTF_8));
            jarEntries.put("assets/fakemod/textures/items/carried_item_tex.png", testPng());
            jarEntries.put("assets/fakemod/textures/item/holder_tex.png", testPng());
            jarEntries.put("assets/fakemod/models/item/card_chestplate_emerald_trim.json",
                    ("{\"parent\": \"minecraft:item/generated\", \"textures\": {"
                    + "\"layer0\": \"fakemod:item/holder_tex\", "
                    + "\"layer1\": \"fakemod:trims/items/card_chestplate_trim_emerald\"}}")
                            .getBytes(StandardCharsets.UTF_8));
            jarEntries.put("assets/fakemod/models/item/holder_thing.json",
                    ("{\"parent\": \"minecraft:item/generated\", "
                    + "\"textures\": {\"layer0\": \"fakemod:item/holder_tex\"}}")
                            .getBytes(StandardCharsets.UTF_8));
            writeJar(jar, jarEntries);

            // -- vanilla stub jar (stands in for the 26.3 client jar) -----------
            // The gallery's vanilla-parent resolution reads ASSETS jars: the
            // most common mod model shape (own textures + a vanilla element
            // parent like block/cube_all) synthesizes ONLY when the parent
            // chain reaches the client's vanilla models. The stub mirrors the
            // MEASURED 26.3 vanilla assets — including the BARE parent refs
            // (cube_all -> "block/cube" -> "block/block"): the bare parent
            // inherits the namespace of the model that references it, which
            // is exactly what the per-hop namespace tracking in
            // resolveModelGraph exists for. NOTE: the stub lives OUTSIDE the
            // mods dir so the test exercises the extraAssets seam (the client
            // jar is never a mod jar).
            Path vanillaJar = tmp.resolve("client-stub.jar");
            TreeMap<String, byte[]> vanillaEntries = new TreeMap<>();
            vanillaEntries.put("assets/minecraft/models/block/cube_all.json",
                    ("{\"parent\": \"block/cube\", "
                    + "\"textures\": {\"particle\": \"#all\", \"down\": \"#all\", "
                    + "\"up\": \"#all\", \"north\": \"#all\", \"east\": \"#all\", "
                    + "\"south\": \"#all\", \"west\": \"#all\"}}")
                    .getBytes(StandardCharsets.UTF_8));
            vanillaEntries.put("assets/minecraft/models/block/cube.json",
                    ("{\"parent\": \"block/block\", "
                    + "\"textures\": {\"particle\": \"#down\"}, "
                    + "\"elements\": [{\"from\": [0,0,0], \"to\": [16,16,16], "
                    // 14-al: the faces carry NO explicit uv — the MEASURED
                    // 26.3 client's cube.json shape (#91 pack bytes, g11061:
                    // the granite axis=y composite rode null-uv faces). The
                    // CT remap must derive + write the translated default
                    // itself; the asserted tile uvs below lock exactly that.
                    + "\"faces\": {\"down\": {\"texture\": \"#down\", \"cullface\": \"down\"}, "
                    + "\"up\": {\"texture\": \"#up\", \"cullface\": \"up\"}, "
                    + "\"north\": {\"texture\": \"#north\", \"cullface\": \"north\"}, "
                    + "\"south\": {\"texture\": \"#south\", \"cullface\": \"south\"}, "
                    + "\"west\": {\"texture\": \"#west\", \"cullface\": \"west\"}, "
                    + "\"east\": {\"texture\": \"#east\", \"cullface\": \"east\"}}}]}")
                            .getBytes(StandardCharsets.UTF_8));
            vanillaEntries.put("assets/minecraft/models/block/block.json",
                    "{\"gui_light\": \"side\"}".getBytes(StandardCharsets.UTF_8));
            // 14-ak: the cube_column parent the CT fixture's chain rides
            vanillaEntries.put("assets/minecraft/models/block/cube_column.json",
                    ("{\"parent\": \"block/cube\", "
                    + "\"textures\": {\"particle\": \"#side\", \"down\": \"#end\", "
                    + "\"up\": \"#end\", \"north\": \"#side\", \"south\": \"#side\", "
                    + "\"west\": \"#side\", \"east\": \"#side\"}}")
                            .getBytes(StandardCharsets.UTF_8));
            writeJar(vanillaJar, vanillaEntries);

            // -- manifest ---------------------------------------------------------
            Path out = tmp.resolve("out");
            Files.createDirectories(out);
            Files.writeString(out.resolve("visual-items.tsv"),
                    "fakemod:cool_sword\tminecraft:paper\n"
                    + "fakemod:deep_thing\tminecraft:paper\t2000.0\n"
                    + "fakemod:gem\tminecraft:paper\t3000.0\n"
                    + "fakemod:wand_thing\tbrick\t\tselect:wand\n",  // BARE host: readManifest normalizes to minecraft:brick (measured #49: a bare host skipped the whole group)
                    StandardCharsets.UTF_8);
            Files.writeString(out.resolve("visual-blocks.tsv"),
                    "fakemod:rock\tcreeper\t13\n",
                    StandardCharsets.UTF_8);
            Files.writeString(out.resolve("visual-palettes.tsv"),
                    "fakemod:gem\tfakemod:item/gem_tex\tfakemod:textures/palettes/gem_key.png\t_"
                    + "\tred=fakemod:textures/palettes/gem_red.png\n",
                    StandardCharsets.UTF_8);
            Files.writeString(out.resolve("visual-gallery.tsv"), GALLERY_TSV,
                    StandardCharsets.UTF_8);
            // TINT-BAKE manifest: a KNOWN multiply for the bloom fixture —
            // exercises exact multiply, half-up rounding, 255 clamp, alpha
            // preservation, and the raw-texture-untouched guarantee
            Files.writeString(out.resolve("visual-tints.tsv"),
                    "# calibrated by scripts/f2v/tint-calibrate.py\n"
                    + "fakemod:block/bloom_tex\t0.5\t1.0\t2.0\t"
                    + "fakemod:tinted_bloom@gallery-fake:p1:c0,r0|n=9|class=luma-uniform\n",
                    StandardCharsets.UTF_8);

            // -- build twice, must be byte-identical ------------------------------
            List<EquipmentAsset> equipment = List.of(new EquipmentAsset(
                    "fakemod:shiny",
                    "textures/models/armor/shiny_layer_1.png",
                    "textures/models/armor/shiny_layer_2.png"));
            Files.writeString(out.resolve("visual-equipment.tsv"), "fakemod:shiny\t"
                    + "textures/models/armor/shiny_layer_1.png\ttextures/models/armor/shiny_layer_2.png\n");
            // the carrier plan rides both builds exactly as the verification rebuild does
            List<VisualBlock> blockPlan = carrierPlan(out, mods,
                    readBlockManifest(out.resolve("visual-blocks.tsv")), true).effective();
            Result r1 = build(mods, out, readManifest(out.resolve("visual-items.tsv")),
                    equipment, blockPlan,
                    readPaletteManifest(out.resolve("visual-palettes.tsv")),
                    List.of(vanillaJar));
            Result r2 = build(mods, out, readManifest(out.resolve("visual-items.tsv")),
                    equipment, blockPlan,
                    readPaletteManifest(out.resolve("visual-palettes.tsv")),
                    List.of(vanillaJar));
            if (!r1.sha1().equals(r2.sha1())) {
                failures.add("sha1 not deterministic: " + r1.sha1() + " vs " + r2.sha1());
            }
            Result verified = rebuildForVerification(mods, out, List.of(vanillaJar));
            expect(failures, verified.sha1().equals(r1.sha1()),
                    "verification: items/equipment/blocks/palettes/gallery/tints/assets match pre-boot build");
            if (r1.items().size() != 5) {
                failures.add("expected 5 resolved rows (4 manifest + 1 palette variant), got "
                        + r1.items().size() + ": " + r1.items());
            }
            // the manifest row keeps its slot; every other fixture blockstate gets a distinct carrier
            boolean rockKept = r1.blocks().stream().anyMatch(b -> "fakemod:rock".equals(b.moddedBlockId())
                    && "creeper".equals(b.instrument()) && b.note() == 13);
            long distinctSlots = r1.blocks().stream().map(F2vPack::slotKey).distinct().count();
            if (!rockKept || distinctSlots != r1.blocks().size() || r1.blocks().isEmpty()) {
                failures.add("block rows not resolved: " + r1.blocks());
            }
            // auto cmd must be CMD_BASE for the first sorted row
            if (r1.items().get(0).cmd() != CMD_BASE
                    || r1.items().get(1).cmd() != 2000.0f) {
                failures.add("cmd assignment wrong: " + r1.items());
            }
            // #114 ITEM-CHANNEL CMD COLLISION: the per-ns gallery-items
            // manifests each assign 300000+i; CONCATENATED, every ns's i-th
            // row collides on one cmd and the client renders ONE arbitrary
            // winner (measured: create:analog_lever rendering
            // dynamictrees:item/azalea_seed). assignCmds re-owns the space
            // sequentially over the concatenated rows; pinned rows and the
            // legacy 1000+i auto space never shift.
            List<VisualItem> collided = List.of(
                    new VisualItem("fakemod:alpha", "minecraft:paper", 300000f, null),
                    new VisualItem("fakemod:bravo", "minecraft:paper", 300000f, null),
                    new VisualItem("fakemod:charlie", "minecraft:paper", 300001f, null),
                    new VisualItem("fakemod:pinned", "minecraft:paper", 1100f, null),
                    new VisualItem("fakemod:auto", "minecraft:paper", -1f, null));
            List<VisualItem> owned = assignCmds(collided);
            expect(failures,
                    owned.get(0).cmd() == 300000f && owned.get(1).cmd() == 300001f
                            && owned.get(2).cmd() == 300002f,
                    "gallery-item cmd space re-assigned uniquely over colliding rows: "
                            + owned);
            expect(failures, owned.get(3).cmd() == 1100f,
                    "pinned cmd below the gallery space never shifts");
            expect(failures, owned.get(4).cmd() == CMD_BASE + 4,
                    "implicit row keeps the legacy 1000+i assignment");
            // PALETTE channel (M6): the variant row rides the base host at
            // cmd = base + 1 (zip-content asserts live below, after readZip)
            expect(failures, r1.items().stream()
                    .anyMatch(i -> i.moddedId().equals("fakemod:gem@red")
                            && i.cmd() == 3001.0f
                            && i.hostItem().equals("minecraft:paper")),
                    "palette variant row resolved (gem@red cmd 3001 on paper)");

            // GALLERY channel (M5.5): EVERY row is a self-contained
            // composite — including the vanilla-parent shape (own textures,
            // elements from the client jar's block/cube_all), which the old
            // direct path rendered as NOTHING (measured run 41126658261)
            expect(failures, r1.gallery().size() == 9,
                    "gallery: 9 state rows resolved, got " + r1.gallery().size());
            if (r1.gallery().size() == 9) {
                List<GalleryPack.Resolved> g = r1.gallery();
                // pane[north=false] = composite of the unconditional parts
                // (post + the y90 side) — multipart rows are ALWAYS composites
                // even when no "when" matches (vanilla renders the
                // unconditional parts the same way)
                expect(failures, g.get(0).stateId().equals("fakemod:pane[north=false]")
                                && g.get(0).cmd() == GalleryPack.CMD_BASE
                                && g.get(0).composite()
                                && g.get(0).modelRef().startsWith("c-imagine:gallery/g"),
                        "gallery: pane[north=false] = composite (unconditional parts), cmd base");
                expect(failures, g.get(1).stateId().equals("fakemod:pane[north=true]")
                                && g.get(1).composite(),
                        "gallery: pane[north=true] = multipart composite");
                // rock = OWN textures + VANILLA cube_all elements — the
                // vanilla-parent class the client jar seam exists for
                expect(failures, g.get(2).stateId().equals("fakemod:rock")
                                && g.get(2).composite()
                                && g.get(2).modelRef().equals("c-imagine:gallery/g2"),
                        "gallery: rock = composite synthesized from the vanilla parent");
                expect(failures, g.get(3).stateId().equals("fakemod:rock[facing=north]")
                                && g.get(3).composite()
                                && g.get(3).modelRef().equals("c-imagine:gallery/g3")
                                && g.get(3).yRot() == 0 && g.get(3).xRot() == 0,
                        "gallery: rock[facing=north] = composite, y90 baked into elements");
                // zcomp = the neoforge:composite fixture: the children
                // geometry must flatten into the composite instead of the row
                // dropping (the 14-o nixie kill); located by state, not slot
                GalleryPack.Resolved zrow = g.stream()
                        .filter(r -> r.stateId().equals("fakemod:zcomp"))
                        .findFirst().orElse(null);
                expect(failures, zrow != null && zrow.composite(),
                        "gallery: zcomp = composite flattened from the neoforge:composite children");
                // 14-ak: the CT row — the suffixed stateId rides Resolved,
                // the composite remaps into the connected sheets: the
                // side faces carry the isolated RECTANGLE tile (0,3) —
                // uv [(0+0)/4, (0+48)/4, (16+0)/4, (16+48)/4] = [0,12,4,16]
                // — and the caps the isolated OMNIDIRECTIONAL tile (0,0) —
                // uv [0,0,2,2] (/8); the connected png ships in the pack.
                // 14-al: the fixture chain rides the MEASURED uv-less 26.3
                // cube stub, so these uvs come out through the null-uv
                // default derivation (defaultFaceUv on the post-bake box) —
                // a remap that only repointed the texture would render the
                // whole sheet and emit NO uv array, failing these asserts.
                GalleryPack.Resolved ctRow = g.stream()
                        .filter(r -> r.stateId().endsWith("#0,0,12,12,12,12"))
                        .findFirst().orElse(null);
                expect(failures, ctRow != null && ctRow.composite()
                                && ctRow.modelRef().startsWith("c-imagine:gallery/g"),
                        "gallery: the CT row resolves with its ctx suffix");
                if (ctRow != null) {
                    String ctModel = ctRow.modelRef().substring(
                            ctRow.modelRef().indexOf(':') + 1);
                    TreeMap<String, byte[]> packZip = readZip(
                            out.resolve("pack.zip"));
                    String ctJson = str(packZip,
                            "assets/c-imagine/models/" + ctModel + ".json");
                    expect(failures, ctJson.contains("tuff_cut_pillar_connected")
                                    && ctJson.contains("tuff_cut_cap_connected")
                                    && ctJson.contains("[0.0,12.0,4.0,16.0]")
                                    && ctJson.contains("[0.0,0.0,2.0,2.0]"),
                            "gallery: the CT composite remaps into the connected sheets");
                    expect(failures, packZip.containsKey(
                            "assets/create/textures/block/palettes/stone_types/"
                            + "pillar/tuff_cut_pillar_connected.png"),
                            "gallery: the connected sheet ships in the pack");
                }
            }
            expect(failures, r1.gallery().stream()
                    .mapToDouble(GalleryPack.Resolved::cmd).distinct().count() == 9,
                    "gallery: cmds unique (100000..100008)");

            // -- TINT-BAKE channel asserts -----------------------------------------
            // the bake log lands in the build report's warnings (the pack
            // build log) — one honest line per baked texture
            expect(failures, r1.warnings().stream()
                            .anyMatch(w -> w.startsWith("tint-bake applied: fakemod:block/bloom_tex")),
                    "tint bake recorded in the build log");
            TreeMap<String, byte[]> tintZip = readZip(out.resolve("pack.zip"));
            String bakedKey = "assets/fakemod/textures/block/bloom_tex_cimtint.png";
            expect(failures, tintZip.containsKey(bakedKey),
                    "tint bake: the baked sibling PNG rides the pack");
            if (tintZip.containsKey(bakedKey)) {
                java.awt.image.BufferedImage baked = decodePng(tintZip.get(bakedKey));
                int[][] expected = {
                        {100, 100, 100, 255}, {70, 140, 255, 255},
                        {100, 10, 20, 255}, {5, 20, 60, 0},
                        {128, 255, 255, 255}, {0, 0, 0, 255},
                        {32, 128, 255, 255}, {1, 2, 6, 255}};
                boolean pixelsOk = baked.getWidth() == 4 && baked.getHeight() == 2;
                for (int y = 0; y < 2 && pixelsOk; y++) {
                    for (int x = 0; x < 4 && pixelsOk; x++) {
                        int argb = baked.getRGB(x, y);
                        int[] p = expected[y * 4 + x];
                        int want = (p[3] << 24) | (p[0] << 16) | (p[1] << 8) | p[2];
                        pixelsOk &= argb == want;
                        if (argb != want) {
                            failures.add("tint bake pixel (" + x + "," + y + "): want "
                                    + Integer.toHexString(want) + " got "
                                    + Integer.toHexString(argb));
                        }
                    }
                }
                expect(failures, pixelsOk,
                        "tint bake: baked pixels = raw x (0.5,1.0,2.0) with "
                        + "half-up rounding, 255 clamp, alpha preserved");
            }
            // the RAW texture rides UNCHANGED — the item channel and the
            // note_block block channel keep rendering it exactly as before
            expect(failures, java.util.Arrays.equals(
                            tintZip.get("assets/fakemod/textures/block/bloom_tex.png"),
                            jarEntries.get("assets/fakemod/textures/block/bloom_tex.png")),
                    "tint bake: the raw texture is untouched in the pack");
            String bloomComp = r1.gallery().stream()
                    .filter(r -> r.stateId().equals("fakemod:tinted_bloom"))
                    .findFirst()
                    .map(r -> "assets/c-imagine/models/gallery/"
                            + r.modelRef().substring(r.modelRef().lastIndexOf('/') + 1) + ".json")
                    .orElse("");
            expect(failures, !bloomComp.isEmpty(), "tint bake: composite located");
            if (!bloomComp.isEmpty()) {
                String bloomJson = str(tintZip, bloomComp);
                expect(failures, bloomJson.contains("fakemod:block/bloom_tex_cimtint"),
                        "tint bake: the composite references the BAKED sprite");
            }
            // ABSENT visual-tints.tsv = today's behavior byte-for-byte: no
            // baked siblings anywhere, the composite references the raw sprite
            Path out2 = tmp.resolve("out2");
            Files.createDirectories(out2);
            Files.writeString(out2.resolve("visual-items.tsv"),
                    Files.readString(out.resolve("visual-items.tsv")), StandardCharsets.UTF_8);
            Files.writeString(out2.resolve("visual-palettes.tsv"),
                    Files.readString(out.resolve("visual-palettes.tsv")), StandardCharsets.UTF_8);
            Files.writeString(out2.resolve("visual-gallery.tsv"), GALLERY_TSV,
                    StandardCharsets.UTF_8);
            build(mods, out2, readManifest(out2.resolve("visual-items.tsv")),
                    equipment, List.of(), readPaletteManifest(out2.resolve("visual-palettes.tsv")),
                    List.of(vanillaJar));
            TreeMap<String, byte[]> noTintZip = readZip(out2.resolve("pack.zip"));
            expect(failures, noTintZip.keySet().stream()
                            .noneMatch(k -> k.contains(GalleryPack.TINT_SUFFIX)),
                    "tint bake: absent visual-tints.tsv = no baked sprites (today's pack)");
            // tinted_bloom sorts 6th of 8 (after the stone_pillar CT row) = g5
            String noTintComp = "assets/c-imagine/models/gallery/g5.json";
            expect(failures, str(noTintZip, noTintComp).contains("\"fakemod:block/bloom_tex\""),
                    "tint bake: absent visual-tints.tsv = composite references the raw sprite");

            // -- EMISSIVE-BAKE channel asserts ---------------------------------------
            // Own fixture dir: appending a state to GALLERY_TSV would churn every
            // index-based gallery assert above; the emissive bake needs only a
            // minimal manifest. The table keys the state with its properties in
            // a DIFFERENT order than the manifest row (canonical fallback), plus
            // the malformed-row contracts: an out-of-range level and a
            // non-numeric level are skipped, never fatal.
            Path out3 = tmp.resolve("out3");
            Files.createDirectories(out3);
            Files.writeString(out3.resolve("visual-items.tsv"),
                    Files.readString(out.resolve("visual-items.tsv")), StandardCharsets.UTF_8);
            Files.writeString(out3.resolve("visual-palettes.tsv"),
                    Files.readString(out.resolve("visual-palettes.tsv")), StandardCharsets.UTF_8);
            Files.writeString(out3.resolve("visual-gallery.tsv"), GALLERY_EMISSIVE_TSV,
                    StandardCharsets.UTF_8);
            Files.writeString(out3.resolve("visual-emissive.tsv"),
                    "# visual-emissive.tsv — the LIGHTMAP class (run 42085254497 join REDs)\n"
                    + "fakemod:glow_bloom[power=7,lit=true]\t15\t"
                    + "fakemod:glow_bloom[lit=true,power=7]@gallery-fake:p1:c0,r0|n=9"
                    + "|class=lightmap-fullbright\n"
                    + "fakemod:glow_bloom[power=7,lit=true]\t15\n"
                    + "fakemod:bad\t99\tout-of-range levels are skipped\n"
                    + "fakemod:bad2\tabc\tnon-numeric levels are skipped\n",
                    StandardCharsets.UTF_8);
            Map<String, Integer> emissiveParsed =
                    readEmissiveManifest(out3.resolve("visual-emissive.tsv"));
            expect(failures, emissiveParsed.size() == 2
                            && Integer.valueOf(15).equals(emissiveParsed.get(
                                    "fakemod:glow_bloom[power=7,lit=true]"))
                            && Integer.valueOf(15).equals(emissiveParsed.get(
                                    "fakemod:glow_bloom[lit=true,power=7]")),
                    "emissive manifest: raw + canonical alias survive (malformed/out-of-range skipped)");
            Result r3 = build(mods, out3, readManifest(out3.resolve("visual-items.tsv")),
                    equipment, List.of(), readPaletteManifest(out3.resolve("visual-palettes.tsv")),
                    List.of(vanillaJar));
            Result r4 = build(mods, out3, readManifest(out3.resolve("visual-items.tsv")),
                    equipment, List.of(), readPaletteManifest(out3.resolve("visual-palettes.tsv")),
                    List.of(vanillaJar));
            expect(failures, r3.sha1().equals(r4.sha1()),
                    "emissive bake: deterministic (rebuild byte-identical)");
            expect(failures, r3.warnings().stream().anyMatch(w -> w.startsWith(
                            "emissive-bake applied: fakemod:glow_bloom[lit=true,power=7]"
                            + " light_emission=15 on 2 elements")),
                    "emissive bake recorded in the build log");
            TreeMap<String, byte[]> emissiveZip = readZip(out3.resolve("pack.zip"));
            java.util.function.Function<String, String> compositeOf = stateId ->
                    r3.gallery().stream()
                            .filter(r -> r.stateId().equals(stateId))
                            .findFirst()
                            .map(r -> "assets/c-imagine/models/gallery/"
                                    + r.modelRef().substring(r.modelRef().lastIndexOf('/') + 1)
                                    + ".json")
                            .orElse("");
            String glowComp = compositeOf.apply("fakemod:glow_bloom[lit=true,power=7]");
            String rockComp = compositeOf.apply("fakemod:rock");
            expect(failures, !glowComp.isEmpty() && !rockComp.isEmpty(),
                    "emissive bake: both fixture composites located");
            if (!glowComp.isEmpty()) {
                JsonArray glowEls = JsonParser.parseString(str(emissiveZip, glowComp))
                        .getAsJsonObject().getAsJsonArray("elements");
                boolean allEmissive = glowEls.size() == 2;
                for (JsonElement el : glowEls) {
                    allEmissive &= el.getAsJsonObject().has("light_emission")
                            && el.getAsJsonObject().get("light_emission").getAsInt() == 15;
                }
                expect(failures, allEmissive,
                        "emissive bake: EVERY element of the tabled state carries light_emission 15");
            }
            if (!rockComp.isEmpty()) {
                JsonArray rockEls = JsonParser.parseString(str(emissiveZip, rockComp))
                        .getAsJsonObject().getAsJsonArray("elements");
                boolean noneEmissive = true;
                for (JsonElement el : rockEls) {
                    noneEmissive &= !el.getAsJsonObject().has("light_emission");
                }
                expect(failures, noneEmissive,
                        "emissive bake: a state not in the table emits untouched");
            }
            // ABSENT visual-emissive.tsv = today's behavior byte-for-byte
            Path out5 = tmp.resolve("out5");
            Files.createDirectories(out5);
            Files.writeString(out5.resolve("visual-items.tsv"),
                    Files.readString(out.resolve("visual-items.tsv")), StandardCharsets.UTF_8);
            Files.writeString(out5.resolve("visual-palettes.tsv"),
                    Files.readString(out.resolve("visual-palettes.tsv")), StandardCharsets.UTF_8);
            Files.writeString(out5.resolve("visual-gallery.tsv"), GALLERY_EMISSIVE_TSV,
                    StandardCharsets.UTF_8);
            build(mods, out5, readManifest(out5.resolve("visual-items.tsv")),
                    equipment, List.of(), readPaletteManifest(out5.resolve("visual-palettes.tsv")),
                    List.of(vanillaJar));
            TreeMap<String, byte[]> noEmissiveZip = readZip(out5.resolve("pack.zip"));
            JsonArray noEls = JsonParser.parseString(str(noEmissiveZip,
                    "assets/c-imagine/models/gallery/g0.json"))
                    .getAsJsonObject().getAsJsonArray("elements");
            boolean absentClean = true;
            for (JsonElement el : noEls) {
                absentClean &= !el.getAsJsonObject().has("light_emission");
            }
            expect(failures, absentClean,
                    "emissive bake: absent visual-emissive.tsv = no light_emission anywhere");

            // -- 14-db STATE-KEYED TINT route asserts --------------------------------
            // The visual-tints.tsv rows keyed by the STATE now also serve the
            // MODDED-texture states (the qio/sorter machine class — the texture
            // route refuses their folds: multi-texture models, two lightings on
            // one sprite). The contract: the state's composite re-hosts EVERY
            // texture ref to the state-suffixed sibling (_cimtint_s<hash8>),
            // the raw sprite keeps serving every other consumer, and a
            // per-TEXTURE row wins over a state row for the same sprite
            // (one multiply per pixel, never two — applyStateTint skips the
            // refs the texture route already baked).
            Path out6 = tmp.resolve("out6");
            Files.createDirectories(out6);
            Files.writeString(out6.resolve("visual-items.tsv"),
                    Files.readString(out.resolve("visual-items.tsv")), StandardCharsets.UTF_8);
            Files.writeString(out6.resolve("visual-palettes.tsv"),
                    Files.readString(out.resolve("visual-palettes.tsv")), StandardCharsets.UTF_8);
            Files.writeString(out6.resolve("visual-gallery.tsv"), GALLERY_EMISSIVE_TSV,
                    StandardCharsets.UTF_8);
            // the CANONICAL property order in the row (the walk emits
            // [lit=true,power=7]) — the stateTintFor canonical fallback
            Files.writeString(out6.resolve("visual-tints.tsv"),
                    "# 14-db state-keyed fixture\n"
                    + "fakemod:glow_bloom[power=7,lit=true]\t0.5\t1.0\t2.0\t"
                    + "fakemod:glow_bloom[lit=true,power=7]@gallery-fake:p1:c0,r0"
                    + "|n=64|class=luma-uniform\n",
                    StandardCharsets.UTF_8);
            Result r6 = build(mods, out6, readManifest(out6.resolve("visual-items.tsv")),
                    equipment, List.of(), readPaletteManifest(out6.resolve("visual-palettes.tsv")),
                    List.of(vanillaJar));
            String glow6 = r6.gallery().stream()
                    .filter(r -> r.stateId().equals("fakemod:glow_bloom[lit=true,power=7]"))
                    .findFirst()
                    .map(r -> "assets/c-imagine/models/gallery/"
                            + r.modelRef().substring(r.modelRef().lastIndexOf('/') + 1) + ".json")
                    .orElse("");
            expect(failures, !glow6.isEmpty(), "state tint: glow composite located");
            TreeMap<String, byte[]> stateTintZip = readZip(out6.resolve("pack.zip"));
            expect(failures, !glow6.isEmpty()
                            && java.util.regex.Pattern
                                    .compile("fakemod:block/glow_tex_cimtint_s[0-9a-f]{8}")
                                    .matcher(str(stateTintZip, glow6)).find(),
                    "state tint: the composite references the state-suffixed baked sprite");
            String stateSprite = null;
            if (!glow6.isEmpty()) {
                java.util.regex.Matcher m2 = java.util.regex.Pattern
                        .compile("fakemod:block/glow_tex_cimtint_s[0-9a-f]{8}")
                        .matcher(str(stateTintZip, glow6));
                if (m2.find()) {
                    stateSprite = m2.group();
                }
            }
            expect(failures, stateSprite != null,
                    "state tint: the state-suffixed sprite ref is recoverable");
            if (stateSprite != null) {
                String bakedKey6 = "assets/fakemod/textures/block/"
                        + stateSprite.substring(stateSprite.lastIndexOf('/') + 1) + ".png";
                expect(failures, stateTintZip.containsKey(bakedKey6),
                        "state tint: the baked sibling PNG rides the pack");
                if (stateTintZip.containsKey(bakedKey6)) {
                    java.awt.image.BufferedImage baked6 = decodePng(stateTintZip.get(bakedKey6));
                    java.awt.image.BufferedImage raw6 = decodePng(
                            jarEntries.get("assets/fakemod/textures/block/glow_tex.png"));
                    boolean px6 = baked6.getWidth() == raw6.getWidth()
                            && baked6.getHeight() == raw6.getHeight();
                    for (int y = 0; y < raw6.getHeight() && px6; y++) {
                        for (int x = 0; x < raw6.getWidth() && px6; x++) {
                            int ra = raw6.getRGB(x, y);
                            int ba = baked6.getRGB(x, y);
                            // raw RGB is the fixture's flat 0x4080C0: x (0.5,1.0,2.0)
                            // = (32,128,255-clamped), alpha preserved per pixel
                            int want = (ra & 0xFF000000) | (32 << 16) | (128 << 8) | 255;
                            px6 &= ba == want;
                            if (ba != want) {
                                failures.add("state tint pixel (" + x + "," + y
                                        + "): want " + Integer.toHexString(want)
                                        + " got " + Integer.toHexString(ba));
                            }
                        }
                    }
                    expect(failures, px6,
                            "state tint: baked pixels = raw x (0.5,1.0,2.0), alpha preserved");
                }
                expect(failures, java.util.Arrays.equals(
                                stateTintZip.get("assets/fakemod/textures/block/glow_tex.png"),
                                jarEntries.get("assets/fakemod/textures/block/glow_tex.png")),
                        "state tint: the RAW texture is untouched in the pack");
            }
            String rock6 = r6.gallery().stream()
                    .filter(r -> r.stateId().equals("fakemod:rock"))
                    .findFirst()
                    .map(r -> "assets/c-imagine/models/gallery/"
                            + r.modelRef().substring(r.modelRef().lastIndexOf('/') + 1) + ".json")
                    .orElse("");
            expect(failures, !rock6.isEmpty() && !str(stateTintZip, rock6).contains("_cimtint"),
                    "state tint: a state not in the table keeps its raw sprite");

            // -- 14-e167 PER-CELL MEASURED CALIBRATION asserts -------------------
            // The per-cell rows (visual-tints-cells.tsv) become per-cell
            // wrapper variants: the compound stateId = state@page:c,r, the
            // sibling sprite = _cimtint_s<hash>_p<cellkey> premultiplied by
            // THAT cell's ratio, the plain composite = untouched.
            Path out6c = tmp.resolve("out6c");
            Files.createDirectories(out6c);
            Files.writeString(out6c.resolve("visual-items.tsv"),
                    Files.readString(out.resolve("visual-items.tsv")), StandardCharsets.UTF_8);
            Files.writeString(out6c.resolve("visual-palettes.tsv"),
                    Files.readString(out.resolve("visual-palettes.tsv")), StandardCharsets.UTF_8);
            Files.writeString(out6c.resolve("visual-gallery.tsv"), GALLERY_EMISSIVE_TSV,
                    StandardCharsets.UTF_8);
            Files.writeString(out6c.resolve("visual-tints.tsv"),
                    Files.readString(out6.resolve("visual-tints.tsv")), StandardCharsets.UTF_8);
            // the per-cell rows: the glow state at TWO cells — the cell 1
            // ratio = (0.5,1.0,2.0) x (0.7,0.7,0.7) = (0.35,0.7,1.4), the
            // cell 2 = (0.4,0.9,1.2); both carry the same guard bars the
            // per-state fold runs.
            Files.writeString(out6c.resolve("visual-tints-cells.tsv"),
                    "# 14-e167 fixture\n"
                    + "fakemod:glow_bloom[power=7,lit=true]@gallery-fake-p0:c0,r3\t0.35\t0.7\t1.4\tn=900|class=luma+chroma\n"
                    + "fakemod:glow_bloom[power=7,lit=true]@gallery-fake-p0:c4,r7\t0.4\t0.9\t1.2\tn=800|class=luma+chroma\n",
                    StandardCharsets.UTF_8);
            Result r6c = build(mods, out6c, readManifest(out6c.resolve("visual-items.tsv")),
                    equipment, List.of(), readPaletteManifest(out6c.resolve("visual-palettes.tsv")),
                    List.of(vanillaJar));
            String glowPlain6c = r6c.gallery().stream()
                    .filter(r -> r.stateId().equals("fakemod:glow_bloom[lit=true,power=7]"))
                    .findFirst()
                    .map(r -> "assets/c-imagine/models/gallery/"
                            + r.modelRef().substring(r.modelRef().lastIndexOf('/') + 1) + ".json")
                    .orElse("");
            expect(failures, !glowPlain6c.isEmpty(), "per-cell: the plain composite rides");
            // the compound rows = the CALIBRATOR's own spelling (the
            // fixture deliberately writes a different property order than
            // the manifest — the canonical fallback binds and the rows
            // carry the row's own spelling)
            long perCellRows = r6c.gallery().stream()
                    .filter(r -> r.stateId().contains("glow_bloom")
                            && r.stateId().contains("@gallery-fake-p0:"))
                    .count();
            expect(failures, perCellRows == 2,
                    "per-cell: both compound rows ride the resolved manifest");
            TreeMap<String, byte[]> pcZip = readZip(out6c.resolve("pack.zip"));
            String pcSprite1 = null;
            String pcSprite2 = null;
            if (!glowPlain6c.isEmpty()) {
                String plainJson = str(pcZip, glowPlain6c);
                expect(failures, java.util.regex.Pattern
                                .compile("fakemod:block/glow_tex_cimtint_s[0-9a-f]{8}")
                                .matcher(plainJson).find()
                                && !plainJson.contains("_p"),
                        "per-cell: the plain composite keeps the bare suffix");
                java.util.regex.Matcher m1 = java.util.regex.Pattern
                        .compile("fakemod:block/glow_tex_cimtint_s[0-9a-f]{8}_pgallery-fake-p0_c0_r3")
                        .matcher(str(pcZip, glowPlain6c));
                // the plain wrapper must NOT reference the per-cell siblings
                expect(failures, !m1.find(),
                        "per-cell: the plain wrapper carries no per-cell refs");
            }
            for (GalleryPack.Resolved rr : r6c.gallery()) {
                if (!rr.stateId().endsWith("@gallery-fake-p0:c0,r3")) continue;
                String ref = "assets/c-imagine/models/gallery/"
                        + rr.modelRef().substring(rr.modelRef().lastIndexOf('/') + 1) + ".json";
                java.util.regex.Matcher m = java.util.regex.Pattern
                        .compile("fakemod:block/glow_tex_cimtint_s[0-9a-f]{8}_pgallery-fake-p0_c0_r3")
                        .matcher(str(pcZip, ref));
                if (m.find()) pcSprite1 = m.group();
            }
            for (GalleryPack.Resolved rr : r6c.gallery()) {
                if (!rr.stateId().endsWith("@gallery-fake-p0:c4,r7")) continue;
                String ref = "assets/c-imagine/models/gallery/"
                        + rr.modelRef().substring(rr.modelRef().lastIndexOf('/') + 1) + ".json";
                java.util.regex.Matcher m = java.util.regex.Pattern
                        .compile("fakemod:block/glow_tex_cimtint_s[0-9a-f]{8}_pgallery-fake-p0_c4_r7")
                        .matcher(str(pcZip, ref));
                if (m.find()) pcSprite2 = m.group();
            }
            expect(failures, pcSprite1 != null && pcSprite2 != null,
                    "per-cell: both variants reference their own cell-discriminated siblings");
            if (pcSprite1 != null && pcSprite2 != null) {
                java.awt.image.BufferedImage s1 = decodePng(pcZip.get("assets/fakemod/textures/block/"
                        + pcSprite1.substring(pcSprite1.lastIndexOf('/') + 1) + ".png"));
                java.awt.image.BufferedImage s2 = decodePng(pcZip.get("assets/fakemod/textures/block/"
                        + pcSprite2.substring(pcSprite2.lastIndexOf('/') + 1) + ".png"));
                java.awt.image.BufferedImage raw6c = decodePng(
                        jarEntries.get("assets/fakemod/textures/block/glow_tex.png"));
                boolean px = s1.getWidth() == raw6c.getWidth()
                        && s2.getWidth() == raw6c.getWidth();
                for (int y = 0; y < raw6c.getHeight() && px; y++) {
                    for (int x = 0; x < raw6c.getWidth() && px; x++) {
                        int ra = raw6c.getRGB(x, y);
                        int c1 = s1.getRGB(x, y);
                        int c2 = s2.getRGB(x, y);
                        int w1 = (ra & 0xFF000000)
                                | (Math.min(255, (int) Math.round(64 * 0.35)) << 16)
                                | (Math.min(255, (int) Math.round(128 * 0.7)) << 8)
                                | Math.min(255, (int) Math.round(192 * 1.4));
                        int w2 = (ra & 0xFF000000)
                                | (Math.min(255, (int) Math.round(64 * 0.4)) << 16)
                                | (Math.min(255, (int) Math.round(128 * 0.9)) << 8)
                                | Math.min(255, (int) Math.round(192 * 1.2));
                        px &= c1 == w1 && c2 == w2;
                        if (c1 != w1 || c2 != w2) {
                            failures.add("per-cell pixel (" + x + "," + y
                                    + "): want " + Integer.toHexString(w1) + "/"
                                    + Integer.toHexString(w2)
                                    + " got " + Integer.toHexString(c1) + "/"
                                    + Integer.toHexString(c2));
                        }
                    }
                }
                expect(failures, px,
                        "per-cell: each sibling = the raw x ITS OWN cell's measured ratio");
            }

            // the texture row WINS over a state row for the same sprite: the
            // composite references the plain _cimtint sibling and NO state
            // sibling ships
            Path out7 = tmp.resolve("out7");
            Files.createDirectories(out7);
            Files.writeString(out7.resolve("visual-items.tsv"),
                    Files.readString(out.resolve("visual-items.tsv")), StandardCharsets.UTF_8);
            Files.writeString(out7.resolve("visual-palettes.tsv"),
                    Files.readString(out.resolve("visual-palettes.tsv")), StandardCharsets.UTF_8);
            Files.writeString(out7.resolve("visual-gallery.tsv"), GALLERY_EMISSIVE_TSV,
                    StandardCharsets.UTF_8);
            Files.writeString(out7.resolve("visual-tints.tsv"),
                    "fakemod:block/glow_tex\t0.5\t1.0\t2.0\tthe texture row\n"
                    + "fakemod:glow_bloom[power=7,lit=true]\t0.5\t1.0\t2.0\tthe state row\n",
                    StandardCharsets.UTF_8);
            Result r7 = build(mods, out7, readManifest(out7.resolve("visual-items.tsv")),
                    equipment, List.of(), readPaletteManifest(out7.resolve("visual-palettes.tsv")),
                    List.of(vanillaJar));
            String glow7 = r7.gallery().stream()
                    .filter(r -> r.stateId().equals("fakemod:glow_bloom[lit=true,power=7]"))
                    .findFirst()
                    .map(r -> "assets/c-imagine/models/gallery/"
                            + r.modelRef().substring(r.modelRef().lastIndexOf('/') + 1) + ".json")
                    .orElse("");
            TreeMap<String, byte[]> precZip = readZip(out7.resolve("pack.zip"));
            expect(failures, !glow7.isEmpty()
                            && str(precZip, glow7).contains("\"fakemod:block/glow_tex_cimtint\"")
                            && !str(precZip, glow7).contains("_cimtint_s"),
                    "state tint: a texture row wins — the composite keeps the plain "
                    + "_cimtint sibling, the state route skips the baked refs");
            expect(failures, precZip.keySet().stream().noneMatch(k -> k.contains("_cimtint_s")),
                    "state tint: no state-suffixed sibling when the texture row covers the sprite");

            // -- 14-df CORRIDOR RING route asserts -----------------------------------
            // Ring compensation is independent of captured vertex RGB. The
            // latter is already in tile pixels; only the additional ratio
            // belongs in a node tint. No ratio file means no node multiplier.
            Path outRing = tmp.resolve("out-ring");
            Files.createDirectories(outRing);
            Files.createDirectories(outRing.resolve("quads"));
            Files.writeString(outRing.resolve("visual-gallery.tsv"),
                    "fixture:ringblock#qringfixture\n", StandardCharsets.UTF_8);
            // 4 verts x (x y z u v): a full-face quad on the z=0 plane, uv 0..16
            String quadGeom = "\t0\t0\t0\t0\t0\t16\t0\t0\t16\t0\t16\t16\t0\t16\t16\t0\t16\t0\t0\t16";
            String ringQuadTsv = ""
                    // row 1: shaded flat (the casing class) — gate tints 0.6/0.6/0.7
                    + "fakemod:block/glow_tex\t0\t-1" + quadGeom
                    + "\t0.600\t0.600\t0.700\t0.600\t0.600\t0.700\t0.600\t0.600\t0.700\t0.600\t0.600\t0.700"
                    + "\t1.0\t1.0\t1.0\t1.0\t8\t15\n"
                    // row 2: identity flat (the fullbright frame art) — never tinted
                    + "fakemod:block/glow_tex\t0\t-1" + quadGeom
                    + "\t1.000\t1.000\t1.000\t1.000\t1.000\t1.000\t1.000\t1.000\t1.000\t1.000\t1.000\t1.000"
                    + "\t1.0\t1.0\t1.0\t1.0\t8\t15\n"
                    // row 3: shaded flat under the (15,15) mod-light override — never tinted
                    + "fakemod:block/glow_tex\t0\t-1" + quadGeom
                    + "\t0.800\t0.800\t0.800\t0.800\t0.800\t0.800\t0.800\t0.800\t0.800\t0.800\t0.800\t0.800"
                    + "\t1.0\t1.0\t1.0\t1.0\t15\t15\n"
                    // row 4: shaded NON-flat (the legacy gradient refusal class) —
                    // the gate keeps it raw, the ring dims it by k
                    + "fakemod:block/glow_tex\t0\t-1" + quadGeom
                    + "\t0.600\t0.600\t0.600\t0.600\t0.600\t0.600\t0.800\t0.800\t0.800\t0.800\t0.800\t0.800"
                    + "\t1.0\t1.0\t1.0\t1.0\t8\t15\n";
            Files.writeString(outRing.resolve("quads/ringfixture.tsv"), ringQuadTsv,
                    StandardCharsets.UTF_8);
            Result rRingPlain = build(mods, outRing, List.of(), List.of(), List.of(),
                    List.of(), List.of());
            String ringRef = rRingPlain.gallery().stream()
                    .filter(r -> r.stateId().startsWith("fixture:ringblock"))
                    .findFirst().map(r -> r.modelRef()).orElse("");
            expect(failures, !ringRef.isEmpty(), "ring: the quad composite located; warnings="
                    + rRingPlain.warnings());
            JsonObject plainComposite = ringRef.isEmpty() ? null
                    : GalleryPack.itemNode(ringRef);
            java.util.function.Function<JsonObject, java.util.List<Integer>> tintValues =
                    comp -> {
                        java.util.List<Integer> vals = new ArrayList<>();
                        if (comp != null && comp.has("models")) {
                            for (var child : comp.getAsJsonArray("models")) {
                                JsonObject node = child.getAsJsonObject();
                                if (node.has("tints")) {
                                    for (var t : node.getAsJsonArray("tints")) {
                                        vals.add(t.getAsJsonObject().get("value").getAsInt());
                                    }
                                }
                            }
                        }
                        return vals;
                    };
            expect(failures, tintValues.apply(plainComposite).isEmpty(),
                    "ring: absent compensation leaves captured RGB in pixels only");
            Files.writeString(outRing.resolve("visual-rings.tsv"),
                    "# 14-df ring fixture\n"
                    + "fixture:ringblock\t0.5\t0.5\t0.5\tfixture@gallery-fake-p0:c0,r0"
                    + "|n_dim=90|n_match=120|mad=0.03|match=1.00\n",
                    StandardCharsets.UTF_8);
            Result rRing = build(mods, outRing, List.of(), List.of(), List.of(),
                    List.of(), List.of());
            JsonObject ringComposite = GalleryPack.itemNode(ringRef);
            int ringRawArgb = (255 << 24) | (128 << 16) | (128 << 8) | 128;
            java.util.List<Integer> ringTints = tintValues.apply(ringComposite);
            expect(failures, ringTints.size() == 2
                            && ringTints.stream().allMatch(value -> value == ringRawArgb),
                    "ring: flat and gradient pixels receive only the independent 0.5 ratio, got " + ringTints);

            // -- 14-e307 ITEM TINT-BAKE channel asserts ------------------------------
            // The flat route: fakemod:gem = an item/generated sprite (gem_tex,
            // testPng()) — the per-item row multiplies the hosted PRIVATE copy
            // (assets/c-imagine/textures/block/items/flat_<n>.png) in place.
            // The per-texture row wins over the per-item row (the one-multiply
            // rule); an untinted item's hosted copy rides raw; the absent file
            // = no multiply at all.
            Path outItemTint = tmp.resolve("out-item-tint");
            Files.createDirectories(outItemTint);
            Files.writeString(outItemTint.resolve("visual-items.tsv"),
                    "fakemod:gem\tminecraft:paper\n",
                    StandardCharsets.UTF_8);
            Files.writeString(outItemTint.resolve("visual-tints-items.tsv"),
                    "# 14-e307 fixture: the per-item row and a per-texture row\n"
                    + "fakemod:gem\t0.5\t1.0\t2.0\t"
                    + "fakemod:gem@diag-inv-fake-p2:inventory.4|n=64|class=luma-uniform\n",
                    StandardCharsets.UTF_8);
            Result rItemTint = build(mods, outItemTint,
                    readManifest(outItemTint.resolve("visual-items.tsv")),
                    equipment, List.of(), List.of(), List.of(vanillaJar));
            expect(failures, rItemTint.warnings().stream()
                            .anyMatch(w -> w.startsWith("item tint-bake applied: fakemod:gem")),
                    "item tint bake recorded in the build log");
            TreeMap<String, byte[]> itemTintZip = readZip(outItemTint.resolve("pack.zip"));
            java.util.List<String> hostedCopies = itemTintZip.keySet().stream()
                    .filter(k -> k.startsWith("assets/c-imagine/textures/block/items/flat_")
                            && k.endsWith(".png"))
                    .sorted().collect(java.util.stream.Collectors.toList());
            expect(failures, hostedCopies.size() >= 1,
                    "item tint bake: the flat route hosted a copy, got " + hostedCopies.size());
            if (!hostedCopies.isEmpty()) {
                java.awt.image.BufferedImage bakedItem = decodePng(itemTintZip.get(hostedCopies.get(0)));
                // testPng() = (64,128,192) with per-pixel alpha; (0.5,1.0,2.0)
                // multiplies to (32,128,255) — the 255 clamp and the half-up
                // rounding are the same documented contract the gallery bake
                // asserts
                int want = (bakedItem.getRGB(0, 0) & 0xFF000000) | 0x002080FF;
                expect(failures, bakedItem.getRGB(0, 0) == want,
                        "item tint bake: hosted pixels = raw x (0.5,1.0,2.0) (got "
                                + Integer.toHexString(bakedItem.getRGB(0, 0)) + ", want "
                                + Integer.toHexString(want) + ")");
            }
            // the ABSENT file = today's pack: the same build without
            // visual-tints-items.tsv hosts the raw pixels
            Path outItemPlain = tmp.resolve("out-item-plain");
            Files.createDirectories(outItemPlain);
            Files.writeString(outItemPlain.resolve("visual-items.tsv"),
                    "fakemod:gem\tminecraft:paper\n",
                    StandardCharsets.UTF_8);
            build(mods, outItemPlain, readManifest(outItemPlain.resolve("visual-items.tsv")),
                    equipment, List.of(), List.of(), List.of(vanillaJar));
            TreeMap<String, byte[]> itemPlainZip = readZip(outItemPlain.resolve("pack.zip"));
            java.util.List<String> plainCopies = itemPlainZip.keySet().stream()
                    .filter(k -> k.startsWith("assets/c-imagine/textures/block/items/flat_")
                            && k.endsWith(".png"))
                    .sorted().collect(java.util.stream.Collectors.toList());
            expect(failures, plainCopies.size() == hostedCopies.size(),
                    "item tint bake: absent table = the same hosted copy set");
            if (!plainCopies.isEmpty() && !hostedCopies.isEmpty()) {
                int rawPx = decodePng(itemPlainZip.get(plainCopies.get(0))).getRGB(0, 0);
                expect(failures, (rawPx & 0x00FFFFFF) == 0x004080C0,
                        "item tint bake: absent table = the hosted copy rides raw (got "
                                + Integer.toHexString(rawPx) + ")");
                expect(failures, rawPx != decodePng(itemTintZip.get(hostedCopies.get(0))).getRGB(0, 0),
                        "item tint bake: the tabled copy differs from the raw copy");
            }

            // -- 14-e309 NODE TINT unit asserts ---------------------------------------
            // The range-dispatch textual injection: the plain emitted node gets
            // the constant ARGB tints array before its closing brace; the nodes
            // that already carry tints ride verbatim; the absent map =
            // byte-identical; the clamps hold (2.0 -> 255).
            String plainNode = itemDef("paper",
                    List.of(Map.entry(300001.0f, "c-imagine:items/i0")),
                    null, Map.of(300001.0f, new double[]{0.5, 1.0, 2.0}));
            int wantArgb = (255 << 24) | (128 << 16) | (255 << 8) | 255;
            expect(failures, plainNode.contains("\"tints\": [{\"type\": \"minecraft:constant\", \"value\": "
                            + wantArgb + "}"),
                    "node tint: the plain node carries the constant ARGB (got "
                            + plainNode.substring(plainNode.indexOf("i0") > 0
                                    ? plainNode.indexOf("minecraft:model") : 0,
                                    Math.min(plainNode.length(), plainNode.indexOf("minecraft:model") + 180))
                                    + ")");
            String bareNode = itemDef("paper",
                    List.of(Map.entry(300001.0f, "c-imagine:items/i0")), null, Map.of());
            expect(failures, !bareNode.contains("\"tints\""),
                    "node tint: absent map = byte-identical (no tints key)");
            String preTintedNode = "{\"type\": \"minecraft:model\", \"model\": \"c-imagine:items/x\", \"tints\": []}";
            expect(failures, F2vPack.injectNodeTintTextual(preTintedNode,
                            new double[]{0.5, 1.0, 2.0}) == preTintedNode,
                    "node tint: a node that already carries tints rides verbatim");

            // -- zip contents -------------------------------------------------------
            TreeMap<String, byte[]> entries = readZip(out.resolve("pack.zip"));
            // 26.3 UV SANITIZER (run #46): the zmotor fixture rides the bad
            // creative_motor uv [14,4,20,10]; the emitted model MUST come out
            // clamped in [0,16] — an unclamped rect kills the 26.3 host def
            // bake (computeMaterialTransparency) and turns the whole gallery
            // into the missing model
            String zmotor = str(entries, "assets/fakemod/models/block/zmotor.json");
            expect(failures, zmotor.contains("\"uv\": [14, 4, 16, 10]"),
                    "uv sanitizer clamped the out-of-bounds face rect: " + zmotor);
            expect(failures, !zmotor.contains("20"),
                    "uv sanitizer removed the out-of-bounds coordinate");
            expect(failures, r1.warnings().stream()
                            .anyMatch(w -> w.contains("zmotor") && w.contains("uv clamped")),
                    "uv sanitizer warning recorded for the clamped model");
            // 14-O COMPOSITE FLATTEN: the emitted composite merges the
            // neoforge:composite children — per-child texture keys, per-child
            // face refs, both children's boxes, and the child sprite PNG in
            // the pack (the file located through the resolved row's modelRef)
            String compFile = r1.gallery().stream()
                    .filter(r -> r.stateId().equals("fakemod:zcomp"))
                    .findFirst()
                    .map(r -> "assets/c-imagine/models/gallery/"
                            + r.modelRef().substring(r.modelRef().lastIndexOf('/') + 1) + ".json")
                    .orElse("");
            expect(failures, !compFile.isEmpty(), "composite: emit slot resolvable");
            String zcompjson = compFile.isEmpty() ? "" : str(entries, compFile);
            String zcompflat = zcompjson.replace(" ", "");
            expect(failures, zcompflat.contains("\"p0_feet_0\"") && zcompflat.contains("\"p0_tube_0\""),
                    "composite: child textures merged under the part prefix: " + zcompjson);
            expect(failures, zcompflat.contains("\"texture\":\"#p0_feet_0\"")
                            && zcompflat.contains("\"texture\":\"#p0_tube_0\""),
                    "composite: child face refs renamed per child");
            expect(failures, zcompflat.contains("\"from\":[5,0,9]") && zcompflat.contains("\"from\":[5,3,9]"),
                    "composite: both children's elements present");
            expect(failures, entries.containsKey("assets/fakemod/textures/block/feet_tex.png"),
                    "composite: the child sprite PNG rides the pack");
            // 14-e256 THE STUB-CHILDREN CARRIAGE: the display def of the
            // parent-only-stub composite carries BOTH children's deep
            // textures — the flat walk shipped refs the pack never carried
            // (the measured mekanism factory class) and the bake aborted
            expect(failures, entries.containsKey("assets/fakemod/textures/block/stub_base_tex.png")
                            && entries.containsKey("assets/fakemod/textures/block/stub_led_tex.png"),
                    "stub children: BOTH deep PNGs ride the pack (the walk descended)");
            String stubDef = str(entries, "assets/c-imagine/items/_display/fakemod/block/stub_comp.json");
            String stubModel = displayDefModel(entries, stubDef);
            expect(failures, stubModel.contains("fakemod:block/stub_base_tex")
                            && stubModel.contains("fakemod:block/stub_led_tex"),
                    "stub children: the composite references both deep sprites: " + stubModel);
            // 14-e256 THE PLACEHOLDER BINDING: the uncarrivable refs bind at
            // the bit-exact missing sprite — no unbound keys left behind
            String ghostModel = displayDefModel(entries,
                    str(entries, "assets/c-imagine/items/_display/fakemod/block/ghost.json"));
            expect(failures, !ghostModel.contains("ghostmod:block/absent_tex")
                            && ghostModel.contains(GalleryPack.PLACEHOLDER_SPRITE),
                    "uncarrivable cross-ns ref binds at the missing sprite: " + ghostModel);
            String chainModel = displayDefModel(entries,
                    str(entries, "assets/c-imagine/items/_display/fakemod/block/chainish.json"));
            expect(failures, !chainModel.contains("block/renamed_vanilla_tex")
                            && chainModel.contains(GalleryPack.PLACEHOLDER_SPRITE),
                    "vanilla-absent bare ref binds at the missing sprite: " + chainModel);
            expect(failures, r1.placeholders().stream()
                            .anyMatch(ph -> ph[0].equals("ghostmod:block/absent_tex"))
                            && r1.placeholders().stream()
                            .anyMatch(ph -> ph[0].equals("block/renamed_vanilla_tex")),
                    "placeholder ledger names both uncarrivable sprites");
            expect(failures, r1.warnings().stream().anyMatch(w -> w.contains("sprite uncarrivable"))
                            && r1.warnings().stream().anyMatch(w -> w.contains("texture missing: block/renamed_vanilla_tex")),
                    "the uncarrivable + vanilla-missing warnings are named");
            // 14-e257 THE UNBOUND-ELEMENT LAW: the ae2 fixture shape binds
            String unboundModel = displayDefModel(entries,
                    str(entries, "assets/c-imagine/items/_display/fakemod/block/unbound.json"));
            expect(failures, unboundModel.contains("never_bound")
                            && unboundModel.contains(GalleryPack.PLACEHOLDER_SPRITE)
                            && unboundModel.contains("fakemod:block/stub_base_tex"),
                    "unbound element ref binds at the missing sprite, the bound keys stay: " + unboundModel);
            expect(failures, r1.placeholders().stream()
                            .anyMatch(ph -> ph[0].contains("never_bound")),
                    "placeholder ledger names the unbound element ref");
            // docs/bugs.md #5 THE WORLD-LIT DISPLAY ROUTE: the _display defs'
            // composites ride NO light_emission floor (the plugin's live
            // world brightness lights them — the client's own lightmap must
            // reach the gameplay blocks), while the identity law still holds
            // on the item channel (the GUI/inv composites keep the floor).
            String[] displayDefs = {"stub_comp", "ghost", "chainish", "unbound"};
            for (String def : displayDefs) {
                String modelJson = displayDefModel(entries,
                        str(entries, "assets/c-imagine/items/_display/fakemod/block/" + def + ".json"));
                expect(failures, !modelJson.isEmpty() && !modelJson.contains("light_emission"),
                        "world-lit display: " + def + "'s composite rides no light_emission floor");
            }
            // docs/bugs.md #13: the tinted model's display def names the live tint source;
            // the untinted defs ride without the tints array (the sources ride the DEF's
            // model node, not the composite body)
            String tintedDefBody = str(entries, "assets/c-imagine/items/_display/fakemod/block/tinted.json");
            expect(failures, tintedDefBody.contains("minecraft:custom_model_data") && tintedDefBody.contains("\"index\":0"),
                    "live tint: the tinted model's def names the custom_model_data source: " + tintedDefBody);
            expect(failures, tintedDefBody.contains(String.valueOf(GalleryPack.TINT_DEFAULT_GRASS)),
                    "live tint: the source carries the vanilla-grass default: " + tintedDefBody);
            String stubDefBody = str(entries, "assets/c-imagine/items/_display/fakemod/block/stub_comp.json");
            expect(failures, !stubDefBody.contains("minecraft:custom_model_data"),
                    "live tint: the untinted stub def rides without a tint source");
            // (the identity floor's own law is asserted by the gui-light fixture's direct
            // synthesizeItemComposite runs — this fake pack ships no item-channel composites)
            // 14-e257 THE SANITIZER RUNS LAST: the per-state display composite's
            // out-of-range uv (the stub_led face [0,0,12,20]) comes out clamped
            // (the sanitizer rewrites the rect as "uv": [0, 0, 12, 16])
            expect(failures, stubModel.contains("[0, 0, 12, 16]") || stubModel.contains("[0,0,12,16]"),
                    "per-state display composite uv clamped after the moved sanitizer: " + stubModel);
            expect(failures, !stubModel.contains("12, 20") && !stubModel.contains("12,20"),
                    "no unclamped uv survives in the emitted composite");
            String mcmeta = str(entries, "pack.mcmeta");
            expect(failures, mcmeta.contains("\"min_format\": [" + PACK_FORMAT_MAJOR
                    + ", " + PACK_FORMAT_MINOR + "]"), "pack.mcmeta min_format pair");
            expect(failures, mcmeta.contains("\"max_format\": [" + PACK_FORMAT_MAJOR
                    + ", " + PACK_FORMAT_MINOR + "]"), "pack.mcmeta max_format pair");
            String paper = str(entries, "assets/minecraft/items/paper.json");
            expect(failures, paper.contains("\"minecraft:range_dispatch\""),
                    "paper def uses range_dispatch");
            expect(failures, paper.contains("\"property\": \"minecraft:custom_model_data\""),
                    "paper def dispatches on custom_model_data");
            expect(failures, paper.contains("\"threshold\": " + CMD_BASE),
                    "paper def first threshold = CMD_BASE");
            expect(failures, paper.contains("\"threshold\": 2000.0"),
                    "paper def second threshold = 2000.0");
            expect(failures, paper.contains("c-imagine:items/i"),
                    "paper def references the modded item model (the flat composite — the uniform-tree law)");
            expect(failures, entries.keySet().stream().anyMatch(k -> k.startsWith(
                    "assets/c-imagine/textures/block/items/flat_")),
                    "the sprite-driven item's sprite rides the pack block-path hosted");
            expect(failures, paper.contains("c-imagine:items/fallback_paper"),
                    "paper def fallback = the uniform-tree composite (the block-path hosted tile)");
            expect(failures, entries.containsKey(
                    "assets/c-imagine/textures/block/items/fallback_paper.png"),
                    "the fallback tile rides the pack (the honest paper-look stand-in)");
            // PALETTE channel zip contents: atlas source + palette PNGs + the
            // retinted variant model + both thresholds in the host def
            // 14-e252: the mod-atlas carry re-serializes the file in gson
            // compact form, so the assertions read the SPACE-STRIPPED body
            // (the source SET is the contract, not the emitter's spacing)
            // 14-e270 THE ATLAS SPLIT: the palette channel's generated sprites
            // ride the HOSTED block-path base, so the source + the whole
            // def tree live on the BLOCKS stack; items.json stays item-path
            // only (the vanilla split — the block channel rejects any model
            // whose sprite binds items.png, the item pipeline falls back to
            // blocks.png by the decompiled MaterialBaker law).
            String atlas = str(entries, "assets/minecraft/atlases/items.json");
            String atlasCompact = atlas.replace(" ", "");
            String blocksAtlas = str(entries, "assets/minecraft/atlases/blocks.json");
            String blocksAtlasCompact = blocksAtlas.replace(" ", "");
            expect(failures, blocksAtlas.contains("\"minecraft:paletted_permutations\""),
                    "atlas carries the paletted_permutations source");
            expect(failures, blocksAtlasCompact.contains(
                            "\"textures\":[\"c-imagine:block/palettes/fakemod/item/gem_tex\"]"),
                    "palette source recolors the HOSTED block-path base sprite");
            expect(failures, blocksAtlasCompact.contains("\"palette_key\":\"fakemod:gem_key\""),
                    "atlas source palette_key in the 26.3 converter space (no palettes/ segment)");
            expect(failures, blocksAtlasCompact.contains("\"red\":\"fakemod:gem_red\""),
                    "atlas source permutation entry (26.3 converter space)");
            expect(failures, blocksAtlasCompact.contains("\"separator\":\"_\""),
                    "atlas source separator");
            expect(failures, entries.containsKey(
                    "assets/fakemod/textures/palettes/gem_key.png"), "palette key png copied");
            expect(failures, entries.containsKey(
                    "assets/fakemod/textures/palettes/gem_red.png"), "permutation png copied");
            expect(failures, entries.containsKey(
                    "assets/fakemod/models/item/gem.json"), "base gem model copied");
            expect(failures, entries.containsKey(
                    "assets/c-imagine/textures/block/palettes/fakemod/item/gem_tex.png"),
                    "the palette base PNG re-hosted block-path (the def tree stays block-side)");
            expect(failures, !atlasCompact.contains("paletted_permutations"),
                    "the atlas split: items.json carries NO block-side palette source");
            // 14-e252 THE MOD-ATLAS CARRY zip contents: the carried PP rides
            // the stack its own atlas file names (the fake mod ships
            // atlases/blocks.json), with 26.3 palette refs, the custom type
            // and the off-26.3 material gone, the referenced PNGs ride, the
            // trim item model got its allocated def
            expect(failures, blocksAtlas.contains("\"fakemod:trims/items/card_chestplate_trim\""),
                    "mod atlas carry: the PP base rides the blocks stack (its own atlas file)");
            expect(failures, blocksAtlas.contains("\"minecraft:trim/emerald\"")
                            && blocksAtlas.contains("\"minecraft:trim/resin\""),
                    "mod atlas carry: 1.21.1 palette refs rewritten to the 26.3 trim system");
            expect(failures, !blocksAtlas.contains("trims/color_palettes/"),
                    "mod atlas carry: no 1.21.1 palette ref survives on the 26.3 stack");
            expect(failures, !blocksAtlas.contains("ruby"),
                    "mod atlas carry: the off-26.3 trim material dropped");
            expect(failures, r1.warnings().stream().anyMatch(w ->
                    w.contains("trim material missing on 26.3 dropped: ruby")),
                    "mod atlas carry: the dropped material stays loud in the ledger");
            expect(failures, !blocksAtlas.contains("fakemod:custom_kind"),
                    "mod atlas carry: the custom source type skipped");
            expect(failures, r1.warnings().stream().anyMatch(w ->
                    w.contains("custom source type skipped: fakemod:custom_kind")),
                    "mod atlas carry: the custom type warning recorded");
            expect(failures, entries.containsKey(
                    "assets/fakemod/textures/trims/items/card_chestplate_trim.png"),
                    "mod atlas carry: the PP base PNG rides the pack");
            expect(failures, entries.containsKey(
                    "assets/fakemod/textures/entity/hat.png"),
                    "mod atlas carry: the carried single's PNG rides the pack");
            expect(failures, entries.containsKey(
                    "assets/c-imagine/items/fakemod/card_chestplate_emerald_trim.json"),
                    "mod atlas carry: the trim item model got its allocated def");
            expect(failures, atlas.contains("\"fakemod:items/carried_item_tex\""),
                    "mod atlas carry: the mod's items.json rides the ITEMS stack");
            expect(failures, !blocksAtlas.contains("\"fakemod:items/carried_item_tex\""),
                    "mod atlas carry: the items.json single does NOT cross-claim the blocks stack");
            // 14-e270 THE SPLIT LAW over the emitted atlas files: the items
            // stack carries NO block-side directory, the blocks stack carries
            // NO item-path directory — the cross-claims made MaterialBaker
            // bind block sprites items-first and the block channel rejected
            // 3,137 models (the measured twenty-sixth flight).
            expect(failures, !atlasCompact.contains("\"source\":\"block\"")
                            && !atlasCompact.contains("\"source\":\"fluidcube\"")
                            && !atlasCompact.contains("\"source\":\"part\"")
                            && !atlasCompact.contains("\"source\":\"fluid\"")
                            && !atlasCompact.contains("\"source\":\"liquid\""),
                    "the atlas split: items.json claims NO block-side directory");
            expect(failures, !blocksAtlasCompact.contains("\"source\":\"item\"")
                            && !blocksAtlasCompact.contains("\"source\":\"item/\""),
                    "the atlas split: blocks.json claims NO item-path directory");
            String gemRed = str(entries, "assets/fakemod/models/item/gem_red.json");
            Map<String, String> gemRedTex = extractTextures(gemRed);
            expect(failures, "c-imagine:block/palettes/fakemod/item/gem_tex_red".equals(gemRedTex.get("layer0")),
                    "variant model retinted to the HOSTED block-path permutated sprite");
            expect(failures, gemRed.contains("minecraft:item/generated"),
                    "variant model keeps the base parent");
            expect(failures, paper.contains("\"threshold\": 3001.0"),
                    "paper def third threshold = the variant cmd");
            expect(failures, paper.contains("\"model\": \"fakemod:item/gem_red\""),
                    "paper def references the retinted variant model");
            // GALLERY zip contents: composite file + host-def thresholds
            String comp = str(entries, "assets/c-imagine/models/gallery/g0.json");
            expect(failures, comp.contains("\"parent\":\"minecraft:block/block\""),
                    "gallery composite keeps the block/block display context");
            expect(failures, comp.contains("\"p0_tex\":\"fakemod:block/post_tex\"")
                            && comp.contains("\"p1_tex\":\"fakemod:block/side_tex\""),
                    "gallery composite namespaces part texture keys (p0_/p1_)");
            expect(failures, comp.contains("\"texture\":\"#p0_tex\"")
                            && comp.contains("\"texture\":\"#p1_tex\""),
                    "gallery composite rewires element face refs");
            expect(failures, comp.contains("fakemod:block/pane_post") == false
                            && comp.contains("\"elements\":["),
                    "gallery composite is standalone (no modded parent, elements inline)");
            // the y:90 rotated part bakes SORTED element coords (from<=to per
            // axis); unsorted boxes render invisible on the stock client
            com.google.gson.JsonObject g0 = com.google.gson.JsonParser.parseString(comp)
                    .getAsJsonObject();
            com.google.gson.JsonArray els = g0.getAsJsonArray("elements");
            // pane[north=false]: the unconditional parts only — post + y90 side
            expect(failures, els.size() == 2,
                    "gallery composite g0 = post + y90 side, got " + els.size());
            if (els.size() == 2) {
                com.google.gson.JsonArray f = els.get(1).getAsJsonObject().getAsJsonArray("from");
                com.google.gson.JsonArray t = els.get(1).getAsJsonObject().getAsJsonArray("to");
                boolean sorted = true;
                for (int i = 0; i < 3; i++) {
                    sorted &= f.get(i).getAsDouble() <= t.get(i).getAsDouble();
                }
                expect(failures, sorted,
                        "gallery composite y90 part coords sorted (from<=to), from="
                                + f + " to=" + t);
            }
            // g2 = rock: ONE cube element synthesized from the VANILLA
            // cube_all parent, the mod's own texture riding the namespaced key
            String g2 = str(entries, "assets/c-imagine/models/gallery/g2.json");
            expect(failures, g2.contains("\"p0_all\":\"fakemod:block/rock_tex\""),
                    "gallery vanilla-parent composite carries the mod texture (p0_all)");
            com.google.gson.JsonObject g2o = com.google.gson.JsonParser.parseString(g2)
                    .getAsJsonObject();
            expect(failures, g2o.getAsJsonArray("elements").size() == 1,
                    "gallery vanilla-parent composite = one cube element");
            // g3 = rock[facing=north]: the y90 variant baked into the
            // composite (a full cube is rotation-invariant — uniform UVs make
            // the key permutation unobservable in JSON; the observable is the
            // synthesized file itself + the entity carrying 0/0, asserted
            // above). The NON-invariant bake path is covered by g0's y90 side
            // (sorted-coords assert below).
            String g3 = str(entries, "assets/c-imagine/models/gallery/g3.json");
            expect(failures, g3.contains("\"p0_all\":\"fakemod:block/arrow_tex\""),
                    "gallery y90 bake keeps the VARIANT's texture override (arrow_tex)");
            // 14-e267 THE SLOT-CLOSURE LAW over EVERY emitted gallery wrapper:
            // every textures value = a concrete sprite (no dangling #ref chain
            // survives the bind) and every element face ref has its key bound —
            // one dangling quad stamps the BLOCKS-atlas missing sprite into the
            // items-bound cuboid and aborts the whole minecraft:paper host def
            // (the measured twenty-third flight's 72-wrapper class).
            int wrappers = 0;
            int danglingValues = 0;
            int danglingFaceRefs = 0;
            int danglingFaceMaterials = 0;
            String brokenWrapper = null;
            String placeholder = GalleryPack.PLACEHOLDER_SPRITE;
            for (Map.Entry<String, byte[]> we : entries.entrySet()) {
                if (!we.getKey().startsWith("assets/c-imagine/models/gallery/g")
                        || !we.getKey().endsWith(".json")) {
                    continue;
                }
                com.google.gson.JsonObject w = com.google.gson.JsonParser.parseString(
                        new String(we.getValue(), StandardCharsets.UTF_8)).getAsJsonObject();
                if (!w.has("textures") || !w.has("elements")) {
                    continue;
                }
                wrappers++;
                com.google.gson.JsonObject tex = w.getAsJsonObject("textures");
                java.util.Set<String> bound = new java.util.HashSet<>();
                for (Map.Entry<String, JsonElement> t : tex.entrySet()) {
                    bound.add(t.getKey());
                    if (t.getValue().getAsString().startsWith("#")) {
                        danglingValues++;
                    }
                }
                java.util.Deque<com.google.gson.JsonElement> stack = new java.util.ArrayDeque<>();
                stack.push(w.getAsJsonArray("elements"));
                while (!stack.isEmpty()) {
                    com.google.gson.JsonElement el = stack.pop();
                    if (el.isJsonArray()) {
                        for (com.google.gson.JsonElement c : el.getAsJsonArray()) {
                            stack.push(c);
                        }
                        continue;
                    }
                    if (!el.isJsonObject() || !el.getAsJsonObject().has("faces")) {
                        continue;
                    }
                    for (Map.Entry<String, JsonElement> f : el.getAsJsonObject()
                            .getAsJsonObject("faces").entrySet()) {
                        if (f.getValue().isJsonObject()
                                && f.getValue().getAsJsonObject().has("texture")
                                && f.getValue().getAsJsonObject().get("texture").isJsonPrimitive()) {
                            String t = f.getValue().getAsJsonObject().get("texture").getAsString();
                            if (t.startsWith("#") && !bound.contains(t.substring(1))) {
                                danglingFaceRefs++;
                            }
                        }
                    }
                }
                String raw = new String(we.getValue(), StandardCharsets.UTF_8);
                if (raw.contains("\"p0_up\":\"" + placeholder + "\"")
                        && raw.contains("\"p0_nowhere\":\"" + placeholder + "\"")) {
                    brokenWrapper = we.getKey();
                    // 14-e268: the fixture's FOUR faces — the ref to the broken
                    // chain, the face-ref to the undefined key, the BARE value
                    // naming a map key, and the unhosted concrete material —
                    // ALL of them bake at the placeholder tile.
                    int binds = raw.split(placeholder, -1).length - 1;
                    expect(failures, binds >= 3 && !raw.contains("ghost_face")
                                    && !raw.contains("\"texture\":\"up\""),
                            "gallery broken-chain fixture binds bare-slot + unhosted-material faces "
                                    + "at the placeholder (binds=" + binds + ")");
                }
                // the universal concrete-face half: every emitted wrapper's
                // bare face value = the placeholder, a vanilla-carried sprite,
                // or a PNG the pack entries carry
                java.util.Deque<com.google.gson.JsonElement> fstack = new java.util.ArrayDeque<>();
                fstack.push(w.getAsJsonArray("elements"));
                while (!fstack.isEmpty()) {
                    com.google.gson.JsonElement el = fstack.pop();
                    if (el.isJsonArray()) {
                        for (com.google.gson.JsonElement c : el.getAsJsonArray()) {
                            fstack.push(c);
                        }
                        continue;
                    }
                    if (!el.isJsonObject() || !el.getAsJsonObject().has("faces")) {
                        continue;
                    }
                    for (Map.Entry<String, JsonElement> f : el.getAsJsonObject()
                            .getAsJsonObject("faces").entrySet()) {
                        if (!f.getValue().isJsonObject()
                                || !f.getValue().getAsJsonObject().has("texture")
                                || !f.getValue().getAsJsonObject().get("texture").isJsonPrimitive()) {
                            continue;
                        }
                        String t = f.getValue().getAsJsonObject().get("texture").getAsString();
                        if (t.startsWith("#")) {
                            continue;
                        }
                        String sprite = t.contains(":") ? t : "minecraft:" + t;
                        int colon = sprite.indexOf(':');
                        String png = "assets/" + sprite.substring(0, colon)
                                + "/textures/" + sprite.substring(colon + 1) + ".png";
                        boolean ok = t.equals(placeholder)
                                || sprite.startsWith("minecraft:")
                                || entries.containsKey(png);
                        if (!ok) {
                            danglingFaceMaterials++;
                        }
                    }
                }
            }
            expect(failures, wrappers > 0, "gallery wrapper slot-closure scan found wrappers");
            expect(failures, danglingValues == 0,
                    "every gallery wrapper texture value is a concrete sprite (slot-closure), got "
                            + danglingValues);
            expect(failures, danglingFaceRefs == 0,
                    "every gallery wrapper face ref has its key bound (slot-closure), got "
                            + danglingFaceRefs);
            expect(failures, danglingFaceMaterials == 0,
                    "every gallery wrapper bare face material is hosted (slot-closure), got "
                            + danglingFaceMaterials);
            expect(failures, brokenWrapper != null,
                    "gallery broken-chain fixture binds BOTH dangling shapes at the placeholder (chased "
                            + "p0_up + face-ref p0_nowhere)");
            expect(failures, paper.contains("\"threshold\": " + GalleryPack.CMD_BASE),
                    "paper def carries the gallery cmd base");
            expect(failures, paper.contains("c-imagine:gallery/g0"),
                    "paper def references the gallery composite");
            // the DIRECT gallery rows copy their model files at original paths
            expect(failures, entries.containsKey(
                    "assets/fakemod/models/block/pane_post.json"),
                    "gallery direct row model file copied (pane_post)");
            expect(failures, entries.containsKey(
                    "assets/fakemod/models/block/rock_arrow.json"),
                    "gallery direct row model file copied (rock_arrow)");
            // model graph copied at original paths
            expect(failures, entries.containsKey(
                    "assets/fakemod/models/item/cool_sword.json"), "entry model copied");
            expect(failures, entries.containsKey(
                    "assets/fakemod/models/item/parent_model.json"), "parent model copied");
            // Referenced custom directories need explicit sources on both atlases.
            expect(failures, entries.containsKey(
                    "assets/fakemod/textures/item/cool_sword_tex.png"), "item texture copied");
            expect(failures, entries.containsKey(
                    "assets/fakemod/textures/item/parent_tex.png"), "parent texture copied");
            expect(failures, entries.containsKey(
                    "assets/fakemod/textures/deep/custom_tex.png"), "referenced deep texture retained");
            boolean warned = r1.warnings().stream()
                    .anyMatch(w -> w.contains("outside item|block dirs"));
            expect(failures, !warned, "referenced deep texture is supported");
            // 14-e270 THE SPLIT: the referenced odd-path sprite rides the
            // BLOCKS stack ONLY (the def tree stays block-side; an items.json
            // claim would bind the sprite items-first and mix the def).
            JsonObject single = new JsonObject();
            single.addProperty("type", "minecraft:single");
            single.addProperty("resource", "fakemod:deep/custom_tex");
            String deepAtlasPath = "assets/minecraft/atlases/blocks.json";
            byte[] before = entries.get(deepAtlasPath);
            atlasReferencedTexture("fakemod:deep/custom_tex", entries);
            expect(failures, java.util.Arrays.equals(before, entries.get(deepAtlasPath)),
                    "repeated texture reference keeps atlas stable: blocks");
            int count = 0;
            for (JsonElement source : JsonParser.parseString(str(entries, deepAtlasPath))
                    .getAsJsonObject().getAsJsonArray("sources")) {
                if (source.equals(single)) count++;
            }
            expect(failures, count == 1, "deep texture stitched once: blocks");
            expect(failures, !str(entries, "assets/minecraft/atlases/items.json")
                            .contains("fakemod:deep/custom_tex"),
                    "the atlas split: the odd-path single does NOT cross-claim the items stack");
            // no vanilla-namespace assets leaked into the pack
            boolean vanillaLeak = entries.keySet().stream()
                    .anyMatch(k -> k.startsWith("assets/minecraft/models/"));
            expect(failures, !vanillaLeak, "no vanilla model copies");
            // both rows resolve through the flat composites and reach the host def
            expect(failures, paper.contains("c-imagine:items/i"),
                    "second row model ref present (the flat composite ref)");
            // SELECT dispatch (v2): the brick host def dispatches on
            // custom_model_data STRINGS with the vanilla look as fallback
            String brick = str(entries, "assets/minecraft/items/brick.json");
            expect(failures, brick.contains("\"minecraft:select\""),
                    "brick def uses select");
            expect(failures, brick.contains("\"property\": \"minecraft:custom_model_data\""),
                    "brick def dispatches on custom_model_data");
            expect(failures, brick.contains("\"when\": \"wand\""),
                    "brick def case when=wand");
            expect(failures, brick.contains("\"index\": 0"),
                    "brick def strings index 0");
            expect(failures, brick.contains("c-imagine:items/i"),
                    "brick def references the modded wand model (the flat composite — the uniform-tree law)");
            expect(failures, brick.contains("c-imagine:items/fallback_brick"),
                    "brick def fallback = the uniform-tree composite");
            expect(failures, r1.items().stream()
                    .filter(i -> i.moddedId().equals("fakemod:wand_thing"))
                    .allMatch(i -> !i.isFloatDispatch() && "wand".equals(i.selectValue())),
                    "wand row resolved as select:wand");
            // BLOCK channel (parity matrix "blocks"): the note_block
            // blockstate override maps the stand-in slot to the modded model
            String nb = str(entries, "assets/minecraft/blockstates/note_block.json");
            expect(failures, nb.contains("\"instrument=creeper,note=13\""),
                    "note_block variant key instrument=creeper,note=13");
            expect(failures, nb.contains("\"model\": \"fakemod:block/rock\""),
                    "note_block variant points at the modded block model");
            expect(failures, entries.containsKey(
                    "assets/fakemod/models/block/rock.json"), "block model copied");
            expect(failures, entries.containsKey(
                    "assets/fakemod/textures/block/rock_tex.png"),
                    "block texture copied (block/ is auto-atlased)");
            // determinism with the block channel active
            if (!r1.sha1().equals(r2.sha1())) {
                failures.add("sha1 not deterministic with blocks: "
                        + r1.sha1() + " vs " + r2.sha1());
            }
            // EQUIPMENT surface (M6 pull-forward): legacy armor textures land
            // at the 26.3 canonical locations + the asset json
            String equipJson = str(entries, "assets/fakemod/equipment/shiny.json");
            expect(failures, equipJson.contains("\"humanoid\": ["),
                    "equipment json humanoid layer");
            expect(failures, equipJson.contains("\"texture\": \"fakemod:shiny\""),
                    "equipment json texture ref");
            expect(failures, entries.containsKey(
                    "assets/fakemod/textures/entity/equipment/humanoid/shiny.png"),
                    "layer_1 mapped to humanoid location (path-only formula)");
            expect(failures, entries.containsKey(
                    "assets/fakemod/textures/entity/equipment/humanoid_leggings/shiny.png"),
                    "layer_2 mapped to humanoid_leggings location (path-only formula)");
            // the modded post-effect chain rides every non-empty pack
            String chain = str(entries, "assets/c-imagine/post_effect/cimsepia.json");
            expect(failures, chain.contains("\"minecraft:post/color_convolve\""),
                    "modded chain composes a vanilla fragment program");
            expect(failures, chain.contains("cimsepia") == false,
                    "chain json needs no self-id (registry entry name is the path)");
            expect(failures, chain.contains("\"output\": \"minecraft:main\""),
                    "modded chain ends on minecraft:main (measured invariant)");

            // -- json scanning helpers ------------------------------------------
            expect(failures, extractStringField(MODEL_COOL_SWORD, "parent")
                    .equals("fakemod:item/parent_model"), "parent field extracted");
            Map<String, String> tex = extractTextures(MODEL_COOL_SWORD);
            expect(failures, tex.get("layer0").equals("fakemod:item/cool_sword_tex"),
                    "textures map extracted");
        } finally {
            deleteRecursively(tmp);
        }
        // neoforge:obj — a quad becomes one element, a triangle pair rejoins
        // into one, a lone triangle waits for its cutout sprite
        var quad = ObjMesh.parse("v 0 0 0\nv 1 0 0\nv 1 1 0\nv 0 1 0\nvt 0 0\nvt 1 0\nvt 1 1\nvt 0 1\n"
                + "usemtl m\nf 1/1 2/2 3/3 4/4\n", Map.of("m", "#t"), false);
        var quadEls = ObjMesh.toElements(quad, ObjMesh.fitScale(quad));
        expect(failures, quadEls.size() == 1 && quadEls.get(0).getAsJsonObject().has("faces"),
                "obj: a unit quad bakes to one element");
        var pair = ObjMesh.parse("v 0 0 0\nv 1 0 0\nv 1 1 0\nv 0 1 0\nvt 0 0\nvt 1 0\nvt 1 1\nvt 0 1\n"
                + "usemtl m\nf 1/1 2/2 3/3\nf 1/1 3/3 4/4\n", Map.of("m", "#t"), false);
        expect(failures, ObjMesh.toElements(pair, 1).size() == 1, "obj: a triangle pair rejoins");
        var tri = ObjMesh.parse("v 0 0 0\nv 1 0 0\nv 0 1 0\nvt 0 0\nvt 1 0\nvt 0 1\n"
                + "usemtl m\nf 1/1 2/2 3/3\n", Map.of("m", "#t"), false);
        expect(failures, ObjMesh.toElements(tri, 1).get(0).getAsJsonObject().has(ObjMesh.POLY),
                "obj: a lone triangle is a cutout polygon");
        var big = ObjMesh.parse("v -3 0 0\nv 4 0 0\nv 4 1 0\nv -3 1 0\nvt 0 0\nvt 1 0\nvt 1 1\nvt 0 1\n"
                + "usemtl m\nf 1/1 2/2 3/3 4/4\n", Map.of("m", "#t"), false);
        expect(failures, ObjMesh.fitScale(big) == 4, "obj: an oversized mesh shrinks to the element limits");
        double[] angles = ObjMesh.eulerOf(ObjMesh.columnsOf(30, 40, 50));
        expect(failures, Math.abs(angles[0] - 30) < 1e-6 && Math.abs(angles[1] - 40) < 1e-6
                && Math.abs(angles[2] - 50) < 1e-6, "obj: euler decomposition round-trips");
        // a sprite no jar can supply must never leave the blocks atlas: the
        // generated trims/items/* sprites live in the items atlas, and ONE
        // mixed quad aborts the bake of the whole paper definition
        TreeMap<String, byte[]> hostEntries = new TreeMap<>();
        List<String> hostWarnings = new ArrayList<>();
        String trim = "minecraft:trims/items/leggings_trim_quartz";
        String hosted = GalleryPack.hostSprite(List.of(), trim, hostEntries, hostWarnings);
        expect(failures, hosted.equals(GalleryPack.PLACEHOLDER_SPRITE),
                "gallery: an unhostable item-atlas sprite takes the placeholder");
        expect(failures, hostEntries.containsKey(
                "assets/c-imagine/textures/block/items/unhosted.png"),
                "gallery: the placeholder sprite ships in the pack");
        // 14-dr: the placeholder phase = the decompiled vanilla missing
        // sprite (TL black, TR/BL pink, BR black) — the old stand-in had it
        // inverted and every missing-sprite quad rendered the opposite color
        // (the ae2:facade + fe_p2p_tunnel measured crops).
        var ph = decodePng(hostEntries.get("assets/c-imagine/textures/block/items/unhosted.png"));
        expect(failures, ph.getWidth() == 16 && ph.getHeight() == 16
                        && (ph.getRGB(0, 0) & 0xFFFFFF) == 0x000000
                        && (ph.getRGB(15, 0) & 0xFFFFFF) == 0xF800F8
                        && (ph.getRGB(0, 15) & 0xFFFFFF) == 0xF800F8
                        && (ph.getRGB(15, 15) & 0xFFFFFF) == 0x000000,
                "gallery: the placeholder matches the vanilla missing-sprite phase");
        expect(failures, hostWarnings.size() == 1 && hostWarnings.get(0).contains(trim),
                "gallery: the unhostable sprite stays loud in the build report");
        expect(failures, GalleryPack.hostSprite(List.of(), "mod:block/gone", hostEntries,
                hostWarnings).equals("mod:block/gone"),
                "gallery: a missing block-path sprite keeps its blocks-atlas ref");
        // 14-dr: an animated source ships as its FIRST ANIMATION FRAME,
        // cropped to the frame box, with NO mcmeta at all — the truth side
        // pins every animated sprite to its first frame (14-dl) while the
        // ours client's sprite clocks free-run through the walk's unfreeze
        // windows (run 42839844310 measured the singularity/mysterious-cube/
        // anomaly REDs on shipped strips). Dropping the mcmeta alone would
        // squash the strip into one smeared sprite (the measured 18-strip
        // bug), so the crop is mandatory: glow (a 16x16 with a mcmeta) stays
        // 16x16; the 16x32 dead strip (frames []) and the 16x48 live strip
        // (frames [0,2]) both crop to their first frame block at 16x16.
        byte[] square16 = f2vSelftestPng(16, 16);
        byte[] strip32 = f2vSelftestPng(16, 32);
        byte[] strip48 = f2vSelftestPng(16, 48);
        Path animJar = Files.createTempFile("f2v-selftest-anim", ".jar");
        try (ZipOutputStream zo = new ZipOutputStream(Files.newOutputStream(animJar))) {
            zo.putNextEntry(new ZipEntry("assets/mod/textures/item/glow.png"));
            zo.write(square16);
            zo.closeEntry();
            zo.putNextEntry(new ZipEntry("assets/mod/textures/item/glow.png.mcmeta"));
            zo.write("{\"animation\":{\"frametime\":2}}".getBytes(StandardCharsets.UTF_8));
            zo.closeEntry();
            zo.putNextEntry(new ZipEntry("assets/mod/textures/item/dead_strip.png"));
            zo.write(strip32);
            zo.closeEntry();
            zo.putNextEntry(new ZipEntry("assets/mod/textures/item/dead_strip.png.mcmeta"));
            zo.write("{\"animation\":{\"frametime\":6,\"frames\":[]}}".getBytes(StandardCharsets.UTF_8));
            zo.closeEntry();
            zo.putNextEntry(new ZipEntry("assets/mod/textures/item/live_strip.png"));
            zo.write(strip48);
            zo.closeEntry();
            zo.putNextEntry(new ZipEntry("assets/mod/textures/item/live_strip.png.mcmeta"));
            zo.write("{\"animation\":{\"frametime\":2,\"frames\":[0,2]}}".getBytes(StandardCharsets.UTF_8));
            zo.closeEntry();
        }
        GalleryPack.resetJarCache();
        String animated = GalleryPack.hostSprite(List.of(animJar), "mod:item/glow", hostEntries, hostWarnings);
        expect(failures, animated.equals("c-imagine:block/items/mod_item_glow")
                && !hostEntries.containsKey("assets/c-imagine/textures/block/items/mod_item_glow.png.mcmeta"),
                "gallery: a re-hosted static frame ships without mcmeta");
        GalleryPack.hostSprite(List.of(animJar), "mod:item/dead_strip", hostEntries, hostWarnings);
        var deadImage = decodePng(hostEntries.get(
                "assets/c-imagine/textures/block/items/mod_item_dead_strip.png"));
        expect(failures, deadImage.getWidth() == 16 && deadImage.getHeight() == 16,
                "gallery: an invalid-frames strip crops to its 16x16 first frame");
        GalleryPack.hostSprite(List.of(animJar), "mod:item/live_strip", hostEntries, hostWarnings);
        var liveImage = decodePng(hostEntries.get(
                "assets/c-imagine/textures/block/items/mod_item_live_strip.png"));
        expect(failures, liveImage.getWidth() == 16 && liveImage.getHeight() == 16
                && !hostEntries.containsKey(
                        "assets/c-imagine/textures/block/items/mod_item_live_strip.png.mcmeta"),
                "gallery: a live strip crops to its first listed frame (0) and drops the mcmeta");
        GalleryPack.resetJarCache();
        Files.delete(animJar);
        JsonObject onLimit = new JsonObject();
        onLimit.add("from", JsonParser.parseString("[-16, 0, 32]"));
        onLimit.add("to", JsonParser.parseString("[-16, 4, 32]"));
        JsonObject inflated = GalleryPack.inflateDegenerate(onLimit);
        expect(failures, inflated.getAsJsonArray("from").get(0).getAsDouble() == -16
                && inflated.getAsJsonArray("to").get(0).getAsDouble() > -16
                && inflated.getAsJsonArray("to").get(2).getAsDouble() == 32
                && inflated.getAsJsonArray("from").get(2).getAsDouble() < 32,
                "gallery: a degenerate plane on the limit inflates inward only");
        unlitBlockSelftest(failures);
        doorCompositionSelftest(failures);
        carrierSelftest(failures);
        itemAllocationSelftest(failures);
        itemBarManifestSelftest(failures);
        itemWrapperGuiLightSelftest(failures);
        rawCaptureTextureSelftest(failures);
        capturedAlphaSelftest(failures);
        capturedEmptyMeshSelftest(failures);
        zeroAreaHygieneSelftest(failures);
        deplaneBoxifySelftest(failures);
        bothSideZeroPlanesSelftest(failures);
        itemBothSidePlanesSelftest(failures);
        lightRatioBakeSelftest(failures);
        lightGradientSelftest(failures);
        cavityShadeSelftest(failures);
        regionalShadeSelftest(failures);
        texelRectSelftest(failures);
        // Camera-independent sizing derives from the native UV chart and
        // actual sprite dimensions; no render resolution or camera input.
        double[][] square = {{0,0},{16,0},{16,16},{0,16}};
        double[][] uv = {{0,0},{16,0},{16,16},{0,16}};
        expect(failures, java.util.Arrays.equals(
                ObjMesh.modelSpaceTileSize(square,uv,16,16,false),new int[]{16,16}),
                "model-space atlas: native source texel lattice");
        expect(failures, java.util.Arrays.equals(
                ObjMesh.modelSpaceTileSize(square,uv,32,64,false),new int[]{32,64}),
                "model-space atlas: actual non-square source density");
        expect(failures, java.util.Arrays.equals(
                ObjMesh.modelSpaceTileSize(square,uv,16,16,true),new int[]{32,32}),
                "model-space atlas: integer oversampling of varying shade");
        double[][] rotated = {{0,0},{0,16},{16,16},{16,0}};
        expect(failures, java.util.Arrays.equals(
                ObjMesh.modelSpaceTileSize(square,rotated,32,16,false),new int[]{16,32}),
                "model-space atlas: UV rotation swaps native axis density");

        // Native-light grouping preserves the source row partition and
        // refuses cases where one display light per polygon cannot be exact.
        String[] flatLight = new String[41];
        java.util.Arrays.fill(flatLight, "0");
        flatLight[2] = "-1";
        flatLight[40] = "14";
        String aLight = String.join("\t", flatLight);
        flatLight[40] = "15";
        String bLight = String.join("\t", flatLight);
        var lightGroups = NativeLightParts.partition(List.of(aLight, bLight, aLight));
        expect(failures, lightGroups.size() == 2 && lightGroups.get(14).cardinality() == 2
                && lightGroups.get(14).get(0) && lightGroups.get(14).get(2)
                && lightGroups.get(15).cardinality() == 1 && lightGroups.get(15).get(1),
                "native light group rows are an exact disjoint partition");
        expect(failures, NativeLightParts.partition(List.of(aLight,
                bLight + "\t0\t14\t0\t15\t0\t15")).isEmpty(),
                "native light groups refuse within-polygon light gradients");
        expect(failures, NativeLightParts.partition(List.of(aLight, "missing")).isEmpty(),
                "native light group requires every source row's light");
        expect(failures, NativeLightParts.part("test:block#qabc#lightpart:0:15")
                && NativeLightParts.parent("test:block#qabc#lightpart:0:15").equals("test:block#qabc"),
                "native light companion cannot resolve as a whole mesh");

        expect(failures, NativeKineticProbe.deltaDegrees(20, 16) == 96.0
                && NativeKineticProbe.deltaDegrees(20, -16) == -96.0
                && NativeKineticProbe.deltaDegrees(125, 16) == 240.0
                && NativeKineticProbe.deltaDegrees(900, 0) == 0.0,
                "native kinetic source law: positive, negative, wrap and rest");
        expect(failures, NativeKineticLayerProbe.parseSpeed("be\t{Network:{Speed:99.0f},Source:[I;31,-57,9],Speed:16.0f}\n")==16f
                && NativeKineticLayerProbe.parseSpeed("be\t{Speed:0.0f}\n")==0f
                && NativeKineticLayerProbe.parseSpeed("be\t{\"Speed\":-32.0f,Name:\"a,b\"}\n")==-32f,
                "native layer: top-level observed shaft Speed only");
        for(String bad:List.of("", "error\tmissing", "be\t{Network:{Speed:16.0f}}",
                "be\t{Speed:16.0f,Speed:0.0f}", "be\t{Speed:NaNf}", "be\t{Speed:999f}")) {
            boolean rejected=false;
            try { NativeKineticLayerProbe.parseSpeed(bad); } catch(IllegalArgumentException ex) { rejected=true; }
            expect(failures,rejected,"native layer: reject missing/invalid/ambiguous native Speed");
        }
        pixelRouteSelftest(failures);
        compoundCanonicalSelftest(failures);
        capturedSpriteSelftest(failures);
        rebaseSelftest(failures);
        compositeBoundsSelftest(failures);
        captureFirstPickSelftest(failures);
        capturedLightSelftest(failures);
        fluidAnimatedReceiptSelftest(failures);
        particleBillboardSelftest(failures);
        placeholderLedgerSelftest(failures);
        freshOutputSelftest(failures);
        exactFaceTileSelftest(failures);
        blockVariantsSelftest(failures);
        perStateSelftest(failures);
        modLangSelftest(failures);
        multipartSelftest(failures);
        if (failures.isEmpty()) {
            System.out.println("f2v pack selftest: ALL OK");
            return true;
        }
        System.out.println("f2v pack selftest: FAILED (" + failures.size() + ")");
        for (String f : failures) {
            System.out.println("  fail: " + f);
        }
        return false;
    }

    /** Per-state visuals (S1): blockstate looks, classification and the look TSV. Pure JSON, no jars. */
    private static void blockVariantsSelftest(List<String> failures) {
        // rotation: one model, axis=x/y/z with x/y rotations (keys come back sorted)
        BlockstateVisuals rot = parseBlockstateVisuals("{\"variants\":{"
                + "\"axis=y\":{\"model\":\"fakemod:block/pillar\"},"
                + "\"axis=x\":{\"model\":\"fakemod:block/pillar\",\"x\":90,\"y\":90},"
                + "\"axis=z\":{\"model\":\"fakemod:block/pillar\",\"x\":90}}}");
        expect(failures, rot.kind().equals(KIND_ROTATION), "variants rotation: kind " + rot.kind());
        expect(failures, rot.lookCount() == 3, "variants rotation: 3 looks, got " + rot.lookCount());
        expect(failures, rot.looks().size() == 3
                && rot.looks().get(0).variantKey().equals("axis=x") && rot.looks().get(0).x() == 90
                && rot.looks().get(0).y() == 90 && !rot.looks().get(0).uvlock()
                && rot.looks().get(1).variantKey().equals("axis=y") && rot.looks().get(1).x() == 0
                && rot.looks().get(1).y() == 0
                && rot.looks().get(2).variantKey().equals("axis=z") && rot.looks().get(2).x() == 90
                && rot.looks().get(2).y() == 0
                && rot.looks().get(2).model().equals("fakemod:block/pillar"),
                "variants rotation: rows in key order with x/y");

        // multi: several models; a weighted array alternative; props sorted in the key
        BlockstateVisuals multi = parseBlockstateVisuals("{\"variants\":{"
                + "\"facing=north\":[{\"model\":\"fakemod:block/a\"},{\"model\":\"fakemod:block/b\",\"weight\":2}],"
                + "\"half=top,facing=east\":{\"model\":\"fakemod:block/c\",\"y\":90,\"uvlock\":true}}}");
        expect(failures, multi.kind().equals(KIND_MULTI), "variants multi: kind " + multi.kind());
        expect(failures, multi.lookCount() == 3, "variants multi: 3 looks, got " + multi.lookCount());
        expect(failures, multi.looks().size() == 3
                && multi.looks().get(0).variantKey().equals("facing=east,half=top")
                && multi.looks().get(0).model().equals("fakemod:block/c") && multi.looks().get(0).y() == 90
                && multi.looks().get(0).uvlock()
                && multi.looks().get(1).variantKey().equals("facing=north")
                && multi.looks().get(1).model().equals("fakemod:block/a")
                && multi.looks().get(2).model().equals("fakemod:block/b")
                && multi.looks().get(2).weight() == 2,
                "variants multi: normalized keys, array alternatives, weight");

        // multipart with OR / AND conditions, an array apply, and a multi-key when
        BlockstateVisuals mp = parseBlockstateVisuals("{\"multipart\":["
                + "{\"apply\":{\"model\":\"fakemod:block/post\"}},"
                + "{\"when\":{\"OR\":[{\"north\":\"true\"},{\"south\":\"true\"}]},"
                + "\"apply\":{\"model\":\"fakemod:block/side\",\"uvlock\":true}},"
                + "{\"when\":{\"AND\":[{\"east\":\"true\"},{\"west\":\"false\"}]},"
                + "\"apply\":[{\"model\":\"fakemod:block/arm\",\"y\":90},{\"model\":\"fakemod:block/arm\",\"y\":270}]},"
                + "{\"when\":{\"up\":\"false\",\"down\":\"true\"},\"apply\":{\"model\":\"fakemod:block/x\"}}]}");
        expect(failures, mp.kind().equals(KIND_MULTIPART), "multipart: kind " + mp.kind());
        expect(failures, mp.lookCount() == 5, "multipart: 5 distinct looks, got " + mp.lookCount());
        expect(failures, mp.looks().size() == 5
                && mp.looks().get(0).variantKey().isEmpty()
                && mp.looks().get(1).variantKey().equals("{\"OR\":[{\"north\":\"true\"},{\"south\":\"true\"}]}")
                && mp.looks().get(1).uvlock()
                && mp.looks().get(2).variantKey().equals("{\"AND\":[{\"east\":\"true\"},{\"west\":\"false\"}]}")
                && mp.looks().get(2).y() == 90 && mp.looks().get(3).y() == 270
                && mp.looks().get(3).variantKey().equals(mp.looks().get(2).variantKey())
                && mp.looks().get(4).variantKey().equals("{\"down\":\"true\",\"up\":\"false\"}"),
                "multipart: when canonical JSON (OR/AND, sorted keys), array apply rows");

        // single: one model, one x/y, several keys
        BlockstateVisuals single = parseBlockstateVisuals("{\"variants\":{"
                + "\"facing=north\":{\"model\":\"fakemod:block/r\"},"
                + "\"facing=south\":{\"model\":\"fakemod:block/r\"}}}");
        expect(failures, single.kind().equals(KIND_SINGLE) && single.lookCount() == 1
                && single.looks().size() == 2, "variants single: one look over two keys");

        // none: no variants or multipart, or unparseable
        expect(failures, parseBlockstateVisuals("{\"foo\":1}").kind().equals(KIND_NONE)
                && parseBlockstateVisuals("not json").kind().equals(KIND_NONE)
                && parseBlockstateVisuals("not json").looks().isEmpty(), "none: no looks");

        // the TSV: header, row shape, multipart when-key, and order-independence of the input map
        Map<String, BlockstateVisuals> byBlock = new TreeMap<>(Map.of(
                "fakemod:pillar", rot, "fakemod:rock", single, "fakemod:mp", mp));
        String text = blockVariantsText(byBlock);
        expect(failures, text.startsWith(BLOCK_VARIANTS_HEADER), "variant tsv: header");
        expect(failures, text.contains("fakemod:pillar\trotation\taxis=x\tfakemod:block/pillar\t90\t90\tfalse\n"),
                "variant tsv: rotation row");
        expect(failures, text.contains("fakemod:rock\tsingle\tfacing=north\tfakemod:block/r\t0\t0\tfalse\n"),
                "variant tsv: single row");
        expect(failures, text.contains("fakemod:mp\tmultipart\t{\"OR\":[{\"north\":\"true\"},{\"south\":\"true\"}]}"
                + "\tfakemod:block/side\t0\t0\ttrue\n"), "variant tsv: multipart OR row");
        Map<String, BlockstateVisuals> reversed = new TreeMap<>();
        reversed.put("fakemod:mp", mp);
        reversed.put("fakemod:rock", single);
        reversed.put("fakemod:pillar", rot);
        expect(failures, blockVariantsText(reversed).equals(text), "variant tsv: deterministic");
    }

    /** Per-state visuals (S2): the uvlock bake and element rotation under x/y, and the look table rows. */
    /** S5: multipart parts (indices, weighted parts), the part TSV, and the display-only planner rule. */
    private static void multipartSelftest(List<String> failures) {
        BlockstateVisuals mp = parseBlockstateVisuals("{\"multipart\":["
                + "{\"apply\":{\"model\":\"fakemod:block/post\"}},"
                + "{\"when\":{\"north\":\"true\"},\"apply\":{\"model\":\"fakemod:block/side\",\"uvlock\":true}},"
                + "{\"when\":{\"east\":\"true\"},\"apply\":[{\"model\":\"fakemod:block/side\",\"y\":90},"
                + "{\"model\":\"fakemod:block/side2\",\"y\":90,\"weight\":2}]},"
                + "{\"when\":{\"west\":\"true\"}}]}");
        expect(failures, mp.kind().equals(KIND_MULTIPART) && mp.looks().size() == 4,
                "multipart parts: kind and four alternatives, got " + mp.looks().size());
        expect(failures, mp.looks().get(0).part() == 0 && mp.looks().get(1).part() == 1
                && mp.looks().get(2).part() == 2 && mp.looks().get(3).part() == 2,
                "multipart parts: indices 0,1,2,2 (applicable parts, no apply skipped)");
        expect(failures, mp.looks().get(1).uvlock() && isBakedLook(mp.looks().get(1)) == false
                && !isBakedLook(mp.looks().get(0)), "multipart parts: uvlock with no rotation is not baked");
        Map<String, BlockstateVisuals> byBlock = new TreeMap<>(Map.of("fakemod:mp", mp,
                "fakemod:rot", parseBlockstateVisuals("{\"variants\":{\"axis=x\":{\"model\":\"fakemod:block/p\",\"x\":90}}}")));
        String parts = blockPartsText(byBlock);
        expect(failures, parts.startsWith(BLOCK_PARTS_HEADER), "part tsv: header");
        expect(failures, parts.split("\n").length == 1 + 4 && !parts.contains("fakemod:rot"),
                "part tsv: four multipart rows, no variant block");
        expect(failures, parts.contains("fakemod:mp\t2\t{\"east\":\"true\"}\t2\t"),
                "part tsv: the weighted part row keeps its when and weight");
        expect(failures, parts.contains("fakemod:mp\t0\t\t1\t"), "part tsv: unconditional part has an empty when");

        // S5 planner: a display-only id takes no note slot; its ledger slot stays reserved
        F2vPack.VisualBlock first = slotAt(0);
        F2vPack.VisualBlock second = slotAt(1);
        CarrierPlan fresh = planCarriers(List.of("fakemod:mp", "fakemod:a"), List.of(), List.of(), false,
                Set.of("fakemod:mp"));
        expect(failures, fresh.effective().stream().anyMatch(b -> b.moddedBlockId().equals("fakemod:mp") && b.isDisplay())
                && fresh.effective().stream().anyMatch(b -> b.moddedBlockId().equals("fakemod:a")
                && b.instrument().equals(first.instrument()) && b.note() == first.note()),
                "planner: display-only id is a display row, the next id takes slot 0");
        CarrierPlan kept = planCarriers(List.of("fakemod:mp", "fakemod:a"), List.of(),
                List.of(new VisualBlock("fakemod:mp", second.instrument(), second.note())), false, Set.of("fakemod:mp"));
        expect(failures, kept.effective().stream().anyMatch(b -> b.moddedBlockId().equals("fakemod:mp") && b.isDisplay())
                && kept.ledger().stream().anyMatch(b -> b.moddedBlockId().equals("fakemod:mp") && !b.isDisplay()
                && b.note() == second.note())
                && kept.effective().stream().anyMatch(b -> b.moddedBlockId().equals("fakemod:a")
                && b.instrument().equals(first.instrument()) && b.note() == first.note()),
                "planner: a ledger note row of a display-only id is reserved (kept in the ledger) and not reissued");
        CarrierPlan none = planCarriers(List.of("fakemod:mp"), List.of(), List.of(), false);
        expect(failures, none.effective().stream().anyMatch(b -> b.moddedBlockId().equals("fakemod:mp") && !b.isDisplay()),
                "planner: without display-only ids a block keeps its note slot");
    }

    /** 15-e49 the texel-rect fixture's own 42-col row builder: the per-vertex
     * shade rides the 12 rgb columns (corner i = cornerShade[i] on rgb). */
    private static String texelRow(String sprite, double[][] verts, double[] cornerShade) {
        StringBuilder sb = new StringBuilder(sprite).append("\t1\t-1");
        for (double[] v : verts) {
            sb.append("\t").append(v[0]).append("\t").append(v[1]).append("\t")
                    .append(v[2]).append("\t").append(v[3]).append("\t").append(v[4]);
        }
        for (int i = 0; i < 4; i++) {
            sb.append("\t").append(cornerShade[i]).append("\t").append(cornerShade[i])
                    .append("\t").append(cornerShade[i]);
        }
        for (int i = 0; i < 4; i++) {
            sb.append("\t1.000000");
        }
        return sb.append("\tcutout\t0\t14").toString();
    }

    /**
     * 15-e49 THE TEXEL-RECT FIXTURE (the timber_brace pivot's leg): the
     * screen-grid tile pre-quantizes the sprite's texel lattice (the 61px
     * full-cell slot = 3.8125 px/texel) while the truth samples the native
     * 16-texel sprite live — the measured +1px median frame-opening drift,
     * the ae riding every texel boundary. The texel-grid route rasterizes
     * the texel-aligned window at 1 tile px = 1 sprite texel; the element's
     * rect rides the polygon's TRUE bounds; the client's upscale then runs
     * THE SAME SAMPLING the truth's atlas runs. Asserts: the slots = the
     * 16px texel tiles (0.25 uv units wide, not the legacy 61px 0.953125),
     * the tile pixels = the sprite texel x the per-vertex shade ramp at the
     * texel centres, the sprite's alpha-0 texel rides, and the scope law
     * (the non-brace stateKey keeps the legacy slot byte-stable).
     */
    private static void texelRectSelftest(List<String> failures) throws IOException {
        Path root = Files.createTempDirectory("f2v-texel-rect");
        String hash = "0123456789abcdef";
        try {
            Path quads = root.resolve("quads");
            Files.createDirectories(quads.resolve("textures"));
            GalleryPack.setQuadDir(quads);
            // the captured tile: 16x16, one transparent texel at (0,0), the
            // rest opaque 0x665544 — the rows reference it by the ~hex shape
            String hex = "0123456789abcdef";
            java.awt.image.BufferedImage tile = new java.awt.image.BufferedImage(
                    16, 16, java.awt.image.BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < 16; y++) {
                for (int x = 0; x < 16; x++) {
                    tile.setRGB(x, y, (x == 0 && y == 0) ? 0x00000000 : 0xFF665544);
                }
            }
            javax.imageio.ImageIO.write(tile, "png",
                    quads.resolve("textures").resolve(hex + ".png").toFile());
            // two full-cell z-plane rows with the full-tile uv [0,16]: the
            // gradient row (the tb z-face's own 0.8/0.478 corner ramp) and
            // the uniform-colored row (0.95 — colored() needs < 0.995, a
            // 1.0 row rides the rect path and never materializes)
            double[][] verts = {{0, 0, 8, 0, 0}, {16, 0, 8, 16, 0},
                    {16, 16, 8, 16, 16}, {0, 16, 8, 0, 16}};
            String grad = texelRow("~" + hex, verts, new double[]{0.8, 0.478, 0.478, 0.8});
            String uni = texelRow("~" + hex, verts, new double[]{0.95, 0.95, 0.95, 0.95});
            List<String> mesh = List.of("# cimscene native mesh v1", grad, uni);
            Files.write(quads.resolve(hash + ".tsv"),
                    String.join("\n", mesh).getBytes(StandardCharsets.UTF_8));
            ObjMesh.resetBaker();
            List<String> warnings = new ArrayList<>();
            TreeMap<String, byte[]> entries = new TreeMap<>();
            String ref = GalleryPack.synthesizeQuadModel(
                    java.util.Collections.<java.nio.file.Path>emptyList(), hash,
                    "assets/c-imagine/models/gallery/tx.json", "c-imagine:gallery/tx",
                    entries, warnings, true,
                    java.util.Collections.<String, double[]>emptyMap(),
                    "supplementaries:timber_brace[flipped=false,has_block=false,light_level=0,waterlogged=false]",
                    0, new int[3], java.util.Collections.<String, double[]>emptyMap(), null, null);
            ObjMesh.flushBaker(GalleryPack.WRAPPER_NS, entries);
            expect(failures, ref != null, "texel rect: the mesh synthesizes");
            JsonObject model = JsonParser.parseString(new String(
                    entries.get("assets/c-imagine/models/gallery/tx.json"), StandardCharsets.UTF_8))
                    .getAsJsonObject();
            JsonArray elements = model.getAsJsonArray("elements");
            expect(failures, elements.size() == 2,
                    "texel rect: the two rows ride two elements, got " + elements.size());
            double[][] slotWin = new double[2][];
            for (int i = 0; i < elements.size(); i++) {
                JsonObject el = elements.get(i).getAsJsonObject();
                expect(failures, !el.has(ObjMesh.POLY),
                        "texel rect: the row " + i + " materializes to a rect");
                JsonArray uv = el.getAsJsonObject("faces").getAsJsonObject("south")
                        .getAsJsonArray("uv");
                slotWin[i] = new double[]{uv.get(0).getAsDouble(), uv.get(1).getAsDouble(),
                        uv.get(2).getAsDouble(), uv.get(3).getAsDouble()};
                double w = slotWin[i][2] - slotWin[i][0];
                double h = slotWin[i][3] - slotWin[i][1];
                expect(failures, Math.abs(w - 16.0 * 16 / 1024) < 1e-9
                                && Math.abs(h - 16.0 * 16 / 1024) < 1e-9,
                        "texel rect: the row " + i + " tile = the 16px texel slot (0.25 uv), got "
                                + w + "x" + h);
                // the rect rides the polygon's TRUE bounds: from/to span the
                // full 16 units on the a/b axes (no floor/ceil widening)
                JsonArray from = el.getAsJsonArray("from");
                JsonArray to = el.getAsJsonArray("to");
                double spanA = Math.abs(to.get(0).getAsDouble() - from.get(0).getAsDouble());
                double spanB = Math.abs(to.get(1).getAsDouble() - from.get(1).getAsDouble());
                expect(failures, Math.abs(spanA - 16.0) < 1e-6 && Math.abs(spanB - 16.0) < 1e-6,
                        "texel rect: the row " + i + " rect rides the true 16-unit bounds, got "
                                + spanA + "x" + spanB);
            }
            // the sheet tiles: decode sheet0, read both slots, assert the
            // sprite texel x the ramp at the texel centres
            byte[] sheetBytes = entries.get(
                    "assets/c-imagine/textures/block/objcut/sheet0.png");
            expect(failures, sheetBytes != null, "texel rect: the sheet hosts");
            java.awt.image.BufferedImage sheet = javax.imageio.ImageIO.read(
                    new java.io.ByteArrayInputStream(sheetBytes));
            int sx0 = (int) Math.round(slotWin[0][0] / 16.0 * 1024);
            int sy0 = (int) Math.round(slotWin[0][1] / 16.0 * 1024);
            int ux0 = (int) Math.round(slotWin[1][0] / 16.0 * 1024);
            int uy0 = (int) Math.round(slotWin[1][1] / 16.0 * 1024);
            for (int[] probe : new int[][]{{0, 0}, {15, 0}, {7, 3}, {15, 15}}) {
                double ramp = 0.8 - (probe[0] + 0.5) / 16.0 * 0.322;
                int argb = sheet.getRGB(sx0 + probe[0], sy0 + probe[1]);
                int r = Math.round((float) (0x66 * ramp));
                int g = Math.round((float) (0x55 * ramp));
                int b = Math.round((float) (0x44 * ramp));
                expect(failures, ((argb >> 16) & 255) == r && ((argb >> 8) & 255) == g && (argb & 255) == b,
                        "texel rect: the gradient tile px " + probe[0] + "," + probe[1]
                                + " = the texel x the ramp, got " + Integer.toHexString(argb)
                                + " want " + Integer.toHexString(r) + "/" + Integer.toHexString(g)
                                + "/" + Integer.toHexString(b));
                int uargb = sheet.getRGB(ux0 + probe[0], uy0 + probe[1]);
                int ur = Math.round((float) (0x66 * 0.95));
                int ug = Math.round((float) (0x55 * 0.95));
                int ub = Math.round((float) (0x44 * 0.95));
                expect(failures, ((uargb >> 16) & 255) == ur && ((uargb >> 8) & 255) == ug
                                && (uargb & 255) == ub,
                        "texel rect: the uniform tile px rides the texel x 0.95, got "
                                + Integer.toHexString(uargb) + " want "
                                + Integer.toHexString(ur) + "/" + Integer.toHexString(ug)
                                + "/" + Integer.toHexString(ub));
            }
            // the sprite's alpha-0 texel rides the tile: the tile row j
            // samples the sprite row 15-j (the winding's own b direction),
            // so the sprite's (0,0) transparent texel lands at the tile
            // (0,15)
            expect(failures, (sheet.getRGB(sx0, sy0 + 15) >>> 24) == 0,
                    "texel rect: the sprite's alpha-0 texel rides the tile");
            // the scope law: the SAME mesh under a non-brace state keeps the
            // legacy screen-grid slot (the snap/legacy slot != the 16px tile)
            ObjMesh.resetBaker();
            TreeMap<String, byte[]> entries2 = new TreeMap<>();
            GalleryPack.synthesizeQuadModel(
                    java.util.Collections.<java.nio.file.Path>emptyList(), hash,
                    "assets/c-imagine/models/gallery/tx2.json", "c-imagine:gallery/tx2",
                    entries2, warnings, true,
                    java.util.Collections.<String, double[]>emptyMap(),
                    "minecraft:stone", 0, new int[3],
                    java.util.Collections.<String, double[]>emptyMap(), null, null);
            ObjMesh.flushBaker(GalleryPack.WRAPPER_NS, entries2);
            JsonObject model2 = JsonParser.parseString(new String(
                    entries2.get("assets/c-imagine/models/gallery/tx2.json"), StandardCharsets.UTF_8))
                    .getAsJsonObject();
            JsonArray elements2 = model2.getAsJsonArray("elements");
            expect(failures, elements2.size() == 2, "texel rect: the control mesh rides two elements");
            boolean legacySlot = false;
            for (int i = 0; i < elements2.size(); i++) {
                JsonObject el = elements2.get(i).getAsJsonObject();
                if (!el.has("faces")) {
                    continue;
                }
                JsonArray uv = el.getAsJsonObject("faces").getAsJsonObject("south")
                        .getAsJsonArray("uv");
                double w = uv.get(2).getAsDouble() - uv.get(0).getAsDouble();
                if (Math.abs(w - 16.0 * 16 / 1024) > 1e-9) {
                    legacySlot = true;
                }
            }
            expect(failures, legacySlot,
                    "texel rect: the non-brace scope keeps the legacy screen-grid slot");
            // 15-e51 the palm door scope: the SAME mesh under a
            // biomesoplenty:palm_door state ENGAGES the texel rect (the e51
            // widening) — the 16px texel slots, the same contract the brace
            // rows assert above
            ObjMesh.resetBaker();
            TreeMap<String, byte[]> entries3 = new TreeMap<>();
            GalleryPack.synthesizeQuadModel(
                    java.util.Collections.<java.nio.file.Path>emptyList(), hash,
                    "assets/c-imagine/models/gallery/tx3.json", "c-imagine:gallery/tx3",
                    entries3, warnings, true,
                    java.util.Collections.<String, double[]>emptyMap(),
                    "biomesoplenty:palm_door[facing=north,half=lower,hinge=left,open=false,powered=false]",
                    0, new int[3],
                    java.util.Collections.<String, double[]>emptyMap(), null, null);
            ObjMesh.flushBaker(GalleryPack.WRAPPER_NS, entries3);
            JsonObject model3 = JsonParser.parseString(new String(
                    entries3.get("assets/c-imagine/models/gallery/tx3.json"), StandardCharsets.UTF_8))
                    .getAsJsonObject();
            JsonArray elements3 = model3.getAsJsonArray("elements");
            expect(failures, elements3.size() == 2,
                    "texel rect: the palm scope mesh rides two elements");
            boolean palmTexel = true;
            for (int i = 0; i < elements3.size(); i++) {
                JsonObject el = elements3.get(i).getAsJsonObject();
                JsonArray uv = el.getAsJsonObject("faces").getAsJsonObject("south")
                        .getAsJsonArray("uv");
                double w = uv.get(2).getAsDouble() - uv.get(0).getAsDouble();
                double h = uv.get(3).getAsDouble() - uv.get(1).getAsDouble();
                if (Math.abs(w - 16.0 * 16 / 1024) > 1e-9 || Math.abs(h - 16.0 * 16 / 1024) > 1e-9) {
                    palmTexel = false;
                }
            }
            expect(failures, palmTexel,
                    "texel rect: the palm door scope rides the 16px texel slots");
        } finally {
            GalleryPack.setQuadDir(null);
        }
    }

    /**
     * 15-e52 THE PIXEL-ROUTE SELFTEST: the capture-perfect channel's own
     * fixture. A synthetic 6x4 gradient crop rides a synthetic table row
     * through synthesizePixelComposite; the fixture asserts the WHOLE
     * algebra: the compound stateId spelling (the per-cell preference's
     * key), the element's rect = the harvest's stored model-unit bounds
     * verbatim, the slab on the north-face plane (z 0..0.02), the north
     * face's uv = the crop's own slot on the shared sheet (1 tile px = 1
     * sprite texel), the crop's OWN pixels riding the sheet byte-exact
     * (the truth's rasterization = the fidelity), and the REAL classpath
     * harvest table loading intact (17 barnacles rows, the e52 scope).
     */
    private static void pixelRouteSelftest(List<String> failures) throws IOException {
        ObjMesh.resetBaker();
        List<String> warnings = new ArrayList<>();
        TreeMap<String, byte[]> entries = new TreeMap<>();
        // the crop: 6x4, a distinct RGB gradient — px (x,y) = (0x10*x, 0x20*y, 0x30)
        java.awt.image.BufferedImage crop = new java.awt.image.BufferedImage(
                6, 4, java.awt.image.BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < 4; y++) {
            for (int x = 0; x < 6; x++) {
                crop.setRGB(x, y, (0x10 * x << 16) | (0x20 * y << 8) | 0x30);
            }
        }
        java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(crop, "png", bo);
        String state = "supplementaries:barnacles[down=true,east=false,north=true,"
                + "south=false,up=false,waterlogged=false,west=true]";
        String cellKey = "gallery-supplementaries-p13:c0,r2";
        GalleryPack.PixelCapture pc = new GalleryPack.PixelCapture(
                state, cellKey, "probe.png", 0.5, 1.25, 15.5, 14.75);
        try {
            GalleryPack.pixelCaptureOverride = List.of(pc);
            GalleryPack.pixelPngOverride = Map.of("probe.png", bo.toByteArray());
            String ref = GalleryPack.synthesizePixelComposite(pc, 0, entries, warnings);
            expect(failures, ref != null, "pixel route: the composite synthesizes");
            expect(failures, ref.equals("c-imagine:gallery/px0"),
                    "pixel route: the model ref, got " + ref);
            expect(failures, pc.stateId().equals(state + "@" + cellKey),
                    "pixel route: the compound stateId spelling");
            ObjMesh.flushBaker(GalleryPack.WRAPPER_NS, entries);
            JsonObject model = JsonParser.parseString(new String(
                    entries.get("assets/c-imagine/models/gallery/px0.json"),
                    StandardCharsets.UTF_8)).getAsJsonObject();
            expect(failures, model.get("parent").getAsString().equals("minecraft:block/block"),
                    "pixel route: the wrapper parent");
            expect(failures, model.get("render_type").getAsString().equals("minecraft:cutout"),
                    "pixel route: the render type");
            JsonArray elements = model.getAsJsonArray("elements");
            expect(failures, elements.size() == 1,
                    "pixel route: ONE flat element, got " + elements.size());
            JsonObject el = elements.get(0).getAsJsonObject();
            JsonArray from = el.getAsJsonArray("from");
            JsonArray to = el.getAsJsonArray("to");
            expect(failures, from.get(0).getAsDouble() == 0.5 && to.get(0).getAsDouble() == 15.5,
                    "pixel route: the rect's x = the stored bounds verbatim");
            expect(failures, from.get(1).getAsDouble() == 1.25 && to.get(1).getAsDouble() == 14.75,
                    "pixel route: the rect's y = the stored bounds verbatim");
            expect(failures, from.get(2).getAsDouble() == 0.0
                            && to.get(2).getAsDouble() == GalleryPack.PIXEL_PLANE_THICKNESS,
                    "pixel route: the slab rides the north-face plane z=0..0.02");
            JsonObject north = el.getAsJsonObject("faces").getAsJsonObject("north");
            JsonArray uv = north.getAsJsonArray("uv");
            // the slot: 6x4 px on the 1024 sheet -> uv = px/1024*16
            int px0 = (int) Math.round(uv.get(0).getAsDouble() / 16.0 * 1024);
            int py0 = (int) Math.round(uv.get(1).getAsDouble() / 16.0 * 1024);
            int pw = (int) Math.round((uv.get(2).getAsDouble() - uv.get(0).getAsDouble()) / 16.0 * 1024);
            int ph = (int) Math.round((uv.get(3).getAsDouble() - uv.get(1).getAsDouble()) / 16.0 * 1024);
            expect(failures, pw == 6 && ph == 4,
                    "pixel route: the uv window = the crop's own 6x4 px, got "
                            + pw + "x" + ph);
            String texRef = model.getAsJsonObject("textures").get("p0").getAsString();
            expect(failures, texRef.startsWith("c-imagine:block/objcut/sheet"),
                    "pixel route: the texture rides the shared sheet, got " + texRef);
            int sheetNo = Integer.parseInt(texRef.substring(texRef.lastIndexOf("sheet") + 5));
            byte[] sheetBytes = entries.get("assets/c-imagine/textures/block/objcut/sheet"
                    + sheetNo + ".png");
            expect(failures, sheetBytes != null, "pixel route: the sheet hosts");
            java.awt.image.BufferedImage sheet = javax.imageio.ImageIO.read(
                    new java.io.ByteArrayInputStream(sheetBytes));
            for (int[] probe : new int[][]{{0, 0}, {5, 3}, {2, 1}}) {
                int argb = sheet.getRGB(px0 + probe[0], py0 + probe[1]);
                int want = (0x10 * probe[0] << 16) | (0x20 * probe[1] << 8) | 0x30;
                expect(failures, (argb & 0xFFFFFF) == want,
                        "pixel route: the crop's own px " + probe[0] + "," + probe[1]
                                + " rides the sheet byte-exact, got "
                                + Integer.toHexString(argb & 0xFFFFFF)
                                + " want " + Integer.toHexString(want));
            }
            // A matching harvest must not manufacture a served model when
            // the ordinary model-space path is missing. The crop remains
            // available only through the explicit forensic synthesizer above.
            TreeMap<String, byte[]> served = new TreeMap<>();
            var servedRows = GalleryPack.build(List.of(),
                    List.of(new GalleryPack.Input(state)), served, new ArrayList<>());
            expect(failures, !GalleryPack.PIXEL_CAPTURE_LIVE
                            && servedRows.stream().noneMatch(r -> r.modelRef().startsWith("c-imagine:gallery/px"))
                            && served.keySet().stream().noneMatch(k -> k.startsWith("assets/c-imagine/models/gallery/px")),
                    "pixel route: matching crop is excluded from normal served pack");
            Path stale = Files.createTempFile("stale-pixel-manifest", ".tsv");
            try {
                Files.writeString(stale, pc.stateId() + "\t1234\tc-imagine:gallery/px0\n");
                boolean rejected = false;
                try {
                    GalleryPack.readResolvedManifest(stale);
                } catch (IOException expected) {
                    rejected = expected.getMessage().contains("Screenshot tile");
                }
                expect(failures, rejected, "pixel route: stale served tile manifest is rejected");
            } finally {
                Files.deleteIfExists(stale);
            }
            // The split lab no longer ships the former 110 screenshot
            // harvest rows as classpath resources. Their absence is a real
            // pack property, not a missing geometry problem. Keep the
            // synthetic forensic test above, and fail if screenshot
            // harvest assets are accidentally bundled into the live jar.
            GalleryPack.pixelCaptureOverride = null;
            List<GalleryPack.PixelCapture> real = GalleryPack.pixelCaptures();
            expect(failures, real.isEmpty(),
                    "pixel route: live plugin carries no screenshot harvest rows, got "
                            + real.size());
        } finally {
            GalleryPack.pixelCaptureOverride = null;
            GalleryPack.pixelPngOverride = null;
        }
    }

    /** 14-e330 THE COMPOUND-KEY LAW: the calibrator's compound rows
     *  (state@page:c,r) canonicalize ONLY the state part — the @suffix rides
     *  verbatim, the closing ] never migrates into the cell part (the mangled
     *  alias emitted invalid resource locations and the client dropped the
     *  whole models — 7 wrappers measured on the #679 served pack). */
    private static void compoundCanonicalSelftest(List<String> failures) {
        String raw = "biomesoplenty:umbran_fence_gate[facing=west,in_wall=false,open=true,powered=true]"
                + "@gallery-biomesoplenty-p99:c2,r6";
        String canon = GalleryPack.canonicalState(raw);
        expect(failures, canon.endsWith("@gallery-biomesoplenty-p99:c2,r6"),
                "compound canonical: the @cell suffix rides verbatim — " + canon);
        expect(failures, !canon.contains("]]") && canon.indexOf(']') == canon.lastIndexOf(']'),
                "compound canonical: exactly one closing bracket in the state part — " + canon);
        expect(failures, canon.startsWith("biomesoplenty:umbran_fence_gate["),
                "compound canonical: the state part stays a state — " + canon);
        String sorted = GalleryPack.canonicalState(
                "biomesoplenty:umbran_fence_gate[powered=true,in_wall=false,facing=west,open=true]");
        String sorted2 = GalleryPack.canonicalState(
                "biomesoplenty:umbran_fence_gate[open=true,powered=true,in_wall=false,facing=west]");
        expect(failures, sorted.equals(sorted2) && sorted.indexOf('[') < sorted.indexOf("powered"),
                "compound canonical: bare states still sort their props");
        // the bare key and its compound alias share the canonical state part —
        // stateTintFor's exact-then-canonical lookup still binds both spellings
        String bare = GalleryPack.canonicalState(
                "biomesoplenty:umbran_fence_gate[facing=west,in_wall=false,open=true,powered=true]");
        expect(failures, canon.substring(0, canon.indexOf('@')).equals(bare),
                "compound canonical: the state part matches the bare spelling's canonical");
    }

    private static void perStateSelftest(List<String> failures) {
        // a box with distinct sides, one face of each direction, default uvs (explicit uv on up for the trace)
        String box = "{\"from\":[2,0,4],\"to\":[6,8,12],\"faces\":{"
                + "\"down\":{\"texture\":\"#all\"},\"up\":{\"texture\":\"#all\"},"
                + "\"north\":{\"texture\":\"#all\"},\"south\":{\"texture\":\"#all\"},"
                + "\"west\":{\"texture\":\"#all\"},\"east\":{\"texture\":\"#all\"}}}";
        JsonArray x90 = GalleryPack.bakeDisplayElements(JsonParser.parseString("[" + box + "]").getAsJsonArray(), 90, 0);
        JsonObject e = x90.get(0).getAsJsonObject();
        // x=90: (x,y,z) -> (x, z, 16-y); the box region is y 4..12, z 8..16
        expect(failures, e.getAsJsonArray("from").toString().equals("[2.0,4.0,8.0]")
                && e.getAsJsonArray("to").toString().equals("[6.0,12.0,16.0]"),
                "display x90: from/to region " + e.get("from") + " " + e.get("to"));
        // face directions: up->north, north->down, down->south, south->up; west/east stay
        expect(failures, e.getAsJsonObject("faces").keySet().equals(
                new TreeSet<>(List.of("north", "down", "south", "up", "west", "east"))),
                "display x90: face keys " + e.getAsJsonObject("faces").keySet());
        JsonObject y90 = GalleryPack.bakeDisplayElements(JsonParser.parseString("[" + box + "]").getAsJsonArray(), 0, 90)
                .get(0).getAsJsonObject();
        // y=90: (x,y,z) -> (16-z, y, x); region x 4..12, z 2..6
        expect(failures, y90.getAsJsonArray("from").toString().equals("[4.0,0.0,2.0]")
                && y90.getAsJsonArray("to").toString().equals("[12.0,8.0,6.0]"),
                "display y90: from/to region " + y90.get("from") + " " + y90.get("to"));
        expect(failures, y90.getAsJsonObject("faces").keySet().equals(
                new TreeSet<>(List.of("east", "south", "west", "north", "up", "down"))),
                "display y90: face keys " + y90.getAsJsonObject("faces").keySet());
        // uv of faces whose uvlock matrix is the identity (hand-checked against the default face uv of the box):
        // x=90 down (-> south) [2,4,6,12], east (-> east) [0,4,8,12] (the u rect mirrors); y=90 north (-> east)
        // [10,8,14,16], west (-> north) [4,8,12,16], up (-> up) [4,2,12,6] (the uvlock rotation of up under y=90)
        JsonObject ef = e.getAsJsonObject("faces");
        expect(failures, ef.getAsJsonObject("south").getAsJsonArray("uv").toString().equals("[2.0,4.0,6.0,12.0]")
                && ef.getAsJsonObject("east").getAsJsonArray("uv").toString().equals("[0.0,4.0,8.0,12.0]"),
                "display x90: uvlock uv of the identity faces " + ef);
        JsonObject yf = y90.getAsJsonObject("faces");
        expect(failures, yf.getAsJsonObject("east").getAsJsonArray("uv").toString().equals("[10.0,8.0,14.0,16.0]")
                && yf.getAsJsonObject("south").getAsJsonArray("uv").toString().equals("[4.0,8.0,12.0,16.0]")
                && yf.getAsJsonObject("up").getAsJsonArray("uv").toString().equals("[4.0,2.0,12.0,6.0]"),
                "display y90: uvlock uv of the identity faces " + yf);

        // an element with its own rotation: the origin moves with the box, the axis remaps, the angle flips on a negative image
        String rotEl = "{\"from\":[2,0,4],\"to\":[6,8,12],\"rotation\":{\"origin\":[4,8,12],\"axis\":\"y\",\"angle\":22.5},"
                + "\"faces\":{\"up\":{\"texture\":\"#all\"}}}";
        JsonObject r1 = GalleryPack.bakeDisplayElements(JsonParser.parseString("[" + rotEl + "]").getAsJsonArray(), 90, 0)
                .get(0).getAsJsonObject().getAsJsonObject("rotation");
        expect(failures, r1.get("origin").toString().equals("[4.0,12.0,8.0]")
                && r1.get("axis").getAsString().equals("z") && r1.get("angle").getAsDouble() == -22.5,
                "display rotation x90: origin/axis/angle " + r1);
        JsonObject r2 = GalleryPack.bakeDisplayElements(JsonParser.parseString(
                "[{\"from\":[2,0,4],\"to\":[6,8,12],\"rotation\":{\"origin\":[4,8,12],\"axis\":\"x\",\"angle\":45},"
                + "\"faces\":{\"up\":{\"texture\":\"#all\"}}}]").getAsJsonArray(), 0, 90)
                .get(0).getAsJsonObject().getAsJsonObject("rotation");
        expect(failures, r2.get("origin").toString().equals("[4.0,8.0,4.0]")
                && r2.get("axis").getAsString().equals("z") && r2.get("angle").getAsDouble() == 45.0,
                "display rotation y90: origin/axis/angle " + r2);

        // the look table: a rotation block (runtime rotation rows), a uvlock block (baked row + base row), a single block (no rows)
        BlockstateVisuals pillar = parseBlockstateVisuals("{\"variants\":{"
                + "\"axis=y\":{\"model\":\"fakemod:block/pillar\"},"
                + "\"axis=x\":{\"model\":\"fakemod:block/pillar\",\"x\":90,\"y\":90},"
                + "\"axis=z\":{\"model\":\"fakemod:block/pillar\",\"x\":90}}}");
        BlockstateVisuals stairs = parseBlockstateVisuals("{\"variants\":{"
                + "\"facing=north\":{\"model\":\"fakemod:block/c\"},"
                + "\"facing=east\":[{\"model\":\"fakemod:block/c\",\"y\":90,\"uvlock\":true},"
                + "{\"model\":\"fakemod:block/d\",\"weight\":2}]}}");
        BlockstateVisuals single = parseBlockstateVisuals("{\"variants\":{\"\":{\"model\":\"fakemod:block/r\"}}}");
        Map<String, BlockstateVisuals> looks = new TreeMap<>(Map.of(
                "fakemod:pillar", pillar, "fakemod:stairs", stairs, "fakemod:rock", single));
        String rows = blockLooksText(looks);
        expect(failures, rows.startsWith(BLOCK_LOOKS_HEADER), "look rows: header");
        expect(failures, rows.equals(BLOCK_LOOKS_HEADER
                + "fakemod:pillar\taxis=x\t1\tc-imagine:_display/fakemod/block/pillar\t90\t90\n"
                + "fakemod:pillar\taxis=y\t1\tc-imagine:_display/fakemod/block/pillar\t0\t0\n"
                + "fakemod:pillar\taxis=z\t1\tc-imagine:_display/fakemod/block/pillar\t90\t0\n"
                + "fakemod:stairs\tfacing=east\t1\tc-imagine:_display_uv/fakemod/block/c_x0_y90\t0\t0\n"
                + "fakemod:stairs\tfacing=east\t2\tc-imagine:_display/fakemod/block/d\t0\t0\n"
                + "fakemod:stairs\tfacing=north\t1\tc-imagine:_display/fakemod/block/c\t0\t0\n"),
                "look rows: rotation and uvlock rows, single block absent: " + rows);
        expect(failures, !rows.contains("fakemod:rock") && !rows.contains("_display_uv/fakemod/block/c_x90"),
                "look rows: single block and non-baked uvlock absent");
        expect(failures, blockLooksText(Map.of("fakemod:stairs", stairs)).equals(BLOCK_LOOKS_HEADER
                + "fakemod:stairs\tfacing=east\t1\tc-imagine:_display_uv/fakemod/block/c_x0_y90\t0\t0\n"
                + "fakemod:stairs\tfacing=east\t2\tc-imagine:_display/fakemod/block/d\t0\t0\n"
                + "fakemod:stairs\tfacing=north\t1\tc-imagine:_display/fakemod/block/c\t0\t0\n"),
                "look rows: a block alone gives the same rows");
    }

    private static void expect(List<String> failures, boolean cond, String what) {
        if (!cond) {
            failures.add(what);
        }
    }

    private static void rawCaptureTextureSelftest(List<String> failures) throws IOException {
        Path jar = Files.createTempFile("f2v-raw-binding", ".jar");
        try {
            byte[] png = f2vSelftestPng(4, 4);
            writeJar(jar, new TreeMap<>(Map.of("assets/fixture/render/gear.png", png,
                    "assets/fixture/block/custom.png", png)));
            GalleryPack.resetJarCache();
            TreeMap<String, byte[]> entries = new TreeMap<>();
            List<String> warnings = new ArrayList<>();
            for (String path : List.of("render/gear.png", "block/custom.png")) {
                String ref = GalleryPack.hostSprite(List.of(jar), "@fixture:" + path, entries, warnings);
                String hostedPng = "assets/c-imagine/textures/" + ref.split(":", 2)[1] + ".png";
                expect(failures, ref.startsWith("c-imagine:block/items/raw_")
                                && java.util.Arrays.equals(png, entries.get(hostedPng)),
                        "raw capture: exact resource bytes re-hosted on blocks atlas: " + path);
            }
            expect(failures, warnings.isEmpty(), "raw capture: no missing-texture fallback");
        } finally {
            GalleryPack.resetJarCache();
            Files.deleteIfExists(jar);
        }
    }

    private static void capturedAlphaSelftest(List<String> failures) throws IOException {
        Path root = Files.createTempDirectory("f2v-captured-alpha");
        try {
            var image = new java.awt.image.BufferedImage(2, 2, java.awt.image.BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < 2; y++) {
                for (int x = 0; x < 2; x++) image.setRGB(x, y, 0x80ABCDEF);
            }
            var png = new java.io.ByteArrayOutputStream();
            javax.imageio.ImageIO.write(image, "png", png);
            Path jar = root.resolve("fixture.jar");
            writeJar(jar, new TreeMap<>(Map.of("assets/fixture/textures/block/glass.png", png.toByteArray())));
            String face = "fixture:block/glass\t1\t-1"
                    + "\t0\t0\t0\t0\t0\t16\t0\t0\t16\t0"
                    + "\t16\t16\t0\t16\t16\t0\t16\t0\t0\t16";
            String rgb = "\t1\t1\t1".repeat(4);
            // 14-dr: the legacy (39/41-col) rows let the TEXTURE's own alpha
            // rule — the captured vertex alpha rides only the explicit
            // translucent material rows (the huge_lily_pad measured the
            // legacy zero-alpha trap: the ours cell EMPTY at ae 211987).
            // rows = {RGB-only, RGBA opaque, RGBA 0.3} -> the tile alpha is
            // the texture's 128 in every case.
            String[] rows = {face, face + rgb, face + rgb + "\t0.3".repeat(4)};
            int[] expected = {128, 128, 128};
            for (int i = 0; i < rows.length; i++) {
                ObjMesh.resetBaker();
                GalleryPack.resetJarCache();
                GalleryPack.setQuadDir(root);
                Files.writeString(root.resolve("items.tsv"), "fixture:item\talpha\n");
                Files.writeString(root.resolve("alpha.tsv"), rows[i] + "\n");
                TreeMap<String, byte[]> entries = new TreeMap<>();
                String ref = GalleryPack.synthesizeItemQuads(List.of(jar), "fixture:item", 0,
                        entries, new ArrayList<>());
                expect(failures, ref != null, "alpha capture: fixture resolves " + i);
                ObjMesh.flushBaker(GalleryPack.WRAPPER_NS, entries);
                JsonObject model = JsonParser.parseString(new String(entries.get(
                        "assets/c-imagine/models/items/i0.json"), StandardCharsets.UTF_8)).getAsJsonObject();
                JsonObject f = model.getAsJsonArray("elements").get(0).getAsJsonObject()
                        .getAsJsonObject("faces").entrySet().iterator().next().getValue().getAsJsonObject();
                String texture = model.getAsJsonObject("textures")
                        .get(f.get("texture").getAsString().substring(1)).getAsString();
                var sheet = decodePng(entries.get("assets/" + texture.replace(":", "/textures/") + ".png"));
                JsonArray uv = f.getAsJsonArray("uv");
                int x = (int) ((uv.get(0).getAsDouble() + uv.get(2).getAsDouble()) / 32 * sheet.getWidth());
                int y = (int) ((uv.get(1).getAsDouble() + uv.get(3).getAsDouble()) / 32 * sheet.getHeight());
                int pixel = sheet.getRGB(x, y);
                expect(failures, pixel >>> 24 == expected[i],
                        "alpha capture: legacy opacity or texture-times-vertex opacity " + i);
                expect(failures, (pixel & 0xFFFFFF) == 0xABCDEF,
                        "alpha capture: RGB stays unpremultiplied " + i);
            }

            // -- 14-e313 THE PER-ITEM TEXTURE-SIBLING ROUTE ----------------------
            // A tabled item's quads wrapper re-hosts EVERY texture of its
            // captured mesh at the per-item sibling (_cimtint_s<hash(itemId)>)
            // and the baked PNG's pixels ride the multiply; the absent row =
            // the raw sprite (byte-identical, the e61 law). The e310/#670 pair
            // measured the def-node route dead both ways — the bake = the e23
            // guaranteed route, now applied per item.
            {
                ObjMesh.resetBaker();
                GalleryPack.resetJarCache();
                GalleryPack.resetModelScales();
                GalleryPack.setQuadDir(root);
                Files.writeString(root.resolve("items.tsv"), "fixture:item\talpha\n");
                Files.writeString(root.resolve("alpha.tsv"), face + rgb + "\n");
                double[] scalar = {0.988, 0.988, 0.988};
                Map<String, double[]> itemTints =
                        Map.of("fixture:item", scalar);
                TreeMap<String, byte[]> bareEntries = new TreeMap<>();
                GalleryPack.synthesizeItemQuads(List.of(jar), "fixture:item", 0,
                        bareEntries, new ArrayList<>());
                ObjMesh.flushBaker(GalleryPack.WRAPPER_NS, bareEntries);
                TreeMap<String, byte[]> tintedEntries = new TreeMap<>();
                GalleryPack.synthesizeItemQuads(List.of(jar), "fixture:item", 0,
                        tintedEntries, new ArrayList<>(), itemTints);
                ObjMesh.flushBaker(GalleryPack.WRAPPER_NS, tintedEntries);
                JsonObject bareModel = JsonParser.parseString(new String(bareEntries.get(
                        "assets/c-imagine/models/items/i0.json"), StandardCharsets.UTF_8))
                        .getAsJsonObject();
                JsonObject tintedModel = JsonParser.parseString(new String(tintedEntries.get(
                        "assets/c-imagine/models/items/i0.json"), StandardCharsets.UTF_8))
                        .getAsJsonObject();
                JsonObject bareFaces = bareModel.getAsJsonArray("elements").get(0)
                        .getAsJsonObject().getAsJsonObject("faces");
                String bareTex = bareModel.getAsJsonObject("textures")
                        .get(bareFaces.entrySet().iterator().next().getValue()
                                .getAsJsonObject().get("texture").getAsString().substring(1))
                        .getAsString();
                JsonObject tintedFaces = tintedModel.getAsJsonArray("elements").get(0)
                        .getAsJsonObject().getAsJsonObject("faces");
                String tintedTex = tintedModel.getAsJsonObject("textures")
                        .get(tintedFaces.entrySet().iterator().next().getValue()
                                .getAsJsonObject().get("texture").getAsString().substring(1))
                        .getAsString();
                expect(failures, !bareTex.contains("_cimtint"),
                        "item tint sibling: absent row = the raw sprite rides (got " + bareTex + ")");
                expect(failures, tintedTex.contains("_cimtint_s"),
                        "item tint sibling: the tabled item re-hosts at the per-item sibling (got "
                                + tintedTex + ")");
                String tintedPng = "assets/" + tintedTex.replace(":", "/textures/") + ".png";
                expect(failures, tintedEntries.containsKey(tintedPng),
                        "item tint sibling: the baked PNG ships in the pack (missing " + tintedPng + ")");
                if (tintedEntries.containsKey(tintedPng)) {
                    var bakedSheet = decodePng(tintedEntries.get(tintedPng));
                    int raw = 0xABCDEF;
                    // the fixture's sprite pixels are uniform 0xABCDEF — any opaque
                    // pixel must equal the per-channel multiply (the Math.round law)
                    boolean allMul = true;
                    for (int px = 0; px < bakedSheet.getWidth() && allMul; px++) {
                        for (int py = 0; py < bakedSheet.getHeight() && allMul; py++) {
                            int p = bakedSheet.getRGB(px, py);
                            if ((p >>> 24) != 0) {
                                int r = (p >> 16) & 255, g = (p >> 8) & 255, b = p & 255;
                                if (r != (int) Math.round(((raw >> 16) & 255) * scalar[0])
                                        || g != (int) Math.round(((raw >> 8) & 255) * scalar[1])
                                        || b != (int) Math.round((raw & 255) * scalar[2])) {
                                    allMul = false;
                                }
                            }
                        }
                    }
                    expect(failures, allMul,
                            "item tint sibling: the baked pixels = the per-channel multiply");
                }
            }
            String rgba = face + rgb + "\t0.3".repeat(4);
            String zero = face + rgb + "\t0.0".repeat(4);
            String[] blockRows = {rgba, rgba + "\t15\t15", rgba + "\tsolid",
                    rgba + "\tcutout\t15\t15", rgba + "\ttranslucent", zero};
            // 14-dr: only the explicit translucent material honors the vertex
            // alpha (0.3 x the texture's 128 = 38); every legacy row and the
            // explicit solid/cutout rows now also preserve native chunk texture
            // alpha semantics: 128 is opaque in both materials. Legacy rows
            // retain their known behavior without guessing a source material.
            int[] blockAlpha = {128, 128, 255, 255, 38, 128};
            for (int i = 0; i < blockRows.length; i++) {
                ObjMesh.resetBaker();
                GalleryPack.resetModelScales();
                Files.writeString(root.resolve("alpha.tsv"), blockRows[i] + "\n");
                TreeMap<String, byte[]> entries = new TreeMap<>();
                var resolved = GalleryPack.build(List.of(jar),
                        List.of(new GalleryPack.Input("fixture:block#qalpha")), entries, new ArrayList<>());
                expect(failures, resolved.size() == 1, "block alpha: capture resolves " + i);
                ObjMesh.flushBaker(GalleryPack.WRAPPER_NS, entries);
                JsonObject model = JsonParser.parseString(new String(entries.get(
                        "assets/c-imagine/models/gallery/g0.json"), StandardCharsets.UTF_8)).getAsJsonObject();
                JsonObject f = model.getAsJsonArray("elements").get(0).getAsJsonObject()
                        .getAsJsonObject("faces").entrySet().iterator().next().getValue().getAsJsonObject();
                String texture = model.getAsJsonObject("textures")
                        .get(f.get("texture").getAsString().substring(1)).getAsString();
                var sheet = decodePng(entries.get("assets/" + texture.replace(":", "/textures/") + ".png"));
                JsonArray uv = f.getAsJsonArray("uv");
                int x = (int) ((uv.get(0).getAsDouble() + uv.get(2).getAsDouble()) / 32 * sheet.getWidth());
                int y = (int) ((uv.get(1).getAsDouble() + uv.get(3).getAsDouble()) / 32 * sheet.getHeight());
                expect(failures, sheet.getRGB(x, y) >>> 24 == blockAlpha[i],
                        "block alpha: only explicit opaque chunk materials ignore vertex opacity " + i);
            }
        } finally {
            GalleryPack.setQuadDir(null);
            GalleryPack.resetJarCache();
            ObjMesh.resetBaker();
            deleteRecursively(root);
        }
    }

    private static void capturedEmptyMeshSelftest(List<String> failures) throws IOException {
        Path root = Files.createTempDirectory("f2v-native-empty");
        try {
            GalleryPack.setQuadDir(root);
            String[] cases = {"# cimscene native empty mesh v1\n", "",
                    "# cimscene native empty mesh v1\ncorrupt\n"};
            for (int i = 0; i < cases.length; i++) {
                GalleryPack.resetModelScales();
                Files.writeString(root.resolve("empty.tsv"), cases[i]);
                TreeMap<String, byte[]> entries = new TreeMap<>();
                List<String> warnings = new ArrayList<>();
                var rows = GalleryPack.build(List.of(), List.of(new GalleryPack.Input(
                        "fixture:door[half=upper,visible=false]#qempty")), entries, warnings);
                if (i == 0) {
                    expect(failures, rows.size() == 1 && warnings.isEmpty(),
                            "native empty: observed no-draw retains its captured context");
                    byte[] bytes = entries.get("assets/c-imagine/models/gallery/g0.json");
                    expect(failures, bytes != null, "native empty: an actual model is emitted");
                    if (bytes != null) {
                        JsonObject model = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8))
                                .getAsJsonObject();
                        expect(failures, model.getAsJsonArray("elements").isEmpty()
                                        && model.getAsJsonObject("textures").isEmpty(),
                                "native empty: no fallback geometry or placeholder texture");
                    }
                } else {
                    expect(failures, rows.isEmpty() && !warnings.isEmpty(),
                            "native empty: unmarked/truncated capture remains a failure " + i);
                }
            }
            Files.delete(root.resolve("empty.tsv"));
            List<String> warnings = new ArrayList<>();
            var missing = GalleryPack.build(List.of(), List.of(new GalleryPack.Input("fixture:door#qempty")),
                    new TreeMap<>(), warnings);
            expect(failures, missing.isEmpty() && !warnings.isEmpty(),
                    "native empty: missing capture never becomes an observed no-draw");
        } finally {
            GalleryPack.setQuadDir(null);
            GalleryPack.resetModelScales();
            deleteRecursively(root);
        }
    }

    /** 14-e330 THE ZERO-AREA HYGIENE (the slice-24 P3, the e330 census): the
     * captured zero-thickness boxes' degenerate quads (the Newell normal is
     * the zero vector — 15,968 of the 755,286 seed rows measured) must
     * materialize into NOTHING: the quad path skips the rows at the parse
     * loop, the OBJ/composite path drops the cells at Cell construction — no
     * wrapper ships a dead {@code from == to} rect again. */
    private static void zeroAreaHygieneSelftest(List<String> failures) throws IOException {
        ObjMesh.resetBaker();
        // the OBJ/composite path: materialize() removes the degenerate cell
        JsonArray elements = JsonParser.parseString("""
                [{"_cimPoly":{"tex":"#q0","p":[[0,0,0],[0,0,0],[8,0,0],[8,0,0]],
                  "uv":[[0,0],[1,0],[2,0],[3,0]]}},
                 {"_cimPoly":{"tex":"#q0","p":[[0,0,0],[16,0,0],[16,16,0],[0,16,0]],
                  "uv":[[0,0],[16,0],[16,16],[0,16]]}}]
                """).getAsJsonArray();
        Map<String, String> textures = new TreeMap<>(Map.of("q0", "minecraft:block/oak_planks"));
        TreeMap<String, byte[]> entries = new TreeMap<>();
        List<String> warnings = new ArrayList<>();
        ObjMesh.materialize(elements, textures, sprite -> f2vSelftestPng(16, 16),
                "c-imagine", entries, warnings);
        expect(failures, elements.size() == 1,
                "zero-area hygiene: a degenerate POLY cell is dropped at construction");
        expect(failures, warnings.stream().anyMatch(w -> w.contains("zero-area capture quads")),
                "zero-area hygiene: the drop lands a counted warning");
        JsonArray from = elements.get(0).getAsJsonObject().getAsJsonArray("from");
        JsonArray to = elements.get(0).getAsJsonObject().getAsJsonArray("to");
        boolean collapsed = false;
        for (int a = 0; a < 3; a++) {
            collapsed |= from.get(a).getAsDouble() == to.get(a).getAsDouble();
        }
        expect(failures, !collapsed, "zero-area hygiene: the surviving cell has real extents");

        // the quad path: the parse loop skips the degenerate rows before any
        // element grows — the wrapper carries only the real board quad
        Path root = Files.createTempDirectory("f2v-zero-area");
        try {
            GalleryPack.setQuadDir(root);
            String hash = "46a5acc06894789c";
            Files.createDirectories(root.resolve("textures"));
            Files.write(root.resolve("textures").resolve(hash + ".png"), f2vSelftestPng(16, 16));
            // one real board quad + two degenerate line quads (p0 == p1 and
            // p2 == p3 — the measured zero-thickness chain boxes' edge
            // faces), the full 42-col capture shape
            String board = zeroAreaRow("~" + hash,
                    new double[][]{{0, 10, 8, 0, 0}, {16, 10, 8, 16, 0},
                            {16, 16, 8, 16, 16}, {0, 16, 8, 0, 16}});
            String line1 = zeroAreaRow("~" + hash,
                    new double[][]{{14, 10, 9, 0, 0}, {14, 10, 9, 1, 0},
                            {14, 16, 9, 1, 6}, {14, 16, 9, 0, 6}});
            String line2 = zeroAreaRow("~" + hash,
                    new double[][]{{11, 16, 7, 0, 0}, {11, 16, 7, 0, 1},
                            {11, 10, 7, 0, 7}, {11, 10, 7, 0, 6}});
            Files.writeString(root.resolve("signmesh.tsv"), "# cimscene native mesh v1\n"
                    + board + "\n" + line1 + "\n" + line2 + "\n");
            GalleryPack.resetModelScales();
            TreeMap<String, byte[]> packEntries = new TreeMap<>();
            List<String> packWarnings = new ArrayList<>();
            var rows = GalleryPack.build(List.of(), List.of(new GalleryPack.Input(
                    "fixture:sign#qsignmesh")), packEntries, packWarnings);
            expect(failures, rows.size() == 1, "zero-area hygiene: the mesh row resolves");
            byte[] bytes = packEntries.get("assets/c-imagine/models/gallery/g0.json");
            expect(failures, bytes != null, "zero-area hygiene: the wrapper is emitted");
            if (bytes != null) {
                JsonObject model = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8))
                        .getAsJsonObject();
                JsonArray els = model.getAsJsonArray("elements");
                int dead = 0;
                for (var e : els) {
                    JsonObject el = e.getAsJsonObject();
                    JsonArray f = el.getAsJsonArray("from");
                    JsonArray t = el.getAsJsonArray("to");
                    for (int a = 0; a < 3; a++) {
                        dead |= f.get(a).getAsDouble() == t.get(a).getAsDouble() ? 1 : 0;
                    }
                }
                expect(failures, dead == 0,
                        "zero-area hygiene: no from == to rect ships in the wrapper");
                expect(failures, els.size() == 1,
                        "zero-area hygiene: only the real board quad survives (got " + els.size() + ")");
            }
        } finally {
            GalleryPack.setQuadDir(null);
            GalleryPack.resetModelScales();
            ObjMesh.resetBaker();
            deleteRecursively(root);
        }
    }

    /** 15-e34 THE DEGENERATE-PLANE BOXIFY's own fixture (the funnel-slot
     * battery's fix law, the crop witness's verdict): the INTERIOR
     * perpendicular class (x/y-const flat rects strictly inside the mesh
     * bbox) expands to the measured box construction, the front-parallel
     * class (z-const) and the BOUNDARY planes (the mesh's own skin — the
     * wall-floor class) ride verbatim, the columns byte-copy, the pass is
     * deterministic, the receipt rides the warnings. */
    private static void deplaneBoxifySelftest(List<String> failures) {
        // the mesh: a z-const front panel (16x6 at z=8), an x-const interior
        // plane (at x=4, spanning y 2..10 x z 3..13), a y-const interior
        // plane (at y=8, spanning x 1..15 x z 2..14), an x-const BOUNDARY
        // plane (at x=0 — the mesh's own skin, the wall-floor class), a
        // z-const back sliver.
        String front = zeroAreaRow("test:panel",
                new double[][]{{0, 0, 8, 0, 0}, {16, 0, 8, 16, 0},
                        {16, 6, 8, 16, 6}, {0, 6, 8, 0, 6}});
        String xPlane = zeroAreaRow("test:wall",
                new double[][]{{4, 2, 13, 8, 4}, {4, 2, 3, 8, 14},
                        {4, 10, 3, 0, 14}, {4, 10, 13, 0, 4}});
        String yPlane = zeroAreaRow("test:ledge",
                new double[][]{{1, 8, 2, 2, 6}, {15, 8, 2, 16, 6},
                        {15, 8, 14, 16, 0}, {1, 8, 14, 2, 0}});
        String boundary = zeroAreaRow("test:skirt",
                new double[][]{{0, 1, 14, 4, 8}, {0, 1, 8, 4, 14},
                        {0, 7, 8, 10, 14}, {0, 7, 14, 10, 8}});
        String back = zeroAreaRow("test:panel",
                new double[][]{{2, 2, 16, 0, 0}, {14, 2, 16, 12, 0},
                        {14, 5, 16, 12, 3}, {2, 5, 16, 0, 3}});
        List<String> mesh = List.of("# cimscene native mesh v1", front, xPlane, yPlane, boundary, back);
        List<String> warnings = new ArrayList<>();
        List<String> out = GalleryPack.boxifyZeroPlanes("fixture:deplane#qmesh", mesh, warnings);
        // the row algebra: the comment verbatim, front verbatim, xPlane -> 6,
        // yPlane -> 6, boundary VERBATIM (the mesh's own skin), back
        // verbatim = 1+1+6+6+1+1
        expect(failures, out.size() == 16,
                "deplane: 1+1+6+6+1+1 rows expected, got " + out.size());
        expect(failures, out.get(0).equals(mesh.get(0)),
                "deplane: the comment row rides verbatim");
        expect(failures, out.get(1).equals(mesh.get(1)),
                "deplane: the front-parallel panel rides byte-identical");
        expect(failures, out.contains(mesh.get(4)),
                "deplane: the boundary plane (the mesh's own skin) rides verbatim");
        expect(failures, out.get(out.size() - 1).equals(mesh.get(5)),
                "deplane: the back-parallel sliver rides byte-identical");
        expect(failures, warnings.stream().anyMatch(w -> w.startsWith("deplane fixture:deplane#qmesh")),
                "deplane: the receipt rides the warnings");
        // the box rows: every row keeps its arity; each plane's SIX rows
        // aggregate to the box's own bbox (a single face is a flat rect —
        // the box's spans live in the group, not the row)
        Map<String, double[][]> groups = new TreeMap<>();
        int boxRows = 0;
        for (String r : out) {
            String[] c = r.split("\t", -1);
            if (c.length < 23) {
                continue; // the comment row and other short rows ride verbatim
            }
            expect(failures, c.length == 42, "deplane: the box rows keep the 42-col shape");
            if (!c[0].equals("test:wall") && !c[0].equals("test:ledge")) {
                continue;
            }
            boxRows++;
            double[][] lh = groups.computeIfAbsent(c[0], k -> new double[][]{
                    {Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE},
                    {-Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE}});
            for (int i = 0; i < 4; i++) {
                for (int k = 0; k < 3; k++) {
                    double v = Double.parseDouble(c[3 + i * 5 + k]);
                    lh[0][k] = Math.min(lh[0][k], v);
                    lh[1][k] = Math.max(lh[1][k], v);
                }
            }
        }
        expect(failures, boxRows == 12,
                "deplane: 2 interior planes x 6 box rows ride, got " + boxRows);
        double[][] wall = groups.get("test:wall");
        expect(failures, wall != null
                        && Math.abs((wall[1][0] - wall[0][0]) - 0.02) < 1e-6
                        && Math.abs(wall[0][0] - 3.99) < 1e-6,
                "deplane: the interior x-plane's box centers on the plane at the slab depth 0.02 (the e38 live law)");
        expect(failures, wall != null
                        && Math.abs(wall[0][1] - 2) < 1e-6 && Math.abs(wall[1][1] - 10) < 1e-6,
                "deplane: the box keeps the plane's own y span");
        expect(failures, wall != null
                        && Math.abs(wall[0][2] - 3) < 1e-6 && Math.abs(wall[1][2] - 13) < 1e-6,
                "deplane: the box keeps the plane's own z span");
        double[][] ledge = groups.get("test:ledge");
        expect(failures, ledge != null
                        && Math.abs((ledge[1][1] - ledge[0][1]) - 0.02) < 1e-6
                        && Math.abs(ledge[0][1] - 7.99) < 1e-6,
                "deplane: the interior y-plane's box centers on the plane at the slab depth 0.02 (the e38 live law)");
        expect(failures, ledge != null
                        && Math.abs(ledge[0][0] - 1) < 1e-6 && Math.abs(ledge[1][0] - 15) < 1e-6,
                "deplane: the ledge's box keeps its own x span");
        // SINGLE-PASS semantics: the transform consumes the CAPTURED mesh
        // (the emitter never rides its own output) — a re-pass over the
        // output would re-expand the boxes' own flat faces; the fixture
        // receipts that shape honestly instead of asserting a fixed point.
        List<String> twice = GalleryPack.boxifyZeroPlanes("fixture:deplane#qmesh", out, new ArrayList<>());
        expect(failures, twice.size() > out.size(),
                "deplane: a second pass re-expands the boxes' own faces (the single-pass law's receipt)");
        expect(failures, GalleryPack.boxifyZeroPlanes("fixture:deplane#qmesh", mesh, new ArrayList<>()).equals(out),
                "deplane: the pass is deterministic on the captured mesh");
    }

    /**
     * 15-e43 THE LIGHT-RATIO BAKE (the e42 receipt's lever): a funnel
     * state's mesh mixing a (0,14) dominant row with a (0,15) brighter row
     * bakes the ratio into the brighter row's tint-bake sibling — the
     * row's faces rebind to the sibling (the sprite path swaps to the
     * _cimtint_l<factor> name), the (0,14) rows ride raw, and the non-
     * funnel scope rides raw too (the stateKey law).
     */
    /**
     * 15-e61 THE PER-VERTEX LIGHT GRADIENT (the e60 pre-registration's leg b
     * — the dig's REAL rebuild residual, the light axis). Four legs:
     * (1) the BAKE MACHINERY — gradientPng's barycentric law read at the
     * byte level (a 4x4 sprite, a full-tile window, the v-gradient factors
     * {1, 1, 0, 0}: the field is PLANAR, so every texel's factor is the
     * exact dyadic 1 - py/16 — rows 175/125/75/25 on the 200-gray sprite,
     * Math.round exact, alpha preserved; the second leg's checkerboard
     * factors {1, .5, 1, .5} pin the outside-the-window raw law and the
     * (0,2)-diagonal split); (2) the READER parse — the 48-col gradient
     * row synthesizes (the shape law widened; the 42-col rows byte-stable);
     * (3) the FLAG-OFF PARKING — the same mesh rides RAW (no _cimtint_g
     * sibling anywhere; the 14-e19 uniform clamp tint is the only law that
     * fires — the render-neutral receipt); (4) the FLAG-ON WIRING — the
     * flip receipts the live path (the sibling hosts, the element rebinds,
     * the uniform tint stays null — the bake owns the brightness, never a
     * double multiply). The flag restores in finally — the parking stays
     * parked for production.
     */
    private static void lightGradientSelftest(List<String> failures) throws IOException {
        Path root = Files.createTempDirectory("f2v-light-grad");
        try {
            // the sprite: 4x4, uniform 200 gray, alpha 255
            var image = new java.awt.image.BufferedImage(4, 4, java.awt.image.BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < 4; y++) {
                for (int x = 0; x < 4; x++) image.setRGB(x, y, 0xFFC8C8C8);
            }
            var png = new java.io.ByteArrayOutputStream();
            javax.imageio.ImageIO.write(image, "png", png);
            byte[] src = png.toByteArray();

            // LEG 1a: the planar v-gradient — dyadic-exact rows
            byte[] baked = GalleryPack.gradientPng(src, new double[]{1.0, 1.0, 0.0, 0.0},
                    new double[][]{{0, 0}, {16, 0}, {16, 16}, {0, 16}});
            var out = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(baked));
            int[] expectRows = {175, 125, 75, 25};
            for (int y = 0; y < 4; y++) {
                for (int x = 0; x < 4; x++) {
                    int argb = out.getRGB(x, y);
                    expect(failures, ((argb >>> 24) & 0xFF) == 255
                                    && (argb & 0xFF) == expectRows[y]
                                    && ((argb >>> 8) & 0xFF) == expectRows[y]
                                    && ((argb >>> 16) & 0xFF) == expectRows[y],
                            "light gradient: row " + y + " multiplies by the exact dyadic factor "
                                    + expectRows[y] + " (got " + (argb & 0xFF) + ")");
                }
            }
            // LEG 1b: the checkerboard — the diagonal split (v0/v2 = 1.0 ride
            // the (0,2) diagonal: every diagonal texel stays 200; the
            // anti-diagonal extremes interpolate to 0.625 -> 125; the
            // mid-texels ride the per-triangle planes -> 175)
            byte[] baked2 = GalleryPack.gradientPng(src, new double[]{1.0, 0.5, 1.0, 0.5},
                    new double[][]{{0, 0}, {16, 0}, {16, 16}, {0, 16}});
            var out2 = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(baked2));
            expect(failures, (out2.getRGB(0, 0) & 0xFF) == 200 && (out2.getRGB(3, 3) & 0xFF) == 200,
                    "light gradient: the (0,2)-diagonal texels stay at the corner factors' shared plane");
            expect(failures, (out2.getRGB(3, 0) & 0xFF) == 125 && (out2.getRGB(0, 3) & 0xFF) == 125,
                    "light gradient: the anti-diagonal extremes interpolate 1.0 -> 0.5 -> 1.0");
            expect(failures, (out2.getRGB(1, 0) & 0xFF) == 175,
                    "light gradient: the mid texels ride the (0,1,2)/(0,2,3) triangle planes");
            // LEG 1c: a SUB-WINDOW quad — texels outside the uv polygon byte-ride
            // (window v 0..8, factors {1,1,0,0}: the covered rows bake 150/50,
            // the uncovered rows stay 200)
            byte[] baked3 = GalleryPack.gradientPng(src, new double[]{1.0, 1.0, 0.0, 0.0},
                    new double[][]{{0, 0}, {16, 0}, {16, 8}, {0, 8}});
            var out3 = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(baked3));
            expect(failures, (out3.getRGB(0, 0) & 0xFF) == 150 && (out3.getRGB(3, 1) & 0xFF) == 50,
                    "light gradient: the half-window's covered rows bake (150/50)");
            expect(failures, (out3.getRGB(0, 2) & 0xFF) == 200 && (out3.getRGB(3, 3) & 0xFF) == 200,
                    "light gradient: the texels outside the window byte-ride raw");

            // LEGS 2-4: the mesh loop. The mesh: two flat (0,14) rows (the
            // dominant pin, weight 3 with the gradient row's vertex-0 pair)
            // + one 48-col gradient row: vertex 0 = (0,14) (the pin — the
            // meshConstant law keeps the 14-da tint OFF, the exclusivity
            // law's own receipt), vertices 1..3 = (0,15) (the bright edge).
            // The receipt spelling rides the e62 SCOPE law (the fixture's
            // own stateKey — the lightRatioScope funnel-anchor precedent;
            // the bake's pin rides the census, the scope names the family).
            String gDom1 = lightPinnedRow(zeroAreaRow("fixture:block/grad", new double[][]{
                    {0, 0, 8, 0, 0}, {16, 0, 8, 16, 0}, {16, 6, 8, 16, 6}, {0, 6, 8, 0, 6}}), 0, 14);
            String gDom2 = lightPinnedRow(zeroAreaRow("fixture:block/grad", new double[][]{
                    {0, 7, 12, 0, 0}, {16, 7, 12, 16, 0}, {16, 13, 12, 16, 6}, {0, 13, 12, 0, 6}}), 0, 14);
            String gGrad = lightPinnedRow(zeroAreaRow("fixture:block/grad", new double[][]{
                    {0, 14, 3, 0, 0}, {16, 14, 3, 16, 0}, {16, 20, 3, 16, 6}, {0, 20, 3, 0, 6}}), 0, 14)
                    + "\t0\t15\t0\t15\t0\t15";
            Path jar = root.resolve("fixture.jar");
            writeJar(jar, new TreeMap<>(Map.of(
                    "assets/fixture/textures/block/grad.png", png.toByteArray())));
            var stateKey = "test:gradblock";
            // LEG 2: the 48-col row PARSES (the shape law widened)
            ObjMesh.resetBaker();
            GalleryPack.resetJarCache();
            GalleryPack.resetModelScales();
            GalleryPack.setQuadDir(root);
            Files.write(root.resolve("gradmesh.tsv"),
                    String.join("\n", List.of("# cimscene native mesh v1", gDom1, gDom2, gGrad))
                            .getBytes(StandardCharsets.UTF_8));
            TreeMap<String, byte[]> entries = new TreeMap<>();
            List<String> warnings = new ArrayList<>();
            String ref = GalleryPack.synthesizeQuadModel(List.of(jar),
                    "gradmesh", "assets/c-imagine/models/gallery/lg.json", "c-imagine:gallery/lg",
                    entries, warnings, true, java.util.Collections.<String, double[]>emptyMap(),
                    stateKey, 0, new int[3], java.util.Collections.<String, double[]>emptyMap(), null, null);
            expect(failures, ref != null, "light gradient: the 48-col mesh synthesizes (the reader parse)");
            // LEG 3: the flag-OFF parking — no _cimtint_g sibling anywhere
            boolean anyGradOff = false;
            for (var texE : entries.entrySet()) {
                if (new String(texE.getValue(), StandardCharsets.UTF_8).contains("_cimtint_g")
                        || texE.getKey().contains("_cimtint_g")) {
                    anyGradOff = true;
                }
            }
            expect(failures, !anyGradOff,
                    "light gradient: the parked flag rides RAW (the render-neutral receipt)");
            // LEG 4: the flag-ON wiring — flip, receipt, restore
            GalleryPack.LIGHT_GRADIENT_LIVE = true;
            try {
                ObjMesh.resetBaker();
                GalleryPack.resetJarCache();
                GalleryPack.resetModelScales();
                TreeMap<String, byte[]> entriesOn = new TreeMap<>();
                List<String> warningsOn = new ArrayList<>();
                String refOn = GalleryPack.synthesizeQuadModel(
                        List.of(jar),
                        "gradmesh", "assets/c-imagine/models/gallery/lg2.json", "c-imagine:gallery/lg2",
                        entriesOn, warningsOn, true, java.util.Collections.<String, double[]>emptyMap(),
                        stateKey, 0, new int[3], java.util.Collections.<String, double[]>emptyMap(), null, null);
                expect(failures, refOn != null, "light gradient: the flag-on mesh synthesizes");
                JsonObject modelOn = JsonParser.parseString(new String(
                        entriesOn.get("assets/c-imagine/models/gallery/lg2.json"), StandardCharsets.UTF_8))
                        .getAsJsonObject();
                int gradSiblings = 0;
                boolean gradRebound = false;
                for (var texE : modelOn.getAsJsonObject("textures").entrySet()) {
                    if (texE.getValue().getAsString().contains("_cimtint_g")) {
                        gradSiblings++;
                    }
                }
                for (int i = 0; i < modelOn.getAsJsonArray("elements").size(); i++) {
                    JsonObject el = modelOn.getAsJsonArray("elements").get(i).getAsJsonObject();
                    String texRef = el.getAsJsonObject("faces").getAsJsonObject("south")
                            .get("texture").getAsString();
                    if (texRef.startsWith("#g")) {
                        gradRebound = true;
                        expect(failures, modelOn.getAsJsonObject("textures")
                                        .get(texRef.substring(1)).getAsString().contains("_cimtint_g"),
                                "light gradient: the rebound key hosts the _cimtint_g sibling");
                    }
                }
                expect(failures, gradSiblings == 1,
                        "light gradient: exactly one gradient sibling hosts (the baked row)");
                expect(failures, gradRebound,
                        "light gradient: the gradient row's faces rebind to the baked sibling");
                // the bake's own bytes: the sibling's window rows ride the
                // planar law (the mesh row's window v 14..20 over the row's
                // uv corners (0,0)..(0,6) — the factors {15/14, 1, 1, 1})
                boolean gradBakedBytes = false;
                for (var eK : entriesOn.entrySet()) {
                    if (eK.getKey().contains("_cimtint_g") && eK.getKey().endsWith(".png")) {
                        var img = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(eK.getValue()));
                        // the row's window: u 0..16, v 0..6 across the sprite;
                        // the bright corners (15/14 = 1.0714) at vertices 1..3,
                        // the raw 1.0 corner at vertex 0: the barycentric read
                        // (0,0) -> 1.02381 -> 205, (3,0) -> 1.0625 -> 213, the
                        // bottom row rides the (0,15) edge -> 214
                        int c00 = img.getRGB(0, 0) & 0xFF;
                        int c30 = img.getRGB(3, 0) & 0xFF;
                        int c01 = img.getRGB(0, 1) & 0xFF;
                        gradBakedBytes = c00 != 200;
                        expect(failures, Math.abs(c00 - 205) <= 1,
                                "light gradient: the (0,0) texel rides the raw 1.0 corner plane (got "
                                        + c00 + ")");
                        expect(failures, Math.abs(c30 - 213) <= 1 && Math.abs(c01 - 214) <= 1,
                                "light gradient: the bright-edge texels interpolate the 15/14 ratio (got "
                                        + c30 + "/" + c01 + ")");
                    }
                }
                expect(failures, gradBakedBytes,
                        "light gradient: the sibling's texels carry the interpolated factors");
            } finally {
                GalleryPack.LIGHT_GRADIENT_LIVE = false;
            }
            // LEG 5: the SCOPE's negative control (15-e62) — the flag ON and
            // a stateKey the dig's census did NOT name: the mesh rides RAW
            // (no _cimtint_g sibling anywhere — the blast radius stays the
            // measured leaders, the e47 wrong-surface lesson's own law).
            GalleryPack.LIGHT_GRADIENT_LIVE = true;
            try {
                ObjMesh.resetBaker();
                GalleryPack.resetJarCache();
                GalleryPack.resetModelScales();
                TreeMap<String, byte[]> entriesNeg = new TreeMap<>();
                String refNeg = GalleryPack.synthesizeQuadModel(
                        List.of(jar),
                        "gradmesh", "assets/c-imagine/models/gallery/lg4.json", "c-imagine:gallery/lg4",
                        entriesNeg, new ArrayList<>(), true,
                        java.util.Collections.<String, double[]>emptyMap(),
                        "test:noscope", 0, new int[3],
                        java.util.Collections.<String, double[]>emptyMap(), null, null);
                expect(failures, refNeg != null,
                        "light gradient: the non-scoped mesh synthesizes (the parse is scope-blind)");
                boolean anyGradNeg = false;
                for (var texE : entriesNeg.entrySet()) {
                    if (new String(texE.getValue(), StandardCharsets.UTF_8).contains("_cimtint_g")
                            || texE.getKey().contains("_cimtint_g")) {
                        anyGradNeg = true;
                    }
                }
                expect(failures, !anyGradNeg,
                        "light gradient: the non-scoped family rides RAW even flag-on (the scope's own receipt)");
            } finally {
                GalleryPack.LIGHT_GRADIENT_LIVE = false;
            }
            // the flat 42-col rows stay byte-stable (the reader's regression
            // receipt): the same mesh without the gradient row builds the
            // same element count the pre-e61 law produced
            Files.write(root.resolve("flatmesh.tsv"),
                    String.join("\n", List.of("# cimscene native mesh v1", gDom1, gDom2))
                            .getBytes(StandardCharsets.UTF_8));
            ObjMesh.resetBaker();
            GalleryPack.resetJarCache();
            GalleryPack.resetModelScales();
            TreeMap<String, byte[]> entriesFlat = new TreeMap<>();
            String refFlat = GalleryPack.synthesizeQuadModel(
                    List.of(jar),
                    "flatmesh", "assets/c-imagine/models/gallery/lg3.json", "c-imagine:gallery/lg3",
                    entriesFlat, new ArrayList<>(), true, java.util.Collections.<String, double[]>emptyMap(),
                    stateKey, 0, new int[3], java.util.Collections.<String, double[]>emptyMap(), null, null);
            expect(failures, refFlat != null, "light gradient: the flat 42-col mesh synthesizes");
            JsonObject modelFlat = JsonParser.parseString(new String(
                    entriesFlat.get("assets/c-imagine/models/gallery/lg3.json"), StandardCharsets.UTF_8))
                    .getAsJsonObject();
            expect(failures, modelFlat.getAsJsonArray("elements").size() == 2,
                    "light gradient: the flat mesh rides two elements (the shape law unchanged)");
        } finally {
            GalleryPack.setQuadDir(null);
            GalleryPack.resetModelScales();
            ObjMesh.resetBaker();
            deleteRecursively(root);
        }
    }

    private static void lightRatioBakeSelftest(List<String> failures) throws IOException {
        Path root = Files.createTempDirectory("f2v-light-bake");
        String hash = "0123456789abcdef";
        try {
            Path quads = root.resolve("quads");
            Files.createDirectories(quads);
            GalleryPack.setQuadDir(quads);
            // a (0,14) row + a (0,15) row: the mesh's dominant pin = (0,14)
            // (the census law's own tie), the (0,15) row's ratio 15/14 =
            // 1.0714 — the bake's own input
            String dim = zeroAreaRow("test:plate", new double[][]{
                    {0, 0, 8, 0, 0}, {16, 0, 8, 16, 0}, {16, 6, 8, 16, 6}, {0, 6, 8, 0, 6}});
            String dimRow = dim.substring(0, dim.length() - 2) + "14";  // the tail (0,15) -> (0,14)
            String brightRow = zeroAreaRow("test:plate", new double[][]{
                    {0, 7, 12, 0, 0}, {16, 7, 12, 16, 0}, {16, 13, 12, 16, 6}, {0, 13, 12, 0, 6}});
            // the bright row rides its own (0,15) tail (zeroAreaRow's own)
            List<String> mesh = List.of("# cimscene native mesh v1", dimRow, brightRow);
            Files.write(quads.resolve(hash + ".tsv"), String.join("\n", mesh).getBytes(StandardCharsets.UTF_8));
            List<String> warnings = new ArrayList<>();
            TreeMap<String, byte[]> entries = new TreeMap<>();
            String ref = GalleryPack.synthesizeQuadModel(java.util.Collections.<java.nio.file.Path>emptyList(), hash,
                    "assets/c-imagine/models/gallery/lb.json", "c-imagine:gallery/lb",
                    entries, warnings, true, java.util.Collections.<String, double[]>emptyMap(), "create:brass_belt_funnel[facing=north]", 0,
                    new int[3], java.util.Collections.<String, double[]>emptyMap(), null, null);
            expect(failures, ref != null, "light bake: the funnel mesh synthesizes");
            JsonObject model = JsonParser.parseString(
                    new String(entries.get("assets/c-imagine/models/gallery/lb.json"), StandardCharsets.UTF_8))
                    .getAsJsonObject();
            JsonObject textures = model.getAsJsonObject("textures");
            // the naming law: the element's texture ref rides the model's
            // OWN key ("#l0" — the lightBakeKey), the hosted PATH (the
            // value) carries the _cimtint_l sibling name
            boolean brightRebound = false;
            boolean dimRaw = false;
            int bakedSiblings = 0;
            for (var texE : textures.entrySet()) {
                if (texE.getValue().getAsString().contains("_cimtint_l")) {
                    bakedSiblings++;
                }
            }
            JsonArray elements = model.getAsJsonArray("elements");
            expect(failures, elements.size() == 2, "light bake: the two rows ride two elements");
            for (int i = 0; i < elements.size(); i++) {
                JsonObject el = elements.get(i).getAsJsonObject();
                String texRef = el.getAsJsonObject("faces").getAsJsonObject("south")
                        .get("texture").getAsString();
                if (texRef.startsWith("#l")) {
                    brightRebound = true;
                    String bakedPath = textures.get(texRef.substring(1)).getAsString();
                    expect(failures, bakedPath.contains("_cimtint_l"),
                            "light bake: the sibling hosts under the _l name");
                } else if (texRef.startsWith("#q")) {
                    dimRaw = true;
                }
            }
            expect(failures, bakedSiblings == 1, "light bake: exactly one baked sibling hosted");
            expect(failures, brightRebound, "light bake: the (0,15) row's faces rebind to the baked sibling");
            expect(failures, dimRaw, "light bake: the (0,14) row rides raw");
            // the scope law: the SAME mesh under a non-funnel state rides raw
            TreeMap<String, byte[]> entries2 = new TreeMap<>();
            String ref2 = GalleryPack.synthesizeQuadModel(java.util.Collections.<java.nio.file.Path>emptyList(), hash,
                    "assets/c-imagine/models/gallery/lb2.json", "c-imagine:gallery/lb2",
                    entries2, warnings, true, java.util.Collections.<String, double[]>emptyMap(), "minecraft:stone", 0,
                    new int[3], java.util.Collections.<String, double[]>emptyMap(), null, null);
            expect(failures, ref2 != null, "light bake: the non-funnel mesh synthesizes");
            JsonObject model2 = JsonParser.parseString(
                    new String(entries2.get("assets/c-imagine/models/gallery/lb2.json"), StandardCharsets.UTF_8))
                    .getAsJsonObject();
            boolean anyBaked = false;
            for (String tex : model2.getAsJsonObject("textures").keySet()) {
                if (tex.contains("_cimtint_l")) {
                    anyBaked = true;
                }
            }
            expect(failures, !anyBaked, "light bake: the non-funnel scope rides raw (the stateKey law)");
            // 15-e60 THE BARNACLES WIDENING (the dig's measured family): the
            // 25 minority-pin reference rows are ALL biomesoplenty:barnacles
            // — the multi-pin mesh law: the dim minorities ride the SAME
            // meshes as the bright ones (the dig: {'0/15': 132, '0/14': 12}
            // and {'1/15': 17, '2/15': 118, '3/15': 9}). MESH A = the dig's
            // first shape scaled 2:1 — the dominant (0,15) rows ride raw in
            // the wrapper, the dim (0,14) minority replays its 14/15 ratio
            // through the 14-e19 dim bake (the unlit child's _cimtint_l
            // + eeeeee sibling).
            String unlitDimRow = unlitFlagsRow(dimRow);
            List<String> meshA = List.of("# cimscene native mesh v1",
                    zeroAreaRow("test:plate", new double[][]{
                            {0, 0, 8, 0, 0}, {16, 0, 8, 16, 0}, {16, 6, 8, 16, 6}, {0, 6, 8, 0, 6}}),
                    zeroAreaRow("test:plate", new double[][]{
                            {0, 7, 12, 0, 0}, {16, 7, 12, 16, 0}, {16, 13, 12, 16, 6}, {0, 13, 12, 0, 6}}),
                    unlitDimRow);
            Files.write(quads.resolve((hash + "a") + ".tsv"),
                    String.join("\n", meshA).getBytes(StandardCharsets.UTF_8));
            TreeMap<String, byte[]> entriesA = new TreeMap<>();
            List<String> warningsA = new ArrayList<>();
            String refA = GalleryPack.synthesizeQuadModel(java.util.Collections.<java.nio.file.Path>emptyList(), hash + "a",
                    "assets/c-imagine/models/gallery/lbA.json", "c-imagine:gallery/lbA",
                    entriesA, warningsA, true, java.util.Collections.<String, double[]>emptyMap(),
                    "biomesoplenty:barnacles[down=true,east=false,north=false,south=true,up=false,waterlogged=false,west=false]", 0,
                    new int[3], java.util.Collections.<String, double[]>emptyMap(), null, null);
            expect(failures, refA != null, "light bake: the barnacles mesh A synthesizes");
            JsonObject modelA = JsonParser.parseString(
                    new String(entriesA.get("assets/c-imagine/models/gallery/lbA.json"), StandardCharsets.UTF_8))
                    .getAsJsonObject();
            boolean anyBakedA = false;
            for (String tex : modelA.getAsJsonObject("textures").keySet()) {
                if (tex.contains("_cimtint_l")) {
                    anyBakedA = true;
                }
            }
            expect(failures, !anyBakedA,
                    "light bake: the barnacles mesh A keeps the wrapper raw (no bright minority, the dig's {'0/15': 132, '0/14': 12})");
            boolean dimSiblingA = false;
            for (var eA : entriesA.entrySet()) {
                if (eA.getKey().contains("/gallery/unlit/")
                        && new String(eA.getValue(), StandardCharsets.UTF_8).contains("_cimtint_leeeeee")) {
                    dimSiblingA = true;
                }
            }
            expect(failures, dimSiblingA,
                    "light bake: the barnacles dim (0,14) minority bakes its 14/15 ratio into the unlit child");
            // MESH B = the dig's second shape scaled 17/118/9 -> 1/2/1: the
            // bright (3,15) minority rebids to the e43 wrapper sibling (the
            // 18/17 ratio x128 -> 0x88), the dim (1,15) minority bakes its
            // 16/17 ratio into the unlit child (f0f0f0), the dominant
            // (2,15) rows ride raw.
            String bDim = lightPinnedRow(unlitPinnedRow("test:plate", new double[][]{
                    {0, 0, 8, 0, 0}, {16, 0, 8, 16, 0}, {16, 6, 8, 16, 6}, {0, 6, 8, 0, 6}}), 1, 15);
            String bDom1 = lightPinnedRow(zeroAreaRow("test:plate", new double[][]{
                    {0, 7, 12, 0, 0}, {16, 7, 12, 16, 0}, {16, 13, 12, 16, 6}, {0, 13, 12, 0, 6}}), 2, 15);
            String bDom2 = lightPinnedRow(zeroAreaRow("test:plate", new double[][]{
                    {0, 14, 3, 0, 0}, {16, 14, 3, 16, 0}, {16, 20, 3, 16, 6}, {0, 20, 3, 0, 6}}), 2, 15);
            String bBright = lightPinnedRow(zeroAreaRow("test:plate", new double[][]{
                    {0, 21, 9, 0, 0}, {16, 21, 9, 16, 0}, {16, 27, 9, 16, 6}, {0, 27, 9, 0, 6}}), 3, 15);
            List<String> meshB = List.of("# cimscene native mesh v1", bDim, bDom1, bDom2, bBright);
            Files.write(quads.resolve((hash + "b") + ".tsv"),
                    String.join("\n", meshB).getBytes(StandardCharsets.UTF_8));
            TreeMap<String, byte[]> entriesB = new TreeMap<>();
            List<String> warningsB = new ArrayList<>();
            String refB = GalleryPack.synthesizeQuadModel(java.util.Collections.<java.nio.file.Path>emptyList(), hash + "b",
                    "assets/c-imagine/models/gallery/lbB.json", "c-imagine:gallery/lbB",
                    entriesB, warningsB, true, java.util.Collections.<String, double[]>emptyMap(),
                    "biomesoplenty:barnacles[down=false,east=true,north=false,south=true,up=true,waterlogged=false,west=false]", 0,
                    new int[3], java.util.Collections.<String, double[]>emptyMap(), null, null);
            expect(failures, refB != null, "light bake: the barnacles mesh B synthesizes");
            JsonObject modelB = JsonParser.parseString(
                    new String(entriesB.get("assets/c-imagine/models/gallery/lbB.json"), StandardCharsets.UTF_8))
                    .getAsJsonObject();
            boolean brightSiblingB = false;
            // the naming law: the KEY rides the model's own ("l4"), the
            // VALUE hosts the suffixed sibling path — the scan reads values
            for (var texE : modelB.getAsJsonObject("textures").entrySet()) {
                if (texE.getValue().getAsString().contains("_cimtint_l88")) {
                    brightSiblingB = true;
                }
            }
            expect(failures, brightSiblingB,
                    "light bake: the barnacles bright (3,15) minority bakes its 18/17 ratio into the wrapper sibling");
            int qRidesB = 0;
            int lRidesB = 0;
            JsonArray elementsB = modelB.getAsJsonArray("elements");
            for (int i = 0; i < elementsB.size(); i++) {
                String texRef = elementsB.get(i).getAsJsonObject().getAsJsonObject("faces")
                        .getAsJsonObject("south").get("texture").getAsString();
                if (texRef.startsWith("#q")) {
                    qRidesB++;
                } else if (texRef.startsWith("#l")) {
                    lRidesB++;
                }
            }
            expect(failures, qRidesB == 3 && lRidesB == 1,
                    "light bake: the barnacles mesh B keeps the dominant rows raw and rebids only the bright minority");
            boolean dimSiblingB = false;
            for (var eB : entriesB.entrySet()) {
                if (eB.getKey().contains("/gallery/unlit/")
                        && new String(eB.getValue(), StandardCharsets.UTF_8).contains("_cimtint_lf0f0f0")) {
                    dimSiblingB = true;
                }
            }
            expect(failures, dimSiblingB,
                    "light bake: the barnacles dim (1,15) minority bakes its 16/17 ratio into the unlit child");
        } finally {
            GalleryPack.setQuadDir(null);
        }
    }

    /** 15-e45 the fixture's own row builder: the 42-col colored capture
     * row (sprite, flags, 4 verts, 12 rgb, 4 alpha, material, light). */
    private static String cavityRow(String sprite, double[][] verts, double r, double g, double b,
                                    String lb, String ls) {
        StringBuilder sb = new StringBuilder(sprite).append("\t1\t-1");
        for (double[] v : verts) {
            sb.append("\t").append(v[0]).append("\t").append(v[1]).append("\t")
                    .append(v[2]).append("\t").append(v[3]).append("\t").append(v[4]);
        }
        for (int i = 0; i < 4; i++) {
            sb.append("\t").append(r).append("\t").append(g).append("\t").append(b);
        }
        for (int i = 0; i < 4; i++) {
            sb.append("\t1.000000");
        }
        return sb.append("\tcutout\t").append(lb).append("\t").append(ls).toString();
    }

    /** 15-e45 the fixture's own 23-col legacy row (no color/alpha tail). */
    private static String cavityLegacyRow(String sprite, double[][] verts) {
        StringBuilder sb = new StringBuilder(sprite).append("\t1\t-1");
        for (double[] v : verts) {
            sb.append("\t").append(v[0]).append("\t").append(v[1]).append("\t")
                    .append(v[2]).append("\t").append(v[3]).append("\t").append(v[4]);
        }
        return sb.toString();
    }

    /**
     * 15-e45 THE CAVITY-SHADE ROUTE'S ROW ALGEBRA (the dig's leg 5, the
     * shade axis' own fixture): the strict-interior (cavity) rows scale
     * their captured RGB columns by the measured per-channel factor; the
     * boundary rows (the mesh's own skin), the fullbright-art rows (the
     * mean at/over 0.995), the (15,15) light-tail rows and the legacy
     * 23-col rows ride byte-identical; the receipt rides the warnings;
     * the pass is deterministic and single-pass (a re-pass would
     * re-scale — the boxify law verbatim); the scope law reads on the
     * stateKey (the non-funnel and the funnelprobe keys ride raw).
     */
    private static void cavityShadeSelftest(List<String> failures) throws IOException {
        // the mesh: a boundary panel (x 0..16 — the mesh's own skin), a
        // strict-interior plate (x 4..12, y 2..5, z 10..13 — the cavity),
        // a fullbright interior row (the mean at the 0.995 line), a
        // (15,15) interior row, a legacy 23-col interior row (no color
        // tail — out of reach).
        String boundary = cavityRow("test:panel",
                new double[][]{{0, 0, 8, 0, 0}, {16, 0, 8, 16, 0},
                        {16, 6, 8, 16, 6}, {0, 6, 8, 0, 6}},
                0.6, 0.6, 0.6, "0", "14");
        String cavity = cavityRow("test:plate", new double[][]{
                {4, 2, 13, 0, 0}, {12, 2, 13, 8, 0}, {12, 5, 13, 8, 3}, {4, 5, 13, 0, 3}},
                0.6, 0.6, 0.6, "0", "14");
        String fullbright = cavityRow("test:art", new double[][]{
                {4, 6, 13, 0, 0}, {12, 6, 13, 8, 0}, {12, 9, 13, 8, 3}, {4, 9, 13, 0, 3}},
                1.0, 1.0, 1.0, "0", "14");
        String fullbrightTail = cavityRow("test:art2", new double[][]{
                {4, 10, 13, 0, 0}, {12, 10, 13, 8, 0}, {12, 12, 13, 8, 3}, {4, 12, 13, 0, 3}},
                0.6, 0.6, 0.6, "15", "15");
        String legacy = cavityLegacyRow("test:legacy", new double[][]{
                {4, 13, 14, 0, 0}, {12, 13, 14, 8, 0}, {12, 14, 14, 8, 3}, {4, 14, 14, 0, 3}});
        List<String> mesh = List.of("# cimscene native mesh v1",
                boundary, cavity, fullbright, fullbrightTail, legacy);
        List<String> warnings = new ArrayList<>();
        List<String> out = GalleryPack.cavityShadePlanes(
                "create:brass_belt_funnel[facing=north,powered=false]", mesh, warnings);
        expect(failures, out.size() == mesh.size(),
                "cavityshade: the row count rides (no expansion), got " + out.size());
        expect(failures, out.get(0).equals(mesh.get(0)),
                "cavityshade: the comment row rides verbatim");
        expect(failures, out.get(1).equals(mesh.get(1)),
                "cavityshade: the boundary panel (the mesh's own skin) rides byte-identical");
        // the cavity row: 0.6 * {0.347, 0.427, 0.687} = 0.2082/0.2562/0.4122
        String[] cc = out.get(2).split("\t", -1);
        expect(failures, cc.length == 42, "cavityshade: the cavity row keeps its arity");
        expect(failures, cc[23].equals("0.208") && cc[24].equals("0.256") && cc[25].equals("0.412"),
                "cavityshade: the cavity row's first vertex scales per channel, got "
                        + cc[23] + "/" + cc[24] + "/" + cc[25]);
        expect(failures, cc[32].equals("0.208") && cc[33].equals("0.256") && cc[34].equals("0.412"),
                "cavityshade: the last vertex's rgb scales too");
        expect(failures, cc[35].equals("1.000000") && cc[39].equals("cutout")
                        && cc[40].equals("0") && cc[41].equals("14"),
                "cavityshade: the alpha/material/light columns byte-ride");
        expect(failures, out.get(3).equals(mesh.get(3)),
                "cavityshade: the fullbright-art row (mean 1.0) rides byte-identical");
        expect(failures, out.get(4).equals(mesh.get(4)),
                "cavityshade: the (15,15) light-tail row rides byte-identical");
        expect(failures, out.get(5).equals(mesh.get(5)),
                "cavityshade: the legacy 23-col row rides byte-identical");
        expect(failures, warnings.stream().anyMatch(
                        w -> w.startsWith("cavityshade create:brass_belt_funnel[facing=north")),
                "cavityshade: the receipt rides the warnings");
        // the pass is deterministic (two first-passes byte-equal; the
        // single-pass semantics ride the method's contract — a re-pass on
        // the SCALED mesh re-scales, the transform consumes the CAPTURED
        // mesh once per build)
        List<String> warnings2 = new ArrayList<>();
        List<String> out2 = GalleryPack.cavityShadePlanes(
                "create:brass_belt_funnel[facing=north,powered=false]", mesh, warnings2);
        expect(failures, out2.equals(out),
                "cavityshade: the pass is deterministic");
        // 15-e45b THE SCOPE LAW THROUGH THE REAL GATE (the light-bake
        // fixture's own pattern): the stateKey law lives at the CALL SITE
        // (the method is the pure transform) — the synthesizeQuadModel
        // route carries the gate, and the warnings receipt names which
        // keys fired: the funnel-north key fires, the non-funnel key and
        // the battery's own funnelprobe key ride raw (the instrument's
        // control).
        Path root = Files.createTempDirectory("f2v-cavity-scope");
        String hash = "0123456789abcdef";
        try {
            Path quads = root.resolve("quads");
            Files.createDirectories(quads);
            GalleryPack.setQuadDir(quads);
            Files.write(quads.resolve(hash + ".tsv"),
                    String.join("\n", mesh).getBytes(StandardCharsets.UTF_8));
            List<String> wFunnel = new ArrayList<>();
            GalleryPack.synthesizeQuadModel(java.util.Collections.<java.nio.file.Path>emptyList(),
                    hash, "assets/c-imagine/models/gallery/cs-f.json", "c-imagine:gallery/cs-f",
                    new TreeMap<>(), wFunnel, true,
                    java.util.Collections.<String, double[]>emptyMap(),
                    "create:brass_belt_funnel[facing=north,powered=false,shape=retracted]",
                    0, new int[3], java.util.Collections.<String, double[]>emptyMap(), null, null);
            expect(failures, wFunnel.stream().anyMatch(w -> w.startsWith("cavityshade")) == GalleryPack.CAVITY_LIVE,
                    "cavityshade: the funnel-north key rides the gate's own state (fires live, raw under the judge's gate-off)");
            List<String> wStone = new ArrayList<>();
            GalleryPack.synthesizeQuadModel(java.util.Collections.<java.nio.file.Path>emptyList(),
                    hash, "assets/c-imagine/models/gallery/cs-s.json", "c-imagine:gallery/cs-s",
                    new TreeMap<>(), wStone, true,
                    java.util.Collections.<String, double[]>emptyMap(),
                    "minecraft:stone", 0, new int[3],
                    java.util.Collections.<String, double[]>emptyMap(), null, null);
            expect(failures, wStone.stream().noneMatch(w -> w.startsWith("cavityshade")),
                    "cavityshade: the non-funnel key rides raw (the stateKey law)");
            List<String> wProbe = new ArrayList<>();
            GalleryPack.synthesizeQuadModel(java.util.Collections.<java.nio.file.Path>emptyList(),
                    hash, "assets/c-imagine/models/gallery/cs-p.json", "c-imagine:gallery/cs-p",
                    new TreeMap<>(), wProbe, true,
                    java.util.Collections.<String, double[]>emptyMap(),
                    "create:funnelprobe_v2proud", 0, new int[3],
                    java.util.Collections.<String, double[]>emptyMap(), null, null);
            expect(failures, wProbe.stream().noneMatch(w -> w.startsWith("cavityshade")),
                    "cavityshade: the battery's own pages bypass (the instrument's control)");
        } finally {
            GalleryPack.setQuadDir(null);
        }
    }

    /**
     * 15-e46 THE REGIONAL SHADE ROUTE'S OWN FIXTURE (the dig's leg 6, the
     * alpha-clipped sprite-region bake's row algebra): the front plate's
     * transparent texels (the capture's own alpha) name the mouth rect; the
     * strict-interior cavity rows bake sprite siblings premultiplied by the
     * measured factor ONLY inside the window's texels — the row's exterior
     * texels byte-ride (the contested-row law's own read), two identity-
     * mapped cavity rows share one sibling (the bake-once law), and the
     * scope law rides the real call site (the funnel-north key fires, the
     * non-funnel key and the battery's own funnelprobe key ride raw, the
     * receipt rides the gates' own state).
     */
    private static void regionalShadeSelftest(List<String> failures) throws IOException {
        Path root = Files.createTempDirectory("f2v-regional");
        try {
            Path quads = root.resolve("quads");
            Files.createDirectories(quads.resolve("textures"));
            GalleryPack.setQuadDir(quads);
            // the front plate's tile: 16x16, the 8x8 hole at texels 4..11
            // both axes (alpha 0), the opaque frame elsewhere (100,100,100)
            java.awt.image.BufferedImage plate =
                    new java.awt.image.BufferedImage(16, 16,
                            java.awt.image.BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < 16; y++) {
                for (int x = 0; x < 16; x++) {
                    plate.setRGB(x, y, (x >= 4 && x < 12 && y >= 4 && y < 12)
                            ? 0 : 0xFF646464);
                }
            }
            Files.write(quads.resolve("textures").resolve("aaaaaaaaaaaaaaaa.png"),
                    pngEncode(plate));
            // the cavity sprite: 16x16 fully opaque (200,150,100)
            java.awt.image.BufferedImage cav =
                    new java.awt.image.BufferedImage(16, 16,
                            java.awt.image.BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < 16; y++) {
                for (int x = 0; x < 16; x++) {
                    // (200,150,100) opaque — the premultiply's own source law
                    cav.setRGB(x, y, 0xFFC89664);
                }
            }
            Files.write(quads.resolve("textures").resolve("bbbbbbbbbbbbbbbb.png"),
                    pngEncode(cav));
            // the back plate's tile (the frame gray) — its row extends the
            // mesh's extent past the cavity rows (the strict-interior law's
            // own frame: a cavity row ON the extent rides boundary)
            java.awt.image.BufferedImage back =
                    new java.awt.image.BufferedImage(16, 16,
                            java.awt.image.BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < 16; y++) {
                for (int x = 0; x < 16; x++) {
                    back.setRGB(x, y, 0xFF646464);
                }
            }
            Files.write(quads.resolve("textures").resolve("cccccccccccccccc.png"),
                    pngEncode(back));
            // the mesh: the plate (z-const at z=8, boundary), two identity-
            // mapped cavity rows at z=12/12.5 (strict interior, one sprite),
            // the back plate at z=14 (the extent's own boundary)
            String plateRow = cavityRow("~aaaaaaaaaaaaaaaa", new double[][]{
                    {0, 0, 8, 0, 0}, {16, 0, 8, 16, 0},
                    {16, 16, 8, 16, 16}, {0, 16, 8, 0, 16}}, 0.6, 0.6, 0.6, "0", "14");
            String cavRow1 = cavityRow("~bbbbbbbbbbbbbbbb", new double[][]{
                    {4, 4, 12, 4, 4}, {12, 4, 12, 12, 4},
                    {12, 12, 12, 12, 12}, {4, 12, 12, 4, 12}}, 0.6, 0.6, 0.6, "0", "14");
            String cavRow2 = cavityRow("~bbbbbbbbbbbbbbbb", new double[][]{
                    {4, 4, 12.5, 4, 4}, {12, 4, 12.5, 12, 4},
                    {12, 12, 12.5, 12, 12}, {4, 12, 12.5, 4, 12}}, 0.6, 0.6, 0.6, "0", "14");
            String backRow = cavityRow("~cccccccccccccccc", new double[][]{
                    {0, 0, 14, 0, 0}, {16, 0, 14, 16, 0},
                    {16, 16, 14, 16, 16}, {0, 16, 14, 0, 16}}, 0.6, 0.6, 0.6, "0", "14");
            List<String> mesh = List.of("# cimscene native mesh v1",
                    plateRow, cavRow1, cavRow2, backRow);
            TreeMap<String, byte[]> entries = new TreeMap<>();
            List<Path> noJars = java.util.Collections.emptyList();
            double[] bbox = GalleryPack.meshExtentRows(mesh);
            expect(failures, bbox != null && Math.abs(bbox[4] - 8.0) < 1e-9
                            && Math.abs(bbox[5] - 14.0) < 1e-9,
                    "regionshade: the exact-extent frame rides (z 8..14)");
            List<String> scanWarnings = new ArrayList<>();
            java.util.List<double[]> rects = GalleryPack.regionalMouthRects(
                    noJars, entries, mesh, bbox, scanWarnings);
            expect(failures, rects.size() == 1,
                    "regionshade: the plate's hole names one mouth rect, got " + rects.size());
            expect(failures, rects.size() == 1
                            && Math.abs(rects.get(0)[0] - 4.5) < 1e-9
                            && Math.abs(rects.get(0)[1] - 11.5) < 1e-9
                            && Math.abs(rects.get(0)[2] - 4.5) < 1e-9
                            && Math.abs(rects.get(0)[3] - 11.5) < 1e-9,
                    "regionshade: the rect rides the hole texels' own centers [4.5,11.5]^2");
            // the direct row bake: the mask = the hole's own texels (identity
            // mapping), the sibling premultiplies ONLY those texels
            String[] c1 = cavRow1.split("\t", -1);
            List<String> bakeWarnings = new ArrayList<>();
            GalleryPack.regionalCavityRow(
                    "create:brass_belt_funnel[facing=north,powered=false,shape=retracted]",
                    c1, bbox, rects, noJars, entries, bakeWarnings);
            expect(failures, c1[0].contains("captured_bbbbbbbbbbbbbbbb_c")
                            || c1[0].contains("_cimtint_c"),
                    "regionshade: the cavity row re-references its baked sibling, got " + c1[0]);
            String siblingRef = c1[0];
            String siblingPath;
            if (siblingRef.startsWith("~")) {
                siblingPath = "textures/" + siblingRef.substring(1) + ".png";
            } else {
                // the ref form ns:path -> assets/ns/textures/path.png
                int colon = siblingRef.indexOf(':');
                siblingPath = "assets/" + siblingRef.substring(0, colon)
                        + "/textures/" + siblingRef.substring(colon + 1) + ".png";
            }
            byte[] siblingPng = entries.get(siblingPath);
            expect(failures, siblingPng != null,
                    "regionshade: the sibling PNG ships in the entries at " + siblingPath);
            if (siblingPng != null) {
                java.awt.image.BufferedImage img = javax.imageio.ImageIO.read(
                        new java.io.ByteArrayInputStream(siblingPng));
                expect(failures, img != null && img.getWidth() == 16 && img.getHeight() == 16,
                        "regionshade: the sibling keeps the source's own dims");
                if (img != null) {
                    // the masked texel: 200*0.347 -> round 69; 150*0.427 -> 64;
                    // 100*0.687 -> round 68.7 -> 69; the alpha byte-rides
                    int masked = img.getRGB(4, 4);
                    expect(failures,
                            ((masked >>> 16) & 0xFF) == 69 && ((masked >>> 8) & 0xFF) == 64
                                    && (masked & 0xFF) == 69 && ((masked >>> 24) & 0xFF) == 255,
                            "regionshade: the masked texel premultiplies per channel (69/64/69/255), got "
                                    + Integer.toHexString(masked));
                    // the exterior texel byte-rides (the contested-row law)
                    int outer = img.getRGB(0, 0);
                    expect(failures,
                            ((outer >>> 16) & 0xFF) == 200 && ((outer >>> 8) & 0xFF) == 150
                                    && (outer & 0xFF) == 100 && ((outer >>> 24) & 0xFF) == 255,
                            "regionshade: the exterior texel byte-rides (200/150/100/255), got "
                                    + Integer.toHexString(outer));
                }
            }
            // the bake-once law: the second identity row shares the sibling
            String[] c2 = cavRow2.split("\t", -1);
            GalleryPack.regionalCavityRow(
                    "create:brass_belt_funnel[facing=north,powered=false,shape=retracted]",
                    c2, bbox, rects, noJars, entries, bakeWarnings);
            expect(failures, c2[0].equals(siblingRef),
                    "regionshade: the second cavity row shares the first's sibling (bake-once)");
            // the re-pass law: the sibling's own alpha feeds an EMPTY mask
            // (the bake touched RGB only) — the sibling re-passes verbatim
            String[] rePass = cavRow1.replace("~bbbbbbbbbbbbbbbb", siblingRef).split("\t", -1);
            GalleryPack.regionalCavityRow(
                    "create:brass_belt_funnel[facing=north,powered=false,shape=retracted]",
                    rePass, bbox, rects, noJars, entries, bakeWarnings);
            expect(failures, rePass[0].equals(siblingRef),
                    "regionshade: the sibling re-passes verbatim (single-pass semantics)");
            // THE SCOPE LAW THROUGH THE REAL GATE (the e45 fixture's own
            // pattern): the route lives at the synthesizeQuadModel call site.
            // The fresh-build boundary: setQuadDir resets the per-build bake
            // cache (the sibling PNGs ship per build — the direct calls above
            // ran their own build), the scope call bakes its own siblings.
            GalleryPack.setQuadDir(quads);
            String hash = "0123456789abcdef";
            Files.write(quads.resolve(hash + ".tsv"),
                    String.join("\n", mesh).getBytes(StandardCharsets.UTF_8));
            List<String> wFunnel = new ArrayList<>();
            TreeMap<String, byte[]> modelEntries = new TreeMap<>();
            GalleryPack.synthesizeQuadModel(noJars, hash,
                    "assets/c-imagine/models/gallery/rs-f.json", "c-imagine:gallery/rs-f",
                    modelEntries, wFunnel, true,
                    java.util.Collections.<String, double[]>emptyMap(),
                    "create:brass_belt_funnel[facing=north,powered=false,shape=retracted]",
                    0, new int[3], java.util.Collections.<String, double[]>emptyMap(), null, null);
            boolean regionalFired = wFunnel.stream().anyMatch(w -> w.startsWith("regionshade"));
            expect(failures, regionalFired == (GalleryPack.CAVITY_REGIONAL_LIVE && !GalleryPack.CAVITY_LIVE),
                    "regionshade: the funnel-north key rides the gates' own state");
            expect(failures, wFunnel.stream().noneMatch(w -> w.contains("quad sprite missing")),
                    "regionshade: the baked siblings host cleanly (no missing-sprite fallback)");
            if (regionalFired) {
                // the built model's texture map carries the sibling ref (the
                // baked region renders; the raw tile stays for the untinted)
                boolean modelCarriesSibling = false;
                for (byte[] e : modelEntries.values()) {
                    String s = new String(e, StandardCharsets.UTF_8);
                    if (s.contains("captured_bbbbbbbbbbbbbbbb_c") || s.contains("_cimtint_c")) {
                        modelCarriesSibling = true;
                        break;
                    }
                }
                expect(failures, modelCarriesSibling,
                        "regionshade: the built model references the baked sibling");
            }
            List<String> wStone = new ArrayList<>();
            GalleryPack.synthesizeQuadModel(noJars, hash,
                    "assets/c-imagine/models/gallery/rs-s.json", "c-imagine:gallery/rs-s",
                    new TreeMap<>(), wStone, true,
                    java.util.Collections.<String, double[]>emptyMap(),
                    "minecraft:stone", 0, new int[3],
                    java.util.Collections.<String, double[]>emptyMap(), null, null);
            expect(failures, wStone.stream().noneMatch(w -> w.startsWith("regionshade")),
                    "regionshade: the non-funnel key rides raw (the stateKey law)");
            List<String> wProbe = new ArrayList<>();
            GalleryPack.synthesizeQuadModel(noJars, hash,
                    "assets/c-imagine/models/gallery/rs-p.json", "c-imagine:gallery/rs-p",
                    new TreeMap<>(), wProbe, true,
                    java.util.Collections.<String, double[]>emptyMap(),
                    "create:funnelprobe_v2proud", 0, new int[3],
                    java.util.Collections.<String, double[]>emptyMap(), null, null);
            expect(failures, wProbe.stream().noneMatch(w -> w.startsWith("regionshade")),
                    "regionshade: the battery's own pages bypass (the instrument's control)");
        } finally {
            GalleryPack.setQuadDir(null);
        }
    }

    /** The fixture's own PNG encoder (the pack build's ImageIO law). */
    private static byte[] pngEncode(java.awt.image.BufferedImage img) throws IOException {
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(img, "png", bos);
        return bos.toByteArray();
    }
    private static void bothSideZeroPlanesSelftest(List<String> failures) {
        String front = zeroAreaRow("test:panel",
                new double[][]{{0, 0, 8, 0, 0}, {16, 0, 8, 16, 0},
                        {16, 6, 8, 16, 6}, {0, 6, 8, 0, 6}});
        String xPlane = zeroAreaRow("test:wall",
                new double[][]{{4, 2, 13, 8, 4}, {4, 2, 3, 8, 14},
                        {4, 10, 3, 0, 14}, {4, 10, 13, 0, 4}});
        String yPlane = zeroAreaRow("test:ledge",
                new double[][]{{1, 8, 2, 2, 6}, {15, 8, 2, 16, 6},
                        {15, 8, 14, 16, 0}, {1, 8, 14, 2, 0}});
        String boundary = zeroAreaRow("test:skirt",
                new double[][]{{0, 1, 14, 4, 8}, {0, 1, 8, 4, 14},
                        {0, 7, 8, 10, 14}, {0, 7, 14, 10, 8}});
        String back = zeroAreaRow("test:panel",
                new double[][]{{2, 2, 16, 0, 0}, {14, 2, 16, 12, 0},
                        {14, 5, 16, 12, 3}, {2, 5, 16, 0, 3}});
        // the THIN family's row (the e40 scope widening): a 0.05-thick
        // x-const sliver strictly inside the bbox — rides the flip
        String thin = zeroAreaRow("test:sliver",
                new double[][]{{7, 2, 13, 8, 4}, {7, 2, 3, 8, 14},
                        {7.05, 10, 3, 0, 14}, {7.05, 10, 13, 0, 4}});
        List<String> mesh = List.of("# cimscene native mesh v1", front, xPlane, yPlane, thin, boundary, back);
        List<String> warnings = new ArrayList<>();
        List<String> out = GalleryPack.bothSideZeroPlanes("fixture:deplane#qmesh", mesh, warnings);
        // the row algebra: the comment verbatim + the four body rows
        // verbatim (front, boundary, back) + the two interior planes and
        // the thin sliver TWICE (own + flipped) = 1+1+2+2+2+1+1 = 10
        expect(failures, out.size() == 10,
                "bothside: 1+1+2+2+2+1+1 rows expected, got " + out.size());
        expect(failures, out.get(0).equals(mesh.get(0)),
                "bothside: the comment row rides verbatim");
        expect(failures, out.get(1).equals(mesh.get(1)),
                "bothside: the front-parallel panel rides byte-identical");
        expect(failures, out.contains(mesh.get(5)),
                "bothside: the boundary plane (the mesh's own skin) rides verbatim");
        expect(failures, out.get(out.size() - 1).equals(mesh.get(6)),
                "bothside: the back-parallel sliver rides byte-identical");
        expect(failures, warnings.stream().anyMatch(w -> w.startsWith("deplane-both fixture:deplane#qmesh")),
                "bothside: the receipt rides the warnings");
        // the flipped copies: the vertex groups swap whole, every column
        // rides its vertex, the sprite/material/light columns byte-copied
        int ownIdx = out.indexOf(mesh.get(2));
        expect(failures, ownIdx == 2,
                "bothside: the x-plane's own row rides in place");
        String flip = out.get(3);
        String[] fc = flip.split("\t", -1);
        String[] xc = xPlane.split("\t", -1);
        boolean groupsSwapped = true;
        boolean tailKept = fc[0].equals(xc[0]) && fc[1].equals(xc[1]) && fc[2].equals(xc[2])
                && fc[fc.length - 3].equals(xc[xc.length - 3])
                && fc[fc.length - 2].equals(xc[xc.length - 2])
                && fc[fc.length - 1].equals(xc[xc.length - 1]);
        for (int i = 0; i < 4 && groupsSwapped; i++) {
            int src = 3 + (3 - i) * 5;
            int dst = 3 + i * 5;
            for (int col = 0; col < 5 && groupsSwapped; col++) {
                groupsSwapped = fc[dst + col].equals(xc[src + col]);
            }
        }
        expect(failures, groupsSwapped && tailKept,
                "bothside: the flipped copy swaps the vertex groups whole and keeps the scalar columns");
        // the Newell normal flips: the thin-axis coordinates' span stays
        // (the same plane) — the flipped row's vertex set is a permutation
        expect(failures, out.indexOf(yPlane) == 4,
                "bothside: the y-plane's own row rides in place");
        // the e40 thin scope: the 0.05 sliver rides the flip too
        expect(failures, out.indexOf(thin) == 6,
                "bothside: the thin sliver's own row rides in place");
        String thinFlip = out.get(7);
        String[] tc = thin.split("\t", -1);
        String[] tfc = thinFlip.split("\t", -1);
        boolean thinSwapped = tc[0].equals(tfc[0]);
        for (int i = 0; i < 4 && thinSwapped; i++) {
            int src = 3 + (3 - i) * 5;
            int dst = 3 + i * 5;
            for (int col = 0; col < 5 && thinSwapped; col++) {
                thinSwapped = tfc[dst + col].equals(tc[src + col]);
            }
        }
        expect(failures, thinSwapped,
                "bothside: the thin sliver's flipped copy swaps the vertex groups whole");
        // determinism: the second pass over the CAPTURED mesh rides
        // byte-identical (the single-pass law's own receipt)
        expect(failures, GalleryPack.bothSideZeroPlanes("fixture:deplane#qmesh", mesh, new ArrayList<>()).equals(out),
                "bothside: the pass is deterministic on the captured mesh");
    }

    /**
     * 15-e72 THE ITEM-CHANNEL BOTHSIDES PORT'S OWN FIXTURE (the e39
     * bothSideZeroPlanesSelftest's item-channel sibling, the
     * item-sprite-dig-e65 battery leg's own pin): the mesh carries the item
     * channel's own classes — the front/back faces (z-const, the
     * proven-live class), the window cutout's interior walls (x/y-const,
     * the flip class), the outline wall (the bbox boundary, verbatim). The
     * pins: the row algebra 1+1+1+2+2+1 = 8, the flipped copies swap the
     * vertex groups whole and keep the scalar columns, the receipt rides
     * the "item-both" tag ONLY (the block receipt's "deplane-both" never
     * leaks through the port), the scope set carries EXACTLY the battery's
     * measured class (the four p8 item reds — the e65 dig's own CELLS), the
     * gate rides OFF (the null-control law's own pin — the flip ON = the
     * port's own A/B flight, never an accidental ride), the determinism.
     */
    private static void itemBothSidePlanesSelftest(List<String> failures) {
        String front = zeroAreaRow("create:item/train_door",
                new double[][]{{0, 0, 8.5, 0.0156, 0.0156}, {16, 0, 8.5, 15.9844, 0.0156},
                        {16, 16, 8.5, 15.9844, 15.9844}, {0, 16, 8.5, 0.0156, 15.9844}});
        String back = zeroAreaRow("create:item/train_door",
                new double[][]{{16, 0, 7.5, 15.9844, 0.0156}, {0, 0, 7.5, 0.0156, 0.0156},
                        {0, 16, 7.5, 0.0156, 15.9844}, {16, 16, 7.5, 15.9844, 15.9844}});
        String xwall = zeroAreaRow("create:item/train_door",
                new double[][]{{5, 4.99, 8.5, 6, 10}, {5, 4.99, 7.5, 6, 11},
                        {5, 10, 7.5, 11, 11}, {5, 10, 8.5, 11, 10}});
        String ywall = zeroAreaRow("create:item/train_door",
                new double[][]{{5, 10, 8.5, 6, 10}, {10, 10, 8.5, 11, 10},
                        {10, 10, 7.5, 11, 11}, {5, 10, 7.5, 6, 11}});
        String outline = zeroAreaRow("create:item/train_door",
                new double[][]{{0, 0, 8.5, 0, 0}, {0, 0, 7.5, 0, 1},
                        {0, 16, 7.5, 1, 15}, {0, 16, 8.5, 0, 16}});
        List<String> mesh = List.of("# cimscene native mesh v1", front, back, xwall, ywall, outline);
        List<String> warnings = new ArrayList<>();
        List<String> out = GalleryPack.itemBothSidePlanes("fixture:item#qmesh", mesh, warnings);
        // the row algebra: the comment verbatim + the front + the back + the
        // two interior walls TWICE (own + flipped) + the outline verbatim
        // = 1+1+1+2+2+1 = 8
        expect(failures, out.size() == 8,
                "itemboth: 1+1+1+2+2+1 rows expected, got " + out.size());
        expect(failures, out.get(0).equals(mesh.get(0)),
                "itemboth: the comment row rides verbatim");
        expect(failures, out.get(1).equals(mesh.get(1)),
                "itemboth: the front face rides byte-identical");
        expect(failures, out.get(2).equals(mesh.get(2)),
                "itemboth: the back face rides byte-identical");
        expect(failures, out.get(3).equals(mesh.get(3)),
                "itemboth: the x-wall's own row rides in place");
        expect(failures, out.get(5).equals(mesh.get(4)),
                "itemboth: the y-wall's own row rides in place");
        expect(failures, out.get(7).equals(mesh.get(5)),
                "itemboth: the outline wall (the mesh's own skin) rides verbatim");
        expect(failures, warnings.stream().anyMatch(w -> w.startsWith(
                        "item-both fixture:item#qmesh")),
                "itemboth: the receipt rides the item-both tag");
        expect(failures, warnings.stream().noneMatch(w -> w.startsWith("deplane-both")),
                "itemboth: the block receipt's tag never leaks through the port");
        // the flipped copies: the vertex groups swap whole, every column
        // rides its vertex, the scalar columns byte-kept (the x-wall's flip
        // at 4, the y-wall's flip at 6)
        for (int[] pin : new int[][]{{3, 4}, {5, 6}}) {
            String own = out.get(pin[0]);
            String flip = out.get(pin[1]);
            String[] oc = own.split("\t", -1);
            String[] fc = flip.split("\t", -1);
            boolean groupsSwapped = true;
            boolean tailKept = fc[0].equals(oc[0]) && fc[1].equals(oc[1]) && fc[2].equals(oc[2])
                    && fc[fc.length - 3].equals(oc[oc.length - 3])
                    && fc[fc.length - 2].equals(oc[oc.length - 2])
                    && fc[fc.length - 1].equals(oc[oc.length - 1]);
            for (int i = 0; i < 4 && groupsSwapped; i++) {
                int src = 3 + (3 - i) * 5;
                int dst = 3 + i * 5;
                for (int col = 0; col < 5 && groupsSwapped; col++) {
                    groupsSwapped = fc[dst + col].equals(oc[src + col]);
                }
            }
            expect(failures, groupsSwapped && tailKept,
                    "itemboth: the flipped copy swaps the vertex groups whole "
                            + "and keeps the scalar columns (row " + pin[0] + "->" + pin[1] + ")");
        }
        // the scope pin: EXACTLY the battery's measured class (the four p8
        // item reds — the e65 dig's own CELLS)
        expect(failures, GalleryPack.ITEM_BOTHSIDES_CLASS.size() == 4
                && GalleryPack.ITEM_BOTHSIDES_CLASS.contains("create:train_door")
                && GalleryPack.ITEM_BOTHSIDES_CLASS.contains("create:vertical_framed_glass_pane")
                && GalleryPack.ITEM_BOTHSIDES_CLASS.contains(
                        "create:waxed_weathered_copper_shingle_slab")
                && GalleryPack.ITEM_BOTHSIDES_CLASS.contains("create:wheat_flour"),
                "itemboth: the scope carries exactly the battery's measured class");
        // the gate pin: the null-control law rides OFF (the flip ON = the
        // port's own A/B flight, never an accidental ride)
        expect(failures, !GalleryPack.ITEM_BOTHSIDES_LIVE,
                "itemboth: the gate rides OFF (the null-control law, the e66/e70/e71 standing)");
        // determinism: the second pass over the CAPTURED mesh rides
        // byte-identical (the single-pass law's own receipt)
        expect(failures, GalleryPack.itemBothSidePlanes("fixture:item#qmesh", mesh,
                new ArrayList<>()).equals(out),
                "itemboth: the pass is deterministic on the captured mesh");
    }

    /** One 42-col capture row: sprite, flags, 4 verts (pos+uv), 12 vertex
     * colors, 4 alphas, the chunk material, the light tail. */
    private static String zeroAreaRow(String sprite, double[][] verts) {
        StringBuilder sb = new StringBuilder(sprite).append("\t1\t-1");
        for (double[] v : verts) {
            sb.append("\t").append(v[0]).append("\t").append(v[1]).append("\t")
                    .append(v[2]).append("\t").append(v[3]).append("\t").append(v[4]);
        }
        for (int i = 0; i < 12; i++) {
            sb.append("\t1.0");
        }
        for (int i = 0; i < 4; i++) {
            sb.append("\t1.000000");
        }
        return sb.append("\tcutout\t0\t15").toString();
    }

    /** 15-e60 the barnacles fixture's tail override: zeroAreaRow's own row
     * with the captured (block,sky) pair retargeted (the tail's last two
     * ints — the mesh's multi-pin census input). The strip takes the whole
     * old tail "\t0\t15" and the splice re-adds the leading tab (a 4-char
     * strip would glue the block digit onto the material name — the
     * 41-col shape law then drops the light tail entirely). */
    private static String lightPinnedRow(String row, int block, int sky) {
        return row.substring(0, row.length() - 5) + "\t" + block + "\t" + sky;
    }

    /** 15-e60 the barnacles fixture's unlit-class row: the row's flags byte
     * (the field right after the sprite) flips to 0 — the unlit-child
     * route's row class. The plain splice keeps the tabs literal (the
     * replaceFirst replacement semantics turn \t into a bare t — the
     * columns collapse, the honest lesson rides the worklog). */
    private static String unlitFlagsRow(String row) {
        int a = row.indexOf('\t');
        int b = row.indexOf('\t', a + 1);
        return row.substring(0, a + 1) + "0" + row.substring(b);
    }

    /** 15-e60 the barnacles fixture's unlit-class row: zeroAreaRow's own
     * shape with the flags byte flipped (the unlit-child route's row). */
    private static String unlitPinnedRow(String sprite, double[][] verts) {
        return unlitFlagsRow(zeroAreaRow(sprite, verts));
    }

    private static void compositeBoundsSelftest(List<String> failures) {
        JsonArray elements = JsonParser.parseString("""
                [{"from":[-18.95,7.65807,6.28294],"to":[1.1,11.85807,6.30294],
                  "rotation":{"origin":[-7.45,9.75807,6.30294],"x":0,"y":-45,"z":-90},
                  "faces":{"south":{"uv":[0,8.5,11.5,10.5],"texture":"#rail"}}},
                 {"from":[0,0,0],"to":[16,16,16],"faces":{"north":{"texture":"#base"}}}]
                """).getAsJsonArray();
        JsonArray original = elements.deepCopy();
        double scale = GalleryPack.normalizeCompositeBounds(elements);
        expect(failures, scale == 2, "composite bounds: real track encoding fits with binary scale");
        for (int i = 0; i < elements.size(); i++) {
            JsonObject before = original.get(i).getAsJsonObject(), after = elements.get(i).getAsJsonObject();
            List<String> fields = new ArrayList<>(List.of("from", "to"));
            if (before.has("rotation")) fields.add("origin");
            for (String field : fields) {
                JsonArray a = (field.equals("origin") ? before.getAsJsonObject("rotation") : before).getAsJsonArray(field);
                JsonArray b = (field.equals("origin") ? after.getAsJsonObject("rotation") : after).getAsJsonArray(field);
                for (int axis = 0; axis < 3; axis++) {
                    double value = b.get(axis).getAsDouble();
                    expect(failures, Math.abs(8 + (value - 8) * scale - a.get(axis).getAsDouble()) < 1e-10,
                            "composite bounds: inverse transform preserves coordinate/origin");
                    if (!field.equals("origin")) expect(failures, value >= -16 && value <= 32,
                            "composite bounds: legal native from/to");
                }
            }
        }
        expect(failures, elements.get(0).getAsJsonObject().getAsJsonObject("faces").equals(
                        original.get(0).getAsJsonObject().getAsJsonObject("faces")),
                "composite bounds: explicit UV and material retained");
        expect(failures, elements.get(1).getAsJsonObject().getAsJsonObject("faces").getAsJsonObject("north")
                        .getAsJsonArray("uv").equals(JsonParser.parseString("[0.0,0.0,16.0,16.0]")),
                "composite bounds: implicit UV frozen before scaling");
        JsonArray stable = elements.deepCopy();
        expect(failures, GalleryPack.normalizeCompositeBounds(elements) == 1 && stable.equals(elements),
                "composite bounds: legal geometry stays byte-stable");
    }

    /** 14-dh THE CAPTURE-FIRST PICK: the one resolution law, held end-to-end. */
    private static void captureFirstPickSelftest(List<String> failures) {
        java.util.Map<String, GalleryPack.Resolved> byState = new java.util.HashMap<>();
        java.util.Map<String, GalleryPack.Resolved> byQuadState = new java.util.HashMap<>();
        java.util.Map<String, GalleryPack.Resolved> byQuadHash = new java.util.HashMap<>();
        GalleryPack.Resolved composite = new GalleryPack.Resolved(
                "fakemod:block/globe", CMD_BASE, "g0", 0, 0, true);
        GalleryPack.Resolved capture = new GalleryPack.Resolved(
                "fakemod:block/globe#qabc123", CMD_BASE + 1, "g1", 0, 0, true, 3, 15, 0f);
        GalleryPack.Resolved doorWindow = new GalleryPack.Resolved(
                "fakemod:block/door#qdef456", CMD_BASE + 4, "g4", 0, 0, true, 3, 15, 0f);
        GalleryPack.Resolved ct = new GalleryPack.Resolved(
                "fakemod:block/globe#i0,i1", CMD_BASE + 2, "g2", 0, 0, true);
        byState.put(composite.stateId(), composite);
        byState.put(capture.stateId(), capture);
        byState.put(ct.stateId(), ct);
        byQuadState.put("fakemod:block/globe", capture);
        byQuadHash.put(GalleryPack.quadContextKey(capture.stateId()), capture);
        expect(failures,
                GalleryPack.pickResolved(byState, byQuadState, byQuadHash,
                        "fakemod:block/globe", null) == capture,
                "14-dh: the exact state's captured mesh outranks the static composite");
        GalleryPack.Resolved picked = GalleryPack.pickResolved(
                byState, byQuadState, byQuadHash, "fakemod:block/globe", null);
        expect(failures, picked.lightBlock() == 3 && picked.lightSky() == 15,
                "14-dh: the capture pick carries the 14-cy captured light pin");
        expect(failures,
                GalleryPack.pickResolved(byState, byQuadState, byQuadHash,
                        "fakemod:block/globe", "i0,i1") == ct,
                "14-dh: the per-position CT ctx still outranks the capture (14-ak stands)");
        expect(failures,
                GalleryPack.pickResolved(byState, byQuadState, byQuadHash,
                        "fakemod:block/other", "abc123") == capture,
                "14-dh: a ctx hash resolves through the captured mesh itself (14-bt stands)");
        expect(failures,
                GalleryPack.pickResolved(byState, byQuadState, byQuadHash,
                        "fakemod:block/other", "qabc123") == capture,
                "native q-prefixed ctx resolves the same exact geometry");
        GalleryPack.Resolved gear = new GalleryPack.Resolved(
                "create:gear[axis=x,part=start]#qabc789", CMD_BASE + 5, "g5", 0, 0, true);
        byQuadState.put(GalleryPack.galleryLookupKey("create:gear[axis=x,part=start]"), gear);
        byQuadHash.put(GalleryPack.quadContextKey(gear.stateId()), gear);
        expect(failures, GalleryPack.pickResolved(byState, byQuadState, byQuadHash,
                "create:gear[part=START,axis=x]", null) == gear,
                "native enum case and property order resolve the exact captured state");
        expect(failures,
                GalleryPack.pickResolved(byState, byQuadState, byQuadHash,
                        "fakemod:block/plain", null) == null,
                "14-dh: a state with no rows resolves null (the caller names the skip)");
        GalleryPack.Resolved plain = new GalleryPack.Resolved(
                "fakemod:block/plain", CMD_BASE + 3, "g3", 0, 0, true);
        byState.put("fakemod:block/plain", plain);
        expect(failures,
                GalleryPack.pickResolved(byState, byQuadState, byQuadHash,
                        "fakemod:block/plain", null) == plain,
                "14-dh: a sibling state without its own capture rides the plain composite");

        // 14-dt THE MULTI-MESH LAW: a state with several captured meshes
        // (the door's panel + window) replays ALL of them — the pick serves
        // the first, remainingCapturedMeshes returns the rest, in order,
        // excluded by identity (a CT/ctx pick of the same row adds nothing).
        java.util.Map<String, java.util.List<GalleryPack.Resolved>> byQuadStateAll =
                new java.util.HashMap<>();
        byQuadStateAll.put("fakemod:block/door", java.util.List.of(capture, doorWindow));
        expect(failures,
                GalleryPack.remainingCapturedMeshes(byQuadStateAll, capture,
                        "fakemod:block/door").equals(java.util.List.of(doorWindow)),
                "14-dt: the state's second captured mesh rides as the extra display");
        expect(failures,
                GalleryPack.remainingCapturedMeshes(byQuadStateAll, doorWindow,
                        "fakemod:block/door").equals(java.util.List.of(capture)),
                "14-dt: whichever mesh the pick served, the others ride");
        expect(failures,
                GalleryPack.remainingCapturedMeshes(byQuadStateAll, ct,
                        "fakemod:block/globe").isEmpty(),
                "14-dt: a state with one captured mesh has no extras");
        expect(failures,
                GalleryPack.remainingCapturedMeshes(byQuadStateAll, plain,
                        "fakemod:block/plain").isEmpty(),
                "14-dt: a state with no captures has no extras");
    }

    private static void capturedSpriteSelftest(List<String> failures) throws IOException {
        Path root = Files.createTempDirectory("f2v-captured-sprite");
        String hash = "0123456789abcdef";
        try {
            Path textures = Files.createDirectory(root.resolve("textures"));
            byte[] png = f2vSelftestPng(2, 4);
            Files.write(textures.resolve(hash + ".png"), png);
            Files.writeString(textures.resolve(hash + ".png.mcmeta"),
                    "{\"animation\":{\"width\":2,\"height\":2,\"frametime\":3,\"frames\":[1,0]}}");
            GalleryPack.setQuadDir(root);
            TreeMap<String, byte[]> entries = new TreeMap<>();
            List<String> warnings = new ArrayList<>();
            String ref = GalleryPack.hostSprite(List.of(), "~" + hash, entries, warnings);
            String hosted = "assets/c-imagine/textures/block/items/captured_" + hash + ".png";
            // 14-dr: the captured strip ships CROPPED to its first listed
            // frame (frames [1,0] -> index 1 = the strip's SECOND 2x2 block)
            // with NO mcmeta at all — the truth side pins animated sprites to
            // their first listed frame (14-dl), the ours side's sprite clocks
            // free-run; a shipped strip measured RED on the singularity/
            // mysterious-cube/anomaly crops.
            var cropped = decodePng(entries.get(hosted));
            expect(failures, ref.equals("c-imagine:block/items/captured_" + hash)
                            && cropped.getWidth() == 2 && cropped.getHeight() == 2
                            && !entries.containsKey(hosted + ".mcmeta"),
                    "captured sprite: strip re-hosts as its first listed frame, mcmeta dropped");
            expect(failures, warnings.size() == 1 && warnings.get(0).contains("shipped static"),
                    "captured sprite: the crop stays loud in the build report");
            // Atlas generators can produce a real sprite with no PNG in any jar.
            Files.writeString(root.resolve("sprite-aliases.tsv"),
                    "# native sprite\tdecoded capture\nfixture:generated\t~" + hash
                            + "\nminecraft:block/chain\t~" + hash
                            + "\nfixture:block/stale\t~" + hash + "\n");
            GalleryPack.setQuadDir(root);
            TreeMap<String, byte[]> generated = new TreeMap<>();
            List<String> generatedWarnings = new ArrayList<>();
            String generatedRef = GalleryPack.hostSprite(List.of(), "fixture:generated", generated, generatedWarnings);
            expect(failures, generatedRef.equals(ref) && java.util.Arrays.equals(entries.get(hosted), generated.get(hosted))
                            && generatedWarnings.stream().noneMatch(w -> w.contains("sprite missing")),
                    "native sprite alias: generated atlas pixels and frame metadata survive absent jar PNG");
            String nativeVanilla = GalleryPack.hostSprite(List.of(), "minecraft:block/chain", generated, generatedWarnings);
            expect(failures, nativeVanilla.equals(ref) && java.util.Arrays.equals(entries.get(hosted), generated.get(hosted))
                            && generated.keySet().stream().noneMatch(path -> path.startsWith("assets/minecraft/")),
                    "native vanilla alias: source pixels retained without overriding the target client's assets");
            // 14-e339 THE VANILLA-SPRITE HOST LAW: an UNCAPTURED vanilla sprite
            // no longer passes through unhosted — the carrier route is the ITEM
            // atlas and it carries no vanilla block sprites (the measured #685
            // receipt: 816 cage/candle_holder wrappers stamped the missing
            // checkerboard, minecraft:block/chain). With no jar carrying the
            // PNG the honest route is the placeholder ledger, never a
            // passthrough that mixes atlases.
            List<String> uncapturedWarnings = new ArrayList<>();
            String uncaptured = GalleryPack.hostSprite(List.of(), "minecraft:block/uncaptured",
                    generated, uncapturedWarnings);
            expect(failures, uncapturedWarnings.stream().anyMatch(w -> w.contains("quad vanilla sprite missing: minecraft:block/uncaptured"))
                            && uncaptured.equals(GalleryPack.PLACEHOLDER_SPRITE),
                    "vanilla sprite host: an uncaptured vanilla sprite placeholders, never passes through");
            Path vanillaJar = root.resolve("vanilla.jar");
            writeJar(vanillaJar, new TreeMap<>(Map.of("assets/minecraft/textures/block/vanilla_captured.png", f2vSelftestPng(16, 16))));
            var vanillaHosted = new TreeMap<String, byte[]>();
            String vanillaRef = GalleryPack.hostSprite(List.of(vanillaJar), "minecraft:block/vanilla_captured",
                    vanillaHosted, new ArrayList<>());
            expect(failures, vanillaRef.startsWith("c-imagine:block/items/vanilla_minecraft_block_vanilla_captured")
                            && vanillaHosted.containsKey("assets/c-imagine/textures/block/items/vanilla_minecraft_block_vanilla_captured.png"),
                    "vanilla sprite host: a jar-carried vanilla sprite hosts under the wrapper namespace");
            Path staleJar = root.resolve("stale.jar");
            writeJar(staleJar, new TreeMap<>(Map.of("assets/fixture/textures/block/stale.png", f2vSelftestPng(16, 16))));
            var observed = new TreeMap<String, byte[]>();
            String observedRef = GalleryPack.hostSprite(List.of(staleJar), "fixture:block/stale", observed, new ArrayList<>());
            expect(failures, observedRef.equals(ref) && java.util.Arrays.equals(entries.get(hosted), observed.get(hosted)),
                    "native sprite alias: observed runtime pixels win over a stale physical jar texture");
            Files.delete(textures.resolve(hash + ".png"));
            boolean missingPixelsRefused = false;
            try {
                GalleryPack.hostSprite(List.of(), "fixture:generated", generated, new ArrayList<>());
            } catch (IOException expected) {
                missingPixelsRefused = true;
            }
            expect(failures, missingPixelsRefused, "native sprite alias: missing decoded pixels never become a placeholder");
            Files.write(textures.resolve(hash + ".png"), png);
            Files.writeString(root.resolve("sprite-aliases.tsv"), "fixture:generated\t~../../outside\n");
            GalleryPack.setQuadDir(root);
            boolean malformedRefused = false;
            try {
                GalleryPack.hostSprite(List.of(), "fixture:generated", generated, new ArrayList<>());
            } catch (IOException expected) {
                malformedRefused = true;
            }
            expect(failures, malformedRefused, "native sprite alias: malformed ledger refused");
            GalleryPack.setQuadDir(root);
            for (String missing : List.of("~fedcba9876543210", "~../../outside")) {
                boolean refused = false;
                try {
                    GalleryPack.hostSprite(List.of(), missing, entries, warnings);
                } catch (IOException expected) {
                    refused = true;
                }
                expect(failures, refused, "captured sprite: absent/invalid artifact fails: " + missing);
            }
            // A single native constant pixel previously disabled mips for
            // every other block sprite (real 26.3 client dump, gallery099).
            String pixelHash = "0000000000000001";
            Path pixelFile = textures.resolve(pixelHash + ".png");
            for (int color : new int[]{0xffffffff, 0x8133aa77, 0x00ffffff}) {
                var image = new java.awt.image.BufferedImage(1, 1, java.awt.image.BufferedImage.TYPE_INT_ARGB);
                image.setRGB(0, 0, color);
                var bytes = new java.io.ByteArrayOutputStream();
                javax.imageio.ImageIO.write(image, "png", bytes);
                Files.write(pixelFile, bytes.toByteArray());
                var pixelEntries = new TreeMap<String, byte[]>();
                String pixelRef = GalleryPack.hostSprite(List.of(), "~" + pixelHash, pixelEntries, new ArrayList<>());
                var tile = decodePng(pixelEntries.get("assets/c-imagine/textures/block/items/captured_" + pixelHash + ".png"));
                expect(failures, tile.getWidth() == 16 && tile.getHeight() == 16,
                        "captured pixel: atlas retains mip level 4");
                boolean identical = true;
                for (int y = 0; y < tile.getHeight(); y++) {
                    for (int x = 0; x < tile.getWidth(); x++) identical &= tile.getRGB(x, y) == color;
                }
                expect(failures, identical && pixelRef.endsWith(pixelHash),
                        "captured pixel: constant native RGBA and sprite identity preserved");
            }
        } finally {
            GalleryPack.setQuadDir(null);
            deleteRecursively(root);
        }
    }

    /** True when any composite child carries a tint node (the 14-da gate checks). */
    private static boolean nodeHasConstantTint(JsonObject node) {
        if (node == null || !node.has("models")) {
            return false;
        }
        for (var m : node.getAsJsonArray("models")) {
            if (m.getAsJsonObject().has("tints")) {
                return true;
            }
        }
        return false;
    }

    /** 14-dz THE CAPTURED-LIGHT RIDE-THROUGH: build -> manifest -> read, end to end. */
    private static void capturedLightSelftest(List<String> failures) throws IOException {
        Path root = Files.createTempDirectory("f2v-captured-light");
        try {
            var image = new java.awt.image.BufferedImage(2, 2, java.awt.image.BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < 2; y++) {
                for (int x = 0; x < 2; x++) image.setRGB(x, y, 0xFFC8C8C8);
            }
            var png = new java.io.ByteArrayOutputStream();
            javax.imageio.ImageIO.write(image, "png", png);
            Path jar = root.resolve("fixture.jar");
            writeJar(jar, new TreeMap<>(Map.of("assets/fixture/textures/block/glass.png", png.toByteArray())));
            String face = "fixture:block/glass\t1\t-1"
                    + "\t0\t0\t0\t0\t0\t16\t0\t0\t16\t0"
                    + "\t16\t16\t0\t16\t16\t0\t16\t0\t0\t16";
            String rgb = "\t1\t1\t1".repeat(4);
            String alpha = "\t1".repeat(4);
            // The 42-col shape the hourglass capture emits: material tag +
            // the packed light tail (block=13, sky=15 — the .light field's
            // own pair, never (15,15) so the fullbright census stays off).
            String lit = face + rgb + alpha + "\tcutout\t13\t15";
            // A legacy 39-col row (no material, no light) keeps the old pin.
            String legacy = face + rgb + alpha;
            ObjMesh.resetBaker();
            GalleryPack.resetJarCache();
            GalleryPack.resetModelScales();
            GalleryPack.setQuadDir(root);
            Files.writeString(root.resolve("litmesh.tsv"), lit + "\n" + legacy + "\n");
            TreeMap<String, byte[]> entries = new TreeMap<>();
            List<String> warnings = new ArrayList<>();
            var rows = GalleryPack.build(List.of(jar),
                    List.of(new GalleryPack.Input("fixture:lit#qlitmesh")), entries, warnings);
            expect(failures, rows.size() == 1, "captured light: the mesh resolves one row");
            expect(failures, rows.get(0).lightBlock() == 13 && rows.get(0).lightSky() == 15,
                    "captured light: the build passes the mesh's dominant pair to the row (was dropped)");
            Path manifest = root.resolve("visual-gallery.resolved.tsv");
            GalleryPack.writeResolvedManifest(manifest, rows);
            List<String> lines = Files.readAllLines(manifest, StandardCharsets.UTF_8).stream()
                    .filter(l -> !l.startsWith("#")).toList();
            expect(failures, lines.size() == 1 && lines.get(0).split("\t", -1).length == 8,
                    "captured light: the manifest row carries the 8-column shape");
            var back = GalleryPack.readResolvedManifest(manifest);
            expect(failures, back.size() == 1
                            && back.get(0).lightBlock() == 13 && back.get(0).lightSky() == 15,
                    "captured light: the manifest round-trips the pair (the 14-cy pin fires)");
            // A light-free mesh keeps the legacy 6-column manifest byte shape.
            Files.writeString(root.resolve("darkmesh.tsv"), legacy + "\n");
            ObjMesh.resetBaker();
            GalleryPack.resetModelScales();
            var dark = GalleryPack.build(List.of(jar),
                    List.of(new GalleryPack.Input("fixture:dark#qdarkmesh")), new TreeMap<>(), new ArrayList<>());
            expect(failures, dark.size() == 1
                            && dark.get(0).lightBlock() == -1 && dark.get(0).lightSky() == -1,
                    "captured light: a mesh without lit rows keeps the legacy pin");
            GalleryPack.writeResolvedManifest(manifest, dark);
            List<String> darkLines = Files.readAllLines(manifest, StandardCharsets.UTF_8).stream()
                    .filter(l -> !l.startsWith("#")).toList();
            expect(failures, darkLines.size() == 1 && darkLines.get(0).split("\t", -1).length == 6,
                    "captured light: the legacy manifest stays 6 columns");
            expect(failures, GalleryPack.readResolvedManifest(manifest).get(0).lightBlock() == -1,
                    "captured light: the legacy manifest reads back the legacy pin");
        } finally {
            GalleryPack.setQuadDir(null);
            GalleryPack.resetModelScales();
            deleteRecursively(root);
        }
    }

    /** 14-dz2 THE FLUID ANIMATED RECEIPT: the scan records the still strips
     *  the fluid channel crops (the mcmeta proves the animation), the drain
     *  carries the fluid ids the join's 14-dx-f law matches. */
    private static void fluidAnimatedReceiptSelftest(List<String> failures) throws IOException {
        Path root = Files.createTempDirectory("f2v-fluid-anim");
        try {
            // A 16x48 vertical strip = 3 frames; the mcmeta sibling IS the
            // animation proof. A second 16x48 strip WITHOUT the mcmeta must
            // stay unrecorded (zero pixel heuristics).
            var strip = new java.awt.image.BufferedImage(16, 48,
                    java.awt.image.BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < 48; y++) {
                for (int x = 0; x < 16; x++) strip.setRGB(x, y, 0xFF204080);
            }
            var png = new java.io.ByteArrayOutputStream();
            javax.imageio.ImageIO.write(strip, "png", png);
            Path jar = root.resolve("fixture.jar");
            writeJar(jar, new TreeMap<>(Map.of(
                    "assets/fixture/textures/fluid/goo_still.png", png.toByteArray(),
                    "assets/fixture/textures/fluid/goo_still.png.mcmeta",
                    "{\"animation\":{\"frametime\":4}}".getBytes(StandardCharsets.UTF_8),
                    "assets/fixture/textures/fluid/calm_still.png", png.toByteArray())));
            GalleryPack.resetAnimatedStates();
            TreeMap<String, byte[]> entries = new TreeMap<>();
            List<FluidTexture> textures = scanFluidTextures(List.of(jar), entries, new ArrayList<>());
            expect(failures, textures.stream().anyMatch(t -> t.fluidId().equals("fixture:goo")),
                    "fluid anim: the strip's fluid id joins the texture channel");
            var drained = new java.util.LinkedHashMap<String, Integer>();
            for (String[] row : GalleryPack.drainAnimatedStates()) {
                drained.put(row[0], Integer.parseInt(row[1]));
            }
            expect(failures, Integer.valueOf(3).equals(drained.get("fixture:goo")),
                    "fluid anim: the mcmeta-proven strip records 3 frames (was silent)");
            expect(failures, !drained.containsKey("fixture:calm"),
                    "fluid anim: a strip without the mcmeta stays unrecorded");
        } finally {
            GalleryPack.resetAnimatedStates();
            deleteRecursively(root);
        }
    }

    /** 15-e98 THE PARTICLE-BILLBOARD PASS's own battery: the adopt table
     *  loads (the two-path law), the verified row's sprites extract + host
     *  byte-exact (the sha256 receipt re-verified), the frame-0 model
     *  synthesizes on its own cmd, the manifest writes + reads back — and a
     *  tampered sprite DROPS the row (the honest degradation, named). */
    private static void particleBillboardSelftest(List<String> failures) throws IOException {
        Path root = Files.createTempDirectory("f2v-pbillboard");
        try {
            var sprite = new java.awt.image.BufferedImage(8, 8,
                    java.awt.image.BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < 8; y++) {
                for (int x = 0; x < 8; x++) sprite.setRGB(x, y, 0xFF3060C0);
            }
            var spritePng = new java.io.ByteArrayOutputStream();
            javax.imageio.ImageIO.write(sprite, "png", spritePng);
            var spritePng2 = new java.io.ByteArrayOutputStream();
            sprite.setRGB(0, 0, 0xFF000000);
            javax.imageio.ImageIO.write(sprite, "png", spritePng2);
            String sha0 = sha256Hex(spritePng.toByteArray());
            String sha1 = sha256Hex(spritePng2.toByteArray());
            Path jar = root.resolve("fixture.jar");
            var blockPng = new java.io.ByteArrayOutputStream();
            sprite.setRGB(7, 7, 0xFFFFFFFF);
            javax.imageio.ImageIO.write(sprite, "png", blockPng);
            String shaBlock = sha256Hex(blockPng.toByteArray());
            writeJar(jar, new TreeMap<>(Map.of(
                    "assets/fixture/textures/particle/sparkle_0.png",
                    spritePng.toByteArray(),
                    "assets/fixture/textures/particle/sparkle_1.png",
                    spritePng2.toByteArray(),
                    // 15-e99 the TerrainParticle law's own source: a BLOCK
                    // model's particle texture (the path-name sprite class)
                    "assets/fixture/textures/block/cube.png",
                    blockPng.toByteArray())));
            // the wiring table (the instrument's own shape): one GOOD row
            // (the particle dir), one row whose frame-0 sha does NOT match
            // the jar (tampered), and one BLOCK-PATH row (the e99
            // generalization — the sprite id carries its own textures/ path)
            Path table = root.resolve("particle-adopt-wiring-e99.tsv");
            Files.writeString(table,
                    "fixture:sparkle\tfixture:sparkle_0\t" + sha0
                            + "\tfixture:sparkle_0,fixture:sparkle_1\t" + sha0 + "," + sha1 + "\n"
                            + "fixture:tampered\tfixture:sparkle_0\t" + "0".repeat(64)
                            + "\tfixture:sparkle_0\t" + "0".repeat(64) + "\n"
                            + "fixture:blockish\tfixture:block/cube\t" + shaBlock
                            + "\tfixture:block/cube\t" + shaBlock + "\n",
                    StandardCharsets.UTF_8);
            // the two-path law: the repo-dig path misses, the outDir hit loads
            List<String> tried = loadParticleBillboardTable(
                    root.resolve("no-dig-dir"), root);
            expect(failures, hasParticleBillboardTable(),
                    "pbillboard: the adopt table loads from the pack dir path");
            expect(failures, tried.toString().contains(
                    "particle-adopt-wiring-e99.tsv"),
                    "pbillboard: the load tries the two paths in order");
            TreeMap<String, byte[]> entries = new TreeMap<>();
            List<String> warnings = new ArrayList<>();
            List<ParticleBillboard> rows = scanParticleBillboards(
                    List.of(jar), entries, warnings);
            expect(failures, rows.size() == 2,
                    "pbillboard: the good + block rows serve, the tampered row DROPS (got "
                            + rows.size() + ")");
            expect(failures, rows.get(0).moddedId().equals("fixture:sparkle"),
                    "pbillboard: the surviving row is the verified family");
            expect(failures, rows.get(0).cmd() == 420000.0f,
                    "pbillboard: the own-cmd space (420000+i) allocates from zero");
            expect(failures, rows.get(1).moddedId().equals("fixture:blockish")
                            && rows.get(1).cmd() == 420001.0f,
                    "pbillboard: the block-path row serves on the next own-cmd");
            expect(failures, java.util.Arrays.equals(
                            entries.get("assets/fixture/textures/block/cube.png"),
                            blockPng.toByteArray()),
                    "pbillboard: the block texture hosts at its own jar path, byte-exact");
            expect(failures, rows.get(0).modelRef().equals("c-imagine:pbillboard/p0"),
                    "pbillboard: the model ref carries the wrapper ns");
            expect(failures, java.util.Arrays.equals(
                            entries.get("assets/fixture/textures/particle/sparkle_0.png"),
                            spritePng.toByteArray()),
                    "pbillboard: the hosted sprite is the capture, byte-exact");
            expect(failures, entries.containsKey(
                            "assets/c-imagine/models/pbillboard/p0.json"),
                    "pbillboard: the frame-0 model synthesizes into the pack");
            String model = new String(
                    entries.get("assets/c-imagine/models/pbillboard/p0.json"),
                    StandardCharsets.UTF_8);
            expect(failures, model.contains("minecraft:item/generated")
                            && model.contains("fixture:particle/sparkle_0"),
                    "pbillboard: the model rides item/generated + the family's own texture");
            String blockModel = new String(
                    entries.get("assets/c-imagine/models/pbillboard/p1.json"),
                    StandardCharsets.UTF_8);
            expect(failures, blockModel.contains("fixture:block/cube"),
                    "pbillboard: the block-path row's model references the texture's own resource id");
            expect(failures, warnings.stream().anyMatch(
                            w -> w.contains("fixture:tampered") && w.contains("dropped")),
                    "pbillboard: the tampered row's drop is named in the warnings");
            // the manifest round-trip (the replay's read)
            Path mf = root.resolve("visual-gallery-particles-billboard.tsv");
            Files.writeString(mf,
                    "fixture:sparkle\tfixture:sparkle_0\t420000\tc-imagine:pbillboard/p0\n",
                    StandardCharsets.UTF_8);
            var map = readParticleBillboardManifest(mf);
            expect(failures, Float.valueOf(420000.0f).equals(map.get("fixture:sparkle")),
                    "pbillboard: the manifest reads back id -> cmd");
            expect(failures, map.get("fixture:absent") == null,
                    "pbillboard: an unlisted id rides absent (the honest backlog)");
            // the carry law: the loaded table copies into the pack dir
            copyParticleBillboardTable(root.resolve("carried.tsv"));
            expect(failures, Files.isRegularFile(root.resolve("carried.tsv"))
                            && Files.readString(root.resolve("carried.tsv"),
                            StandardCharsets.UTF_8).startsWith("fixture:sparkle\t"),
                    "pbillboard: the carry law writes the loaded table verbatim");
            particleBillboardTable = List.of();
            // 15-e99 THE NULL-LOOK TABLE's own round-trip: the two-path
            // load, the carry, and the manifest read (the replay's set)
            Path nlTsv = root.resolve("particle-nulllook-e99.tsv");
            Files.writeString(nlTsv,
                    "# the header comments never ride the loaded rows\n"
                            + "fixture:none\tthe zero-data render law (the receipt's own shape)\n",
                    StandardCharsets.UTF_8);
            List<String> nlTried = loadParticleNulllookTable(
                    root.resolve("no-dig-dir"), root);
            expect(failures, hasParticleNulllookTable(),
                    "pnulllook: the route table loads from the pack dir path");
            expect(failures, nlTried.toString().contains(
                    "particle-nulllook-e99.tsv"),
                    "pnulllook: the load tries the two paths in order");
            copyParticleNulllookTable(root.resolve("carried-nulllook.tsv"));
            var nlIds = readParticleNulllookManifest(
                    root.resolve("carried-nulllook.tsv"));
            expect(failures, nlIds.size() == 1 && nlIds.contains("fixture:none"),
                    "pnulllook: the manifest reads back the route id set");
            expect(failures,
                    !readParticleNulllookManifest(
                            root.resolve("absent-nulllook.tsv"))
                            .contains("fixture:none"),
                    "pnulllook: an absent file = the route rides absent");
            particleNulllookTable = List.of();
        } finally {
            particleBillboardTable = List.of();
            particleBillboardWarnings = List.of();
            particleNulllookTable = List.of();
            deleteRecursively(root);
        }
    }

    private static void placeholderLedgerSelftest(List<String> failures) throws IOException {
        Path quads = Files.createTempDirectory("f2v-ph-selftest");
        try {
            // a captured quad whose sprite has NO png in the jars and a
            // non-block path (the items-atlas family): the placeholder branch
            String ghostFace = "fakemod:items/ghost\t0\t-1"
                    + "\t0\t0\t0\t0\t16\t1\t0\t0\t16\t16"
                    + "\t1\t1\t0\t16\t0\t0\t1\t0\t0\t0\n";
            Files.writeString(quads.resolve("ghost.tsv"), ghostFace);
            GalleryPack.resetModelScales();
            GalleryPack.setQuadDir(quads);
            TreeMap<String, byte[]> entries = new TreeMap<>();
            List<String> warnings = new ArrayList<>();
            List<GalleryPack.Resolved> rows = GalleryPack.build(List.of(),
                    List.of(new GalleryPack.Input("fixture:ghosted#qghost")), entries, warnings,
                    Map.of(), new ArrayList<>());
            expect(failures, rows.size() == 1,
                    "placeholder: the ghost-sprite capture resolves to the placeholder composite");
            expect(failures, warnings.stream().anyMatch(w ->
                            w.equals("gallery: quad sprite missing: fakemod:items/ghost")),
                    "placeholder: the warning stays (the diagnostic is visible)");
            var drained = GalleryPack.drainPlaceholderUses();
            expect(failures, drained.size() == 1
                            && "fakemod:items/ghost".equals(drained.getFirst()[0])
                            && "fixture:ghosted#qghost".equals(drained.getFirst()[1])
                            && "1".equals(drained.getFirst()[2]),
                    "placeholder: the ledger names the sprite + the state context");
            Path tsv = quads.resolve("placeholders.tsv");
            GalleryPack.writePlaceholderLedger(drained, tsv);
            List<String> lines = Files.readAllLines(tsv);
            expect(failures, lines.size() == 2
                            && lines.getFirst().equals("sprite\tcontext\tuses")
                            && lines.get(1).equals("fakemod:items/ghost\tfixture:ghosted#qghost\t1"),
                    "placeholder: the ledger TSV carries the header + the named row");
            expect(failures, GalleryPack.drainPlaceholderUses().isEmpty(),
                    "placeholder: the drain clears the accumulator");
        } finally {
            GalleryPack.resetModelScales();
            deleteRecursively(quads);
        }
    }

    private static void capturedMaterialAlphaSelftest(List<String> failures) throws IOException {
        Path quads = Files.createTempDirectory("f2v-material-alpha");
        try {
            ObjMesh.resetBaker();
            GalleryPack.resetModelScales();
            GalleryPack.setQuadDir(quads);
            var entries = new TreeMap<String, byte[]>();
            var image = new java.awt.image.BufferedImage(16, 16,
                    java.awt.image.BufferedImage.TYPE_INT_ARGB);
            int[] alphas = {0, 25, 26, 128, 255};
            for (int y = 0; y < 16; y++) {
                for (int x = 0; x < 16; x++) {
                    image.setRGB(x, y, (alphas[Math.min(4, x / 3)] << 24) | 0x123456);
                }
            }
            var png = new java.io.ByteArrayOutputStream();
            javax.imageio.ImageIO.write(image, "png", png);
            String sprite = "fixture:block/shared_alpha";
            entries.put(GalleryPack.spritePathPng(sprite), png.toByteArray());
            String geometry = sprite + "\t0\t-1"
                    + "\t0\t0\t0\t0\t16\t1\t0\t0\t16\t16"
                    + "\t1\t1\t0\t16\t0\t0\t1\t0\t0\t0"
                    + "\t1".repeat(12) + "\t1".repeat(4);
            StringBuilder mesh = new StringBuilder();
            String[] materials = {"solid", "cutout", "translucent"};
            for (String material : materials) mesh.append(geometry).append('\t').append(material)
                    .append("\t0\t15\n");
            Files.writeString(quads.resolve("alpha.tsv"), mesh.toString());
            var rows = GalleryPack.build(List.of(), List.of(new GalleryPack.Input("fixture:alpha#qalpha")),
                    entries, new ArrayList<>(), Map.of(), new ArrayList<>());
            expect(failures, rows.size() == 1, "material alpha: shared-sprite fixture resolves");
            if (rows.isEmpty()) return;
            ObjMesh.flushBaker(GalleryPack.WRAPPER_NS, entries);
            JsonObject node = GalleryPack.itemNode(rows.getFirst().modelRef());
            expect(failures, node.getAsJsonArray("models").size() == 3,
                    "material alpha: each native material retains its face");
            for (int i = 0; i < materials.length; i++) {
                JsonObject draw = node.getAsJsonArray("models").get(i).getAsJsonObject();
                JsonObject model = JsonParser.parseString(new String(entries.get("assets/"
                        + draw.get("model").getAsString().replace(":", "/models/") + ".json"),
                        StandardCharsets.UTF_8)).getAsJsonObject();
                JsonObject face = model.getAsJsonArray("elements").get(0).getAsJsonObject()
                        .getAsJsonObject("faces").getAsJsonObject("south");
                String texture = model.getAsJsonObject("textures")
                        .get(face.get("texture").getAsString().substring(1)).getAsString();
                var sheet = decodePng(entries.get(GalleryPack.spritePathPng(texture)));
                JsonArray uv = face.getAsJsonArray("uv");
                double u0 = uv.get(0).getAsDouble(), u1 = uv.get(2).getAsDouble();
                double v0 = uv.get(1).getAsDouble(), v1 = uv.get(3).getAsDouble();
                for (int j = 0; j < alphas.length; j++) {
                    int x = (int) Math.floor((u0 + (j * 3 + 1.5) / 16 * (u1 - u0)) * sheet.getWidth() / 16);
                    int y = (int) Math.floor((v0 + v1) * .5 * sheet.getHeight() / 16);
                    int pixel = sheet.getRGB(x, y);
                    int expected = i == 0 ? 255 : i == 1 ? (alphas[j] >= 26 ? 255 : 0) : alphas[j];
                    expect(failures, (pixel >>> 24) == expected && (pixel & 0x00ffffff) == 0x123456,
                            "material alpha: native " + materials[i] + " alpha=" + alphas[j]
                                    + " preserves RGB and effective opacity, got " + Integer.toHexString(pixel));
                }
            }
            expect(failures, java.util.Arrays.equals(entries.get(GalleryPack.spritePathPng(sprite)), png.toByteArray()),
                    "material alpha: shared raw sprite is not modified");
        } finally {
            ObjMesh.resetBaker();
            GalleryPack.resetModelScales();
            GalleryPack.setQuadDir(null);
            deleteRecursively(quads);
        }
    }

    /**
     * The item-channel composite for one model, or null (the raw model stays) when the composite
     * builder cannot read it. Allocated items and display blocks reach every model a modpack
     * ships, including NeoForge forms the gallery manifest never fed it (measured: a texture
     * entry given as an object aborted the whole gallery seed build); one model must not.
     */
    private static String safeItemComposite(List<Path> jars, String ref, int no,
                                            TreeMap<String, byte[]> entries, List<String> warnings) throws IOException {
        return safeItemComposite(jars, ref, no, entries, warnings, Map.of(), null, null);
    }

    /** The world-lit display variant (docs/bugs.md #5): the DISPLAY-family composites ride
     *  no {@code light_emission} floor — the plugin's live world brightness lights them. */
    private static String safeItemComposite(List<Path> jars, String ref, int no,
                                            TreeMap<String, byte[]> entries, List<String> warnings,
                                            boolean worldLit) throws IOException {
        return safeItemComposite(jars, ref, no, entries, warnings, Map.of(), null, null, worldLit);
    }

    /** The tint-capable overload (14-e307): the item channel's own route —
     *  the table rows ride the composite's hosted PRIVATE copies; an empty
     *  table = byte-identical. The other lanes (equipment, select panels)
     *  keep the 5-arg form (no table, no tint). */
    private static String safeItemComposite(List<Path> jars, String ref, int no,
                                            TreeMap<String, byte[]> entries, List<String> warnings,
                                            Map<String, double[]> itemTintTable, String itemId,
                                            List<String> tintBakeLog) throws IOException {
        return safeItemComposite(jars, ref, no, entries, warnings,
                itemTintTable, itemId, tintBakeLog, false);
    }

    /** The full shape with the world-lit flag (docs/bugs.md #5, see the 6-arg overload). */
    private static String safeItemComposite(List<Path> jars, String ref, int no,
                                            TreeMap<String, byte[]> entries, List<String> warnings,
                                            Map<String, double[]> itemTintTable, String itemId,
                                            List<String> tintBakeLog, boolean worldLit) throws IOException {
        try {
            return GalleryPack.synthesizeItemComposite(jars, ref, no, entries, warnings,
                    itemTintTable, itemId, tintBakeLog, worldLit);
        } catch (RuntimeException e) {
            warnings.add("item composite skipped for " + ref + ": " + e);
            return null;
        }
    }

    /**
     * The mushroom family and the back-compatible note keys: the key/state round trip, the
     * ledger text, the opt-in planner, and the multipart rewrite evaluated mask by mask.
     */
    private static void mushroomSelftest(List<String> failures) {
        VisualBlock note = new VisualBlock("fakemod:n", "harp", 5);
        expect(failures, "harp:5".equals(note.key()) && "harp:5".equals(carrierKeyOf(carrierState(note)))
                        && carrierState(note).equals("minecraft:note_block[instrument=harp,note=5]"),
                "note key and state keep the note_block form");
        expect(failures, "harp:5".equals(carrierKeyOf("minecraft:note_block[instrument=harp,note=5,powered=true]")),
                "a powered note block reads the same note key");
        expect(failures, carrierKeyOf("minecraft:stone") == null, "a plain block is no carrier");
        VisualBlock north = new VisualBlock("fakemod:m", "brown_mushroom_block", 1);
        expect(failures, "brown_mushroom_block:100000".equals(north.key())
                        && north.isMushroom() && !note.isMushroom(),
                "a mushroom key carries its six face bits, NESWUD order");
        expect(failures, "minecraft:brown_mushroom_block[north=true,east=false,south=false,west=false,up=false,down=false]"
                        .equals(carrierState(north)), "a mushroom carrier is placed with its six faces");
        expect(failures, "brown_mushroom_block:100000".equals(carrierKeyOf(carrierState(north))),
                "a placed mushroom reads back to its key");
        expect(failures, parseBlockRows(List.of("fakemod:n\tharp\t5")).equals(List.of(note)),
                "a three-column note ledger row parses as before");
        List<VisualBlock> rows = parseBlockRows(List.of("fakemod:m\tbrown_mushroom_block\t100000",
                "fakemod:bad\tbrown_mushroom_block\t10000", "fakemod:x\tred_mushroom_block\t1x0000"));
        expect(failures, rows.equals(List.of(north)), "a mushroom row needs six bits; bad rows drop");
        List<VisualBlock> round = parseBlockRows(List.of(blockRowsText("", List.of(note, north)).split("\n")));
        expect(failures, round.equals(List.of(north, note)), "the ledger text round-trips note and mushroom rows");
        expect(failures, parseBlockRows(List.of("fakemod:def\tbrown_mushroom_block\t111111")).isEmpty(),
                "a manifest mushroom row on the placed default is refused");
        expect(failures, MUSHROOM_CAPACITY == 186, "three hosts, sixty-two masks each");
        List<String> many = new ArrayList<>();
        for (int i = 0; i < CARRIER_CAPACITY + 3; i++) {
            many.add(String.format("fakemod:b%04d", i));
        }
        CarrierPlan off = planCarriers(many, List.of(), List.of(), false);
        expect(failures, off.effective().size() == CARRIER_CAPACITY + 3
                        && off.effective().stream().noneMatch(VisualBlock::isMushroom)
                        && off.effective().stream().filter(VisualBlock::isDisplay).count() == 3,
                "the switch off: the note slots, then the display family takes the three overflow blocks");
        CarrierPlan over = planCarriers(many, List.of(), List.of(), true);
        expect(failures, over.effective().size() == CARRIER_CAPACITY + 3
                        && over.effective().stream().filter(VisualBlock::isMushroom).count() == 3
                        && over.effective().stream().anyMatch(b -> b.moddedBlockId().equals("fakemod:b0648")
                        && b.key().equals("brown_mushroom_block:100000")),
                "the first mushroom slot is brown mask 1, after every note slot");
        expect(failures, over.effective().stream().filter(VisualBlock::isMushroom)
                        .allMatch(b -> b.note() >= MUSHROOM_MASK_MIN && b.note() <= MUSHROOM_MASK_MAX),
                "no mushroom slot is ever the placed default (63) or the all-false interior (0)");
        CarrierPlan again = planCarriers(many, List.of(), over.ledger(), true);
        expect(failures, again.effective().equals(over.effective()), "a mushroom slot survives a restart");
        CarrierPlan dropped = planCarriers(List.of("fakemod:z"), List.of(),
                List.of(new VisualBlock("fakemod:z", "brown_mushroom_block", 0)), false);
        expect(failures, dropped.effective().stream().noneMatch(VisualBlock::isMushroom)
                        && dropped.notes().stream().anyMatch(n -> n.contains("malformed")),
                "a ledger mushroom row on the default state is malformed, not kept");

        // the rewrite: every mask, evaluated against the output parts, matches vanilla except the carriers
        StringBuilder vanilla = new StringBuilder("{\"multipart\":[");
        for (int i = 0; i < MUSHROOM_FACES.size(); i++) {
            String f = MUSHROOM_FACES.get(i);
            vanilla.append(i == 0 ? "" : ",")
                    .append("{\"apply\":{\"model\":\"minecraft:block/skin_").append(f).append("\"},\"when\":{\"")
                    .append(f).append("\":\"true\"}},")
                    .append("{\"apply\":{\"model\":\"minecraft:block/inside_").append(f).append("\"},\"when\":{\"")
                    .append(f).append("\":\"false\"}}");
        }
        vanilla.append("]}");
        Map<Integer, String> carriers = new TreeMap<>(Map.of(1, "fakemod:block/c1", 42, "fakemod:block/c42",
                63 - 1, "fakemod:block/c62"));
        String out = mushroomBlockState(vanilla.toString(), carriers);
        expect(failures, out != null, "the vanilla multipart rewrites");
        if (out != null) {
            JsonObject root = JsonParser.parseString(out).getAsJsonObject();
            boolean ok = true;
            for (int mask = 0; mask < 64; mask++) {
                List<String> got = new ArrayList<>();
                for (JsonElement el : root.getAsJsonArray("multipart")) {
                    JsonObject part = el.getAsJsonObject();
                    if (partMatches(part.get("when"), mask)) {
                        got.add(part.getAsJsonObject("apply").get("model").getAsString());
                    }
                }
                List<String> want = new ArrayList<>();
                if (carriers.containsKey(mask)) {
                    want.add(carriers.get(mask));
                } else {
                    for (int i = 0; i < MUSHROOM_FACES.size(); i++) {
                        boolean on2 = (mask >> i & 1) == 1;
                        want.add("minecraft:block/" + (on2 ? "skin_" : "inside_") + MUSHROOM_FACES.get(i));
                    }
                }
                Collections.sort(got);
                Collections.sort(want);
                if (!got.equals(want)) {
                    ok = false;
                }
            }
            expect(failures, ok, "the rewritten blockstate renders vanilla on every non-carrier mask and the carrier alone on its own");
        }
        expect(failures, mushroomBlockState("{\"variants\":{}}", carriers) == null,
                "a variants blockstate is not rewritten (the carriers drop instead)");
    }

    /** Evaluates a multipart {@code when} (absent, one property map, or {"OR": [maps]}) against a mushroom mask. */
    private static boolean partMatches(JsonElement when, int mask) {
        if (when == null) {
            return true;
        }
        JsonObject w = when.getAsJsonObject();
        if (w.has("OR")) {
            for (JsonElement alt : w.getAsJsonArray("OR")) {
                if (partMatches(alt, mask)) {
                    return true;
                }
            }
            return false;
        }
        for (Map.Entry<String, JsonElement> c : w.entrySet()) {
            boolean bit = (mask >> MUSHROOM_FACES.indexOf(c.getKey()) & 1) == 1;
            if (bit != c.getValue().getAsString().equals("true")) {
                return false;
            }
        }
        return true;
    }

    /** Carrier allocation: the pure planner, stability, manifest precedence, overflow, blockstate default. */
    /** The allocated-item channel: keys, candidates, the jar scan and the ledger, all pure over fixtures. */
    private static void itemAllocationSelftest(List<String> failures) throws IOException {
        expect(failures, allocatedItemModel("create:brass/ingot").equals("c-imagine:create/brass/ingot"),
                "allocated item_model key is c-imagine:<ns>/<path>");
        expect(failures, "create:brass/ingot".equals(moddedIdOfItemModel("c-imagine:create/brass/ingot")),
                "the item_model key inverts to the mod id");
        expect(failures, moddedIdOfItemModel("minecraft:paper") == null,
                "a vanilla item_model is not an allocated id");
        expect(failures, moddedIdOfItemModel("c-imagine:create") == null,
                "a c-imagine key without a path is not an allocated id");
        expect(failures, allocatedItemDefPath("create:brass_ingot").equals("assets/c-imagine/items/create/brass_ingot.json"),
                "the allocated items/ definition path");
        expect(failures, allocatedItemName("create:brass/ingot_block").equals("Ingot Block"),
                "the allocated item name is the title-cased leaf of the id");
        List<String> candidates = itemCandidates(
                List.of("create:wrench", "fakemod:gem", "minecraft:paper", "c-imagine:x/y", "create:manual_row",
                        "Bad:Id", "create:../x", "nocolon", "fakemod:gem"),
                List.of("create:manual_row"));
        expect(failures, candidates.equals(List.of("create:wrench", "fakemod:gem")),
                "candidates are plain, unowned, not vanilla, not ours, sorted and unique");
        expect(failures, new ItemTally(3, 2, 1).resolved() == 5, "the tally resolves manifest plus allocated");
        Path tmp = Files.createTempDirectory("f2v-items-selftest");
        try {
            TreeMap<String, byte[]> jarEntries = new TreeMap<>();
            jarEntries.put("assets/fakemod/models/item/gem.json", "{}".getBytes(StandardCharsets.UTF_8));
            jarEntries.put("assets/fakemod/models/item/sub/deep.json", "{}".getBytes(StandardCharsets.UTF_8));
            jarEntries.put("assets/fakemod/models/block/rock.json", "{}".getBytes(StandardCharsets.UTF_8));
            jarEntries.put("assets/fakemod/textures/item/gem.png", "x".getBytes(StandardCharsets.UTF_8));
            jarEntries.put("assets/minecraft/models/item/stone.json", "{}".getBytes(StandardCharsets.UTF_8));
            Path jar = tmp.resolve("items-fixture-1.0.jar");
            writeJar(jar, jarEntries);
            expect(failures, discoverItemIds(List.of(jar)).equals(Set.of("fakemod:gem", "fakemod:sub/deep")),
                    "the jar scan finds item models only: no block, texture or vanilla model");
            List<String> ids = List.of("fakemod:gem", "fakemod:sub/deep");
            Files.writeString(tmp.resolve(ALLOCATED_ITEMS), allocatedText(ids), StandardCharsets.UTF_8);
            expect(failures, readAllocatedItems(tmp).equals(ids),
                    "the allocated ledger round-trips through its text form");
            expect(failures, readAllocatedItems(tmp.resolve("absent")).isEmpty(),
                    "a missing ledger reads as no allocated items");
        } finally {
            deleteRecursively(tmp);
        }
    }

    private static void itemBarManifestSelftest(List<String> failures) throws IOException {
        Path root = Files.createTempDirectory("f2v-itembar");
        try {
            // The parse laws: comments and blanks skipped, one id per line,
            // a tab-suffixed row keeps its first column, malformed empties
            // dropped, the set dedupes.
            Path tsv = root.resolve("visual-bars-items.tsv");
            Files.writeString(tsv,
                    "# the header comment rides\n"
                    + "\n"
                    + "mekanism:jetpack\n"
                    + "ae2:charged_staff\tthe tab tail stays ignored\n"
                    + "mekanism:jetpack\tthe duplicate dedupes\n"
                    + "\t an empty first column drops\n",
                    StandardCharsets.UTF_8);
            java.util.Set<String> parsed = readBarManifest(tsv);
            expect(failures, parsed.size() == 2
                            && parsed.contains("mekanism:jetpack")
                            && parsed.contains("ae2:charged_staff"),
                    "item bar manifest: ids parse, comments/blanks/tab-tails/duplicates ride the laws");
            // The absent-file contract: no file = no bars = byte-identical fill.
            expect(failures, !Files.isRegularFile(root.resolve("absent.tsv")),
                    "item bar manifest: absent file is the caller's empty-set contract");
            // The repo's own measured table parses (21 rows when it rides the
            // tree; a branch without it keeps the contract silently).
            Path repo = Path.of("scripts", "f2v", "visual-bars-items.tsv");
            if (Files.isRegularFile(repo)) {
                java.util.Set<String> rows = readBarManifest(repo);
                expect(failures, rows.size() >= 21 && rows.contains("mekanism:meka_tool")
                                && rows.contains("ae2:portable_item_cell_64k")
                                && rows.contains("create:netherite_backtank"),
                        "item bar manifest: the measured 21-row table parses (mekanism/ae2/create)");
            }
        } finally {
            deleteRecursively(root);
        }
    }

    private static void itemWrapperGuiLightSelftest(List<String> failures) throws IOException {
        Path root = Files.createTempDirectory("f2v-guilight");
        try {
            // The measured 26.3 vanilla assets: block/block carries
            // "gui_light": "side", item/generated carries "front" (the stubs
            // mirror both); a chain with the key nowhere rides the
            // deserializer default "side". The item composite wrapper must
            // carry the chain-resolved value (the inv lane renders it in
            // GUI — a forced side re-shades front-lit meshes).
            var png = new java.io.ByteArrayOutputStream();
            javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(4, 4,
                    java.awt.image.BufferedImage.TYPE_INT_ARGB), "png", png);
            TreeMap<String, byte[]> jarEntries = new TreeMap<>();
            jarEntries.put("assets/minecraft/models/block/block.json",
                    ("{\"gui_light\": \"side\", \"display\": {\"gui\": {\"rotation\": [30, 225, 0], "
                    + "\"translation\": [0, 0, 0], \"scale\": [0.625, 0.625, 0.625]}}}")
                            .getBytes(StandardCharsets.UTF_8));
            jarEntries.put("assets/minecraft/models/item/generated.json",
                    "{\"gui_light\": \"front\"}".getBytes(StandardCharsets.UTF_8));
            jarEntries.put("assets/fixture/textures/block/glass.png", png.toByteArray());
            jarEntries.put("assets/fixture/models/item/flat_thing.json",
                    ("{\"parent\": \"minecraft:item/generated\", "
                    + "\"textures\": {\"all\": \"fixture:block/glass\"}, "
                    + "\"elements\": [{\"from\": [0,0,0], \"to\": [16,16,16], "
                    + "\"faces\": {\"north\": {\"texture\": \"#all\", \"uv\": [0,0,16,16]}}}]}")
                            .getBytes(StandardCharsets.UTF_8));
            jarEntries.put("assets/minecraft/models/block/cube_all.json",
                    ("{\"parent\": \"block/cube\", "
                    + "\"textures\": {\"particle\": \"#all\", \"down\": \"#all\", \"up\": \"#all\", "
                    + "\"north\": \"#all\", \"east\": \"#all\", \"south\": \"#all\", \"west\": \"#all\"}}")
                            .getBytes(StandardCharsets.UTF_8));
            jarEntries.put("assets/minecraft/models/block/cube.json",
                    ("{\"parent\": \"block/block\", "
                    + "\"textures\": {\"particle\": \"#down\"}, "
                    + "\"elements\": [{\"from\": [0,0,0], \"to\": [16,16,16], "
                    + "\"faces\": {\"down\": {\"texture\": \"#down\", \"cullface\": \"down\"}, "
                    + "\"up\": {\"texture\": \"#up\", \"cullface\": \"up\"}, "
                    + "\"north\": {\"texture\": \"#north\", \"cullface\": \"north\"}, "
                    + "\"south\": {\"texture\": \"#south\", \"cullface\": \"south\"}, "
                    + "\"west\": {\"texture\": \"#west\", \"cullface\": \"west\"}, "
                    + "\"east\": {\"texture\": \"#east\", \"cullface\": \"east\"}}}]}")
                            .getBytes(StandardCharsets.UTF_8));
            jarEntries.put("assets/fixture/models/item/side_thing.json",
                    ("{\"parent\": \"block/cube_all\", "
                    + "\"textures\": {\"all\": \"fixture:block/glass\"}}")
                            .getBytes(StandardCharsets.UTF_8));
            jarEntries.put("assets/fixture/models/item/own_thing.json",
                    ("{\"textures\": {\"all\": \"fixture:block/glass\"}, "
                    + "\"elements\": [{\"from\": [0,0,0], \"to\": [16,16,16], "
                    + "\"faces\": {\"north\": {\"texture\": \"#all\", \"uv\": [0,0,16,16]}}}]}")
                            .getBytes(StandardCharsets.UTF_8));
            // 14-e320 THE BEWLR CLASS: a display block with NO elements
            // anywhere in the chain — the geometry lives in the custom
            // renderer the vanilla item model never sees. The shape is the
            // measured energy cube's own json (a display.gui on the item
            // level, parent dead-ends fast). The old itemGuiDisplay guard
            // dropped this display -> the #302 identity drew the captured
            // mesh FLAT while the truth inventory renders the BEWLR
            // geometry through the chain's gui display.
            jarEntries.put("assets/fixture/models/item/bewlr_thing.json",
                    ("{\"parent\": \"minecraft:item/generated\", "
                    + "\"display\": {\"gui\": {\"rotation\": [30, 315, 0], "
                    + "\"translation\": [0, 0, 0], \"scale\": [0.625, 0.625, 0.625]}}}")
                            .getBytes(StandardCharsets.UTF_8));
            Path jar = root.resolve("fixture.jar");
            writeJar(jar, jarEntries);
            // the composite builder receives the ITEM MODEL ref (the item/
            // path segment included — the item id's model lives at
            // assets/<ns>/models/item/<path>.json)
            String[] refs = {"fixture:item/flat_thing", "fixture:item/side_thing", "fixture:item/own_thing"};
            String[] expected = {"front", "side", "side"};
            for (int i = 0; i < refs.length; i++) {
                ObjMesh.resetBaker();
                GalleryPack.resetJarCache();
                GalleryPack.resetModelScales();
                TreeMap<String, byte[]> entries = new TreeMap<>();
                List<String> warnings = new ArrayList<>();
                String ref = GalleryPack.synthesizeItemComposite(List.of(jar), refs[i], i,
                        entries, warnings);
                expect(failures, ref != null, "gui light: chain resolves " + refs[i]
                        + (ref == null ? " warnings=" + warnings : ""));
                if (ref == null) {
                    continue;
                }
                ObjMesh.flushBaker(GalleryPack.WRAPPER_NS, entries);
                JsonObject model = JsonParser.parseString(new String(entries.get(
                        "assets/c-imagine/models/items/i" + i + ".json"),
                        StandardCharsets.UTF_8)).getAsJsonObject();
                expect(failures, model.has("gui_light") && expected[i].equals(
                                model.get("gui_light").getAsString()),
                        "gui light: wrapper carries the chain-resolved value " + refs[i]);
                boolean allLit = true;
                for (JsonElement el : model.getAsJsonArray("elements")) {
                    JsonObject eo = el.getAsJsonObject();
                    allLit &= eo.has("light_emission") && eo.get("light_emission").getAsInt() == 15;
                }
                expect(failures, allLit,
                        "gui light: the wrapper elements ride light_emission=15 (the captured-colors identity) "
                                + refs[i]);
                // THE 14-e299 GUI DISPLAY LAW: the wrapper carries the
                // chain-resolved display.gui — a block-model chain (cube_all
                // -> block/block) inherits the vanilla iso pose, a flat
                // chain (item/generated, no parent) falls back to the
                // identity. The inv lane measured the flat-vs-iso disease on
                // the identity-forced block items (bop black_sandstone ae
                // 221242, edge energy 8617 vs the truth's 68987).
                JsonObject disp = model.has("display") && model.getAsJsonObject("display").has("gui")
                        ? model.getAsJsonObject("display").getAsJsonObject("gui") : null;
                expect(failures, disp != null, "gui display: the wrapper carries a gui block " + refs[i]);
                if (disp != null) {
                    JsonArray erot = disp.has("rotation") ? disp.getAsJsonArray("rotation") : null;
                    JsonArray escale = disp.has("scale") ? disp.getAsJsonArray("scale") : null;
                    if (refs[i].endsWith("side_thing")) {
                        expect(failures, erot != null && erot.get(0).getAsInt() == 30
                                        && erot.get(1).getAsInt() == 225 && erot.get(2).getAsInt() == 0,
                                "gui display: the block-model chain inherits the vanilla iso rotation " + refs[i]);
                        expect(failures, escale != null && escale.get(0).getAsDouble() == 0.625,
                                "gui display: the block-model chain inherits the vanilla 0.625 scale " + refs[i]);
                    } else {
                        expect(failures, erot != null && erot.get(0).getAsInt() == 0
                                        && erot.get(1).getAsInt() == 0 && erot.get(2).getAsInt() == 0,
                                "gui display: the display-less chain keeps the #302 identity " + refs[i]);
                    }
                }
            }
            // THE 14-e299 QUAD-PATH PLUMBING: itemGuiDisplay resolves the
            // same chain law for the dump-mesh item models (the candidates:
            // models/item/<path>, then models/<path>) — the block-model
            // chain resolves the vanilla iso, the flat chain resolves null.
            List<String> dispWarnings = new ArrayList<>();
            JsonObject sideDisp = GalleryPack.itemGuiDisplay(List.of(jar), "fixture:side_thing", dispWarnings);
            expect(failures, sideDisp != null && sideDisp.has("rotation")
                            && sideDisp.getAsJsonArray("rotation").get(0).getAsInt() == 30,
                    "gui display: itemGuiDisplay resolves the block-model chain for the quad path");
            JsonObject flatDisp = GalleryPack.itemGuiDisplay(List.of(jar), "fixture:flat_thing", dispWarnings);
            expect(failures, flatDisp == null,
                    "gui display: itemGuiDisplay resolves null for the display-less flat chain");
            // THE 14-e320 DISPLAY-WITHOUT-ELEMENTS LAW: the BEWLR chain
            // (display present, elements nowhere) resolves the display —
            // the pose the truth inventory applies to the BEWLR geometry
            // (the #674 inv census: ~60 of the 94 non-toast red slots rode
            // this dropped display). The identity contract stays: a chain
            // with no display block anywhere still resolves null.
            JsonObject bewlrDisp = GalleryPack.itemGuiDisplay(List.of(jar), "fixture:bewlr_thing", dispWarnings);
            expect(failures, bewlrDisp != null && bewlrDisp.has("rotation")
                            && bewlrDisp.getAsJsonArray("rotation").get(0).getAsInt() == 30
                            && bewlrDisp.getAsJsonArray("rotation").get(1).getAsInt() == 315
                            && bewlrDisp.getAsJsonArray("scale").get(0).getAsDouble() == 0.625,
                    "gui display: itemGuiDisplay resolves the display-without-elements chain (the BEWLR class)");
            JsonObject absentDisp = GalleryPack.itemGuiDisplay(List.of(jar), "fixture:no_such_item", dispWarnings);
            expect(failures, absentDisp == null,
                    "gui display: itemGuiDisplay resolves null for an unresolvable id (today's identity)");
            // THE 14-e303 QUAD-PATH GUI LIGHT: itemGuiLight resolves the
            // chain-resolved gui_light on the same candidate walk — the flat
            // chain (item/generated) carries "front", the block-model chain
            // (cube_all -> block/block) carries "side". The quad wrappers
            // inherited side for every item; the flat sprites measured a
            // uniform truth/ours x1.92 (MAD 0.004-0.011) in the GUI while
            // GREEN on the wall lane — the wrapper must carry the chain's
            // value exactly like the composite path has since 14-e301.
            String sideLight = GalleryPack.itemGuiLight(List.of(jar), "fixture:side_thing", dispWarnings);
            expect(failures, "side".equals(sideLight),
                    "gui light: itemGuiLight resolves the block-model chain side for the quad path");
            String flatLight = GalleryPack.itemGuiLight(List.of(jar), "fixture:flat_thing", dispWarnings);
            expect(failures, "front".equals(flatLight),
                    "gui light: itemGuiLight resolves the flat chain front for the quad path");
            String absentLight = GalleryPack.itemGuiLight(List.of(jar), "fixture:no_such_item", dispWarnings);
            expect(failures, absentLight == null,
                    "gui light: itemGuiLight resolves null for an unresolvable id (today's inheritance)");
            // THE WRAPPER EMISSION: the dump-mesh wrapper carries the
            // chain-resolved gui_light next to its display block — a flat
            // fixture item emits "front" (the fix the inv lane needs), the
            // block-model fixture emits "side" (render-identical to the
            // old inheritance).
            Path quadRoot = Files.createTempDirectory("f2v-guilight-quad");
            try {
                String face = "fixture:block/glass\t1\t-1"
                        + "\t0\t0\t0\t0\t0\t16\t0\t0\t16\t0"
                        + "\t16\t16\t0\t16\t16\t0\t16\t0\t0\t16";
                for (String[] fix : new String[][]{{"flat_thing", "front"}, {"side_thing", "side"},
                        {"bewlr_thing", "front"}}) {
                    ObjMesh.resetBaker();
                    GalleryPack.resetJarCache();
                    GalleryPack.resetModelScales();
                    GalleryPack.setQuadDir(quadRoot);
                    Files.writeString(quadRoot.resolve("items.tsv"),
                            "fixture:" + fix[0] + "\tlightmesh\n");
                    Files.writeString(quadRoot.resolve("lightmesh.tsv"), face + "\n");
                    TreeMap<String, byte[]> quadEntries = new TreeMap<>();
                    String qref = GalleryPack.synthesizeItemQuads(List.of(jar),
                            "fixture:" + fix[0], 0, quadEntries, new ArrayList<>());
                    expect(failures, qref != null,
                            "gui light: the quad fixture resolves " + fix[0]);
                    if (qref == null) {
                        continue;
                    }
                    ObjMesh.flushBaker(GalleryPack.WRAPPER_NS, quadEntries);
                    JsonObject qmodel = JsonParser.parseString(new String(quadEntries.get(
                            "assets/c-imagine/models/items/i0.json"), StandardCharsets.UTF_8))
                            .getAsJsonObject();
                    expect(failures, qmodel.has("gui_light") && fix[1].equals(
                                    qmodel.get("gui_light").getAsString()),
                            "gui light: the quad wrapper carries the chain-resolved value "
                                    + fix[0] + " -> " + fix[1]);
                    // THE 14-e320 WRAPPER EMISSION: the BEWLR fixture's
                    // wrapper carries the chain display over the mesh — the
                    // iso pose rides the GUI draw; the flat fixtures keep
                    // the identity display (byte-identical today).
                    JsonObject qdisp = qmodel.has("display") && qmodel.getAsJsonObject("display").has("gui")
                            ? qmodel.getAsJsonObject("display").getAsJsonObject("gui") : null;
                    if (fix[0].equals("bewlr_thing")) {
                        expect(failures, qdisp != null && qdisp.has("rotation")
                                        && qdisp.getAsJsonArray("rotation").get(0).getAsInt() == 30
                                        && qdisp.getAsJsonArray("rotation").get(1).getAsInt() == 315,
                                "gui display: the quad wrapper carries the BEWLR chain pose");
                    }
                }
            } finally {
                GalleryPack.setQuadDir(null);
                GalleryPack.resetJarCache();
                ObjMesh.resetBaker();
                GalleryPack.resetModelScales();
                deleteRecursively(quadRoot);
            }
        } finally {
            GalleryPack.resetJarCache();
            ObjMesh.resetBaker();
            GalleryPack.resetModelScales();
            deleteRecursively(root);
        }
    }

    private static void carrierSelftest(List<String> failures) {
        mushroomSelftest(failures);
        VisualBlock manifestRock = new VisualBlock("fakemod:rock", "creeper", 13);
        // an earlier boot's ledger: old keeps harp:5; gone is in no jar any more
        List<VisualBlock> ledger = List.of(new VisualBlock("fakemod:old", "harp", 5),
                new VisualBlock("fakemod:gone", "trumpet", 3));
        List<String> found = List.of("fakemod:rock", "fakemod:new", "fakemod:old");
        CarrierPlan p = planCarriers(found, List.of(manifestRock), ledger);
        expect(failures, p.effective().stream().anyMatch(b -> b.moddedBlockId().equals("fakemod:rock")
                && slotKey(b).equals("creeper:13")), "manifest row keeps its slot");
        expect(failures, p.effective().stream().anyMatch(b -> b.moddedBlockId().equals("fakemod:old")
                && slotKey(b).equals("harp:5")), "ledger slot survives a restart");
        expect(failures, p.effective().stream().anyMatch(b -> b.moddedBlockId().equals("fakemod:new")
                && slotKey(b).equals("harp:1")), "a new block takes the lowest free slot");
        expect(failures, p.effective().size() == 3, "a block no jar carries is reserved, not emitted");
        expect(failures, p.ledger().stream().anyMatch(b -> b.moddedBlockId().equals("fakemod:gone")
                && slotKey(b).equals("trumpet:3")), "a vanished block keeps its reservation");
        CarrierPlan again = planCarriers(found, List.of(manifestRock), p.ledger());
        expect(failures, again.effective().equals(p.effective()) && again.ledger().equals(p.ledger()),
                "a second plan from the written ledger is identical");
        CarrierPlan taken = planCarriers(List.of("fakemod:y"), List.of(new VisualBlock("fakemod:x", "harp", 1)),
                List.of(new VisualBlock("fakemod:y", "harp", 1)));
        expect(failures, taken.effective().size() == 2 && taken.effective().stream()
                .filter(b -> b.moddedBlockId().equals("fakemod:y")).allMatch(b -> !slotKey(b).equals("harp:1")),
                "a manifest row takes a ledger slot and the ledger block moves");
        expect(failures, taken.notes().stream().anyMatch(n -> n.contains("reallocated")), "the move is logged");
        CarrierPlan tier0 = planCarriers(List.of("ae2:a_block", "create:z_block"), List.of(), List.of());
        expect(failures, tier0.effective().stream().anyMatch(b -> b.moddedBlockId().equals("create:z_block")
                && slotKey(b).equals("harp:1")), "a Tier 0 mod takes the first slot ahead of ae2");
        List<String> many = new ArrayList<>();
        for (int i = 0; i < CARRIER_CAPACITY + 5; i++) {
            many.add(String.format("fakemod:b%04d", i));
        }
        CarrierPlan full = planCarriers(many, List.of(), List.of());
        expect(failures, full.effective().stream().filter(b -> !b.isDisplay()).count() == CARRIER_CAPACITY,
                "the note family stops at the render capacity");
        expect(failures, full.effective().stream().noneMatch(b -> b.note() == 0 && !b.isDisplay()),
                "note 0 is never handed out");
        expect(failures, full.effective().size() == CARRIER_CAPACITY + 5,
                "the overflow joins the display family: every discovered block is emitted, none unplaceable");
        expect(failures, full.effective().stream().filter(VisualBlock::isDisplay).count() == 5,
                "exactly the five overflow blocks are display rows");
        expect(failures, full.notes().stream().noneMatch(n -> n.contains("no free")),
                "a full note family no longer leaves a warning behind");
        expect(failures, planCarriers(many, List.of(), List.of()).equals(full),
                "the display family plan is deterministic");
        // display rows: ledger round trip, a display row never takes a slot, a vanished one is reserved
        List<VisualBlock> rows = parseBlockRows(List.of("fakemod:disp\tdisplay\t0", "fakemod:harpy\tharp\t7",
                "bad_id\tdisplay\t0", "# comment"));
        expect(failures, rows.size() == 2 && rows.get(0).isDisplay() && rows.get(0).key().equals("display:fakemod:disp"),
                "a display row parses to the display family; a row without a namespace is dropped");
        expect(failures, blockRowsText("", List.of(new VisualBlock("fakemod:disp", DISPLAY_FAMILY, 0)))
                .equals("fakemod:disp\tdisplay\t0\n"), "a display row is written as id, display, 0");
        expect(failures, blockRowsText("", List.of(new VisualBlock("fakemod:harp", "harp", 5)))
                .equals("fakemod:harp\tharp\t5\n"), "a note row is written byte-identical to before");
        CarrierPlan disp = planCarriers(List.of("fakemod:disp", "fakemod:harp"), List.of(), rows);
        expect(failures, disp.effective().stream().anyMatch(b -> b.moddedBlockId().equals("fakemod:disp") && b.isDisplay())
                && disp.effective().stream().anyMatch(b -> b.moddedBlockId().equals("fakemod:harp") && slotKey(b).equals("harp:1")),
                "a ledger display row stays on the display family and holds no note slot (the first free slot is still harp:1)");
        CarrierPlan gone = planCarriers(List.of("fakemod:harp"), List.of(), rows);
        expect(failures, gone.ledger().stream().anyMatch(b -> b.moddedBlockId().equals("fakemod:disp") && b.isDisplay())
                && gone.effective().stream().noneMatch(b -> b.moddedBlockId().equals("fakemod:disp")),
                "a display block no jar carries any more is reserved, not emitted");
        expect(failures, carrierState(new VisualBlock("fakemod:disp", DISPLAY_FAMILY, 0)).equals("minecraft:barrier"),
                "a display block stands as a barrier host");
        expect(failures, displayItemModel("create:andesite/casing").equals("c-imagine:_display/create/andesite/casing")
                        && "create:andesite/casing".equals(moddedIdOfDisplayItemModel(displayItemModel("create:andesite/casing")))
                        && moddedIdOfDisplayItemModel("c-imagine:create/andesite") == null
                        && moddedIdOfItemModel(displayItemModel("create:x")) == null,
                "the display item_model key inverts to its mod id and is not an allocated item key");
        expect(failures, displayItemDefPath("create:depot").equals("assets/c-imagine/items/_display/create/depot.json"),
                "the display items/ definition path");
        expect(failures, "c:d".equals(defaultBlockstateModel(
                "{\"variants\":{\"facing=north\":{\"model\":\"a:b\"},\"\":{\"model\":\"c:d\"}}}")),
                "the empty variant key is the default state");
        expect(failures, "e:f".equals(defaultBlockstateModel(
                "{\"variants\":{\"facing=west\":[{\"model\":\"a:b\"}],\"facing=north\":{\"model\":\"e:f\"}}}")),
                "without an empty key the first sorted variant wins, arrays take their first entry");
        expect(failures, "x:y".equals(defaultBlockstateModel(
                "{\"multipart\":[{\"apply\":[{\"model\":\"x:y\"},{\"model\":\"z:w\"}]}]}")),
                "multipart takes the first part's model");
        expect(failures, defaultBlockstateModel("{") == null && defaultBlockstateModel("[]") == null,
                "malformed blockstates resolve to no model");
        try { blockstateRefSelftest(failures); } catch (Exception e) { failures.add("blockstate ref selftest threw: " + e); }
        expect(failures, isNonItemRowId("sophisticatedbackpacks:advanced_alchemy_upgrade.tooltip")
                && isNonItemRowId("mekanism:item.desc") && isNonItemRowId("ns:key.mod.thing") && isNonItemRowId("sophisticatedcore:storage.tooltip.empty")
                && !isNonItemRowId("create:brass_ingot") && !isNonItemRowId("ae2:part.cable_base")
                && !isNonItemRowId("cimtest:test_gem"),
                "lang-key manifest ids (tooltip/description/key roots) are not item rows; real ids are");
    }

    /** 14-pg: blockstate-ref resolution over a hand-made jar (no real mod): variants default/first,
     *  multipart first part, namespaced refs with a parent chain, a fallback to the id-named model. */
    private static void blockstateRefSelftest(List<String> failures) throws Exception {
        Path dir = Files.createTempDirectory("f2v-bsref");
        try {
            Path jar = dir.resolve("bsref-1.0.jar");
            TreeMap<String, byte[]> je = new TreeMap<>();
            je.put("assets/bsref/blockstates/adv_bin.json", ("{\"variants\":{\"active=false,facing=north\":"
                    + "{\"model\":\"bsref:block/bin/advanced\"},\"active=true,facing=north\":"
                    + "{\"model\":\"bsref:block/bin/advanced_active\"}}}").getBytes(StandardCharsets.UTF_8));
            je.put("assets/bsref/models/block/bin/advanced.json", ("{\"parent\":\"bsref:block/bin/base\","
                    + "\"textures\":{\"side\":\"bsref:liquid/liquid\"}}").getBytes(StandardCharsets.UTF_8));
            je.put("assets/bsref/models/block/bin/base.json", ("{\"parent\":\"minecraft:block/cube_all\","
                    + "\"textures\":{\"all\":\"bsref:block/bin/base_tex\"}}").getBytes(StandardCharsets.UTF_8));
            je.put("assets/bsref/models/block/bin/advanced_active.json", "{}".getBytes(StandardCharsets.UTF_8));
            je.put("assets/bsref/blockstates/mp_pipe.json", ("{\"multipart\":[{\"apply\":{\"model\":"
                    + "\"bsref:block/pipe/core\"}},{\"when\":{\"north\":\"true\"},\"apply\":"
                    + "{\"model\":\"bsref:block/pipe/arm\"}}]}").getBytes(StandardCharsets.UTF_8));
            je.put("assets/bsref/models/block/pipe/core.json", "{}".getBytes(StandardCharsets.UTF_8));
            je.put("assets/bsref/models/block/pipe/arm.json", "{}".getBytes(StandardCharsets.UTF_8));
            je.put("assets/bsref/models/block/plain_block.json", "{}".getBytes(StandardCharsets.UTF_8));
            je.put("assets/bsref/blockstates/broken.json", ("{\"variants\":{\"\":{\"model\":"
                    + "\"bsref:block/missing_model\"}}}").getBytes(StandardCharsets.UTF_8));
            je.put("assets/bsref/textures/block/base_tex.png", testPng());
            je.put("assets/bsref/textures/liquid/liquid.png", testPng());
            writeJar(jar, je);

            List<Path> jars = List.of(jar);
            try (JarCache cache = new JarCache(jars)) {
                TreeMap<String, byte[]> entries = new TreeMap<>();
                List<String> warnings = new ArrayList<>();
                expect(failures, "bsref:block/bin/advanced".equals(
                        resolveBlockModel(cache, jars, "bsref:adv_bin", entries, warnings)),
                        "variant default (sorted first key) resolves to its namespaced model ref");
                expect(failures, entries.containsKey("assets/bsref/models/block/bin/advanced.json")
                        && entries.containsKey("assets/bsref/models/block/bin/base.json"),
                        "the resolved model's parent chain is copied into the pack entries");

                entries.clear();
                expect(failures, "bsref:block/pipe/core".equals(
                        resolveBlockModel(cache, jars, "bsref:mp_pipe", entries, warnings)),
                        "multipart resolves to its first part's model");

                entries.clear();
                expect(failures, "bsref:block/plain_block".equals(
                        resolveBlockModel(cache, jars, "bsref:plain_block", entries, warnings)),
                        "without a blockstate the id-named block model is the fallback");

                entries.clear();
                expect(failures, resolveBlockModel(cache, jars, "bsref:broken", entries, warnings) == null,
                        "a blockstate whose model is absent and no id-named model resolves to null");
            }
        } finally {
            deleteRecursively(dir);
        }
    }

    /**
     * 14-e276 THE OPEN-POSE DOOR COMPOSITION's synthetic proof: a closed
     * sibling (the full panel + the right frame piece) and an open leaf-only
     * mesh (the measured slid shape, x -13..3, z 12.5..15.5) through the
     * quad channel. The composition must carry the closed sibling's
     * non-overlapping frame rows (the frame piece at x 4..16 survives, the
     * full panel row at x 0..16 z13 DROPS — its z overlaps the slid leaf's
     * slab), keep the leaf rows at their raw world coords (the truth's leaf
     * rides the pocket too), and normalize the half window. The emitted
     * composite: exactly two elements, the frame in-cell, the leaf's tile
     * slab centered on the leaf's raw center (x -5; the tile's pixel-edge
     * bulge rides the slab through the plane rotation).
     */
    private static void doorCompositionSelftest(List<String> failures) throws IOException {
        Path quads = Files.createTempDirectory("f2v-door-selftest");
        String closed = "create:brass_door[facing=north,half=lower,open=false,visible=false]";
        String open = "create:brass_door[facing=north,half=lower,open=true,visible=false]";
        String sprite = "fixture:block/door_panel";
        java.util.function.BiFunction<double[][], String, String> quadRow = (v, mat) -> {
            StringBuilder b = new StringBuilder(sprite).append("\t0\t0");
            for (double[] p : v) {
                b.append('\t').append(p[0]).append('\t').append(p[1]).append('\t')
                        .append(p[2]).append('\t').append(p[3]).append('\t').append(p[4]);
            }
            for (int i = 0; i < 12; i++) b.append("\t1");
            for (int i = 0; i < 4; i++) b.append("\t1");
            return b.append('\t').append(mat).toString();
        };
        java.util.function.Function<double[], String> panel = (z) -> quadRow.apply(
                new double[][]{{0, 0, z[0], 0, 16}, {16, 0, z[1], 16, 16},
                        {16, 16, z[1], 16, 0}, {0, 16, z[0], 0, 0}}, "cutout");
        // rows.tsv: the bare state -> its #q<hash> capture (the same file the
        // walk's QuadDump ledger writes)
        String panelRow = panel.apply(new double[]{13, 13});
        String frameRow = quadRow.apply(new double[][]{{4, 0, 14, 0, 16}, {16, 0, 14, 16, 16},
                {16, 16, 14, 16, 0}, {4, 16, 14, 0, 0}}, "cutout");
        String leafRow = quadRow.apply(new double[][]{{-13, 0, 12.5, 0, 16}, {3, 0, 15.5, 16, 16},
                {3, 16, 15.5, 16, 0}, {-13, 16, 12.5, 0, 0}}, "cutout");
        Files.writeString(quads.resolve("rows.tsv"),
                closed + "#qclosed\n" + open + "#qopen\n", StandardCharsets.UTF_8);
        // the closed capture: the full panel (frame + leaf at rest, z13) +
        // the right frame piece (x 4..16, z14 — does not reach the pocket)
        Files.writeString(quads.resolve("closed.tsv"), panelRow + "\n" + frameRow + "\n",
                StandardCharsets.UTF_8);
        // the open capture: THE LEAF ONLY at the raw slid frame (the measured
        // train_door box: x -13..3, z 12.5..15.5 — a slab, so the closed
        // panel row's z overlaps it and drops)
        Files.writeString(quads.resolve("open.tsv"), leafRow + "\n", StandardCharsets.UTF_8);
        GalleryPack.resetModelScales();
        ObjMesh.resetBaker();
        TreeMap<String, byte[]> entries = new TreeMap<>();
        var opaque = new java.awt.image.BufferedImage(16, 16,
                java.awt.image.BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) opaque.setRGB(x, y, 0xffc8a064);
        }
        var png = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(opaque, "png", png);
        entries.put(GalleryPack.spritePathPng(sprite), png.toByteArray());
        List<String> warnings = new ArrayList<>();
        GalleryPack.setQuadDir(quads);
        var rows = GalleryPack.build(List.of(), List.of(new GalleryPack.Input(open + "#qopen")),
                entries, warnings, Map.of(), new ArrayList<>());
        expect(failures, rows.size() == 1, "door composition: the open row resolves");
        if (rows.isEmpty()) return;
        ObjMesh.flushBaker(GalleryPack.WRAPPER_NS, entries);
        JsonObject node = GalleryPack.itemNode(rows.getFirst().modelRef());
        // 14-e278 SECTION A — THE LIVE GATE: the composition is gated off in
        // the live path (the 31st flight measured the sibling-rows law false
        // on the real captures: the composed open cells rendered the closed
        // sibling's full panel, the closed neighbors lost their own mesh).
        // The live path replays the RAW leaf mesh byte-identical.
        int frame = 0, slid = 0, total = 0;
        for (var mv : node.getAsJsonArray("models")) {
            JsonObject draw = mv.getAsJsonObject();
            JsonObject model = JsonParser.parseString(new String(entries.get("assets/"
                    + draw.get("model").getAsString().replace(":", "/models/") + ".json"),
                    StandardCharsets.UTF_8)).getAsJsonObject();
            for (var elE : model.getAsJsonArray("elements")) {
                JsonObject el = elE.getAsJsonObject();
                double x0 = el.getAsJsonArray("from").get(0).getAsDouble();
                double x1 = el.getAsJsonArray("to").get(0).getAsDouble();
                total++;
                if (x0 >= 3.99 && x1 <= 16.01) frame++;
                if (x0 <= -12.9 && Math.abs((x0 + x1) / 2 - (-5.0)) < 0.05) slid++;
            }
        }
        expect(failures, total == 1 && frame == 0 && slid == 1,
                "door gate: the live path replays the raw leaf only (composition gated off)");
        // 14-e278 SECTION B — THE ALGEBRA: the composition method itself is
        // proven on the same synthetic fixture (a direct call; the live path
        // keeps the gate, the rebuild rides the per-state mesh evidence).
        List<String> composed = GalleryPack.composeOpenDoorMesh(
                open, List.of(leafRow), new ArrayList<>());
        expect(failures, composed != null && composed.size() == 2,
                "door algebra: the composition composes (frame + leaf, panel dropped)");
        if (composed != null) {
            boolean hasFrame = false;
            boolean hasLeaf = false;
            for (String r : composed) {
                String[] f = r.split("\t");
                if (f.length < 23) {
                    continue;
                }
                double[] xs = new double[4];
                for (int vi = 0; vi < 4; vi++) {
                    xs[vi] = Double.parseDouble(f[3 + vi * 5]);
                }
                double x0 = Math.min(Math.min(xs[0], xs[1]), Math.min(xs[2], xs[3]));
                double x1 = Math.max(Math.max(xs[0], xs[1]), Math.max(xs[2], xs[3]));
                if (Math.abs(x0 - 4) < 0.01 && Math.abs(x1 - 16) < 0.01) {
                    hasFrame = true;
                }
                if (Math.abs(x0 - (-13)) < 0.01 && Math.abs(x1 - 3) < 0.01) {
                    hasLeaf = true;
                }
            }
            expect(failures, hasFrame && hasLeaf,
                    "door algebra: frame carried in-cell (x 4..16) + leaf raw (x -13..3)");
        }
    }

    private static void unlitBlockSelftest(List<String> failures) throws IOException {
        unlitPlaneSelftest(failures);
        capturedMaterialAlphaSelftest(failures);
        Path quads = Files.createTempDirectory("f2v-unlit-selftest");
        try {
            String face = "fakemod:block/glow_tex\t0\t-1"
                    + "\t0\t0\t0\t0\t16\t1\t0\t0\t16\t16"
                    + "\t1\t1\t0\t16\t0\t0\t1\t0\t0\t0\n";
            Path scene = quads.resolve("gallery-item-fixture-p0.tsv");
            Files.writeString(scene, "cell\tx\ty\tz\titem\tdyn\tnote\n"
                    + "skip\t-1\t-60\t9\tfixture:missing\t0\tnochannel\n"
                    + "cell\t-5\t-60\t9\tfixture:first\t0\tok\n"
                    + "cell\t-4\t-60\t9\tfixture:second\t0\tok\n");
            expect(failures, "fixture:first".equals(GalleryPack.firstSceneItem(scene)),
                    "scene: held replay selects the first real item, not header or skip");
            expect(failures, GalleryPack.readSceneLines(scene).size() == 3
                            && GalleryPack.readSceneLines(scene).getFirst().startsWith("skip\t"),
                    "scene: schema header is removed; every data/skip row remains");
            Path fluidScene = quads.resolve("gallery-fluid-fixture-p0.tsv");
            Files.writeString(fluidScene, "cell\tx\ty\tz\tfluid\tdyn\tchannel\textra\n");
            var firstTank = new GalleryPack.Resolved("fixture:tank#qfirst", 123, "fixture:first", 0, 0, true);
            var secondTank = new GalleryPack.Resolved("fixture:tank#qsecond", 456, "fixture:second", 0, 0, true);
            expect(failures, GalleryPack.capturedSceneRows(fluidScene, List.of(firstTank)).isEmpty(),
                    "tank: missing context cannot substitute an empty/static tank");
            Files.writeString(quads.resolve("gallery-fluid-fixture-p0.ctx.tsv"),
                    "-5\t-60\t9\tqfirst\n-3\t-60\t9\tqsecond\n-1\t-60\t9\tqabsent\n");
            var tanks = GalleryPack.capturedSceneRows(fluidScene, List.of(firstTank, secondTank));
            expect(failures, tanks.get("-5,-60,9").cmd() == 123 && tanks.get("-3,-60,9").cmd() == 456,
                    "tank: same block state replays distinct per-cell captured contents");
            expect(failures, tanks.size() == 2 && !tanks.containsKey("-1,-60,9"),
                    "tank: unknown captured mesh stays missing rather than substituting another fluid");
            // One unlit and one ordinary source face must remain distinct.
            Files.writeString(quads.resolve("fixture.tsv"), face + face.replace("\t0\t-1", "\t1\t-1"));
            Files.writeString(quads.resolve("items.tsv"), "fixture:item\tfixture\n");
            GalleryPack.resetModelScales();
            GalleryPack.setQuadDir(quads);
            TreeMap<String, byte[]> entries = new TreeMap<>();
            List<String> warnings = new ArrayList<>();
            List<GalleryPack.Resolved> rows = GalleryPack.build(List.of(),
                    List.of(new GalleryPack.Input("fixture:block#qfixture")), entries, warnings,
                    Map.of(), new ArrayList<>());
            expect(failures, rows.size() == 1, "unlit: block capture resolves");
            if (!rows.isEmpty()) {
                String ref = rows.getFirst().modelRef();
                JsonObject node = GalleryPack.itemNode(ref);
                expect(failures, node != null && node.get("type").getAsString().equals("minecraft:composite")
                                && node.getAsJsonArray("models").size() == 2,
                        "unlit: explicit false block face gets its layer; shaded face retained");
                String dispatch = itemDef("paper", List.of(Map.entry(100000f, ref)));
                expect(failures, dispatch.contains("minecraft:composite") && dispatch.contains("transformation"),
                        "unlit: range dispatch carries the native composite and matrix");
                String itemRef = GalleryPack.synthesizeItemQuads(List.of(), "fixture:item", 0, entries, warnings);
                expect(failures, itemRef != null && GalleryPack.itemNode(itemRef) == null,
                        "unlit: identical ITEM capture retains native item lighting");
                GalleryPack.resetModelScales();
                expect(failures, GalleryPack.itemNode(ref) == null,
                        "unlit: repeated builds cannot inherit previous item layers");
            }
            // Native liquid chunk materials and alpha survive the unlit
            // child split; legacy captures retain their existing material.
            for (String material : List.of("solid", "cutout", "translucent")) {
                GalleryPack.resetModelScales();
                String nativeFace = face.strip() + "\t1\t1\t1".repeat(4)
                        + "\t0.3".repeat(4) + "\t" + material + "\n";
                Files.writeString(quads.resolve("fixture.tsv"), nativeFace);
                entries.clear();
                rows = GalleryPack.build(List.of(), List.of(new GalleryPack.Input("fixture:fluid#qfixture")),
                        entries, warnings, Map.of(), new ArrayList<>());
                expect(failures, rows.size() == 1, "native liquid: captured row resolves " + material);
                int models = 0;
                for (var entry : entries.entrySet()) {
                    if (!entry.getKey().startsWith("assets/c-imagine/models/gallery/")) continue;
                    JsonObject model = JsonParser.parseString(new String(entry.getValue(), StandardCharsets.UTF_8))
                            .getAsJsonObject();
                    expect(failures, model.get("render_type").getAsString().equals("minecraft:" + material),
                            "native liquid: material retained through child model " + material);
                    models++;
                }
                expect(failures, models >= 2, "native liquid: unlit child checked " + material);
            }
            // Waterlogged meshes combine fluid with solid/cutout geometry.
            // Inspect emitted dispatch children, including fully shaded meshes.
            for (int mode = 0; mode < 3; mode++) {
                GalleryPack.resetModelScales();
                StringBuilder mixed = new StringBuilder();
                List<String> materials = List.of("translucent", "cutout", "solid");
                for (int i = 0; i < materials.size(); i++) {
                    boolean shaded = mode == 1 || (mode == 2 && i != 0);
                    String source = shaded ? face.replace("\t0\t-1", "\t1\t-1") : face;
                    mixed.append(source.strip()).append("\t1\t1\t1".repeat(4))
                            .append("\t0.3".repeat(4)).append('\t').append(materials.get(i))
                            .append("\t8\t15\n");
                }
                Files.writeString(quads.resolve("fixture.tsv"), mixed);
                entries.clear();
                rows = GalleryPack.build(List.of(), List.of(new GalleryPack.Input("fixture:waterlogged#qfixture")),
                        entries, warnings, Map.of(), new ArrayList<>());
                expect(failures, rows.size() == 1, "mixed block materials: capture resolves mode=" + mode);
                if (rows.isEmpty()) continue;
                JsonObject node = GalleryPack.itemNode(rows.getFirst().modelRef());
                expect(failures, node != null && node.get("type").getAsString().equals("minecraft:composite"),
                        "mixed block materials: dispatch uses material children mode=" + mode);
                if (node == null) continue;
                java.util.Set<String> seen = new java.util.HashSet<>();
                int elements = 0;
                for (var value : node.getAsJsonArray("models")) {
                    String ref = value.getAsJsonObject().get("model").getAsString();
                    JsonObject child = JsonParser.parseString(new String(entries.get(
                            "assets/" + ref.replace(":", "/models/") + ".json"), StandardCharsets.UTF_8))
                            .getAsJsonObject();
                    seen.add(child.get("render_type").getAsString());
                    elements += child.getAsJsonArray("elements").size();
                }
                expect(failures, seen.equals(java.util.Set.of("minecraft:solid", "minecraft:cutout",
                                "minecraft:translucent")) && elements == 3,
                        "mixed block materials: every face retained once on its material mode=" + mode);
            }
            // Real native run43712291665 proves composite node tints are active.
            // Captured RGB belongs in the polygon tile exactly once, regardless
            // of light-pair policy. Opaque pixels detect squared flat shading and
            // the old extra mean bake, which transparent fixtures could not.
            String colorFace = face.replace("fakemod:block/glow_tex", "fixture:block/captured_rgb");
            String flatRgb = "\t0.6".repeat(12);
            String gradientRgb = "\t0.8\t0.8\t0.8\t0.4\t0.4\t0.4"
                    + "\t0.8\t0.8\t0.8\t0.4\t0.4\t0.4";
            for (int mode = 0; mode < 6; mode++) {
                GalleryPack.resetModelScales();
                ObjMesh.resetBaker();
                entries.clear();
                var opaque = new java.awt.image.BufferedImage(16, 16,
                        java.awt.image.BufferedImage.TYPE_INT_ARGB);
                for (int y = 0; y < 16; y++) {
                    for (int x = 0; x < 16; x++) opaque.setRGB(x, y, 0xffc8a064);
                }
                var png = new java.io.ByteArrayOutputStream();
                javax.imageio.ImageIO.write(opaque, "png", png);
                entries.put(GalleryPack.spritePathPng("fixture:block/captured_rgb"), png.toByteArray());
                String rgb = mode == 4 ? gradientRgb : flatRgb;
                int block = mode == 1 ? 5 : mode == 2 ? 8 : mode == 3 ? 15 : 0;
                String base = mode == 5 ? colorFace.replace("\t0\t-1", "\t0\t0") : colorFace;
                Files.writeString(quads.resolve("rgb.tsv"), base.strip() + rgb
                        + "\t1".repeat(4) + "\t" + block + "\t15\n");
                rows = GalleryPack.build(List.of(), List.of(new GalleryPack.Input("fixture:rgb#qrgb")),
                        entries, warnings, Map.of(), new ArrayList<>());
                expect(failures, rows.size() == 1, "captured RGB: fixture resolves mode=" + mode);
                if (rows.isEmpty()) continue;
                JsonObject node = GalleryPack.itemNode(rows.getFirst().modelRef());
                expect(failures, !nodeHasConstantTint(node),
                        "captured RGB: no second node multiplier mode=" + mode);
                expect(failures, entries.keySet().stream().noneMatch(k -> k.contains("_cimtint_m")),
                        "captured RGB: no second mean bake mode=" + mode);
                ObjMesh.flushBaker(GalleryPack.WRAPPER_NS, entries);
                JsonObject draw = node.getAsJsonArray("models").get(0).getAsJsonObject();
                JsonObject model = JsonParser.parseString(new String(entries.get("assets/"
                        + draw.get("model").getAsString().replace(":", "/models/") + ".json"),
                        StandardCharsets.UTF_8)).getAsJsonObject();
                JsonObject sampled = model.getAsJsonArray("elements").get(0).getAsJsonObject()
                        .getAsJsonObject("faces").getAsJsonObject("south");
                String texture = model.getAsJsonObject("textures")
                        .get(sampled.get("texture").getAsString().substring(1)).getAsString();
                var sheet = decodePng(entries.get(GalleryPack.spritePathPng(texture)));
                JsonArray uv = sampled.getAsJsonArray("uv");
                int x0 = (int) Math.round(uv.get(0).getAsDouble() * sheet.getWidth() / 16);
                int y0 = (int) Math.round(uv.get(1).getAsDouble() * sheet.getHeight() / 16);
                int x1 = (int) Math.round(uv.get(2).getAsDouble() * sheet.getWidth() / 16);
                int y1 = (int) Math.round(uv.get(3).getAsDouble() * sheet.getHeight() / 16);
                int min = 255, max = 0;
                boolean correct = true;
                // 14-e281 the snap's MARGIN LAW: the screen-grid snapped rect
                // grows <= 1 px per side past the polygon's own projected bbox
                // (the floor/ceil of the fractional span), and the margin px
                // sample plane points OUTSIDE the polygon — transparent. The
                // cutout layer discards them, which is exactly the native
                // not-covered rule, so a transparent pixel is correct content
                // iff it sits on the rect's outermost row/column. The opaque
                // pixels remain the exactly-once contract: the polygon's
                // screen-grid coverage, source x captured colour once.
                int xLo = Math.min(x0, x1), xHi = Math.max(x0, x1);
                int yLo = Math.min(y0, y1), yHi = Math.max(y0, y1);
                for (int y = yLo; y < yHi; y++) {
                    for (int x = xLo; x < xHi; x++) {
                        int pixel = sheet.getRGB(x, y);
                        boolean margin = x == xLo || x == xHi - 1
                                || y == yLo || y == yHi - 1;
                        if ((pixel >>> 24) != 255) {
                            correct &= margin;
                            continue;
                        }
                        int red = (pixel >>> 16) & 255;
                        min = Math.min(min, red);
                        max = Math.max(max, red);
                        if (mode != 4) {
                            correct &= Math.abs(red - 120) <= 1
                                    && Math.abs(((pixel >>> 8) & 255) - 96) <= 1
                                    && Math.abs((pixel & 255) - 60) <= 1;
                        }
                    }
                }
                // 14-e275: the gradient contract rode the OUTPUT-density
                // tile's own oversampled barycentric grid (the 4-texel tile
                // sampled captured 0.5..0.8, red 100..160, spread 60).
                // 14-e281 THE SNAPPED CONTRACT: the tile = the polygon's own
                // screen-grid coverage — this fixture's 3.2 px polygon covers
                // only the 3x3 native px whose CENTRES sit inside it; the
                // gradient's extreme corners ride the transparent margin (the
                // measured covered band = captured 0.565..0.8, red 113..160,
                // spread 47). The DETECTORS keep their teeth: a squared
                // multiply lands min ~64 (< 79), a missing multiply lands
                // max 200 (> 161), a flat capture spreads 0 (< 45).
                if (mode == 4) correct &= min >= 79 && max <= 161 && max - min >= 45;
                expect(failures, correct && min <= max,
                        "captured RGB: opaque source times captured color exactly once mode=" + mode
                                + " (min=" + min + " max=" + max + " spread=" + (max - min) + ")");
            }
            ObjMesh.resetBaker();
            // Equal planes across different meshes share model bytes while
            // both draw nodes and their exact transforms remain present.
            GalleryPack.resetModelScales();
            String shaded = face.replace("\t0\t-1", "\t1\t-1");
            Files.writeString(quads.resolve("first.tsv"), face
                    + shaded.replace("minecraft:block/stone", "minecraft:block/dirt"));
            Files.writeString(quads.resolve("second.tsv"),
                    shaded.replace("minecraft:block/stone", "minecraft:block/gravel") + face);
            entries.clear();
            rows = GalleryPack.build(List.of(), List.of(new GalleryPack.Input("fixture:a#qfirst"),
                    new GalleryPack.Input("fixture:b#qsecond")), entries, warnings, Map.of(), new ArrayList<>());
            expect(failures, rows.size() == 2, "unlit sharing: every registry row retained");
            if (rows.size() == 2) {
                JsonArray first = GalleryPack.itemNode(rows.get(0).modelRef()).getAsJsonArray("models");
                JsonArray second = GalleryPack.itemNode(rows.get(1).modelRef()).getAsJsonArray("models");
                expect(failures, first.size() == 2 && second.size() == 2,
                        "unlit sharing: no source draw removed");
                expect(failures, first.get(0).equals(second.get(0)),
                        "unlit sharing: unused textures/key names cannot duplicate an identical plane or transform");
                expect(failures, entries.keySet().stream().filter(k -> k.contains("/gallery/unlit/")).count() == 1,
                        "unlit sharing: identical plane stored exactly once");
                // THE 14-e305 GUI FLAT LAW: the composite item node carries
                // gui_light=front and the shared unlit child carries it too —
                // the inv lane renders the carrier models in GUI where the
                // inherited side diffuse measured a uniform x0.519 dark on the
                // flat fullbright captures (the #659 bop p0 slots; run
                // 46264427529 collapsed 982 -> 261 red slots without the
                // carrier-side fix).
                JsonObject node0 = GalleryPack.itemNode(rows.get(0).modelRef());
                expect(failures, node0.has("gui_light") && "front".equals(node0.get("gui_light").getAsString()),
                        "gui light: the item composite node carries front for the inv lane");
                Map.Entry<String, byte[]> unlitEntry = null;
                for (var e : entries.entrySet()) {
                    if (e.getKey().contains("/gallery/unlit/")) {
                        unlitEntry = e;
                        break;
                    }
                }
                JsonObject unlit = JsonParser.parseString(new String(unlitEntry.getValue(),
                        StandardCharsets.UTF_8)).getAsJsonObject();
                expect(failures, unlit.has("gui_light") && "front".equals(unlit.get("gui_light").getAsString()),
                        "gui light: the shared unlit model carries front for the inv lane");
            }
            validateDownloadSize(262_144_000L);
            boolean oversized = false;
            try { validateDownloadSize(262_144_001L); } catch (IOException expected) { oversized = true; }
            expect(failures, oversized, "pack: vanilla download ceiling enforced before publication");
            // A non-planar first quad splits in two. Its output count must
            // never shift the second quad's explicit shade:false metadata.
            String nonplanar = face.replace("\t0\t-1", "\t1\t-1")
                    .replace("\t0\t1\t0\t0\t0\n", "\t0\t1\t0.5\t0\t0\n");
            Files.writeString(quads.resolve("fixture.tsv"), nonplanar + face);
            entries.clear();
            entries.put("assets/minecraft/textures/block/stone.png", f2vSelftestPng(2, 2));
            GalleryPack.build(List.of(), List.of(new GalleryPack.Input("fixture:block#qfixture")),
                    entries, warnings, Map.of(), new ArrayList<>());
            JsonArray split = JsonParser.parseString(new String(entries.get(
                    "assets/c-imagine/models/gallery/g0.json"), StandardCharsets.UTF_8))
                    .getAsJsonObject().getAsJsonArray("elements");
            expect(failures, split.size() == 3
                            && !split.get(0).getAsJsonObject().has("shade")
                            && !split.get(1).getAsJsonObject().has("shade")
                            && !split.get(2).getAsJsonObject().get("shade").getAsBoolean(),
                    "unlit: split source pieces retain flags without shifting subsequent faces");
        } finally {
            GalleryPack.resetModelScales();
            GalleryPack.setQuadDir(null);
            deleteRecursively(quads);
        }
    }

    private static void exactFaceTileSelftest(List<String> failures) throws IOException {
        Path jar = Files.createTempFile("f2v-face-tile", ".jar");
        ObjMesh.resetBaker();
        GalleryPack.resetJarCache();
        try {
            int[] pixelsA = {0xff808080, 0xff808080, 0xff808080, 0xff808080};
            int[] pixelsB = pixelsA.clone();
            pixelsB[0] += 0x10000;
            pixelsB[1] -= 31 * 0x10000;
            expect(failures, java.util.Arrays.hashCode(pixelsA) == java.util.Arrays.hashCode(pixelsB)
                            && java.util.Arrays.hashCode(java.util.Arrays.copyOf(pixelsA, 2))
                            == java.util.Arrays.hashCode(java.util.Arrays.copyOf(pixelsB, 2)),
                    "tile: regression fixture collides in both legacy hashes");
            var tileA = new java.awt.image.BufferedImage(2, 2, java.awt.image.BufferedImage.TYPE_INT_ARGB);
            var tileB = new java.awt.image.BufferedImage(2, 2, java.awt.image.BufferedImage.TYPE_INT_ARGB);
            tileA.setRGB(0, 0, 2, 2, pixelsA, 0, 2);
            tileB.setRGB(0, 0, 2, 2, pixelsB, 0, 2);
            int[] atA = ObjMesh.placeExactTile(tileA), atB = ObjMesh.placeExactTile(tileB);
            expect(failures, !java.util.Arrays.equals(atA, atB), "tile: hash collision cannot substitute pixels");
            expect(failures, java.util.Arrays.equals(atA, ObjMesh.placeExactTile(tileA))
                            && java.util.Arrays.equals(atB, ObjMesh.placeExactTile(tileB)),
                    "tile: each colliding tile still reuses its own allocation");
            expect(failures, ObjMesh.tileHashCollisions() == 1, "tile: collision report counts new distinct tiles once");
            TreeMap<String, byte[]> collisionEntries = new TreeMap<>();
            ObjMesh.flushBaker(GalleryPack.WRAPPER_NS, collisionEntries);
            var collisionSheet = decodePng(collisionEntries.get("assets/c-imagine/textures/block/objcut/sheet0.png"));
            expect(failures, java.util.Arrays.equals(pixelsA, collisionSheet.getRGB(atA[1], atA[2], 2, 2, null, 0, 2))
                            && java.util.Arrays.equals(pixelsB, collisionSheet.getRGB(atB[1], atB[2], 2, 2, null, 0, 2)),
                    "tile: colliding source pixels survive PNG publication exactly");
            var source = new java.awt.image.BufferedImage(16, 16,
                    java.awt.image.BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < 16; y++) {
                for (int x = 0; x < 16; x++) source.setRGB(x, y, 0xFF000080 | x << 20 | y << 12);
            }
            var bytes = new java.io.ByteArrayOutputStream();
            javax.imageio.ImageIO.write(source, "png", bytes);
            TreeMap<String, byte[]> files = new TreeMap<>();
            files.put("assets/ae2/textures/block/chiseled_quartz_test.png", bytes.toByteArray());
            files.put("assets/ae2/blockstates/tile.json", ("{\"variants\":{\"\":{"
                    + "\"model\":\"ae2:block/tile\"}}}").getBytes(StandardCharsets.UTF_8));
            double[][] windows = {{2,4,14,12}, {14,4,2,12}, {2,12,14,4}, {14,12,2,4}};
            JsonArray elements = new JsonArray();
            for (double[] window : windows) {
                JsonObject element = JsonParser.parseString("{\"from\":[0,0,0],\"to\":[16,16,16],"
                        + "\"faces\":{\"south\":{\"texture\":\"#all\",\"rotation\":90}}}")
                        .getAsJsonObject();
                JsonArray uv = new JsonArray();
                for (double value : window) uv.add(value);
                element.getAsJsonObject("faces").getAsJsonObject("south").add("uv", uv);
                elements.add(element);
            }
            JsonObject model = JsonParser.parseString("{\"textures\":{\"all\":"
                    + "\"ae2:block/chiseled_quartz_test\"}}").getAsJsonObject();
            model.add("elements", elements);
            files.put("assets/ae2/models/block/tile.json", model.toString().getBytes(StandardCharsets.UTF_8));
            writeJar(jar, files);
            ObjMesh.placeExactTile(new java.awt.image.BufferedImage(7, 9,
                    java.awt.image.BufferedImage.TYPE_INT_ARGB)); // occupy an earlier tile
            TreeMap<String, byte[]> entries = new TreeMap<>();
            var built = GalleryPack.build(List.of(jar), List.of(new GalleryPack.Input("ae2:tile")),
                    entries, new ArrayList<>(), Map.of(), null);
            expect(failures, built.size() == 1, "tile: composite fixture resolves");
            ObjMesh.flushBaker(GalleryPack.WRAPPER_NS, entries);
            JsonObject output = JsonParser.parseString(new String(
                    entries.get("assets/c-imagine/models/gallery/g0.json"), StandardCharsets.UTF_8))
                    .getAsJsonObject();
            for (int i = 0; i < windows.length; i++) {
                JsonObject face = output.getAsJsonArray("elements").get(i).getAsJsonObject()
                        .getAsJsonObject("faces").getAsJsonObject("south");
                JsonArray uv = face.getAsJsonArray("uv");
                String texture = output.getAsJsonObject("textures")
                        .get(face.get("texture").getAsString().substring(1)).getAsString();
                var sheet = decodePng(entries.get("assets/" + texture.replace(":", "/textures/") + ".png"));
                double x0 = uv.get(0).getAsDouble() * sheet.getWidth() / 16;
                double y0 = uv.get(1).getAsDouble() * sheet.getHeight() / 16;
                double x1 = uv.get(2).getAsDouble() * sheet.getWidth() / 16;
                double y1 = uv.get(3).getAsDouble() * sheet.getHeight() / 16;
                expect(failures, Math.abs(x1 - x0) == 12 && Math.abs(y1 - y0) == 8,
                        "tile: face samples allocated window instead of entire sheet " + i);
                boolean pixelsMatch = true;
                for (int y = 0; y < 8; y++) {
                    for (int x = 0; x < 12; x++) {
                        int sx = (int) Math.floor(x0 + (x + .5) / 12 * (x1 - x0));
                        int sy = (int) Math.floor(y0 + (y + .5) / 8 * (y1 - y0));
                        int tx = windows[i][0] < windows[i][2] ? 2 + x : 13 - x;
                        int ty = windows[i][1] < windows[i][3] ? 4 + y : 11 - y;
                        pixelsMatch &= sheet.getRGB(sx, sy) == source.getRGB(tx, ty);
                    }
                }
                expect(failures, pixelsMatch, "tile: source texels and mirrored orientation preserved " + i);
                expect(failures, face.get("rotation").getAsInt() == 90, "tile: face rotation preserved");
            }
        } finally {
            ObjMesh.resetBaker();
            GalleryPack.resetJarCache();
            Files.deleteIfExists(jar);
        }
    }

    private static void freshOutputSelftest(List<String> failures) throws IOException {
        Path root = Files.createTempDirectory("f2v-fresh-selftest");
        try {
            Path mods = Files.createDirectory(root.resolve("mods"));
            TreeMap<String, byte[]> files = new TreeMap<>();
            files.put("assets/fixture/textures/fluid/water_still.png", f2vSelftestPng(2, 2));
            writeJar(mods.resolve("fluid.jar"), files);
            Path out = root.resolve("missing/pack");
            build(mods, out, List.of(), List.of(), List.of(), List.of(), List.of());
            expect(failures, Files.isRegularFile(out.resolve("visual-gallery-fluids.tsv")),
                    "pack: fluid manifest can be emitted into a fresh nested output directory");
            // 14-cd: the widened scan (fluid/ + block/*_still + liquid/) feeds
            // the cube channel — the fixture's water_still must land BOTH the
            // flat row and a 14/16 cube row in its own manifest
            expect(failures, Files.isRegularFile(out.resolve("visual-fluid-cubes.tsv")),
                    "pack: fluid cube manifest emitted beside the flat one");
            java.util.Map<String, Float> selfCubes =
                    readFluidManifest(out.resolve("visual-fluid-cubes.tsv"));
            expect(failures, selfCubes.containsKey("fixture:water"),
                    "pack: fixture water_still derives the fixture:water cube row");
            // Native FileToIdConverter adds models/ and textures/ itself.
            // Verify the references consumed by the client, not just manifests.
            try (ZipFile pack = new ZipFile(out.resolve("pack.zip").toFile())) {
                JsonArray dispatch = JsonParser.parseString(new String(pack.getInputStream(
                        pack.getEntry("assets/minecraft/items/paper.json")).readAllBytes(),
                        StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonObject("model")
                        .getAsJsonArray("entries");
                int fluidModels = 0;
                for (var entry : dispatch) {
                    JsonObject row = entry.getAsJsonObject();
                    float threshold = row.get("threshold").getAsFloat();
                    if (threshold < 400000 || threshold >= 420000) continue;
                    fluidModels++;
                    String ref = row.getAsJsonObject("model").get("model").getAsString();
                    String modelPath = "assets/" + ref.replace(":", "/models/") + ".json";
                    ZipEntry model = pack.getEntry(modelPath);
                    expect(failures, model != null, "pack: fluid dispatch resolves " + ref);
                    if (model == null) continue;
                    JsonObject textures = JsonParser.parseString(new String(
                            pack.getInputStream(model).readAllBytes(), StandardCharsets.UTF_8))
                            .getAsJsonObject().getAsJsonObject("textures");
                    for (var texture : textures.entrySet()) {
                        String sprite = texture.getValue().getAsString();
                        String spritePath = "assets/" + sprite.replace(":", "/textures/") + ".png";
                        expect(failures, pack.getEntry(spritePath) != null,
                                "pack: fluid sprite resolves " + sprite);
                    }
                }
                expect(failures, fluidModels == 2, "pack: flat and cube fluid models exercised");
            }
            Files.createDirectories(out.resolve("overlay/assets/fixture"));
            Files.writeString(out.resolve("overlay/assets/fixture/evidence.txt"), "overlay input");
            Files.createDirectory(out.resolve("quads"));
            Files.writeString(out.resolve("quads/fixture.tsv"), "fakemod:block/glow_tex\t0\t-1"
                    + "\t0\t0\t0\t0\t16\t1\t0\t0\t16\t16"
                    + "\t1\t1\t0\t16\t0\t0\t1\t0\t0\t0\n");
            Files.writeString(out.resolve("visual-gallery.tsv"), "fixture:block#qfixture\n");
            Result original = build(mods, out, List.of(), List.of(), List.of(), List.of(), List.of());
            byte[] stored = Files.readAllBytes(out.resolve("pack.zip"));
            Result verified = rebuildForVerification(mods, out, List.of());
            expect(failures, original.sha1().equals(verified.sha1()),
                    "verification: captured quads and overlay participate in the same deterministic build");
            expect(failures, java.util.Arrays.equals(stored, Files.readAllBytes(out.resolve("pack.zip"))),
                    "verification: served pack bytes are untouched");
            try (var paths = Files.list(out)) {
                expect(failures, paths.noneMatch(p -> p.getFileName().toString().startsWith("verify-")),
                        "verification: scratch input/output tree is cleaned");
            }
        } finally {
            deleteRecursively(root);
        }
    }

    private static void unlitPlaneSelftest(List<String> failures) {
        java.util.Random random = new java.util.Random(9);
        double maxCorner = 0;
        double maxNormal = 0;
        for (int i = 0; i < 256; i++) {
            JsonObject source = JsonParser.parseString("{\"from\":[2,3,4],\"to\":[14,15,4.02],"
                    + "\"shade\":false,\"faces\":{\"south\":{\"texture\":\"#q0\",\"uv\":[0,0,16,16]}},"
                    + "\"rotation\":{\"origin\":[8,8,8],\"x\":0,\"y\":0,\"z\":0}}")
                    .getAsJsonObject();
            JsonObject rotation = source.getAsJsonObject("rotation");
            double[] angles = {random.nextDouble() * 360, random.nextDouble() * 360,
                    random.nextDouble() * 360};
            if (i < 6) {
                angles = new double[][]{{0, 0, 0}, {90, 0, 0}, {0, 90, 0},
                        {180, 0, 0}, {0, 180, 0}, {0, 0, 90}}[i];
            } else if (i < 9) {
                // The native light lies in the source plane; include both
                // sides of the determinant-sign boundary as well.
                angles = new double[]{Math.toDegrees(Math.atan(-.7)) + (i - 7) * 1e-9, 0, 0};
            }
            rotation.addProperty("x", angles[0]);
            rotation.addProperty("y", angles[1]);
            rotation.addProperty("z", angles[2]);
            double scale = i % 2 + 1;
            UnlitBlockModel.Plane plane = UnlitBlockModel.plane(source, scale);
            expect(failures, source.get("faces").equals(plane.element().get("faces")),
                    "unlit: source UVs/material unchanged");
            JsonObject baked = plane.element().getAsJsonObject("rotation");
            double[][] before = ObjMesh.columnsOf(angles[0], angles[1], angles[2]);
            double[][] after = ObjMesh.columnsOf(baked.get("x").getAsDouble(),
                    baked.get("y").getAsDouble(), baked.get("z").getAsDouble());
            expect(failures, after[2][2] >= .86, "unlit: baked normal remains cardinal south");
            double[] pivot = {8.0 / 16, 9.0 / 16, 4.02 / 16};
            JsonArray matrix = plane.transformation();
            for (double x : new double[]{2.0 / 16, 14.0 / 16}) {
                for (double y : new double[]{3.0 / 16, 15.0 / 16}) {
                    double[] point = {x, y, 4.02 / 16};
                    double[] want = {.5, .5, .5};
                    double[] pre = pivot.clone();
                    for (int r = 0; r < 3; r++) {
                        for (int c = 0; c < 3; c++) {
                            want[r] += scale * before[c][r] * (point[c] - .5);
                            pre[r] += after[c][r] * (point[c] - pivot[c]);
                        }
                    }
                    for (int r = 0; r < 3; r++) {
                        double value = matrix.get(r * 4 + 3).getAsDouble();
                        for (int c = 0; c < 3; c++) {
                            value += matrix.get(r * 4 + c).getAsDouble() * pre[c];
                        }
                        maxCorner = Math.max(maxCorner, Math.abs(value - want[r]));
                    }
                }
            }
            // Inverse-transpose Z is the cross of the first two columns,
            // divided by the determinant. Check the sign as well as direction.
            double[] normal = new double[3];
            for (int r = 0; r < 3; r++) {
                int a = (r + 1) % 3;
                int b = (r + 2) % 3;
                normal[r] = matrix.get(a * 4).getAsDouble() * matrix.get(b * 4 + 1).getAsDouble()
                        - matrix.get(b * 4).getAsDouble() * matrix.get(a * 4 + 1).getAsDouble();
            }
            double det = 0;
            double length = 0;
            for (int r = 0; r < 3; r++) {
                det += normal[r] * matrix.get(r * 4 + 2).getAsDouble();
                length += normal[r] * normal[r];
            }
            expect(failures, Math.abs(det) > 1e-9 && length > 1e-9,
                    "unlit: restoration remains invertible at cardinal and arbitrary angles");
            // Native item.vsh applies directional light independently of
            // the display's packed lightmap override. Captured block shade
            // is already baked into these tiles, so the item normal must
            // receive a unit diffuse multiplier while all corners stay put.
            for (int r = 0; r < 3; r++) {
                maxNormal = Math.max(maxNormal, Math.abs(normal[r] / Math.sqrt(length)
                        * Math.signum(det) - new double[]{.2, 1, -.7}[r] / Math.sqrt(1.53)));
            }
        }
        // A pre-diffuse kinetic plane must keep its physical normal instead
        // of the artificial full-light normal of a baked static capture.
        double nativeCorner = 0, nativeNormal = 0;
        for (int i = 0; i < 256; i++) {
            double[] angles = {random.nextDouble()*360-180,random.nextDouble()*360-180,random.nextDouble()*360-180};
            double scale = .25+random.nextDouble()*4;
            JsonObject source = JsonParser.parseString("{\"from\":[2,3,4],\"to\":[14,15,4.02],\"shade\":false,\"shade_direction_override\":\"up\",\"rotation\":{\"origin\":[8,8,8],\"x\":0,\"y\":0,\"z\":0},\"faces\":{\"south\":{\"uv\":[0,0,16,16],\"texture\":\"#s\"}}}").getAsJsonObject();
            JsonObject rot=source.getAsJsonObject("rotation");
            for(int j=0;j<3;j++)rot.addProperty(new String[]{"x","y","z"}[j],angles[j]);
            UnlitBlockModel.Plane plane=UnlitBlockModel.nativeNormalPlane(source,scale);
            expect(failures,!plane.element().has("rotation")&&!plane.element().has("shade_direction_override")
                    && plane.element().get("faces").equals(source.get("faces")),"native normal: only physical transform moved");
            double[][] before=ObjMesh.columnsOf(angles[0],angles[1],angles[2]);
            JsonArray m=plane.transformation();
            for(double x:new double[]{2./16,14./16})for(double y:new double[]{3./16,15./16}){
                double[] pt={x,y,4.02/16};
                for(int r=0;r<3;r++){
                    double want=.5,got=m.get(r*4+3).getAsDouble();
                    for(int c=0;c<3;c++){
                        want+=scale*before[c][r]*(pt[c]-.5);got+=m.get(r*4+c).getAsDouble()*pt[c];
                    }
                    nativeCorner=Math.max(nativeCorner,Math.abs(want-got));
                }
            }
            // Orthogonal matrix times uniform scale: transformed normal is
            // exactly its third column normalized, also under motion.
            for(int r=0;r<3;r++)nativeNormal=Math.max(nativeNormal,
                    Math.abs(m.get(r*4+2).getAsDouble()/scale-before[2][r]));
        }
        expect(failures,nativeCorner<1e-9&&nativeNormal<1e-9,"native normal: arbitrary corners and actual shader normal preserved");
        expect(failures, maxCorner < 1e-9, "unlit: arbitrary planes/oversized scale preserve all corners");
        expect(failures, maxNormal < 1e-9, "unlit: native item diffuse is neutral independently of the lightmap pin");
    }

    /** A real w x h PNG (opaque, one gray shade) — the animation sanitizer reads IHDR. */
    private static byte[] f2vSelftestPng(int w, int h) throws IOException {
        java.awt.image.BufferedImage image = new java.awt.image.BufferedImage(
                w, h, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                image.setRGB(x, y, ((x + y) & 1) == 0 ? 0xFF404040 : 0xFF808080);
            }
        }
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(image, "png", bos);
        return bos.toByteArray();
    }

    private static String str(TreeMap<String, byte[]> entries, String key) {
        byte[] b = entries.get(key);
        return b == null ? "" : new String(b, StandardCharsets.UTF_8);
    }

    /** 14-e256 selftest helper: one display def's emitted model JSON — the
     *  def's {@code model.model} ref resolved through the pack entries (an
     *  empty string when either hop is missing). */
    private static String displayDefModel(TreeMap<String, byte[]> entries, String defJson) {
        try {
            String ref = JsonParser.parseString(defJson).getAsJsonObject()
                    .getAsJsonObject("model").get("model").getAsString();
            return str(entries, "assets/c-imagine/models/items/"
                    + ref.substring(ref.lastIndexOf('/') + 1) + ".json");
        } catch (RuntimeException bad) {
            return "";
        }
    }

    private static TreeMap<String, byte[]> readZip(Path zip) throws IOException {
        TreeMap<String, byte[]> out = new TreeMap<>();
        try (ZipFile zf = new ZipFile(zip.toFile())) {
            var en = zf.entries();
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                if (e.isDirectory()) {
                    continue;
                }
                try (InputStream is = zf.getInputStream(e)) {
                    out.put(e.getName(), is.readAllBytes());
                }
            }
        }
        return out;
    }

    private static void writeJar(Path jar, TreeMap<String, byte[]> entries)
            throws IOException {
        try (OutputStream fos = Files.newOutputStream(jar);
             ZipOutputStream zos = new ZipOutputStream(fos)) {
            for (Map.Entry<String, byte[]> e : entries.entrySet()) {
                zos.putNextEntry(new ZipEntry(e.getKey()));
                zos.write(e.getValue());
                zos.closeEntry();
            }
        }
    }

    /** A tiny valid PNG via ImageIO (headless-safe) for texture fixtures. */
    private static byte[] testPng() throws IOException {
        java.awt.image.BufferedImage img =
                new java.awt.image.BufferedImage(8, 8, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        for (int x = 0; x < 8; x++) {
            for (int y = 0; y < 8; y++) {
                img.setRGB(x, y, (((x * 31 + y * 17) & 0xFF) << 24) | 0x4080C0);
            }
        }
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(img, "png", bos);
        return bos.toByteArray();
    }

    /** TINT-BAKE fixture texture: 4x2 ARGB with per-pixel KNOWN values —
     *  exact multiply, clamped multiply, half-up rounding (127.5 -> 128),
     *  alpha-0 preservation, and the 0/255 gamut ends. */
    private static byte[] testGreyPng() throws IOException {
        int[][] px = {
                {200, 100, 50, 255}, {140, 140, 140, 255},
                {200, 10, 10, 255}, {10, 20, 30, 0},
                {255, 255, 255, 255}, {0, 0, 0, 255},
                {64, 128, 192, 255}, {1, 2, 3, 255}};
        java.awt.image.BufferedImage img =
                new java.awt.image.BufferedImage(4, 2, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 2; y++) {
            for (int x = 0; x < 4; x++) {
                int[] p = px[y * 4 + x];
                img.setRGB(x, y, (p[3] << 24) | (p[0] << 16) | (p[1] << 8) | p[2]);
            }
        }
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(img, "png", bos);
        return bos.toByteArray();
    }

    /** Decode a PNG byte array to ARGB pixels (selftest pixel asserts). */
    private static java.awt.image.BufferedImage decodePng(byte[] png) throws IOException {
        return javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(png));
    }

    /**
     * 15-e22 THE PER-MIXED-WINDOW-QUAD FULL-TILE REBASE (the e21 fix law):
     * the stretch's texel law (the derived tile carries the source texel at
     * the stretched index — the 15-e20 texel-exact verification), the 16-hex
     * name law, the determinism (one derived tile per (sprite, rect) pair),
     * the per-vertex affine uv rewrite (mirrored orientations preserved),
     * the named guards (full-tile/zero-span/out-of-range/missing tile/tint
     * rows/item-atlas refs), and the pack-side audit's miss contract.
     */
    private static void rebaseSelftest(List<String> failures) throws IOException {
        // A 64x32 captured tile: an opaque checkerboard base, one transparent
        // dot at texel (15,7) and one at (20,9) — inside the probe's window
        // (u 3.5..6.5 x v 3..6 = texels 14..26 x 6..12).
        Path root = Files.createTempDirectory("f2v-rebase");
        String hash = "876f633eb0dd81a1";
        try {
            Path textures = Files.createDirectory(root.resolve("textures"));
            var src = new java.awt.image.BufferedImage(64, 32, java.awt.image.BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < 32; y++) {
                for (int x = 0; x < 64; x++) {
                    src.setRGB(x, y, ((x + y) & 1) == 0 ? 0xFF404040 : 0xFF808080);
                }
            }
            src.setRGB(15, 7, 0x00FF0000);
            src.setRGB(20, 9, 0x00123456);
            var bos = new java.io.ByteArrayOutputStream();
            javax.imageio.ImageIO.write(src, "png", bos);
            Files.write(textures.resolve(hash + ".png"), bos.toByteArray());
            GalleryPack.setQuadDir(root);
            List<Path> noJars = List.of();

            String first = GalleryPack.rebaseQuadSprite(noJars, "~" + hash,
                    3.5, 3.0, 6.5, 6.0, null, null);
            expect(failures, first != null && first.matches("~[0-9a-f]{16}"),
                    "rebase: a mixed window derives a 16-hex sprite ref");
            Path derivedTile = root.resolve("textures").resolve(first.substring(1) + ".png");
            expect(failures, Files.isRegularFile(derivedTile),
                    "rebase: the derived tile rides the captured-texture hosting path");
            String again = GalleryPack.rebaseQuadSprite(noJars, "~" + hash,
                    3.5, 3.0, 6.5, 6.0, null, null);
            expect(failures, first.equals(again),
                    "rebase: one derived tile per (sprite, rect) pair — the cache dedupes");
            String otherRect = GalleryPack.rebaseQuadSprite(noJars, "~" + hash,
                    7.0, 7.0, 8.0, 8.0, null, null);
            expect(failures, otherRect == null,
                    "rebase: a fully-opaque sub-range window keeps its ref (the live board faces)");

            // THE 15-E25 VERBATIM LAW: the derived tile = the rect's texels at
            // 1:1 (spanW x spanH) — derived(X, Y) == src(x0 + X, y0 + Y),
            // exhaustively; no resample bands ride any level (the e23
            // flight's footprint law: the stretch doubled the texel
            // footprint across the face and the mip chain dimmed the
            // render — the verbatim crop restores the original sampling).
            var derived = decodePng(Files.readAllBytes(derivedTile));
            int x0 = (int) Math.round(3.5 * 64 / 16.0);
            int x1 = (int) Math.round(6.5 * 64 / 16.0);
            int y0 = (int) Math.round(3.0 * 32 / 16.0);
            int y1 = (int) Math.round(6.0 * 32 / 16.0);
            int spanW = Math.max(1, x1 - x0);
            int spanH = Math.max(1, y1 - y0);
            // THE 15-E27 PAD LAW: the derived tile's dims round UP to
            // 16-multiples (>=16) — the 26.3 atlas's mip-count collapse
            // lever dies (SpriteLoader.stitch takes the minimum
            // lowestOneBit / minimum dimension across EVERY sprite; one
            // odd tile dropped the whole atlas to mip 0 — the flight's own
            // atlas log rides x0). The content region stays verbatim at
            // 1:1; the pad region = the clamp-to-edge extension of the
            // content's own edge texels (the client's own blit-band law).
            int padW = ((spanW + 15) / 16) * 16;
            int padH = ((spanH + 15) / 16) * 16;
            expect(failures, padW == 16 && padH == 16 && spanW == 12 && spanH == 6,
                    "rebase: the probe shape's dims (span 12x6 -> pad 16x16) parse as designed");
            expect(failures, derived.getWidth() == padW && derived.getHeight() == padH,
                    "rebase: the derived tile's dims are 16-multiples >=16 (the pad law)");
            boolean cropExact = true;
            for (int Y = 0; Y < spanH && cropExact; Y++) {
                for (int X = 0; X < spanW && cropExact; X++) {
                    if (derived.getRGB(X, Y) != src.getRGB(x0 + X, y0 + Y)) {
                        cropExact = false;
                    }
                }
            }
            expect(failures, cropExact,
                    "rebase: the crop carries the window texels verbatim (the texel-exact law, no resample)");
            boolean padExact = true;
            for (int Y = 0; Y < padH && padExact; Y++) {
                for (int X = 0; X < padW && padExact; X++) {
                    if (X < spanW && Y < spanH) {
                        continue;
                    }
                    int sx = Math.min(X, spanW - 1);
                    int sy = Math.min(Y, spanH - 1);
                    if (derived.getRGB(X, Y) != src.getRGB(x0 + sx, y0 + sy)) {
                        padExact = false;
                    }
                }
            }
            expect(failures, padExact,
                    "rebase: the pad region = the content's own clamp-to-edge extension (every pad texel)");
            expect(failures, (derived.getRGB(15 - x0, 7 - y0) >>> 24) == 0,
                    "rebase: the transparent dot rides its verbatim position");
            expect(failures, (derived.getRGB(20 - x0, 9 - y0) == 0x00123456),
                    "rebase: the second dot's argb rides verbatim");

            // THE 15-E27 CONTENT WINDOW: the derived ref exposes the content
            // region the row's rewrite targets (the pad texels sit outside).
            double[] contentWin = GalleryPack.rebaseContentWindow(first);
            expect(failures, contentWin != null && contentWin[0] == 0.0 && contentWin[1] == 0.0
                            && Math.abs(contentWin[2] - 12.0) < 1e-9 && Math.abs(contentWin[3] - 6.0) < 1e-9,
                    "rebase: the content window = (0,0)-(16*spanW/padW, 16*spanH/padH) = (0,0)-(12,6)");
            expect(failures, GalleryPack.rebaseContentWindow("~0123456789abcdef") == null
                            && GalleryPack.rebaseContentWindow(null) == null
                            && GalleryPack.rebaseContentWindow("captured_876f633eb0dd81a1") == null,
                    "rebase: the content window accessor names the unknown refs null");

            // THE UV REWRITE: the per-vertex affine map, mirrored windows included.
            String[] row = new String[23];
            java.util.Arrays.fill(row, "0");
            double[][] corners = {{0, 4, 8, 10.0, 4.0}, {1, 0, 0, 10.0, 6.0},
                    {1, 0, 0, 4.0, 6.0}, {1, 0, 0, 4.0, 4.0}};
            for (int i = 0; i < 4; i++) {
                row[3 + i * 5] = String.valueOf(corners[i][0]);
                row[3 + i * 5 + 3] = String.valueOf(corners[i][3]);
                row[3 + i * 5 + 4] = String.valueOf(corners[i][4]);
            }
            double[] win = GalleryPack.quadUvWindow(row);
            expect(failures, win != null && win[0] == 4.0 && win[1] == 4.0 && win[2] == 10.0 && win[3] == 6.0,
                    "rebase: the row's uv window parses from the four verts");
            GalleryPack.rewriteQuadUvs(row, win);
            double[][] rewritten = new double[4][2];
            for (int i = 0; i < 4; i++) {
                rewritten[i][0] = Double.parseDouble(row[3 + i * 5 + 3]);
                rewritten[i][1] = Double.parseDouble(row[3 + i * 5 + 4]);
            }
            expect(failures, rewritten[0][0] == 16.0 && rewritten[0][1] == 0.0
                            && rewritten[1][0] == 16.0 && rewritten[1][1] == 16.0
                            && rewritten[2][0] == 0.0 && rewritten[2][1] == 16.0
                            && rewritten[3][0] == 0.0 && rewritten[3][1] == 0.0,
                    "rebase: the affine rewrite maps the window corners to the full tile, orientation preserved");
            String[] mirrored = new String[23];
            java.util.Arrays.fill(mirrored, "0");
            double[][] mverts = {{10.0, 6.0}, {4.0, 6.0}, {4.0, 4.0}, {10.0, 4.0}};
            for (int i = 0; i < 4; i++) {
                mirrored[3 + i * 5 + 3] = String.valueOf(mverts[i][0]);
                mirrored[3 + i * 5 + 4] = String.valueOf(mverts[i][1]);
            }
            double[] mwin = GalleryPack.quadUvWindow(mirrored);
            expect(failures, mwin != null && mwin[0] == 4.0 && mwin[2] == 10.0,
                    "rebase: the mirrored window parses to its own span");
            GalleryPack.rewriteQuadUvs(mirrored, mwin);
            expect(failures, Double.parseDouble(mirrored[6]) == 16.0 && Double.parseDouble(mirrored[11]) == 0.0,
                    "rebase: a mirrored window (u 10..4) rewrites reversed, the face mapping preserved");

            // THE 15-E27 CONTENT-TARGET LAW: the same affine map targets the
            // derived tile's CONTENT region (the production path — the pad
            // texels sit outside every window), mirrored orientations
            // preserved; the 2-arg legacy law above stays the full tile.
            String[] crow = new String[23];
            java.util.Arrays.fill(crow, "0");
            double[][] cverts = {{4.0, 4.0}, {10.0, 4.0}, {10.0, 6.0}, {4.0, 6.0}};
            for (int i = 0; i < 4; i++) {
                crow[3 + i * 5 + 3] = String.valueOf(cverts[i][0]);
                crow[3 + i * 5 + 4] = String.valueOf(cverts[i][1]);
            }
            double[] cwinParse = GalleryPack.quadUvWindow(crow);
            GalleryPack.rewriteQuadUvs(crow, cwinParse, contentWin);
            double[][] crewrite = new double[4][2];
            for (int i = 0; i < 4; i++) {
                crewrite[i][0] = Double.parseDouble(crow[3 + i * 5 + 3]);
                crewrite[i][1] = Double.parseDouble(crow[3 + i * 5 + 4]);
            }
            expect(failures, crewrite[0][0] == 0.0 && crewrite[0][1] == 0.0
                            && Math.abs(crewrite[1][0] - 12.0) < 1e-9 && crewrite[1][1] == 0.0
                            && Math.abs(crewrite[2][0] - 12.0) < 1e-9 && Math.abs(crewrite[2][1] - 6.0) < 1e-9
                            && crewrite[3][0] == 0.0 && Math.abs(crewrite[3][1] - 6.0) < 1e-9,
                    "rebase: the content-target rewrite maps the window corners to (0,0)-(12,6), orientation preserved");
            String[] cmirrored = new String[23];
            java.util.Arrays.fill(cmirrored, "0");
            double[][] cmverts = {{10.0, 6.0}, {4.0, 6.0}, {4.0, 4.0}, {10.0, 4.0}};
            for (int i = 0; i < 4; i++) {
                cmirrored[3 + i * 5 + 3] = String.valueOf(cmverts[i][0]);
                cmirrored[3 + i * 5 + 4] = String.valueOf(cmverts[i][1]);
            }
            GalleryPack.rewriteQuadUvs(cmirrored, GalleryPack.quadUvWindow(cmirrored), contentWin);
            expect(failures, Math.abs(Double.parseDouble(cmirrored[6]) - 12.0) < 1e-9
                            && Double.parseDouble(cmirrored[11]) == 0.0,
                    "rebase: the content-target law keeps the mirrored reversal (u 10..4 -> 12..0)");

            // THE NAMED GUARDS: every skip is honest and quiet.
            expect(failures, GalleryPack.rebaseQuadSprite(noJars, "~" + hash,
                    0, 0, 16, 16, null, null) == null,
                    "rebase: a full-tile window already rides the proven-live path");
            expect(failures, GalleryPack.rebaseQuadSprite(noJars, "~" + hash,
                    3.5, 3.0, 3.5, 6.0, null, null) == null,
                    "rebase: a zero-span window rides the emitter's own skip");
            expect(failures, GalleryPack.rebaseQuadSprite(noJars, "~" + hash,
                    -1.0, 3.0, 6.5, 6.0, null, null) == null,
                    "rebase: an out-of-range window is not the stretch law's population");
            expect(failures, GalleryPack.rebaseQuadSprite(noJars, "~fedcba9876543210",
                    3.5, 3.0, 6.5, 6.0, null, null) == null,
                    "rebase: a missing tile rides unchanged (the honest absence)");
            expect(failures, GalleryPack.rebaseQuadSprite(noJars, "fixture:item/widget",
                    3.5, 3.0, 6.5, 6.0, null, null) == null,
                    "rebase: an item-atlas sprite keeps the mixing laws' named ref");
            var tints = new java.util.HashMap<String, double[]>();
            tints.put("fixture:block/mixed", new double[]{0.5, 0.5, 0.5});
            expect(failures, GalleryPack.rebaseQuadSprite(noJars, "fixture:block/mixed",
                    3.5, 3.0, 6.5, 6.0, tints, null) == null,
                    "rebase: a per-sprite tint row keys the named ref — the row keeps it");

            // THE LEDGER: use rows name the derived ref, skip rows name their guard.
            var rows = GalleryPack.drainRebaseRows();
            boolean ledgerHonest = rows.stream().anyMatch(r -> r[0].equals("use")
                            && r[1].equals("~" + hash) && r[3].equals(first))
                    && rows.stream().anyMatch(r -> r[0].equals("skip")
                            && r[1].equals("fixture:block/mixed") && r[4].equals("1"));
            expect(failures, ledgerHonest,
                    "rebase: the ledger carries the use and the named skip rows");
            Path ledger = root.resolve("rebase.tsv");
            GalleryPack.writeRebaseLedger(rows, ledger);
            expect(failures, Files.readAllLines(ledger).stream()
                            .anyMatch(l -> l.startsWith("use\t~" + hash)),
                    "rebase: the ledger rides rebase.tsv next to the manifests");

            // THE PACK-SIDE AUDIT: a mixed sub-range window over a RAW captured
            // ref = a miss; the derived ref, the full-tile window and the opaque
            // window escape; the material-alias and sheet refs are other contracts.
            TreeMap<String, byte[]> entries = new TreeMap<>();
            String hostedTile = "assets/c-imagine/textures/block/items/captured_" + hash + ".png";
            entries.put(hostedTile, Files.readAllBytes(root.resolve("textures").resolve(hash + ".png")));
            String derivedRef = "c-imagine:block/items/captured_" + first.substring(1);
            entries.put("assets/c-imagine/textures/block/items/captured_" + first.substring(1) + ".png",
                    Files.readAllBytes(derivedTile));
            JsonObject wrapper = new JsonObject();
            JsonObject tex = new JsonObject();
            tex.addProperty("q0", "c-imagine:block/items/captured_" + hash);
            tex.addProperty("q1", derivedRef);
            tex.addProperty("q2", "c-imagine:block/objcut/sheet0");
            wrapper.add("textures", tex);
            JsonArray els = new JsonArray();
            els.add(faceElement(3.5, 3.0, 6.5, 6.0, "#q0"));   // mixed sub-range over the raw tile (the dot texels inside)
            els.add(faceElement(0, 0, 16, 16, "#q0"));          // the full-tile window
            els.add(faceElement(0.5, 6.0, 4.0, 7.0, "#q0"));    // the opaque window
            els.add(faceElement(3.5, 3.0, 6.5, 6.0, "#q1"));   // the derived ref
            els.add(faceElement(3.5, 3.0, 6.5, 6.0, "#q2"));   // the sheet contract
            wrapper.add("elements", els);
            entries.put(GalleryPack.WRAPPER_PREFIX + "9001.json",
                    wrapper.toString().getBytes(StandardCharsets.UTF_8));
            var derivedRows = new java.util.ArrayList<String[]>();
            derivedRows.add(new String[]{"use", "~" + hash, "3.5,3.0,6.5,6.0", first, "1"});
            var misses = GalleryPack.auditRebaseCoverage(entries, derivedRows);
            expect(failures, misses.size() == 1
                            && misses.get(0)[0].equals("g9001.json")
                            && misses.get(0)[2].equals("c-imagine:block/items/captured_" + hash),
                    "rebase audit: exactly the raw mixed sub-range window is the miss");
        } finally {
            GalleryPack.setQuadDir(null);
            deleteRecursively(root);
        }
    }

    /** One rect face element for the rebase audit fixture. */
    private static JsonObject faceElement(double u0, double v0, double u1, double v1, String tex) {
        JsonObject el = new JsonObject();
        JsonArray from = new JsonArray();
        for (double d : new double[]{1, 2, 3}) {
            from.add(d);
        }
        el.add("from", from);
        JsonObject faces = new JsonObject();
        JsonObject south = new JsonObject();
        JsonArray uv = new JsonArray();
        for (double d : new double[]{u0, v0, u1, v1}) {
            uv.add(d);
        }
        south.add("uv", uv);
        south.addProperty("texture", tex);
        faces.add("south", south);
        el.add("faces", faces);
        return el;
    }

    private static void deleteRecursively(Path p) throws IOException {
        if (Files.isDirectory(p)) {
            try (var s = Files.list(p)) {
                for (Path c : s.toList()) {
                    deleteRecursively(c);
                }
            }
        }
        Files.deleteIfExists(p);
    }
}
