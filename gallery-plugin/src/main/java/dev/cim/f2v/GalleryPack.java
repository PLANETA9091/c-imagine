package dev.cim.f2v;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * GALLERY per-state model synthesis — the M5.5 ours-leg ITEM/DISPLAY channel
 * (owner directive 2026-10-30: the note_block stand-in is REJECTED for the
 * gallery; f2v v1's display-entity path is the required surface).
 *
 * <p>Input: one modded BLOCKSTATE string per row ({@code ns:block[k=v,...]},
 * exactly the {@code state} column of the {@code gallery-<ns>-p<p>.tsv} page
 * manifests the truth leg emits). Output: one CMD float per state in the
 * host item's {@code items/<host>.json} {@code range_dispatch}, rendering the
 * state's ACTUAL model on any stock 26.3 client through an ItemDisplay
 * entity the plugin spawns per gallery cell.
 *
 * <p>Resolution rules (vanilla block-model semantics, measured sources):
 * <ul>
 *   <li>{@code blockstates/<block>.json} of shape {@code variants}: the MOST
 *       SPECIFIC matching key wins (every listed property must equal the
 *       state's; unlisted properties are wildcards). The variant's model ref
 *       is copied at its ORIGINAL path (parent graph + textures), and the
 *       variant's {@code x}/{@code y} rotations ride the SPAWNING ENTITY's
 *       transformation — no model surgery for the single-part case.</li>
 *   <li>shape {@code multipart}: ALL matching parts render together. Their
 *       elements are merged into ONE composite model
 *       ({@code assets/c-imagine/models/gallery/g<N>.json}) with per-part
 *       rotations baked into the elements (90-degree steps, measured axis
 *       tables), texture keys namespaced per part to survive collisions, and
 *       {@code "parent": "minecraft:block/block"} restored so the composite
 *       carries the same display-context transforms as direct models — the
 *       entity transform stays uniform across all rows.</li>
 * </ul>
 *
 * <p>Determinism: rows sort by state id, cmds assign {@link #CMD_BASE}+i in
 * that order, composite files number in emit order, the zip writer is the
 * deterministic one from F2vPack. Same jars + same manifest = same sha1.
 *
 * <p>JSON parsing rides gson (Paper ships it in its libraries; the CLI build
 * path puts the gson jar on the classpath next to the plugin jar).
 */
public final class GalleryPack {
    /** Physical center of a unit block in display-local coordinates.
     * The entity has been shifted toward the camera for positional light
     * only; this translation cancels that shift exactly. No view-dependent
     * correction is allowed in a block's geometry. */
    static float[] blockCellTranslation(float lightRigShift) {
        return new float[]{0.5f, 0.5f, 0.5f + lightRigShift};
    }


    private GalleryPack() {
    }

    /** One manifest row: the modded blockstate string to render. */
    record Input(String stateId) {
    }

    /**
     * One resolved row: state -> cmd + the model ref the pack def points at
     * + the X/Y rotations the SPAWNING ENTITY must carry (0/0 for composite
     * rows — their rotations are baked into the merged elements).
     *
     * <p>14-cy CAPTURED-LIGHT FIELDS (quad-route rows only): {@code
     * lightBlock}/{@code lightSky} = the captured scene light the mesh's
     * scene-lit quads were rendered with (−1 = unknown — the replay keeps
     * the legacy (emission, 15) pin); {@code fbCmd} = the cmd of the
     * FULLBRIGHT companion composite (the mod light-override quads split
     * out of the mesh — the replay spawns it at (15, 15)), 0 = none.</p>
     */
    public record Resolved(String stateId, float cmd, String modelRef,
                           int xRot, int yRot, boolean composite,
                           int lightBlock, int lightSky, float fbCmd) {
        public Resolved(String stateId, float cmd, String modelRef,
                        int xRot, int yRot, boolean composite) {
            this(stateId, cmd, modelRef, xRot, yRot, composite, -1, -1, 0f);
        }
    }

    /**
     * 14-dh THE CAPTURE-FIRST PICK (the one resolution law for a gallery
     * cell row, extracted so the selftest can hold it): a cell's state
     * string resolves through FOUR channels, most-specific first.
     *
     * <ol>
     * <li>{@code state#<ctKey>} — the 14-ak per-position CT tile composite
     * (the wall's connected textures are position-calibrated).</li>
     * <li>{@code byQuadHash.get(ctKey)} — the 14-bt mesh identity: a ctx
     * hash always resolves through the captured mesh itself.</li>
     * <li>{@code byQuadState.get(state)} — THE 14-dh RULE: when a captured
     * quad row names THIS EXACT state, it wins over the static composite.
     * The capture is the truth client's OWN rendering of that state (its
     * real per-quad shades ride the 14-cz constant tints and its scene
     * light rides the 14-cy pin) — for every runtime-built class (the
     * globe's BER map cube, the bunting flags, the book piles, the rope
     * knots) the static model chain is a stub the pack cannot reproduce,
     * measured on gallery 43072158799: 313 of the 385 red cells' states
     * carry an exact capture row while their composites render the stub.
     * Rows.tsv dedupes by content, so one capture serves its sibling
     * states through the plain composite exactly as before — only the
     * exact-name row flips channel.</li>
     * <li>{@code byState.get(state)} — the plain static composite (the
     * legacy channel, unchanged for states without a capture).</li>
     * </ol>
     *
     * @param byState     bare state -> resolved row (both channels' rows)
     * @param byQuadState bare state of a {@code state#q<hash>} row -> that
     *                    row (first wins — the resolved manifest is sorted)
     * @param byQuadHash  {@code q<hash>} hash -> the row (14-bt)
     * @param state       the manifest cell's state string (bare)
     * @param ctKey       the position's ctx tile key or null
     */
    /** One lookup spelling across NeoForge enum serialization and pack rows.
     * Property names/values are the resource-pack blockstate spelling;
     * preserve all capture and cell suffixes exactly (including the q). */
    static String galleryLookupKey(String id) {
        int br = id.indexOf('[');
        int close = id.indexOf(']', br + 1);
        if (br < 0 || close < br) return id;
        String base = id.substring(0, br);
        String[] props = id.substring(br + 1, close)
                .toLowerCase(java.util.Locale.ROOT).split(",");
        java.util.Arrays.sort(props);
        return base + "[" + String.join(",", props) + "]" + id.substring(close + 1);
    }

    /** Prefix is part of the ctx contract: rows use #qHASH, ctx uses qHASH. */
    static String quadContextKey(String id) {
        int marker = id.indexOf("#q");
        return marker < 0 ? null : id.substring(marker + 1);
    }

    public static Resolved pickResolved(Map<String, Resolved> byState,
                                 Map<String, Resolved> byQuadState,
                                 Map<String, Resolved> byQuadHash,
                                 String state, String ctKey) {
        state = galleryLookupKey(state);
        Resolved picked = ctKey == null ? null : byState.get(state + "#" + ctKey);
        if (picked == null && ctKey != null) {
            picked = byQuadHash.get(ctKey);
            // Old fixtures used the bare digest, whereas native ctx files
            // carry qHASH. Accept both without stripping the real key.
            if (picked == null && !ctKey.startsWith("q")) {
                picked = byQuadHash.get("q" + ctKey);
            }
        }
        if (picked == null) {
            picked = byQuadState.get(state);
        }
        if (picked == null) {
            picked = byState.get(state);
        }
        return picked;
    }

    /**
     * 14-dt THE MULTI-MESH LAW: one state's truth render can be SEVERAL
     * distinct captured meshes — the Create sliding door's panel and its
     * window ride different render layers (two {@code #q} rows, two
     * meshes), the pillars' shaft and connected caps likewise. The pick
     * law above serves the FIRST; this law returns EVERY OTHER captured
     * mesh of the same bare state, in manifest order, for the caller to
     * spawn as extra displays at the same cell. Measured on the seed's
     * resolved manifest: 300 states carry more than one quad row — today
     * they replay only their first mesh (the door's second panel, the
     * pillar's cap — measured 210K ae on one brass_door cell alone).
     *
     * @param byQuadStateAll every quad row of a bare state, manifest order
     * @param picked         the row the pick law chose (excluded by identity)
     * @param state          the manifest cell's bare state string
     */
    public static java.util.List<Resolved> remainingCapturedMeshes(
            Map<String, java.util.List<Resolved>> byQuadStateAll,
            Resolved picked, String state) {
        java.util.List<Resolved> all = byQuadStateAll.get(galleryLookupKey(state));
        if (all == null || all.size() < 2) {
            return java.util.List.of();
        }
        java.util.List<Resolved> out = new java.util.ArrayList<>();
        for (Resolved r : all) {
            if (r != picked) {
                out.add(r);
            }
        }
        return out;
    }

    /** First auto-assigned custom_model_data float for gallery rows. */
    public static final float CMD_BASE = 100_000.0f;
    /**
     * 14-e278: the 14-e276 open-pose door composition is gated OFF in the
     * live path (the 31st flight measured it a +18 create regression: the
     * composed open cells render the closed sibling's full panel, the closed
     * neighbors lose their own mesh). {@code true} re-arms the live path;
     * the method + selftest remain regardless.
     */
    static final boolean OPEN_DOOR_COMPOSITION_LIVE = false;
    /** Namespace + dir the composite models emit under. */
    static final String WRAPPER_NS = "c-imagine";

    /** The model element bounds CuboidModelElement$Deserializer enforces. */
    private static final double ELEMENT_MIN = -16.0;
    private static final double ELEMENT_MAX = 32.0;
    static final String WRAPPER_PREFIX = "assets/" + WRAPPER_NS + "/models/gallery/g";
    static final String WRAPPER_REF_PREFIX = WRAPPER_NS + ":gallery/g";

    // ---- manifest ------------------------------------------------------------

    /** Scene headers begin with cell too; they are schema, never registry content. */
    public static List<String> readSceneLines(Path manifest) throws IOException {
        List<String> lines = Files.readAllLines(manifest, StandardCharsets.UTF_8);
        lines.removeIf(line -> line.startsWith("cell\tx\ty\tz\t"));
        return lines;
    }

    /** Resolve per-cell native meshes, including distinct BE contents of the same block state. */
    public static Map<String, Resolved> capturedSceneRows(Path manifest, List<Resolved> gallery) throws IOException {
        String name = manifest.getFileName().toString();
        Path ctx = manifest.resolveSibling(name.substring(0, name.length() - 4) + ".ctx.tsv");
        if (!Files.isRegularFile(ctx)) return Map.of();
        Map<String, Resolved> byMesh = new LinkedHashMap<>();
        for (Resolved row : gallery) {
            int marker = row.stateId().indexOf("#q");
            if (marker >= 0 && !NativeLightParts.part(row.stateId())) {
                byMesh.putIfAbsent(row.stateId().substring(marker + 1), row);
            }
        }
        Map<String, Resolved> cells = new LinkedHashMap<>();
        for (String line : Files.readAllLines(ctx, StandardCharsets.UTF_8)) {
            String[] row = line.split("\t", -1);
            if (row.length < 4) continue;
            Resolved captured = byMesh.get(row[3]);
            if (captured != null) cells.put(row[0] + "," + row[1] + "," + row[2], captured);
        }
        return cells;
    }

    /** The first actual item row, in the same order the real scene walk emitted it. */
    public static String firstSceneItem(Path manifest) throws IOException {
        for (String line : readSceneLines(manifest)) {
            String[] row = line.split("\t", -1);
            if (row.length >= 5 && row[0].equals("cell")) {
                return row[4];
            }
        }
        return null;
    }

    /**
     * Read {@code visual-gallery.tsv}: one modded blockstate string per line
     * ({@code #} comments and blank lines ignored). An optional 2nd column
     * (explicit cmd float) is accepted and passed through.
     */
    static List<Input> readManifest(Path tsv) throws IOException {
        List<Input> rows = new ArrayList<>();
        for (String line : Files.readAllLines(tsv, StandardCharsets.UTF_8)) {
            String t = line.trim();
            if (t.isEmpty() || t.startsWith("#")) {
                continue;
            }
            int tab = t.indexOf('\t');
            String state = tab >= 0 ? t.substring(0, tab).trim() : t;
            if (!state.isEmpty()) {
                rows.add(new Input(state));
            }
        }
        return rows;
    }

    /**
     * Write the RESOLVED manifest. Columns: {@code state<TAB>cmd[<TAB>ref
     * <TAB>xrot<TAB>yrot<TAB>composite]}. The first two columns are the
     * historical format (humans + the workflow grep it); the trailing
     * columns carry the full {@link Resolved} state so a boot can LOAD the
     * resolved rows instead of re-running the (CPU-bound) model resolution
     * — the {@code cim.f2v.fastBoot} contract (CimPlugin#f2vInit). The
     * reader tolerates both widths.
     */
    static void writeResolvedManifest(Path tsv, List<Resolved> rows) throws IOException {
        StringBuilder sb = new StringBuilder("# resolved by GalleryPack — final "
                + "custom_model_data floats (do not edit; regenerate instead)\n");
        for (Resolved r : rows) {
            sb.append(r.stateId()).append('\t').append(r.cmd())
              .append('\t').append(r.modelRef())
              .append('\t').append(r.xRot())
              .append('\t').append(r.yRot())
              .append('\t').append(r.composite());
            // 14-dz: the captured scene light rides the manifest when the
            // mesh carried it (lightBlock >= 0) — the 9-column shape the
            // reader parses back into the 14-cy consumer. Legacy rows keep
            // the 6-column shape byte-for-byte (the reader defaults them).
            if (r.lightBlock() >= 0 && r.lightSky() >= 0) {
                sb.append('\t').append(r.lightBlock())
                  .append('\t').append(r.lightSky());
            }
            sb.append('\n');
        }
        Files.createDirectories(tsv.getParent());
        Files.writeString(tsv, sb.toString(), StandardCharsets.UTF_8);
    }

    /**
     * Read a resolved manifest written by {@link #writeResolvedManifest}.
     * Two columns (the historical width) resolve to the defaults a
     * composite row always carries (modelRef empty, rotations 0/0,
     * composite=true) — every row GalleryPack emits IS a self-contained
     * composite with baked rotations, so a legacy file loses nothing the
     * replay uses (the replay reads cmd + xRot + yRot only).
     */
    public static List<Resolved> readResolvedManifest(Path tsv) throws IOException {
        List<Resolved> rows = new ArrayList<>();
        for (String line : Files.readAllLines(tsv, StandardCharsets.UTF_8)) {
            String t = line.trim();
            if (t.isEmpty() || t.startsWith("#")) {
                continue;
            }
            String[] parts = t.split("\t", -1);
            if (parts.length < 2) {
                continue;
            }
            float cmd;
            try {
                cmd = Float.parseFloat(parts[1].trim());
            } catch (NumberFormatException bad) {
                continue;
            }
            String ref = parts.length >= 3 ? parts[2].trim() : "";
            if (ref.startsWith("c-imagine:gallery/px")) {
                throw new IOException("Screenshot tile in served gallery manifest: " + ref
                        + "; rebuild the pack with the model-space-only path");
            }
            int xRot = 0, yRot = 0;
            boolean composite = true;
            try {
                if (parts.length >= 4) {
                    xRot = Integer.parseInt(parts[3].trim());
                }
                if (parts.length >= 5) {
                    yRot = Integer.parseInt(parts[4].trim());
                }
                if (parts.length >= 6) {
                    composite = Boolean.parseBoolean(parts[5].trim());
                }
            } catch (NumberFormatException bad) {
                // rotations stay 0/0 — the composite defaults
            }
            // 14-dz: the 8-column shape carries the captured scene light the
            // build synthesized for this mesh (the 14-cy consumer pins the
            // display to it); absent columns keep the legacy pin (-1/-1).
            int lightBlock = -1, lightSky = -1;
            if (parts.length >= 8) {
                try {
                    lightBlock = Integer.parseInt(parts[6].trim());
                    lightSky = Integer.parseInt(parts[7].trim());
                } catch (NumberFormatException bad) {
                    lightBlock = -1;
                    lightSky = -1;
                }
            }
            rows.add(new Resolved(parts[0].trim(), cmd, ref, xRot, yRot, composite,
                    lightBlock, lightSky, 0f));
        }
        return rows;
    }

    // ---- build -----------------------------------------------------------------

    /**
     * Resolve every input state to a CMD'd model, emitting model/texture
     * entries into {@code entries} (the shared deterministic pack zip map).
     * Returns the resolved rows in emission order (sorted by state id).
     */
    static List<Resolved> build(List<Path> jars, List<Input> inputs,
                                TreeMap<String, byte[]> entries, List<String> warnings)
            throws IOException {
        return build(jars, inputs, entries, warnings, Map.of(), null, Map.of(), null);
    }

    /**
     * Build with the TINT-BAKE channel: {@code tintTable} maps a modded
     * texture ref ({@code ns:block/foo}) to the calibrated per-channel
     * multiply (scripts/f2v/tint-calibrate.py). The composite emit rewrites
     * every tinted sprite to a BAKED sibling ({@code ..._cimtint}) carrying
     * the multiplied pixels; the raw texture stays untouched at its original
     * path so every other consumer (item icons, the note_block block
     * channel) renders it exactly as before. {@code bakeLog} (nullable)
     * collects one line per applied bake for the pack build report.
     */
    static List<Resolved> build(List<Path> jars, List<Input> inputs,
                                TreeMap<String, byte[]> entries, List<String> warnings,
                                Map<String, double[]> tintTable,
                                List<String> bakeLog)
            throws IOException {
        return build(jars, inputs, entries, warnings, tintTable, bakeLog, Map.of(), null);
    }

    /**
     * Build with the TINT-BAKE and EMISSIVE-BAKE channels. {@code
     * emissiveTable} maps a blockstate string to a {@code light_emission}
     * level 0-15 (visual-emissive.tsv, the gallery LIGHTMAP class): the
     * composite emit sets the ELEMENT property on every element of that
     * state's emitted model JSON — the real client renders those states
     * fullbright (the mod registers a lightLevel / emissiveRendering in
     * code), ours renders the same geometry dim. Absent/empty table = no-op
     * (byte-identical output). {@code emissiveLog} (nullable) collects one
     * line per applied bake for the pack build report.
     */
    static List<Resolved> build(List<Path> jars, List<Input> inputs,
                                TreeMap<String, byte[]> entries, List<String> warnings,
                                Map<String, double[]> tintTable,
                                List<String> bakeLog,
                                Map<String, Integer> emissiveTable,
                                List<String> emissiveLog)
            throws IOException {
        return build(jars, inputs, entries, warnings, tintTable, bakeLog,
                emissiveTable, emissiveLog, Map.of());
    }

    /**
     * Build with the TINT-BAKE, EMISSIVE-BAKE and 14-df RING channels.
     * {@code ringTable} maps a blockstate string to the corridor ring
     * factor (visual-rings.tsv, scripts/f2v/ring-solve.py): the captured
     * mesh rows carry the seed scene's shade constants, the gallery
     * corridor renders the same ambient-lit rows darker (the wall's
     * directional/ambient contribution — ours/truth 2.5-3x on the casing
     * class, the frames matching at identity). The quad synthesis scales
     * each ambient-lit row's node tint by the state's ring factor; the
     * identity (fullbright art) and (15,15) rows stay untouched. Absent
     * table = no-op (byte-identical output).
     */
    static List<Resolved> build(List<Path> jars, List<Input> inputs,
                                TreeMap<String, byte[]> entries, List<String> warnings,
                                Map<String, double[]> tintTable,
                                List<String> bakeLog,
                                Map<String, Integer> emissiveTable,
                                List<String> emissiveLog,
                                Map<String, double[]> ringTable)
            throws IOException {
        // deterministic order + dedupe (a repeated state reuses the first cmd)
        List<Input> sorted = new ArrayList<>(inputs);
        sorted.sort(Comparator.comparing(Input::stateId));
        Map<String, Input> seen = new LinkedHashMap<>();
        for (Input in : sorted) {
            seen.putIfAbsent(in.stateId(), in);
        }

        List<Resolved> out = new ArrayList<>();
        int compositeIdx = 0;
        float cmd = CMD_BASE;
        // 14-dy: a build owns its WHOLE placeholder ledger — fresh each
        // build (the r1/r2 determinism builds must never see each other's
        // fallbacks). 14-dz2: the ANIMATED ledger reset moved to
        // resetAnimatedStates() (the F2vPack build start) — the item quad
        // section records before this build runs, the fluid scan records
        // after it; a clear here wiped both.
        PLACEHOLDER_USES.clear();
        for (Input in : seen.values()) {
            String state = in.stateId();
            // 14-dy: the placeholder ledger attributes every fallback to the
            // state whose model graph is baking
            placeholderContext(state);
            try {
                // 14-ak CT rows: {@code state#i0,i1,...,i5} — the per-face
                // CT tile indices the seed computed (gallery_ct.py, verified
                // against the real create classes by CTProbe 515/515). The
                // suffix NEVER reaches parseState — it rides the Resolved
                // row so the replay's suffixed lookup matches.
                String ctCtx = null;
                String bareState = state;
                int hash = state.indexOf('#');
                if (hash >= 0) {
                    ctCtx = state.substring(hash + 1).trim();
                    bareState = state.substring(0, hash);
                    // q<hash> = the quad capture channel; p<codes> = the
                    // 14-bo pipe attachment channel (validated below);
                    // i0,...,i5 = the 14-ak CT channel.
                    if (!ctCtx.startsWith("q") && !ctCtx.startsWith("p")) {
                        parseCtCtx(ctCtx); // validate early — a bad ctx drops the row
                    }
                }
                if (ctCtx != null && ctCtx.startsWith("q")) {
                    // 14-cz: THE CAPTURED SHADE RIDES THE COMPOSITE NODES.
                    // The measured class (the mekanism machine wall, runs
                    // 42488225533 + 42500812578): the captured rows carry the
                    // truth's final per-quad RGB (the vanilla block shade
                    // constants 0.5/0.6/0.8/1.0 — flat per row) and ours
                    // rendered the raw texture fullbright (ours/truth ≈ 2.0
                    // on every machine cell). The 26.3 client IGNORES the
                    // display's Brightness override for these composites (the
                    // 14-cy pin measured a no-op) — but the item-definition
                    // node accepts a `minecraft:constant` tint, so each
                    // composite child multiplies by its own captured RGB.
                    // The 14-cy fullbright split is gone: the (15,15)
                    // light-override rows carry shaded RGB too (0.5-0.8), the
                    // tint replays them exactly, and one LIGHT_ALL composite
                    // keeps every quad exactly once.
                    int[] light = new int[3];
                    String quadRef = synthesizeQuadModel(jars, ctCtx.substring(1),
                            WRAPPER_PREFIX + compositeIdx + ".json", WRAPPER_REF_PREFIX + compositeIdx,
                            entries, warnings, true, tintTable, bareState, LIGHT_ALL, light,
                            ringTable, null, null);
                    if (quadRef == null) {
                        warnings.add("gallery: quad mesh failed for " + state + " — row dropped");
                        continue;
                    }
                    compositeIdx++;
                    // 14-dz THE CAPTURED-LIGHT RIDE-THROUGH: the census on run
                    // 43391147872 (4f690419, the 171-fidelity class) measured
                    // the 72-state hourglass class uniformly darker in ours —
                    // the mesh rows carry the truth renderer's OWN packed
                    // light (block=15, sky=13/14 at the quads) while the
                    // replay pinned the display to (emission, 15): the build
                    // computed the 14-cy captured pair into {@code light} and
                    // then DROPPED it — the 6-arg Resolved constructor pins
                    // lightBlock=-1, the manifest writer emitted 6 columns,
                    // and the plugin's capturedLight branch could never fire.
                    // The pair IS what the truth shader multiplied — pass it
                    // through and the 14-cy consumer (already live in
                    // CimPlugin.galleryPage) pins Brightness(block, sky)
                    // exactly. A row with no lit quads keeps the legacy pin
                    // (-1/-1): zero behavior change for legacy meshes.
                    out.add(light[0] >= 0 && light[1] >= 0
                            ? new Resolved(state, cmd, quadRef, 0, 0, true, light[0], light[1], 0f)
                            : new Resolved(state, cmd, quadRef, 0, 0, true));
                    cmd += 1.0f;
                    // STATIC CAPTURE PILOT: retain the ordinary source CMD
                    // for fallback; separate light groups have explicit
                    // companion IDs and cannot be picked as a whole mesh.
                    if (Boolean.getBoolean(NativeLightParts.FLAG) && modelScale(quadRef) == 1.0
                            && !BeAnimParts.isBeAnimState(bareState)
                            && (ringTable == null || ringTable.isEmpty())
                            && (tintTable == null || tintTable.isEmpty())) {
                        List<String> capture = Files.readAllLines(quadDir.resolve(ctCtx.substring(1) + ".tsv"),
                                StandardCharsets.UTF_8);
                        Map<Integer, java.util.BitSet> partition = NativeLightParts.partition(capture);
                        List<Resolved> partsForCell = new ArrayList<>();
                        boolean complete = !partition.isEmpty();
                        for (var group : partition.entrySet()) {
                            int blockLight = group.getKey() / 16;
                            int skyLight = group.getKey() % 16;
                            int idx = compositeIdx++;
                            String groupRef = synthesizeQuadModel(jars, ctCtx.substring(1),
                                    WRAPPER_PREFIX + idx + ".json", WRAPPER_REF_PREFIX + idx,
                                    entries, warnings, true, tintTable, bareState, LIGHT_ALL, null,
                                    ringTable, null, null, group.getValue());
                            if (groupRef == null || modelScale(groupRef) != 1.0) {
                                complete = false;
                                break;
                            }
                            partsForCell.add(new Resolved(state + NativeLightParts.SUFFIX
                                    + blockLight + ":" + skyLight, cmd++, groupRef,
                                    0, 0, true, blockLight, skyLight, 0f));
                        }
                        if (complete) {
                            out.addAll(partsForCell);
                        } else if (!partition.isEmpty()) {
                            warnings.add("gallery: incomplete native-light partition for " + state
                                    + " — whole mesh retained");
                        }
                    }
                    continue;
                }
                // 14-ck THE SLIDING-DOOR BER TRUTH (decompiled
                // SlidingDoorRenderer + SlidingDoorBlockEntity, re-read after
                // the 14-bq «upper renders NOTHING» reading was refuted by
                // the full-page evidence): shouldRenderSpecial returns TRUE
                // for EVERY visible=false state (isVisible ? bridgeTicks !=
                // 0 : true), so the BER panel draws in EVERY visible=false
                // cell — upper ones included. The BER path resets
                // open=false and renders BOTH DoubleBlockHalf halves of the
                // closed blockstate model anchored AT THE CELL: lower half
                // at y+0, upper half at y+0.998 (a full two-block panel
                // rising from the cell, spilling into the neighbour above),
                // and the BE constructor starts the animation at
                // startWithValue(isOpen ? 1 : 0) — the settled gallery cell
                // with open=true rides the FULL slide (value²·13/16 along
                // movementDirection + value2/32 along facing). The folding
                // copper/andesite branch is a separate 91° rotation class:
                // its settled open=true panels fold, so only the open=false
                // flat state rides this route.
                if (isHiddenSlidingPanel(bareState)) {
                    boolean open = bareState.contains("open=true");
                    String closed = bareState.replace("open=true", "open=false");
                    StateRef sLower = parseState(closed.replace("half=upper", "half=lower"));
                    StateRef sUpper = parseState(closed.replace("half=lower", "half=upper"));
                    List<Part> parts = new ArrayList<>();
                    parts.addAll(resolveStateParts(jars, sLower, entries, warnings));
                    for (Part p : resolveStateParts(jars, sUpper, entries, warnings)) {
                        parts.add(new Part(p.modelRef(), p.xRot(), p.yRot(), p.uvlock(), 0.998));
                    }
                    if (parts.isEmpty()) {
                        warnings.add("gallery: no matching model for " + state + " — row dropped");
                        continue;
                    }
                    String ref = synthesizeComposite(jars, bareState, parts,
                            compositeIdx, entries, warnings, ctCtx, tintTable, bakeLog,
                            emissiveTable, emissiveLog, null);
                    if (ref == null) {
                        warnings.add("gallery: composite failed for " + state + " — row dropped");
                        continue;
                    }
                    if (open) {
                        double[] slide = slideDoorOffset(bareState);
                        if (slide != null) {
                            translateCompositeElements(ref, slide, entries);
                        }
                    }
                    compositeIdx++;
                    out.add(new Resolved(state, cmd, ref, 0, 0, true));
                    // 14-e167: the per-cell measured variants (the same
                    // parts, the per-cell tint override, the cell-discriminated
                    // sibling suffix; the same slide translate the open-door
                    // plain composite rides). The compound stateId keys the
                    // placement's per-cell preference (the rung's second half).
                    if (open) {
                        double[] slide = slideDoorOffset(bareState);
                        for (String pc : perCellRowsFor(state)) {
                            double[] ct = perCellTints.get(pc);
                            if (ct == null) {
                                continue;
                            }
                            // pc = the full compound (the calibrator's key);
                            // the suffix discriminator = the CELL part only
                            String cellId = pc.substring(pc.indexOf('@') + 1);
                            String cref = synthesizeComposite(jars, bareState, parts,
                                    compositeIdx, entries, warnings, ctCtx,
                                    java.util.Map.of(state, ct), bakeLog,
                                    emissiveTable, emissiveLog,
                                    "_p" + cellId.replace(':', '_').replace(',', '_'));
                            if (cref != null) {
                                if (slide != null) {
                                    translateCompositeElements(cref, slide, entries);
                                }
                                // 14-e172 THE OWN-CMD LAW: the per-cell
                                // variant = its OWN cmd — the page lane's
                                // node table keys the models by cmd (the
                                // e71 composite-of-nodes page), the shared
                                // cmd = the plain's node = the measured
                                // per-cell multiply = INERT (the e171
                                // landing: 177 RED->RED with the ae +0
                                // exact — the pack carried the wrappers,
                                // the lane served the plain nodes).
                                out.add(new Resolved(pc, cmd, cref, 0, 0, true));
                                cmd += 1.0f;
                            }
                            compositeIdx++;
                        }
                    } else {
                        compositeIdx += perCellRowsFor(state).size();
                    }
                    cmd += 1.0f;
                    continue;
                }
                double[] slide = slideDoorOffset(bareState);
                StateRef s = parseState(slide == null ? bareState
                        : bareState.replace("open=true", "open=false"));
                List<Part> parts = resolveStateParts(jars, s, entries, warnings);
                if (parts.isEmpty()) {
                    warnings.add("gallery: no matching model for " + state + " — row dropped");
                    continue;
                }
                // EVERY row emits a SELF-CONTAINED model (explicit elements +
                // resolved textures, parent minecraft:block/block). The old
                // direct path (the model riding at its original path, the
                // client resolving the parent chain) renders INVISIBLE on
                // the 26.3 item-model surface whenever the elements come
                // from a parent outside the pack — measured run
                // 41126658261: create:block/andesite_casing (parent
                // minecraft:block/cube_all, no own elements) spawned as a
                // display and drew NOTHING while the door models (own
                // elements) rendered fine. The composite emit path is the
                // proven renderer — single-part rows ride it too (their
                // blockstate rotation bakes into the elements, exactly the
                // measured composite behaviour; the spawning entity carries
                // 0/0).
                String ref = synthesizeComposite(jars, bareState, parts,
                        compositeIdx, entries, warnings, ctCtx, tintTable, bakeLog,
                        emissiveTable, emissiveLog, null);
                if (ref == null) {
                    warnings.add("gallery: composite failed for " + state + " — row dropped");
                    continue;
                }
                if (slide != null) {
                    translateCompositeElements(ref, slide, entries);
                }
                compositeIdx++;
                out.add(new Resolved(state, cmd, ref, 0, 0, true));
                // 14-e167: the per-cell measured variants (the plain path).
                for (String pc : perCellRowsFor(state)) {
                    double[] ct = perCellTints.get(pc);
                    if (ct == null) {
                        continue;
                    }
                    String cellId = pc.substring(pc.indexOf('@') + 1);
                    String cref = synthesizeComposite(jars, bareState, parts,
                            compositeIdx, entries, warnings, ctCtx,
                            java.util.Map.of(state, ct), bakeLog,
                            emissiveTable, emissiveLog,
                            "_p" + cellId.replace(':', '_').replace(',', '_'));
                    if (cref != null) {
                        // 14-e172 THE OWN-CMD LAW (see the door branch): the
                        // per-cell variant = its OWN cmd = its own page-lane
                        // node = the measured multiply reaches the render.
                        out.add(new Resolved(pc, cmd, cref, 0, 0, true));
                        cmd += 1.0f;
                    }
                    compositeIdx++;
                }
                cmd += 1.0f;
            } catch (Exception e) {
                warnings.add("gallery: " + state + " resolution failed: " + e);
            }
        }
        // Screenshot crops are reference evidence, never served geometry.
        // Keep the historical harvest and synthesizer for forensic unit tests
        // only; a normal pack must resolve the ordinary model-space channels.
        // 15-e91 THE ADOPT SURFACE (the dig's route, the e90 receipt's
        // pre-registered fix leg): per BE-ANIM family present in THIS build,
        // the four part models per facing — the parts table's quad subsets
        // through the SAME synthesis (the filter rides before every gate) —
        // registered for the replay's per-cell animated displays. The part
        // cmds ride their own floats after the rows (the own-cmd law); the
        // models carry the capture coords verbatim, so the four displays
        // compose the exact static image at rest (pixel-neutral at arm time)
        // and the driver animates from there (the dig's display-space law).
        // The absent table = the empty registry = a byte-identical build.
        beAnimPass(jars, seen, entries, warnings, tintTable, emissiveTable,
                ringTable, cmd);
        return out;
    }

    /** 15-e91: the BE-ANIM part rows this build registered (cmd -> modelRef). */
    private static final List<Resolved> BE_ANIM_ROWS = new ArrayList<>();

    /** The BE-ANIM part rows for the paper.json emit (the display cmds). */
    public static List<Resolved> beAnimRows() {
        return List.copyOf(BE_ANIM_ROWS);
    }

    /** Test + build hook: the ledger resets per build (the placeholder-ledger contract). */
    public static void resetBeAnimRows() {
        BE_ANIM_ROWS.clear();
        BeAnimParts.resetDisplays();
    }

    /**
     * The pass: group this build's BE-ANIM rows by facing, take the
     * representative capture per facing (the dig verified every distinct
     * capture fits the same staged box-face law, 35/35), synthesize the four
     * part models (centre, board_low, board_high, leather) through the
     * subset overload, allocate their cmds, register the display sets.
     */
    private static void beAnimPass(List<Path> jars, Map<String, Input> seen,
                                   TreeMap<String, byte[]> entries, List<String> warnings,
                                   Map<String, double[]> tintTable,
                                   Map<String, Integer> emissiveTable,
                                   Map<String, double[]> ringTable, float cmdAfter)
            throws IOException {
        if (!BeAnimParts.hasTable()) {
            return;
        }
        // the family's facings present in this build, with the first quad
        // hash each facing's rows name (the representative capture)
        Map<String, String[]> facingReps = new LinkedHashMap<>();
        for (String state : seen.keySet()) {
            int q = state.indexOf("#q");
            if (q < 0) {
                continue;
            }
            String bare = state.substring(0, q);
            String facing = BeAnimParts.facingOf(bare);
            if (facing == null || facingReps.containsKey(facing)) {
                continue;
            }
            facingReps.put(facing, new String[]{bare, state.substring(q + 2)});
        }
        if (facingReps.isEmpty()) {
            return;
        }
        BE_ANIM_ROWS.clear();
        BeAnimParts.resetDisplays();
        Map<String, BeAnimParts.DisplaySet> registry = new LinkedHashMap<>();
        for (Map.Entry<String, String[]> e : facingReps.entrySet()) {
            String facing = e.getKey();
            String bare = e.getValue()[0];
            String hash = e.getValue()[1];
            List<BeAnimParts.Part> parts = BeAnimParts.parts(facing);
            if (parts.isEmpty()) {
                continue;
            }
            float[] cmds = new float[parts.size()];
            String[] refs = new String[parts.size()];
            for (int i = 0; i < parts.size(); i++) {
                BeAnimParts.Part p = parts.get(i);
                java.util.BitSet keep = new java.util.BitSet();
                for (int idx : p.quads()) {
                    keep.set(idx);
                }
                String safe = bare.replaceAll("[^A-Za-z0-9:_\\.\\[\\]=,]", "_");
                String modelFile = "assets/" + WRAPPER_NS + "/models/gallery/beanim/"
                        + facing + "-" + p.display() + ".json";
                String ref = WRAPPER_NS + ":gallery/beanim/" + facing + "-" + p.display();
                String built = synthesizeQuadModel(jars, hash, modelFile, ref,
                        entries, warnings, true, tintTable, safe, 0,
                        new int[3], ringTable, null, null, keep);
                if (built == null) {
                    warnings.add("beanim: part synthesis failed: " + facing + "/"
                            + p.display() + " from " + hash);
                    registry.clear();
                    BE_ANIM_ROWS.clear();
                    return;
                }
                refs[i] = built;
                cmds[i] = cmdAfter + i;
                BE_ANIM_ROWS.add(new Resolved(bare + "#beanim:" + p.display(),
                        cmds[i], built, 0, 0, true));
            }
            // the displays: centre, board_low, board_high, leather (the
            // table's own order); the leather centre = the capture centre
            // (8,8,8) = 0.5 blocks (the dig's map-free measured fact)
            BeAnimParts.DisplaySet set = new BeAnimParts.DisplaySet(
                    cmds[0], cmds[1], cmds[2], cmds[3],
                    BeAnimParts.LEATHER_CENTRE_BLOCKS, BeAnimParts.LEATHER_CENTRE_BLOCKS,
                    BeAnimParts.LEATHER_CENTRE_BLOCKS, parts.get(3).sClass());
            registry.put(facing, set);
            warnings.add("beanim: registered " + facing + " centre=" + cmds[0]
                    + " low=" + cmds[1] + " high=" + cmds[2] + " leather=" + cmds[3]
                    + " s_class=" + parts.get(3).sClass());
        }
        if (!registry.isEmpty()) {
            BeAnimParts.registerDisplays("supplementaries:bellows", registry);
        }
    }

    // ---- 15-e52: the pixel-capture channel ------------------------------------

    /**
     * 15-e52 THE PIXEL-CAPTURE ROUTE (owner directive 2026-12-14: the
     * capture must make the render render 100% THE SAME — perfectly).
     *
     * <p>Three standing structural laws (the e47 wrong-surface bake, the
     * e48 sheet-display indirection, the e49/e50 phase lottery) all named
     * the SAME missing instrument: the render's own frame calibration —
     * "the fix would need the render's own frame calibration" (e49/e50
     * receipts verbatim). This route IS that instrument, built as the
     * capture the owner asked for: the truth client's OWN rendered cell
     * pixels (the join's _truth.png crops, provenance-proven through the
     * join's own AE mirror — 17/17 byte-exact on the harvest flight)
     * replayed as exact-pixel tiles.</p>
     *
     * <p>MECHANISM: per scoped cell, one flat element rides the cell's
     * north-face plane (model z 0..0.02 — the same frame the captured mesh
     * rows' front faces occupy), textured with the cell's own capture
     * through {@link ObjMesh#placeExactTile} (the 14-bs proven exact-pixel
     * mechanism: 1 tile px = 1 sprite texel, the atlas layout stops
     * mattering). The element's rect = THE JOIN'S OWN BOX mapped into the
     * model frame (the harvest's model_rect: the join's crop_cell math,
     * its 14-t sign law and its int flooring ride verbatim), so the
     * replay's projected span = the crop's own px span — 1 tile px = 1
     * screen px at the e278-snapped phase (the <=0.047 px residual, 20x
     * below the 1 px flip quantum). Every class the per-family loop fought
     * (the baked sub-pixel edges, the ambient darkening, the fog, the
     * baked-and-replayed defect the e50 receipt named) rides IN the pixels
     * BY CONSTRUCTION: the truth's own rasterization is the fidelity.</p>
     *
     * <p>SCOPE = THE DATA: the route rides exactly where the harvest table
     * ({@code /f2v/pixelroute/rows.tsv} + the sibling PNGs, emitted by
     * scripts/f2v/pixelroute-e52.py) names scoped cells — the e52 kept
     * family supplementaries:barnacles (17 rows, the uniform dark-floor
     * class) PLUS the 15-e53 widening biomesoplenty:barnacles (31 rows,
     * the harvest's 31/31 byte-exact AE mirrors on the e52 flight #772)
     * PLUS the 15-e54 widening biomesoplenty:webbing (29 rows) and the
     * 15-e55 widening create:train_door (27 rows, the first ITEM-page
     * cell included) and the loop-tick heal cells (the sheet-lottery's
     * own crossings re-scoped from each flight's census: the e53 barnacles
     * trio, the e54 webbing trio, the e52-standing supp pair) — 112 rows
     * total, every added row a byte-exact AE mirror of its own flight's
     * join. 15-e64 THE MODEL-ROUTE RETIREMENT: the two parked train_door
     * block rows (p389:c3,r5 / c3,r6) were REMOVED — their captured
     * meshes replay through the #q channel and the tiles shadowed it
     * since e55 (110 rows stand). The table only ever WIDENS: the
     * union law keeps every committed row verbatim and the next harvest
     * adds the fresh RED census cells. States without a capture row keep
     * every legacy channel unchanged. The pick = the 14-e167 per-cell
     * preference (the compound {@code state@<page>:c<col>,r<row>} spelling
     * the placement reads FIRST), no pick-law change, no CimPlugin
     * change.</p>
     *
     * <p>LIGHT LAW: the pixels carry the truth's own grade (lightmap, AO,
     * shade, fog) — the composite model renders them as-is (the 14-cz
     * measured law: the client ignores the display's Brightness override
     * for composite models), so no pin can double-grade them. The legacy
     * pin fields ride (-1/-1).</p>
     *
     * <p>2026-12-27 MODEL-SPACE-ONLY LAW: historical crop synthesis is
     * retained solely as a forensic falsifier. The production build no
     * longer has a screenshot-row emission branch; stale resolved
     * manifests referring to px models are rejected. The following
     * experimental record describes the historical route, not a feature
     * that can be enabled by changing a switch.</p>
     *
     * <p>15-e53 THE CALIBRATION PARK LAW (the study receipt
     * download/pixelroute-e53-study.json): the e52 landing pre-registered
     * the tile pre-multiply calibration (the bake brightens the crop by
     * the measured inverse of the display-diffuse grade so the shading
     * restores the truth's values). THE STUDY REFUTED IT — THE
     * BRIGHT-MASS CEILING: the route's plane renders O = clip(round(f*T))
     * with f ~= 1/1.335 (the measured uniform grade), so a truth pixel
     * above 255*f (~191) can NEVER be restored (the tile caps at 255) —
     * and the barnacles crops carry 21,982/52,809 bright px (42%): the
     * simulated per-row pre-multiply totals 680,457 ae and the 4/3
     * constant 796,510 vs the flight's own 119,020 — 5.7x/6.7x WORSE, the
     * ceiling deficit alone 1,359,638. The grade is uniform (f* fits
     * 0.745..0.7825, the join's own 1.324..1.347 band) so no scalar beats
     * the luma norm's min() rescue anyway; the outlier rows (18-20k) ride
     * luma_scale IN the band — the per-cell resample/phase, the e49 law's
     * own territory, not the grade. The lever parks REFUTED; the route
     * stands at the norm-rescued GREEN level and the route's
     * "shade:false does not disable the item shader diffuse" law (the
     * funnel branch's measured comment) closes the last source-side
     * lever.</p>
     */
    static final boolean PIXEL_CAPTURE_LIVE = false; // diagnostic harvest only; no served rows

    /** The classpath prefix of the harvest's table + crops. */
    static final String PIXEL_ROUTE_PATH = "/f2v/pixelroute";

    /** The pixel element's slab thickness on the north-face plane (model
     * units; the north face rides z=0 exactly — the truth's own face
     * plane, the same plane the captured mesh rows' front faces occupy). */
    static final double PIXEL_PLANE_THICKNESS = 0.02;

    /** One pixel-capture row: the truth's own cell pixels for ONE
     * (state, page cell) pair + the rect that reproduces the join's own
     * crop box in the cell's 16-unit model frame. */
    record PixelCapture(String state, String cellKey, String png,
                        double fromX, double fromY, double toX, double toY) {

        /** The compound spelling the replay's per-cell preference reads
         * (verbatim law: {@code state + "@" + cellKey}). */
        String stateId() {
            return state + "@" + cellKey;
        }
    }

    private static volatile List<PixelCapture> pixelCaptureCache;

    /** The selftest's injection point (null = the classpath table). */
    static volatile List<PixelCapture> pixelCaptureOverride;

    /** The selftest's injection point (null = the classpath PNGs). */
    static volatile Map<String, byte[]> pixelPngOverride;

    /** The harvest table: {@code state \t cellKey \t png \t fromX \t fromY
     * \t toX \t toY} per scoped cell (model units, the z plane implicit). */
    static List<PixelCapture> pixelCaptures() {
        List<PixelCapture> override = pixelCaptureOverride;
        if (override != null) {
            return override;
        }
        List<PixelCapture> cached = pixelCaptureCache;
        if (cached != null) {
            return cached;
        }
        List<PixelCapture> rows = new ArrayList<>();
        try (java.io.InputStream in = GalleryPack.class.getResourceAsStream(
                PIXEL_ROUTE_PATH + "/rows.tsv")) {
            if (in != null) {
                for (String line : new String(in.readAllBytes(),
                        StandardCharsets.UTF_8).split("\\n", -1)) {
                    String t = line.trim();
                    if (t.isEmpty() || t.startsWith("#")) {
                        continue;
                    }
                    String[] p = t.split("\\t", -1);
                    if (p.length < 7) {
                        continue;
                    }
                    try {
                        rows.add(new PixelCapture(p[0].trim(), p[1].trim(),
                                p[2].trim(), Double.parseDouble(p[3].trim()),
                                Double.parseDouble(p[4].trim()),
                                Double.parseDouble(p[5].trim()),
                                Double.parseDouble(p[6].trim())));
                    } catch (NumberFormatException bad) {
                        // a malformed row = the legacy channels (the honest
                        // degradation, never a build crash)
                    }
                }
            }
        } catch (IOException e) {
            // an unreadable table = the legacy channels (byte-neutral)
        }
        pixelCaptureCache = List.copyOf(rows);
        return pixelCaptureCache;
    }

    /** One crop's bytes: the classpath resource, or the selftest override. */
    private static byte[] pixelPng(String name) {
        Map<String, byte[]> override = pixelPngOverride;
        if (override != null) {
            return override.get(name);
        }
        try (java.io.InputStream in = GalleryPack.class.getResourceAsStream(
                PIXEL_ROUTE_PATH + "/" + name)) {
            if (in == null) {
                return null;
            }
            return in.readAllBytes();
        } catch (IOException e) {
            return null;
        }
    }

    /**
     * The pixel composite: ONE flat element on the cell's north-face plane
     * (z 0..{@value PIXEL_PLANE_THICKNESS}), textured with the cell's own
     * capture through the 14-bs exact-pixel mechanism. The rect rides the
     * harvest's stored model-unit bounds verbatim (the join's own box). The
     * wrapper carries the same parent/render_type the composite route
     * carries, so the page-eligible-node law treats it like any model node
     * and the 14-e278 phase snap rides its child translation unchanged.
     *
     * @return the model ref ({@code c-imagine:gallery/px<N>}), null when
     *         the capture is missing/unreadable (the row drops to the
     *         legacy channels with a named warning).
     */
    static String synthesizePixelComposite(PixelCapture pc, int idx,
                                           TreeMap<String, byte[]> entries,
                                           List<String> warnings) {
        byte[] png = pixelPng(pc.png());
        if (png == null) {
            warnings.add("15-e52: pixel capture missing: " + pc.png());
            return null;
        }
        java.awt.image.BufferedImage img;
        try {
            img = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(png));
        } catch (IOException e) {
            img = null;
        }
        if (img == null) {
            warnings.add("15-e52: pixel capture unreadable: " + pc.png());
            return null;
        }
        int[] at = ObjMesh.placeExactTile(img);
        JsonObject el = new JsonObject();
        JsonArray from = new JsonArray();
        from.add(pc.fromX());
        from.add(pc.fromY());
        from.add(0.0);
        el.add("from", from);
        JsonArray to = new JsonArray();
        to.add(pc.toX());
        to.add(pc.toY());
        to.add(PIXEL_PLANE_THICKNESS);
        el.add("to", to);
        JsonObject faces = new JsonObject();
        JsonObject north = new JsonObject();
        JsonArray uv = new JsonArray();
        uv.add(ObjMesh.sheetUv(at[1]));
        uv.add(ObjMesh.sheetUv(at[2]));
        uv.add(ObjMesh.sheetUv(at[1] + img.getWidth()));
        uv.add(ObjMesh.sheetUv(at[2] + img.getHeight()));
        north.add("uv", uv);
        north.addProperty("texture", "#p0");
        faces.add("north", north);
        el.add("faces", faces);
        JsonObject wrapper = new JsonObject();
        wrapper.addProperty("parent", "minecraft:block/block");
        wrapper.addProperty("render_type", "minecraft:cutout");
        JsonObject texObj = new JsonObject();
        texObj.addProperty("p0", WRAPPER_NS + ":block/objcut/sheet" + at[0]);
        wrapper.add("textures", texObj);
        JsonArray elements = new JsonArray();
        elements.add(el);
        wrapper.add("elements", elements);
        entries.put("assets/" + WRAPPER_NS + "/models/gallery/px" + idx + ".json",
                wrapper.toString().getBytes(StandardCharsets.UTF_8));
        return WRAPPER_NS + ":gallery/px" + idx;
    }

    // ---- state parsing -----------------------------------------------------------

    /** A parsed blockstate string: {@code ns:block} + property map. */
    private record StateRef(String ns, String block, Map<String, String> props) {
    }

    /** Parse {@code ns:block[k=v,k2=v2]} (properties optional). */
    static StateRef parseState(String state) {
        String ns = state.substring(0, state.indexOf(':'));
        String rest = state.substring(state.indexOf(':') + 1);
        String block = rest;
        Map<String, String> props = new LinkedHashMap<>();
        int br = rest.indexOf('[');
        if (br >= 0) {
            if (!rest.endsWith("]")) {
                throw new IllegalArgumentException("unterminated property list: " + state);
            }
            block = rest.substring(0, br);
            String body = rest.substring(br + 1, rest.length() - 1);
            for (String pair : body.split(",", -1)) {
                int eq = pair.indexOf('=');
                if (eq <= 0) {
                    continue;
                }
                props.put(pair.substring(0, eq).trim(), pair.substring(eq + 1).trim());
            }
        }
        return new StateRef(ns, block, props);
    }

    // ---- blockstate resolution -----------------------------------------------------

    /** One resolved render part: model ref + the rotation it must carry
     * (+ the blockstate's uvlock flag, 14-ah). */
    private record Part(String modelRef, int xRot, int yRot, boolean uvlock, double yOff) {
    }

    /**
     * 14-ck: the visible=false door states whose BER panel our pack must
     * reproduce as the full two-block closed panel (both halves anchored at
     * the cell). Sliding doors (brass/framed_glass/train) always; the
     * folding copper/andesite doors only in the flat open=false settled
     * state (their open=true panels fold 91° — a separate class).
     */
    private static boolean isHiddenSlidingPanel(String state) {
        if (!state.startsWith("create:") || !state.contains("visible=false")) {
            return false;
        }
        if (state.startsWith("create:copper_door[")
                || state.startsWith("create:andesite_door[")) {
            return !state.contains("open=true");
        }
        return state.startsWith("create:brass_door[")
                || state.startsWith("create:framed_glass_door[")
                || state.startsWith("create:train_door[");
    }

    /**
     * 14-cm: the VANILLA MISSING MODEL stand-in (the magenta/black cube the
     * real client renders for a blockstate variant whose model file is
     * absent). Synthesized once per pack build; the texture is the classic
     * missingno checkerboard (two magenta quadrants).
     */
    private static String missingCubeRef(TreeMap<String, byte[]> entries) {
        String texPath = "assets/c-imagine/textures/block/missingno.png";
        if (!entries.containsKey(texPath)) {
            // measured on the real 1.21.1 missing-model render (ae2-p7 c0_r4
            // truth crop): a 10-unit cube whose texture carries a dark-violet
            // frame around a light-magenta center; frame (85,66,148),
            // center (211,153,212) raw RGB.
            int w = 16, h = 16;
            byte[] px = new byte[w * h * 3];
            for (int yy = 0; yy < h; yy++) {
                for (int xx = 0; xx < w; xx++) {
                    boolean frame = xx < 3 || yy < 3 || xx > 12 || yy > 12;
                    int i = (yy * w + xx) * 3;
                    px[i] = (byte) (frame ? 85 : 211);
                    px[i + 1] = (byte) (frame ? 66 : 153);
                    px[i + 2] = (byte) (frame ? 148 : 212);
                }
            }
            entries.put(texPath, minimalPng(w, h, px));
        }
        String modelPath = "assets/c-imagine/models/gallery/missingno.json";
        if (!entries.containsKey(modelPath)) {
            JsonObject faces = new JsonObject();
            for (String f : new String[]{"north", "south", "east", "west", "up", "down"}) {
                JsonObject face = new JsonObject();
                JsonArray uv = new JsonArray();
                uv.add(0);
                uv.add(0);
                uv.add(16);
                uv.add(16);
                face.add("uv", uv);
                face.addProperty("texture", "#missing");
                faces.add(f, face);
            }
            JsonObject el = new JsonObject();
            JsonArray from = new JsonArray();
            JsonArray to = new JsonArray();
            for (double v : new double[]{3, 3, 3}) {
                from.add(v);
            }
            for (double v : new double[]{13, 13, 13}) {
                to.add(v);
            }
            el.add("from", from);
            el.add("to", to);
            el.add("faces", faces);
            JsonArray elements = new JsonArray();
            elements.add(el);
            JsonObject model = new JsonObject();
            model.addProperty("parent", "minecraft:block/block");
            JsonObject textures = new JsonObject();
            textures.addProperty("missing", "c-imagine:block/missingno");
            model.add("textures", textures);
            model.add("elements", elements);
            entries.put(modelPath, model.toString().getBytes(StandardCharsets.UTF_8));
        }
        return "c-imagine:gallery/missingno";
    }

    /** Minimal RGB PNG encoder (8-bit, no filtering) for synthesized textures. */
    private static byte[] minimalPng(int w, int h, byte[] rgb) {
        try {
            java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(w, h,
                    java.awt.image.BufferedImage.TYPE_INT_RGB);
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int i = (y * w + x) * 3;
                    int r = rgb[i] & 0xFF;
                    int g = rgb[i + 1] & 0xFF;
                    int b = rgb[i + 2] & 0xFF;
                    img.setRGB(x, y, (r << 16) | (g << 8) | b);
                }
            }
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            javax.imageio.ImageIO.write(img, "png", bos);
            return bos.toByteArray();
        } catch (java.io.IOException e) {
            throw new RuntimeException("missingno png encode failed", e);
        }
    }

    /** Shifts every element of a baked array by {@code dy} model units on Y. */
    private static JsonArray shiftElementsY(JsonArray elements, double dy) {
        JsonArray out = new JsonArray();
        for (JsonElement el : elements) {
            JsonObject e = el.getAsJsonObject().deepCopy();
            if (e.has("from") && e.has("to")) {
                JsonArray from = e.getAsJsonArray("from").deepCopy();
                JsonArray to = e.getAsJsonArray("to").deepCopy();
                from.set(1, new com.google.gson.JsonPrimitive(
                        from.get(1).getAsDouble() + dy));
                to.set(1, new com.google.gson.JsonPrimitive(
                        to.get(1).getAsDouble() + dy));
                e.add("from", from);
                e.add("to", to);
            }
            out.add(e);
        }
        return out;
    }

    /**
     * Resolve {@code blockstates/<block>.json} from the jars and match the
     * state against its variants / multipart cases. Returns the render parts
     * in file order (deterministic); empty when nothing matched.
     */
    private static List<Part> resolveStateParts(List<Path> jars, StateRef s,
                                                TreeMap<String, byte[]> entries,
                                                List<String> warnings) throws IOException {
        String bsFile = "assets/" + s.ns() + "/blockstates/" + s.block() + ".json";
        JsonObject bs = readJsonFromJars(jars, bsFile);
        if (bs == null) {
            warnings.add("gallery: blockstate missing in jars: " + bsFile);
            return List.of();
        }
        List<Part> parts = new ArrayList<>();
        if (bs.has("variants")) {
            JsonObject variants = bs.getAsJsonObject("variants");
            String bestKey = null;
            int bestLen = -1;
            for (Map.Entry<String, JsonElement> e : variants.entrySet()) {
                if (!matchesKey(e.getKey(), s.props())) {
                    continue;
                }
                int len = keyLen(e.getKey());
                if (len > bestLen) {
                    bestLen = len;
                    bestKey = e.getKey();
                }
            }
            if (bestKey != null) {
                JsonElement v = variants.get(bestKey);
                // 14-cl: a variant may carry MULTIPLE models (an ARRAY) — the
                // real client renders every entry (BOP null_leaves[""] =
                // null_leaves + null_leaves_alt; taking only get(0) dropped
                // the alt layer and measured ae 313–336K on the p66 crops).
                List<JsonElement> entriesToApply = new ArrayList<>();
                if (v.isJsonArray()) {
                    v.getAsJsonArray().forEach(entriesToApply::add);
                } else {
                    entriesToApply.add(v);
                }
                for (JsonElement ve : entriesToApply) {
                    JsonObject entry = ve.getAsJsonObject();
                    String model = entry.get("model").getAsString();
                    int x = entry.has("x") ? entry.get("x").getAsInt() : 0;
                    int y = entry.has("y") ? entry.get("y").getAsInt() : 0;
                    boolean uvlock = entry.has("uvlock") && entry.get("uvlock").getAsBoolean();
                    String ref = copyModelGraph(jars, s.ns(), model, entries, warnings);
                    if (ref == null) {
                        // 14-cm: the MODEL FILE itself is absent from the jars
                        // (ae2:block/crafting/monitor_formed — an empty/absent
                        // model the real client resolves to the VANILLA MISSING
                        // MODEL, the magenta/black cube). Our old route dropped
                        // the row (empty cell, ae 152–178K on 8 monitor cells);
                        // the pack now emits the same missing-model cube.
                        ref = missingCubeRef(entries);
                        warnings.add("gallery: missing model -> vanilla missingno cube for "
                                + s.ns() + ":" + s.block() + " -> " + model);
                    }
                    parts.add(new Part(ref, normRot(x), normRot(y), uvlock, 0));
                }
            }
            return parts;
        }
        if (bs.has("multipart")) {
            JsonArray mp = bs.getAsJsonArray("multipart");
            // THE WALL POST RULE (measured run 42085254497, p109 c1,r1 —
            // white_sandstone_wall[east=tall, rest=none, up=false]): the
            // real 1.21.1 client renders the CENTER POST for a
            // single-connection wall — the wall renderer derives the post
            // from the CONNECTIVITY (one arm = the post rises), not from
            // the static multipart's up-keyed post case (BOP's post case
            // keys on up=true; the state said up=false; the composite came
            // out arm-only while the truth frame carried the post). After
            // the static evaluation: exactly ONE matched side arm and no
            // matched post → inject the blockstate's own wall_post case.
            boolean matchedPost = false;
            int matchedArms = 0;
            JsonObject postCase = null;
            for (JsonElement pe : mp) {
                JsonObject part = pe.getAsJsonObject();
                boolean matches = !part.has("when")
                        || matchesWhen(part.getAsJsonObject("when"), s.props());
                JsonElement apply = part.has("apply") ? part.get("apply") : null;
                JsonObject entry = apply == null ? null
                        : apply.isJsonArray()
                        ? apply.getAsJsonArray().get(0).getAsJsonObject()
                        : apply.getAsJsonObject();
                String model = entry == null ? null
                        : entry.has("model") ? entry.get("model").getAsString() : null;
                if (matches) {
                    if (model != null && model.contains("wall_post")) {
                        matchedPost = true;
                    } else if (model != null && model.contains("wall_side")) {
                        matchedArms++;
                    }
                } else if (model != null && model.contains("wall_post") && postCase == null) {
                    postCase = part;
                }
            }
            for (JsonElement pe : mp) {
                JsonObject part = pe.getAsJsonObject();
                if (part.has("when") && !matchesWhen(part.getAsJsonObject("when"), s.props())) {
                    continue;
                }
                JsonElement apply = part.get("apply");
                List<JsonElement> applyList = new ArrayList<>();
                if (apply.isJsonArray()) {
                    apply.getAsJsonArray().forEach(applyList::add);
                } else {
                    applyList.add(apply);
                }
                for (JsonElement apEl : applyList) {
                    JsonObject entry = apEl.getAsJsonObject();
                    String model = entry.get("model").getAsString();
                    int x = entry.has("x") ? entry.get("x").getAsInt() : 0;
                    int y = entry.has("y") ? entry.get("y").getAsInt() : 0;
                    boolean uvlock = entry.has("uvlock") && entry.get("uvlock").getAsBoolean();
                    String ref = copyModelGraph(jars, s.ns(), model, entries, warnings);
                    if (ref != null) {
                        parts.add(new Part(ref, normRot(x), normRot(y), uvlock, 0));
                    }
                    // a missing multipart part model: recorded, the composite
                    // synthesizes from what resolved (honest partial render)
                }
            }
            if (!matchedPost && matchedArms == 1 && postCase != null) {
                // inject the blockstate's own post case (its model + its
                // rotation), so the single-connection wall carries the post
                // the real client renders
                JsonElement applyEl = postCase.get("apply");
                JsonObject entry = applyEl.isJsonArray()
                        ? applyEl.getAsJsonArray().get(0).getAsJsonObject()
                        : applyEl.getAsJsonObject();
                String model = entry.get("model").getAsString();
                int x = entry.has("x") ? entry.get("x").getAsInt() : 0;
                int y = entry.has("y") ? entry.get("y").getAsInt() : 0;
                boolean uvlock = entry.has("uvlock") && entry.get("uvlock").getAsBoolean();
                String ref = copyModelGraph(jars, s.ns(), model, entries, warnings);
                if (ref != null) {
                    parts.add(new Part(ref, normRot(x), normRot(y), uvlock, 0));
                    warnings.add("wall-post injected for " + s.ns() + ":"
                            + " one-connection wall (the connectivity rule)");
                }
            }
        }
        return parts;
    }

    /** Normalize a blockstate rotation to the 0/90/180/270 family. */
    private static int normRot(int r) {
        return ((r % 360) + 360) % 360;
    }

    /** Number of property pairs in a variant selector key (specificity). */
    private static int keyLen(String key) {
        if (key.isEmpty()) {
            return 0;
        }
        return key.split(",", -1).length;
    }

    /** Every property in the selector key must equal the state's value.
     *  Value comparison is CASE-INSENSITIVE: EnumProperty values serialize
     *  lowercase into blockstate json keys (part=end) while the server-side
     *  state string carries the enum name (part=END) — same property value.
     */
    private static boolean matchesKey(String key, Map<String, String> props) {
        if (key.isEmpty()) {
            return true;
        }
        for (String pair : key.split(",", -1)) {
            int eq = pair.indexOf('=');
            if (eq <= 0) {
                return false;
            }
            String k = pair.substring(0, eq).trim();
            String v = pair.substring(eq + 1).trim();
            String actual = props.get(k);
            if (actual == null || !actual.equalsIgnoreCase(v)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Multipart {@code when} match: an object of property = value|list, or
     * nested {@code OR}/{@code AND} lists of such objects (recursive).
     */
    private static boolean matchesWhen(JsonObject when, Map<String, String> props) {
        for (Map.Entry<String, JsonElement> e : when.entrySet()) {
            String k = e.getKey();
            JsonElement v = e.getValue();
            if (k.equals("OR")) {
                boolean any = false;
                for (JsonElement alt : v.getAsJsonArray()) {
                    if (matchesWhen(alt.getAsJsonObject(), props)) {
                        any = true;
                        break;
                    }
                }
                if (!any) {
                    return false;
                }
            } else if (k.equals("AND")) {
                for (JsonElement all : v.getAsJsonArray()) {
                    if (!matchesWhen(all.getAsJsonObject(), props)) {
                        return false;
                    }
                }
            } else {
                String actual = props.get(k);
                if (actual == null) {
                    return false;
                }
                if (v.isJsonArray()) {
                    boolean any = false;
                    for (JsonElement alt : v.getAsJsonArray()) {
                        if (alt.getAsString().equalsIgnoreCase(actual)) {
                            any = true;
                            break;
                        }
                    }
                    if (!any) {
                        return false;
                    }
                } else if (!v.getAsString().equalsIgnoreCase(actual)) {
                    return false;
                }
            }
        }
        return true;
    }

    // ---- model graph copying (single-part rows) --------------------------------

    /**
     * Copy one model (by its blockstate-ref form, {@code ns:path} or bare
     * {@code path} — namespace defaults to the BLOCKSTATE's namespace) plus
     * its parent graph and textures into the pack at original paths. Returns
     * the fully-qualified model ref, or null when missing.
     *
     * <p>14-ay MINECRAFT FALLBACK: a bare ref resolves under the state's
     * namespace FIRST (the measured create chain rule) and under
     * {@code minecraft:} SECOND (the vanilla resource-location rule). The
     * single-namespace lookups split the ladder: create's bare parents
     * (create-side jsons) resolved, but BOP's bare parents point at VANILLA
     * templates ({@code block/cube_all}, {@code block/template_fence_gate},
     * {@code block/cross}...) — under {@code assets/biomesoplenty/models/}
     * they miss and 5609 of 7174 BOP states dropped out of the pack (the
     * #114 fence/fence-gate/stairs/trapdoor/door/leaves/plant walls rendered
     * EMPTY; the same census the 14-ax worklog parked: "no pack CMD for 103
     * BOP stairs, 55 branches, 51 fences, 47 leaves").
     */
    static String copyModelGraph(List<Path> jars, String stateNs, String modelRef,
                                 TreeMap<String, byte[]> entries,
                                 List<String> warnings) throws IOException {
        String ref = modelRef.contains(":") ? modelRef : stateNs + ":" + modelRef;
        int colon = ref.indexOf(':');
        String ns = ref.substring(0, colon);
        String path = ref.substring(colon + 1);
        // candidates in priority order: the ref's own namespace, then the
        // minecraft fallback for a bare ref (vanilla semantics own it)
        List<String> cands = new ArrayList<>(List.of("assets/" + ns + "/models/" + path + ".json"));
        if (!ns.equals("minecraft") && !modelRef.contains(":")) {
            cands.add("assets/minecraft/models/" + path + ".json");
        }
        String[] candidates = cands.toArray(String[]::new);
        for (Path jar : jars) {
            ZipFile zf = jarCache(jars).zip(jar);
            for (String cand : candidates) {
                ZipEntry e = zf.getEntry(cand);
                if (e == null) {
                    continue;
                }
                byte[] modelBytes = zf.getInputStream(e).readAllBytes();
                // the ENTRY MODEL itself rides at its original path
                // (copyParentGraph only walks parents + textures — the
                // F2vPack item path does the same putIfAbsent dance)
                entries.putIfAbsent(cand, modelBytes);
                F2vPack.copyParentGraph(zf, jars, cand, modelBytes, entries, warnings, 0);
                // report the namespace the model was actually FOUND under
                // (a minecraft fallback hit re-anchors the returned ref so
                // the composite walk starts at the right chain)
                String foundNs = cand.startsWith("assets/minecraft/")
                        ? "minecraft" : ns;
                return foundNs + ":" + path;
            }
        }
        return null;
    }

    // ---- composite synthesis (multipart rows) -----------------------------------

    /**
     * TRUE when the model's parent chain carries explicit {@code elements}
     * (block-shaped geometry). The 26.3 item channel routes those models
     * through {@link #synthesizeItemComposite} — see the F2vPack call site
     * for the measured atlas failure this avoids.
     */
    static boolean chainHasElements(List<Path> jars, String modelRef,
                                    List<String> warnings) throws IOException {
        // namespace inheritance mirrors resolveModelGraph: a BARE parent
        // ("block/lever_x") rides the namespace of the model that references
        // it — defaulting it to minecraft: (the naive walk) loses create:
        // chains mid-way and leaves raw cuboid models in the item def
        String cur = modelRef;
        String ns = null;
        int depth = 0;
        while (cur != null && depth++ <= 16) {
            int hc = cur.indexOf(':');
            String hopNs;
            String hopPath;
            if (hc > 0) {
                hopNs = cur.substring(0, hc);
                hopPath = cur.substring(hc + 1);
            } else {
                hopNs = ns != null ? ns : "minecraft";
                hopPath = cur;
            }
            ns = hopNs;
            String file = "assets/" + ns + "/models/" + hopPath + ".json";
            JsonObject json = readJsonFromJars(jars, file);
            if (json == null && !ns.equals("minecraft")) {
                // 14-ay MINECRAFT FALLBACK (see copyModelGraph)
                json = readJsonFromJars(jars, "assets/minecraft/models/" + hopPath + ".json");
                if (json != null) {
                    ns = "minecraft";
                }
            }
            if (json == null) {
                return false;
            }
            // NEOFORGE:COMPOSITE (14-o): the loader shape carries the geometry
            // in "children" sub-models, not in a top-level "elements" array —
            // create 6.0 ships nixie_tube / display_link / stock_link this
            // way, and the naive elements-only predicate resolved those chains
            // as element-less (37 nixie gallery states never placed). A
            // children level counts as geometry; resolveModelGraph flattens it.
            if (json.has("elements") || json.has("children") || isObjModel(json)) {
                return true;
            }
            cur = json.has("parent") ? json.get("parent").getAsString() : null;
        }
        return false;
    }

    /**
     * The composite's sprite pass (shared with the S2 display bake): every texture of the
     * graph that is a vanilla or item-path sprite is re-hosted under the blocks atlas as
     * {@code c-imagine:block/<keyPrefix><n>}; pack block-path sprites keep their ref.
     */
    private static Map<String, String> hostCompositeTextures(List<Path> jars, ModelGraph mg, String keyPrefix,
                                                             String modelRef, TreeMap<String, byte[]> entries,
                                                             List<String> warnings) throws IOException {
        return hostCompositeTextures(jars, mg, keyPrefix, false, modelRef, entries, warnings);
    }

    /**
     * {@code bySprite} keys each re-hosted sprite by its own name ({@code uv/<ns>/<path>}), so every
     * baked model that uses the sprite shares one PNG; otherwise the key is {@code keyPrefix + n}.
     */
    private static Map<String, String> hostCompositeTextures(List<Path> jars, ModelGraph mg, String keyPrefix,
                                                             boolean bySprite, String modelRef,
                                                             TreeMap<String, byte[]> entries,
                                                             List<String> warnings) throws IOException {
        Map<String, String> textures = new TreeMap<>();
        int texNo = 0;
        for (Map.Entry<String, String> t : mg.textures.entrySet()) {
            String sprite = t.getValue();
            if (sprite.startsWith("#") || sprite.isEmpty()) {
                continue;
            }
            // THE ATLAS OWNERSHIP RULE (measured #50, then decompiled —
            // CuboidItemModelWrapper.validateAtlasUsage): every quad of ONE
            // model must come from ONE atlas. The composite's quads bake
            // against the BLOCKS atlas (its sprites live under textures/
            // block/ of the pack stack) — so EVERY sprite must be a
            // blocks-atlas sprite: vanilla (namespaced OR BARE) sprites AND
            // item/-path sprites (create block models reference item-path
            // textures too — measured: those landed in items.png and the
            // mixed quad set aborted the whole host def bake) are re-hosted
            // under c-imagine:block/items/ from the jars (the client jar
            // carries the vanilla PNGs).
            boolean vanillaSprite = sprite.startsWith("minecraft:") || !sprite.contains(":");
            String spritePath = spritePathOf(sprite);
            boolean itemPathSprite = !vanillaSprite && spritePath.startsWith("item/");
            if (vanillaSprite || itemPathSprite) {
                String key = bySprite ? spriteShareKey(sprite) : keyPrefix + texNo;
                String newSprite = WRAPPER_NS + ":block/" + key;
                String png = vanillaSprite
                        ? "assets/minecraft/textures/" + spritePath + ".png"
                        : spritePathPng(sprite);
                byte[] bytes = readPngFromJars(jars, png);
                if (bytes == null) {
                    // 14-e256 THE UNBOUND-KEY LAW: dropping the key leaves the
                    // model's elements referencing an UNBOUND #key — the items
                    // bake resolves it to the missing sprite stamped with the
                    // OTHER atlas and validateAtlasUsage aborts the whole host
                    // def (the measured chain class: 26.3 renamed
                    // block/chain.png, 273 candle-holder composites aborted
                    // per shard). Bind the key at the bit-exact missing sprite
                    // instead — the same art the truth leg renders for a
                    // texture it cannot resolve — and the ledger names it.
                    warnings.add("item composite: texture missing: " + sprite
                            + " (" + modelRef + ") — placeholder");
                    recordPlaceholderUse(sprite);
                    textures.put(t.getKey(), placeholderSprite(entries));
                    continue;
                }
                putHosted(jars, key, png, bytes, entries, warnings);
                textures.put(t.getKey(), newSprite);
                texNo++;
            } else {
                // pack block-path sprite: copyModelGraph copies its PNG —
                // VERIFY instead of trusting (14-e256, the measured mekanism
                // factory class: the flat child walk missed parent-only stubs
                // and the composite kept sprites the pack never carried, the
                // items bake aborted on the mixed atlases). Copy from the jars
                // when the PNG did not land; fall to the bit-exact missing
                // sprite when NO jar carries it (the cross-mod class:
                // buzzier_bees candle textures with the dep mod outside the
                // ladder — the truth leg renders the missing sprite there too,
                // so the placeholder is the parity shape, and the ledger
                // names every row).
                String pngPath = spritePathPng(sprite);
                if (!entries.containsKey(pngPath)) {
                    byte[] bytes = readPngFromJars(jars, pngPath);
                    if (bytes == null) {
                        warnings.add("item composite: sprite uncarrivable: " + sprite
                                + " (" + modelRef + ") — placeholder");
                        recordPlaceholderUse(sprite);
                        textures.put(t.getKey(), placeholderSprite(entries));
                        continue;
                    }
                    byte[] meta = readPngFromJars(jars, pngPath + ".mcmeta");
                    writeTexture(entries, pngPath, sprite, bytes, meta, warnings);
                }
                textures.put(t.getKey(), sprite);
            }
        }
        return textures;
    }

    /**
     * The 26.3 ITEM-CHANNEL shape (measured #49/#50): an item model whose
     * chain carries block geometry bakes sprites from the BLOCKS atlas while
     * the items/*.json wrapper expects the ITEMS atlas — a mixed or
     * vanilla-sprite set aborts the ENTIRE host def bake ("Multiple atlases
     * used in model, expected items.png, but also got blocks.png"). The
     * PROVEN shape (the #49 wall composites rendered textured end to end) is
     * a standalone composite: inline elements + the model's own textures,
     * every sprite PACK-SIDE (vanilla sprites are re-hosted under
     * c-imagine:block/items/ from the client jar). Sprite-driven item models
     * (item/generated chains) stay vanilla-shaped — items-atlas only.
     *
     * @param itemNo deterministic emit index (the file name + sprite keys)
     * @return the composite model ref, or null when the chain has no elements
     */
    static String synthesizeItemComposite(List<Path> jars, String modelRef, int itemNo,
                                          TreeMap<String, byte[]> entries,
                                          List<String> warnings) throws IOException {
        return synthesizeItemComposite(jars, modelRef, itemNo, entries, warnings,
                Map.of(), null, null);
    }

    /** The world-lit variant (docs/bugs.md #5): the DISPLAY-family composites ride NO
     *  {@code light_emission} floor — the client multiplies them by the display entity's
     *  Brightness override (the plugin's live world light, the LiveLight sample), so night
     *  darkens an outdoor block and a torch lights it exactly like a real block. The GUI/inv
     *  lanes keep the identity (the floor, lit=false): the captured-colors law rides there. */
    static String synthesizeItemComposite(List<Path> jars, String modelRef, int itemNo,
                                          TreeMap<String, byte[]> entries,
                                          List<String> warnings, boolean worldLit) throws IOException {
        return synthesizeItemComposite(jars, modelRef, itemNo, entries, warnings,
                Map.of(), null, null, worldLit);
    }

    /** The item channel's one-multiply rule (14-e307): the per-texture row
     *  wins over the per-item row — one multiply per pixel, never two. The
     *  lookup = the raw source sprite ref first, then the item id (exact,
     *  then the canonical spelling — the same rule applyEmissive carries;
     *  an item id has no properties, the canonical form is its own). */
    static double[] itemTintFor(String sourceSprite, String itemId,
                                Map<String, double[]> tintTable) {
        if (tintTable == null || tintTable.isEmpty()) {
            return null;
        }
        double[] t = tintTable.get(sourceSprite);
        if (t != null) {
            return t;
        }
        if (itemId == null) {
            return null;
        }
        t = tintTable.get(itemId);
        if (t != null) {
            return t;
        }
        return stateTintFor(itemId, tintTable);
    }

    /** 14-e307 THE ITEM TINT-BAKE channel, the composite route: multiply
     *  every tabled hosted PRIVATE copy ({@code items/t<no>_*} — re-hosted
     *  per composite, zero shared consumers) in place. The per-texture row
     *  wins over the per-item row (the one-multiply rule, {@link
     *  #itemTintFor}). The QUADS route never tints — the captured vertex
     *  colors ARE the truth's final colors (the identity law); the
     *  composite route resolves RAW jar textures, the honest lever. No row
     *  for the sprite or the item = no-op (byte-identical). The multiply =
     *  {@link #multiplyPng}'s documented integer math (half-up rounding,
     *  255 clamp, alpha preserved) — the same contract the calibrator's
     *  evidence assumes. */
    static void applyItemTint(List<Path> jars, ModelGraph mg, Map<String, String> textures, String itemId,
                              Map<String, double[]> tintTable, TreeMap<String, byte[]> entries,
                              List<String> bakeLog, List<String> warnings) throws IOException {
        if (tintTable == null || tintTable.isEmpty() || textures.isEmpty()) {
            return;
        }
        for (Map.Entry<String, String> t : textures.entrySet()) {
            String src = mg.textures.get(t.getKey());
            if (src == null) {
                continue;   // an unbound-ref placeholder has no source sprite
            }
            if (PLACEHOLDER_SPRITE.equals(t.getValue())) {
                continue;   // the SHARED missing-sprite PNG — an in-place
                // multiply would corrupt every other consumer of it
            }
            double[] tint = itemTintFor(src, itemId, tintTable);
            if (tint == null) {
                continue;
            }
            String hostedRef = t.getValue();
            try {
                if (hostedRef.startsWith(WRAPPER_NS + ":block/items/")) {
                    // the PRIVATE hosted copy (items/t<no>_*) — the multiply
                    // lands in place, zero shared consumers
                    String png = spritePathPng(hostedRef);
                    byte[] bytes = entries.get(png);
                    if (bytes == null) {
                        continue;
                    }
                    entries.put(png, multiplyPng(bytes, tint));
                    if (bakeLog != null) {
                        bakeLog.add(itemId + " " + hostedRef + " <- (" + tint[0] + ", "
                                + tint[1] + ", " + tint[2] + ") (" + src + ")");
                    }
                } else {
                    // the SHARED pack-path sprite (copyModelGraph carried its
                    // PNG at the sprite's own path) — the sibling dance, the
                    // state-keyed route's own machinery: the raw path keeps
                    // serving every other consumer, this composite re-hosts
                    // the per-item sibling (_cimtint_s<hash of the item id>)
                    String baked = bakeTintedSprite(jars, src, tint,
                            TINT_SUFFIX + "_s" + stateHash(itemId), entries, bakeLog);
                    if (baked != null) {
                        t.setValue(baked);
                    }
                }
            } catch (Exception bad) {
                warnings.add("item tint-bake skipped: " + hostedRef
                        + " (" + bad.getMessage() + ")");
            }
        }
    }

    static String synthesizeItemComposite(List<Path> jars, String modelRef, int itemNo,
                                          TreeMap<String, byte[]> entries,
                                          List<String> warnings, Map<String, double[]> itemTintTable,
                                          String itemId, List<String> tintBakeLog) throws IOException {
        return synthesizeItemComposite(jars, modelRef, itemNo, entries, warnings,
                itemTintTable, itemId, tintBakeLog, false);
    }

    /** The full shape with the world-lit flag (docs/bugs.md #5, see the 6-arg overload). */
    static String synthesizeItemComposite(List<Path> jars, String modelRef, int itemNo,
                                          TreeMap<String, byte[]> entries,
                                          List<String> warnings, Map<String, double[]> itemTintTable,
                                          String itemId, List<String> tintBakeLog,
                                          boolean worldLit) throws IOException {
        ModelGraph mg = resolveModelGraph(jars, modelRef, warnings);
        if (mg == null || mg.elements == null || mg.elements.size() == 0) {
            return null;
        }
        materializeCutouts(jars, mg, entries, warnings);
        Map<String, String> textures = hostCompositeTextures(jars, mg, "items/t" + itemNo + "_", modelRef,
                entries, warnings);
        if (textures.isEmpty()) {
            warnings.add("item composite without textures: " + modelRef);
            return null;
        }
        // 14-e307 THE ITEM TINT-BAKE channel: the raw-texture composite
        // multiplies its hosted PRIVATE copies by the tabled tint BEFORE the
        // wrapper emission — the per-texture row wins over the per-item row
        // (one multiply per pixel, never two), the unbound-ref placeholders
        // have no source sprite and never tint (the missing look stays the
        // bit-exact missing sprite).
        applyItemTint(jars, mg, textures, itemId, itemTintTable, entries, tintBakeLog, warnings);
        // 14-e257 THE UNBOUND-ELEMENT LAW: an element face referencing a key
        // the merged chain never binds resolves at bake to the missing sprite
        // stamped with the OTHER atlas — validateAtlasUsage aborts the whole
        // host def (the measured fifteenth flight: ae2's quartz_fixture
        // bakes a DELIBERATE unbound #missing, the smart_cable's #base rides
        // a runtime-only binding, and the abort cascaded into the
        // minecraft:paper host def's 21,939 entries). Bind every unbound
        // face ref at the bit-exact missing sprite — for the deliberate
        // unbound refs the truth leg renders the missing sprite too (exact
        // parity); for the runtime-bound ones (ae2 part bases) the cell
        // stays a named parity gap in the ledger, never a silent abort.
        java.util.Set<String> refs = elementFaceRefs(mg.elements());
        for (String r : refs) {
            if (!textures.containsKey(r)) {
                warnings.add("item composite: unbound element ref #" + r
                        + " (" + modelRef + ") — placeholder");
                recordPlaceholderUse("#" + r + " @ " + modelRef);
                textures.put(r, placeholderSprite(entries));
            }
        }
        JsonObject wrapper = new JsonObject();
        wrapper.addProperty("parent", "minecraft:block/block");
        // THE GUI LIGHT PARITY: the block/block parent inherits
        // "gui_light": "side", but the TRUTH chain resolves its own value
        // (item/generated = "front" — flat) and the captured mesh would be
        // re-shaded by OUR side lighting — the heterogeneous per-item
        // same-sprite color-off class (the inv lane renders these wrappers
        // in GUI; display-entity lanes are unaffected by gui_light). The
        // wrapper carries the chain-resolved value explicitly; the identity
        // gui display above stays untouched (the #302 size/rotation fix).
        wrapper.addProperty("gui_light", mg.guiLight());
        // THE GUI IDENTITY, now CONDITIONAL (the 14-e299 receipt's fix): the
        // #302 identity display served the chains WITHOUT their own gui
        // display (the flat sprite items — measured matching: bop blood
        // ae=0, the ae2 paint balls ratio ~1). The block-model items carry
        // their OWN gui display through the chain (block/block.json's
        // [30,225,0] x 0.625 iso — the classic block-in-inventory pose the
        // truth client renders); the identity discarded it and the inv lane
        // measured the flat-vs-iso disease (the bop black_sandstone slot:
        // ae 221242, edge energy 8617 vs the truth's 68987, while the same
        // item's WALL cell matched at 2887). The wrapper now emits the
        // chain-resolved gui display; the identity stays the fallback for
        // the display-less chains (the dump-framed and flat classes).
        JsonObject gui;
        if (mg.guiDisplay() != null) {
            gui = mg.guiDisplay().deepCopy();
        } else {
            gui = new JsonObject();
            JsonArray rot = new JsonArray();
            rot.add(0); rot.add(0); rot.add(0);
            gui.add("rotation", rot);
            JsonArray tr = new JsonArray();
            tr.add(0.0); tr.add(0.0); tr.add(0.0);
            gui.add("translation", tr);
            JsonArray sc = new JsonArray();
            sc.add(1.0); sc.add(1.0); sc.add(1.0);
            gui.add("scale", sc);
        }
        JsonObject display = new JsonObject();
        display.add("gui", gui);
        wrapper.add("display", display);
        JsonObject texObj = new JsonObject();
        for (Map.Entry<String, String> t : textures.entrySet()) {
            texObj.addProperty(t.getKey(), t.getValue());
        }
        wrapper.add("textures", texObj);
        // THE CAPTURED-COLORS IDENTITY LAW (the #649 calibrated slots' named
        // second mechanism): the captured vertex colors ARE the truth leg's
        // FINAL colors (the quad dump = the truth ItemRenderer's output
        // vertices) — ANY client-side light multiplication on top of them is
        // the error. The measured per-slot deltas (the e291 forensics:
        // channel-UNIFORM per-item scalars, -11..-98 dark, +55 bright — a
        // light scalar per item, not a hue drift) name the multiplier: the
        // wrapper's elements ride the block-model light pipeline and the
        // client re-multiplies its own light sample. light_emission=15 (the
        // 1.21.2+ element property, the emissive table's own lever) makes
        // the element fullbright — the captured colors show as-is, the
        // identity. The emissive table's per-item levels ride unaffected
        // (their write happens on the same element objects below).
        // docs/bugs.md #5 THE WORLD-LIT DISPLAY ROUTE: the DISPLAY family
        // rode this fullbright floor too — the gameplay custom blocks glowed
        // ("neoned") in the dark, the client's lightmap never reached them.
        // The worldLit route skips the floor: the display entity's Brightness
        // override carries the LIVE world light (the plugin's LiveLight
        // sample), the client multiplies the captured colors by it, and the
        // block darkens and lights exactly like a real one.
        JsonArray litElements = mg.elements.deepCopy();
        if (!worldLit) {
            for (JsonElement el : litElements) {
                el.getAsJsonObject().addProperty("light_emission", 15);
            }
        }
        wrapper.add("elements", litElements);
        recordScale(WRAPPER_NS + ":items/i" + itemNo, mg.displayScale());
        String file = "assets/" + WRAPPER_NS + "/models/items/i" + itemNo + ".json";
        entries.put(file, wrapper.toString().getBytes(StandardCharsets.UTF_8));
        return WRAPPER_NS + ":items/i" + itemNo;
    }

    /** 14-e257: every element face texture key an elements array references
     *  ("#name" refs, the leading '#') — the keys the composite's texture
     *  map must bind before the def bakes. */
    private static java.util.Set<String> elementFaceRefs(JsonArray elements) {
        java.util.Set<String> out = new java.util.LinkedHashSet<>();
        if (elements == null) {
            return out;
        }
        java.util.Deque<JsonElement> stack = new java.util.ArrayDeque<>();
        for (JsonElement e : elements) {
            stack.push(e);
        }
        while (!stack.isEmpty()) {
            JsonElement e = stack.pop();
            if (e.isJsonObject()) {
                JsonObject o = e.getAsJsonObject();
                if (o.has("faces") && o.getAsJsonObject("faces").isJsonObject()) {
                    for (Map.Entry<String, JsonElement> f : o.getAsJsonObject("faces")
                            .entrySet()) {
                        if (f.getValue().isJsonObject()
                                && f.getValue().getAsJsonObject().has("texture")
                                && f.getValue().getAsJsonObject().get("texture")
                                        .isJsonPrimitive()) {
                            String ref = f.getValue().getAsJsonObject()
                                    .get("texture").getAsString();
                            if (ref.startsWith("#")) {
                                out.add(ref.substring(1));
                            }
                        }
                    }
                }
                if (o.has("elements") && o.get("elements").isJsonArray()) {
                    stack.push(o.getAsJsonArray("elements"));
                }
            } else if (e.isJsonArray()) {
                for (JsonElement c : e.getAsJsonArray()) {
                    stack.push(c);
                }
            }
        }
        return out;
    }

    /**
     * 14-e263 THE RAW-ROUTE BIND: a raw model copy that rides an item def
     * (the composite builder refused, or a sprite-driven chain) may carry
     * element faces referencing keys its whole parent chain never binds —
     * the ae2 part-base class (#base, runtime-bound), the dynamictrees
     * branch class (#bark / #rings), the create robit class (#robit). The
     * bake resolves an unbound key to the missing sprite stamped with the
     * OTHER atlas and validateAtlasUsage aborts the WHOLE host def (the
     * measured twentieth flight: minecraft:paper's range_dispatch died on
     * one raw child, 21,939 entries with it). Bind every unbound ref at the
     * bit-exact missing sprite — the truth leg renders the runtime-bound
     * art there, so the affected cells stay a NAMED parity gap in the
     * ledger, never a silent whole-def abort. The chain's merged texture
     * map decides what "unbound" means (the pack's own copies, child over
     * parent) — no false positives on models whose parents bind the key.
     *
     * @return the number of keys bound
     */
    static int bindUnboundElementRefs(String modelRef, List<Path> jars,
                                      TreeMap<String, byte[]> entries, List<String> warnings)
            throws IOException {
        String ns = "minecraft";
        String path = modelRef;
        int c = modelRef.indexOf(':');
        if (c > 0) {
            ns = modelRef.substring(0, c);
            path = modelRef.substring(c + 1);
        }
        String file = null;
        for (String cand : new String[]{"assets/" + ns + "/models/" + path + ".json",
                "assets/" + ns + "/models/item/" + path + ".json"}) {
            if (entries.containsKey(cand)) {
                file = cand;
                break;
            }
        }
        if (file == null) {
            return 0;
        }
        JsonObject model;
        try {
            model = JsonParser.parseString(new String(entries.get(file), StandardCharsets.UTF_8))
                    .getAsJsonObject();
        } catch (RuntimeException bad) {
            return 0;
        }
        if (!model.has("elements") || !model.get("elements").isJsonArray()) {
            return 0;
        }
        java.util.Set<String> refs = elementFaceRefs(model.getAsJsonArray("elements"));
        if (refs.isEmpty()) {
            return 0;
        }
        // the chain's merged texture map, read from the PACK's own copies
        // (child over parent — the same merge the client runs)
        Map<String, String> merged = new java.util.LinkedHashMap<>();
        String cur = model.has("parent") && model.get("parent").isJsonPrimitive()
                ? model.get("parent").getAsString() : null;
        java.util.List<JsonObject> chain = new ArrayList<>();
        chain.add(model);
        int depth = 0;
        while (cur != null && depth++ < 16) {
            if (cur.startsWith("#") || cur.startsWith("minecraft:")) {
                break;
            }
            String pns = cur.contains(":") ? cur.substring(0, cur.indexOf(':')) : ns;
            String ppath = cur.contains(":") ? cur.substring(cur.indexOf(':') + 1) : cur;
            String pfile = "assets/" + pns + "/models/" + ppath + ".json";
            if (!entries.containsKey(pfile)) {
                break;
            }
            try {
                JsonObject pj = JsonParser.parseString(new String(entries.get(pfile), StandardCharsets.UTF_8))
                        .getAsJsonObject();
                chain.add(pj);
                cur = pj.has("parent") && pj.get("parent").isJsonPrimitive()
                        ? pj.get("parent").getAsString() : null;
            } catch (RuntimeException bad) {
                break;
            }
        }
        // child over parent: the chain is parent-first, later levels override
        for (JsonObject level : chain) {
            if (level.has("textures") && level.getAsJsonObject("textures").isJsonObject()) {
                for (Map.Entry<String, JsonElement> t : level.getAsJsonObject("textures")
                        .entrySet()) {
                    merged.put(t.getKey(), t.getValue().isJsonPrimitive()
                            ? t.getValue().getAsString() : "");
                }
            }
        }
        int bound = 0;
        for (String r : refs) {
            if (merged.containsKey(r)) {
                continue;
            }
            textures:
            {
                if (model.has("textures") && model.getAsJsonObject("textures").isJsonObject()) {
                    model.getAsJsonObject("textures").addProperty(r, placeholderSprite(entries));
                    bound++;
                    warnings.add("raw model bind: unbound element ref #" + r + " (" + file + ") — placeholder");
                    recordPlaceholderUse("#" + r + " @ " + file);
                    break textures;
                }
                JsonObject texs = new JsonObject();
                texs.addProperty(r, placeholderSprite(entries));
                model.add("textures", texs);
                bound++;
                warnings.add("raw model bind: unbound element ref #" + r + " (" + file + ") — placeholder");
                recordPlaceholderUse("#" + r + " @ " + file);
            }
        }
        if (bound > 0) {
            entries.put(file, model.toString().getBytes(StandardCharsets.UTF_8));
        }
        return bound;
    }

    /** 14-e264: the concrete layer0 sprite of a model chain (the flat-quad
     *  composite route's input), or null when the chain has none. */
    static String firstConcreteSprite(List<Path> jars, String modelRef, List<String> warnings)
            throws IOException {
        ModelGraph mg = resolveModelGraph(jars, modelRef, warnings);
        if (mg == null || mg.textures == null) {
            return null;
        }
        String sprite = mg.textures.get("layer0");
        if (sprite == null || sprite.isEmpty() || sprite.startsWith("#")) {
            return null;
        }
        return sprite;
    }

    static String blockAlphaRenderType(List<Path> jars, String ref, List<String> warnings,
                                       Map<String, String> alphaBySprite) throws IOException {
        ModelGraph graph = resolveModelGraph(jars, ref, warnings);
        if (graph == null || graph.elements == null) {
            return "solid";
        }
        String result = "solid";
        for (var texture : graph.textures.entrySet()) {
            String sprite = texture.getValue();
            if (texture.getKey().equals("particle") || sprite.isEmpty() || sprite.startsWith("#")) {
                continue;
            }
            String type = alphaBySprite.get(sprite);
            if (type == null) {
                byte[] png = readPngFromJars(jars, spritePathPng(sprite));
                type = alphaRenderType(png);
                alphaBySprite.put(sprite, type);
            }
            if (type.equals("translucent")) {
                return type;
            }
            if (type.equals("cutout")) {
                result = type;
            }
        }
        return result;
    }

    private static String alphaRenderType(byte[] png) throws IOException {
        if (png == null) {
            return "solid";
        }
        var image = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(png));
        if (image == null || !image.getColorModel().hasAlpha()) {
            return "solid";
        }
        boolean cutout = false;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                int alpha = image.getRGB(x, y) >>> 24;
                if (alpha > 0 && alpha < 255) {
                    return "translucent";
                }
                cutout |= alpha == 0;
            }
        }
        return cutout ? "cutout" : "solid";
    }

    static void setCompositeRenderType(TreeMap<String, byte[]> entries, String model, String type) {
        String path = "assets/" + model.replace(":", "/models/") + ".json";
        JsonObject json = JsonParser.parseString(new String(entries.get(path), StandardCharsets.UTF_8))
                .getAsJsonObject();
        json.addProperty("render_type", "minecraft:" + type);
        entries.put(path, json.toString().getBytes(StandardCharsets.UTF_8));
    }

    /** {@code ns:block/foo} -> {@code block/foo} (the textures/ sub path). */
    private static String spritePathOf(String sprite) {
        int c = sprite.indexOf(':');
        return c > 0 ? sprite.substring(c + 1) : sprite;
    }

    /** {@code ns:path} -> {@code assets/ns/textures/path.png}. */
    static String spritePathPng(String sprite) {
        // Captured direct bindings can live anywhere in assets/, e.g.
        // Mekanism's render/jetpack.png. @ distinguishes exact resources
        // from atlas sprite IDs, which omit textures/ and .png.
        if (sprite.startsWith("@")) {
            return "assets/" + sprite.substring(1).replace(':', '/');
        }
        int c = sprite.indexOf(':');
        String ns = c > 0 ? sprite.substring(0, c) : "minecraft";
        String path = c > 0 ? sprite.substring(c + 1) : sprite;
        return "assets/" + ns + "/textures/" + path + ".png";
    }

    /** Read one PNG from the jars (the client jar carries vanilla textures). */
    private static byte[] readPngFromJars(List<Path> jars, String file) throws IOException {
        return jarCache(jars).read(file);
    }

    private static JarCache jars;
    private static List<Path> jarsKey;

    /** Open-once reads: every lookup reopening 9 jars was most of the pack build (see JarCache). */
    private static synchronized JarCache jarCache(List<Path> paths) {
        if (!paths.equals(jarsKey)) {
            resetJarCache();
            jars = new JarCache(paths);
            jarsKey = List.copyOf(paths);
        }
        return jars;
    }

    /** Fresh reads for a new build; a selftest fixture may rewrite a jar at the same path. */
    static synchronized void resetJarCache() {
        if (jars != null) {
            jars.close();
        }
        jars = null;
        jarsKey = null;
    }

    /**
     * Merge the matching parts into ONE composite model file:
     * elements concatenated (part rotations baked, texture keys namespaced
     * per part), concrete texture map merged, parent minecraft:block/block
     * restores the standard display-context transforms. Returns the model
     * ref, or null when no part contributed elements.
     */
    private static String synthesizeComposite(List<Path> jars, String state, List<Part> parts,
                                              int idx, TreeMap<String, byte[]> entries,
                                              List<String> warnings, String ctCtx,
                                              Map<String, double[]> tintTable,
                                              List<String> bakeLog,
                                              Map<String, Integer> emissiveTable,
                                              List<String> emissiveLog,
                                              String tintSuffixExtra) throws IOException {
        JsonArray mergedElements = new JsonArray();
        Map<String, String> textures = new TreeMap<>();
        double displayScale = 1;
        int partNo = 0;
        for (Part p : parts) {
            ModelGraph mg = resolveModelGraph(jars, p.modelRef(), warnings);
            if (mg == null || mg.elements == null || mg.elements.size() == 0) {
                warnings.add("gallery: composite part without elements: "
                        + p.modelRef() + " (" + state + ")");
                partNo++;
                continue;
            }
            materializeCutouts(jars, mg, entries, warnings);
            displayScale = Math.max(displayScale, mg.displayScale());
            String prefix = "p" + partNo + "_";
            for (Map.Entry<String, String> t : mg.textures.entrySet()) {
                textures.put(prefix + t.getKey(), t.getValue());
            }
            JsonArray baked = bakeRotation(mg.elements, p.xRot(), p.yRot(), p.uvlock());
            if (p.yOff() != 0.0) {
                baked = shiftElementsY(baked, p.yOff() * 16.0);
            }
            for (JsonElement el : baked) {
                mergedElements.add(renameTextureRefs(
                        inflateDegenerate(el.getAsJsonObject()), prefix, mg.textures().keySet()));
            }
            partNo++;
        }
        if (mergedElements.size() == 0) {
            return null;
        }
        // 14-e339 THE VANILLA-SPRITE HOST LAW (the e336 chain-slot class): the
        // part merge copies the raw texture values — the mod models' VANILLA
        // references ("block/chain" — the cage's chain bars, the candle) ride
        // through unhosted and the ITEM-atlas carrier route carries no vanilla
        // block sprites: 816 cage/candle_holder wrappers stamped the missing
        // checkerboard (52 verdict rows, 4.89M ae). Every vanilla/bare-named
        // value hosts under the wrapper namespace here, before the tint and
        // the emission passes rebind the refs.
        for (Map.Entry<String, String> t : new ArrayList<>(textures.entrySet())) {
            String v = t.getValue();
            if (v != null && !v.startsWith("#")
                    && (v.startsWith("minecraft:block/") || (!v.contains(":") && v.startsWith("block/")))) {
                textures.put(t.getKey(), hostVanillaSprite(jars, v, entries, warnings));
            }
        }
        int[] ctIndices = ctCtx == null ? null : parseCtCtx(ctCtx);
        if (ctIndices != null) {
            applyCtRemap(jars, mergedElements, textures, ctIndices, entries, warnings,
                    state);
        }
        // TINT-BAKE (scripts/f2v/tint-calibrate.py): rewrite calibrated
        // sprites to baked siblings BEFORE the wrapper is emitted. The
        // elements reference texture KEYS (#p0_cross...), so only this map's
        // VALUES change — the raw texture at its original path keeps serving
        // every untinted consumer.
        bakeCompositeTextures(jars, textures, tintTable, entries, bakeLog);
        // STATE-KEYED tint route (the visual-tints.tsv rows keyed by the
        // STATE): rewrite this composite's texture refs to per-state baked
        // siblings — the shared vanilla texture keeps serving the vanilla
        // block (the per-texture pass above never touches vanilla-namespace
        // sprites, the calibrator routes them here instead).
        applyStateTint(jars, state, textures, tintTable, entries, bakeLog, tintSuffixExtra);
        // EMISSIVE-BAKE (visual-emissive.tsv): set the tabled state's
        // light_emission on EVERY merged element BEFORE the wrapper is
        // emitted — the element property rides the emitted JSON verbatim.
        applyEmissive(state, mergedElements, emissiveTable, emissiveLog);
        // 14-bs: the door sprites sample their own exact tiles (the atlas
        // layouts/mip chains differ between the legs)
        bakeFaceTiles(mergedElements, textures, jars, entries, warnings);
        // 14-e267 THE SLOT-CLOSURE BIND (the composite route's 14-e257 law):
        // the 26.3 client's MaterialBaker binds items.png FIRST and stamps a
        // dangling #ref with the BLOCKS-atlas missing sprite — one such quad
        // inside an items-bound cuboid = the mixed tree = the whole
        // minecraft:paper host def aborts at CuboidItemModelWrapper
        // .validateAtlasUsage (the measured twenty-third flight: 72 gallery
        // wrappers with broken chains like #p0_bottom -> #top abort the def).
        // Two dangling shapes live here: (a) a texture VALUE that still names
        // a #ref after the graph's own chain walk (the walk keeps the dangling
        // ref when the chain breaks — the client's slot chase then dangles on
        // the prefixed map); (b) an element face referencing a key the
        // prefixed map never defined (g2454's #p0_missing class). Chase the
        // values; bind every unbound face ref at the carried placeholder tile
        // — the ledger names the gap, the bake stays uniform.
        for (Map.Entry<String, String> t : textures.entrySet()) {
            String v = t.getValue();
            int hops = 0;
            while (v != null && v.startsWith("#") && hops++ < 8) {
                String next = textures.get(v.substring(1));
                if (next == null) {
                    break;
                }
                v = next;
            }
            if (v != null && v.startsWith("#")) {
                warnings.add("gallery composite: unbound texture chain " + t.getKey()
                        + " -> " + t.getValue() + " (" + state + ") — placeholder");
                recordPlaceholderUse(t.getKey() + " -> " + t.getValue() + " @ " + state);
                textures.put(t.getKey(), placeholderSprite(entries));
            }
        }
        for (String r : elementFaceRefs(mergedElements)) {
            if (!textures.containsKey(r)) {
                warnings.add("gallery composite: unbound element ref #" + r
                        + " (" + state + ") — placeholder");
                recordPlaceholderUse("#" + r + " @ " + state);
                textures.put(r, placeholderSprite(entries));
            }
        }
        // (c) 14-e268 THE CONCRETE-FACE CHECK: a face carrying a bare id that
        // names NO map key rides as a CONCRETE material directly — if its
        // sprite's PNG exists nowhere in the resource stack (no pack entry,
        // no jar), nothing stitches it and the 26.3 client stamps the
        // BLOCKS-atlas missing sprite SILENTLY (no unresolved-ref warn — the
        // measured dynamictrees roots class reached the abort exactly this
        // way). Bind the face at the placeholder tile; the ledger names the
        // gap. (A PNG that exists but rides no atlas source is not measured
        // — the atlas carry keeps every referenced path stitched; the pack
        // audit remains the post-build honesty gate.)
        String placeholderSprite = placeholderSprite(entries);
        for (JsonElement elEl : mergedElements) {
            if (!elEl.isJsonObject() || !elEl.getAsJsonObject().has("faces")) {
                continue;
            }
            JsonObject faces = elEl.getAsJsonObject().getAsJsonObject("faces");
            for (Map.Entry<String, JsonElement> f : faces.entrySet()) {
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
                String png = spritePathPng(sprite);
                if (entries.containsKey(png)) {
                    continue;
                }
                try {
                    if (readPngFromJars(jars, png) != null) {
                        continue;
                    }
                } catch (IOException bad) {
                    warnings.add("gallery composite: face sprite read failed: " + sprite
                            + " (" + state + ") — " + bad);
                }
                warnings.add("gallery composite: unhosted face material " + t
                        + " (" + state + ") — placeholder");
                recordPlaceholderUse(t + " @ " + state);
                f.getValue().getAsJsonObject().addProperty("texture", placeholderSprite);
            }
        }
        displayScale *= normalizeCompositeBounds(mergedElements);
        JsonObject wrapper = new JsonObject();
        wrapper.addProperty("parent", "minecraft:block/block");
        wrapper.addProperty("render_type", "minecraft:cutout");
        // 14-bv: the cutout render type — the composites inherit the block/block
        // SOLID layer where the transparent PNG pixels render their RGB (the
        // framed-glass panes, the window glass, the scaffold and DT-leaf holes
        // all measured BLACK panes at ae 60K-693K); the cutout discards the
        // alpha<0.1 pixels and the see-through classes render the wall behind
        JsonObject texObj = new JsonObject();
        for (Map.Entry<String, String> t : textures.entrySet()) {
            texObj.addProperty(t.getKey(), t.getValue());
        }
        wrapper.add("textures", texObj);
        wrapper.add("elements", mergedElements);
        recordScale(WRAPPER_REF_PREFIX + idx, displayScale);
        String file = WRAPPER_PREFIX + idx + ".json";
        String json = wrapper.toString();
        entries.put(file, json.getBytes(StandardCharsets.UTF_8));
        return WRAPPER_REF_PREFIX + idx;
    }

    /** Encode legal coordinates; the existing item transform restores the geometry. */
    static double normalizeCompositeBounds(JsonArray elements) {
        double scale = 1;
        for (JsonElement value : elements) {
            for (String field : List.of("from", "to")) {
                for (JsonElement number : value.getAsJsonObject().getAsJsonArray(field)) {
                    double coordinate = number.getAsDouble();
                    if (!Double.isFinite(coordinate)) throw new IllegalArgumentException("non-finite model coordinate");
                    while (8 + (coordinate - 8) / scale < ELEMENT_MIN || 8 + (coordinate - 8) / scale > ELEMENT_MAX) {
                        scale *= 2;
                        if (scale > Float.MAX_VALUE) throw new IllegalArgumentException("model scale exceeds native float range");
                    }
                }
            }
        }
        if (scale == 1) return scale;
        for (JsonElement value : elements) {
            JsonObject element = value.getAsJsonObject();
            JsonArray from = element.getAsJsonArray("from"), to = element.getAsJsonArray("to");
            // Implicit UVs depend on the original coordinates, so materialize
            // them before changing the encoding.
            for (var entry : element.getAsJsonObject("faces").entrySet()) {
                JsonObject face = entry.getValue().getAsJsonObject();
                if (!face.has("uv")) {
                    double[] rect = defaultFaceUv(entry.getKey(), from.get(0).getAsDouble(), from.get(1).getAsDouble(),
                            from.get(2).getAsDouble(), to.get(0).getAsDouble(), to.get(1).getAsDouble(), to.get(2).getAsDouble());
                    if (rect != null) {
                        JsonArray uv = new JsonArray();
                        for (double coordinate : rect) uv.add(coordinate);
                        face.add("uv", uv);
                    }
                }
            }
            List<JsonArray> positions = new ArrayList<>(List.of(from, to));
            if (element.has("rotation") && element.getAsJsonObject("rotation").has("origin")) {
                positions.add(element.getAsJsonObject("rotation").getAsJsonArray("origin"));
            }
            for (JsonArray position : positions) {
                for (int axis = 0; axis < 3; axis++) {
                    position.set(axis, new com.google.gson.JsonPrimitive(8 + (position.get(axis).getAsDouble() - 8) / scale));
                }
            }
        }
        return scale;
    }

    // ---- tint-bake (visual-tints.tsv) --------------------------------------------

    /** The baked-sprite name suffix (also the PNG file suffix). A DISTINCT
     *  path keeps the raw texture intact for the item channel and the
     *  note_block block channel — only gallery composites reference it. */
    static final String TINT_SUFFIX = "_cimtint";

    /**
     * Rewrite every tinted sprite ref in the composite's texture map to its
     * baked sibling. Deterministic: the map is sorted, one bake per UNIQUE
     * sprite (repeated part keys share it), and the multiply is pure integer
     * math on the decoded pixels.
     */
    private static void bakeCompositeTextures(List<Path> jars,
                                              Map<String, String> textures,
                                              Map<String, double[]> tintTable,
                                              TreeMap<String, byte[]> entries,
                                              List<String> bakeLog) throws IOException {
        if (tintTable == null || tintTable.isEmpty() || textures.isEmpty()) {
            return;
        }
        Map<String, String> bakedRefs = new TreeMap<>();
        for (Map.Entry<String, String> e : textures.entrySet()) {
            String sprite = e.getValue();
            if (!sprite.contains(":") || sprite.endsWith(TINT_SUFFIX)) {
                continue;
            }
            double[] tint = tintTable.get(sprite);
            if (tint == null) {
                continue;
            }
            String baked = bakedRefs.computeIfAbsent(sprite,
                    s -> bakeTintedSprite(jars, s, tint, entries, bakeLog));
            if (baked != null) {
                e.setValue(baked);
            }
        }
    }

    /**
     * Multiply one raw texture's RGB by the calibrated tint and put the PNG
     * at the sibling path ({@code textures/<dir>/<name>_cimtint.png}).
     * Returns the baked sprite ref, or null when the raw PNG is unavailable
     * (the composite keeps the raw sprite then — an honest partial render).
     * Alpha is preserved; rounding is Math.round (floor(v+0.5)) on the
     * double product, clamped to [0,255] — the SAME documented rounding the
     * calibrator's evidence assumes.
     */
    static String bakeTintedSprite(List<Path> jars, String sprite, double[] tint,
                                   TreeMap<String, byte[]> entries, List<String> bakeLog) {
        return bakeTintedSprite(jars, sprite, tint, TINT_SUFFIX, entries, bakeLog);
    }

    /**
     * Same bake at a caller-chosen sibling suffix — the STATE-KEYED route
     * re-hosts the shared vanilla texture per state ({@code _cimtint_s<hash>})
     * so two states of one texture never collide and the raw path keeps
     * serving the vanilla block.
     */
    static String bakeTintedSprite(List<Path> jars, String sprite, double[] tint,
                                   String suffix, TreeMap<String, byte[]> entries,
                                   List<String> bakeLog) {
        String rawPng = spritePathPng(sprite);
        String bakedPng = rawPng.substring(0, rawPng.length() - 4) + suffix + ".png";
        try {
            // 14-ea5: the hosted sprites live in entries (the re-hosted and
            // the generated ones never exist in any jar) — entries first,
            // the jar lookup keeps serving the physical sprites
            byte[] raw = entries.containsKey(rawPng)
                    ? entries.get(rawPng) : readPngFromJars(jars, rawPng);
            if (raw == null) {
                return null;
            }
            // 14-dr: the sibling ships with NO mcmeta, so an animated source
            // must bake from its first frame (the crop), never from the whole
            // strip — a strip sibling would squash into one smeared sprite.
            byte[] meta = readPngFromJars(jars, rawPng + ".mcmeta");
            byte[] source = stillFrameCrop(sprite, raw, meta, new ArrayList<>());
            byte[] baked = multiplyPng(source, tint);
            entries.put(bakedPng, baked);
            if (bakeLog != null) {
                bakeLog.add(sprite + " <- (" + tint[0] + ", " + tint[1] + ", "
                        + tint[2] + ") baked at " + sprite + suffix);
            }
            return sprite + suffix;
        } catch (Exception bad) {
            return null; // the composite falls back to the raw sprite
        }
    }

    /**
     * THE STATE-KEYED tint route (visual-tints.tsv rows keyed by the STATE,
     * not the texture): the modded states whose models resolve to
     * minecraft-namespace textures (the DT roots render vanilla log textures
     * under the mod's IBlockColor tint) SHARE those PNGs with the vanilla
     * blocks — a per-TEXTURE bake would tint the vanilla consumer too. This
     * rewrites EVERY texture ref of the STATE's own composite to a
     * state-suffixed sibling ({@code ..._cimtint_s<hash8>}, hash of the state
     * string) and bakes the multiply there; the raw path keeps serving the
     * vanilla block and every untinted consumer. Lookup: exact manifest state
     * string, then the canonical form (the same rule applyEmissive carries).
     * No row for the state = no-op (byte-identical output). Values already
     * re-hosted by the per-texture bake ({@code _cimtint}) are skipped —
     * one multiply per pixel, never two.
     */
    /** The state-keyed tint row for a composite's state (the exact manifest
     *  string first, then the canonical property order — the same rule
     *  applyEmissive carries), or null. */
    private static double[] stateTintFor(String state, Map<String, double[]> tintTable) {
        if (tintTable == null || tintTable.isEmpty() || state == null) {
            return null;
        }
        double[] tint = tintTable.get(state);
        return tint != null ? tint : tintTable.get(canonicalState(state));
    }

    // ---- 14-e167 THE PER-CELL MEASURED CALIBRATION (the R-a delivery) -------
    // The e164b design: the calibrator's per-cell rows (visual-tints-cells.tsv,
    // keyed state@page:c,r) become PER-CELL WRAPPER VARIANTS of the state's
    // composite — each cell's baked sibling = the raw texture premultiplied
    // by THAT cell's measured ratio (the e162b census: the multi-cell door
    // states' luma spreads to sd 0.369 — the per-state median = the proven
    // insufficient surface). THE DOUBLE-COUNT GUARD (the e162 law): the
    // per-cell rows REPLACE the state's plain tint for their cells — the
    // placement prefers the per-cell ref (the second half of the rung), one
    // multiply per pixel per cell, never two. Absent file = empty table =
    // the byte-identical build (the honest absent-input contract).

    /** state -> the per-cell keys (page:c,r) the calibrator measured. */
    private static final java.util.Map<String, java.util.List<String>> perCellKeys =
            new java.util.HashMap<>();
    /** state@cellKey -> the per-cell measured multiply. */
    private static final java.util.Map<String, double[]> perCellTints =
            new java.util.HashMap<>();

    /** Fresh tables per build; a selftest may re-set between builds. */
    static void resetPerCellTints() {
        perCellKeys.clear();
        perCellTints.clear();
    }

    /** Install the per-cell table (the full keys = state@page:c,r). */
    static void setPerCellTints(java.util.Map<String, double[]> table) {
        perCellKeys.clear();
        perCellTints.clear();
        if (table == null) {
            return;
        }
        for (java.util.Map.Entry<String, double[]> e : table.entrySet()) {
            int at = e.getKey().indexOf('@');
            if (at <= 0 || at == e.getKey().length() - 1) {
                continue;
            }
            perCellTints.put(e.getKey(), e.getValue());
            perCellKeys.computeIfAbsent(e.getKey().substring(0, at),
                    k -> new ArrayList<>()).add(e.getKey().substring(at + 1));
        }
    }

    /** The per-cell compound rows for a state (the exact manifest spelling
     *  first, then the canonical property order — the same rule stateTintFor
     *  carries). The returned keys = the FULL compound keys the tint table
     *  carries. 14-e330: the raw key and its canonical alias bind the SAME
     *  cell — the compounds DEDUPE (a LinkedHashSet keeps the first order),
     *  or the alias duplicate would synthesize a second identical wrapper
     *  with its own dead cmd (the #679 build's 7 mangled aliases grew the
     *  bracketed second variants instead — the class the compound-key law
     *  closed). */
    private static java.util.List<String> perCellRowsFor(String state) {
        if (perCellKeys.isEmpty() || state == null) {
            return List.of();
        }
        String canon = canonicalState(state);
        for (java.util.Map.Entry<String, java.util.List<String>> e : perCellKeys.entrySet()) {
            if (e.getKey().equals(state)
                    || (canon != null && canonicalState(e.getKey()).equals(canon))) {
                java.util.LinkedHashSet<String> out = new java.util.LinkedHashSet<>();
                for (String cell : e.getValue()) {
                    out.add(e.getKey() + "@" + cell);
                }
                return new ArrayList<>(out);
            }
        }
        return List.of();
    }

    private static void applyStateTint(List<Path> jars, String state,
                                       Map<String, String> textures,
                                       Map<String, double[]> tintTable,
                                       TreeMap<String, byte[]> entries,
                                       List<String> bakeLog,
                                       String tintSuffixExtra) {
        if (tintTable == null || tintTable.isEmpty() || textures.isEmpty()) {
            return;
        }
        double[] tint = stateTintFor(state, tintTable);
        if (tint == null) {
            return;
        }
        // 14-e167: the per-cell variants discriminate their siblings by the
        // cell key (_p<page>:c<col>,r<row> — filesystem-safe); the plain
        // composite keeps the bare _cimtint_s<hash> suffix.
        String suffix = TINT_SUFFIX + "_s" + stateHash(state)
                + (tintSuffixExtra == null ? "" : tintSuffixExtra);
        final double[] ftint = tint; // the bake lambda's capture
        Map<String, String> bakedRefs = new TreeMap<>();
        for (Map.Entry<String, String> e : textures.entrySet()) {
            String sprite = e.getValue();
            if (!sprite.contains(":") || sprite.contains(TINT_SUFFIX)) {
                continue;
            }
            String baked = bakedRefs.computeIfAbsent(sprite,
                    s -> bakeTintedSprite(jars, s, ftint, suffix, entries, bakeLog));
            if (baked != null) {
                e.setValue(baked);
            }
        }
    }

    /** 8 hex chars of the state string's SHA-1 — a deterministic,
     *  filesystem-safe discriminator between states sharing one texture. */
    private static String stateHash(String state) {
        try {
            byte[] d = java.security.MessageDigest.getInstance("SHA-1")
                    .digest(state.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(8);
            for (int i = 0; i < 4; i++) {
                sb.append(String.format("%02x", d[i]));
            }
            return sb.toString();
        } catch (java.security.NoSuchAlgorithmException impossible) {
            return String.format("%08x", state.hashCode());
        }
    }

    /**
     * THE multiply, byte-deterministic: decode via ImageIO, per-pixel
     * channel multiply with Math.round + clamp, re-encode via ImageIO. The
     * same inputs on the same JDK produce the same bytes — the same
     * constraint the pack's sha1 story already carries (CI pre-boot build
     * and the plugin's boot-time rebuild pin one Paper/JDK).
     */
    static byte[] multiplyPng(byte[] png, double[] tint) throws IOException {
        java.awt.image.BufferedImage in =
                javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(png));
        if (in == null) {
            throw new IOException("not a decodable PNG");
        }
        int w = in.getWidth();
        int h = in.getHeight();
        java.awt.image.BufferedImage out =
                new java.awt.image.BufferedImage(w, h,
                        java.awt.image.BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int argb = in.getRGB(x, y);
                int a = (argb >>> 24) & 0xFF;
                int r = (argb >>> 16) & 0xFF;
                int g = (argb >>> 8) & 0xFF;
                int b = argb & 0xFF;
                out.setRGB(x, y, (a << 24)
                        | (clamp255(r * tint[0]) << 16)
                        | (clamp255(g * tint[1]) << 8)
                        | clamp255(b * tint[2]));
            }
        }
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(out, "png", bos);
        return bos.toByteArray();
    }

    /**
     * 15-e61 THE PER-VERTEX LIGHT GRADIENT BAKE (the e60 pre-registration's
     * leg b — the dig's REAL rebuild residual, the light axis). The
     * gradient form of {@link #multiplyPng}: instead of ONE constant triple
     * per sprite, each texel's rgb multiplies by the per-vertex light
     * ratios interpolated BARYCENTRICALLY over the quad's own uv window —
     * the 14-cz color law's own route (the face's per-vertex values
     * interpolate across the baked texture; the truth's GPU splits the
     * quad along the same (0,2) diagonal the vertex order implies — the
     * bake's triangles (0,1,2)/(0,2,3) mirror it). Texels outside the uv
     * polygon byte-ride (the sibling serves ONLY this row — the rebind law
     * — and the row samples nothing outside its own window). Alpha
     * preserved; the multiply is Math.round + clamp on the double product
     * — the SAME documented rounding multiplyPng carries.
     */
    static byte[] gradientPng(byte[] png, double[] factors, double[][] uv) throws IOException {
        java.awt.image.BufferedImage in =
                javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(png));
        if (in == null) {
            throw new IOException("not a decodable PNG");
        }
        int w = in.getWidth();
        int h = in.getHeight();
        java.awt.image.BufferedImage out =
                new java.awt.image.BufferedImage(w, h,
                        java.awt.image.BufferedImage.TYPE_INT_ARGB);
        // sprite-local uv space: the row's uv columns span 0..16 across the
        // sprite window; texel (x, y) centers at ((x+0.5)/w*16, (y+0.5)/h*16)
        double tx = 16.0 / w;
        double ty = 16.0 / h;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int argb = in.getRGB(x, y);
                double px = (x + 0.5) * tx;
                double py = (y + 0.5) * ty;
                Double f = gradientFactorAt(px, py, uv, factors);
                if (f == null) {
                    out.setRGB(x, y, argb);
                    continue;
                }
                int a = (argb >>> 24) & 0xFF;
                int r = (argb >>> 16) & 0xFF;
                int g = (argb >>> 8) & 0xFF;
                int b = argb & 0xFF;
                out.setRGB(x, y, (a << 24)
                        | (clamp255(r * f) << 16)
                        | (clamp255(g * f) << 8)
                        | clamp255(b * f));
            }
        }
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(out, "png", bos);
        return bos.toByteArray();
    }

    /**
     * The barycentric read of one texel center: the interpolated light
     * factor inside the quad's uv polygon (triangles (0,1,2)/(0,2,3) — the
     * vertex order's own diagonal), null outside (the texel byte-rides).
     * Degenerate triangles (zero area) fall through — a zero-area uv
     * window samples nothing honest.
     */
    private static Double gradientFactorAt(double px, double py, double[][] uv, double[] factors) {
        double[] p = {px, py};
        double[] a = uv[0];
        double[] b = uv[1];
        double[] c = uv[2];
        double[] d = uv[3];
        Double f = barycentricFactor(p, a, b, c, factors[0], factors[1], factors[2]);
        if (f != null) {
            return f;
        }
        return barycentricFactor(p, a, c, d, factors[0], factors[2], factors[3]);
    }

    /** Standard barycentric interpolation, null outside the triangle. */
    private static Double barycentricFactor(double[] p, double[] a, double[] b, double[] c,
                                            double fa, double fb, double fc) {
        double det = (b[1] - c[1]) * (a[0] - c[0]) + (c[0] - b[0]) * (a[1] - c[1]);
        if (Math.abs(det) < 1e-9) {
            return null;
        }
        double l1 = ((b[1] - c[1]) * (p[0] - c[0]) + (c[0] - b[0]) * (p[1] - c[1])) / det;
        double l2 = ((c[1] - a[1]) * (p[0] - c[0]) + (a[0] - c[0]) * (p[1] - c[1])) / det;
        double l3 = 1 - l1 - l2;
        if (l1 < -1e-9 || l2 < -1e-9 || l3 < -1e-9) {
            return null;
        }
        return fa * l1 + fb * l2 + fc * l3;
    }

    /**
     * The gradient sibling's stable suffix signature: the factors + the uv
     * corners canonicalized — two rows sharing the sprite and the same
     * signature produce the SAME bake bytes (idempotent), different
     * signatures never collide on the sibling path.
     */
    private static String gradientSignature(double[] factors, double[][] uv) {
        StringBuilder sb = new StringBuilder();
        for (double f : factors) {
            sb.append(String.format(java.util.Locale.ROOT, "%.4f,", f));
        }
        for (double[] corner : uv) {
            sb.append(String.format(java.util.Locale.ROOT, "%.4f,%.4f,", corner[0], corner[1]));
        }
        return sb.toString();
    }

    /**
     * The gradient bake's host: reads the raw sprite (entries first — the
     * re-hosted/generated sprites never exist in any jar; jars second),
     * bakes the per-vertex gradient sibling at the caller-chosen suffix,
     * returns the baked sprite ref (null = the raw sprite keeps serving —
     * the honest partial render, the bakeTintedSprite law).
     */
    static String bakeGradientSprite(List<Path> jars, String sprite, double[] factors,
                                     double[][] uvCorners, String suffix,
                                     TreeMap<String, byte[]> entries, List<String> bakeLog) {
        String rawPng = spritePathPng(sprite);
        String bakedPng = rawPng.substring(0, rawPng.length() - 4) + suffix + ".png";
        try {
            byte[] raw = entries.containsKey(rawPng)
                    ? entries.get(rawPng) : readPngFromJars(jars, rawPng);
            if (raw == null) {
                return null;
            }
            // the sibling ships with NO mcmeta (the bakeTintedSprite law): an
            // animated source bakes from its still first frame, never the strip
            byte[] meta = readPngFromJars(jars, rawPng + ".mcmeta");
            byte[] source = stillFrameCrop(sprite, raw, meta, new ArrayList<>());
            byte[] baked = gradientPng(source, factors, uvCorners);
            entries.put(bakedPng, baked);
            if (bakeLog != null) {
                bakeLog.add(sprite + " <- gradient (" + factors[0] + ", " + factors[1]
                        + ", " + factors[2] + ", " + factors[3] + ") baked at " + sprite + suffix);
            }
            return sprite + suffix;
        } catch (Exception bad) {
            return null; // the composite falls back to the raw sprite
        }
    }

    /** Match 1.21.1 chunk alpha before baking polygon coverage into a tile. */
    private static String normalizeMaterialAlpha(List<Path> jars, String sprite, String material,
                                                  TreeMap<String, byte[]> entries) throws IOException {
        if (material.equals("translucent")) return sprite;
        String sibling = sprite + "_cimalpha_" + material;
        String target = spritePathPng(sibling);
        if (entries.containsKey(target)) return sibling;
        byte[] png = entries.get(spritePathPng(sprite));
        if (png == null) png = readPngFromJars(jars, spritePathPng(sprite));
        // hostSprite already records missing-source placeholder evidence; retain
        // that explicit path rather than inventing material pixels here.
        if (png == null) return sprite;
        var image = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(png));
        if (image == null) throw new IOException("invalid captured material PNG: " + sprite);
        var output = new java.awt.image.BufferedImage(image.getWidth(), image.getHeight(),
                java.awt.image.BufferedImage.TYPE_INT_ARGB);
        boolean changed = false;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                int pixel = image.getRGB(x, y);
                int alpha = pixel >>> 24;
                // Solid's blend-disabled pipeline keeps RGB even at alpha zero;
                // cutout discards alpha<0.1, then writes surviving RGB opaquely.
                int effective = material.equals("solid") || alpha >= 26 ? 255 : 0;
                changed |= alpha != effective;
                output.setRGB(x, y, (pixel & 0x00ffffff) | (effective << 24));
            }
        }
        if (!changed) return sprite;
        var bytes = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(output, "png", bytes);
        entries.put(target, bytes.toByteArray());
        byte[] animation = entries.get(spritePathPng(sprite) + ".mcmeta");
        if (animation == null) animation = readPngFromJars(jars, spritePathPng(sprite) + ".mcmeta");
        if (animation != null) entries.put(target + ".mcmeta", animation);
        return sibling;
    }

    /** Multiply + Math.round + clamp into the 8-bit channel range. */
    private static int clamp255(double v) {
        long r = Math.round(v);
        return (int) Math.max(0, Math.min(255, r));
    }

    // ---- emissive-bake (visual-emissive.tsv) ------------------------------------

    /**
     * Set {@code light_emission} (the 1.21.2+ block-model ELEMENT property,
     * "defines the minimum light level that the element can receive" — purely
     * visual) on EVERY element of the emitted composite for a state in the
     * emissive table. The LIGHTMAP class: the real client renders these
     * states fullbright (the mod registers a lightLevel / emissiveRendering
     * in code), ours renders the same geometry dim (measured 0.43-0.77x
     * truth on the glow pixels, run 42085254497). Absent/empty table = no-op
     * (byte-identical output); a state not in the table = no-op. An element
     * that already carries the property is OVERWRITTEN — the table is the
     * measured calibration. The lookup matches the manifest state string
     * exactly, then the canonical form (re-sorted properties), so a table
     * row still binds when two writers order the same properties
     * differently. CT quad-suffix rows never reach here with the suffix
     * (build strips {@code #...} before this call), so the bare state is
     * what binds.
     */
    private static void applyEmissive(String state, JsonArray elements,
                                      Map<String, Integer> emissiveTable,
                                      List<String> emissiveLog) {
        if (emissiveTable == null || emissiveTable.isEmpty()) {
            return;
        }
        Integer level = emissiveTable.get(state);
        if (level == null) {
            level = emissiveTable.get(canonicalState(state));
        }
        if (level == null) {
            return;
        }
        for (JsonElement el : elements) {
            el.getAsJsonObject().addProperty("light_emission", level);
        }
        if (emissiveLog != null) {
            emissiveLog.add(state + " light_emission=" + level
                    + " on " + elements.size() + " elements");
        }
    }

    /** THE ITEM EMISSIVE-BAKE: the item channel's standalone composites
     *  (synthesizeItemComposite) get the same light_emission contract the
     *  gallery block composite honors — keyed by the modded ITEM id (an
     *  id without state props canonicalizes to itself). Returns the
     *  re-emitted model JSON; a non-tabled id returns the input unchanged
     *  (byte-identical). */
    static String applyItemEmissive(String itemId, String compJson,
                                    Map<String, Integer> emissiveTable,
                                    List<String> emissiveLog) {
        if (emissiveTable == null || emissiveTable.isEmpty()
                || compJson == null || !compJson.contains("\"elements\"")) {
            return compJson;
        }
        Integer level = emissiveTable.get(itemId);
        if (level == null) {
            level = emissiveTable.get(canonicalState(itemId));
        }
        if (level == null) {
            return compJson;
        }
        try {
            JsonObject obj = JsonParser.parseString(compJson).getAsJsonObject();
            if (!obj.has("elements") || !obj.get("elements").isJsonArray()) {
                return compJson;
            }
            for (JsonElement el : obj.getAsJsonArray("elements")) {
                el.getAsJsonObject().addProperty("light_emission", level);
            }
            if (emissiveLog != null) {
                emissiveLog.add(itemId + " light_emission=" + level
                        + " (item channel, "
                        + obj.getAsJsonArray("elements").size() + " elements)");
            }
            return obj.toString();
        } catch (Exception bad) {
            // a non-object model JSON cannot carry elements — unchanged
            return compJson;
        }
    }

    /** THE SPRITE EMISSIVE UPGRADE: a tabled item whose resolved model is a
     *  vanilla-shaped sprite (item/generated — no elements, so the element
     *  light_emission lever does not exist) upgrades to a flat-quad
     *  composite: one 16x16 plane carrying the sprite texture on both faces
     *  + light_emission from the table. Geometry-compatible with the sprite
     *  (the rig renders both as a flat quad), fullbright like the truth.
     *  Returns the composite model ref, or null when the item is not
     *  tabled / the sprite cannot resolve (the caller keeps the original
     *  model — byte-identical behavior). */
    static String synthesizeSpriteEmissive(List<Path> jars, String modelRef,
                                           String itemId, int itemNo,
                                           Map<String, Integer> emissiveTable,
                                           TreeMap<String, byte[]> entries,
                                           List<String> warnings) throws IOException {
        if (emissiveTable == null || emissiveTable.isEmpty()) {
            return null;
        }
        Integer level = emissiveTable.get(itemId);
        if (level == null) {
            level = emissiveTable.get(canonicalState(itemId));
        }
        if (level == null) {
            return null;
        }
        ModelGraph mg = resolveModelGraph(jars, modelRef, warnings);
        if (mg == null) {
            return null;
        }
        String sprite = mg.textures.get("layer0");
        if (sprite == null || sprite.isEmpty() || sprite.startsWith("#")) {
            // not a single-sprite model — the upgrade does not apply
            return null;
        }
        String texRef = sprite.contains(":") ? sprite : "minecraft:" + sprite;
        String spritePath = texRef.replace(':', '/') + ".png";
        byte[] png = null;
        for (Path jar : jars) {
            ZipEntry e = jarCache(jars).zip(jar).getEntry("assets/"
                    + texRef.split(":")[0] + "/textures/"
                    + texRef.split(":", 2)[1] + ".png");
            if (e != null) {
                png = jarCache(jars).zip(jar).getInputStream(e).readAllBytes();
                break;
            }
        }
        if (png == null) {
            warnings.add("sprite emissive: texture missing for " + itemId
                    + " (" + texRef + ") — kept the sprite model");
            return null;
        }
        entries.put("assets/" + texRef.split(":")[0] + "/textures/"
                + texRef.split(":", 2)[1] + ".png", png);
        String compRef = "c-imagine:gallery/sprite_emissive_" + itemNo;
        JsonObject el = new JsonObject();
        el.add("from", com.google.gson.JsonParser.parseString("[0.01,0.01,7.99]"));
        el.add("to", com.google.gson.JsonParser.parseString("[15.99,15.99,8.01]"));
        el.addProperty("shade_direction_override", "up");
        el.addProperty("light_emission", level);
        JsonObject faces = new JsonObject();
        for (String face : new String[]{"north", "south"}) {
            JsonObject f = new JsonObject();
            f.add("uv", com.google.gson.JsonParser.parseString("[0.0,0.0,16.0,16.0]"));
            f.addProperty("texture", "#p0");
            faces.add(face, f);
        }
        el.add("faces", faces);
        JsonArray elements = new JsonArray();
        elements.add(el);
        JsonObject wrapper = new JsonObject();
        wrapper.addProperty("parent", "minecraft:block/block");
        wrapper.addProperty("render_type", "minecraft:cutout");
        // 14-bv: the cutout render type — the composites inherit the block/block
        // SOLID layer where the transparent PNG pixels render their RGB (the
        // framed-glass panes, the window glass, the scaffold and DT-leaf holes
        // all measured BLACK panes at ae 60K-693K); the cutout discards the
        // alpha<0.1 pixels and the see-through classes render the wall behind
        JsonObject texObj = new JsonObject();
        texObj.addProperty("p0", texRef);
        wrapper.add("textures", texObj);
        wrapper.add("elements", elements);
        entries.put("assets/c-imagine/models/"
                + compRef.split(":")[1] + ".json", wrapper.toString().getBytes(StandardCharsets.UTF_8));
        return compRef;
    }

    /**
     * 14-e264 THE UNIFORM-TREE LAW: the host item def's whole dispatch tree
     * validates against ONE atlas (CuboidItemModelWrapper.validateAtlasUsage
     * — decompiled: the FIRST quad's sprite atlas = expected, every later
     * quad must match). The def's children span the gallery composites
     * (their tiles = block-path sprites = the blocks-atlas instances) and
     * the vanilla fallback (the host item sprite = an item-path sprite =
     * the items-atlas instance) — the tree = mixed and the WHOLE def
     * aborts, the wall's item displays and every allocated item with it
     * (the measured paper-host aborts since the gate-hard era). The fix:
     * EVERY sprite in the tree = block-path hosted (the blocks-atlas
     * instances). This shape = the measured synthesizeSpriteEmissive slab
     * WITHOUT the light_emission: a thin north/south slab carrying the
     * sprite, the texture HOSTED under c-imagine:block/ from the jars (the
     * vanilla sprites ride the client jar). The sprite-driven item models
     * (item/generated chains) ride it too — their item-path sprites leave
     * the tree otherwise.
     *
     * @param sprite concrete sprite ref (ns:path or bare, item-path ok)
     * @param key    the hosted tile key under c-imagine:block/ (unique)
     * @param file   the composite model file under assets/c-imagine/models/items/
     * @return the composite ref, or null when no jar carries the sprite
     */
    static String synthesizeSpriteFlatComposite(List<Path> jars, String sprite, String key,
                                                String file, TreeMap<String, byte[]> entries,
                                                List<String> warnings) throws IOException {
        return synthesizeSpriteFlatComposite(jars, sprite, key, file, entries, warnings,
                Map.of(), null, null);
    }

    static String synthesizeSpriteFlatComposite(List<Path> jars, String sprite, String key,
                                                String file, TreeMap<String, byte[]> entries,
                                                List<String> warnings, Map<String, double[]> itemTintTable,
                                                String itemId, List<String> tintBakeLog) throws IOException {
        return synthesizeSpriteFlatComposite(jars, sprite, key, file, entries, warnings,
                itemTintTable, itemId, tintBakeLog, null);
    }

    static String synthesizeSpriteFlatComposite(List<Path> jars, String sprite, String key,
                                                String file, TreeMap<String, byte[]> entries,
                                                List<String> warnings, Map<String, double[]> itemTintTable,
                                                String itemId, List<String> tintBakeLog,
                                                String guiLight) throws IOException {
        String texRef = sprite.contains(":") ? sprite : "minecraft:" + sprite;
        String png = "assets/" + texRef.split(":", 2)[0] + "/textures/"
                + texRef.split(":", 2)[1] + ".png";
        byte[] bytes = readPngFromJars(jars, png);
        boolean placeholder = false;
        if (bytes == null) {
            // 14-e265 THE UNIFORM-TREE LAW COMPLETION: the sprite no jar carries
            // (the measured speedometer class — supplementaries' speedometer_N
            // textures are RUNTIME-GENERATED by the mod, absent from the jar)
            // used to bounce the whole composite, the raw model rode with its
            // missing sprite, and the missing sprite = the blocks-atlas instance
            // inside the item pipeline = the mixed tree = the whole host def
            // abort. The composite rides ANYWAY at the bit-exact missing sprite:
            // the honest missing look, the ledger row, the tree uniform.
            warnings.add("sprite composite: texture uncarrivable: " + texRef
                    + " (" + key + ") — placeholder");
            recordPlaceholderUse(texRef);
            bytes = ensurePlaceholderPng(entries);
            placeholder = true;
        }
        // 14-e307 THE ITEM TINT-BAKE channel, the flat route: the raw sprite
        // multiplies by the tabled tint BEFORE the host — the hosted copy is
        // PRIVATE to this composite (items/<key>), so the multiply = one per
        // pixel with no sibling dance. The uncarrivable placeholder never
        // tints (the missing look stays bit-exact). The per-texture row wins
        // over the per-item row (the one-multiply rule).
        double[] tint = placeholder ? null : itemTintFor(texRef, itemId, itemTintTable);
        if (tint != null) {
            bytes = multiplyPng(bytes, tint);
            if (tintBakeLog != null) {
                tintBakeLog.add(itemId + " items/" + key + " <- (" + tint[0] + ", "
                        + tint[1] + ", " + tint[2] + ") (" + texRef + ")");
            }
        }
        String hostedKey = "items/" + key;
        putHosted(jars, hostedKey, png, bytes, entries, warnings);
        String tex = WRAPPER_NS + ":block/" + hostedKey;
        JsonObject el = new JsonObject();
        el.add("from", com.google.gson.JsonParser.parseString("[0.01,0.01,7.99]"));
        el.add("to", com.google.gson.JsonParser.parseString("[15.99,15.99,8.01]"));
        JsonObject faces = new JsonObject();
        for (String face : new String[]{"north", "south"}) {
            JsonObject f = new JsonObject();
            f.add("uv", com.google.gson.JsonParser.parseString("[0.0,0.0,16.0,16.0]"));
            f.addProperty("texture", "#p0");
            faces.add(face, f);
        }
        el.add("faces", faces);
        JsonArray elements = new JsonArray();
        elements.add(el);
        JsonObject wrapper = new JsonObject();
        wrapper.addProperty("parent", "minecraft:block/block");
        wrapper.addProperty("render_type", "minecraft:cutout");
        // 14-e308 THE FLAT ROUTE'S OWN GUI LIGHT LAW: the wrapper inherited
        // block/block's "side" — the client shades the flat plane in the GUI
        // by the side lighting and the measured truth/ours ratio lands at
        // the UNIFORM x1.92 (mad <= 0.008, run 46281497105 = #663: the ae2
        // memory_card, the 8 bop-wood cannon_boats, the 10 bop way_signs —
        // 20 slots uniform + the 4 layered sign slots = 24 of the 104
        // solved red slots) while the truth renders the item/generated
        // chain at front fullbright. The chain-resolved value rides here
        // exactly like the composite route's mg.guiLight() (14-e301) and
        // the quad route's itemGuiLight (14-e303) already do. Null = no
        // resolvable chain = today's inheritance (byte-identical).
        if (guiLight != null) {
            wrapper.addProperty("gui_light", guiLight);
        }
        JsonObject texObj = new JsonObject();
        texObj.addProperty("p0", tex);
        wrapper.add("textures", texObj);
        wrapper.add("elements", elements);
        entries.put("assets/c-imagine/models/items/" + file + ".json",
                wrapper.toString().getBytes(StandardCharsets.UTF_8));
        return WRAPPER_NS + ":items/" + file;
    }

    /** Block id + re-sorted {@code prop=val} pairs — one canonical spelling
     *  of a blockstate string ({@code ns:block[a=1,b=2]} and
     *  {@code ns:block[b=2,a=1]} both land here). */
    static String canonicalState(String state) {
        // 14-e330 THE COMPOUND-KEY LAW: the calibrator's compound rows
        // (state@page:c,r — the per-cell tint ledger, the emissive ledger's
        // compound spellings) carry a non-state suffix after the state. The
        // old read assumed the closing ] sits at the string's END, so the
        // suffix rode INTO the props split and the rebuilt alias grew a
        // trailing ] in its cell part — the emitted texture refs became
        // invalid resource locations (Non [a-z0-9/._-] character) and the
        // client dropped the WHOLE models (7 wrappers measured on the #679
        // served pack: g10830/g11861/g11865/g19138/g45796/g45798/g89633,
        // 17 bracketed sibling files, the 7 states' 27 verdict rows = 2.11M
        // ae). Canonicalize ONLY the state part; the @suffix rides verbatim.
        int at = state.indexOf('@');
        if (at >= 0) {
            return canonicalState(state.substring(0, at)) + state.substring(at);
        }
        int br = state.indexOf('[');
        if (br < 0) {
            return state;
        }
        String base = state.substring(0, br);
        int close = state.endsWith("]") ? state.length() - 1 : state.length();
        String[] props = state.substring(br + 1, close).split(",");
        java.util.Arrays.sort(props);
        return base + '[' + String.join(",", props) + ']';
    }

    // ---- the real-client quad channel ---------------------------------------

    private static Path quadDir;
    private static Map<String, String> spriteAliases;

    /** Where the seed's QuadDump meshes live ({@code quads/<hash>.tsv}). */
    static void setQuadDir(Path dir) {
        quadDir = dir;
        itemQuadMap = null;
        spriteAliases = null;
        doorQuadMap = null;
        rebaseCache = null;
        rebaseLedger = null;
        rebaseContentDims.clear();
        // 15-e46: the regional bake's cache keys ride the per-build entries
        // (the sibling PNGs ship per build) — the cache resets with the rest
        regionalBakeCache.clear();
    }

    // ---- 15-e22 the per-mixed-window-quad full-tile rebase --------------------

    /**
     * THE E21 FIX LAW, LANDED. The 456-red hanging-sign class dies because
     * the client's sampler kills every quad whose face window is a SUB-RANGE
     * of a tile that carries transparent texels in that window (the e21
     * window-range mechanism; measured live on the 1c99e026 flight: the
     * sub-window variants ALL dead at every z, the full-tile window LIVE,
     * the derived stretched tile LIVE). The real class's discriminator
     * verified on the emitted pack (g9778, dead_hanging_sign): the DEAD
     * chain strips ride mixed windows (min alpha 0), the LIVE board faces
     * ride fully-opaque windows (min alpha 255) — the alpha scan IS the
     * population line.
     *
     * <p>THE FIX (the e21 costs/verifier chain; the tile law REBASED by
     * 15-e25): every captured quad whose window contains transparent texels
     * derives its tile — the rect's texels at 1:1 (spanW x spanH VERBATIM,
     * no resample at any level). The e22 shape stretched the rect into a
     * tile of the source's own dimensions; the e23 flight's cell-aligned
     * forensics named the cost — the full-tile window over a
     * source-dimensioned tile DOUBLES the texel footprint across the same
     * face, the client's mip chain shifts a level, and the averaged bands
     * dim the render (the measured k~0.95 and the raw ae +16% on the
     * tank-window class; the flight's own derived tile carries the band
     * fingerprint: 16/16 rows and cols with adjacent-equal texels). The
     * verbatim crop restores the original sampling density at the face AND
     * at the sheet raster; the full-tile window's short-circuit keys on the
     * window's numeric range, not the tile's dims — the e21 live law and
     * the texel-exact law (trivially: the crop copies bytes) unchanged.
     * The 15-e27 pad rounds the derived tile's dims UP to 16-multiples
     * (the clamp-to-edge extension of the content's own edges — the 26.3
     * atlas's mip-count collapse lever dies: every derived sprite's
     * lowestOneBit >= 16), and the row's window rewrites to the tile's
     * CONTENT region (0,0)-(16*spanW/padW, 16*spanH/padH) through the
     * per-vertex affine map (mirrored/reversed orientations preserved) —
     * the pad texels sit outside every window. The derived tile rides a
     * deterministic 16-hex digest (the tag bumped e22 -> e25 -> e27: an
     * algorithm change never collides with stale derived tiles).
     *
     * <p>THE GUARDS (every non-rebased mixed window is a NAMED skip, never a
     * silent one — the ledger is the pack-side audit's receipt):
     * <ul>
     * <li>full-tile windows already ride the proven-live path — no rebase;</li>
     * <li>zero-span windows ride the e330 emitter skip — nothing to map;</li>
     * <li>out-of-range windows (the repeat-sampling class; the capture
     * format carries 0..16) — not the stretch law's population;</li>
     * <li>per-sprite tint rows (visual-tints.tsv keyed by the sprite name):
     * the tint bake keys the ORIGINAL ref — a swap would lose the tint;</li>
     * <li>state tint rows on NAMED refs: bakeTintedSprite resolves the tile
     * through spritePathPng, a ~hex swap would break it (the ~hex rows'
     * bake already fails today, so they ride the rebase);</li>
     * <li>item-atlas sprites on the block channel (the mixing laws ride the
     * named refs — untouched);</li>
     * <li>missing tiles (the honest absence — hostSprite names it later).</li>
     * </ul>
     *
     * <p>Build-scoped single-threaded statics (the placeholder-ledger
     * contract): the cache dedupes per (sprite, texel rect) — one derived
     * tile per pair, the e21 cost law (~1 KB each, the hanging-sign family
     * ~450 tiles).
     */
    private static java.util.HashMap<String, String> rebaseCache;
    /** rows of {kind, sprite, rect, target, uses} — kind: use | skip. */
    private static java.util.LinkedHashMap<String, String[]> rebaseLedger;

    /** The digest tag rides the key space: an algorithm change never collides with stale derived tiles. */
    // 15-e27 THE TAG BUMP: the derived tile's algorithm changed again (the
    // verbatim crop gained the 16-multiple pad — the atlas mip-count
    // collapse lever dies, the content window rewrite targets the content
    // region) — an algorithm change never collides with stale derived
    // tiles (the tag law verbatim; the e25 tag held the crop-only law).
    private static final String REBASE_TAG = "e27";

    private static String rebaseRectKey(double u0, double v0, double u1, double v1) {
        return u0 + "," + v0 + "," + u1 + "," + v1;
    }

    /**
     * The row-level rebase decision. Returns the derived {@code ~<16hex>}
     * sprite ref (the tile already written to {@code quadDir/textures/} —
     * the proven-live hosting path, the same route the e19 probe shipped)
     * or null = the row rides unchanged (the guards above; every mixed
     * window that skipped is a ledger row).
     */
    static String rebaseQuadSprite(List<Path> jars, String sprite,
                                   double u0, double v0, double u1, double v1,
                                   Map<String, double[]> tintTable, String stateKey) throws IOException {
        if (quadDir == null || sprite == null) {
            return null;
        }
        if (u1 - u0 < 1e-6 || v1 - v0 < 1e-6) {
            return null; // the zero-span rows ride nothing (the e330 emitter skip)
        }
        if (u0 <= 0 && v0 <= 0 && u1 >= 16 && v1 >= 16) {
            return null; // the full-tile window = the proven-live path already
        }
        if (u0 < -1e-6 || v0 < -1e-6 || u1 > 16 + 1e-6 || v1 > 16 + 1e-6) {
            return null; // the repeat-sampling class — the capture format carries 0..16
        }
        String rect = rebaseRectKey(u0, v0, u1, v1);
        if (rebaseCache == null) {
            rebaseCache = new java.util.HashMap<>();
            rebaseLedger = new java.util.LinkedHashMap<>();
        }
        String cacheKey = sprite + "\0" + rect;
        String hit = rebaseCache.get(cacheKey);
        if (hit != null) {
            if (!hit.isEmpty()) {
                recordRebaseRow("use", sprite, rect, hit);
            }
            return hit.isEmpty() ? null : hit;
        }
        // The tile-providing ref and bytes: captured tiles resolve on disk,
        // named sprites ride the native alias when the observed atlas
        // carries them (its pixels are authoritative — the hostSprite law).
        String tileSprite = sprite;
        byte[] tileBytes;
        byte[] tileMeta = null;
        String base;
        if (sprite.startsWith("~")) {
            if (!sprite.matches("~[0-9a-f]{16}")) {
                rebaseCache.put(cacheKey, "");
                return null;
            }
            Path png = quadDir.resolve("textures").resolve(sprite.substring(1) + ".png");
            if (!java.nio.file.Files.isRegularFile(png)) {
                rebaseCache.put(cacheKey, "");
                return null; // the honest absence — hostSprite fails the build there
            }
            tileBytes = java.nio.file.Files.readAllBytes(png);
            Path metaFile = png.resolveSibling(sprite.substring(1) + ".png.mcmeta");
            tileMeta = java.nio.file.Files.isRegularFile(metaFile)
                    ? java.nio.file.Files.readAllBytes(metaFile) : null;
            base = sprite.substring(1);
        } else {
            String alias = nativeSpriteAlias(sprite);
            if (alias != null) {
                tileSprite = alias;
                Path png = quadDir.resolve("textures").resolve(alias.substring(1) + ".png");
                if (!java.nio.file.Files.isRegularFile(png)) {
                    rebaseCache.put(cacheKey, "");
                    return null;
                }
                tileBytes = java.nio.file.Files.readAllBytes(png);
                Path metaFile = png.resolveSibling(alias.substring(1) + ".png.mcmeta");
                tileMeta = java.nio.file.Files.isRegularFile(metaFile)
                        ? java.nio.file.Files.readAllBytes(metaFile) : null;
                base = alias.substring(1);
            } else {
                boolean blockPath = !sprite.startsWith("@") && spritePathOf(sprite).startsWith("block/");
                if (!blockPath) {
                    recordRebaseRow("skip", sprite, rect, "item-atlas sprite (the mixing laws ride the named ref)");
                    rebaseCache.put(cacheKey, "");
                    return null;
                }
                // The tint rows key the ORIGINAL named ref — a swap would
                // lose the per-sprite tint (the state-keyed tint's bake also
                // resolves through spritePathPng, so a named ref with a
                // state tint row skips too; the ~hex rows' bake already
                // fails today, so they never hit this guard).
                if ((tintTable != null && !tintTable.isEmpty() && tintTable.get(sprite) != null)
                        || stateTintFor(stateKey, tintTable) != null) {
                    recordRebaseRow("skip", sprite, rect, "tint row keys the named ref");
                    rebaseCache.put(cacheKey, "");
                    return null;
                }
                tileBytes = readPngFromJars(jars, spritePathPng(sprite));
                if (tileBytes == null) {
                    rebaseCache.put(cacheKey, "");
                    return null; // the honest absence — hostSprite's ledger names it
                }
                tileMeta = readPngFromJars(jars, spritePathPng(sprite) + ".mcmeta");
                base = sprite;
            }
        }
        // The animated-shipping lane ships strips (never the frame crop the
        // static rule bakes) — the rebase samples the HOSTED shape, so the
        // lane's sprites skip (the debug lane, default off).
        if (tileMeta != null && Boolean.getBoolean("cim.f2v.animatedTextures")) {
            recordRebaseRow("skip", sprite, rect, "animated shipping lane ships the strip");
            rebaseCache.put(cacheKey, "");
            return null;
        }
        // The hosted shape: the same 14-dr static-frame crop the hosting
        // applies (a strip's frame 0; a plain tile rides as-is). The crop's
        // own warning stays with the hosting call — the rebase crops silent.
        java.awt.image.BufferedImage src = javax.imageio.ImageIO.read(
                new java.io.ByteArrayInputStream(stillFrameCrop(tileSprite, tileBytes, tileMeta, new ArrayList<>())));
        if (src == null) {
            rebaseCache.put(cacheKey, "");
            return null;
        }
        int sw = src.getWidth();
        int sh = src.getHeight();
        int x0 = Math.max(0, Math.min(sw, (int) Math.round(u0 * sw / 16.0)));
        int x1 = Math.max(0, Math.min(sw, (int) Math.round(u1 * sw / 16.0)));
        int y0 = Math.max(0, Math.min(sh, (int) Math.round(v0 * sh / 16.0)));
        int y1 = Math.max(0, Math.min(sh, (int) Math.round(v1 * sh / 16.0)));
        int spanW = Math.max(1, x1 - x0);
        int spanH = Math.max(1, y1 - y0);
        // THE POPULATION LINE (verified on g9778): only the mixed windows
        // ride the rebase; the fully-opaque sub-range windows render live
        // today (the board faces) and keep their refs (the e330 qN-stable
        // numbering law).
        boolean mixed = false;
        scan:
        for (int y = y0; y < y1; y++) {
            for (int x = x0; x < x1; x++) {
                if ((src.getRGB(x, y) >>> 24) != 255) {
                    mixed = true;
                    break scan;
                }
            }
        }
        if (!mixed) {
            rebaseCache.put(cacheKey, "");
            return null;
        }
        // THE 15-E25 VERBATIM CROP: the derived tile = the rect's texels at
        // 1:1 (spanW x spanH, verbatim) — no resample at any level. The e23
        // flight's forensics named the stretch's cost: the derived tile
        // rides the source's own dimensions, so the rewritten full-tile
        // window doubles the texel footprint across the same face (the
        // 16-derived-texel tile sampled where the original rode 8 source
        // texels), the client's mip chain shifts a level, and the averaged
        // bands dim the render (the measured k~0.95 and the raw ae +16% on
        // the tank-window class; the band fingerprint = 16/16 rows and cols
        // carrying adjacent-equal texels in the flight's own derived tile).
        // The verbatim crop restores the original footprint at the face AND
        // at the sheet raster; the full-tile window's SpriteContents
        // short-circuit keys on the window's numeric range, not the tile's
        // dims — the e21 live law unchanged.
        //
        // 15-E27 THE PAD LAW (the tile isolation, source-named): the 26.3
        // client's SpriteLoader.stitch derives the WHOLE atlas's mip count
        // from the minimum lowestOneBit / minimum dimension across every
        // sprite — one odd or tiny tile collapses the atlas to mip 0 (the
        // "Texture X with size WxH limits mip level" warn; the flight's own
        // atlas log rides x0). The harness pins mipmapLevels:0 (the 14-e25
        // stitcher-ceiling receipt) so the lane stays equal, but the
        // PRODUCT (a vanilla player's default mipmap 4) rides the collapse
        // today. The fix: every derived tile's dims round UP to 16-multiples
        // (>=16 both dims) — lowestOneBit >= 16 for every derived sprite,
        // the collapse lever dies. The pad region = the CLAMP-TO-EDGE
        // extension of the content's own edge texels (the same law the
        // client's own blit band implements: animate_sprite.vsh samples
        // uv + padding*direction with the clamp sampler — the tile's own
        // edge, never a neighbor), so the mips, when ever enabled, extend
        // the tile's own edge honestly. The row's window rewrites to the
        // CONTENT region (0,0)-(16*spanW/padW, 16*spanH/padH) — the pad
        // texels sit outside every window, render-neutral at mip 0
        // (the texel index law: the atlas width cancels, the content maps
        // 1:1). The digest tag bumped e25 -> e27 (the algorithm change
        // never collides with stale derived tiles).
        int padW = ((spanW + 15) / 16) * 16;
        int padH = ((spanH + 15) / 16) * 16;
        java.awt.image.BufferedImage tile;
        if (padW == spanW && padH == spanH) {
            tile = src.getSubimage(x0, y0, spanW, spanH);
        } else {
            tile = new java.awt.image.BufferedImage(padW, padH, java.awt.image.BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < padH; y++) {
                int sy = Math.min(y, spanH - 1);
                for (int x = 0; x < padW; x++) {
                    int sx = Math.min(x, spanW - 1);
                    tile.setRGB(x, y, src.getRGB(x0 + sx, y0 + sy));
                }
            }
        }
        String hex = F2vPack.sha1Hex((REBASE_TAG + "|" + base + "|" + rect)
                .getBytes(StandardCharsets.UTF_8)).substring(0, 16);
        java.nio.file.Files.write(quadDir.resolve("textures").resolve(hex + ".png"), pngBytes(tile));
        rebaseContentDims.put(hex, new int[]{spanW, padW, spanH, padH});
        String derived = "~" + hex;
        recordRebaseRow("use", sprite, rect, derived);
        rebaseCache.put(cacheKey, derived);
        return derived;
    }

    /** 15-e27: hex -> {spanW, padW, spanH, padH} for every derived tile this build produced. */
    private static final java.util.HashMap<String, int[]> rebaseContentDims = new java.util.HashMap<>();

    /**
     * 15-e27: the derived tile's CONTENT window in the wrapper's 0..16 uv
     * space — the pad region sits outside it. Null for an unknown ref (the
     * caller rides the full-tile legacy law then).
     */
    static double[] rebaseContentWindow(String derivedRef) {
        if (derivedRef == null || !derivedRef.startsWith("~")) {
            return null;
        }
        int[] d = rebaseContentDims.get(derivedRef.substring(1));
        return d == null ? null : new double[]{0.0, 0.0, 16.0 * d[0] / d[1], 16.0 * d[2] / d[3]};
    }

    /** The row's uv window: {uMin, vMin, uMax, vMax}, or null when the columns are unparseable. */
    static double[] quadUvWindow(String[] c) {
        double uMin = Double.MAX_VALUE;
        double uMax = -Double.MAX_VALUE;
        double vMin = Double.MAX_VALUE;
        double vMax = -Double.MAX_VALUE;
        try {
            for (int i = 0; i < 4; i++) {
                int o = 3 + i * 5;
                double u = Double.parseDouble(c[o + 3]);
                double v = Double.parseDouble(c[o + 4]);
                uMin = Math.min(uMin, u);
                uMax = Math.max(uMax, u);
                vMin = Math.min(vMin, v);
                vMax = Math.max(vMax, v);
            }
        } catch (RuntimeException bad) {
            return null;
        }
        if (uMin > uMax || vMin > vMax) {
            return null;
        }
        return new double[]{uMin, vMin, uMax, vMax};
    }

    /** The per-vertex affine uv rewrite: the window maps to (0,0)-(16,16), orientations preserved. */
    static void rewriteQuadUvs(String[] c, double[] win) {
        rewriteQuadUvs(c, win, new double[]{0.0, 0.0, 16.0, 16.0});
    }

    /**
     * The per-vertex affine uv rewrite to an ARBITRARY target window (the
     * 15-e27 content law: the window maps to the derived tile's content
     * region, the pad texels sit outside it), orientations preserved.
     */
    static void rewriteQuadUvs(String[] c, double[] win, double[] target) {
        double su = win[2] - win[0];
        double sv = win[3] - win[1];
        if (su < 1e-6 || sv < 1e-6) {
            return;
        }
        for (int i = 0; i < 4; i++) {
            int o = 3 + i * 5;
            try {
                double u = Double.parseDouble(c[o + 3]);
                double v = Double.parseDouble(c[o + 4]);
                c[o + 3] = Double.toString(target[0] + (u - win[0]) / su * (target[2] - target[0]));
                c[o + 4] = Double.toString(target[1] + (v - win[1]) / sv * (target[3] - target[1]));
            } catch (RuntimeException bad) {
                return; // the row rides unchanged (quadUvWindow already parsed it — defensive only)
            }
        }
    }

    private static void recordRebaseRow(String kind, String sprite, String rect, String target) {
        if (rebaseLedger == null) {
            rebaseLedger = new java.util.LinkedHashMap<>();
        }
        String key = kind + "\t" + sprite + "\t" + rect;
        String[] row = rebaseLedger.get(key);
        if (row == null) {
            rebaseLedger.put(key, new String[]{kind, sprite, rect, target, "1"});
        } else {
            row[4] = String.valueOf(Integer.parseInt(row[4]) + 1);
        }
    }

    /** Snapshot + clear; rows of {kind, sprite, rect, target, uses}, sorted. */
    static java.util.List<String[]> drainRebaseRows() {
        if (rebaseLedger == null) {
            return new ArrayList<>();
        }
        java.util.List<String[]> out = new ArrayList<>(rebaseLedger.values());
        out.sort(java.util.Comparator.comparing((String[] r) -> r[0])
                .thenComparing(r -> r[1]).thenComparing(r -> r[2]));
        rebaseLedger = null;
        return out;
    }

    /** The rebase ledger next to the manifests: the pack-side audit's receipt (use = a derived tile, skip = a named guard). */
    static void writeRebaseLedger(java.util.List<String[]> rows, Path tsv) throws IOException {
        StringBuilder sb = new StringBuilder("# 15-e22 the per-mixed-window-quad full-tile rebase ledger\n"
                + "# kind\tsprite\trect(u0,v0,u1,v1)\ttarget\tuses\n");
        for (String[] r : rows) {
            sb.append(String.join("\t", r)).append('\n');
        }
        Files.createDirectories(tsv.getParent());
        Files.writeString(tsv, sb.toString(), StandardCharsets.UTF_8);
    }

    private static final java.util.regex.Pattern CAPTURED_REF = java.util.regex.Pattern
            .compile(WRAPPER_NS + ":block/items/captured_([0-9a-f]{16})$");

    /**
     * THE PACK-SIDE AUDIT (the e21 verifier chain, "zero sub-range windows
     * containing transparent texels"): every emitted gallery wrapper's rect
     * face riding a RAW captured tile (the captured_ refs — the material
     * aliases and the objcut sheets are their own contracts) must carry a
     * full-tile window, a fully-opaque window, or a derived ref from the
     * ledger's use rows. Every other mixed sub-range window is a named miss
     * ({model, face, ref}) — the report lists them, the flight's verdicts
     * judge them.
     */
    static java.util.List<String[]> auditRebaseCoverage(TreeMap<String, byte[]> entries,
                                                        java.util.List<String[]> rebaseRows) throws IOException {
        java.util.Set<String> derived = new java.util.HashSet<>();
        for (String[] r : rebaseRows) {
            if (r[0].equals("use") && r[3].startsWith("~")) {
                derived.add(WRAPPER_NS + ":block/items/captured_" + r[3].substring(1));
            }
        }
        java.util.List<String[]> misses = new ArrayList<>();
        java.util.Map<String, java.awt.image.BufferedImage> decoded = new java.util.HashMap<>();
        for (var e : entries.entrySet()) {
            String path = e.getKey();
            if (!path.startsWith(WRAPPER_PREFIX) || !path.endsWith(".json")) {
                continue;
            }
            JsonObject model;
            try {
                model = JsonParser.parseString(new String(e.getValue(), StandardCharsets.UTF_8))
                        .getAsJsonObject();
            } catch (RuntimeException bad) {
                continue;
            }
            JsonObject textures = model.has("textures") && model.get("textures").isJsonObject()
                    ? model.getAsJsonObject("textures") : new JsonObject();
            if (!model.has("elements") || !model.get("elements").isJsonArray()) {
                continue;
            }
            String modelFile = path.substring(path.lastIndexOf('/') + 1);
            for (var el : model.getAsJsonArray("elements")) {
                if (!el.isJsonObject()) {
                    continue;
                }
                JsonObject node = el.getAsJsonObject();
                if (!node.has("faces") || !node.get("faces").isJsonObject()) {
                    continue;
                }
                for (var fe : node.getAsJsonObject("faces").entrySet()) {
                    if (!fe.getValue().isJsonObject()) {
                        continue;
                    }
                    JsonObject face = fe.getValue().getAsJsonObject();
                    if (!face.has("uv") || !face.get("uv").isJsonArray() || !face.has("texture")) {
                        continue;
                    }
                    String tex = face.get("texture").getAsString();
                    if (!tex.startsWith("#")) {
                        continue;
                    }
                    String ref = textures.has(tex.substring(1))
                            && textures.get(tex.substring(1)).isJsonPrimitive()
                            ? textures.get(tex.substring(1)).getAsString() : null;
                    if (ref == null) {
                        continue;
                    }
                    var matcher = CAPTURED_REF.matcher(ref);
                    if (!matcher.matches() || derived.contains(ref)) {
                        continue;
                    }
                    var uv = face.getAsJsonArray("uv");
                    if (uv.size() != 4) {
                        continue;
                    }
                    double uA = uv.get(0).getAsDouble();
                    double vA = uv.get(1).getAsDouble();
                    double uB = uv.get(2).getAsDouble();
                    double vB = uv.get(3).getAsDouble();
                    double u0 = Math.min(uA, uB);
                    double u1 = Math.max(uA, uB);
                    double v0 = Math.min(vA, vB);
                    double v1 = Math.max(vA, vB);
                    if (u1 - u0 < 1e-6 || v1 - v0 < 1e-6) {
                        continue;
                    }
                    if (u0 <= 0 && v0 <= 0 && u1 >= 16 && v1 >= 16) {
                        continue;
                    }
                    if (u0 < -1e-6 || v0 < -1e-6 || u1 > 16 + 1e-6 || v1 > 16 + 1e-6) {
                        continue;
                    }
                    String hostedKey = "assets/" + WRAPPER_NS + "/textures/block/items/captured_"
                            + matcher.group(1) + ".png";
                    java.awt.image.BufferedImage tile = decoded.computeIfAbsent(hostedKey, k -> {
                        byte[] bytes = entries.get(k);
                        try {
                            return bytes == null ? null : javax.imageio.ImageIO.read(
                                    new java.io.ByteArrayInputStream(bytes));
                        } catch (IOException bad) {
                            return null;
                        }
                    });
                    if (tile == null) {
                        continue; // the missing-tile class — the hosting's own receipt names it
                    }
                    int tw = tile.getWidth();
                    int th = tile.getHeight();
                    int x0 = Math.max(0, Math.min(tw, (int) Math.round(u0 * tw / 16.0)));
                    int x1 = Math.max(0, Math.min(tw, (int) Math.round(u1 * tw / 16.0)));
                    int y0 = Math.max(0, Math.min(th, (int) Math.round(v0 * th / 16.0)));
                    int y1 = Math.max(0, Math.min(th, (int) Math.round(v1 * th / 16.0)));
                    boolean mixed = false;
                    scan:
                    for (int y = y0; y < y1; y++) {
                        for (int x = x0; x < x1; x++) {
                            if ((tile.getRGB(x, y) >>> 24) != 255) {
                                mixed = true;
                                break scan;
                            }
                        }
                    }
                    if (mixed) {
                        misses.add(new String[]{modelFile, fe.getKey() + " uv[" + uA + "," + vA + "," + uB + "," + vB + "]", ref});
                    }
                }
            }
        }
        return misses;
    }

    /** The derived tiles ride the captured-sprite hosting route — decode straight from the ARGB grid. */
    private static byte[] pngBytes(java.awt.image.BufferedImage img) throws IOException {
        var bytes = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(img, "png", bytes);
        return bytes.toByteArray();
    }

    // ------------------------------------------------------- 14-bq doors --

    /**
     * The five Create sliding doors whose truth rendering the #188 crops
     * measured: an UPPER visible=false cell shows NOTHING (the upper BE's
     * bridgeTicks keep the BER out and getRenderShape hides the static),
     * while ours rode the full static panel at ae 129K–483K.
     */
    private static final java.util.regex.Pattern UPPER_INVISIBLE_DOOR =
            java.util.regex.Pattern.compile(
                    "create:(brass|copper|andesite|framed_glass|train)_door"
                            + "\\[.*half=upper.*visible=false.*\\]");

    /**
     * The settled slide of a lower visible=false open=true REGULAR door
     * (brass/framed_glass/train — the non-folding BER branch): the CLOSED
     * panel translated value²·13/16 along movementDirection + value2/32
     * along facing, in MODEL units (1/16 block). Copper/andesite fold
     * instead (the 91° panel rotation) — not a translation, untouched here.
     *
     * @return {dx, dz} in model units, or null when the state is not a
     *         slid lower door.
     */
    private static double[] slideDoorOffset(String state) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(
                "create:(brass|framed_glass|train)_door\\[([^\\]]*)\\]").matcher(state);
        if (!m.matches()) {
            return null;
        }
        String props = m.group(2);
        // 14-ck: both halves ride the same slide (the BER anchors both
        // DoubleBlockHalf halves at the cell) — the half check is gone.
        if (!props.contains("visible=false") || !props.contains("open=true")) {
            return null;
        }
        java.util.regex.Matcher fm = java.util.regex.Pattern.compile("facing=(\\w+)")
                .matcher(props);
        java.util.regex.Matcher hm = java.util.regex.Pattern.compile("hinge=(\\w+)")
                .matcher(props);
        if (!fm.find() || !hm.find()) {
            return null;
        }
        // movementDirection = facing.clockWise, opposite when hinge=left
        int fx, fz; // facing vector in model units
        switch (fm.group(1)) {
            case "north" -> { fx = 0; fz = -1; }
            case "south" -> { fx = 0; fz = 1; }
            case "east" -> { fx = 1; fz = 0; }
            case "west" -> { fx = -1; fz = 0; }
            default -> { return null; }
        }
        int mvx, mvz;
        switch (fm.group(1)) {
            case "north" -> { mvx = 1; mvz = 0; }   // north.clockWise = east
            case "east" -> { mvx = 0; mvz = 1; }    // east.clockWise = south
            case "south" -> { mvx = -1; mvz = 0; }  // south.clockWise = west
            default -> { mvx = 0; mvz = -1; }       // west.clockWise = north
        }
        if (hm.group(1).equals("left")) {
            mvx = -mvx;
            mvz = -mvz;
        }
        // value=1 settled: 13/16 block along movement + 1/32 along facing
        return new double[]{mvx * 13.0 + fx * 0.5, mvz * 13.0 + fz * 0.5};
    }

    /** A composite that joins the wall as an intentionally blank cell. */
    private static String synthesizeEmptyComposite(int idx, TreeMap<String, byte[]> entries) {
        JsonObject wrapper = new JsonObject();
        wrapper.addProperty("parent", "minecraft:block/block");
        wrapper.addProperty("render_type", "minecraft:cutout");
        // 14-bv: the cutout render type — the composites inherit the block/block
        // SOLID layer where the transparent PNG pixels render their RGB (the
        // framed-glass panes, the window glass, the scaffold and DT-leaf holes
        // all measured BLACK panes at ae 60K-693K); the cutout discards the
        // alpha<0.1 pixels and the see-through classes render the wall behind
        wrapper.add("textures", new JsonObject());
        wrapper.add("elements", new JsonArray());
        recordScale(WRAPPER_REF_PREFIX + idx, 1.0);
        entries.put(WRAPPER_PREFIX + idx + ".json", wrapper.toString()
                .getBytes(StandardCharsets.UTF_8));
        return WRAPPER_REF_PREFIX + idx;
    }

    /** Shifts every element of an emitted composite by {@code off} = {dx, dz}. */
    private static void translateCompositeElements(String ref, double[] off,
                                                   TreeMap<String, byte[]> entries) {
        String ns, rest;
        String[] parts = ref.split(":", 2);
        if (parts.length != 2) {
            return;
        }
        ns = parts[0];
        rest = parts[1];
        String file = "assets/" + ns + "/models/" + rest + ".json";
        byte[] raw = entries.get(file);
        if (raw == null) {
            return;
        }
        JsonObject model = com.google.gson.JsonParser.parseString(new String(raw,
                StandardCharsets.UTF_8)).getAsJsonObject();
        if (!model.has("elements")) {
            return;
        }
        for (JsonElement el : model.getAsJsonArray("elements")) {
            JsonObject e = el.getAsJsonObject();
            if (!e.has("from") || !e.has("to")) {
                continue;
            }
            e.add("from", shiftVec(e.getAsJsonArray("from"), off));
            e.add("to", shiftVec(e.getAsJsonArray("to"), off));
        }
        entries.put(file, model.toString().getBytes(StandardCharsets.UTF_8));
    }

    private static JsonArray shiftVec(JsonArray v, double[] off) {
        JsonArray out = new JsonArray();
        out.add(v.get(0).getAsDouble() + off[0]);
        out.add(v.get(1).getAsDouble());
        out.add(v.get(2).getAsDouble() + off[1]);
        return out;
    }

    // ---- 14-e61 THE PAGE-COMPOSITE SYNTHESIS --------------------------------------
    //
    // THE CONTEXT-BLEED REPAIR (the e58e pixel forensics + the e58f options
    // analysis + the e60 design): the truth's per-cell crops are the crops of
    // ONE full-page native render — the whole wall with depth, the pocket
    // interiors, the neighbour continuation, the shadow gradients. The ours
    // side spawns ONE DISPLAY PER CELL, so every crop's background is the flat
    // sky-bright backdrop instead of the wall context. THE FIX = one display
    // per (page, light group) carrying the page's ENTIRE cell set: the union
    // of the per-cell composites at their real wall offsets. The crops are cut
    // from THAT image with the UNCHANGED join, and the projection matches the
    // truth's by construction.
    //
    // THE MECHANISM: this synthesis reuses the per-cell wrapper models ALREADY
    // emitted by {@link #synthesizeComposite} (their bakes — the 14-cz shades,
    // the tint/CT/emissive state-keyed routes, the 14-bs face tiles — already
    // ran at the per-cell build, so the page model carries them verbatim and
    // NO state-keyed pass re-runs here: the per-cell-prefixed keys would never
    // match the state-keyed tables). Each cell's elements are unscaled from
    // that cell's own normalize factor ({@link #modelScale}), renamed with a
    // per-cell texture prefix, shifted by (dx, dy, dz) model units into the
    // page frame, and merged. The merged page model normalizes ONCE (the
    // 176x112-unit full page lands at scale 8) and the compensating factor
    // rides the existing MODEL_SCALE contract ({@link #recordScale} -> the
    // item definition's transformation).

    /** First auto-assigned custom_model_data float for PAGE composite rows
     *  (above the gallery 100000+ and the fluid 400000+ spaces). */
    public static final float PAGE_CMD_BASE = 900_000.0f;

    /** Namespace + dir the page-composite models emit under. */
    static final String PAGE_NS = "c-imagine";
    static final String PAGE_PREFIX = "assets/" + PAGE_NS + "/models/gallerypage/pg";
    static final String PAGE_REF_PREFIX = PAGE_NS + ":gallerypage/pg";

    /**
     * One cell of a page composite: the per-cell wrapper model ref (the
     * {@code Resolved.modelRef()} the pick law chose — extras included),
     * the unique per-cell texture-prefix key, and the cell offset from the
     * page anchor IN MODEL UNITS (16 per block, measured net-identity: the
     * PI yaw compensation cancels, so model units map 1:1 onto world
     * offsets — the same convention {@link #translateCompositeElements}
     * rides with the door slides).
     */
    public record PageCellSpec(String key, String modelRef, double dx, double dy, double dz,
                               double scale) {
        /** The k=1 convenience for the plain composites (the selftests). */
        public PageCellSpec(String key, String modelRef, double dx, double dy, double dz) {
            this(key, modelRef, dx, dy, dz, 1.0);
        }
    }

    /** The synthesis receipt: the model ref + the merged element count (the
     *  14-e60b element-budget probe — measured and logged per page group). */
    public record PageSynth(String ref, int elements) {
    }

    /**
     * Merge the page's per-cell composites into ONE page model. Cells whose
     * wrapper is missing or carries no elements are skipped with a warning
     * (the honest hole — the same receipt the per-cell path logs). Returns
     * null only when NO cell contributed.
     */
    public static PageSynth synthesizePageComposite(List<PageCellSpec> cells,
                                                    int idx,
                                                    TreeMap<String, byte[]> entries,
                                                    List<String> warnings) {
        JsonArray mergedElements = new JsonArray();
        Map<String, String> textures = new TreeMap<>();
        int cellNo = 0;
        for (PageCellSpec c : cells) {
            JsonObject model = loadEmittedModel(c.modelRef(), entries);
            if (model == null || !model.has("elements")
                    || model.getAsJsonArray("elements").size() == 0) {
                warnings.add("gallerypage: cell wrapper missing or empty: "
                        + c.modelRef() + " (cell " + c.key() + ")");
                cellNo++;
                continue;
            }
            String prefix = c.key() + "_";
            for (Map.Entry<String, String> t : extractWrapperTextures(model).entrySet()) {
                textures.put(prefix + t.getKey(), t.getValue());
            }
            JsonArray els = model.getAsJsonArray("elements").deepCopy();
            // 14-e67: the k rides THE SPEC — the overlay JVM's MODEL_SCALE
            // map is empty (it never ran the build), the served paper.json's
            // per-entry matrix is the only k table that exists there, and
            // the caller parses it into the specs (the 500 run receipted the
            // k>1 wrappers merged unscaled: the door/window cells with
            // normalize factors 2-4 landed at quarter positions, 37 reds).
            double kc = c.scale();
            if (kc != 1) {
                // the per-cell normalize shrank this wrapper: restore true
                // model units (the center-8 inverse of normalizeCompositeBounds)
                // BEFORE the page shift, so every cell sits in one frame
                unscaleElementCoords(els, kc);
            }
            els = shiftElementsXYZ(els, c.dx(), c.dy(), c.dz());
            for (JsonElement el : els) {
                JsonObject e = inflateDegenerate(el.getAsJsonObject());
                mergedElements.add(renameTextureRefs(e, prefix,
                        extractWrapperTextures(model).keySet()));
            }
            cellNo++;
        }
        if (mergedElements.size() == 0) {
            return null;
        }
        double displayScale = normalizeCompositeBounds(mergedElements);
        JsonObject wrapper = new JsonObject();
        wrapper.addProperty("parent", "minecraft:block/block");
        wrapper.addProperty("render_type", "minecraft:cutout");
        JsonObject texObj = new JsonObject();
        for (Map.Entry<String, String> t : textures.entrySet()) {
            texObj.addProperty(t.getKey(), t.getValue());
        }
        wrapper.add("textures", texObj);
        wrapper.add("elements", mergedElements);
        recordScale(PAGE_REF_PREFIX + idx, displayScale);
        entries.put(PAGE_PREFIX + idx + ".json", wrapper.toString()
                .getBytes(StandardCharsets.UTF_8));
        return new PageSynth(PAGE_REF_PREFIX + idx, mergedElements.size());
    }

    /** Load one already-emitted wrapper model ({@code ns:path}) from the
     *  pack's entry tree, or null when absent. */
    private static JsonObject loadEmittedModel(String ref, TreeMap<String, byte[]> entries) {
        int colon = ref.indexOf(':');
        if (colon <= 0) {
            return null;
        }
        String file = "assets/" + ref.substring(0, colon) + "/models/"
                + ref.substring(colon + 1) + ".json";
        byte[] raw = entries.get(file);
        if (raw == null) {
            return null;
        }
        try {
            return com.google.gson.JsonParser.parseString(
                    new String(raw, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (Exception bad) {
            return null;
        }
    }

    /** The wrapper's texture map (the synthesized composites always carry one). */
    private static Map<String, String> extractWrapperTextures(JsonObject model) {
        Map<String, String> out = new TreeMap<>();
        if (model.has("textures") && model.get("textures").isJsonObject()) {
            for (Map.Entry<String, JsonElement> e : model.getAsJsonObject("textures").entrySet()) {
                out.put(e.getKey(), e.getValue().getAsString());
            }
        }
        return out;
    }

    /**
     * Shift every element by (dx, dy, dz) model units: the from/to boxes AND
     * the rotation origins (a shifted origin keeps the baked rotation's
     * pivot glued to its element — the same contract translateCompositeElements'
     * box-only shift satisfies trivially because the slides never carry a
     * rotation origin).
     */
    private static JsonArray shiftElementsXYZ(JsonArray elements, double dx, double dy, double dz) {
        JsonArray out = new JsonArray(elements.size());
        for (JsonElement el : elements) {
            JsonObject e = el.getAsJsonObject().deepCopy();
            if (e.has("from")) {
                e.add("from", shiftVecXYZ(e.getAsJsonArray("from"), dx, dy, dz));
            }
            if (e.has("to")) {
                e.add("to", shiftVecXYZ(e.getAsJsonArray("to"), dx, dy, dz));
            }
            if (e.has("rotation") && e.getAsJsonObject("rotation").has("origin")) {
                JsonObject rot = e.getAsJsonObject("rotation").deepCopy();
                rot.add("origin", shiftVecXYZ(rot.getAsJsonArray("origin"), dx, dy, dz));
                e.add("rotation", rot);
            }
            out.add(e);
        }
        return out;
    }

    private static JsonArray shiftVecXYZ(JsonArray v, double dx, double dy, double dz) {
        JsonArray out = new JsonArray();
        out.add(v.get(0).getAsDouble() + dx);
        out.add(v.get(1).getAsDouble() + dy);
        out.add(v.get(2).getAsDouble() + dz);
        return out;
    }

    /**
     * The inverse of {@link #normalizeCompositeBounds}' coordinate encoding
     * (c -> 8 + (c - 8) * k): restore the true model units a shrunken wrapper
     * stored. Implicit UVs are unaffected — the per-cell normalize
     * materialized them BEFORE scaling, and UVs live in texture space.
     */
    private static void unscaleElementCoords(JsonArray elements, double k) {
        for (JsonElement el : elements) {
            JsonObject e = el.getAsJsonObject();
            List<JsonArray> positions = new ArrayList<>();
            if (e.has("from")) {
                positions.add(e.getAsJsonArray("from"));
            }
            if (e.has("to")) {
                positions.add(e.getAsJsonArray("to"));
            }
            if (e.has("rotation") && e.getAsJsonObject("rotation").has("origin")) {
                positions.add(e.getAsJsonObject("rotation").getAsJsonArray("origin"));
            }
            for (JsonArray position : positions) {
                for (int axis = 0; axis < 3; axis++) {
                    double c = position.get(axis).getAsDouble();
                    position.set(axis, new com.google.gson.JsonPrimitive(8 + (c - 8) * k));
                }
            }
        }
    }

    /**
     * The near-miss sampling classes — the sprites whose face windows bake
     * into exact-pixel objcut tiles (14-bs doors, 14-cb the ae2 chiseled
     * quartz: the highest-spatial-frequency texture in the gallery, the only
     * family where the minified wall sampling blurred the carved lines into
     * ae ~60-66K across the stairs/walls cells while every low-frequency
     * neighbour stayed green).
     */
    private static final java.util.regex.Pattern DOOR_SPRITE =
            java.util.regex.Pattern.compile(
                    "create:block/(brass|copper|andesite|framed_glass|train)_door_.*"
                    + "|ae2:block/chiseled_quartz.*");

    /**
     * 14-bs: bake every door-sprite face window into an exact-pixel objcut
     * tile. The near-miss door cells (55 at ae 63K–151K, shift [0,0], luma
     * ~1) sample the direct sprites through each leg's atlas; the atlas
     * layouts and mip chains differ (1.21.1 vs 26.3) and the minified wall
     * sampling blends neighbours differently. With the face sampling ITS OWN
     * pixels 1:1 from a guttered sheet tile, the atlas layout stops
     * mattering. Mirrored windows keep their orientation (the linear uv
     * remap preserves the corner order); the per-face vertex rotation is
     * untouched (it composes linearly with the remap).
     */
    private static void bakeFaceTiles(JsonArray elements, Map<String, String> textures,
                                      List<Path> jars, TreeMap<String, byte[]> entries,
                                      List<String> warnings) {
        int bakeNo = 0;
        for (JsonElement elE : elements) {
            JsonObject el = elE.getAsJsonObject();
            if (!el.has("faces")) {
                continue;
            }
            JsonObject faces = el.getAsJsonObject("faces");
            for (Map.Entry<String, JsonElement> fe : faces.entrySet()) {
                JsonObject face = fe.getValue().getAsJsonObject();
                if (!face.has("texture") || !face.has("uv")) {
                    continue;
                }
                String texKey = face.get("texture").getAsString();
                String mapKey = texKey.startsWith("#") ? texKey.substring(1) : texKey;
                String sprite = textures.get(mapKey);
                if (sprite == null || !DOOR_SPRITE.matcher(sprite).matches()) {
                    continue;
                }
                JsonArray uvA = face.getAsJsonArray("uv");
                double u0 = uvA.get(0).getAsDouble();
                double v0 = uvA.get(1).getAsDouble();
                double u1 = uvA.get(2).getAsDouble();
                double v1 = uvA.get(3).getAsDouble();
                double spanU = Math.abs(u1 - u0);
                double spanV = Math.abs(v1 - v0);
                if (spanU < 0.01 || spanV < 0.01) {
                    continue;
                }
                byte[] png = entries.get(spritePathPng(sprite));
                if (png == null) {
                    try {
                        png = readPngFromJars(jars, spritePathPng(sprite));
                    } catch (IOException e) {
                        png = null;
                    }
                }
                if (png == null) {
                    warnings.add("14-bs: door sprite missing: " + sprite);
                    continue;
                }
                java.awt.image.BufferedImage src;
                try {
                    src = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(png));
                } catch (IOException e) {
                    warnings.add("14-bs: door sprite unreadable: " + sprite);
                    continue;
                }
                if (src == null) {
                    continue;
                }
                int w = src.getWidth();
                int h = src.getHeight();
                int px = (int) Math.round(Math.min(u0, u1) / 16.0 * w);
                int py = (int) Math.round(Math.min(v0, v1) / 16.0 * h);
                int pw = Math.max(1, (int) Math.round(spanU / 16.0 * w));
                int ph = Math.max(1, (int) Math.round(spanV / 16.0 * h));
                px = Math.max(0, Math.min(w - 1, px));
                py = Math.max(0, Math.min(h - 1, py));
                pw = Math.max(1, Math.min(w - px, pw));
                ph = Math.max(1, Math.min(h - py, ph));
                int[] at = ObjMesh.placeExactTile(src.getSubimage(px, py, pw, ph));
                String key = "b" + (bakeNo++);
                textures.put(key, WRAPPER_NS + ":block/objcut/sheet" + at[0]);
                face.addProperty("texture", "#" + key);
                // A sheet sprite contains many tiles. Sample only this
                // allocation, preserving each source axis's orientation.
                JsonArray nuv = new JsonArray();
                nuv.add(ObjMesh.sheetUv(at[1] + (u0 > u1 ? pw : 0)));
                nuv.add(ObjMesh.sheetUv(at[2] + (v0 > v1 ? ph : 0)));
                nuv.add(ObjMesh.sheetUv(at[1] + (u1 > u0 ? pw : 0)));
                nuv.add(ObjMesh.sheetUv(at[2] + (v1 > v0 ? ph : 0)));
                face.add("uv", nuv);
            }
        }
    }

    /**
     * A cell's model from the quads the real client baked for it: connected
     * textures, neighbour-aware meshes and culled see-through faces arrive
     * already resolved, whichever mod produced them.
     */
    private static String synthesizeQuadComposite(List<Path> jars, String hash, String stateKey, int idx,
                                                  TreeMap<String, byte[]> entries,
                                                  List<String> warnings,
                                                  Map<String, double[]> tintTable) throws IOException {
        return synthesizeQuadModel(jars, hash, WRAPPER_PREFIX + idx + ".json", WRAPPER_REF_PREFIX + idx,
                entries, warnings, true, tintTable, stateKey, 0);
    }

    /** Light-group selectors for the 14-cy captured-light split. */
    static final int LIGHT_ALL = 0;
    static final int LIGHT_SCENE_LIT = 1;
    static final int LIGHT_FULLBRIGHT = 2;

    /** The item's mesh from the real ItemRenderer, when the dump captured one. */
    /** 14-e313 THE PER-ITEM TEXTURE-SIBLING ROUTE: the tint rows now reach
     *  the item quad wrappers through the SAME state-keyed bake the block
     *  channel rides — {@code stateKey = the item id}, the table = the
     *  visual-tints-items.tsv rows. Every texture of the item's captured
     *  mesh re-hosts at {@code ..._cimtint_s<hash(itemId)>} (one multiply
     *  per pixel, the raw sprite keeps serving every untinted consumer).
     *  The e310/#670 pair measured the def-node route dead BOTH ways (the
     *  payload absent #669, the payload shipped and the render byte-identical
     *  #670) — the client ignores node tints on both node forms; the bake =
     *  the e23 guaranteed route (the wall lane's light rows measure green
     *  on it since 14-e23). Absent row for the item = the bare table =
     *  byte-identical output (the e61 law). The pre-registered falsifier:
     *  the scalar slots' ratio -> 1.0 IF the x0.988 scalar is a texture-space
     *  multiply; the same zero-movement receipt = the scalar rides the
     *  client's own lightmap math (not a texture color) and the route closes
     *  too — the inv residual demotes to the client-law class, report-only. */
    static String synthesizeItemQuads(List<Path> jars, String itemId, int itemNo,
                                      TreeMap<String, byte[]> entries,
                                      List<String> warnings,
                                      Map<String, double[]> itemTints) throws IOException {
        String hash = itemQuads().get(itemId);
        if (hash == null) {
            return null;
        }
        return synthesizeQuadModel(jars, hash, "assets/" + WRAPPER_NS + "/models/items/i" + itemNo + ".json",
                WRAPPER_NS + ":items/i" + itemNo, entries, warnings, false,
                itemTints, itemId,
                LIGHT_ALL, null, Map.of(), itemGuiDisplay(jars, itemId, warnings),
                itemGuiLight(jars, itemId, warnings));
    }

    static String synthesizeItemQuads(List<Path> jars, String itemId, int itemNo,
                                      TreeMap<String, byte[]> entries,
                                      List<String> warnings) throws IOException {
        return synthesizeItemQuads(jars, itemId, itemNo, entries, warnings, Map.of());
    }

    /** The chain-resolved {@code display.gui} for one modded item id (the
     *  14-e299 quad-path plumbing): the item model's location candidates
     *  (models/item/<path>, then models/<path>), each resolved through the
     *  chain walk. Null = no chain display (the identity fallback).
     *
     *  <p>14-e320 THE DISPLAY-WITHOUT-ELEMENTS CLASS (the BEWLR items): the
     *  old walk required {@code elements > 0} at some chain level before it
     *  returned the display — the guard assumed geometry proves the model
     *  file exists. The measured jar receipts (Mekanism 10.7.19.85,
     *  sophisticatedbackpacks 3.26.20.2244, supplementaries 4.0.2) break
     *  that assumption: the BEWLR class carries its GUI pose in the json
     *  chain while the GEOMETRY lives in the custom renderer the vanilla
     *  item model never sees — the energy cube's {@code builtin/entity}
     *  parent with its own display.gui [30,315,0] x 0.625, the transmitter
     *  family's {@code block/transmitter/large/large} [30,225,0] x 1, the
     *  flag family's [30,30,0] x 0.625 over gui_light=front, the backpack
     *  family's [30,225,0] x 0.9 translation [0,1.25,0]. All of them
     *  resolved elements=null and the guard dropped the display -> the
     *  #302 identity drew the captured model-space mesh FLAT while the
     *  truth inventory renders the BEWLR geometry through the chain's gui
     *  display = the isometric pose (the #674 inv census: ~60 of the 94
     *  non-toast red slots — every mekanism transmitter/cube/tank/gear
     *  row, all six sbp backpack colors, all sixteen supp flag colors,
     *  blackboard, cage). The fix = the itemGuiLight existence-probe
     *  pattern: test the candidate FILE first (the graph resolver never
     *  returns null on a missing chain — the walk breaks into the empty
     *  graph with the side default), then return the resolved graph's
     *  display regardless of elements. Null stays ONLY for the chains with
     *  no display block anywhere (the flat classes — byte-identical), the
     *  elements-bearing chains resolve exactly what they resolved before
     *  (the composite path's own law since 14-e299). The wall lanes ride
     *  the block callers that pass null and stay byte-identical by
     *  construction; the item PAGE renders ride the FIXED context the gui
     *  block never touches. */
    static JsonObject itemGuiDisplay(List<Path> jars, String moddedId,
                                     List<String> warnings) throws IOException {
        int colon = moddedId.indexOf(':');
        if (colon <= 0) {
            return null;
        }
        String ns = moddedId.substring(0, colon);
        String path = moddedId.substring(colon + 1);
        String[] candidates = {ns + ":item/" + path, ns + ":" + path};
        for (String cand : candidates) {
            int hc = cand.indexOf(':');
            String cns = cand.substring(0, hc);
            String cpath = cand.substring(hc + 1);
            // THE EXISTENCE PROBE (the itemGuiLight pattern): the graph
            // resolver NEVER returns null on a missing chain, so the
            // "no resolvable chain = today's identity" contract is kept by
            // testing the candidate files directly and resolving only the
            // first one that exists.
            if (readJsonFromJars(jars, "assets/" + cns + "/models/" + cpath + ".json") == null) {
                continue;
            }
            ModelGraph mg = resolveModelGraph(jars, cand, warnings);
            if (mg != null) {
                return mg.guiDisplay();
            }
        }
        return null;
    }

    /** The chain-resolved {@code gui_light} for one modded item id (the
     *  14-e303 quad-path fix): the same candidate walk itemGuiDisplay
     *  carries, returning the graph's chain-resolved light. Null = no
     *  resolvable chain (the wrapper keeps the block/block side default —
     *  today's behavior byte-for-byte). The measured lever: vanilla 26.3
     *  item/generated carries "gui_light": "front" while block/block
     *  carries "side" — the quad wrappers inherited side for EVERY item,
     *  and the flat sprites measured a UNIFORM truth/ours x1.92 (the
     *  masked-median ratio, MAD 0.004-0.011) in the GUI while GREEN on the
     *  wall lane (the 11 bop items ae 16-56k; the same wrapper, the same
     *  textures — the only difference is the GUI lighting). The composite
     *  path has emitted the same chain law since 14-e301. */
    static String itemGuiLight(List<Path> jars, String moddedId,
                               List<String> warnings) throws IOException {
        int colon = moddedId.indexOf(':');
        if (colon <= 0) {
            return null;
        }
        String ns = moddedId.substring(0, colon);
        String path = moddedId.substring(colon + 1);
        String[] candidates = {ns + ":item/" + path, ns + ":" + path};
        // An explicit existence probe first: the graph resolver NEVER returns
        // null on a missing chain (the walk breaks and returns the empty
        // graph with the "side" deserializer default), so the "no resolvable
        // chain = today's inheritance, byte-identical" contract is kept by
        // testing the candidate files directly and resolving only the first
        // one that exists.
        for (String cand : candidates) {
            int hc = cand.indexOf(':');
            String cns = cand.substring(0, hc);
            String cpath = cand.substring(hc + 1);
            if (readJsonFromJars(jars, "assets/" + cns + "/models/" + cpath + ".json") == null) {
                continue;
            }
            ModelGraph mg = resolveModelGraph(jars, cand, warnings);
            if (mg != null) {
                return mg.guiLight();
            }
        }
        return null;
    }

    private static Map<String, String> itemQuadMap;

    private static Map<String, String> itemQuads() throws IOException {
        if (itemQuadMap == null) {
            itemQuadMap = new java.util.HashMap<>();
            Path file = quadDir == null ? null : quadDir.resolve("items.tsv");
            if (file != null && java.nio.file.Files.isRegularFile(file)) {
                for (String line : java.nio.file.Files.readAllLines(file, StandardCharsets.UTF_8)) {
                    String[] c = line.split("\\t");
                    if (c.length == 2) {
                        itemQuadMap.put(c[0], c[1]);
                    }
                }
            }
        }
        return itemQuadMap;
    }

    /**
     * 15-e39 THE BOTH-SIDES ZERO-PLANE REPLAY — THE WINDING-SIDE LAW'S OWN
     * FIX (the e37 law, the p1018 battery leg's pre-registered route).
     * THE MESH FACTS (the dig + the winding table, the real #728 mesh at
     * the walk's own vantage): every captured quad replays as ONE
     * south-faced zero-depth element Euler-rotated into (ex, ey, n) — the
     * rotated face's world normal = the captured winding's Newell normal
     * ({@link ObjMesh} element()); the client culls the face's back, so a
     * row renders only from its winding side; the funnel's slot planes
     * ride 13/19 away-windings (the thin mouths 8/8 — the recorder's
     * canonical order lost the BER's draw-side; the truth's own BER
     * rendered both-sided). THE LAW: the scope's interior perpendicular
     * rows ride TWICE — the row verbatim (its own winding) + the flipped
     * copy (the vertex GROUPS swapped whole: v3,v2,v1,v0 with every
     * column riding its vertex — the Newell normal flips sign, the
     * position set byte-equal); the z-const rows and the boundary planes
     * ride verbatim (the proven-live classes); the sprite/material/shade/
     * alpha/light columns byte-copied. ZERO geometry change — no parallax,
     * no new silhouette, no clamp; the single-pass semantics hold (the
     * transform consumes the CAPTURED mesh once; the flipped copies' own
     * normals are the mirror, a re-pass would flip them back). THE
     * RECEIPT rides the pack-build warnings (the 14-e162 provenance
     * contract): one named line per touched mesh, never silent. THE
     * BATTERY'S PRE-REGISTRATION (the fixed p1018 read, the 48868857751
     * flight): opening_dark 1666 / stable 5570 = the boxzero-level
     * restore with NO geometry. THE JUDGE (the 64cb17e7 flight's
     * receipt): the replay fired (112 states, flipped 10-22 rows each)
     * and read NEUTRAL — the anchor 88372 byte-equal, the family's 26
     * rows back from the slab-live's 27, the residual 1682 standing; the
     * zero-only flips the tube plates occlude. 15-e40 THE SCOPE WIDENS
     * to the thin family ({@link #DEPLANE_THIN_DIM}): the mouths' 8/8
     * away-windings are the dominant dying class their min-dim keeps out
     * of the zero-only selector. THE MATCH JUDGE still rides: the next
     * flight's anchor + the family's rows.
     */
    static List<String> bothSideZeroPlanes(String stateKey, List<String> rows, List<String> warnings) {
        // the mesh's own bounding box (the interior law's frame — the
        // same selector the boxify law rides)
        double[] bbox = null;
        for (String line : rows) {
            String[] c = line.split("\t", -1);
            if (c.length < 23) {
                continue;
            }
            try {
                for (int i = 0; i < 4; i++) {
                    double x = Double.parseDouble(c[3 + i * 5]);
                    double y = Double.parseDouble(c[4 + i * 5]);
                    double z = Double.parseDouble(c[5 + i * 5]);
                    if (bbox == null) {
                        bbox = new double[]{x, x, y, y, z, z};
                    } else {
                        bbox[0] = Math.min(bbox[0], x);
                        bbox[1] = Math.max(bbox[1], x);
                        bbox[2] = Math.min(bbox[2], y);
                        bbox[3] = Math.max(bbox[3], y);
                        bbox[4] = Math.min(bbox[4], z);
                        bbox[5] = Math.max(bbox[5], z);
                    }
                }
            } catch (NumberFormatException bad) {
                // a non-numeric row rides untouched
            }
        }
        List<String> out = new ArrayList<>(rows.size());
        int flipped = 0;
        for (String line : rows) {
            String[] c = line.split("\t", -1);
            if (c.length < 23) {
                out.add(line);
                continue;
            }
            double[][] vs = new double[4][3];
            boolean numeric = true;
            for (int i = 0; i < 4 && numeric; i++) {
                try {
                    vs[i][0] = Double.parseDouble(c[3 + i * 5]);
                    vs[i][1] = Double.parseDouble(c[4 + i * 5]);
                    vs[i][2] = Double.parseDouble(c[5 + i * 5]);
                } catch (NumberFormatException bad) {
                    numeric = false;
                }
            }
            double[] span = new double[3];
            if (numeric) {
                for (int k = 0; k < 3; k++) {
                    double lo = vs[0][k], hi = vs[0][k];
                    for (int i = 1; i < 4; i++) {
                        lo = Math.min(lo, vs[i][k]);
                        hi = Math.max(hi, vs[i][k]);
                    }
                    span[k] = hi - lo;
                }
            }
            int k = span[0] <= span[1] ? 0 : 1;
            double lo = vs[0][k], hi = vs[0][k];
            for (int i = 1; i < 4; i++) {
                lo = Math.min(lo, vs[i][k]);
                hi = Math.max(hi, vs[i][k]);
            }
            boolean boundary = bbox == null
                    || lo <= bbox[k * 2] + 1e-9 || hi >= bbox[k * 2 + 1] - 1e-9;
            if (!numeric || Math.min(span[0], Math.min(span[1], span[2])) >= DEPLANE_THIN_DIM
                    || boundary
                    || (span[2] <= span[0] && span[2] <= span[1])) {
                out.add(line);
                continue;
            }
            // THE BOTH-SIDE REPLAY: the row verbatim + the flipped copy
            // (the vertex groups swapped whole, every column rides its
            // vertex — the Newell normal flips, the position set stays)
            out.add(line);
            String[] r = c.clone();
            for (int i = 0; i < 4; i++) {
                int src = 3 + (3 - i) * 5;
                int dst = 3 + i * 5;
                for (int col = 0; col < 5; col++) {
                    r[dst + col] = c[src + col];
                }
            }
            out.add(String.join("\t", r));
            flipped++;
        }
        if (flipped > 0 && warnings != null) {
            warnings.add("deplane-both " + stateKey + ": interior perpendicular planes ride both sides ("
                    + rows.size() + " rows -> " + out.size() + ", flipped " + flipped + ")");
        }
        return out;
    }

    /**
     * 15-e72 THE ITEM-CHANNEL BOTHSIDES PORT — the item-sprite-dig-e65.json
     * next-legs pre-registration's own battery leg, the e39/e40 machinery's
     * item-channel port (the same replay law the block channel receipted).
     * THE LEG'S DEFINITION (the e65 pre-registration's own words): the
     * both-sides winding replay A/B'd on its own flight, the ae judge per
     * the ladder's own law — the walls' cull-side question dies or the law
     * lands. THE STANDING (the e66 winding-side identity receipt + the
     * e70/e71 law): the e66 dig closed the cull-side question BY THE SOURCE
     * READING (the truth renders the same mesh through the same route with
     * the same windings — the away-winding walls die in BOTH renders, the
     * predicted delta 0) and the e71 boundary-content dig verified the cull
     * identity at the RENDER level ("the wall STRUCTURE rides on both
     * stacks") — so this port rides ONLY AS THE NULL CONTROL: the gate
     * ({@link #ITEM_BOTHSIDES_LIVE}) stays OFF and flips ON only on the
     * port's own A/B flight, the day a route lands (the e66 law: "the
     * bothsides port rides ONLY as the null control if the battery flies").
     * THE SCOPE LAW: the battery's measured class ONLY — the four p8 item
     * reds ({@link #ITEM_BOTHSIDES_CLASS}, the e65 dig's own CELLS); the
     * item channel's other meshes ride verbatim (the funnel-family scope
     * precedent: the battery's measured anchor class only, the ladder
     * widens BY RECEIPT; the iprobe staging's own ids stay outside the set —
     * the probe ctl arm's byte-identity control survives untouched).
     * THE REPLAY: {@link #bothSideZeroPlanes}'s own selector and row algebra
     * ride verbatim (the interior perpendicular rows — min span under
     * {@link #DEPLANE_THIN_DIM}, thin axis x/y — ride TWICE: the row
     * verbatim + the flipped copy, the vertex groups swapped whole, every
     * column rides its vertex, the Newell normal flips, the position set
     * byte-equal; the z-const rows and the boundary planes ride verbatim;
     * ZERO geometry change — no parallax, no new silhouette). The pre_flight
     * measured receipt (the #801 seed dump, the selector replicated
     * offline): the flip sets = the door 13 of 16 rows, the pane 22 of 28,
     * the slab 0 (a real box — every face touches the mesh's own bbox, the
     * interior law keeps it verbatim), the flour 24 of 26; the flip x
     * away-winding overlap = 5/11/0/14 rows (the copies face the page
     * camera — the A/B flight's expected read splits by the class, see the
     * worklog's 15-e72 pre-registration).
     * THE RECEIPT rides the pack-build warnings (the 14-e162 provenance
     * contract): one "item-both" line per touched mesh, never silent (the
     * item port's own tag — the block channel's "deplane-both" line stays
     * the block receipt).
     */
    static List<String> itemBothSidePlanes(String itemId, List<String> rows, List<String> warnings) {
        List<String> replayWarnings = new ArrayList<>();
        List<String> out = bothSideZeroPlanes(itemId, rows, replayWarnings);
        for (String w : replayWarnings) {
            warnings.add("item-both" + w.substring("deplane-both".length()));
        }
        return out;
    }

    static String synthesizeQuadModel(List<Path> jars, String hash, String modelFile, String ref,
                                              TreeMap<String, byte[]> entries,
                                              List<String> warnings, boolean block,
                                              Map<String, double[]> tintTable,
                                              String stateKey) throws IOException {
        return synthesizeQuadModel(jars, hash, modelFile, ref, entries, warnings, block,
                tintTable, stateKey, LIGHT_ALL, null, Map.of(), null, null);
    }

    private static String synthesizeQuadModel(List<Path> jars, String hash, String modelFile, String ref,
                                              TreeMap<String, byte[]> entries,
                                              List<String> warnings, boolean block,
                                              Map<String, double[]> tintTable,
                                              String stateKey, int lightGroup) throws IOException {
        return synthesizeQuadModel(jars, hash, modelFile, ref, entries, warnings, block,
                tintTable, stateKey, lightGroup, null, Map.of(), null, null);
    }

    /** lightOut (nullable, length 3): [0]=lit block, [1]=lit sky, [2]=hasFullbright(0/1). */
    /** {@code itemGuiDisplay} (nullable, item channel only): the item's
     *  chain-resolved display.gui block — the 14-e299 quad-path fix. The
     *  dump captures the mesh at ItemDisplayContext.NONE (the model-space
     *  geometry — the code fact, whatever the #302 comment believed); the
     *  identity display drew it FLAT while the truth's inventory applies the
     *  chain's gui display (the block/block iso for block-model items) — the
     *  same flat-vs-iso disease the composite path carried, the ae2 hotbar
     *  slots' 270-354k ae today. The chain display over the model-space mesh
     *  = the truth's pose. Null = the #302 identity fallback (the flat
     *  classes).
     *  {@code itemGuiLight} (nullable, item channel only): the item's
     *  chain-resolved gui_light — the 14-e303 quad-path fix. The wrapper
     *  inherited block/block's "side" for EVERY item; vanilla item/generated
     *  carries "front", and the flat sprites measured a UNIFORM truth/ours
     *  x1.92 (MAD 0.004-0.011) in the GUI while GREEN on the wall lane.
     *  Null = no resolvable chain = today's inheritance, byte-identical. */

    /** 15-e34 THE DEGENERATE-PLANE LAW: a captured quad whose smallest axis
     *  span rides under this line is a zero-thickness plane. The battery
     *  selector's own line (scripts/f2v/funnel-probe.py ZERO_DIM). */
    static final double DEPLANE_ZERO_DIM = 1e-6;
    /** 15-e34 THE BOX DEPTH: the battery's measured construction (the
     *  boxzero law — REAL 6-quad boxes, depth 1.0 centered on the plane's
     *  thin axis, every face riding the plane's own uv window with the
     *  mirrored-u convention). Depth 1.0 measured the column restore live
     *  in the battery's crop (the +623 opening-region dark delta); the
     *  BLOCK-LANE AE JUDGE named the cost: the 0be7137a flight's funnel
     *  rows DOUBLED (the 88378 anchor -> 164687, the family 9 -> 33 rows) —
     *  the boxes render but the +-0.5 slab's parallax mismatches the
     *  truth's zero-thickness plane. THE AE IS THE JUDGE — the law rides
     *  GATED OFF (the 14-e278 door-composition precedent: the method and
     *  its fixture stay, the algebra is receipted, the LIVE path is off)
     *  until the depth law's own battery leg (the thin-slab construction)
     *  pre-registers the faithful geometry. */
    static final double DEPLANE_BOX_DEPTH = 1.0;
    /** 15-e35 THE SLAB DEPTH PRE-REGISTRATION (the e34b lever (a)): the
     *  ObjMesh materializer's own DEPTH class — the plane +-0.01, the
     *  faithful geometry, the parallax under the gate-visible threshold.
     *  The battery's boxslab leg (p1016) rode this construction against
     *  the failed e34 depth-1.0 law (the A/B is pure depth: the same
     *  scope, the same uv/mirror/clamp algebra, 0.02 instead of 1.0). The
     *  p1016 read (the 48854212463 flight): opening_dark 1694 = the
     *  battery's highest restore (+655 over ctl's 1039, +32 over the
     *  depth-1.0 boxzero's 1662), stable 5652 (the mesh integrity held) —
     *  the e34b pre-registration's condition read TRUE. */
    static final double DEPLANE_SLAB_DEPTH = 0.02;
    /** 15-e40 THE BOTH-SIDES SCOPE'S THIN THRESHOLD (the e39 judge's
     *  receipt's own lever): the winding-side law's dying class rides the
     *  THIN slivers too — the funnel's mouths ride 8/8 away-windings (the
     *  dominant dark column's source) and their min-dim (~0.04) sits
     *  above the zero threshold, so the e39 zero-only replay flipped
     *  22 rows whose flips the tube plates occlude (the anchor
     *  byte-equal — the neutral read). The both-sides replay's selector
     *  widens to the battery's own THIN family threshold (0.15, the
     *  e30l THIN_DIM's own class): the interior perpendicular rows with
     *  min span under 0.15 ride the flip (the mouths included). */
    static final double DEPLANE_THIN_DIM = 0.15;
    /** 15-e41 THE LIVE GATE OFF (the three judge flights' honest verdict):
     *  the both-sides route read NEUTRAL twice (the e39 zero-only flight:
     *  the anchor 88372 byte-equal, the family back to 26; the e40 thin
     *  flight: the SAME three s15 rows at the SAME values — the thin
     *  flips added nothing) — the flipped copies' renders never reach the
     *  family's ae (the tube plates + the funnel's own front panel
     *  occlude them; the probe cell's +627 dark rides the probe's own
     *  vantage, not the live band's). The transform costs the pack size
     *  for a null ae read: the gate OFF (the e278/e34b/e39 precedent),
     *  the methods + the fixtures stay (the algebra receipted). THE NEXT
     *  LEVER (pre-registered, the dig's leg 4): the PER-ROW LIGHT PIN
     *  SPLIT — the interior rows captured at (0,14) replay at the mesh's
     *  dominant (0,15) pin (the 14-dz law's per-mesh census), the truth's
     *  interior darkness rides the sky-14 dimming the pin loses; the
     *  #fb companion mechanism (the 14-cy.2 fullbright split's own route)
     *  carries the per-row pins. */
    static final boolean DEPLANE_LIVE = false;

    /** 15-e72 THE ITEM-CHANNEL BOTHSIDES GATE — the e65 battery leg's own
     *  lever, the port ({@link #itemBothSidePlanes}) rides the four p8 item
     *  reds' meshes under this gate. OFF = the null control's own law (the
     *  e66 winding-side identity receipt + the e70/e71 standing: the port
     *  stays the null control for the day a route lands) — the pack build
     *  stays byte-identical, nothing it measures moves. The flip ON = the
     *  port's own A/B flight (the one-constant commit), the pre-registered
     *  read rides the worklog's 15-e72 entry: the winding-side flips'
     *  copies never visible (the inert class — byte-equal), the
     *  away-winding flips' copies face the page camera (the visible class —
     *  the movement or the funnel's occlusion null; a heal is NOT the
     *  predicted read, the identity law names it false); the judge = the
     *  four cells' ae + the item pages' joins + the "item-both" receipt
     *  lines' flip counts; a regression = the gate closes (the e41
     *  precedent), a heal = the identity law contradicted (the next dig's
     *  axis), byte-equal everywhere = the cull-side question closed at the
     *  RENDER level (the e66 desk kill's measured confirmation). */
    static final boolean ITEM_BOTHSIDES_LIVE = false;
    /** 15-e72 THE ITEM-CHANNEL BOTHSIDES SCOPE — the battery's measured
     *  class ONLY (the e65 dig's own four CELLS: the four p8 item reds, the
     *  standing ae 60893/80476/76118/62405). The item channel's other
     *  meshes ride verbatim; the iprobe staging's own ids stay outside (the
     *  probe ctl arm's byte-identity control survives). */
    static final java.util.Set<String> ITEM_BOTHSIDES_CLASS = java.util.Set.of(
            "create:train_door",
            "create:vertical_framed_glass_pane",
            "create:waxed_weathered_copper_shingle_slab",
            "create:wheat_flour");

    /** 15-e45 THE CAVITY-SHADE ROUTE (the dig's leg 5 — the e44
     * pre-registration's own lever, the SHADE axis executed): the pixel
     * census (the report-15 diff crops of the 48901441472 flight, the
     * verdict's own best_ae replicated byte-exact on 11/14 cells) named
     * the class: the funnel's slot-cavity interior — the truth renders
     * the cavity's showing geometry at the corridor's own AO/ambient
     * shade the seed capture cannot carry (the deep population's
     * per-pixel ratio truth/ours pools to 0.347/0.427/0.687 over the
     * three north rows' 2457 deep pixels — the bluish deep-shade the
     * corridor's slot walls cast), while the shell control matches at
     * 0.90-0.97 (the frames-matching law the ring class rides). The
     * five-flight ladder (the slab regressed, the flips occluded, the
     * gate-off byte-stable, the light bake neutral) exhausted the
     * geometry/winding/light axes; the shade axis rides the row-space
     * RGB scale on the strict-interior (cavity) rows — the same
     * insertion point the deplane routes ride (before the row parse, so
     * the census, the rebase, the sprite grouping and the tint gate all
     * see the scaled rows). Zero geometry, zero winding — the shade
     * axis' own shape. THE SCOPE = the funnel family's north-facing
     * states first (the measured population: the anchor 88372 +
     * pushing/pulling; the east/west rows' delta rides mixed/mild in the
     * same census — the ladder widens BY RECEIPT). Block channel only,
     * the battery's pages bypass. SINGLE-PASS semantics: the scaled rows
     * stay strict-interior and non-fullbright — a re-pass would
     * re-scale; the transform consumes the CAPTURED mesh once per build
     * (the boxify law verbatim). */
    /** 15-e45d THE GATE OFF (the judge's receipt, the ladder's own law):
     *  the whole-row shade scale REGRESSED its own measured population
     *  (the anchor 88372 -> 94646, the extended +49268) while the scope
     *  held byte-exact (the west/east rows untouched, no new red rows) —
     *  the strict-interior rows' quads span beyond the slot's
     *  see-through window, the whole-row scale darkens the matched
     *  exterior pixels too (THE CONTESTED-ROW LAW: a row serving the
     *  slot's dark see-through region AND the matched exterior face
     *  cannot ride a per-row multiplier — the contested-texture law's
     *  row-space twin). The method + the fixture + the factor table
     *  stay (the algebra receipted); the live path waits for the
     *  REGIONAL leg (the sprite-region bake keyed by the mouth's own
     *  texels — the pre-registered lever). */
    static final boolean CAVITY_LIVE = false;
    /** 15-e45 THE MEASURED FACTOR: the pooled per-channel median
     * truth/ours over the three north rows' deep-divergent population
     * (2457 px; the census mask law: divergent, both legs content, truth
     * luma < 80, ours luma > 55). The predicted deep luma 41.4 vs the
     * truth's 44.0 — the median's own honesty; the population's spread
     * rides the census JSON. */
    static final double[] CAVITY_K_NORTH = {0.347, 0.427, 0.687};

    /** 15-e46 THE REGIONAL SHADE ROUTE (the dig's leg 6 — the e45d
     * pre-registration's own lever, the alpha-clipped SPRITE-REGION bake):
     * the contested-row law's regional resolution. The e45d judge measured
     * the whole-row scale regressing its own population (the anchor
     * 88372 -> 94646): a cavity row's quads span beyond the slot's
     * see-through window, the row multiplier darkens the matched exterior
     * pixels too. The regional form keys the factor by the MOUTH'S OWN
     * TEXELS: the front plate's transparent texels (the sprite alpha the
     * capture itself carries) name the slot window in world space exactly;
     * each strict-interior cavity row's sprite bakes a per-row sibling
     * ({@code _cimtint_c<hash8>} — the 14-ea5 machinery's regional form)
     * premultiplied by {@link #CAVITY_K_NORTH} ONLY inside the window's
     * texels; the row's exterior texels byte-ride. THE MEASURED READ (the
     * regional-attribution-e46.json instrument, the 48959045418 gate-off
     * baseline): the anchor's mouth window x[2.49,13.51] y[-2.52,9.51] on
     * the front plane names 156 transparent texels; the frontmost
     * pixel-level prediction fixed=525 broken=9 predicted delta=-52267 on
     * the anchor's 88372 (-59%). THE SCOPE = the funnel family's
     * north-facing states (the e45 scope law verbatim; the route self-
     * scopes harder — a state whose front plate names no alpha window
     * rides verbatim, the pushing/pulling/east/west meshes' mouths face
     * away or ride geometry the alpha law cannot name). THE EXCLUSIVITY:
     * one shade mechanism live at a time (the ladder's own gate law) —
     * the route requires the e45 row-scale gate OFF. The judge flight
     * decides keep vs off (the e41/e43/e45 verdict law). */
    static final boolean CAVITY_REGIONAL_LIVE = false;

    /**
     * 15-e61 THE PER-VERTEX LIGHT GRADIENT (the e60 pre-registration's leg b
     * — the dig's REAL rebuild residual, the light axis: ONE (block, sky)
     * sample per quad vs the truth's 4 per-vertex smooth samples). The
     * capture side landed first (QuadDump's per-vertex tail, the 47/48
     * shapes); this flag gates the SERVE side's bake. PARKED = false.
     * 15-e62 THE DIG'S CENSUS LANDED (the e61 flight's fresh dump, the
     * seed-captured-meshes artifact, offline — the pre-registration's own
     * leg a): 34,271 true within-quad gradient quads (4.5% of 758,983) in
     * 5,038 cells (12.6%), 745 families, the walk's light tail COMPLETE
     * (0 untailed on walk meshes; the 336 untailed quads are the dump's
     * own probe fixtures, by design). The measured-family scope law rides
     * lightGradientScope (the dig's measured leaders only — the census's
     * 745 stay OUT until the judge names them, the e47 lesson). THE FLIP
     * still rides the ORBIT judge (the shot budget's return — the
     * no-shots deferral's own law): the judge names the wins per family,
     * the scope extends family by family, the flip is one character.
     * Not final: the selftest flips it to receipt the live wiring (the
     * flag-off leg rides the same fixture for the render-neutral parking
     * receipt; the scope's non-scoped negative rides the same flip).
     */
    static boolean LIGHT_GRADIENT_LIVE = false;

    /** 15-e47 THE REGIONAL JUDGE'S READ (flight 48967852563, all five
     * workflows SUCCESS) — the leg 6 verdict PARKED by its own law (the
     * e45d precedent): the bake regressed its OWN anchor population. THE
     * MEASURED DECOMPOSITION (the judge's crops vs the 48959045418
     * gate-off crops, the winning hypotheses reproduced byte-exact:
     * 88372/91555 re-derived from the diff PNGs, 77231/96299 the same):
     * (a) the anchor retracted ae 88372 -> 91555 (+3183) — the truth crop
     * is BYTE-IDENTICAL across the two flights and the delta rides
     * ENTIRELY on 74 mask-aligned changed pixels, ALL 74 worse, ZERO
     * better (per-pixel L1 median 16 -> 73; the pixels were the cell's
     * CLOSEST — ours luma 39 vs truth 45, ALREADY DARKER — and the bake
     * crushed them to 19); (b) the sibling extended ae 77231 -> 96299
     * (+19068) — at the UNCHANGED shift (-1,0) the raw ae is 100939
     * (+23708 ours-side only, truth-only contribution 0), the fit
     * candidate clawed back to 96299; the red-row ledger rides its churn
     * band (1682 <-> 1681, the family counts identical). THE LAW (the
     * wrong-surface bake): the sprite-mask population (strict-interior +
     * mean < 0.995 texels inside the mouth window) selects the front
     * plate's OWN dark rim/edge texels — the plate renders those texels
     * ITSELF and they were already within 16 L1/px of the truth; the deep
     * cavity population the e45 factor solved (0.347/0.427/0.687) lives
     * on OTHER quads' surfaces behind the hole (the flap/back/tube rows
     * the e46 recall measured 59-93%), whose sprites the per-sprite mask
     * cannot separate from the plate's rim texels. The regional factor
     * premultiplied the wrong surface: darkening the matched rim away
     * from the truth and never touching the mismatched interior. THE
     * PRE-REGISTERED LEG 7 (the per-quad regional): the sibling keyed by
     * the QUAD's own uv window — the bake applies ONLY to quads whose
     * window intersects the mouth rect's projection on the quad's OWN
     * plane, the mask = that intersection in the quad's texel space; the
     * front plate's window covers the mouth rect but its texels are the
     * rim the plate itself renders — the leg 7 route must name the
     * see-through population per quad (the quad whose window texels ride
     * alpha-0 under the quad's own mapping), not per sprite. The method
     * + fixture stay (the algebra receipted; the fixture rides the
     * gates' own state). */

    /** 15-e48 THE LEG-7 VERDICT (the ground-truth byte diff — the per-quad
     * pre-registration REFUTED at the architecture level, the regional leg
     * CLOSES): the judge's own pack (the 48967852563 build, the regional
     * route ON) diffed byte-for-byte against the parked build (the
     * 48996969131, the route OFF). THE ESTABLISHED: (1) the route baked
     * SEVEN regional siblings for the anchor's model — the derived tile's
     * (captured_0e34b5a06a273ba4_cce1d6691, 144 premultiplied texels = the
     * simulator's row-19 mask EXACT), the funnel_back's (funnel_back_
     * cimtint_c37e705e4, 110 texels = the row-31 mask EXACT), and the five
     * shared-tile masks (captured_d2410c257dae92cb_c<hash8>_cimalpha_
     * solid x5); the simulator (scripts/f2v/regional-route-e48.py,
     * the route's gates mirrored line-for-line: strictlyInside, the mean
     * filter, the (15,15) skip, planarUvFit's residual law, the per-texel
     * world x/y box test) predicted EIGHT baking rows (19/31/37/42/43/49/
     * 54/55, masks 110-144) — the bake count converged, the mask texel
     * counts converged byte-exact for the two models the pack names. (2)
     * NO MODEL FACE REFERENCES ANY REGIONAL SIBLING: the sheet grouping
     * (objcut/sheet24/29) owns every face (cimcut24 20 faces, cimcut29
     * 30, the q-keys 8); the sibling refs sit in the texture map UNUSED —
     * the bake's content reaches the render only through the sheet merge
     * (sheet24 diff vs the parked build: 48506 premultiplied texels, the
     * tube-row slots carry 588/588 FULL-slot premultiplication at 64px/uv
     * scale). (3) THE RENDER'S VERDICT unchanged from the crops: 152 crop
     * pixels changed, ALL on the matched population (+6400 L1); the
     * census population (905 px, the factor's own solved population,
     * truth<80/ours>55, L1 132557) BYTE-UNTOUCHED (delta 0 exact) — while
     * the premultiply demonstrably reached the census-rendering rows'
     * full sheet slots. THE LAW (the sheet-display indirection): the
     * bake's reach is decided by THREE transforms the sprite-level mask
     * cannot see — the native-alias tile grid (the capture's observed
     * pixels, not the jar sprite the instrument modeled), the sheet-slot
     * placement (the face refs never point at the siblings), and the
     * entity display transform (the model frame the census pixels render
     * through). A mask computed on the capture-mesh uv frame cannot name
     * which sheet texels render which crop pixels; the e46 instrument's
     * fixed=525 prediction and the leg-7 simulator share the same blind
     * axis. THE VERDICT: the per-quad uv-window regional is not
     * repairable by a mask law — the mechanism needs to ride the RENDER'S
     * OWN frame (the post-merge sheet-slot bake keyed by the display
     * transform), a different route. CAVITY_REGIONAL_LIVE=false stands
     * PERMANENTLY (the method + fixture stay as the receipted algebra).
     * THE FUNNEL LADDER CLOSES at the anchor 88372 with the eight-leg
     * ladder (slab, flips, gate-off, light bake, light-ratio clamp,
     * whole-row, regional, leg-7 ground truth); the census fix has no
     * surviving sprite-bake mechanism. THE PIVOT (pre-registered): the
     * campaign's top family supplementaries:timber_brace (49 rows, the
     * ae 78859..146702 spread, the light_level 0-15 axis x flipped/
     * has_block) — the row-level dissection opens the next cycle with the
     * dig's transferable toolkit (the chain-plane class, the deplane
     * boxify, the contested-row law, the sheet-indirection). */

    /**
     * 15-e34 THE DEGENERATE-PLANE BOXIFY — THE FUNNEL-SLOT BATTERY'S FIX
     * LAW (the crop witness's verdict, the e330 skip's measured successor
     * for the PERPENDICULAR class). THE MESH FACT (the real #728 capture's
     * row census): EVERY captured quad is a flat rect (one zero axis
     * span) — the renderer emits flat geometry. The classes split by the
     * THIN AXIS: the front-parallel rows (z-const) RENDER (the funnel's
     * shell panels, the tube's back wall seen through the slot — the
     * battery's witness); the PERPENDICULAR rows (x/y-const) DIE (the
     * funnel's 11 chamber planes = the class; the cage bars' sides, the
     * door edges, the rope/brace beams' flanks — the perpendicular faces
     * of every captured thin box). The battery measured the restore LIVE:
     * the dead planes rebuilt as real boxes render (their faces carry the
     * plane's own uv window), the body rides verbatim, the class's dark
     * column comes back; the proud-front and the all-axes shapes measured
     * the mesh-integrity death — DEPTH 1.0 CENTERED is the measured-safe
     * construction. THE LAW: every block-channel row whose smallest axis
     * span is under {@link #DEPLANE_ZERO_DIM}, whose thin axis rides x/y,
     * AND whose plane rides STRICTLY INSIDE the mesh's own bounding box
     * (the interior law — the boundary planes are the proven-live class)
     * expands to the 6-quad box ({@link #DEPLANE_BOX_DEPTH} centered
     * on the thin axis, the plane's own span on the other two axes, the
     * mirrored-u corner order ported from funnel-probe's axis_box_rows,
     * the sprite/material/shade/alpha/light columns byte-copied), every
     * box vertex CLAMPED to the mesh's own bounding box (no overhang
     * outside the mesh's captured extent, no new silhouette).
     * The z-const rows ride verbatim (the proven-live class); the item
     * channel stays at the e330 skip (its own battery rides later).
     * SINGLE-PASS semantics: the transform consumes the CAPTURED mesh file
     * once per build (the box's own faces are flat rects too — a second
     * pass over the OUTPUT would re-expand them, and the emitter never
     * rides one). The receipt rides the pack-build warnings (the 14-e162
     * provenance contract): one named line per touched mesh, never silent.
     */
    static List<String> boxifyZeroPlanes(String stateKey, List<String> rows, List<String> warnings) {
        // the mesh's own bounding box (the clamp law's frame) — computed
        // over ALL rows first (the captured extent = the truth's extent)
        double[] bbox = null;
        for (String line : rows) {
            String[] c = line.split("\t", -1);
            if (c.length < 23) {
                continue;
            }
            try {
                for (int i = 0; i < 4; i++) {
                    double x = Double.parseDouble(c[3 + i * 5]);
                    double y = Double.parseDouble(c[4 + i * 5]);
                    double z = Double.parseDouble(c[5 + i * 5]);
                    if (bbox == null) {
                        bbox = new double[]{x, x, y, y, z, z};
                    } else {
                        bbox[0] = Math.min(bbox[0], x);
                        bbox[1] = Math.max(bbox[1], x);
                        bbox[2] = Math.min(bbox[2], y);
                        bbox[3] = Math.max(bbox[3], y);
                        bbox[4] = Math.min(bbox[4], z);
                        bbox[5] = Math.max(bbox[5], z);
                    }
                }
            } catch (NumberFormatException bad) {
                // a non-numeric row rides untouched
            }
        }
        boolean any = false;
        List<String> out = new ArrayList<>(rows.size());
        for (String line : rows) {
            String[] c = line.split("\t", -1);
            if (c.length < 23) {
                out.add(line);
                continue;
            }
            double[][] vs = new double[4][3];
            boolean numeric = true;
            for (int i = 0; i < 4 && numeric; i++) {
                try {
                    vs[i][0] = Double.parseDouble(c[3 + i * 5]);
                    vs[i][1] = Double.parseDouble(c[4 + i * 5]);
                    vs[i][2] = Double.parseDouble(c[5 + i * 5]);
                } catch (NumberFormatException bad) {
                    numeric = false;
                }
            }
            double[] span = new double[3];
            if (numeric) {
                for (int k = 0; k < 3; k++) {
                    double lo = vs[0][k], hi = vs[0][k];
                    for (int i = 1; i < 4; i++) {
                        lo = Math.min(lo, vs[i][k]);
                        hi = Math.max(hi, vs[i][k]);
                    }
                    span[k] = hi - lo;
                }
            }
            int k = span[0] <= span[1] ? 0 : 1;
            double lo = vs[0][k], hi = vs[0][k];
            for (int i = 1; i < 4; i++) {
                lo = Math.min(lo, vs[i][k]);
                hi = Math.max(hi, vs[i][k]);
            }
            // THE CLASS LINE: a flat rect whose thin axis is PERPENDICULAR
            // to the capture's front axis (x/y-const) AND whose plane rides
            // STRICTLY INSIDE the mesh's own bounding box (the interior
            // law). The boundary planes (the wall floors, the mesh's outer
            // skin — the funnel's skirt at x=0/16, the belt casing at
            // y=-5) are the proven-live class (the wall pages render green
            // on their y-const floors): verbatim. The interior planes are
            // the battery's dying class (the 11 chamber planes): boxified.
            boolean boundary = bbox == null
                    || lo <= bbox[k * 2] + 1e-9 || hi >= bbox[k * 2 + 1] - 1e-9;
            if (!numeric || Math.min(span[0], Math.min(span[1], span[2])) >= DEPLANE_ZERO_DIM
                    || boundary
                    || (span[2] <= span[0] && span[2] <= span[1])) {
                out.add(line);
                continue;
            }
            // 15-e38 THE LIVE LAW RIDES THE SLAB DEPTH (the faithful
            // geometry the p1016 leg pre-registered) — the e34 depth-1.0
            // constant stays for the battery's own zbox law.
            double cLo = lo - (DEPLANE_SLAB_DEPTH - (hi - lo)) / 2.0;
            double cHi = cLo + DEPLANE_SLAB_DEPTH;
            // THE CLAMP LAW: the box's thin-axis span clamps to the mesh's
            // own bounding box — an outer wall's box clamps its proud face
            // AT the truth's plane position (no overhang outside the
            // mesh's captured extent, no new silhouette); an interior box
            // rides the full depth. The clamp never degenerates the box:
            // the plane's own coordinate is inside the bbox, so the
            // clamped span >= the depth/2.
            if (bbox != null) {
                cLo = Math.max(cLo, bbox[k * 2]);
                cHi = Math.min(cHi, bbox[k * 2 + 1]);
                if (cHi - cLo < DEPLANE_ZERO_DIM) {
                    cLo = lo;
                    cHi = lo;
                }
            }
            // the plane's own uv window + the mirrored-u convention: v0/v1
            // = the top edge with u DECREASING in x (the captured front-
            // plane law), v2/v3 = the bottom (funnel-probe's reuv doc).
            double u0 = Double.parseDouble(c[8]), v0 = Double.parseDouble(c[9]);
            for (int i = 1; i < 4; i++) {
                u0 = Math.min(u0, Double.parseDouble(c[8 + i * 5]));
                v0 = Math.min(v0, Double.parseDouble(c[9 + i * 5]));
            }
            double u1 = u0, v1 = v0;
            for (int i = 0; i < 4; i++) {
                u1 = Math.max(u1, Double.parseDouble(c[8 + i * 5]));
                v1 = Math.max(v1, Double.parseDouble(c[9 + i * 5]));
            }
            // the other two axes' spans (the box keeps the plane's own span)
            double[] ext = new double[6]; // x0,x1,y0,y1,z0,z1
            for (int a = 0; a < 3; a++) {
                double l = vs[0][a], h = vs[0][a];
                for (int i = 1; i < 4; i++) {
                    l = Math.min(l, vs[i][a]);
                    h = Math.max(h, vs[i][a]);
                }
                ext[a * 2] = l;
                ext[a * 2 + 1] = h;
            }
            if (k == 0) {
                ext[0] = cLo;
                ext[1] = cHi;
            } else {
                ext[2] = cLo;
                ext[3] = cHi;
            }
            double x0 = ext[0], x1 = ext[1], y0 = ext[2], y1 = ext[3], z0 = ext[4], z1 = ext[5];
            double[][][] faces;
            if (k == 0) {
                // x-thin: the plane spans z (horiz) x y (vert).
                faces = new double[][][]{
                    {{x0, y1, z1, u0, v0}, {x0, y1, z0, u0, v1}, {x0, y0, z0, u1, v1}, {x0, y0, z1, u1, v0}},
                    {{x1, y1, z0, u0, v0}, {x1, y1, z1, u0, v1}, {x1, y0, z1, u1, v1}, {x1, y0, z0, u1, v0}},
                    {{x0, y1, z0, u0, v0}, {x1, y1, z0, u1, v0}, {x1, y1, z1, u1, v1}, {x0, y1, z1, u0, v1}},
                    {{x0, y0, z1, u0, v0}, {x1, y0, z1, u1, v0}, {x1, y0, z0, u1, v1}, {x0, y0, z0, u0, v1}},
                    {{x0, y1, z1, u0, v0}, {x0, y1, z0, u0, v1}, {x1, y1, z0, u1, v1}, {x1, y1, z1, u1, v0}},
                    {{x0, y0, z0, u0, v0}, {x0, y0, z1, u0, v1}, {x1, y0, z1, u1, v1}, {x1, y0, z0, u1, v0}},
                };
            } else {
                // y-thin: the plane spans x (horiz) x z (depth).
                faces = new double[][][]{
                    {{x0, y0, z1, u0, v0}, {x1, y0, z1, u1, v0}, {x1, y0, z0, u1, v1}, {x0, y0, z0, u0, v1}},
                    {{x1, y1, z0, u0, v0}, {x0, y1, z0, u1, v0}, {x0, y1, z1, u1, v1}, {x1, y1, z1, u0, v1}},
                    {{x0, y1, z1, u0, v0}, {x0, y1, z0, u0, v1}, {x0, y0, z0, u1, v1}, {x0, y0, z1, u1, v0}},
                    {{x1, y1, z0, u0, v0}, {x1, y1, z1, u0, v1}, {x1, y0, z1, u1, v1}, {x1, y0, z0, u1, v0}},
                    {{x0, y1, z0, u0, v0}, {x1, y1, z0, u1, v0}, {x1, y1, z1, u1, v1}, {x0, y1, z1, u0, v1}},
                    {{x0, y0, z1, u0, v0}, {x1, y0, z1, u1, v0}, {x1, y0, z0, u1, v1}, {x0, y0, z0, u0, v1}},
                };
            }
            for (double[][] f : faces) {
                String[] r = c.clone();
                for (int i = 0; i < 4; i++) {
                    r[3 + i * 5] = String.format(java.util.Locale.ROOT, "%.4f", f[i][0]);
                    r[4 + i * 5] = String.format(java.util.Locale.ROOT, "%.4f", f[i][1]);
                    r[5 + i * 5] = String.format(java.util.Locale.ROOT, "%.4f", f[i][2]);
                    r[6 + i * 5] = String.format(java.util.Locale.ROOT, "%.4f", f[i][3]);
                    r[7 + i * 5] = String.format(java.util.Locale.ROOT, "%.4f", f[i][4]);
                }
                out.add(String.join("\t", r));
            }
            any = true;
        }
        if (any && warnings != null) {
            warnings.add("deplane " + stateKey + ": zero-thickness planes boxified ("
                    + rows.size() + " rows -> " + out.size() + ", depth " + DEPLANE_SLAB_DEPTH + ")");
        }
        return out;
    }

    /**
     * 15-e45 THE CAVITY-SHADE ROUTE (the dig's leg 5, the shade axis): the
     * funnel family's north-facing states' strict-interior (cavity) rows
     * scale their captured shade columns by the measured per-channel
     * factor ({@link #CAVITY_K_NORTH}) — the corridor's AO/ambient shade
     * the seed capture cannot carry, replayed row-space. THE ROW LAW: the
     * quad is STRICTLY INTERIOR (every vertex strictly inside the mesh's
     * own bounding box on every axis — the boxify's interior frame,
     * all-axes here: the cavity includes the z-const tube plates the
     * census attributes the deep pixels to), the captured mean RGB under
     * the fullbright line (0.995 — the ring class's own art law), the
     * light tail not (15,15) (the 14-cz.1 law). THE COLUMNS: 23-34 scale
     * per channel (23,26,29,32 = r; 24,27,30,33 = g; 25,28,31,34 = b),
     * clamped to [0,1], the capture's own 3-decimal precision; the alpha,
     * the light tail and every other column byte-ride. The receipt rides
     * the pack-build warnings (the 14-e162 provenance contract). Rows
     * without the color tail (the legacy 23-col shape) and non-numeric
     * rows ride verbatim (out of reach of any shade route).
     */
    static List<String> cavityShadePlanes(String stateKey, List<String> rows, List<String> warnings) {
        // the mesh's own bounding box (the strict-interior law's frame —
        // the same pattern the boxify law rides)
        double[] bbox = null;
        for (String line : rows) {
            String[] c = line.split("\t", -1);
            if (c.length < 23) {
                continue;
            }
            try {
                for (int i = 0; i < 4; i++) {
                    double x = Double.parseDouble(c[3 + i * 5]);
                    double y = Double.parseDouble(c[4 + i * 5]);
                    double z = Double.parseDouble(c[5 + i * 5]);
                    if (bbox == null) {
                        bbox = new double[]{x, x, y, y, z, z};
                    }
                    // 15-e45: every vertex of EVERY row feeds the extent
                    // (the boxify's init pattern only seeds from the last
                    // vertex — the latent first-row extreme the funnel's
                    // own row order happened to mask; this route's law
                    // reads strict interior, the extent must be exact)
                    bbox[0] = Math.min(bbox[0], x);
                    bbox[1] = Math.max(bbox[1], x);
                    bbox[2] = Math.min(bbox[2], y);
                    bbox[3] = Math.max(bbox[3], y);
                    bbox[4] = Math.min(bbox[4], z);
                    bbox[5] = Math.max(bbox[5], z);
                }
            } catch (NumberFormatException bad) {
                // a non-numeric row rides untouched
            }
        }
        if (bbox == null) {
            return rows;
        }
        List<String> out = new ArrayList<>(rows.size());
        int scaled = 0;
        for (String line : rows) {
            String[] c = line.split("\t", -1);
            if (c.length < 35) {
                out.add(line);
                continue;
            }
            double[][] vs = new double[4][3];
            boolean numeric = true;
            for (int i = 0; i < 4 && numeric; i++) {
                try {
                    vs[i][0] = Double.parseDouble(c[3 + i * 5]);
                    vs[i][1] = Double.parseDouble(c[4 + i * 5]);
                    vs[i][2] = Double.parseDouble(c[5 + i * 5]);
                } catch (NumberFormatException bad) {
                    numeric = false;
                }
            }
            if (!numeric) {
                out.add(line);
                continue;
            }
            boolean strict = true;
            for (int i = 0; i < 4 && strict; i++) {
                for (int k = 0; k < 3; k++) {
                    if (!(vs[i][k] > bbox[k * 2] + 1e-7 && vs[i][k] < bbox[k * 2 + 1] - 1e-7)) {
                        strict = false;
                        break;
                    }
                }
            }
            if (!strict) {
                out.add(line);
                continue;
            }
            double mean = 0;
            double[] rgb = new double[12];
            boolean colorsOk = true;
            for (int i = 0; i < 12 && colorsOk; i++) {
                try {
                    rgb[i] = Double.parseDouble(c[23 + i]);
                    mean += rgb[i];
                } catch (NumberFormatException bad) {
                    colorsOk = false;
                }
            }
            if (!colorsOk) {
                out.add(line);
                continue;
            }
            mean /= 12.0;
            if (mean >= 0.995) {
                out.add(line);
                continue;
            }
            if ((c.length == 41 || c.length == 42)
                    && "15".equals(c[c.length - 2].trim()) && "15".equals(c[c.length - 1].trim())) {
                out.add(line);
                continue;
            }
            String[] r = c.clone();
            for (int v = 0; v < 4; v++) {
                for (int ch = 0; ch < 3; ch++) {
                    double shaded = Math.max(0.0, Math.min(1.0, rgb[v * 3 + ch] * CAVITY_K_NORTH[ch]));
                    r[23 + v * 3 + ch] = String.format(java.util.Locale.ROOT, "%.3f", shaded);
                }
            }
            out.add(String.join("\t", r));
            scaled++;
        }
        if (scaled > 0 && warnings != null) {
            warnings.add("cavityshade " + stateKey + ": " + scaled + "/" + rows.size()
                    + " cavity rows scaled (k=" + CAVITY_K_NORTH[0] + "," + CAVITY_K_NORTH[1]
                    + "," + CAVITY_K_NORTH[2] + ")");
        }
        return out;
    }

    // ---- 15-e46 THE REGIONAL SHADE ROUTE (the dig's leg 6) -----------------
    // The alpha-clipped sprite-region bake: the mouth's own texels gate the
    // factor. The laws below mirror the regional-attribution-e46.json
    // instrument byte-for-byte (the planar uv inverse, the orthographic-z
    // extrusion, the alpha<8 transparent-texel law, the exact-extent frame).

    /** The mesh's exact extent: EVERY vertex of EVERY row feeds (the 15-e45
     * strict-interior frame's own law — the boxify's last-vertex seed masked
     * first-row extremes once). Null for a row-less mesh. */
    static double[] meshExtentRows(List<String> rows) {
        double[] bbox = null;
        for (String line : rows) {
            String[] c = line.split("\t", -1);
            if (c.length < 23) {
                continue;
            }
            try {
                for (int i = 0; i < 4; i++) {
                    double x = Double.parseDouble(c[3 + i * 5]);
                    double y = Double.parseDouble(c[4 + i * 5]);
                    double z = Double.parseDouble(c[5 + i * 5]);
                    if (bbox == null) {
                        bbox = new double[]{x, x, y, y, z, z};
                    }
                    bbox[0] = Math.min(bbox[0], x);
                    bbox[1] = Math.max(bbox[1], x);
                    bbox[2] = Math.min(bbox[2], y);
                    bbox[3] = Math.max(bbox[3], y);
                    bbox[4] = Math.min(bbox[4], z);
                    bbox[5] = Math.max(bbox[5], z);
                }
            } catch (NumberFormatException bad) {
                // a non-numeric row feeds nothing
            }
        }
        return bbox;
    }

    /** The row's four vertices, or null when the columns do not parse. */
    private static double[][] rowVertices(String[] c) {
        double[][] vs = new double[4][3];
        for (int i = 0; i < 4; i++) {
            try {
                vs[i][0] = Double.parseDouble(c[3 + i * 5]);
                vs[i][1] = Double.parseDouble(c[4 + i * 5]);
                vs[i][2] = Double.parseDouble(c[5 + i * 5]);
            } catch (NumberFormatException bad) {
                return null;
            }
        }
        return vs;
    }

    /** Strict interior on every axis (the e45 cavity row's own frame). */
    private static boolean strictlyInside(double[][] vs, double[] bbox) {
        for (double[] v : vs) {
            for (int k = 0; k < 3; k++) {
                if (!(v[k] > bbox[k * 2] + 1e-7 && v[k] < bbox[k * 2 + 1] - 1e-7)) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * 15-e46 THE MOUTH SCAN: the front plates' transparent texels name the
     * slot window. The front plate = a z-const row riding the mesh's
     * minimum z-const plane, boundary (not strict-interior — the funnel's
     * south face toward the camera; the tube flanks reach further front on
     * non-const planes and are not the panel). Each plate's sprite alpha
     * (alpha < 8 — the capture's own transparent texels, read through the
     * native-alias-then-jar law the hosting rides) contributes the
     * transparent texels INSIDE the row's own uv window (texels outside
     * belong to other quads of the same sprite — the affine extrapolation
     * would name windows this quad never renders, the e46 clip law), each
     * mapped through the plate's planar uv inverse into a world (x,y) rect
     * clamped to the plate's own vertex extent. The rects ride the
     * orthographic-z extrusion (the depth spread of this class rides
     * 0.24-0.5 blocks against an 8.5-block camera throw: <=5% parallax,
     * measured by the instrument's recall read). Rect = {x0, x1, y0, y1}.
     */
    static List<double[]> regionalMouthRects(List<Path> jars, TreeMap<String, byte[]> entries,
                                             List<String> rows, double[] bbox,
                                             List<String> warnings) throws IOException {
        List<double[]> rects = new ArrayList<>();
        if (bbox == null) {
            return rects;
        }
        // the front plane: the minimum z among the z-const BOUNDARY rows
        Double frontZ = null;
        List<String[]> fronts = new ArrayList<>();
        for (String line : rows) {
            String[] c = line.split("\t", -1);
            if (c.length < 23) {
                continue;
            }
            double[][] vs = rowVertices(c);
            if (vs == null) {
                continue;
            }
            boolean zconst = Math.abs(vs[0][2] - vs[1][2]) < 1e-6
                    && Math.abs(vs[1][2] - vs[2][2]) < 1e-6
                    && Math.abs(vs[2][2] - vs[3][2]) < 1e-6
                    && Math.abs(vs[3][2] - vs[0][2]) < 1e-6;
            if (!zconst || strictlyInside(vs, bbox)) {
                continue;
            }
            if (frontZ == null || vs[0][2] < frontZ) {
                frontZ = vs[0][2];
            }
            fronts.add(c);
        }
        for (String[] c : fronts) {
            double[][] vs = rowVertices(c);
            if (vs == null || Math.abs(vs[0][2] - frontZ) > 1e-6) {
                continue;
            }
            byte[] png = regionalSpritePng(jars, entries, c[0]);
            if (png == null) {
                continue;
            }
            java.awt.image.BufferedImage img;
            try {
                img = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(png));
            } catch (Exception bad) {
                img = null;
            }
            if (img == null) {
                continue;
            }
            int w = img.getWidth();
            int h = img.getHeight();
            double[][] uvs = new double[4][2];
            boolean uvOk = true;
            for (int i = 0; i < 4 && uvOk; i++) {
                try {
                    uvs[i][0] = Double.parseDouble(c[6 + i * 5]);
                    uvs[i][1] = Double.parseDouble(c[7 + i * 5]);
                } catch (NumberFormatException bad) {
                    uvOk = false;
                }
            }
            if (!uvOk) {
                continue;
            }
            // the planar uv inverse on the z-const plate's own (x,y) frame
            double[][] A = planarUvFit(vs, uvs, 2);
            if (A == null) {
                continue;
            }
            double[] uwin = quadUvWindow(c);
            if (uwin == null) {
                continue;
            }
            int texels = 0;
            double x0 = Double.MAX_VALUE;
            double x1 = -Double.MAX_VALUE;
            double y0 = Double.MAX_VALUE;
            double y1 = -Double.MAX_VALUE;
            for (int ty = 0; ty < h; ty++) {
                for (int tx = 0; tx < w; tx++) {
                    if ((img.getRGB(tx, ty) >>> 24) >= 8) {
                        continue;
                    }
                    double u = (tx + 0.5) * 16.0 / w;
                    double v = (ty + 0.5) * 16.0 / h;
                    if (u < uwin[0] - 1e-9 || u > uwin[2] + 1e-9
                            || v < uwin[1] - 1e-9 || v > uwin[3] + 1e-9) {
                        continue;
                    }
                    // uv -> world (x,y): the 2x2 inverse
                    double du = u - A[0][2];
                    double dv = v - A[1][2];
                    double det = A[0][0] * A[1][1] - A[0][1] * A[1][0];
                    if (Math.abs(det) < 1e-12) {
                        continue;
                    }
                    double wx = (A[1][1] * du - A[0][1] * dv) / det;
                    double wy = (A[0][0] * dv - A[1][0] * du) / det;
                    double vxlo = Double.MAX_VALUE;
                    double vxhi = -Double.MAX_VALUE;
                    double vylo = Double.MAX_VALUE;
                    double vyhi = -Double.MAX_VALUE;
                    for (double[] vv : vs) {
                        vxlo = Math.min(vxlo, vv[0]);
                        vxhi = Math.max(vxhi, vv[0]);
                        vylo = Math.min(vylo, vv[1]);
                        vyhi = Math.max(vyhi, vv[1]);
                    }
                    wx = Math.max(vxlo, Math.min(vxhi, wx));
                    wy = Math.max(vylo, Math.min(vyhi, wy));
                    x0 = Math.min(x0, wx);
                    x1 = Math.max(x1, wx);
                    y0 = Math.min(y0, wy);
                    y1 = Math.max(y1, wy);
                    texels++;
                }
            }
            if (texels > 0) {
                rects.add(new double[]{x0, x1, y0, y1});
            }
        }
        return rects;
    }

    /**
     * The sprite source PNG through the hosting's own law: the native
     * capture alias first (the observed atlas's pixels are authoritative —
     * the hostSprite law), the derived {@code ~hex} tiles from the quad
     * dump, then the hosted entries, then the jars. Null = the honest
     * absence (the row rides unbaked).
     */
    static byte[] regionalSpritePng(List<Path> jars, TreeMap<String, byte[]> entries,
                                    String sprite) throws IOException {
        String ref = sprite;
        if (!sprite.startsWith("~")) {
            String alias = nativeSpriteAlias(sprite);
            if (alias != null) {
                ref = alias;
            }
        }
        if (ref.startsWith("~")) {
            if (!ref.matches("~[0-9a-f]{16}") || quadDir == null) {
                return null;
            }
            Path png = quadDir.resolve("textures").resolve(ref.substring(1) + ".png");
            if (!java.nio.file.Files.isRegularFile(png)) {
                return null;
            }
            return java.nio.file.Files.readAllBytes(png);
        }
        String path = spritePathPng(ref);
        byte[] raw = entries.containsKey(path) ? entries.get(path)
                : readPngFromJars(jars, path);
        return raw;
    }

    /**
     * The planar uv fit from the vertices AND their uv columns (the
     * captured flat rect's own frame; the fixed axis rides the row's
     * minimum span — {@code vs} rows ride (x,y,z), {@code uvs} rows ride
     * (u,v)). The fit solves the 2x2 from two independent vertex pairs and
     * verifies on all four (residual < 0.05 — the instrument's own fit
     * law); every pair order falls back before the row rides unbaked.
     * A = {{du/da, du/db, offU}, {dv/da, dv/db, offV}} in the
     * {@code fixAxis}-stripped world frame.
     */
    static double[][] planarUvFit(double[][] vs, double[][] uvs, int fixAxis) {
        int aAxis = fixAxis == 0 ? 1 : 0;
        int bAxis = fixAxis == 2 ? 1 : 2;
        int[][] pairs = {{0, 1}, {0, 2}, {0, 3}};
        for (int[] pr : pairs) {
            double[] p = vs[pr[0]];
            double[] q = vs[pr[1]];
            double[] pu = uvs[pr[0]];
            double[] qu = uvs[pr[1]];
            double da = q[aAxis] - p[aAxis];
            double db = q[bAxis] - p[bAxis];
            if (Math.abs(da * db) < 1e-12 && Math.abs(da) + Math.abs(db) < 1e-9) {
                continue;
            }
            double du = qu[0] - pu[0];
            double dv = qu[1] - pu[1];
            // uv = M@[a,b] + c with M 2x2 — the pair gives one equation per
            // axis; the full 2x2 needs the OTHER pair. Solve the 2x2 from
            // the pair's own two axes: du = m00*da + m01*db cannot split —
            // use the two-point form only when one axis carries the whole
            // mapping (the axis-aligned captured quads' own shape).
            if (Math.abs(da) > 1e-9 && Math.abs(db) < 1e-9) {
                double m00 = du / da;
                double m10 = dv / da;
                double[][] A = new double[2][3];
                A[0][aAxis == 0 ? 0 : 1] = m00;
                A[1][aAxis == 0 ? 0 : 1] = m10;
                A[0][2] = pu[0] - m00 * p[aAxis];
                A[1][2] = pu[1] - m10 * p[aAxis];
                if (planarUvResidual(vs, uvs, A, aAxis, bAxis, fixAxis) < 0.05) {
                    return A;
                }
            } else if (Math.abs(db) > 1e-9 && Math.abs(da) < 1e-9) {
                double m01 = du / db;
                double m11 = dv / db;
                double[][] A = new double[2][3];
                A[0][bAxis == 1 ? 1 : 2] = m01;
                A[1][bAxis == 1 ? 1 : 2] = m11;
                A[0][2] = pu[0] - m01 * p[bAxis];
                A[1][2] = pu[1] - m11 * p[bAxis];
                if (planarUvResidual(vs, uvs, A, aAxis, bAxis, fixAxis) < 0.05) {
                    return A;
                }
            } else {
                // the general 2x2: both free axes carry the mapping — one
                // pair gives one equation per uv axis (underdetermined), the
                // SECOND independent pair closes the system
                for (int[] pr2 : pairs) {
                    if (pr2[0] == pr[0] && pr2[1] == pr[1]) {
                        continue;
                    }
                    double[] r = vs[pr2[0]];
                    double[] s = vs[pr2[1]];
                    double[] ru = uvs[pr2[0]];
                    double[] su = uvs[pr2[1]];
                    double da2 = s[aAxis] - r[aAxis];
                    double db2 = s[bAxis] - r[bAxis];
                    // matrix [[da, db],[da2, db2]] @ [m00;m01] = [du;du2]
                    double detM = da * db2 - db * da2;
                    if (Math.abs(detM) < 1e-12) {
                        continue;
                    }
                    double du2 = su[0] - ru[0];
                    double dv2 = su[1] - ru[1];
                    double m00 = (du * db2 - db * du2) / detM;
                    double m01 = (da * du2 - du * da2) / detM;
                    double m10 = (dv * db2 - db * dv2) / detM;
                    double m11 = (da * dv2 - dv * da2) / detM;
                    double[][] A = new double[2][3];
                    A[0][aAxis] = m00;
                    A[0][bAxis] = m01;
                    A[1][aAxis] = m10;
                    A[1][bAxis] = m11;
                    A[0][2] = pu[0] - m00 * p[aAxis] - m01 * p[bAxis];
                    A[1][2] = pu[1] - m10 * p[aAxis] - m11 * p[bAxis];
                    if (planarUvResidual(vs, uvs, A, aAxis, bAxis, fixAxis) < 0.05) {
                        return A;
                    }
                }
            }
        }
        return null;
    }

    /** The fit's residual: max |uv_predicted - uv_captured| over the four vertices. */
    private static double planarUvResidual(double[][] vs, double[][] uvs,
                                           double[][] A, int aAxis, int bAxis, int fixAxis) {
        double worst = 0;
        for (int i = 0; i < 4; i++) {
            double u = A[0][aAxis] * vs[i][aAxis] + A[0][bAxis] * vs[i][bAxis] + A[0][2];
            double v = A[1][aAxis] * vs[i][aAxis] + A[1][bAxis] * vs[i][bAxis] + A[1][2];
            worst = Math.max(worst, Math.abs(u - uvs[i][0]));
            worst = Math.max(worst, Math.abs(v - uvs[i][1]));
        }
        return worst;
    }

    /** Build-time cache: (sprite ref + the mask's sha1) -> the baked sibling ref. */
    private static final java.util.Map<String, String> regionalBakeCache =
            new java.util.HashMap<>();

    /**
     * 15-e46 THE PER-ROW REGIONAL BAKE (the contested-row law's regional
     * resolution): a strict-interior cavity row (the e45 row law: every
     * vertex strictly inside the mesh's extent, the captured mean RGB under
     * the 0.995 fullbright line, the light tail not (15,15), the color tail
     * present) whose sprite carries texels INSIDE the mouth's window bakes
     * a sibling PNG premultiplied by {@link #CAVITY_K_NORTH} ONLY inside
     * those texels (the multiplyPng rounding law verbatim: Math.round on
     * the double product, clamped to [0,255]; the alpha byte-rides) and
     * re-references the row. The row's exterior texels byte-ride — the
     * matched pixels the whole-row scale broke stay matched. Rows sharing
     * the sprite ref AND the mask share one sibling (the bake-once law);
     * rows whose mask comes out empty ride verbatim; a missing sprite PNG
     * rides verbatim (the honest-absence contract). Single-pass semantics:
     * the route's siblings carry the regional marker (the idempotence
     * guard) — a re-pass rides them verbatim, byte-identical output.
     */
    static void regionalCavityRow(String stateKey, String[] c, double[] bbox,
                                  List<double[]> rects, List<Path> jars,
                                  TreeMap<String, byte[]> entries,
                                  List<String> warnings) throws IOException {
        if (c.length < 35 || rects.isEmpty()) {
            return;
        }
        // the idempotence guard (the bakeCompositeTextures suffix law's own
        // shape): the route's siblings carry the regional marker — a re-pass
        // rides them verbatim (the mask is geometric, not alpha-based: the
        // sibling's untouched alpha would re-mask and double-premultiply)
        if (c[0].contains(TINT_SUFFIX + "_c")
                || c[0].matches(WRAPPER_NS + ":block/items/captured_[0-9a-f]{16}_c[0-9a-f]{8}")) {
            return;
        }
        double[][] vs = rowVertices(c);
        if (vs == null || !strictlyInside(vs, bbox)) {
            return;
        }
        double mean = 0;
        double[] rgb = new double[12];
        boolean colorsOk = true;
        for (int i = 0; i < 12 && colorsOk; i++) {
            try {
                rgb[i] = Double.parseDouble(c[23 + i]);
                mean += rgb[i];
            } catch (NumberFormatException bad) {
                colorsOk = false;
            }
        }
        if (!colorsOk || mean / 12.0 >= 0.995) {
            return;
        }
        if ((c.length == 41 || c.length == 42)
                && "15".equals(c[c.length - 2].trim()) && "15".equals(c[c.length - 1].trim())) {
            return;
        }
        double[][] uvs = new double[4][2];
        for (int i = 0; i < 4; i++) {
            try {
                uvs[i][0] = Double.parseDouble(c[6 + i * 5]);
                uvs[i][1] = Double.parseDouble(c[7 + i * 5]);
            } catch (NumberFormatException bad) {
                return;
            }
        }
        // the row's plane frame: the minimum-span axis rides fixed
        double[] spans = new double[3];
        for (int k = 0; k < 3; k++) {
            double lo = Double.MAX_VALUE;
            double hi = -Double.MAX_VALUE;
            for (double[] v : vs) {
                lo = Math.min(lo, v[k]);
                hi = Math.max(hi, v[k]);
            }
            spans[k] = hi - lo;
        }
        int fixAxis = 0;
        if (spans[1] < spans[fixAxis]) {
            fixAxis = 1;
        }
        if (spans[2] < spans[fixAxis]) {
            fixAxis = 2;
        }
        double[][] A = planarUvFit(vs, uvs, fixAxis);
        if (A == null) {
            return;
        }
        int aAxis = fixAxis == 0 ? 1 : 0;
        int bAxis = fixAxis == 2 ? 1 : 2;
        byte[] src = regionalSpritePng(jars, entries, c[0]);
        if (src == null) {
            return;
        }
        java.awt.image.BufferedImage img;
        try {
            img = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(src));
        } catch (Exception bad) {
            return;
        }
        if (img == null) {
            return;
        }
        int w = img.getWidth();
        int h = img.getHeight();
        boolean[][] mask = new boolean[h][w];
        int masked = 0;
        for (int ty = 0; ty < h; ty++) {
            for (int tx = 0; tx < w; tx++) {
                double u = (tx + 0.5) * 16.0 / w;
                double v = (ty + 0.5) * 16.0 / h;
                // uv -> the plane's free-axis coords (the 2x2 inverse), then
                // the world position on the plane (the fixed axis rides the
                // vertices' own plane)
                double du = u - A[0][2];
                double dv = v - A[1][2];
                double det = A[0][aAxis] * A[1][bAxis] - A[0][bAxis] * A[1][aAxis];
                if (Math.abs(det) < 1e-12) {
                    return;
                }
                double ca = (A[1][bAxis] * du - A[0][bAxis] * dv) / det;
                double cb = (A[0][aAxis] * dv - A[1][aAxis] * du) / det;
                double[] world = new double[3];
                world[fixAxis] = vs[0][fixAxis];
                world[aAxis] = ca;
                world[bAxis] = cb;
                double wx = world[0];
                double wy = world[1];
                for (double[] rc : rects) {
                    if (wx >= rc[0] - 1e-9 && wx <= rc[1] + 1e-9
                            && wy >= rc[2] - 1e-9 && wy <= rc[3] + 1e-9) {
                        mask[ty][tx] = true;
                        masked++;
                        break;
                    }
                }
            }
        }
        if (masked == 0) {
            return;
        }
        String key = c[0] + "\0" + F2vPack.sha1Hex(
                (stateKey + "|" + w + "x" + h + "|" + maskBits(mask)).getBytes(StandardCharsets.UTF_8))
                .substring(0, 8);
        String sibling = regionalBakeCache.get(key);
        if (sibling == null) {
            sibling = bakeRegionalSibling(c[0], img, mask, jars, entries);
            if (sibling == null) {
                regionalBakeCache.put(key, "");
                return;
            }
            regionalBakeCache.put(key, sibling);
        }
        if (sibling.isEmpty()) {
            return;
        }
        c[0] = sibling;
    }

    /** The mask's stable bit string (row-major). */
    private static String maskBits(boolean[][] mask) {
        StringBuilder sb = new StringBuilder();
        for (boolean[] row : mask) {
            for (boolean m : row) {
                sb.append(m ? '1' : '0');
            }
        }
        return sb.toString();
    }

    /**
     * The sibling bake: the source PNG premultiplied inside the mask, the
     * alpha byte-rides. Named refs host at their own sibling path (the
     * bakeTintedSprite law); derived {@code ~hex} refs host under the
     * wrapper namespace as captured_<hash>_c<hash8> (the hostSprite's
     * captured-tile law). Null = the honest absence.
     */
    private static String bakeRegionalSibling(String ref, java.awt.image.BufferedImage img,
                                              boolean[][] mask, List<Path> jars,
                                              TreeMap<String, byte[]> entries) throws IOException {
        int w = img.getWidth();
        int h = img.getHeight();
        java.awt.image.BufferedImage out = new java.awt.image.BufferedImage(w, h,
                java.awt.image.BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int argb = img.getRGB(x, y);
                if (!mask[y][x]) {
                    out.setRGB(x, y, argb);
                    continue;
                }
                int a = (argb >>> 24) & 0xFF;
                int r = (argb >>> 16) & 0xFF;
                int g = (argb >>> 8) & 0xFF;
                int b = argb & 0xFF;
                out.setRGB(x, y, (a << 24)
                        | (clamp255(r * CAVITY_K_NORTH[0]) << 16)
                        | (clamp255(g * CAVITY_K_NORTH[1]) << 8)
                        | clamp255(b * CAVITY_K_NORTH[2]));
            }
        }
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(out, "png", bos);
        byte[] baked = bos.toByteArray();
        if (ref.startsWith("~")) {
            if (!ref.matches("~[0-9a-f]{16}")) {
                return null;
            }
            String hex = F2vPack.sha1Hex((ref + "|" + w + "x" + h + "|" + maskBits(mask))
                    .getBytes(StandardCharsets.UTF_8)).substring(0, 8);
            String key = "items/captured_" + ref.substring(1) + "_c" + hex;
            String hosted = "assets/" + WRAPPER_NS + "/textures/block/" + key + ".png";
            entries.put(hosted, baked);
            return WRAPPER_NS + ":block/" + key;
        }
        String siblingRef = ref + TINT_SUFFIX + "_c";
        // the per-sprite+mask hash keeps two different masks of one sprite
        // from colliding (the state-keyed bake's own collision law)
        String hex = F2vPack.sha1Hex((ref + "|" + w + "x" + h + "|" + maskBits(mask))
                .getBytes(StandardCharsets.UTF_8)).substring(0, 8);
        siblingRef += hex;
        entries.put(spritePathPng(siblingRef), baked);
        return siblingRef;
    }

    static String synthesizeQuadModel(List<Path> jars, String hash, String modelFile, String ref,
                                      TreeMap<String, byte[]> entries,
                                      List<String> warnings, boolean block,
                                      Map<String, double[]> tintTable,
                                      String stateKey, int lightGroup, int[] lightOut,
                                      Map<String, double[]> ringTable, JsonObject itemGuiDisplay,
                                      String itemGuiLight) throws IOException {
        return synthesizeQuadModel(jars, hash, modelFile, ref, entries, warnings, block,
                tintTable, stateKey, lightGroup, lightOut, ringTable, itemGuiDisplay,
                itemGuiLight, null);
    }

    /**
     * 15-e91 THE BE-ANIM PART SUBSET: the same synthesis fed a quad subset —
     * {@code keep} indexes the capture file's own row order (the dig's parts
     * table: the four displays partition the 36-face capture exactly once).
     * The filter rides BEFORE every gate (the light census, the rebase, the
     * tint grouping), so each part model sees exactly the rows its table row
     * named; null = every row (the standing capture channel, byte-identical).
     */
    static String synthesizeQuadModel(List<Path> jars, String hash, String modelFile, String ref,
                                      TreeMap<String, byte[]> entries,
                                      List<String> warnings, boolean block,
                                      Map<String, double[]> tintTable,
                                      String stateKey, int lightGroup, int[] lightOut,
                                      Map<String, double[]> ringTable, JsonObject itemGuiDisplay,
                                      String itemGuiLight, java.util.BitSet keep) throws IOException {
        Path file = quadDir == null ? null : quadDir.resolve(hash + ".tsv");
        if (file == null || !java.nio.file.Files.isRegularFile(file)) {
            warnings.add("gallery: quad mesh missing: " + hash);
            return null;
        }
        List<String> capturedRows = Files.readAllLines(file, StandardCharsets.UTF_8);
        if (keep != null && !capturedRows.equals(List.of("# cimscene native empty mesh v1"))) {
            List<String> kept = new ArrayList<>();
            for (int i = 0; i < capturedRows.size(); i++) {
                if (keep.get(i)) {
                    kept.add(capturedRows.get(i));
                }
            }
            capturedRows = kept;
        }
        if (capturedRows.equals(List.of("# cimscene native empty mesh v1"))) {
            // An observed native no-draw is content, not a missing capture.
            JsonObject empty = new JsonObject();
            empty.addProperty("parent", "minecraft:block/block");
            empty.add("textures", new JsonObject());
            empty.add("elements", new JsonArray());
            recordScale(ref, 1.0);
            entries.put(modelFile, empty.toString().getBytes(StandardCharsets.UTF_8));
            return ref;
        }
        // 14-e276 THE OPEN-POSE DOOR COMPOSITION: the Create sliding doors'
        // open-pose capture = the leaf-only mesh at the raw world frame (the
        // e47/e48 receipts) — the truth's open cell renders the IN-CELL DOOR
        // FRAME the walk-time tesselation never recorded. Compose the closed
        // sibling's frame rows + the raw leaf rows, each half normalized to
        // its own cell. Returns null (= the raw mesh, byte-identical replay)
        // for every non-door state, every closed pose, every in-cell mesh.
        //
        // 14-e278 GATED OFF in the live path. The 31st flight (run
        // 46030357021) measured the sibling-rows law FALSE on the real
        // captures: the five slider open=true cells regressed 4-40x
        // (brass c6r3 16,224 -> 670,253 ae; train c4r1 13,409 -> 375,444),
        // and all 12 closed-pose regressions are Chebyshev-1 neighbors of a
        // composed cell — the crops (ci-logs/r631/shots/comp-s{0,5}-*.png)
        // show the open cells rendering the FULL CLOSED PANEL where the
        // truth renders near-sky, and the closed cells having LOST their own
        // mesh (ours near-empty vs the truth's frame+window). The synthetic
        // fixture proved the row algebra, not the per-door pixels. The raw
        // mesh replay returns; the rebuild rides the per-state mesh-binding
        // evidence (the QuadDump lane). The method and its
        // doorCompositionSelftest stay — the algebra is proven, the LIVE
        // path is off.
        List<String> doorRows = OPEN_DOOR_COMPOSITION_LIVE
                ? composeOpenDoorMesh(stateKey, capturedRows, warnings)
                : null;
        if (doorRows != null) {
            capturedRows = doorRows;
        }
        // 15-e34b THE LIVE GATE (the ae judge's verdict): the boxify's live
        // path is OFF — the 0be7137a flight's funnel rows doubled (the
        // 88378 anchor -> 164687; the family 9 -> 33) — the depth-1.0
        // slabs render the column but the +-0.5 parallax mismatches the
        // truth's zero-thickness planes. The method + the fixture stay
        // (the algebra is receipted); the depth law's own battery leg (the
        // thin-slab construction) pre-registers the faithful geometry
        // before any live return. The scope/bypass laws in the comment
        // below stay as the next flight's design record.
        //
        // 15-e34 THE DEGENERATE-PLANE BOXIFY (the e330 skip's measured
        // successor — the funnel-slot battery's fix law): the truth's own
        // interior perpendicular planes ride as real boxes instead of the
        // dead from==to elements the e330 hygiene skipped. THE SCOPE LAW:
        // the funnel family ONLY (stateKey carries "funnel") — the
        // battery's measured anchor class; the broad interior-perpendicular
        // population rides 34.77% of all captured rows and the green
        // machines contradict a broad kill (their interior planes render
        // today), so the discriminator's gap stays honest and the ladder
        // widens BY RECEIPT. The expansion rides BEFORE the row loop so
        // the census, the rebase, the sprite grouping and the tint gate
        // all see exactly the rows the battery's meshes rode. THE
        // BATTERY'S OWN PAGES BYPASS (the funnelprobe_* states serve the
        // battery's offline constructions — the law mutating them would
        // destroy the instrument's control). BLOCK CHANNEL ONLY.
        if (DEPLANE_LIVE && block && stateKey.contains("funnel")
                && !stateKey.contains("funnelprobe")) {
            // 15-e39/e40 the both-sides replay (the zero-depth double-face
            // route) — GATED OFF by the e41 verdict (the three judge
            // flights' neutral read: the flips never reach the family's
            // ae); the method + its fixture stay (the algebra receipted).
            capturedRows = bothSideZeroPlanes(stateKey, capturedRows, warnings);
        }
        // 15-e72 THE ITEM-CHANNEL BOTHSIDES PORT (the item-sprite-dig-e65
        // next-legs pre-registration's own battery leg, the e39/e40
        // machinery's item-channel port): the four p8 item reds' meshes ride
        // the same replay under the battery's own gate — GATED OFF (the
        // e66/e70/e71 null-control law: the port stays the null control for
        // the day a route lands; the item channel stays at the e330 skip
        // while the gate is off — the e34 law's own scope note stands
        // verbatim). The flip ON = the port's own A/B flight (the
        // one-constant commit); the expected read + the outcome laws ride
        // the worklog's 15-e72 pre-registration.
        if (ITEM_BOTHSIDES_LIVE && !block && ITEM_BOTHSIDES_CLASS.contains(stateKey)) {
            capturedRows = itemBothSidePlanes(stateKey, capturedRows, warnings);
        }
        // 15-e45 THE CAVITY-SHADE GATE (the dig's leg 5, the shade axis):
        // the funnel family's north-facing states ride the measured
        // corridor-shade scale on their strict-interior (cavity) rows —
        // the census's own population (the anchor 88372, the deep
        // ratio 0.347/0.427/0.687); the east/west/south rows and the
        // battery's pages ride verbatim (the scope law).
        if (CAVITY_LIVE && block && stateKey.contains("funnel")
                && !stateKey.contains("funnelprobe") && stateKey.contains("facing=north")) {
            capturedRows = cavityShadePlanes(stateKey, capturedRows, warnings);
        }
        // 15-e46 THE REGIONAL MOUTH SCAN (the dig's leg 6): the front
        // plates' transparent texels name the slot window once per mesh;
        // the cavity rows bake their sprite siblings inside the loop below.
        // The exclusivity law: one shade mechanism live at a time (the
        // e45 row-scale route stays the ladder's gate-off state).
        double[] regionalBbox = null;
        List<double[]> mouthRects = java.util.Collections.emptyList();
        if (CAVITY_REGIONAL_LIVE && !CAVITY_LIVE && block && stateKey.contains("funnel")
                && !stateKey.contains("funnelprobe") && stateKey.contains("facing=north")) {
            regionalBbox = meshExtentRows(capturedRows);
            mouthRects = regionalMouthRects(jars, entries, capturedRows, regionalBbox, warnings);
            if (!mouthRects.isEmpty()) {
                warnings.add("regionshade " + stateKey + ": mouth "
                        + mouthRects.size() + " rect(s) from the front plate's own texels");
            }
        }
        List<ObjMesh.Face> faces = new ArrayList<>();
        List<int[]> flags = new ArrayList<>();
        List<String> faceMaterials = new ArrayList<>();
        List<String> rowKeys = new ArrayList<>();
        String material = null;
        Map<String, String> textures = new LinkedHashMap<>();
        Map<String, String> keyOf = new LinkedHashMap<>();
        int vertex = 0;
        // 14-cy captured-light census: the mesh's scene-lit quads' dominant
        // (block, sky) pair, and whether any fullbright (15/15 mod light
        // override) quad exists at all. Rows without the light tail count as
        // unknown and keep the legacy replay pin.
        int litBlock = -1;
        int litSky = -1;
        boolean hasFullbright = false;
        java.util.Map<Long, Integer> litCounts = new java.util.HashMap<>();
        for (String line : capturedRows) {
            String[] c = line.split("\t");
            if (c.length < 23) {
                continue;
            }
            int quadBlock = -1;
            int quadSky = -1;
            // 14-cy.1 row shapes (the tail is optional on every producer):
            //   39 = block capture (no material, no light)     — legacy pin
            //   40 = named chunk material (at 39, no light)
            //   41 = block capture + light tail (block@39, sky@40)
            //   42 = named chunk material + light (material@39, block@40, sky@41)
            // 15-e61 THE GRADIENT SHAPES (the per-vertex light tail): 47 = 41 +
            // vertices 1..3's pairs (cols 41-46), 48 = 42 + vertices 1..3's
            // pairs (cols 42-47). The census reads VERTEX 0's pair at the
            // shape law's own columns — the byte-stable law (the last-two
            // columns read would silently name vertex 3 on the gradient rows).
            int[] pair = rowLightPair(c);
            if (pair != null) {
                quadBlock = pair[0];
                quadSky = pair[1];
            }
            boolean fullbright = quadBlock == 15 && quadSky == 15;
            if (fullbright) {
                hasFullbright = true;
            } else if (quadBlock >= 0 && quadSky >= 0) {
                long key = (long) quadBlock * 16 + quadSky;
                litCounts.merge(key, 1, Integer::sum);
            }
            if (lightGroup == LIGHT_SCENE_LIT && fullbright) {
                continue;
            }
            if (lightGroup == LIGHT_FULLBRIGHT && !fullbright) {
                continue;
            }
            // 14-cy.1: the material column exists only on the named chunk
            // shapes (40/42); the block-capture shapes (39/41) keep the
            // block?cutout:translucent default — their column 39 is the
            // light tail's block nibble when the tail is present.
            // 15-e61: the gradient shapes ride their base shape's law (48 =
            // the material shape + the per-vertex tail; 47 = the block shape).
            String faceMaterial = (c.length == 40 || c.length == 42 || c.length == 48) ? c[39]
                    : (block ? "cutout" : "translucent");
            if (!(faceMaterial.equals("solid") || faceMaterial.equals("cutout") || faceMaterial.equals("translucent"))) {
                throw new IOException("gallery: unsupported captured material " + faceMaterial);
            }
            if (!block && material != null && !material.equals(faceMaterial)) {
                throw new IOException("gallery: mixed item materials need separate model layers");
            }
            if (material == null) material = faceMaterial;
            faceMaterials.add(faceMaterial);
            // Only explicit chunk materials establish the native alpha contract.
            // A sprite shared by solid/cutout/translucent faces needs separate
            // aliases: vanilla 26.3 derives transparency from the actual pixels.
            String alphaMaterial = (c.length == 40 || c.length == 42 || c.length == 48) ? faceMaterial : null;
            // 15-e22 THE PER-MIXED-WINDOW-QUAD FULL-TILE REBASE (the block
            // channel): a row whose window contains transparent texels rides
            // the derived stretched tile + the full-tile window (the e21 fix
            // law — the 456-red hanging-sign class's kill is the sub-range
            // window over a mixed tile; the discriminator verified on g9778:
            // the dead chains ride mixed windows, the live board faces ride
            // opaque ones). The swap precedes the sprite-key grouping so the
            // rows sharing a derived tile group together; every guard hit is
            // a named ledger row, never a silent one.
            if (block) {
                double[] rebaseWin = quadUvWindow(c);
                if (rebaseWin != null) {
                    String rebased = rebaseQuadSprite(jars, c[0], rebaseWin[0], rebaseWin[1],
                            rebaseWin[2], rebaseWin[3], tintTable, stateKey);
                    if (rebased != null) {
                        // 15-e27: the derived tile is PADDED to 16-multiples —
                        // the row's window maps to the tile's CONTENT region
                        // (the pad texels sit outside every window); the
                        // legacy full-tile target only when the accessor
                        // returns null (defensive — every derived ref is
                        // recorded at derivation).
                        double[] contentWin = rebaseContentWindow(rebased);
                        rewriteQuadUvs(c, rebaseWin,
                                contentWin != null ? contentWin : new double[]{0.0, 0.0, 16.0, 16.0});
                        c[0] = rebased;
                    }
                }
            }
            // 15-e46 THE PER-ROW REGIONAL BAKE: rides AFTER the rebase (the
            // mask reads the row's CURRENT ref/uvs — the derived tile's own
            // texel space when the mixed-window law re-hosted it) and BEFORE
            // the sprite-key grouping (the sibling ref keys its own texture).
            if (regionalBbox != null && !mouthRects.isEmpty()) {
                regionalCavityRow(stateKey, c, regionalBbox, mouthRects, jars, entries, warnings);
            }
            String spriteKey = c[0] + "\0" + (alphaMaterial == null ? "legacy" : alphaMaterial);
            String key = keyOf.get(spriteKey);
            if (key == null) {
                key = "q" + keyOf.size();
                keyOf.put(spriteKey, key);
                // TINT-BAKE (scripts/f2v/tint-calibrate.py) reaches the QUAD
                // channel through the same calibrated-sibling rule the static
                // composites use (bakeCompositeTextures): a tabled sprite is
                // re-hosted as its ..._cimtint sibling and THIS composite's
                // key points at the sibling — the raw sprite stays intact
                // for every untinted consumer. The block channel only: the
                // item quad path passes no table (the tint rows are measured
                // on block-state cells; an item icon's lighting is its own
                // surface).
                String hosted = hostSprite(jars, c[0], entries, warnings);
                double[] tint = tintTable == null ? null : tintTable.get(c[0]);
                if (tint != null) {
                    String sibling = bakeTintedSprite(jars, c[0], tint, entries, warnings);
                    if (sibling != null) {
                        hosted = sibling;
                    }
                }
                // STATE-KEYED tint route (the rows keyed by the STATE): the
                // quad meshes the DT/BOP states share with vanilla blocks —
                // the per-tex table never carries minecraft-namespace rows,
                // so this is the only bake that reaches them. Each state
                // re-hosts its own suffixed sibling (_cimtint_s<hash>), the
                // shared raw texture keeps serving the vanilla consumer.
                if (!hosted.contains(TINT_SUFFIX)) {
                    double[] stint = stateTintFor(stateKey, tintTable);
                    if (stint != null) {
                        String sib = bakeTintedSprite(jars, c[0], stint,
                                TINT_SUFFIX + "_s" + stateHash(stateKey), entries, warnings);
                        if (sib != null) {
                            hosted = sib;
                        }
                    }
                }
                if (alphaMaterial != null) {
                    hosted = normalizeMaterialAlpha(jars, hosted, alphaMaterial, entries);
                }
                textures.put(key, hosted);
            }
            List<ObjMesh.Vert> verts = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                int o = 3 + i * 5;
                double[] p = {Double.parseDouble(c[o]), Double.parseDouble(c[o + 1]), Double.parseDouble(c[o + 2])};
                double[] uv = {Double.parseDouble(c[o + 3]), Double.parseDouble(c[o + 4])};
                verts.add(new ObjMesh.Vert(p, uv, vertex, vertex));
                vertex++;
            }
            float[][] colors = null;
            if (c.length >= 35) {
                // 14-dp THE SOLID-LAYER ALPHA TRAP: the vanilla liquid renderer
                // emits vertex alpha 0 on the SOLID/CUTOUT chunk layers (the
                // opaque shaders ignore the vertex alpha — the truth renders the
                // texture opaque). The tile bake premultiplies the captured
                // alpha, so a literal 4-channel row bakes an INVISIBLE
                // composite: the #310/14-dl fluid giants (chocolate 1039K,
                // honey 761K) measured as EMPTY CASES at PLACED rig cmds — the
                // 14-dl run proved the phase dead (self_ae 0) while the
                // truth-vs-ours ae stayed structural, and the artifact
                // forensics (the ours full-page shots + the sheet-pixel
                // sampling at the composite's UVs + the mesh rows' alpha
                // columns) named the zero-alpha premultiply exactly. The
                // vertex alpha is honored on the TRANSLUCENT layer only (the
                // brine-class fluids whose captured alphas carry the real
                // opacity); on solid/cutout the texture's own alpha rules.
                // 14-dr THE LEGACY-ROW ZERO-ALPHA TRAP: the 14-dp guard kept
                // honoring the alpha columns on the 39/41-col rows (no
                // explicit captured material — "only an explicit captured
                // chunk material proves that alpha was ignored"). Run
                // 42839844310 measured the SAME invisible-empty signature on
                // a 41-col BLOCK capture: biomesoplenty:huge_lily_pad, item
                // page cell ae 211987, the ours cell EMPTY — the pack's
                // objcut sheet1 tiles at the composite's UV rects carry
                // RGB 45,77,36 (the pad's own green) with ALPHA 0.0 x4 (the
                // sheet-pixel sampling), i.e. the legacy rows ride the same
                // chunk-pipeline alpha-0 emission the liquid rows do. The
                // vertex alpha is honored ONLY on the rows that name their
                // shader AND name translucent; every legacy row (39/41 col,
                // the chunk/BER capture shape) lets the texture's own alpha
                // rule. Real captured translucency always rides the explicit
                // material rows (liquid or static chunk capture); the
                // captured-alpha selftest keeps covering both.
                boolean preserveAlpha = (c.length == 40 || c.length == 42 || c.length == 48)
                        && faceMaterial.equals("translucent");
                colors = new float[4][preserveAlpha && c.length >= 39 ? 4 : 3];
                for (int i = 0; i < 12; i++) {
                    colors[i / 3][i % 3] = Float.parseFloat(c[23 + i]);
                }
                if (preserveAlpha && c.length >= 39) {
                    for (int i = 0; i < 4; i++) {
                        colors[i][3] = Float.parseFloat(c[35 + i]);
                    }
                }
            }
            // 14-e330 THE ZERO-AREA ROW SKIP (the slice-24 P3 hygiene): the
            // captured zero-thickness boxes' top/bottom/side faces collapse
            // to a LINE (the Newell normal is the zero vector) — materialized
            // they become ZERO-HEIGHT rects (from == to) that bake as dead
            // quads and render nothing. The e330 census measured 15,968 such
            // rows of the 755,286 seed rows (2.114%) — 20 per standing
            // hanging-sign wrapper, 4 per wall wrapper, all of the sign/BER
            // class's capture weight. The skip sits AFTER the light census
            // (the dominant light pair's weights stay exactly today's) and
            // BEFORE faces/rowKeys/faceMaterials/flags grow — the emission
            // loop and registerUnlitBlockLayers's positional lists never see
            // the dead face, and the row's sprite key still hosts first if it
            // was first (the qN numbering stays byte-stable for every mesh
            // whose degenerate rows share a sprite with real ones — every
            // measured sign mesh does).
            if (ObjMesh.zeroArea(verts)) {
                continue;
            }
            faces.add(new ObjMesh.Face(verts, "#" + key, colors));
            rowKeys.add(key);
            // 14-cz.1: the row's captured light pair rides the flags — the
            // tint gate needs it (block light > 0 = the lightmap was active
            // in truth; (15,15) = the mod light-override quads the truth
            // renders fullbright — both keep the raw fullbright replay).
            // 15-e61 THE PER-VERTEX FLAGS: the gradient tail's vertices 1..3
            // pairs ride slots 4..9 (-1 each on every flat row — the whole
            // flag array grows, the first four slots keep today's bytes).
            int rowBlock = -1;
            int rowSky = -1;
            int[] pair2 = rowLightPair(c);
            if (pair2 != null) {
                rowBlock = pair2[0];
                rowSky = pair2[1];
            }
            int[] gradient = rowLightGradient(c);
            flags.add(new int[]{Integer.parseInt(c[1]), Integer.parseInt(c[2]), rowBlock, rowSky,
                    gradient == null ? -1 : gradient[0], gradient == null ? -1 : gradient[1],
                    gradient == null ? -1 : gradient[2], gradient == null ? -1 : gradient[3],
                    gradient == null ? -1 : gradient[4], gradient == null ? -1 : gradient[5]});
        }
        if (faces.isEmpty()) {
            return null;
        }
        long bestPair = -1;
        {
            long best = -1;
            int bestN = -1;
            for (var e : litCounts.entrySet()) {
                if (e.getValue() > bestN) {
                    bestN = e.getValue();
                    best = e.getKey();
                }
            }
            bestPair = best;
            if (lightOut != null && lightOut.length >= 3) {
                if (best >= 0) {
                    lightOut[0] = (int) (best / 16);
                    lightOut[1] = (int) (best % 16);
                } else {
                    lightOut[0] = -1;
                    lightOut[1] = -1;
                }
                lightOut[2] = hasFullbright ? 1 : 0;
            }
        }
        // 15-e43d THE CENSUS'S OWN WIRE (the dead-condition fix): the local
        // litBlock/litSky stayed -1 forever — the 14-e19 per-quad ratio
        // path and the 15-e43 light bake both read them and never fired
        // (the mechanism's own census ran, the pin never reached the
        // readers). The wire SCOPES to the measured families via the
        // lightRatioScope law (the funnel anchor first; the broad
        // activation = the ladder's own receipt — the ratio tints' blast
        // radius stays measured-first).
        if (bestPair >= 0 && lightRatioScope(stateKey)) {
            litBlock = (int) (bestPair / 16);
            litSky = (int) (bestPair % 16);
        }
        double k = ObjMesh.fitElements(faces);
        // 14-da TINT GATE v2 (the P&L of runs 42500812578 = 14-cy.1, 42504059937
        // = 14-cz blanket, 42507122046 = 14-cz.1 row gate): the tint is a
        // MESH-level decision. The truth renders a captured mesh's quads under
        // ONE corridor environment; the 14-cz.1 per-row gate left the machines'
        // (0,15) rows fullbright next to their tinted (8,15) rows — an internal
        // face contrast the truth does not have (mekanism stayed at 195 RED,
        // exactly the pre-tint count). Measured evidence classes:
        // - a mesh with ONE constant pair tints iff the pair sits in the
        //   machine-glow band 6 < block < 15 (the isotopic centrifuge class);
        //   the constant (0,15) wall/door/webbing classes were green on the
        //   raw replay (the gate's luma normalization absorbs a uniform shade
        //   delta) and the constant (5,15) nixie casing is a shade-disabled
        //   BE render the captured shade constants over-dim (the blanket/gate
        //   runs both cost ~35 nixie cells vs the untinted baseline);
        // - a NON-constant mesh with any scene-lit row (block > 0, not the
        //   (15,15) mod light-override art) = the truth shaded the whole
        //   mesh: tint EVERY row except the (15,15) art and the legacy
        //   no-tail rows (the run 42504059937 blanket flipped the machine
        //   pages green, mekanism 212 -> 165).
        boolean meshSceneLit = false;
        int constBlock = -2;
        int constSky = -2;
        boolean meshConstant = true;
        for (int[] f : flags) {
            if (f[2] < 0) {
                continue; // legacy row, no captured tail
            }
            if (f[2] > 0 && !(f[2] == 15 && f[3] == 15)) {
                meshSceneLit = true;
            }
            if (constBlock == -2) {
                constBlock = f[2];
                constSky = f[3];
            } else if (constBlock != f[2] || constSky != f[3]) {
                meshConstant = false;
            }
        }
        // 14-ea4 THE AMBIENT-SHADE TINT GATE: a NON-constant mesh with NO
        // scene-lit row still carries the truth's shading in its captured
        // RGB — the directional block shade constants (the measured vault
        // class: create:item_vault[axis=z,large=true], the capture rows sit
        // at block-light 0 with sky 11-15 and carry bottom/top 0.498,
        // north/south 0.8, east/west 0.478) ride the capture while the raw
        // unlit planes render fullbright — luma_fit=false at ae 474822
        // (create-p207 c4r1). The old discriminator demanded a block > 0
        // row; the dark-cell class has none. A non-constant mesh with ANY
        // tailed non-fullbright row now shades its tailed non-fullbright
        // rows by their captured RGB. The constant (0,15) wall/webbing
        // class (measured green raw) is untouched — its light pairs don't
        // vary; the (15,15) art and the legacy no-tail rows stay raw.
        boolean meshShaded = meshSceneLit;
        if (!meshShaded && !meshConstant) {
            for (int[] f : flags) {
                if (f[2] >= 0 && !(f[2] == 15 && f[3] == 15)) {
                    meshShaded = true;
                    break;
                }
            }
        }
        // 14-ea5 THE INTERNAL-CONTRAST TINT (the ae2 storage/workbench/port
        // family, run 43410920600): a CONSTANT dark-cell mesh (block == 0,
        // one light pair) whose captured rows are FLAT pure multipliers with
        // DIFFERENT means carries the directional shade table in the means
        // (the measured 1k_crafting_storage capture: two (0,15) rows at
        // 0.8 and 0.478 = the north/south vs east/west constants) — the raw
        // replay renders both rows at ONE corridor light, the internal face
        // contrast the truth has is missing, and no single luma scale can
        // map uniform to non-uniform: luma_fit=false at ae 330-580k. A flat
        // row is a pure multiplier (the rowShadeTint flatness refusal guards
        // the art rows), so differing flat means are shade, not sprite
        // brightness. Fire when >= 2 flat tailed rows spread more than the
        // wobble band. THE FLAG IS SEPARATE from meshShaded on purpose: the
        // constant branch keeps its machine-glow band law (rb > 6 — the
        // measured nixie (5,15) casing exemption, whose meshSceneLit is
        // already true and must NOT leak into a tint), and internalContrast
        // ORs into exactly that branch. The uniform-mean class (the green
        // wall/webbing replay) stays raw; the (15,15) art and the legacy
        // no-tail rows never tint.
        boolean internalContrast = false;
        if (!meshSceneLit && meshConstant && constBlock == 0) {
            double mn = 2.0;
            double mx = -1.0;
            int flatRows = 0;
            for (int i = 0; i < flags.size(); i++) {
                if (flags.get(i)[2] < 0 || (flags.get(i)[2] == 15 && flags.get(i)[3] == 15)
                        || flags.get(i)[1] >= 0) {
                    continue;
                }
                float[][] cs = faces.get(i).colors();
                if (cs == null || cs.length < 4 || cs[0].length < 3) {
                    continue;
                }
                double[] mean = rowMeanOf(faces.get(i));
                if (mean == null) {
                    continue;
                }
                double m = (mean[0] + mean[1] + mean[2]) / 3;
                flatRows++;
                mn = Math.min(mn, m);
                mx = Math.max(mx, m);
            }
            // THE SHADE-TABLE SIGNATURE (the measured captures: the ae2
            // crafting storage 0.8/0.478, the cell workbench 1.0/0.8/0.8,
            // the bop black_sandstone_wall 0.498/1.0/0.8 — every dark-cell
            // (0,15) capture carries the vanilla directional table and the
            // raw replay's missing internal contrast measured RED at
            // ae 63-580k on run 43410920600): >= 2 tailed rows whose means
            // spread beyond the wobble band = the directional shade. The
            // replay: FLAT rows ride their captured constant tints (the
            // identity rows stay raw by the rowShadeTint refusal), the
            // per-vertex gradient rows bake their means into the sprite
            // siblings. A UNIFORM-mean mesh stays raw (the luma's job).
            if (flatRows >= 2 && mx - mn > 0.02) {
                internalContrast = true;
            }
        }
        JsonArray elements = new JsonArray();
        // 14-cz: the captured per-quad RGB (the truth's final shaded color —
        // the vanilla block shade constants, flat per row) rides the matching
        // composite child as a `minecraft:constant` node tint.
        List<double[]> elementTints = new ArrayList<>();
        // 14-e19 THE PER-QUAD LIGHT RATIO: the residual's owner after the e17
        // (the ae2 quartz walls' luma 1.52, the machines' 1.6 — the display's
        // FLAT pin vs the truth's SMOOTH per-face light). The captured light
        // tail is per-quad (the flags' rowBlock/rowSky); the ratio against
        // the mesh's own dominant pair approximates the per-face light the
        // truth rendered, and the unlit child's constant tint multiplies it
        // onto the pinned display. Conservative: only where no shade tint
        // already owns the row.
        List<double[]> elementLightTints = new ArrayList<>();
        List<String> elementMaterials = new ArrayList<>();
        for (int i = 0; i < faces.size(); i++) {
            // A non-planar source quad emits multiple triangles. All pieces
            // inherit this face's metadata; output indices are not face IDs.
            // Biome-tinted rows keep the existing texture-bake channel: their
            // captured RGB may already carry the tint multiply.
            int[] rowFlags = flags.get(i);
            int rb = rowFlags[2];
            int rs = rowFlags[3];
            // ObjMesh.toElements routes every colored face through Cell.render,
            // which already bakes its per-vertex RGB. Native composite node
            // tints are active (43712291665): repeating that RGB darkens twice.
            boolean capturedColorsBaked = faces.get(i).colored();
            boolean tintRow = !capturedColorsBaked && rowFlags[1] == -1 && rb >= 0 && !(rb == 15 && rs == 15)
                    && (meshConstant ? (rb > 6 || internalContrast) : meshShaded);
            double[] rowTint = tintRow ? rowShadeTint(faces.get(i)) : null;
            // 14-ea5 THE MEAN-BAKE FALLBACK: a firing row whose captured
            // colors are NON-flat (the chunk pipeline bakes shade+AO per
            // VERTEX — the measured 1k_crafting_storage capture mixes 0.8
            // and 0.478 inside one quad) cannot ride the constant node tint
            // (one ARGB per node; the flatness refusal rejects the mean).
            // The vertex colors are still pure shading multipliers (the art
            // rides the sprite; the biome rows are excluded by the tintindex
            // gate), so the row's mean replays through the TINT-BAKE channel:
            // the sprite re-hosts as its _cimtint_m<hex-mean> sibling
            // premultiplied by the mean and THIS row's faces rebind. The
            // intra-quad gradient collapses to its mean — the per-face
            // contrast lands exact, the residual stays inside the wobble
            // band. Skipped when the sprite already rides a tint sibling
            // (one multiply per pixel, never two) or the mean is identity.
            // 14-df CORRIDOR RING ROUTE (visual-rings.tsv): the captured
            // shade constants were recorded under the seed scene's light
            // pair; the gallery corridor renders the same ambient-lit rows
            // darker (the wall's directional/ambient contribution —
            // ours/truth 2.5-3x on the casing class, the frames matching at
            // identity). The ring factor scales the row's CURRENT node
            // factor (the gate's captured tint where the gate applied one,
            // 1.0 where it did not — the legacy/non-flat rows render raw):
            // final = current x measured_ratio lands exactly on the target
            // because the ratio was measured on top of that same render.
            double[] ring = ringTable == null || ringTable.isEmpty()
                    ? null : ringLookup(ringTable, stateKey);
            if (ring != null) {
                rowTint = ringTint(faces.get(i), rowFlags, ring, rowTint);
            }
            // 14-ea5 the mean-bake fallback (see the census comment): a firing
            // row the constant-tint refusal rejected (non-flat chunk-baked
            // shade) replays its mean through the tint-bake sibling instead.
            // THE WITHIN-ROW GRADIENT trigger: a row whose OWN vertex colors
            // spread carries the chunk-baked shade+AO across the quad's
            // corners (the measured crafting-storage capture mixes 0.8/0.478
            // inside ONE quad — the between-row spread is ZERO there) — no
            // mesh-level gate can see it and no luma scale can map it, so
            // the row fires its own bake. The fullbright art, the biome
            // rows and the legacy no-tail rows stay raw.
            boolean rowGradient = false;
            if (rowFlags[1] == -1 && rb >= 0 && !(rb == 15 && rs == 15) && rowFlags[0] == 0) {
                float[][] cs = faces.get(i).colors();
                if (cs != null && cs.length >= 4 && cs[0].length >= 3) {
                    float cmn = 2f;
                    float cmx = -1f;
                    for (float[] cv : cs) {
                        for (float cval : cv) {
                            cmn = Math.min(cmn, cval);
                            cmx = Math.max(cmx, cval);
                        }
                    }
                    rowGradient = cmx - cmn > 0.02f;
                }
            }
            String meanKey = null;
            if (!capturedColorsBaked && (tintRow || rowGradient) && rowTint == null && rowFlags[1] == -1 && rowFlags[0] == 0) {
                double[] mean = rowMeanOf(faces.get(i));
                String hosted = rowKeys.get(i) == null ? null : textures.get(rowKeys.get(i));
                if (mean != null && hosted != null && !hosted.contains(TINT_SUFFIX)
                        && (mean[0] < 0.995 || mean[1] < 0.995 || mean[2] < 0.995)) {
                    String suffix = TINT_SUFFIX + "_m" + Integer.toHexString(
                            (Math.max(0, Math.min(255, (int) Math.round(mean[0] * 255))) << 16)
                                    | (Math.max(0, Math.min(255, (int) Math.round(mean[1] * 255))) << 8)
                                    | Math.max(0, Math.min(255, (int) Math.round(mean[2] * 255))));
                    String sib = bakeTintedSprite(jars, hosted, mean, suffix, entries, null);
                    if (sib != null) {
                        meanKey = "m" + textures.size();
                        textures.put(meanKey, sib);
                    }
                }
            }
            // 15-e43 THE LIGHT-RATIO BAKE (the e42 receipt's lever): the
            // rows whose captured pair is BRIGHTER than the mesh's dominant
            // pin (the 14-e19 ratio's 1.0 clamp kills the brightening — the
            // vanilla tint's 0-1 range) bake the ratio into the tint-bake
            // sibling (the 14-ea5 mean-bake's own machinery with the ratio
            // as a scalar multiplier). The measured-family scope rides the
            // lightRatioScope law; the row's faces rebind to the baked
            // sibling; the light tint stays null (the bake owns the
            // brightness, never a double multiply). THE ANCHOR'S OWN
            // CENSUS: 6 of the 58 rows (the tube's brass plates) ride
            // (0,15) against the dominant (0,14) — ratio 1.0714 the clamp
            // kills today. 15-e60 THE WIDENING: the dig's real-dump census
            // names the barnacles family (the 25 minority-pin reference
            // rows are ALL biomesoplenty:barnacles — the multi-pin mesh
            // law: dim minorities at (0,14)/(1,15) ride the SAME meshes as
            // the bright (3,15) minorities, e.g. {'0/15': 132, '0/14': 12}
            // and {'1/15': 17, '2/15': 118, '3/15': 9}).
            String lightBakeKey = null;
            // 15-e61 THE PER-VERTEX LIGHT GRADIENT (the e60 pre-registration's
            // leg b — the dig's REAL rebuild residual): a row whose gradient
            // tail carries 4 distinct (block, sky) pairs replays its WITHIN-quad
            // gradient through the texture bake — the per-vertex ratios
            // interpolate barycentrically over the quad's own uv window (the
            // 14-cz color law's own route; the truth's GPU splits the quad
            // along the same (0,2) diagonal the vertex order implies). The
            // uniform routes (the 14-e19 clamp tint, the 15-e43 bright bake)
            // stay OFF for a baked row — the bake owns the brightness, never
            // a double multiply. PARKED behind LIGHT_GRADIENT_LIVE: the flip
            // rides the ORBIT judge (the shot budget's return). 15-e62 THE
            // MEASURED SCOPE: the dig's census landed (34,271 gradient quads,
            // 4.5%, 745 families) and the blast radius rides the measured
            // leaders only — a stateKey the dig's census named bakes when the
            // flag flips; the census's long tail stays OUT until the judge
            // names it (the e47 wrong-surface lesson's own law).
            boolean rowLightGradient = LIGHT_GRADIENT_LIVE && lightGradientScope(stateKey)
                    && rowFlags.length >= 10 && rowFlags[4] >= 0;
            String gradientKey = null;
            // the pin = the mesh's OWN dominant census (bestPair — the 14-cy
            // law's statistic, computed unconditionally); the 15-e43d
            // scope-gated litBlock/litSky wire stays the UNIFORM tints' law
            // — the gradient bake's blast radius is the flag itself, so its
            // pin rides the census directly (a non-scoped stateKey still
            // bakes when the flag flips — the fixture's own receipt)
            if (rowLightGradient && rowTint == null && meanKey == null && rowFlags[1] == -1
                    && bestPair >= 0) {
                int pinSum = Math.max(1, (int) (bestPair / 16) + (int) (bestPair % 16));
                double[] factors = new double[4];
                boolean spread = false;
                for (int vi = 0; vi < 4; vi++) {
                    int b = vi == 0 ? rowFlags[2] : rowFlags[2 + vi * 2];
                    int s = vi == 0 ? rowFlags[3] : rowFlags[3 + vi * 2];
                    if (b < 0 || s < 0) {
                        factors = null;
                        break;
                    }
                    factors[vi] = Math.max(0.0, Math.min(2.0, (b + s) / (double) pinSum));
                    if (vi > 0 && factors[vi] != factors[0]) {
                        spread = true;
                    }
                }
                String hosted = rowKeys.get(i) == null ? null : textures.get(rowKeys.get(i));
                if (factors != null && spread && hosted != null && !hosted.contains(TINT_SUFFIX)) {
                    double[][] uvCorners = new double[4][2];
                    List<ObjMesh.Vert> rv = faces.get(i).verts();
                    for (int vi = 0; vi < 4 && vi < rv.size(); vi++) {
                        uvCorners[vi] = rv.get(vi).uv();
                    }
                    String sig = gradientSignature(factors, uvCorners);
                    String suffix = TINT_SUFFIX + "_g" + Integer.toHexString(sig.hashCode());
                    String sib = bakeGradientSprite(jars, hosted, factors, uvCorners, suffix, entries, null);
                    if (sib != null) {
                        gradientKey = "g" + textures.size();
                        textures.put(gradientKey, sib);
                    }
                }
            }
            // the captured colors carry the SHADE (orthogonal to the
            // lightmap pin's delta) — the light bake composes on top of
            // them, so the capturedColorsBaked gate does NOT apply here
            if (rowTint == null && meanKey == null && !rowLightGradient
                    && rowFlags[1] == -1 && rb >= 0 && rs >= 0 && litBlock >= 0 && litSky >= 0
                    && (rb + rs) > litBlock + litSky && lightRatioScope(stateKey)) {
                double ratio = (rb + rs) / (double) Math.max(1, litBlock + litSky);
                String hosted = rowKeys.get(i) == null ? null : textures.get(rowKeys.get(i));
                if (hosted != null && !hosted.contains(TINT_SUFFIX)) {
                    float factor = (float) Math.min(ratio, 2.0);
                    String suffix = TINT_SUFFIX + "_l" + Integer.toHexString(
                            Math.max(1, Math.min(255, (int) Math.round(factor * 128.0))));
                    String sib = bakeTintedSprite(jars, hosted, new double[]{factor, factor, factor},
                            suffix, entries, null);
                    if (sib != null) {
                        lightBakeKey = "l" + textures.size();
                        textures.put(lightBakeKey, sib);
                    }
                }
            }
            for (var value : ObjMesh.toElements(List.of(faces.get(i)), k)) {
                JsonObject el = value.getAsJsonObject();
                if (flags.get(i)[0] == 0) {
                    // These fields alone do not disable ITEM shader diffuse.
                    el.addProperty("shade", false);
                    el.addProperty("shade_direction_override", "up");
                }
                if (flags.get(i)[1] >= 0 && el.has("faces")) {
                    el.getAsJsonObject("faces").getAsJsonObject("south")
                            .addProperty("tintindex", flags.get(i)[1]);
                }
                if (meanKey != null && el.has("faces")) {
                    for (var fe2 : el.getAsJsonObject("faces").entrySet()) {
                        JsonObject f2 = fe2.getValue().getAsJsonObject();
                        if (f2.has("texture") && f2.get("texture").getAsString().equals("#" + rowKeys.get(i))) {
                            f2.addProperty("texture", "#" + meanKey);
                        }
                    }
                }
                if (gradientKey != null && el.has("faces")) {
                    for (var fe2 : el.getAsJsonObject("faces").entrySet()) {
                        JsonObject f2 = fe2.getValue().getAsJsonObject();
                        if (f2.has("texture") && f2.get("texture").getAsString().equals("#" + rowKeys.get(i))) {
                            f2.addProperty("texture", "#" + gradientKey);
                        }
                    }
                }
                if (lightBakeKey != null && el.has("faces")) {
                    for (var fe2 : el.getAsJsonObject("faces").entrySet()) {
                        JsonObject f2 = fe2.getValue().getAsJsonObject();
                        if (f2.has("texture") && f2.get("texture").getAsString().equals("#" + rowKeys.get(i))) {
                            f2.addProperty("texture", "#" + lightBakeKey);
                        }
                    }
                }
                elements.add(el);
                elementTints.add(rowTint);
                if (rowTint == null && gradientKey == null && rb >= 0 && rs >= 0 && litBlock >= 0 && litSky >= 0
                        && !(rb == litBlock && rs == litSky)) {
                    int pinSum = Math.max(1, litBlock + litSky);
                    double ratio = Math.max(0.0, Math.min(1.0, (rb + rs) / (double) pinSum));
                    double v = Math.round(ratio * 255.0) / 255.0;
                    elementLightTints.add(new double[]{v, v, v});
                } else {
                    elementLightTints.add(null);
                }
                elementMaterials.add(faceMaterials.get(i));
            }
        }
        // a re-hosted sprite exists only in the pack, not in any jar
        // 14-e281: the wall channel rides the screen-grid tile snap —
        // the gallery block lane only, and only at the identity shrink
        // (k > 1 rescales the frame and breaks the snap's depth map).
        // 15-e49 THE TEXEL-RECT SCOPE (the timber_brace pivot's leg): the
        // screen-grid tile pre-quantizes the sprite's texel lattice (the
        // 61px full-cell slot = 3.8125 px/texel vs the truth's live
        // 3.783 px/texel sampling) — the measured +1px median frame-opening
        // drift and the ae riding every texel boundary. The texel-grid
        // route (ObjMesh TEXEL_SNAP_EPS law) rides the family first, the
        // honest ladder's per-family scope (the funnel routes' own law) —
        // the MEASURED family only (the 49-row timber_brace census); the
        // timber_cross_brace sibling (16 rows, the same frame_block loader)
        // rides the pre-registered widening leg after the judge's read.
        boolean texelRectScope = block && k == 1 && stateKey.contains("timber_brace");
        // 15-e51 THE PALM DOOR WIDENING (the pre-registered leg after the e51
        // dissection's judge-free read): the family's own dissection names the
        // SAME screen-grid pre-quantization class the brace named, on a
        // HIGHER-frequency surface. The measured read (the e50 receipt
        // flight's own judge pack, the 36 RED rows mean ae 94406): the
        // broad-area mid band carries 51.1% of the family ae at 78.0 ae/px
        // and the top band 36.8% at 48.7 ae/px — NOT a thin-line class; the
        // texel split hole 102.1 / weave 90.7 / frame 70.5 ae/px concentrates
        // nothing; the rotation audit (the 8-variant bs4 full search on all
        // 36 REDs) REFUTES the open-face rotation class — ours' winning
        // variant matches truth's on every confident row (SAME 16/17 on the
        // open rows, the per-facing modes agree) and ours' correlation is
        // SYSTEMATICALLY WEAKER on the same-variant rows (0.45 vs 0.50,
        // 0.38 vs 0.57, 0.35 vs 0.42) — the phase-scramble signature: ours'
        // weave lattice re-quantizes to the screen-grid tile's integer
        // lattice (3.8125 px/texel vs the truth's live 3.783 px/texel) and
        // the high-frequency weave rides every boundary. The holes'
        // behind-content hypothesis is REFUTED at the same time: the atlas
        // sprite's alpha-0 texels DO carry a baked under-color (137.8/93.5/
        // 38.3) but ours' hole color sits |4.5/33.4/87.4| away from it (the
        // B channel off by 87) and tracks the truth's hole color instead
        // (|4.4/3.5/2.7|, both sides vary per crop: unique colors 13 vs 15,
        // cross-crop std comparable) — the holes are honest windows in BOTH
        // renders. The 14-bs exact-pixel route does NOT carry the family
        // (the DOOR_SPRITE pattern lists the create doors + the ae2 quartz
        // only), so the palm rides the legacy screen-grid slot today and the
        // e49 texel-grid route is its named lever. The vanilla atlas hosts
        // the door halves as separate 16x16 sprites (door_bottom/door_top)
        // with integer uv bounds, so the TEXEL_SNAP_EPS gate passes for the
        // closed faces, the 3/16 edge windows and the open-state rotated
        // faces alike. Per-family scope law unchanged: the palm joins on its
        // OWN measured census, the other families keep the legacy slot
        // pending their own dissections.
        if (block && k == 1 && stateKey.contains("biomesoplenty:palm_door")) {
            texelRectScope = true;
        }
        ObjMesh.materialize(elements, textures, sprite -> {
            byte[] hosted = entries.get(spritePathPng(sprite));
            return hosted != null ? hosted : readPngFromJars(jars, spritePathPng(sprite));
        }, WRAPPER_NS, entries, warnings, block && k == 1, texelRectScope);
        // 14-bs: the door sprites sample their own exact tiles (the atlas
        // layouts/mip chains differ between the legs) — the q-path composites
        // carry the same direct sprite windows
        bakeFaceTiles(elements, textures, jars, entries, warnings);
        JsonObject wrapper = new JsonObject();
        wrapper.addProperty("parent", "minecraft:block/block");
        // 14-bv: the cutout render type — the composites inherit the block/block
        // SOLID layer where the transparent PNG pixels render their RGB (the
        // framed-glass panes, the window glass, the scaffold and DT-leaf holes
        // all measured BLACK panes at ae 60K-693K); the cutout discards the
        // alpha<0.1 pixels and the see-through classes render the wall behind.
        // 14-bz CHANNEL SPLIT (measured #230): the ITEM quads must ride the
        // TRANSLUCENT sheet, not cutout — the truth's item pages render real
        // items through the vanilla item sheet (alpha BLEND, soft pixels mix
        // with the backdrop), while a cutout composite BINARY-discards the
        // faint texels and every soft-alpha item fell off the gate the moment
        // the 14-by tile alpha landed (create:experience_block 63K,
        // experience_nugget 65K — green on the #229 opaque-black tiles by
        // accident: the dark wall made the black-mix look like the blend).
        // The block channel keeps cutout: the truth renders its blocks on the
        // chunk cutout layer (binary), the alpha=0 holes discard on BOTH legs.
        wrapper.addProperty("render_type", "minecraft:" + material);
        if (!block) {
            // THE GUI DISPLAY, now CONDITIONAL (the 14-e299 quad-path fix):
            // the #302 identity served the era the dump was believed gui-
            // framed; the code fact is ItemDisplayContext.NONE (the model-
            // space mesh). The block-model items carry their chain gui
            // display (the vanilla block/block iso the truth inventory
            // renders) — emit it; the display-less chains keep the identity.
            // The item PAGE renders ride display-entity contexts (fixed) —
            // the wrapper carries no fixed override, the parent's applies,
            // unchanged.
            JsonObject gui;
            if (itemGuiDisplay != null) {
                gui = itemGuiDisplay.deepCopy();
            } else {
                gui = new JsonObject();
                JsonArray rot = new JsonArray();
                rot.add(0); rot.add(0); rot.add(0);
                gui.add("rotation", rot);
                JsonArray tr = new JsonArray();
                tr.add(0.0); tr.add(0.0); tr.add(0.0);
                gui.add("translation", tr);
                JsonArray sc = new JsonArray();
                sc.add(1.0); sc.add(1.0); sc.add(1.0);
                gui.add("scale", sc);
            }
            JsonObject display = new JsonObject();
            display.add("gui", gui);
            wrapper.add("display", display);
            // THE 14-e303 GUI LIGHT LAW (the quad path): the wrapper carries
            // the chain-resolved gui_light — vanilla item/generated resolves
            // "front", block/block "side". The inherited side re-shaded the
            // flat sprites by a uniform x0.52 in GUI (the measured truth/ours
            // x1.92, MAD 0.004-0.011, on bop_icon/blood_bucket/clover/
            // barnacles/burning_blossom/brimstone_cluster) while the same
            // wrappers measured GREEN on the wall lane (ae 16-56k) — the
            // world contexts ignore gui_light, the GUI does not.
            // 14-e308 THE FORCED-FRONT COMPLETION: the #663 inv lane measured
            // the NULL-chain quads items (the ae2 memory_card, the
            // supplementaries cannon_boats/way_signs — the chains parented to
            // BLOCK models carry no gui_light anywhere, the wrapper inherited
            // block/block's side) at the same UNIFORM x1.92 (20 slots, mad <=
            // 0.008). The captured plane = the item context's own flat law —
            // the vanilla item GUI renders front-fullbright regardless of the
            // chain's parent model — so the null chain forces "front" too.
            wrapper.addProperty("gui_light", itemGuiLight != null ? itemGuiLight : "front");
        }
        JsonObject texObj = new JsonObject();
        for (Map.Entry<String, String> t : textures.entrySet()) {
            texObj.addProperty(t.getKey(), t.getValue());
        }
        wrapper.add("textures", texObj);
        wrapper.add("elements", elements);
        recordScale(ref, k);
        entries.put(modelFile, wrapper.toString().getBytes(StandardCharsets.UTF_8));
        if (block) {
            registerUnlitBlockLayers(jars, wrapper, ref, k, entries, elementTints, elementMaterials, elementLightTints,
                    NativeKineticProbe.usesNativeNormals(stateKey, hash));
        }
        return ref;
    }

    // ------------------------------------------------- 14-e276 door compose --

    /** 14-e276: the quad dir's rows.tsv — bare state -> its {@code #q<hash>}
     * capture hashes in file order (the 14-dt multi-mesh list). Cached per
     * quadDir (reset in {@link #setQuadDir}). */
    private static Map<String, List<String>> doorQuadMap;

    private static Map<String, List<String>> doorQuadRows() throws IOException {
        if (doorQuadMap == null) {
            Map<String, List<String>> m = new java.util.HashMap<>();
            Path file = quadDir == null ? null : quadDir.resolve("rows.tsv");
            if (file != null && java.nio.file.Files.isRegularFile(file)) {
                for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                    int marker = line.indexOf("#q");
                    if (marker < 0) {
                        continue;
                    }
                    String hash = line.substring(marker + 2).trim();
                    if (!hash.isEmpty()) {
                        m.computeIfAbsent(line.substring(0, marker), k -> new ArrayList<>()).add(hash);
                    }
                }
            }
            doorQuadMap = m;
        }
        return doorQuadMap;
    }

    /**
     * 14-e276 THE OPEN-POSE DOOR COMPOSITION (the e47/e48 receipts, the
     * replay side). The captured open-pose mesh of a Create sliding door =
     * THE LEAF ONLY at the raw world frame — measured train_door
     * facing=north half=lower: [-13,0,12.5]->[3,16,15.5] (the leaf slid
     * 13 px west into the pocket) + [-13,15.968,12.5]->[3,31.968,15.5] (the
     * OTHER half's leaf, one row up on the wall). The truth's open cell
     * renders THE IN-CELL DOOR FRAME + the pocket opening + the leaf, and
     * the frame geometry is ABSENT from the capture — the leaf's world
     * frame is CORRECT (the truth's leaf is also out-of-cell), the disease
     * = the missing frame. The composed mesh = the CLOSED sibling's frame
     * rows (the closed capture = the full panel; its rows that do not
     * overlap the leaf's slid position) + the open mesh's leaf rows at
     * their raw coords, both normalized per half (see {@link #halfCellRows}).
     *
     * <p>Detection — ALL must hold, anything else returns null (= the raw
     * mesh, the pre-e276 replay): the state is the measured slider family
     * {@code create:{brass,framed_glass,train}_door} at {@code open=true}
     * with a {@code half} (the folding copper/andesite open pose FOLDS, it
     * does not slide); the mesh's coordinates extend past the cell; a
     * closed-pose sibling capture ({@code open=false}, otherwise the same
     * state) exists in rows.tsv with in-cell own-half content. The
     * closed-pose path never reaches the composition (its meshes are
     * in-cell) — e58d's 136 closed cells stay byte-identical.
     */
    static List<String> composeOpenDoorMesh(String stateKey, List<String> rows,
                                                    List<String> warnings) throws IOException {
        if (!isOpenSlidingDoorState(stateKey)) {
            return null;
        }
        // the leaf's slid-position box — the frame rows' exclusion test
        double[] leaf = meshAabb(rows);
        if (leaf == null || !pastCell(leaf)) {
            return null; // an in-cell open mesh is not the leaf-only shape
        }
        String closed = stateKey.replace("open=true", "open=false");
        List<String> closedRows = siblingMeshRows(closed, meshMaterial(rows));
        if (closedRows == null) {
            warnings.add("gallery: 14-e276 open-pose door has no matching closed-pose sibling mesh: " + stateKey);
            return null;
        }
        List<String> frame = halfCellRows(closedRows, stateKey.contains("half=upper"));
        if (frame.isEmpty() || !inCellXz(frame)) {
            warnings.add("gallery: 14-e276 closed-pose sibling has no in-cell own-half content: " + stateKey);
            return null;
        }
        List<String> leafRows = halfCellRows(rows, stateKey.contains("half=upper"));
        if (leafRows.isEmpty()) {
            warnings.add("gallery: 14-e276 open mesh has no own-half content: " + stateKey);
            return null;
        }
        List<String> out = new ArrayList<>();
        for (String row : frame) {
            if (!overlaps(row, leaf)) {
                out.add(row);
            }
        }
        out.addAll(leafRows);
        return out;
    }

    /**
     * 14-e276: the measured slider family at the OPEN pose. The 14-bq/14-ck
     * door grammar minus the folding copper/andesite doors (their open pose
     * is the 91-degree fold, not the slide — no closed-sibling frame law).
     */
    private static boolean isOpenSlidingDoorState(String state) {
        if (state == null || !state.startsWith("create:")) {
            return false;
        }
        int br = state.indexOf('[');
        if (br < 0) {
            return false;
        }
        String block = state.substring("create:".length(), br);
        if (!block.equals("brass_door") && !block.equals("framed_glass_door")
                && !block.equals("train_door")) {
            return false;
        }
        return state.contains("open=true")
                && (state.contains("half=lower") || state.contains("half=upper"));
    }

    /**
     * The closed-pose sibling mesh: rows.tsv's hashes for the closed state,
     * the same chunk material as the open mesh (the 14-dt multi-mesh law —
     * the door's panel and its window ride different render layers, each
     * pairs with its own closed mesh), rows.tsv order. Null when the closed
     * state has no capture or none of its meshes names this material.
     */
    private static List<String> siblingMeshRows(String closedState, String material) throws IOException {
        List<String> hashes = doorQuadRows().get(closedState);
        if (hashes == null || quadDir == null) {
            return null;
        }
        for (String hash : hashes) {
            Path file = quadDir.resolve(hash + ".tsv");
            if (!java.nio.file.Files.isRegularFile(file)) {
                continue;
            }
            List<String> rows = Files.readAllLines(file, StandardCharsets.UTF_8);
            if (meshMaterial(rows).equals(material)) {
                return rows;
            }
        }
        return null;
    }

    /**
     * 14-e276 THE PER-CELL HALF WINDOW: the walk-time door meshes span the
     * full 2-tall panel (y 0..32 anchored at the door's lower cell — the
     * measured double-mesh), so a half=upper state's mesh renders one row
     * up (the e46 (2) closed-cells' top-band class). half=lower keeps the
     * y 0..16 rows; half=upper keeps the y 16..32 rows translated -16 into
     * its own cell. The measured BER half offset (the upper half anchored
     * at y+0.998 = 15.968 px) straddles the seam inside the texel
     * tolerance.
     */
    private static List<String> halfCellRows(List<String> rows, boolean upper) {
        double lo = upper ? 16 - DOOR_CELL_TOL : -DOOR_CELL_TOL;
        double hi = upper ? 32 + DOOR_CELL_TOL : 16 + DOOR_CELL_TOL;
        List<String> out = new ArrayList<>();
        for (String line : rows) {
            double[] q = quadAabb(line);
            if (q == null || q[1] < lo || q[4] > hi) {
                continue;
            }
            out.add(upper ? shiftRowY(line, -16) : line);
        }
        return out;
    }

    /** The mesh's coordinate AABB over its parseable rows ({@code null} when
     * the mesh has none — the parse loop's 23-column gate). */
    private static double[] meshAabb(List<String> rows) {
        double[] box = null;
        for (String line : rows) {
            double[] q = quadAabb(line);
            if (q == null) {
                continue;
            }
            if (box == null) {
                box = q;
            } else {
                for (int a = 0; a < 3; a++) {
                    box[a] = Math.min(box[a], q[a]);
                    box[3 + a] = Math.max(box[3 + a], q[3 + a]);
                }
            }
        }
        return box;
    }

    /** One quad row's vertex-coordinate AABB (columns 3..22, x y z per
     * vertex), or null for a row the parse loop skips (&lt; 23 columns). */
    private static double[] quadAabb(String line) {
        String[] c = line.split("\t");
        if (c.length < 23) {
            return null;
        }
        double[] box = {Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE,
                -Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
        for (int i = 0; i < 4; i++) {
            int o = 3 + i * 5;
            for (int a = 0; a < 3; a++) {
                double v = Double.parseDouble(c[o + a]);
                box[a] = Math.min(box[a], v);
                box[3 + a] = Math.max(box[3 + a], v);
            }
        }
        return box;
    }

    /**
     * 14-e276 tolerance: one texel. The measured BER half offset straddle
     * (the upper leaf at y 15.968) sits inside it; model-grid noise does
     * not.
     */
    private static final double DOOR_CELL_TOL = 0.0625;

    /** Any vertex coordinate outside the cell — the leaf-only open-pose
     * shape's mark (the measured leaf at x -13, the other half at y 32). */
    private static boolean pastCell(double[] box) {
        return box[0] < -DOOR_CELL_TOL || box[1] < -DOOR_CELL_TOL || box[2] < -DOOR_CELL_TOL
                || box[3] > 16 + DOOR_CELL_TOL || box[4] > 16 + DOOR_CELL_TOL
                || box[5] > 16 + DOOR_CELL_TOL;
    }

    /** x/z in-cell (the y axis is windowed by construction). */
    private static boolean inCellXz(List<String> rows) {
        for (String line : rows) {
            double[] q = quadAabb(line);
            if (q == null) {
                continue;
            }
            if (q[0] < -DOOR_CELL_TOL || q[2] < -DOOR_CELL_TOL
                    || q[3] > 16 + DOOR_CELL_TOL || q[5] > 16 + DOOR_CELL_TOL) {
                return false;
            }
        }
        return true;
    }

    /** Strict AABB overlap — touching faces do not overlap (a trim flush
     * with the slid leaf's box survives the frame test). */
    private static boolean overlaps(String line, double[] box) {
        double[] q = quadAabb(line);
        if (q == null) {
            return false;
        }
        for (int a = 0; a < 3; a++) {
            if (q[a] >= box[3 + a] - 1e-6 || box[a] >= q[3 + a] - 1e-6) {
                return false;
            }
        }
        return true;
    }

    /** Re-emits the row with every vertex y translated by {@code dy} model
     * units (the vertex columns ride the parse loop's 3+i*5 layout). */
    private static String shiftRowY(String line, double dy) {
        String[] c = line.split("\t", -1);
        for (int i = 0; i < 4; i++) {
            int o = 3 + i * 5;
            c[o + 1] = Double.toString(Double.parseDouble(c[o + 1]) + dy);
        }
        return String.join("\t", c);
    }

    /** The mesh's chunk material: its first parseable row's named material,
     * the block legacy default (cutout) on the 39/41-column shapes — the
     * same rule the parse loop applies per row. */
    private static String meshMaterial(List<String> rows) {
        for (String line : rows) {
            String[] c = line.split("\t");
            if (c.length < 23) {
                continue;
            }
            if (c.length == 40 || c.length == 42) {
                return c[39];
            }
            return "cutout";
        }
        return "cutout";
    }

    /**
     * The 14-df ring row for a composite's state (the exact manifest string
     * first, then the canonical property order — the same rule
     * {@link #stateTintFor} carries), or null.
     */
    private static double[] ringLookup(Map<String, double[]> ringTable, String state) {
        if (ringTable == null || ringTable.isEmpty() || state == null) {
            return null;
        }
        double[] ring = ringTable.get(state);
        return ring != null ? ring : ringTable.get(canonicalState(state));
    }

    /**
     * The 14-df corridor ring tint of ONE captured row. The ambient-lit
     * discriminator is the captured mean RGB: the identity rows are the
     * fullbright frame/LED art the truth renders unshaded (the 14-de
     * frame-match measurement) — the ring route must not touch them; the
     * shaded rows (the casing/panel population the capture recorded at
     * 0.4-0.8) scale by the solved corridor factor. The base is the row's
     * CURRENT node factor — the gate's captured tint where the 14-da gate
     * applied one, 1.0 where it did not (the legacy rows without a light
     * tail and the non-flat rows the gradient refusal kept raw) — so the
     * composition lands exactly on the measured target. The (15,15)
     * mod-light-override rows stay fullbright (the 14-cz.1 law). Rows
     * without captured colors are out of reach of any tint route.
     */
    private static double[] ringTint(ObjMesh.Face face, int[] rowFlags,
                                     double[] ring, double[] rowTint) {
        if (face.tex() != null && face.tex().startsWith("~")) {
            // 14-dg guard: the captured runtime textures (the font glyph atlases
            // — the nixie TEXT rows) never rendered when the ring k was measured
            // (they dropped before the fix), so the dim-cluster ratio does not
            // describe them. The text must keep the fullbright brightness the
            // renderer recorded — the ring stays on its measured population.
            return rowTint;
        }
        int rb = rowFlags[2];
        int rs = rowFlags[3];
        if (rb == 15 && rs == 15) {
            return rowTint;
        }
        float[][] colors = face.colors();
        if (colors == null || colors.length < 4 || colors[0].length < 3) {
            return rowTint;
        }
        double[] mean = new double[3];
        for (int v = 0; v < 4; v++) {
            for (int ch = 0; ch < 3; ch++) {
                mean[ch] += colors[v][ch];
            }
        }
        for (int ch = 0; ch < 3; ch++) {
            mean[ch] /= 4;
        }
        if (mean[0] >= 0.995 && mean[1] >= 0.995 && mean[2] >= 0.995) {
            return rowTint; // the fullbright art population
        }
        double[] base = rowTint != null ? rowTint : new double[]{1.0, 1.0, 1.0};
        double[] out = new double[3];
        for (int ch = 0; ch < 3; ch++) {
            out[ch] = Math.max(0.0, Math.min(1.0, base[ch] * ring[ch]));
        }
        return out;
    }

    /**
     * The captured row's flat shaded RGB as a node tint — null when the row
     * carries no colors, is non-flat (a gradient needs per-vertex data the
     * item node cannot express) or sits at identity 1.0 (the green classes
     * keep byte-identical packs).
     */
    /**
     * The row's RAW mean RGB — the shading multiplier the captured vertex
     * colors carry. The chunk pipeline bakes the directional shade and the
     * ambient occlusion into the vertices (the art rides the sprite, the
     * biome rows carry the tintindex and are excluded upstream), so the
     * mean is a pure multiplier even when the row is NON-flat. Null when
     * the row has no colors (the legacy 23-col shape).
     */
    /**
     * 15-e61 the row shape law: VERTEX 0's captured (block, sky) pair.
     * Shapes (the tail optional on every producer): 39 = block capture
     * (no light); 40 = material@39 (no light); 41/47 = block capture +
     * light (block@39, sky@40); 42/48 = material@39 + light (block@40,
     * sky@41). The gradient shapes append vertices 1..3's pairs after
     * vertex 0's — the pair stays at the shape law's OWN columns (the
     * legacy last-two-columns read would silently name vertex 3 on a
     * 47/48 row). Null on every tail-less shape (the legacy pin).
     */
    static int[] rowLightPair(String[] c) {
        int len = c.length;
        if (len != 41 && len != 42 && len != 47 && len != 48) {
            return null;
        }
        int blockCol = (len == 42 || len == 48) ? 40 : 39;
        try {
            return new int[]{Integer.parseInt(c[blockCol].trim()),
                    Integer.parseInt(c[blockCol + 1].trim())};
        } catch (NumberFormatException bad) {
            return null;
        }
    }

    /**
     * 15-e61 the gradient tail: vertices 1..3's (block, sky) pairs on the
     * 47/48 shapes (six columns after vertex 0's pair), null on every
     * flat shape. The per-vertex WITHIN-quad gradient — the dig's REAL
     * rebuild residual, the light axis — rides these six columns.
     */
    static int[] rowLightGradient(String[] c) {
        int len = c.length;
        if (len != 47 && len != 48) {
            return null;
        }
        int base = len == 48 ? 42 : 41;
        int[] out = new int[6];
        try {
            for (int i = 0; i < 3; i++) {
                out[i * 2] = Integer.parseInt(c[base + i * 2].trim());
                out[i * 2 + 1] = Integer.parseInt(c[base + 1 + i * 2].trim());
            }
        } catch (NumberFormatException bad) {
            return null;
        }
        return out;
    }

    private static double[] rowMeanOf(ObjMesh.Face face) {
        float[][] colors = face.colors();
        if (colors == null || colors.length < 4 || colors[0].length < 3) {
            return null;
        }
        double[] mean = new double[3];
        for (int v = 0; v < 4; v++) {
            for (int ch = 0; ch < 3; ch++) {
                mean[ch] += colors[v][ch];
            }
        }
        for (int ch = 0; ch < 3; ch++) {
            mean[ch] = Math.min(1.0, Math.max(0.0, mean[ch] / 4));
        }
        return mean;
    }

    /**
     * 15-e43 THE LIGHT-RATIO SCOPE LAW (the stateKey families): the
     * mechanism's blast radius stays measured-first — a family joins when
     * ITS OWN census names it. The funnel anchor joined on the e42 census
     * (6 of the 58 rows ride a brighter minority pair). 15-e60: the dig's
     * real-dump census joins the barnacles family — the 25 minority-pin
     * reference rows are ALL biomesoplenty:barnacles, and the multi-pin
     * mesh law holds on the dig's own numbers (the dim minorities at
     * (0,14)/(1,15)/(2,15) and the bright minorities at (3,15) ride the
     * SAME meshes). The dim minorities replay through the 14-e19 per-row
     * ratio tint (the 0-1 range the vanilla clamp allows), the bright
     * minorities through the _cimtint_l baked sibling.
     */
    private static boolean lightRatioScope(String stateKey) {
        // the measured spelling — the dig's 25 rows name biomesoplenty:
        // barnacles (the supplementaries namesake never rode the census)
        return stateKey.contains("funnel") || stateKey.contains("biomesoplenty:barnacles");
    }

    /**
     * 15-e62 THE GRADIENT SCOPE LAW (the stateKey families): the bake's
     * blast radius stays measured-first — a family joins when the DIG's
     * own census names it as a leader. The e62 dig (the e61 flight's
     * fresh dump, the seed-captured-meshes artifact, offline) measured
     * 34,271 true within-quad gradient quads (4.5% of 758,983) in 5,038
     * cells (12.6%), 745 families; the leaders the scope names (the
     * cell-level gradient quads of the fresh walk):
     *   mekanism:digital_miner           1,079 gq (46.6% of its mesh)
     *   supplementaries:candle_holder*   8,251 gq (17 variants, ~10% each)
     *   sophisticatedbackpacks:*_backpack 3,216 gq (6 variants, 3.3% each)
     *   supplementaries:faucet             661 gq (1.5%)
     *   create:wooden_bracket              547 gq (26.2%)
     *   create:metal_bracket               488 gq (23.4%)
     *   create:train_door                   12 gq (the reference ledger's
     *                                       own gradient axis — the motion
     *                                       family's static snapshot)
     * The fixture's receipt spelling rides too (the selftest's own
     * stateKey — the lightRatioScope funnel-anchor precedent). The census's
     * remaining ~700 families stay OUT until the ORBIT judge names their
     * wins (the shot budget's return) — the e47 wrong-surface lesson's
     * own law: never bake an unmeasured population wide.
     */
    private static boolean lightGradientScope(String stateKey) {
        return stateKey.contains("test:gradblock")
                || stateKey.contains("mekanism:digital_miner")
                || stateKey.contains("supplementaries:candle_holder")
                || stateKey.contains("supplementaries:faucet")
                || stateKey.contains("sophisticatedbackpacks:")
                || stateKey.contains("create:wooden_bracket")
                || stateKey.contains("create:metal_bracket")
                || stateKey.contains("create:train_door");
    }

    private static double[] rowShadeTint(ObjMesh.Face face) {
        float[][] colors = face.colors();
        if (colors == null || colors.length < 4 || colors[0].length < 3) {
            return null;
        }
        double[] tint = new double[3];
        for (int v = 0; v < 4; v++) {
            for (int ch = 0; ch < 3; ch++) {
                tint[ch] += colors[v][ch];
            }
        }
        for (int ch = 0; ch < 3; ch++) {
            tint[ch] /= 4;
        }
        // Non-flat rows: the mean would misplace a real gradient.
        for (int v = 0; v < 4; v++) {
            for (int ch = 0; ch < 3; ch++) {
                if (Math.abs(colors[v][ch] - tint[ch]) > 0.005f) {
                    return null;
                }
            }
        }
        if (tint[0] > 0.995 && tint[1] > 0.995 && tint[2] > 0.995) {
            return null;
        }
        for (int ch = 0; ch < 3; ch++) {
            tint[ch] = Math.min(1.0, Math.max(0.0, tint[ch]));
        }
        return tint;
    }

    /**
     * The node tint multiplies a quad only when the quad's tintindex names
     * the tint slot — mark every face of the child element (a captured row's
     * triangles share one face family) with tintindex 0 unless a biome tint
     * already owns the face.
     */
    private static void shadeTintIndex(JsonObject element) {
        if (!element.has("faces")) {
            return;
        }
        for (var value : element.getAsJsonObject("faces").entrySet()) {
            JsonObject face = value.getValue().getAsJsonObject();
            if (!face.has("tintindex")) {
                face.addProperty("tintindex", 0);
            }
        }
    }

    /** The item-definition node tint: one {@code minecraft:constant} ARGB multiply. */
    static void applyShadeTint(JsonObject node, double[] tint) {
        int r = (int) Math.round(tint[0] * 255);
        int g = (int) Math.round(tint[1] * 255);
        int b = (int) Math.round(tint[2] * 255);
        int argb = (255 << 24) | (r << 16) | (g << 8) | b;
        JsonObject entry = new JsonObject();
        entry.addProperty("type", "minecraft:constant");
        entry.addProperty("value", argb);
        JsonArray tints = new JsonArray();
        tints.add(entry);
        node.add("tints", tints);
    }

    private static void registerUnlitBlockLayers(List<Path> jars, JsonObject wrapper, String ref, double scale,
                                                 TreeMap<String, byte[]> entries,
                                                 List<double[]> elementTints,
                                                 List<String> elementMaterials,
                                                 List<double[]> elementLightTints, boolean nativeNormals) {
        Map<String, JsonArray> ordinary = new LinkedHashMap<>();
        JsonArray children = new JsonArray();
        int elementIdx = -1;
        for (var value : wrapper.getAsJsonArray("elements")) {
            elementIdx++;
            JsonObject element = value.getAsJsonObject();
            String material = elementMaterials.get(elementIdx);
            if (!element.has("shade") || element.get("shade").getAsBoolean()) {
                ordinary.computeIfAbsent(material, unused -> new JsonArray()).add(element);
                continue;
            }
            UnlitBlockModel.Plane unlit = nativeNormals
                    ? UnlitBlockModel.nativeNormalPlane(element, scale) : UnlitBlockModel.plane(element, scale);
            JsonObject child = wrapper.deepCopy();
            child.addProperty("render_type", "minecraft:" + material);
            JsonArray one = new JsonArray();
            one.add(unlit.element());
            child.add("elements", one);
            double[] tint = elementTints == null ? null : elementTints.get(elementIdx);
            // 14-e19.1: BOTH tint channels reach a quad only through its
            // tintindex (an untinted face skips tinting entirely) — the e19
            // run proved the ratio was baked into the pack but INERT (the
            // verdict unchanged: the light-tint branch never marked the
            // shared content). Mark BEFORE serialization when either tint
            // rides the node.
            double[] lightTint = elementLightTints == null ? null : elementLightTints.get(elementIdx);
            // 14-e23 THE SHADE-BAKE UNIFICATION: the 14-e19.2 run measured the
            // node-level tints INERT on the composite's sub-nodes (the pack
            // bytes carried the varying ratios, the render's luma stayed
            // bit-identical) — the 26.3 client ignores tint nodes inside
            // minecraft:composite children — yet the 14-cz shade route kept
            // applying the captured flat RGB as a NODE tint while the
            // guaranteed texture-bake route fired only for lightTint rows
            // (tint == null). The wall/stair class (the ae2 quartz walls, the
            // bop brimstone stairs — the flat 0.8/0.6/0.498 vanilla
            // directional-shade rows, run 43611950455's 1607-row
            // luma 1.3-1.8 un-fit mass) took exactly that dead branch: the
            // captured shade rode an inert node, the replay rendered
            // fullbright. UNIFY: every node tint (shade or light ratio)
            // bakes into the suffixed texture sibling instead — one multiply
            // per pixel, never two — and the node tint stays ONLY as the
            // bake-failure fallback (the raw sprite unavailable = the honest
            // partial render keeps the inert tint rather than nothing).
            double[] nodeTint = tint != null ? tint : lightTint;
            String tintHex = nodeTint == null ? null : Integer.toHexString(
                    (Math.max(0, Math.min(255, (int) Math.round(nodeTint[0] * 255))) << 16)
                            | (Math.max(0, Math.min(255, (int) Math.round(nodeTint[1] * 255))) << 8)
                            | Math.max(0, Math.min(255, (int) Math.round(nodeTint[2] * 255))));
            boolean bakeLanded = false;
            if (nodeTint != null) {
                // The guaranteed route: the ratio bakes into a suffixed
                // texture sibling per (sprite, ratio) — the same
                // calibrated-bake law the 14-cy shade tints and the 14-ea5
                // mean bakes ride — and the child's texture ref swaps to it.
                // ALL-OR-NOTHING per child: a child whose textures mix a
                // landed bake with a failed one would double-multiply the
                // landed half (the sibling AND the node tint fallback) —
                // collect first, apply only when every c-imagine ref baked.
                JsonObject textures = child.getAsJsonObject("textures");
                if (textures != null && !textures.isEmpty()) {
                    String suffix = TINT_SUFFIX + "_l" + tintHex;
                    java.util.List<String[]> landed = new java.util.ArrayList<>();
                    boolean all = true;
                    boolean any = false;
                    for (var tex : textures.entrySet()) {
                        String hosted = tex.getValue().getAsString();
                        if (!hosted.startsWith("c-imagine:")) {
                            continue;
                        }
                        any = true;
                        String sib = bakeTintedSprite(jars, hosted, nodeTint, suffix, entries, null);
                        if (sib != null) {
                            landed.add(new String[]{tex.getKey(), sib});
                        } else {
                            all = false;
                            break;
                        }
                    }
                    bakeLanded = any && all;
                    if (bakeLanded) {
                        for (String[] l : landed) {
                            textures.addProperty(l[0], l[1]);
                        }
                    }
                }
            }
            if (bakeLanded) {
                // One multiply per pixel: the sibling carries it, the node
                // tint must not (it is inert here anyway — measured).
                tint = null;
            } else if (tint != null || lightTint != null) {
                shadeTintIndex(unlit.element());
            }
            String childRef = sharedUnlitModel(child, entries);
            JsonObject node = modelNode(childRef);
            node.add("transformation", unlit.transformation());
            if (tint != null) {
                applyShadeTint(node, tint);
            }
            children.add(node);
        }
        if (children.isEmpty() && ordinary.size() <= 1) {
            return;
        }
        for (var layer : ordinary.entrySet()) {
            String childRef = ref + "_shaded" + (ordinary.size() == 1 ? "" : "_" + layer.getKey());
            JsonObject child = wrapper.deepCopy();
            child.addProperty("render_type", "minecraft:" + layer.getKey());
            child.add("elements", layer.getValue());
            entries.put(modelPath(childRef), child.toString().getBytes(StandardCharsets.UTF_8));
            recordScale(childRef, scale);
            children.add(F2vPack.itemModelNode(childRef));
        }
        JsonObject composite = new JsonObject();
        composite.addProperty("type", "minecraft:composite");
        // THE 14-e305 GUI FLAT LAW: the item channel's unlit models resolve as
        // the CMD carriers' direct item-definition refs — the inv lane renders
        // them in GUI where the inherited block/block "side" diffuse dims the
        // flat fullbright captures by a uniform x0.519 (the measured per-pixel
        // truth/ours x1.926, MAD <=0.025, all channels — the #659 bop p0 slots;
        // run 46264427529 collapsed the lane 982 -> 261 red slots with only the
        // wall wrappers' own chain-resolved lights — the carrier models kept
        // the default). Vanilla item/generated resolves "front"; the captured
        // planes must render flat-fullbright. gui_light is ignored outside GUI
        // — the page/held contexts stay byte-identical.
        composite.addProperty("gui_light", "front");
        composite.add("models", children);
        ITEM_NODES.put(ref, composite);
    }

    /** Share identical native planes without changing draw order or node transforms. */
    private static String sharedUnlitModel(JsonObject child, TreeMap<String, byte[]> entries) {
        // THE 14-e305 GUI FLAT LAW: the flat captured planes render front-lit
        // in GUI (the side diffuse measured x0.519 dark on the inv lane); the
        // property rides the shared model BEFORE the content hash so the refs
        // stay consistent.
        child.addProperty("gui_light", "front");
        JsonObject oldTextures = child.getAsJsonObject("textures");
        JsonObject textures = new JsonObject();
        Map<String, String> keys = new LinkedHashMap<>();
        for (var element : child.getAsJsonArray("elements")) {
            for (var value : element.getAsJsonObject().getAsJsonObject("faces").entrySet()) {
                JsonObject face = value.getValue().getAsJsonObject();
                String sprite = unlitTexture(oldTextures, face.get("texture").getAsString());
                String key = keys.get(sprite);
                if (key == null) {
                    key = "t" + keys.size();
                    keys.put(sprite, key);
                    textures.addProperty(key, sprite);
                }
                face.addProperty("texture", "#" + key);
            }
        }
        // Generated native planes have no particle binding; preserve one if
        // a future producer adds it rather than copying all unused textures.
        if (oldTextures.has("particle")) {
            textures.addProperty("particle", unlitTexture(oldTextures, oldTextures.get("particle").getAsString()));
        }
        child.add("textures", textures);
        byte[] bytes = child.toString().getBytes(StandardCharsets.UTF_8);
        final String hash;
        try {
            hash = java.util.HexFormat.of().formatHex(
                    java.security.MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
        String ref = WRAPPER_NS + ":gallery/unlit/" + hash;
        byte[] previous = entries.putIfAbsent(modelPath(ref), bytes);
        if (previous != null && !java.util.Arrays.equals(previous, bytes)) {
            throw new IllegalStateException("unlit model content hash collision");
        }
        return ref;
    }

    private static String unlitTexture(JsonObject textures, String sprite) {
        int hops = 0;
        while (sprite.startsWith("#") && hops++ < 32) {
            var next = textures.get(sprite.substring(1));
            if (next == null) throw new IllegalArgumentException("unlit texture missing: " + sprite);
            sprite = next.getAsString();
        }
        if (sprite.startsWith("#")) throw new IllegalArgumentException("unlit texture cycle: " + sprite);
        return sprite;
    }

    private static String modelPath(String ref) {
        return "assets/" + ref.replace(":", "/models/") + ".json";
    }

    private static JsonObject modelNode(String ref) {
        JsonObject node = new JsonObject();
        node.addProperty("type", "minecraft:model");
        node.addProperty("model", ref);
        return node;
    }

    /** Optional native pixels for generated sprites absent from physical jars. */
    private static String nativeSpriteAlias(String sprite) throws IOException {
        if (spriteAliases == null) {
            Map<String, String> aliases = new java.util.HashMap<>();
            Path index = quadDir == null ? null : quadDir.resolve("sprite-aliases.tsv");
            if (index != null && Files.isRegularFile(index)) {
                for (String line : Files.readAllLines(index, StandardCharsets.UTF_8)) {
                    if (line.isBlank() || line.startsWith("#")) continue;
                    String[] row = line.split("\t", -1);
                    if (row.length != 2 || !row[0].matches("[a-z0-9_.-]+:[a-z0-9_./-]+")
                            || !row[1].matches("~[0-9a-f]{16}")
                            || aliases.putIfAbsent(row[0], row[1]) != null) {
                        throw new IOException("gallery: malformed native sprite alias: " + line);
                    }
                }
            }
            spriteAliases = aliases;
        }
        return spriteAliases.get(sprite);
    }

    /** Re-host readable sprites onto the blocks atlas, retaining real native pixel artifacts. */
    static String hostSprite(List<Path> jars, String sprite, TreeMap<String, byte[]> entries,
                             List<String> warnings) throws IOException {
        if (!sprite.startsWith("~")) {
            // The observed atlas includes runtime replacements and generated
            // vanilla-namespace sprites. Its pixels are authoritative for
            // this mesh; jar PNGs and the newer client's assets can differ.
            String nativeCapture = nativeSpriteAlias(sprite);
            if (nativeCapture != null) return hostSprite(jars, nativeCapture, entries, warnings);
        }
        if (sprite.startsWith("~")) {
            // A real-client decoded sprite, including generated atlas sources.
            // Missing artifacts must fail the build rather than fabricate a texture.
            if (!sprite.matches("~[0-9a-f]{16}") || quadDir == null) {
                throw new IOException("gallery: invalid captured sprite reference: " + sprite);
            }
            String hash = sprite.substring(1);
            Path png = quadDir.resolve("textures").resolve(hash + ".png");
            byte[] pixels = java.nio.file.Files.readAllBytes(png);
            String key = "items/captured_" + hash;
            String hosted = "assets/" + WRAPPER_NS + "/textures/block/" + key + ".png";
            Path metaFile = png.resolveSibling(hash + ".png.mcmeta");
            byte[] meta = java.nio.file.Files.isRegularFile(metaFile)
                    ? java.nio.file.Files.readAllBytes(metaFile) : null;
            // 14-dr: the captured strip ships as its first animation frame,
            // never animated (the truth side pins frame 0; the ours side's
            // clocks free-run — the singularity/measured-anomaly class).
            byte[] frame = stillFrameCrop(sprite, pixels, meta, warnings);
            byte[] safe = mipSafeCapturedPixel(frame);
            if (safe != frame && !entries.containsKey(hosted)) {
                warnings.add("gallery: constant 1x1 capture expanded to 16x16 to retain atlas mip level 4: " + sprite);
            }
            entries.put(hosted, safe);
            return WRAPPER_NS + ":block/" + key;
        }
        if (sprite.startsWith("minecraft:block/")
                || (!sprite.contains(":") && sprite.startsWith("block/"))) {
            return hostVanillaSprite(jars, sprite, entries, warnings);
        }
        String png = spritePathPng(sprite);
        // 15-e46: entries first (the 14-ea5 law bakeTintedSprite already
        // rides — the re-hosted and the generated siblings never exist in
        // any jar; the regional bake's own siblings land here)
        byte[] bytes = entries.containsKey(png) ? entries.get(png)
                : readPngFromJars(jars, png);
        boolean blockPath = !sprite.startsWith("@") && spritePathOf(sprite).startsWith("block/");
        if (bytes == null) {
            warnings.add("gallery: quad sprite missing: " + sprite);
            // 14-dy: the diagnostic stays visible AND names its source (the
            // placeholder ledger — sprite + build context + uses)
            recordPlaceholderUse(sprite);
            // A sprite with no PNG can still be a LIVE item-atlas sprite: the
            // trims/items/* family is generated by the items atlas's
            // paletted_permutations source. Passed through, it mixes atlases
            // and validateAtlasUsage aborts the bake of the WHOLE host
            // definition — measured: one such quad on mekanism:scuba_mask
            // turned all 74,711 paper entries into the missing-model cube.
            return blockPath ? sprite : placeholderSprite(entries);
        }
        if (blockPath) {
            byte[] meta = readPngFromJars(jars, png + ".mcmeta");
            // 14-dr: putIfAbsent keeps a frame-0 crop a priori writer made
            // (the same source sprite may already be hosted by copyTextureRef)
            if (!entries.containsKey(png)) {
                writeTexture(entries, png, sprite, bytes, meta, warnings);
            }
            return sprite;
        }
        String key = "items/" + (sprite.startsWith("@") ? "raw_" + sprite.substring(1) : sprite)
                .replace(':', '_').replace('/', '_');
        putHosted(jars, key, png, bytes, entries, warnings);
        return WRAPPER_NS + ":block/" + key;
    }

    /** A constant pixel samples identically at any UV, but must not disable atlas-wide mips. */
    private static byte[] mipSafeCapturedPixel(byte[] png) throws IOException {
        // Peek at PNG's IHDR instead of decoding every large native capture.
        if (png.length < 24) return png;
        var dimensions = java.nio.ByteBuffer.wrap(png, 16, 8);
        if (dimensions.getInt() != 1 || dimensions.getInt() != 1) return png;
        var pixel = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(png));
        if (pixel == null) throw new IOException("gallery: invalid captured pixel PNG");
        var tile = new java.awt.image.BufferedImage(16, 16, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        int color = pixel.getRGB(0, 0);
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) tile.setRGB(x, y, color);
        }
        var bytes = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(tile, "png", bytes);
        return bytes.toByteArray();
    }

    /**
     * Ship a re-hosted PNG: an animated source (its jar mcmeta exists) ships
     * as its FIRST ANIMATION FRAME cropped to the frame box, with no mcmeta
     * at all — the 14-dr static-frame rule ({@link #stillFrameCrop}).
     */
    private static void putHosted(List<Path> jars, String key, String sourcePng, byte[] bytes,
                                  TreeMap<String, byte[]> entries, List<String> warnings) throws IOException {
        String hosted = "assets/" + WRAPPER_NS + "/textures/block/" + key + ".png";
        byte[] meta = readPngFromJars(jars, sourcePng + ".mcmeta");
        writeTexture(entries, hosted, sourcePng, bytes, meta, warnings);
    }

    static void writeTexture(TreeMap<String, byte[]> entries, String path, String sprite,
                             byte[] png, byte[] metadata, List<String> warnings) {
        if (metadata != null && Boolean.getBoolean("cim.f2v.animatedTextures")) {
            byte[] animation = sanitizeAnimationMetadata(sprite, png, metadata, warnings);
            if (animation != null) {
                entries.put(path, png);
                entries.put(path + ".mcmeta", animation);
                return;
            }
        }
        entries.put(path, stillFrameCrop(sprite, png, metadata, warnings));
    }

    private static byte[] sanitizeAnimationMetadata(String sprite, byte[] png, byte[] meta,
                                            List<String> warnings) {
        int[] dims = pngDims(png);
        if (dims == null) {
            warnings.add("gallery: animation metadata dropped (unreadable PNG): " + sprite);
            return null;
        }
        JsonObject root;
        try {
            root = JsonParser.parseString(new String(meta, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (RuntimeException bad) {
            warnings.add("gallery: animation metadata dropped (unparseable mcmeta): " + sprite);
            return null;
        }
        if (!root.has("animation") || !root.get("animation").isJsonObject()) {
            return meta;
        }
        JsonObject anim = root.getAsJsonObject("animation");
        int frameW = anim.has("width") ? anim.get("width").getAsInt() : dims[0];
        int frameH = anim.has("height") ? anim.get("height").getAsInt() : dims[0];
        if (frameW <= 0 || frameH <= 0 || dims[0] % frameW != 0 || dims[1] % frameH != 0) {
            warnings.add("gallery: animation metadata dropped (strip " + dims[0] + "x" + dims[1]
                    + " does not tile " + frameW + "x" + frameH + "): " + sprite);
            return null;
        }
        int total = (dims[0] / frameW) * (dims[1] / frameH);
        if (total <= 1 || !anim.has("frames") || !anim.get("frames").isJsonArray()) {
            return meta;
        }
        int defaultTime = anim.has("frametime") ? anim.get("frametime").getAsInt() : 1;
        int valid = 0;
        for (JsonElement e : anim.getAsJsonArray("frames")) {
            int index;
            int time;
            if (e.isJsonObject()) {
                JsonObject f = e.getAsJsonObject();
                index = f.has("index") ? f.get("index").getAsInt() : -1;
                time = f.has("time") ? f.get("time").getAsInt() : defaultTime;
            } else {
                index = e.isJsonPrimitive() && e.getAsJsonPrimitive().isNumber() ? e.getAsInt() : -1;
                time = defaultTime;
            }
            if (index >= 0 && index < total && time > 0) {
                valid++;
            }
        }
        if (valid >= 2) {
            return meta;
        }
        warnings.add("gallery: animation frames list (" + valid + " valid of " + total
                + ") would render the strip static — animating sequentially: " + sprite);
        anim.remove("frames");
        return root.toString().getBytes(StandardCharsets.UTF_8);
    }

    /**
     * 14-dr THE STATIC-FRAME RULE. Every animated texture the pack hosts
     * ships as its FIRST ANIMATION FRAME cropped to the frame box, with no
     * .mcmeta at all.
     *
     * <p>WHY (measured run 42839844310): the truth leg pins every animated
     * sprite to its first frame (the 14-dl client tick pin re-uploads the
     * sprite's first frame and empties the atlas's animation list), while the
     * ours client's sprite clocks free-run through the walk's unfreeze
     * windows — a shipped strip animates on ours to an ARBITRARY (and with
     * interpolate=true, blended) frame at shot time. The crops: ae2:singularity
     * item ae 72554 (ours light-blue sparkle vs the truth's pinned frame-0
     * purple swirl), ae2:mysterious_cube item 77183 + block 157034 and
     * not_so_mysterious_cube 76535 (the pattern-pulse frames), bop:anomaly
     * item 103779 + the block lane's anomaly[type=stable] (the glitch-noise
     * frames), ae2:crystal_resonance_generator 62935 and the fluix_wall x7
     * (62-68K, the fluix_block glow pulse). The frame-vs-frame-0 diffs of the
     * shipped strips match the measured aes (singularity 21-41K per frame,
     * mysterious_cube_side 21-63K, anomaly ~25K x6 faces, crg up to 143K).
     *
     * <p>WHY CROP AND NOT JUST DROP THE MCMETA: without the mcmeta an
     * animated strip stops being frames and squashes into one smeared sprite
     * (measured: 18 re-hosted strips, none animated — ae2 crystals, mekanism
     * alloys and liquids). The frame box = width x (mcmeta height ?: width,
     * the vanilla default); the first frame = the frames[0] entry's index
     * (the atlas content the 14-dl pin re-uploads is the animation's first
     * LISTED frame) or block 0 for the implicit sequential list. A static
     * png (no mcmeta, or the mcmeta without an animation object) ships
     * byte-identical; an unreadable PNG ships verbatim without the mcmeta
     * (the old sanitizer's fallback — the squash risk stays the lesser evil
     * against the pack-drop crash).
     */
    static byte[] stillFrameCrop(String sprite, byte[] png, byte[] meta,
                                 List<String> warnings) {
        if (meta == null) {
            return png;
        }
        int[] dims = pngDims(png);
        if (dims == null) {
            warnings.add("gallery: animation metadata dropped (unreadable PNG): " + sprite);
            return png;
        }
        JsonObject root;
        try {
            root = JsonParser.parseString(new String(meta, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (RuntimeException bad) {
            warnings.add("gallery: animation metadata dropped (unparseable mcmeta): " + sprite);
            return png;
        }
        if (!root.has("animation") || !root.get("animation").isJsonObject()) {
            return png;
        }
        JsonObject anim = root.getAsJsonObject("animation");
        int frameW = anim.has("width") ? anim.get("width").getAsInt() : dims[0];
        int frameH = anim.has("height") ? anim.get("height").getAsInt() : dims[0];
        if (frameW <= 0 || frameH <= 0 || dims[0] % frameW != 0 || dims[1] % frameH != 0) {
            warnings.add("gallery: animation frame box dropped (strip " + dims[0] + "x" + dims[1]
                    + " does not tile " + frameW + "x" + frameH + "): " + sprite);
            return png;
        }
        int cols = dims[0] / frameW;
        int total = cols * (dims[1] / frameH);
        int first = 0;
        if (anim.has("frames") && anim.get("frames").isJsonArray()
                && !anim.getAsJsonArray("frames").isEmpty()) {
            JsonElement head = anim.getAsJsonArray("frames").get(0);
            if (head.isJsonObject() && head.getAsJsonObject().has("index")) {
                first = head.getAsJsonObject().get("index").getAsInt();
            } else if (head.isJsonPrimitive() && head.getAsJsonPrimitive().isNumber()) {
                first = head.getAsJsonPrimitive().getAsInt();
            }
            if (first < 0 || first >= total) {
                first = 0;
            }
        }
        if (total <= 1 && first == 0) {
            return png; // single frame: static already
        }
        // 14-dx-f: the animation receipt rides the state the build is baking
        // (the placeholder context) — the join's ANIMATED demotion law.
        String ctx = PLACEHOLDER_CONTEXT.get();
        if (ctx != null) {
            ANIMATED_STATES.merge(ctx, total, Math::max);
        }
        int bx = (first % cols) * frameW;
        int by = (first / cols) * frameH;
        try {
            java.awt.image.BufferedImage src = javax.imageio.ImageIO.read(
                    new java.io.ByteArrayInputStream(png));
            java.awt.image.BufferedImage frame = src.getSubimage(bx, by, frameW, frameH);
            java.awt.image.BufferedImage out = new java.awt.image.BufferedImage(
                    frameW, frameH, java.awt.image.BufferedImage.TYPE_INT_ARGB);
            java.awt.Graphics2D g = out.createGraphics();
            g.drawImage(frame, 0, 0, null);
            g.dispose();
            java.io.ByteArrayOutputStream buf = new java.io.ByteArrayOutputStream();
            javax.imageio.ImageIO.write(out, "png", buf);
            warnings.add("gallery: animated texture shipped static at its first frame ("
                    + first + " of " + total + ", " + frameW + "x" + frameH + "): " + sprite);
            return buf.toByteArray();
        } catch (Exception bad) {
            warnings.add("gallery: animation frame crop failed (shipping the raw strip): "
                    + sprite + ": " + bad);
            return png;
        }
    }

    /** IHDR width/height of a PNG byte array, or null when it is not a PNG. */
    private static int[] pngDims(byte[] png) {
        if (png == null || png.length < 24 || png[0] != (byte) 0x89 || png[1] != 0x50
                || png[2] != 0x4E || png[3] != 0x47) {
            return null;
        }
        return new int[]{
                (png[16] & 0xFF) << 24 | (png[17] & 0xFF) << 16 | (png[18] & 0xFF) << 8 | (png[19] & 0xFF),
                (png[20] & 0xFF) << 24 | (png[21] & 0xFF) << 16 | (png[22] & 0xFF) << 8 | (png[23] & 0xFF)
        };
    }

    /** Stands in for a sprite the pack cannot host; visible on purpose. */
    static final String PLACEHOLDER_SPRITE = WRAPPER_NS + ":block/items/unhosted";

    /** 14-e265: the placeholder PNG's bytes, ensured in the pack — the shared
     *  body of {@link #placeholderSprite} and the flat-composite route (the
     *  bit-exact vanilla missing sprite, the measured phase). */
    static byte[] ensurePlaceholderPng(TreeMap<String, byte[]> entries) throws IOException {
        String png = spritePathPng(PLACEHOLDER_SPRITE);
        if (!entries.containsKey(png)) {
            java.awt.image.BufferedImage image = new java.awt.image.BufferedImage(
                    16, 16, java.awt.image.BufferedImage.TYPE_INT_RGB);
            for (int y = 0; y < 16; y++) {
                for (int x = 0; x < 16; x++) {
                    boolean pink = (y < 8) ^ (x < 8);
                    image.setRGB(x, y, pink ? 0xF800F8 : 0x000000);
                }
            }
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            javax.imageio.ImageIO.write(image, "png", out);
            entries.put(png, out.toByteArray());
        }
        return entries.get(png);
    }

    private static String placeholderSprite(TreeMap<String, byte[]> entries) throws IOException {
        ensurePlaceholderPng(entries);
        return PLACEHOLDER_SPRITE;
    }

    /**
     * 14-e339 THE VANILLA-SPRITE HOST LAW (the e336 chain-slot class,
     * docs/bugs.md receipt): the mod models reference the VANILLA sprites
     * (the supplementaries cage's chain bars, the candle) and the old
     * passthrough rode the client's own atlas — but the carrier route is the
     * ITEM atlas (the paper+item_model carrier), which carries no vanilla
     * block sprites: 816 cage/candle_holder wrappers stamped the missing
     * checkerboard (52 verdict rows, 4.89M ae). Host under the wrapper
     * namespace — the same route the captured sprites ride, the atlas path
     * every channel sees. The unnamespaced spellings ("block/chain") resolve
     * to minecraft here and host the same way. A sprite no jar carries goes
     * to the placeholder ledger, never to a passthrough that mixes atlases
     * (the 14-dy abort law). Shared by the quad path (hostSprite) and the
     * composite merge (synthesizeComposite).
     */
    private static String hostVanillaSprite(List<Path> jars, String sprite,
                                            TreeMap<String, byte[]> entries,
                                            List<String> warnings) throws IOException {
        String vpng = spritePathPng(sprite);
        byte[] vbytes = readPngFromJars(jars, vpng);
        if (vbytes == null) {
            warnings.add("gallery: quad vanilla sprite missing: " + sprite);
            recordPlaceholderUse(sprite);
            return placeholderSprite(entries);
        }
        String key = "items/vanilla_" + sprite.replace(':', '_').replace('/', '_');
        putHosted(jars, key, vpng, vbytes, entries, warnings);
        return WRAPPER_NS + ":block/" + key;
    }

    /**
     * 14-dy THE PLACEHOLDER LEDGER (the texture-fidelity audit's "name the
     * source sprite and affected cells"): every {@link #placeholderSprite}
     * fallback records (source sprite, build context, use count); the pack
     * build drains the ledger into {@code placeholders.tsv} next to the
     * manifest and into build-report.txt — the magenta/black diagnostic
     * stays VISIBLE on purpose and now NAMES what it stands in for. A
     * placeholder is NOT supported mod content: the ledger rows are the
     * honest backlog the texture-hosting repair lane (the 14-dg runtime
     * capture and the generated-texture hosting) reads.
     *
     * <p>Build-scoped single-threaded static (the same contract the
     * SoundCapture/ParticleCapture windows use): the pack build runs once
     * per JVM invocation on one thread; {@link #placeholderContext(String)}
     * sets the attribution (the state/item id whose composite is baking) —
     * an unset context records {@code -} (still named, never silent).
     */
    private static final java.util.List<String[]> PLACEHOLDER_USES = new java.util.ArrayList<>();
    private static final ThreadLocal<String> PLACEHOLDER_CONTEXT = new ThreadLocal<>();
    /** 14-dx-f: the states whose baked composite samples an ANIMATED atlas
     *  sprite (the strip's frame count, the build's own data). The 14-dr law
     *  ships the captured strip static at its first frame — deterministic
     *  ours — but the truth's free-running animation clock lands any frame
     *  of the loop at shot time: the cross-leg delta is the frame phase, not
     *  a fidelity gap (measured: biomesoplenty:liquid_null_still, frametime
     *  4, the 26-entry loop puts frame 0 at entries 0 AND 13-14 — the
     *  truth's own 2s-apart pair coincides, self_ae [0,0], while the capture
     *  and the shot sit minutes apart). The join demotes these rows to the
     *  ANIMATED class; the anim instrument keeps measuring them. */
    private static final java.util.Map<String, Integer> ANIMATED_STATES = new java.util.HashMap<>();

    /** Sets the attribution context for placeholder fallbacks (the state or
     *  item id whose model graph is baking right now). */
    static void placeholderContext(String context) {
        PLACEHOLDER_CONTEXT.set(context);
    }

    /** Snapshot + clear; rows of {sprite, context, uses}, sorted. */
    static java.util.List<String[]> drainPlaceholderUses() {
        java.util.LinkedHashMap<String, String[]> merged = new java.util.LinkedHashMap<>();
        for (String[] use : PLACEHOLDER_USES) {
            String key = use[0] + "\t" + use[1];
            String[] row = merged.get(key);
            if (row == null) {
                merged.put(key, new String[]{use[0], use[1], "1"});
            } else {
                row[2] = String.valueOf(Integer.parseInt(row[2]) + 1);
            }
        }
        PLACEHOLDER_USES.clear();
        java.util.List<String[]> out = new java.util.ArrayList<>(merged.values());
        out.sort(java.util.Comparator.comparing((String[] r) -> r[0]).thenComparing(r -> r[1]));
        return out;
    }

    /** 14-dz2: records an animated-sprite receipt from OUTSIDE the gallery
     *  build's own model-graph bake — the fluid scan (the still strips the
     *  fluid channel crops at bake time) and any later producer. The frame
     *  count the strip's own metadata proves (the mcmeta), never pixels. */
    public static void recordAnimatedState(String state, int frames) {
        if (state != null && frames >= 2) {
            ANIMATED_STATES.merge(state, frames, Math::max);
        }
    }

    /** 14-dz2: the ONE reset point for the animated-sprite ledger — the
     *  F2vPack build start. The item quad section records BEFORE the gallery
     *  build and the fluid scan records AFTER it; a clear inside the gallery
     *  build wiped the item receipts (measured: the animation tsv carried
     *  gallery states only, the item/fluid joins had nothing to match). */
    public static void resetAnimatedStates() {
        ANIMATED_STATES.clear();
    }

    /** Snapshot + clear; rows of {state, frames}, sorted, frames >= 2. */
    static java.util.List<String[]> drainAnimatedStates() {
        java.util.List<String[]> out = new java.util.ArrayList<>();
        for (var e : ANIMATED_STATES.entrySet()) {
            if (e.getValue() >= 2) {
                out.add(new String[]{e.getKey(), String.valueOf(e.getValue())});
            }
        }
        ANIMATED_STATES.clear();
        out.sort(java.util.Comparator.comparing((String[] r) -> r[0]));
        return out;
    }

    private static void recordPlaceholderUse(String sprite) {
        String ctx = PLACEHOLDER_CONTEXT.get();
        PLACEHOLDER_USES.add(new String[]{sprite, ctx == null ? "-" : ctx});
    }

    /** The placeholder ledger TSV: sprite <TAB> context <TAB> uses. */
    static void writePlaceholderLedger(java.util.List<String[]> uses, Path out) throws IOException {
        StringBuilder sb = new StringBuilder("sprite\tcontext\tuses\n");
        for (String[] row : uses) {
            sb.append(row[0]).append('\t').append(row[1]).append('\t').append(row[2]).append('\n');
        }
        Files.createDirectories(out.getParent());
        Files.writeString(out, sb.toString(), StandardCharsets.UTF_8);
    }

    // ---- 14-ak: the Create connected-texture channel -------------------------

    /** The per-face CT tile indices, in the vanilla Direction.values()
     *  order (down,up,north,south,west,east) — the ctx string the seed's
     *  gallery_ct.py emits (computed per WORLD face of the REAL block;
     *  the composite's post-bake face keys are the same world directions). */
    private static final String[] CT_FACE_ORDER = {
            "down", "up", "north", "south", "west", "east"};

    /** Parse {@code i0,i1,...,i5} — side faces carry 0..15 (RECTANGLE 4x4),
     *  cap faces 0..63 (OMNIDIRECTIONAL 8x8); a loose 0..63 bound here. */
    private static int[] parseCtCtx(String ctx) {
        String[] parts = ctx.split(",");
        if (parts.length != 6) {
            throw new IllegalArgumentException("bad CT ctx: " + ctx);
        }
        int[] out = new int[6];
        for (int i = 0; i < 6; i++) {
            out[i] = Integer.parseInt(parts[i].trim());
            if (out[i] < 0 || out[i] > 63) {
                throw new IllegalArgumentException("CT index out of range: " + ctx);
            }
        }
        return out;
    }

    /**
     * Remap the composite's faces into the Create CT sheets (14-ak).
     * MEASURED chain: the real client's CTModel.getQuads remaps every quad
     * whose sprite == the shift entry's original; catnip un-interpolates
     * the vertex uv to a FRACTION (getUnInterpolatedU = (u-u0)/(u1-u0)) and
     * 1.21.1 TextureAtlasSprite.getU (real bytecode: u0 + (u1-u0)*u) takes
     * that fraction — the tile offset lands at off*16 px of the sheet. In
     * model uv units ([0,16] over the whole texture) the remap is
     * {@code u' = (u + tileX*16)/sheetSize}, v likewise — an affine that
     * commutes with the face rotation's corner permutation (verified:
     * the isolated side tile (0,3) of the pillar sheet is BYTE-IDENTICAL
     * to the plain texture; the index semantics verified 515/515 against
     * the real RotatedPillarCTBehaviour by CTProbe).
     *
     * <p>The connected sheets ship from the create jar on first use (the
     * block/ path auto-atlases; the sheets are referenced by NO model json
     * — only the runtime shifter — so no existing pack walk copies them).
     */
    private static void applyCtRemap(List<Path> jars, JsonArray elements,
                                     Map<String, String> textures, int[] ctIndices,
                                     TreeMap<String, byte[]> entries,
                                     List<String> warnings, String state) throws IOException {
        int ctKey = 0;
        for (JsonElement elE : elements) {
            JsonObject el = elE.getAsJsonObject();
            if (!el.has("faces")) {
                continue;
            }
            JsonObject faces = el.getAsJsonObject("faces").deepCopy();
            boolean changed = false;
            for (Map.Entry<String, JsonElement> f : faces.entrySet()) {
                int faceIdx = ctFaceIndex(f.getKey());
                if (faceIdx < 0 || !f.getValue().isJsonObject()) {
                    continue;
                }
                JsonObject face = f.getValue().getAsJsonObject();
                if (!face.has("texture") || !face.get("texture").getAsString().startsWith("#")) {
                    continue;
                }
                String texKey = face.get("texture").getAsString().substring(1);
                String sprite = textures.get(texKey);
                if (sprite == null) {
                    continue;
                }
                int sheet = ctSheetSize(sprite);
                if (sheet < 0) {
                    continue; // not a CT-textured face
                }
                int tileIdx = ctIndices[faceIdx];
                int tileX = tileIdx % sheet;
                int tileY = tileIdx / sheet;
                String connected = sprite + "_connected";
                String png = spritePathPng(connected);
                if (!entries.containsKey(png) && readPngFromJars(jars, png) == null) {
                    warnings.add("gallery ct: connected sheet missing: " + connected
                            + " (" + state + ")");
                    continue;
                }
                if (!entries.containsKey(png)) {
                    entries.put(png, readPngFromJars(jars, png));
                }
                // 14-al: the remap MUST land an explicit uv on the face. The
                // 26.3 item channel derives a null-uv face's rect from the
                // geometry ACROSS THE WHOLE FACE SPRITE — repointing the
                // texture at the 64x64/128x128 _connected sheet without
                // writing the uv would spread the ENTIRE sheet grid over the
                // face (the unrotated axis=y pillar composites carry
                // null-uv faces: the vanilla cube parent of the 26.3 client
                // ships no explicit uvs, and applyFaceUvs early-returns at
                // 0/0 — measured on the #91 pack bytes, g11061). The default
                // rect rides defaultFaceUv on the POST-BAKE element box +
                // the POST-BAKE face key (exact for the unrotated case,
                // where original == baked; the rotated variants already
                // carry explicit uvs from applyFaceUvs).
                double[] inRect = null;
                if (face.has("uv") && face.getAsJsonArray("uv").size() == 4) {
                    JsonArray uv = face.getAsJsonArray("uv");
                    inRect = new double[4];
                    for (int i = 0; i < 4; i++) {
                        inRect[i] = uv.get(i).getAsDouble();
                    }
                } else if (el.has("from") && el.has("to")
                        && el.getAsJsonArray("from").size() == 3
                        && el.getAsJsonArray("to").size() == 3) {
                    JsonArray from = el.getAsJsonArray("from");
                    JsonArray to = el.getAsJsonArray("to");
                    inRect = defaultFaceUv(f.getKey(),
                            from.get(0).getAsDouble(), from.get(1).getAsDouble(),
                            from.get(2).getAsDouble(),
                            to.get(0).getAsDouble(), to.get(1).getAsDouble(),
                            to.get(2).getAsDouble());
                }
                if (inRect == null) {
                    // no explicit uv and no derivable default — repointing
                    // would render the whole sheet; the face stays verbatim
                    warnings.add("gallery ct: no uv derivable for face " + f.getKey()
                            + " (" + state + ") — plain texture stays");
                    continue;
                }
                String newKey = texKey + "Ct" + (ctKey++);
                textures.put(newKey, connected);
                face.addProperty("texture", "#" + newKey);
                JsonArray out = new JsonArray();
                for (int i = 0; i < 4; i++) {
                    double u = inRect[i];
                    double off = (i % 2 == 0 ? tileX : tileY) * 16.0;
                    out.add((u + off) / sheet);
                }
                face.add("uv", out);
                // the rotation field survives: the affine is uniform over
                // the tile box and commutes with the corner permutation
                changed = true;
            }
            if (changed) {
                el.add("faces", faces);
            }
        }
    }

    /** The sheet size for a CT-textured sprite, or -1: the pillar side
     *  sprite (RECTANGLE 4x4) or the cap sprite (OMNIDIRECTIONAL 8x8) of
     *  the create palette family. The match is by PATH SHAPE, not by a
     *  stone list — a stone without a connected sheet fails the png read
     *  above and stays verbatim (fail-safe). */
    private static int ctSheetSize(String sprite) {
        if (sprite.startsWith("create:block/palettes/stone_types/pillar/")
                && sprite.endsWith("_cut_pillar")) {
            return 4;
        }
        if (sprite.startsWith("create:block/palettes/stone_types/cap/")
                && sprite.endsWith("_cut_cap")) {
            return 8;
        }
        return -1;
    }

    private static int ctFaceIndex(String face) {
        for (int i = 0; i < CT_FACE_ORDER.length; i++) {
            if (CT_FACE_ORDER[i].equals(face)) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Expand DEGENERATE (zero-thickness) element boxes to a sub-pixel
     * thickness. Create's bars/cap models draw their posts as FLAT PLANES
     * (from.x == to.x = 8); the chunk renderer draws them fine, but the 26.3
     * item-model surface bakes the degenerate box into a fat block (measured
     * run 41126658261: the all-false andesite_bars post rendered as a full
     * cube). A 0.04-unit inflation (0.25% of a block, ~0.15 px on the wall)
     * gives the baker a real box while staying visually identical.
     */
    static JsonObject inflateDegenerate(JsonObject element) {
        if (!element.has("from") || !element.has("to")) {
            return element;
        }
        JsonArray from = element.getAsJsonArray("from").deepCopy();
        JsonArray to = element.getAsJsonArray("to").deepCopy();
        if (from.size() != 3 || to.size() != 3) {
            return element;
        }
        boolean changed = false;
        for (int i = 0; i < 3; i++) {
            double a = from.get(i).getAsDouble();
            double b = to.get(i).getAsDouble();
            if (a == b) {
                // clamped: a plane ON the element limit must stay loadable —
                // the client rejects the whole model past -16/32 (measured:
                // the 3x3x3 mekanism:digital_miner at -16.02/32.02)
                from.set(i, new com.google.gson.JsonPrimitive(Math.max(a - 0.02, ELEMENT_MIN)));
                to.set(i, new com.google.gson.JsonPrimitive(Math.min(b + 0.02, ELEMENT_MAX)));
                changed = true;
            }
        }
        if (!changed) {
            return element;
        }
        JsonObject out = element.deepCopy();
        out.add("from", from);
        out.add("to", to);
        return out;
    }

    /**
     * Rename the element's face texture refs under the part prefix.
     *
     * <p>14-e268 THE BARE-SLOT REWRITE: a face texture value that names one
     * of the part's OWN texture keys WITHOUT the {@code #} (the measured
     * dynamictrees roots shape: {@code "texture": "roots"} against a map
     * carrying {@code roots: dynamictrees:block/roots}) was written verbatim
     * — and the 26.3 client resolves a bare face value as a CONCRETE material
     * id, never a slot lookup: {@code minecraft:roots} is stitched NOWHERE,
     * the quad silently stamps the BLOCKS-atlas missing sprite (no warn, no
     * unresolved-ref line), and the mixed tree aborts the whole
     * minecraft:paper host def. Rewrite every bare value that names a map
     * key into the proper {@code #<prefix><key>} ref — the mod's own texture
     * rides, which is never worse than the missingno the bare value baked.
     *
     * @param keys the part's texture-key set the bare values may name
     *             (nullable for the legacy call shapes — no bare rewrite)
     */
    private static JsonObject renameTextureRefs(JsonObject element, String prefix,
                                                java.util.Set<String> keys) {
        JsonObject out = element.deepCopy();
        if (!out.has("faces")) {
            return out;
        }
        JsonObject faces = out.getAsJsonObject("faces").deepCopy();
        JsonObject renamed = new JsonObject();
        for (Map.Entry<String, JsonElement> f : faces.entrySet()) {
            JsonObject face = f.getValue().getAsJsonObject().deepCopy();
            if (face.has("texture")) {
                String t = face.get("texture").getAsString();
                if (t.startsWith("#")) {
                    face.addProperty("texture", "#" + prefix + t.substring(1));
                } else if (keys != null && keys.contains(t)) {
                    face.addProperty("texture", "#" + prefix + t);
                }
            }
            renamed.add(f.getKey(), face);
        }
        out.add("faces", renamed);
        return out;
    }

    // ---- model graph resolution (composite parts) --------------------------------

    /** A resolved model: concrete texture map + the nearest elements array. */
    /** {@code displayScale}: the shrink an oversized OBJ mesh took to fit the
     *  element limits, undone by the item definition's transformation. */
    /** {@code guiDisplay}: the chain-resolved {@code display.gui} block
     *  (child-over-parent, the first level carrying the key wins — the same
     *  walk law gui_light rides) or null when no level carries one. The
     *  14-e299 receipt named the identity gui display the inv lane's disease:
     *  the modded block-model items carry their OWN gui display (the vanilla
     *  block/block.json = rotation [30,225,0] x scale 0.625 — the classic
     *  iso block-in-inventory pose) and the composite's identity discarded
     *  it — ours rendered the flat NONE-frame geometry where the truth drew
     *  the iso pose (bop black_sandstone: edge energy 8617 vs 68987, ae
     *  221242; the same item's WALL cell matched at ae 2887 — the disease is
     *  100% GUI-context). */
    private record ModelGraph(Map<String, String> textures, JsonArray elements,
                              double displayScale, String guiLight, JsonObject guiDisplay) {
    }

    private static boolean isObjModel(JsonObject json) {
        return json.has("loader") && json.has("model")
                && "neoforge:obj".equals(json.get("loader").getAsString());
    }

    /** The {@code neoforge:obj} geometry as elements, or null when its files are missing. */
    private static ObjGeometry readObjGeometry(List<Path> jars, JsonObject json,
                                               List<String> warnings) throws IOException {
        String ref = json.get("model").getAsString();
        int c = ref.indexOf(':');
        String file = "assets/" + ref.substring(0, c) + "/" + ref.substring(c + 1);
        byte[] obj = readPngFromJars(jars, file);
        if (obj == null) {
            warnings.add("gallery: obj missing: " + file);
            return null;
        }
        String text = new String(obj, StandardCharsets.UTF_8);
        Map<String, String> materials = new LinkedHashMap<>();
        for (String line : text.split("\n")) {
            if (line.startsWith("mtllib ")) {
                String mtl = file.substring(0, file.lastIndexOf('/') + 1) + line.substring(7).trim();
                byte[] bytes = readPngFromJars(jars, mtl);
                if (bytes != null) {
                    materials.putAll(ObjMesh.parseMtl(new String(bytes, StandardCharsets.UTF_8)));
                }
            }
        }
        boolean flipV = json.has("flip_v") && json.get("flip_v").getAsBoolean();
        List<ObjMesh.Face> faces = ObjMesh.parse(text, materials, flipV);
        double k = ObjMesh.fitElements(faces);
        return new ObjGeometry(ObjMesh.toElements(faces, k), k);
    }

    private record ObjGeometry(JsonArray elements, double scale) {
    }

    /** Turn the mesh's polygon markers into rectangles on a generated cutout sprite. */
    private static void materializeCutouts(List<Path> jars, ModelGraph mg,
                                           TreeMap<String, byte[]> entries,
                                           List<String> warnings) throws IOException {
        ObjMesh.materialize(mg.elements(), mg.textures(),
                sprite -> readPngFromJars(jars, spritePathPng(sprite)),
                WRAPPER_NS, entries, warnings);
    }

    /**
     * Model refs whose OBJ mesh shrank to fit, and by how much. The wrapper's
     * display transforms cannot undo it: the item_display NONE context reads
     * ItemTransform.NO_TRANSFORM (ItemTransforms.getTransform has no NONE case),
     * so {@link F2vPack#itemDef} restores it in the item definition instead.
     */
    private static final Map<String, Double> MODEL_SCALE = new java.util.concurrent.ConcurrentHashMap<>();
    private static final Map<String, JsonObject> ITEM_NODES = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * 14-e67 THE SCALE MANIFEST: drain the MODEL_SCALE table (the k>1
     * normalize compensations) to a side manifest next to the resolved rows.
     * THE OVERLAY JVM NEEDS IT: it never ran the build, its MODEL_SCALE map
     * is empty, and the served paper.json cannot serve as the k table for
     * the composite-node refs (the 14-cz/14-cy wrappers whose client node =
     * a minecraft:composite of sub-models — the parent ref never appears in
     * the definition, measured on the 496 seed: 30 of the 43 picked refs
     * missing). The replay/overlay reads it back with readScaleManifest.
     */
    static void writeScaleManifest(Path tsv) throws IOException {
        List<Map.Entry<String, Double>> rows = new ArrayList<>();
        for (Map.Entry<String, Double> e : MODEL_SCALE.entrySet()) {
            if (e.getValue() != 1.0) {
                rows.add(Map.entry(e.getKey(), e.getValue()));
            }
        }
        rows.sort(Map.Entry.comparingByKey());
        StringBuilder sb = new StringBuilder("# model normalize compensations "
                + "(ref\tk) — the page-composite overlay's unscale table\n");
        for (Map.Entry<String, Double> e : rows) {
            sb.append(e.getKey()).append('\t').append(e.getValue()).append('\n');
        }
        Files.createDirectories(tsv.getParent());
        Files.writeString(tsv, sb.toString(), StandardCharsets.UTF_8);
    }

    /** Read a scale manifest written by {@link #writeScaleManifest};
     *  missing file = empty (every ref rides k=1 — the honest legacy). */
    public static Map<String, Double> readScaleManifest(Path tsv) {
        Map<String, Double> out = new TreeMap<>();
        if (!Files.isRegularFile(tsv)) {
            return out;
        }
        for (String line : ioSafe(tsv)) {
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            String[] parts = line.split("\t", -1);
            if (parts.length < 2) {
                continue;
            }
            try {
                out.put(parts[0].trim(), Double.parseDouble(parts[1].trim()));
            } catch (NumberFormatException bad) {
                // the malformed row rides k=1
            }
        }
        return out;
    }

    private static List<String> ioSafe(Path tsv) {
        try {
            return Files.readAllLines(tsv, StandardCharsets.UTF_8);
        } catch (IOException readFail) {
            return List.of();
        }
    }

    static void resetModelScales() {
        MODEL_SCALE.clear();
        ITEM_NODES.clear();
    }

    static JsonObject itemNode(String ref) {
        JsonObject node = ITEM_NODES.get(ref);
        return node == null ? null : node.deepCopy();
    }

    /** The item definition's scale for a model ref (1 for all but oversized meshes). */
    static double modelScale(String ref) {
        return MODEL_SCALE.getOrDefault(ref, 1.0);
    }

    /**
     * docs/bugs.md #13 THE LIVE BIOME TINT (the pack half): the distinct face
     * {@code tintindex} values of a model's elements — the model's own JSON declares them
     * (the biome-tinted faces, the same field vanilla grass_block carries; the capture's
     * flags[1] column rides the same number for the gallery route). Empty when the model
     * declares no tints.
     */
    static java.util.TreeSet<Integer> elementTintIndices(JsonArray elements) {
        java.util.TreeSet<Integer> out = new java.util.TreeSet<>();
        for (JsonElement el : elements) {
            if (!el.isJsonObject() || !el.getAsJsonObject().has("faces")) {
                continue;
            }
            JsonObject faces = el.getAsJsonObject().getAsJsonObject("faces");
            for (Map.Entry<String, JsonElement> face : faces.entrySet()) {
                if (face.getValue().isJsonObject() && face.getValue().getAsJsonObject().has("tintindex")) {
                    try {
                        out.add(face.getValue().getAsJsonObject().get("tintindex").getAsInt());
                    } catch (RuntimeException malformed) {
                        // skipped: a non-numeric tintindex is not a tint declaration
                    }
                }
            }
        }
        return out;
    }

    /**
     * THE 26.3 LIVE-TINT SOURCE (the client jar primary source, this session's receipt:
     * net.minecraft.client.color.item.CustomModelDataSource — the fields are {@code index}
     * (NON_NEGATIVE_INT, default 0) and {@code default} (RGB_COLOR_CODEC, required); the
     * tint reads the display stack's custom_model_data component's COLORS, which the plugin
     * owns — the live biome color rides the stack, the def only names the source and the
     * fallback). The default = the vanilla grass color at the codec's own defaults (0.5,
     * 1.0) — computed from the 26.3 client jar's grass.png pixel (row 127, col 127):
     * 0x7CBD6B. The plugin's live value (LiveBiomeTint) replaces it per position.
     */
    static final int TINT_DEFAULT_GRASS = 0x7CBD6B;

    /** Adds the custom_model_data tint sources for {@code indices} to a model node. */
    static void applyLiveTintSources(JsonObject node, java.util.Set<Integer> indices) {
        if (indices.isEmpty()) {
            return;
        }
        JsonArray tints = new JsonArray();
        for (int index : indices) {
            JsonObject entry = new JsonObject();
            entry.addProperty("type", "minecraft:custom_model_data");
            entry.addProperty("index", index);
            entry.addProperty("default", TINT_DEFAULT_GRASS);
            tints.add(entry);
        }
        node.add("tints", tints);
    }

    private static void recordScale(String ref, double k) {
        if (k != 1) {
            MODEL_SCALE.put(ref, k);
        }
    }

    /** True for the vanilla built-in model markers ({@code builtin/generated}, {@code builtin/entity}...). */
    static boolean isBuiltinModel(String path) {
        return path != null && path.startsWith("builtin/");
    }

    /**
     * Walk the parent chain across ALL jars (mods first, the vanilla client
     * jar last): textures merge child-over-parent, elements come from the
     * nearest level that has them. Texture values are fully resolved
     * ({@code #ref} chains followed to concrete sprite ids).
     *
     * <p>NAMESPACE RULE (measured on the real 26.3 client jar): vanilla
     * models reference their parents BARE — {@code cube_all.json} says
     * {@code "parent": "block/cube"} — and a bare parent inherits the
     * NAMESPACE OF THE MODEL THAT REFERENCES IT, not the original ref's.
     * The walk therefore tracks the current hop's namespace: a namespaced
     * parent resets it, a bare parent keeps it (create:andesite_casing ->
     * minecraft:block/cube_all -> minecraft:block/cube -> minecraft:block/
     * block — the vanilla chain resolves only with per-hop tracking).
     */
    static ModelGraph resolveModelGraph(List<Path> jars, String ref,
                                        List<String> warnings) throws IOException {
        int colon = ref.indexOf(':');
        String ns = colon > 0 ? ref.substring(0, colon) : "minecraft";
        Map<String, String> textures = new LinkedHashMap<>();
        JsonArray elements = null;
        double displayScale = 1;
        String cur = ref;
        int depth = 0;
        // THE GUI LIGHT CHAIN LAW: vanilla resolves "gui_light" child-over-parent
        // (the walk here goes child -> parent, so the FIRST level carrying the
        // key wins), and a chain with the key nowhere rides the model
        // deserializer default "side". The measured 26.3 vanilla assets carry
        // the two values that matter: block/block.json = "side",
        // item/generated.json = "front".
        String guiLight = null;
        // THE GUI DISPLAY CHAIN LAW (the 14-e299 receipt's fix): vanilla
        // resolves display.<context> child-over-parent per context (the first
        // level defining the context wins). The composite needs the gui
        // context only; a chain ending at block/block inherits the vanilla
        // iso pose [30,225,0] x 0.625 (a REAL jar file the walk visits), a
        // chain ending at item/generated inherits none (identity = the flat
        // draw). Null here = the caller's identity fallback.
        JsonObject guiDisplay = null;
        while (cur != null && depth <= 16) {
            depth++;
            // resolve THIS hop: a namespaced ref wins, a bare ref rides the
            // namespace of the model we just came from
            String hopNs;
            String hopPath;
            int hc = cur.indexOf(':');
            if (hc > 0) {
                hopNs = cur.substring(0, hc);
                hopPath = cur.substring(hc + 1);
            } else {
                hopNs = ns;
                hopPath = cur;
            }
            ns = hopNs;
            if (isBuiltinModel(hopPath)) {
                // VANILLA BUILT-IN (builtin/generated, builtin/entity, ...):
                // the game synthesizes these in code, they are NOT jar files.
                // The chain ends here silently (item/generated = no elements,
                // the flat layer0 path) — the 624 "model missing" warnings
                // were this marker, not a lookup failure.
                break;
            }
            String file = "assets/" + hopNs + "/models/" + hopPath + ".json";
            JsonObject json = readJsonFromJars(jars, file);
            if (json == null && !hopNs.equals("minecraft")) {
                // 14-ay MINECRAFT FALLBACK (see copyModelGraph): a bare hop
                // tries the carried namespace first, then minecraft: — BOP's
                // bare vanilla parents (block/cube_all, block/template_fence_gate,
                // block/cross...) only exist under assets/minecraft/models/.
                String vfile = "assets/minecraft/models/" + hopPath + ".json";
                json = readJsonFromJars(jars, vfile);
                if (json != null) {
                    ns = "minecraft"; // the found level re-anchors bare hops below it
                }
            }
            if (json == null) {
                warnings.add("gallery: model missing in jar chain: " + file);
                break;
            }
            if (json.has("textures")) {
                for (Map.Entry<String, JsonElement> t : json.getAsJsonObject("textures").entrySet()) {
                    String sv = textureValue(t.getValue(), file + ":" + t.getKey(), warnings);
                    if (sv != null) {
                        textures.putIfAbsent(t.getKey(), sv);
                    }
                }
            }
            if (elements == null && (json.has("elements") || json.has("children"))) {
                elements = mergeModelGeometry(jars, json, "", textures, warnings, 0);
            }
            if (guiLight == null && json.has("gui_light")) {
                guiLight = json.get("gui_light").getAsString();
            }
            if (guiDisplay == null && json.has("display")) {
                JsonElement d = json.get("display");
                if (d.isJsonObject() && d.getAsJsonObject().has("gui")
                        && d.getAsJsonObject().get("gui").isJsonObject()) {
                    guiDisplay = d.getAsJsonObject().getAsJsonObject("gui").deepCopy();
                }
            }
            if (elements == null && isObjModel(json)) {
                ObjGeometry g = readObjGeometry(jars, json, warnings);
                if (g != null) {
                    elements = g.elements();
                    displayScale = g.scale();
                }
            }
            cur = json.has("parent") ? json.get("parent").getAsString() : null;
        }
        if (elements == null) {
            return new ModelGraph(textures, null, 1, guiLight == null ? "side" : guiLight, guiDisplay);
        }
        // resolve #ref chains to concrete sprite ids
        Map<String, String> resolved = new LinkedHashMap<>();
        for (Map.Entry<String, String> t : textures.entrySet()) {
            String v = t.getValue();
            int hops = 0;
            while (v.startsWith("#") && hops++ < 8) {
                String next = textures.get(v.substring(1));
                if (next == null) {
                    break;
                }
                v = next;
            }
            resolved.put(t.getKey(), v);
        }
        return new ModelGraph(resolved, elements, displayScale,
                guiLight == null ? "side" : guiLight, guiDisplay);
    }

    /**
     * Collect one model level's geometry: the own {@code elements} array (if
     * any) PLUS every {@code children} sub-model flattened — the
     * {@code neoforge:composite} loader shape (create 6.0 ships
     * nixie_tube / display_link / stock_link this way). The naive
     * elements-only walk resolved those chains as element-less and DROPPED
     * the rows (measured 14-o: 37 nixie gallery states never placed, the
     * whole white nixie wall empty on the truth side).
     *
     * <p>Child texture keys are namespaced with the child's key
     * (child {@code "connectors"} referencing {@code #0} ->
     * {@code #connectors_0}) so sibling children cannot collide, and each
     * child's own texture map rides along under the same prefix — the
     * {@code #ref} resolution below then sees concrete sprite ids exactly
     * like a plain model's. Child {@code render_type} hints (translucent
     * tubes) are dropped: the emitted composite renders on the solid layer,
     * an alpha-carrying sprite shows opaque.
     *
     * <p>14-bp CHILD PARENT CHAINS: a composite child that is a bare
     * {@code {"parent": ...}} ref carries NO inline geometry — the real
     * machine model rides the chain (mekanism's factory tiers: the
     * composite child {@code "base"} points at
     * {@code mekanism:block/factory/sawing/base}, whose elements ARE the
     * machine; measured run 42243329692: every factory tier's composite
     * came out element-less and the whole tier family dropped out of the
     * static channel). The chain merges each level's textures under the
     * child's prefix and takes the FIRST level carrying geometry; the
     * vanilla parent semantics hold (the child's own textures override the
     * chain's via putIfAbsent order).
     *
     * @return the merged element array, or null when the level carries no
     *         geometry at all (the parent walk continues)
     */
    private static JsonArray mergeModelGeometry(List<Path> jars, JsonObject json, String prefix,
                                                Map<String, String> textures, List<String> warnings,
                                                int depth) {
        JsonArray out = new JsonArray();
        if (json.has("elements")) {
            java.util.Set<String> levelKeys = new java.util.HashSet<>();
            if (json.has("textures") && json.getAsJsonObject("textures").isJsonObject()) {
                for (Map.Entry<String, JsonElement> t : json.getAsJsonObject("textures").entrySet()) {
                    levelKeys.add(t.getKey());
                }
            }
            for (JsonElement el : json.getAsJsonArray("elements")) {
                out.add(prefix.isEmpty() ? el.deepCopy()
                        : renameTextureRefs(el.getAsJsonObject(), prefix, levelKeys));
            }
        }
        if (json.has("children")) {
            for (Map.Entry<String, JsonElement> c : json.getAsJsonObject("children").entrySet()) {
                if (!c.getValue().isJsonObject()) {
                    continue;
                }
                JsonObject child = c.getValue().getAsJsonObject();
                String childPrefix = prefix + c.getKey() + "_";
                if (child.has("elements") && child.getAsJsonArray("elements")
                        .isJsonArray() && child.getAsJsonArray("elements").size() > 0) {
                    if (child.has("textures") && child.getAsJsonObject("textures").isJsonObject()) {
                        for (Map.Entry<String, JsonElement> t : child.getAsJsonObject("textures")
                                .entrySet()) {
                            String sv = textureValue(t.getValue(), childPrefix + t.getKey(), warnings);
                            if (sv != null) {
                                textures.putIfAbsent(childPrefix + t.getKey(), sv);
                            }
                        }
                    }
                    for (JsonElement el : child.getAsJsonArray("elements")) {
                        out.add(renameTextureRefs(el.getAsJsonObject(), childPrefix,
                                child.has("textures") && child.getAsJsonObject("textures").isJsonObject()
                                        ? child.getAsJsonObject("textures").keySet()
                                        : java.util.Set.of()));
                    }
                } else if (child.has("parent") && child.get("parent").isJsonPrimitive() && jars != null) {
                    JsonArray chained = mergeChildChain(jars, child, childPrefix, textures,
                            warnings, depth);
                    if (chained != null) {
                        out.addAll(chained);
                    }
                }
            }
        }
        return out.size() == 0 ? null : out;
    }

    /**
     * One texture-map value -> the sprite ref string, or null when the
     * value carries no string sprite. The vanilla format = a string per
     * key, but modded models ship OBJECT-valued textures (the extended
     * texture form: a resource path plus tint/metadata siblings) —
     * {@code getAsString()} on them throws UnsupportedOperationException
     * and killed the whole pack build (measured run 44131543348, the
     * survival-merge seed: JsonObject at resolveModelGraph). The read
     * order = the common extended-form fields; anything else = SKIPPED
     * with a warning — the model keeps its other textures, the build
     * survives, and the warning = the honesty channel (the object-texture
     * tint semantics = the owner's design decision, never guessed here).
     */
    private static String textureValue(JsonElement v, String where, List<String> warnings) {
        if (v.isJsonPrimitive()) {
            return v.getAsString();
        }
        if (v.isJsonObject()) {
            JsonObject o = v.getAsJsonObject();
            for (String f : List.of("resource", "sprite", "texture", "path", "id")) {
                if (o.has(f) && o.get(f).isJsonPrimitive()) {
                    return o.get(f).getAsString();
                }
            }
        }
        warnings.add("gallery: object-valued texture skipped: " + where);
        return null;
    }

    /**
     * One composite child's PARENT chain (14-bp): merge the child's own
     * textures under its prefix, then walk {@code parent} refs (each
     * level's textures join under the same prefix, the first level that
     * carries geometry — inline elements or nested children — wins; the
     * walk continues through geometry-less levels exactly like
     * {@code resolveModelGraph}'s parent walk). Bounded: 8 chain levels,
     * depth-guarded against cycles.
     */
    private static JsonArray mergeChildChain(List<Path> jars, JsonObject child, String prefix,
                                             Map<String, String> textures, List<String> warnings,
                                             int depth) {
        if (depth > 8) {
            warnings.add("gallery: composite child chain deeper than 8 at " + prefix
                    + " — stopped");
            return null;
        }
        if (child.has("textures") && child.getAsJsonObject("textures").isJsonObject()) {
            for (Map.Entry<String, JsonElement> t : child.getAsJsonObject("textures").entrySet()) {
                String sv = textureValue(t.getValue(), prefix + t.getKey(), warnings);
                if (sv != null) {
                    textures.putIfAbsent(prefix + t.getKey(), sv);
                }
            }
        }
        String cur = child.get("parent").getAsString();
        int hops = 0;
        while (cur != null && !cur.isEmpty() && hops++ <= 8) {
            JsonObject pj = readParentModelJson(jars, cur, warnings);
            if (pj == null) {
                warnings.add("gallery: composite child parent missing in jars: " + cur
                        + " (child " + prefix + ")");
                break;
            }
            if (pj.has("textures") && pj.getAsJsonObject("textures").isJsonObject()) {
                for (Map.Entry<String, JsonElement> t : pj.getAsJsonObject("textures").entrySet()) {
                    String sv = textureValue(t.getValue(), prefix + t.getKey(), warnings);
                    if (sv != null) {
                        textures.putIfAbsent(prefix + t.getKey(), sv);
                    }
                }
            }
            JsonArray geo = mergeModelGeometry(jars, pj, prefix, textures, warnings, depth + 1);
            if (geo != null) {
                return geo;
            }
            cur = pj.has("parent") && pj.get("parent").isJsonPrimitive()
                    ? pj.get("parent").getAsString() : null;
        }
        return null;
    }

    /**
     * One parent ref -> the model json. A namespaced ref resolves in its
     * namespace; a bare ref is a vanilla parent (the 14-ay rule) — the
     * minecraft assets carry it.
     */
    private static JsonObject readParentModelJson(List<Path> jars, String ref, List<String> warnings) {
        String file;
        if (ref.contains(":")) {
            int colon = ref.indexOf(':');
            file = "assets/" + ref.substring(0, colon) + "/models/" + ref.substring(colon + 1) + ".json";
        } else {
            file = "assets/minecraft/models/" + ref + ".json";
        }
        try {
            JsonObject json = readJsonFromJars(jars, file);
            if (json == null && !file.startsWith("assets/minecraft/")) {
                int slash = file.indexOf("/models/");
                String bare = "assets/minecraft/models/" + file.substring(slash + 8);
                json = readJsonFromJars(jars, bare);
            }
            return json;
        } catch (IOException bad) {
            warnings.add("gallery: composite child parent read failed: " + ref + " — " + bad);
            return null;
        }
    }

    // ---- rotation bake ------------------------------------------------------------

    /**
     * Bake variant x/y rotations into elements (vanilla applies x first,
     * then y). 90-degree steps only; per-element "rotation" origins rotate
     * with the element, axes remap, angles pass through.
     */
    static JsonArray bakeRotation(JsonArray elements, int xRot, int yRot, boolean uvlock) {
        if (xRot == 0 && yRot == 0 && !uvlock) {
            return elements;
        }
        JsonArray out = new JsonArray();
        for (JsonElement el : elements) {
            JsonObject e = el.getAsJsonObject().deepCopy();
            if (isEulerElement(e)) {
                out.add(bakeEulerElement(e, xRot, yRot));
                continue;
            }
            applyFaceUvs(e, xRot, yRot, uvlock);
            out.add(bakeElement(e, xRot, yRot));
        }
        return out;
    }

    /**
     * 14-ae/14-ag/14-ai history of the non-uvlock uv path: 14-ae wrote the
     * DEFAULT uv explicitly into every null-uv face (the 26.3 item channel
     * derives it from the ROTATED geometry while the 1.21.1 truth derives it
     * from the ORIGINAL geometry + direction). 14-ag added the V-mirror on
     * the x-remapped faces (the canonicalisation loses the rotated winding) —
     * validated pixel-wise on #84. 14-ai REPLACES the v-swap with the EXACT
     * winding transport (UvLock.bakePlainFace): the truth's position-rematch
     * (recalculateWinding carrying the uv with the vertex) puts the raw walk
     * slot perm[j] at the mapped canonical corner j for EVERY face with a
     * non-identity transport permutation — the v-swap was exact only for the
     * reflection-class perms and a U-mirror approximation for the cycle-class
     * ones (X90_Y0 up, X180_Y0 north, X0_Y90 down, ...) — see
     * scripts/f2v/uvlock/UvLockVerify.java layer F/G.
     */
    /**
     * 14-ah/14-ai: the uv processing for one baked element. BOTH branches run
     * the measured transport machinery (UvLock): UVLOCKED variants recompute
     * EVERY face uv through the truth's recomputeUVs chain first
     * (bakeUvlockFace); NON-uvlocked variants ride the raw rect
     * (default or explicit, with its rotation field) through the same
     * k-fitted winding relabel (bakePlainFace). Identity-permutation faces
     * stay verbatim. Verified per-corner-exact by UvLockVerify (layers
     * B-E for uvlock, G for the plain path — ALL OK vs the real classes).
     */
    private static void applyFaceUvs(JsonObject el, int xRot, int yRot, boolean uvlock) {
        if (xRot == 0 && yRot == 0 && !uvlock) {
            return;
        }
        if (!el.has("from") || !el.has("to") || !el.has("faces")) {
            return;
        }
        JsonArray from = el.getAsJsonArray("from");
        JsonArray to = el.getAsJsonArray("to");
        if (from.size() != 3 || to.size() != 3) {
            return;
        }
        double x1 = from.get(0).getAsDouble();
        double y1 = from.get(1).getAsDouble();
        double z1 = from.get(2).getAsDouble();
        double x2 = to.get(0).getAsDouble();
        double y2 = to.get(1).getAsDouble();
        double z2 = to.get(2).getAsDouble();
        JsonObject faces = el.getAsJsonObject("faces").deepCopy();
        boolean changed = false;
        for (Map.Entry<String, JsonElement> f : faces.entrySet()) {
            JsonObject face = f.getValue().getAsJsonObject();
            if (!face.has("texture")) {
                continue;
            }
            float[] inRect = new float[4];
            int inRot = 0;
            if (face.has("uv")) {
                JsonArray uv = face.getAsJsonArray("uv");
                if (uv.size() != 4) {
                    continue;
                }
                for (int i = 0; i < 4; i++) {
                    inRect[i] = uv.get(i).getAsFloat();
                }
            } else {
                double[] def = defaultFaceUv(f.getKey(), x1, y1, z1, x2, y2, z2);
                if (def == null) {
                    continue;
                }
                for (int i = 0; i < 4; i++) {
                    inRect[i] = (float) def[i];
                }
            }
            if (face.has("rotation")) {
                inRot = ((face.get("rotation").getAsInt() % 360) + 360) % 360;
            }
            float[] out = new float[5];
            if (uvlock) {
                UvLock.bakeUvlockFace(inRect, inRot, f.getKey(), xRot, yRot, out);
            } else {
                UvLock.bakePlainFace(inRect, inRot, f.getKey(), xRot, yRot, out);
            }
            JsonArray arr = new JsonArray();
            for (double d : out) {
                arr.add(d);
            }
            arr.remove(arr.size() - 1);
            face.add("uv", arr);
            int rotOut = (int) out[4];
            if (rotOut != 0) {
                face.addProperty("rotation", rotOut);
            } else if (face.has("rotation")) {
                face.remove("rotation");
            }
            changed = true;
        }
        if (changed) {
            el.add("faces", faces);
        }
    }

    /**
     * Decompiled 26.3 FaceBakery.defaultFaceUV (uv units are texels 0..16,
     * x1..z2 = the UNROTATED from/to):
     * DOWN [x1,16-z2,x2,16-z1]; UP [x1,z1,x2,z2];
     * NORTH [16-x2,16-y2,16-x1,16-y1]; SOUTH [x1,16-y2,x2,16-y1];
     * WEST [z1,16-y2,z2,16-y1]; EAST [16-z2,16-y2,16-z1,16-y1].
     */
    private static double[] defaultFaceUv(String face, double x1, double y1, double z1,
                                          double x2, double y2, double z2) {
        return switch (face) {
            case "down" -> new double[]{x1, 16 - z2, x2, 16 - z1};
            case "up" -> new double[]{x1, z1, x2, z2};
            case "north" -> new double[]{16 - x2, 16 - y2, 16 - x1, 16 - y1};
            case "south" -> new double[]{x1, 16 - y2, x2, 16 - y1};
            case "west" -> new double[]{z1, 16 - y2, z2, 16 - y1};
            case "east" -> new double[]{16 - z2, 16 - y2, 16 - z1, 16 - y1};
            default -> null;
        };
    }

    private static boolean isEulerElement(JsonObject e) {
        return e.has("rotation") && e.getAsJsonObject("rotation").has("x");
    }

    /**
     * A mesh element keeps its local box, UVs and face key: the variant
     * rotation composes into its Euler rotation and moves its origin.
     */
    private static JsonObject bakeEulerElement(JsonObject e, int xRot, int yRot) {
        JsonObject rot = e.getAsJsonObject("rotation");
        JsonArray origin = rot.getAsJsonArray("origin");
        double[] o = {origin.get(0).getAsDouble(), origin.get(1).getAsDouble(),
                origin.get(2).getAsDouble()};
        JsonArray movedOrigin = bakeVec(origin, xRot, yRot);
        double[] moved = {movedOrigin.get(0).getAsDouble(), movedOrigin.get(1).getAsDouble(),
                movedOrigin.get(2).getAsDouble()};
        double[][] cols = ObjMesh.columnsOf(rot.get("x").getAsDouble(),
                rot.get("y").getAsDouble(), rot.get("z").getAsDouble());
        double[][] out = new double[3][3];
        for (int i = 0; i < 3; i++) {
            JsonArray tip = new JsonArray();
            for (int k = 0; k < 3; k++) {
                tip.add(o[k] + cols[i][k]);
            }
            JsonArray t = bakeVec(tip, xRot, yRot);
            for (int k = 0; k < 3; k++) {
                out[i][k] = t.get(k).getAsDouble() - moved[k];
            }
        }
        double[] angles = ObjMesh.eulerOf(out);
        JsonObject newRot = new JsonObject();
        newRot.add("origin", movedOrigin);
        newRot.addProperty("x", angles[0]);
        newRot.addProperty("y", angles[1]);
        newRot.addProperty("z", angles[2]);
        e.add("rotation", newRot);
        for (String key : List.of("from", "to")) {
            JsonArray v = e.getAsJsonArray(key);
            JsonArray shifted = new JsonArray();
            for (int k = 0; k < 3; k++) {
                shifted.add(v.get(k).getAsDouble() + moved[k] - o[k]);
            }
            e.add(key, shifted);
        }
        return e;
    }

    private static JsonObject bakeElement(JsonObject el, int xRot, int yRot) {
        JsonObject e = el.deepCopy();
        JsonArray from = e.has("from") ? bakeVec(e.getAsJsonArray("from"), xRot, yRot) : null;
        JsonArray to = e.has("to") ? bakeVec(e.getAsJsonArray("to"), xRot, yRot) : null;
        if (from != null && to != null) {
            sortBoxPair(from, to);
            e.add("from", from);
            e.add("to", to);
        }
        if (e.has("rotation") && e.getAsJsonObject("rotation").has("origin")) {
            JsonObject rot = e.getAsJsonObject("rotation").deepCopy();
            rot.add("origin", bakeVec(rot.getAsJsonArray("origin"), xRot, yRot));
            if (rot.has("axis")) {
                rot.addProperty("axis", remapAxis(rot.get("axis").getAsString(), xRot, yRot));
            }
            e.add("rotation", rot);
        }
        if (e.has("faces")) {
            JsonObject faces = e.getAsJsonObject("faces").deepCopy();
            JsonObject out = new JsonObject();
            for (Map.Entry<String, JsonElement> f : faces.entrySet()) {
                out.add(remapFace(f.getKey(), xRot, yRot), bakeFace(f.getValue().getAsJsonObject(), xRot, yRot));
            }
            e.add("faces", out);
        }
        return e;
    }

    private static JsonElement bakeFace(JsonObject face, int xRot, int yRot) {
        JsonObject f = face.deepCopy();
        if (f.has("cullface")) {
            f.addProperty("cullface", remapFace(f.get("cullface").getAsString(), xRot, yRot));
        }
        return f;
    }

    /** Rotate one XYZ point (block space 0..16, center 8) by x then y. */
    private static JsonArray bakeVec(JsonArray v, int xRot, int yRot) {
        double x = v.get(0).getAsDouble();
        double y = v.get(1).getAsDouble();
        double z = v.get(2).getAsDouble();
        double ny = y, nz = z;
        switch (xRot) {
            case 90 -> { ny = z; nz = 16 - y; }
            case 180 -> { ny = 16 - y; nz = 16 - z; }
            case 270 -> { ny = 16 - z; nz = y; }
            default -> { }
        }
        double nx2 = x, nz2 = nz;
        switch (yRot) {
            case 90 -> { nx2 = 16 - nz; nz2 = x; }
            case 180 -> { nx2 = 16 - x; nz2 = 16 - nz; }
            case 270 -> { nx2 = nz; nz2 = 16 - x; }
            default -> { }
        }
        JsonArray out = new JsonArray();
        out.add(nx2);
        out.add(ny);
        out.add(nz2);
        return out;
    }

    /**
     * Per-axis min/max of the baked from/to PAIR. A 90-degree rotation maps
     * a box's min corner into a max-corner slot (e.g. y=90 sends from.x=7
     * to x=9), so the raw baked from/to come out UNSORTED (from.x > to.x).
     * Vanilla renders through quaternions and never sees inverted boxes;
     * the stock geometry builder draws them INVISIBLE (measured on the
     * acacia_window_pane / chain-gearshift composites: every rotated part
     * missing from the ours-leg render). The box REGION is invariant under
     * the rotation, so sorting the pair per axis recovers the vanilla
     * geometry exactly; face directions were already remapped to the rotated
     * directions, and each face's plane sits on the sorted box's matching
     * side (zero-thickness faces keep their single plane).
     */
    private static void sortBoxPair(JsonArray from, JsonArray to) {
        for (int i = 0; i < 3; i++) {
            double a = from.get(i).getAsDouble();
            double b = to.get(i).getAsDouble();
            from.set(i, new com.google.gson.JsonPrimitive(Math.min(a, b)));
            to.set(i, new com.google.gson.JsonPrimitive(Math.max(a, b)));
        }
    }

    /** Face-direction remap under x-then-y rotation. */
    private static String remapFace(String face, int xRot, int yRot) {
        String f = face;
        switch (xRot) {
            case 90 -> f = switch (f) {
                case "up" -> "north"; case "north" -> "down"; case "down" -> "south";
                case "south" -> "up"; default -> f;
            };
            case 180 -> f = switch (f) {
                case "up" -> "down"; case "down" -> "up"; case "north" -> "south";
                case "south" -> "north"; default -> f;
            };
            case 270 -> f = switch (f) {
                case "up" -> "south"; case "south" -> "down"; case "down" -> "north";
                case "north" -> "up"; default -> f;
            };
            default -> { }
        }
        switch (yRot) {
            case 90 -> f = switch (f) {
                case "north" -> "east"; case "east" -> "south"; case "south" -> "west";
                case "west" -> "north"; default -> f;
            };
            case 180 -> f = switch (f) {
                case "north" -> "south"; case "south" -> "north"; case "east" -> "west";
                case "west" -> "east"; default -> f;
            };
            case 270 -> f = switch (f) {
                case "north" -> "west"; case "west" -> "south"; case "south" -> "east";
                case "east" -> "north"; default -> f;
            };
            default -> { }
        }
        return f;
    }

    /** Rotation-axis remap under x-then-y rotation (unsigned axes). */
    private static String remapAxis(String axis, int xRot, int yRot) {
        String a = axis;
        if (xRot == 90 || xRot == 270) {
            a = switch (a) { case "y" -> "z"; case "z" -> "y"; default -> a; };
        }
        if (yRot == 90 || yRot == 270) {
            a = switch (a) { case "x" -> "z"; case "z" -> "x"; default -> a; };
        }
        return a;
    }

    /**
     * S2 display bake: the element list of a uvlock look rotated by x then y ({@link #bakeRotation}, uvlock on),
     * with the element rotation's axis sign fixed. A rotation axis that maps onto a NEGATIVE unit axis flips
     * its angle (Rot(-e, t) = Rot(e, -t)); bakeRotation alone remaps the axis unsigned.
     */
    static JsonArray bakeDisplayElements(JsonArray elements, int xRot, int yRot) {
        JsonArray baked = bakeRotation(elements, xRot, yRot, true);
        for (int i = 0; i < elements.size(); i++) {
            JsonObject src = elements.get(i).getAsJsonObject();
            if (!src.has("rotation") || !src.get("rotation").isJsonObject()) {
                continue;
            }
            JsonObject rot = src.getAsJsonObject("rotation");
            if (!rot.has("axis") || !rot.has("angle")) {
                continue;
            }
            int k = "xyz".indexOf(rot.get("axis").getAsString());
            if (k < 0) {
                continue;
            }
            JsonArray centre = new JsonArray();
            centre.add(8.0);
            centre.add(8.0);
            centre.add(8.0);
            JsonArray tip = new JsonArray();
            for (int c = 0; c < 3; c++) {
                tip.add(c == k ? 9.0 : 8.0);
            }
            JsonArray a = bakeVec(centre, xRot, yRot);
            JsonArray b = bakeVec(tip, xRot, yRot);
            int best = 0;
            for (int c = 1; c < 3; c++) {
                if (Math.abs(b.get(c).getAsDouble() - a.get(c).getAsDouble())
                        > Math.abs(b.get(best).getAsDouble() - a.get(best).getAsDouble())) {
                    best = c;
                }
            }
            double sign = Math.signum(b.get(best).getAsDouble() - a.get(best).getAsDouble());
            JsonObject out = baked.get(i).getAsJsonObject();
            JsonObject newRot = out.getAsJsonObject("rotation").deepCopy();
            newRot.addProperty("axis", String.valueOf("xyz".charAt(best)));
            newRot.addProperty("angle", sign * rot.get("angle").getAsDouble());
            out.add("rotation", newRot);
        }
        return baked;
    }

    /**
     * S2 display bake: a uvlock look rotated by x/y as a standalone model (no parent) under
     * {@code c-imagine:_display_uv/<bakeKey>}: the resolved graph's elements rotated by
     * {@link #bakeDisplayElements}, its textures hosted as the composite does. Returns the model
     * ref, or null when the chain has no elements or no texture.
     */
    static String bakeUvlockDisplayModel(List<Path> jars, String modelRef, int xRot, int yRot, String bakeKey,
                                         TreeMap<String, byte[]> entries, List<String> warnings) throws IOException {
        ModelGraph mg = resolveModelGraph(jars, modelRef, warnings);
        if (mg == null || mg.elements == null || mg.elements.size() == 0) {
            return null;
        }
        materializeCutouts(jars, mg, entries, warnings);
        mg = new ModelGraph(resolveTextureChains(mg.textures), mg.elements, mg.displayScale(),
                mg.guiLight(), mg.guiDisplay());
        Map<String, String> textures = hostCompositeTextures(jars, mg, "uv/", true, modelRef, entries, warnings);
        if (textures.isEmpty()) {
            warnings.add("display uv bake without textures: " + modelRef);
            return null;
        }
        JsonObject texObj = new JsonObject();
        for (Map.Entry<String, String> t : textures.entrySet()) {
            texObj.addProperty(t.getKey(), t.getValue());
        }
        JsonObject model = new JsonObject();
        model.add("textures", texObj);
        model.add("elements", bakeDisplayElements(mg.elements, xRot, yRot));
        entries.put("assets/" + WRAPPER_NS + "/models/" + DISPLAY_UV_DIR + "/" + bakeKey + ".json",
                model.toString().getBytes(StandardCharsets.UTF_8));
        return WRAPPER_NS + ":" + DISPLAY_UV_DIR + "/" + bakeKey;
    }

    /** The shared hosted key of a sprite: {@code uv/<ns>/<path>} with the bare name in minecraft. */
    static String spriteShareKey(String sprite) {
        int c = sprite.indexOf(':');
        String ns = c > 0 ? sprite.substring(0, c) : "minecraft";
        return "uv/" + (ns + "/" + spritePathOf(sprite)).replaceAll("[^A-Za-z0-9_/.-]", "_");
    }

    /**
     * Texture keys that name another key ({@code "#casing": "#1"}) resolved to their sprite, bounded
     * depth; a key that never resolves keeps its {@code #} ref (the checker reports it).
     */
    static Map<String, String> resolveTextureChains(Map<String, String> textures) {
        Map<String, String> out = new LinkedHashMap<>();
        for (Map.Entry<String, String> t : textures.entrySet()) {
            String v = t.getValue();
            for (int depth = 0; depth < 16 && v.startsWith("#") && textures.containsKey(v.substring(1)); depth++) {
                v = textures.get(v.substring(1));
            }
            out.put(t.getKey(), v);
        }
        return out;
    }

    /** The model directory of the S2 baked uvlock display models (under the c-imagine namespace). */
    static final String DISPLAY_UV_DIR = "_display_uv";

    // ---- jar json -----------------------------------------------------------------

    /** Read one JSON resource from the first jar that carries it. */
    static JsonObject readJsonFromJars(List<Path> jars, String file) throws IOException {
        byte[] bytes = jarCache(jars).read(file);
        return bytes == null ? null
                : JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject();
    }
}
