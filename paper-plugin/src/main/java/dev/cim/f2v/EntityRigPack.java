package dev.cim.f2v;

import dev.cim.rig.RigTable;
import dev.f2v.vm.discovery.ArmorVisualBytecodeScanner;
import dev.f2v.vm.discovery.EntityRigGeometry;
import dev.f2v.vm.discovery.ModScanner;
import dev.f2v.vm.discovery.RendererBytecodeScanner;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.ZipFile;

/**
 * Plan step 3: the per-part item models of the layer-only mod entities (see {@code dev.cim.rig.RigManager}).
 *
 * <p>For every entity class a mod declares whose renderer owns LayerDefinition geometry, each part with
 * boxes becomes one block-style item model in the pack, shown by one ItemDisplay on Paper:
 * <ul>
 * <li>elements are the part's boxes in element space: the part pivot sits at 8 (the centred item display),
 *     so a box at part-local {@code x} starts at {@code 8 + x};</li>
 * <li>element UVs come from the cube layout (texU, texV, size) scaled to the 16-unit block UV space, with
 *     the texture size from the rig; mirrored cubes swap the U of each face;</li>
 * <li>a part whose boxes do not fit the element window [-16, 32] is shrunk by 2 or 4 (element coordinates
 *     divided by the scale) and its rest transform has its rotation columns multiplied by the same scale, so
 *     the display shows the same size ({@code RigPose} then reproduces the original placement);</li>
 * <li>a model with more than {@link #MAX_PARTS} parts is skipped and logged.</li>
 * </ul>
 * The rig table (one row per part) is returned for {@link RigTable#FILE}; the pack carries the models,
 * the items definitions and the texture copies under {@code c-imagine:_rig/<ns>/<entity>/<part>}.
 */
public final class EntityRigPack {

    /** Entity rigs in the pack: -Dcim.rig.pack=false turns the emitter off for an A/B build. */
    public static final boolean ENABLED = !"false".equals(System.getProperty("cim.rig.pack", "true"));
    /** Models with more parts than this are skipped (logged) until part merging exists. */
    public static final int MAX_PARTS = 40;
    /** Block-model element coordinate of a part pivot (the centred item display). */
    static final float PIVOT = EntityRigGeometry.DISPLAY_PIVOT;
    private static final int[] SCALES = {1, 2, 4};
    static final String NAMESPACE = F2vPack.ALLOCATED_NS;
    static final String ROOT = "_rig";

    /** The table (entity key -> parts in model order), and what was skipped with the reason. */
    public record Result(Map<String, List<RigTable.Part>> table, List<String> skipped) {
    }

    private EntityRigPack() {
    }

    /**
     * Builds the rigs of the mods in {@code jars} and writes their models, items definitions and textures into
     * {@code entries}. A failure in one entity is logged in the result and never fails the pack.
     */
    public static Result build(List<Path> jars, TreeMap<String, byte[]> entries, List<String> warnings)
            throws IOException {
        Map<String, List<RigTable.Part>> table = new TreeMap<>();
        List<String> skipped = new ArrayList<>();
        if (jars == null || jars.isEmpty()) {
            return new Result(table, skipped);
        }
        List<ModScanner.Profile> profiles = ModScanner.scanEach(jars);
        Map<String, Boolean> seen = new LinkedHashMap<>();
        for (ModScanner.Profile profile : profiles) {
            if (profile == null || profile.modId == null || profile.modId.equals("?")) {
                continue;
            }
            List<String> classes = new ArrayList<>();
            for (ModScanner.EntityInfo info : profile.entities) {
                classes.add(info.clazz);
            }
            for (RendererBytecodeScanner.Surface surface : profile.rendererSurfaces) {
                if (surface.layerModel != null && !surface.layerModel.cubes.isEmpty()) {
                    classes.addAll(surface.entityTypes);
                }
            }
            for (String clazz : classes) {
                String path = modEntityPath(clazz);
                if (path == null || seen.put(profile.modId + ":" + path, Boolean.TRUE) != null) {
                    continue;
                }
                try {
                    rig(profiles, jars, profile.modId, path, entries, table, skipped, warnings);
                } catch (RuntimeException ex) {
                    skipped.add(profile.modId + ":" + path + " (" + ex.getClass().getSimpleName() + ")");
                }
            }
        }
        return new Result(table, skipped);
    }

    /** The table text for {@link RigTable#FILE}: the header, then one row per part. */
    public static String tableText(Result result) {
        StringBuilder sb = new StringBuilder(RigTable.HEADER);
        for (Map.Entry<String, List<RigTable.Part>> entity : result.table().entrySet()) {
            for (RigTable.Part part : entity.getValue()) {
                sb.append(entity.getKey()).append('\t').append(part.name()).append('\t').append(part.parent())
                        .append('\t').append(part.itemModel());
                for (float v : part.rest()) {
                    sb.append('\t').append(v);
                }
                sb.append('\n');
            }
        }
        return sb.toString();
    }

    private static void rig(List<ModScanner.Profile> profiles, List<Path> jars, String ns, String path,
                            Map<String, byte[]> entries, Map<String, List<RigTable.Part>> table,
                            List<String> skipped, List<String> warnings) throws IOException {
        RendererBytecodeScanner.Surface surface = RendererBytecodeScanner.entitySurfaceForEntity(profiles, ns, path);
        if (surface == null || surface.layerModel == null || surface.layerModel.cubes.isEmpty()) {
            return;
        }
        String key = ns + ":" + path;
        EntityRigGeometry.Rig rig = EntityRigGeometry.fromLayer(surface.clazz, true, surface.layerModel);
        if (rig == null) {
            return;
        }
        long renderedParts = rig.parts().stream().filter(p -> rig.boxes().stream().anyMatch(b -> b.part().equals(p.name())))
                .count();
        if (renderedParts > MAX_PARTS) {
            skipped.add(key + " (" + renderedParts + " parts > " + MAX_PARTS + ")");
            return;
        }
        // The renderer's own texture reference when its scan found one; else the entity texture convention.
        String texture = textureOf(surface.textureRefs);
        byte[] png = texture == null ? null : readEntry(jars, profiles, ns, texture);
        if (png == null) {
            texture = "entity/" + path + ".png";
            png = readEntry(jars, profiles, ns, texture);
        }
        if (png == null) {
            skipped.add(key + " (no texture " + texture + ")");
            return;
        }
        String entity = sanitize(path);
        String textureRef = NAMESPACE + ":item/" + ROOT + "/" + ns + "/" + entity;
        entries.put("assets/" + NAMESPACE + "/textures/item/" + ROOT + "/" + ns + "/" + entity + ".png", png);
        List<RigTable.Part> parts = new ArrayList<>();
        for (EntityRigGeometry.Part part : rig.parts()) {
            List<EntityRigGeometry.Box> boxes = new ArrayList<>();
            for (EntityRigGeometry.Box box : rig.boxes()) {
                if (box.part().equals(part.name())) {
                    boxes.add(box);
                }
            }
            if (boxes.isEmpty()) {
                continue;
            }
            int scale = scaleFor(boxes);
            if (scale == 0) {
                skipped.add(key + " part " + part.name() + " (exceeds the 4x element window)");
                continue;
            }
            String partName = sanitize(part.name());
            String modelRef = NAMESPACE + ":" + ROOT + "/" + ns + "/" + entity + "/" + partName;
            entries.put("assets/" + NAMESPACE + "/models/" + ROOT + "/" + ns + "/" + entity + "/" + partName + ".json",
                    model(boxes, scale, rig.textureWidth(), rig.textureHeight(), textureRef).getBytes(StandardCharsets.UTF_8));
            entries.put("assets/" + NAMESPACE + "/items/" + ROOT + "/" + ns + "/" + entity + "/" + partName + ".json",
                    F2vPack.allocatedItemDef(modelRef).getBytes(StandardCharsets.UTF_8));
            float[] rest = rig.restTransform(part.name());
            if (rest == null) {
                continue;
            }
            String parent = part.parent() == null || part.parent().isEmpty() ? "" : sanitize(part.parent());
            parts.add(new RigTable.Part(partName, parent, modelRef, scaled(rest, scale)));
        }
        if (parts.isEmpty()) {
            return;
        }
        table.put(key, parts);
        warnings.add("entity rig " + key + ": " + parts.size() + " parts");
    }

    /** The smallest scale (1, 2 or 4) that fits every box in the element window, or 0 when none does. */
    static int scaleFor(List<EntityRigGeometry.Box> boxes) {
        for (int scale : SCALES) {
            boolean fits = true;
            for (EntityRigGeometry.Box box : boxes) {
                float[] lo = {box.x() - box.inflate(), box.y() - box.inflate(), box.z() - box.inflate()};
                float[] hi = {box.x() + box.dx() + box.inflate(), box.y() + box.dy() + box.inflate(),
                        box.z() + box.dz() + box.inflate()};
                for (int a = 0; a < 3 && fits; a++) {
                    fits = lo[a] / scale >= EntityRigGeometry.ELEMENT_MIN - PIVOT
                            && hi[a] / scale <= EntityRigGeometry.ELEMENT_MAX - PIVOT;
                }
            }
            if (fits) {
                return scale;
            }
        }
        return 0;
    }

    /** The block model of one part: one element per box, faces named as the element's geometry. */
    static String model(List<EntityRigGeometry.Box> boxes, int scale, int texW, int texH, String textureRef) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\"textures\":{\"0\":\"").append(textureRef).append("\",\"particle\":\"").append(textureRef)
                .append("\"},\"elements\":[");
        boolean first = true;
        for (EntityRigGeometry.Box box : boxes) {
            if (!first) {
                sb.append(',');
            }
            first = false;
            element(sb, box, scale, texW, texH);
        }
        return sb.append("]}").toString();
    }

    private static void element(StringBuilder sb, EntityRigGeometry.Box b, int scale, int texW, int texH) {
        float[] from = {PIVOT + (b.x() - b.inflate()) / scale, PIVOT + (b.y() - b.inflate()) / scale,
                PIVOT + (b.z() - b.inflate()) / scale};
        float[] to = {PIVOT + (b.x() + b.dx() + b.inflate()) / scale, PIVOT + (b.y() + b.dy() + b.inflate()) / scale,
                PIVOT + (b.z() + b.dz() + b.inflate()) / scale};
        float w = b.dx();
        float h = b.dy();
        float d = b.dz();
        float u = b.texU();
        float v = b.texV();
        // Vanilla Cube polygon layout (ModelPart.Cube), mapped to block-model faces by geometry:
        // +x east, -x west, -y down, +y up, -z north, +z south.
        sb.append("{\"from\":[").append(num(from[0])).append(',').append(num(from[1])).append(',')
                .append(num(from[2])).append("],\"to\":[").append(num(to[0])).append(',').append(num(to[1]))
                .append(',').append(num(to[2])).append("],\"faces\":{");
        face(sb, "east", new float[] {u + d + w, v + d, u + 2 * d + w, v + d + h}, b.mirror(), texW, texH);
        face(sb, "west", new float[] {u, v + d, u + d, v + d + h}, b.mirror(), texW, texH);
        face(sb, "down", new float[] {u + d, v, u + d + w, v + d}, b.mirror(), texW, texH);
        face(sb, "up", new float[] {u + d + w, v, u + d + 2 * w, v + d}, b.mirror(), texW, texH);
        face(sb, "north", new float[] {u + d, v + d, u + d + w, v + d + h}, b.mirror(), texW, texH);
        face(sb, "south", new float[] {u + 2 * d + w, v + d, u + 2 * d + 2 * w, v + d + h}, b.mirror(), texW, texH);
        // Each face is followed by a comma; the last one is trimmed before the closing braces.
        sb.setLength(sb.length() - 1);
        sb.append("}}");
    }

    private static void face(StringBuilder sb, String name, float[] px, boolean mirror, int texW, int texH) {
        float u0 = px[0] * 16f / texW;
        float v0 = px[1] * 16f / texH;
        float u1 = px[2] * 16f / texW;
        float v1 = px[3] * 16f / texH;
        if (mirror) {
            float t = u0;
            u0 = u1;
            u1 = t;
        }
        sb.append('"').append(name).append("\":{\"uv\":[").append(num(u0)).append(',').append(num(v0)).append(',')
                .append(num(u1)).append(',').append(num(v1)).append("],\"texture\":\"#0\"},");
    }

    /** Rest matrix with its rotation columns multiplied by the shrink scale (see the class comment). */
    static float[] scaled(float[] rest, int scale) {
        float[] out = rest.clone();
        for (int c = 0; c < 3; c++) {
            for (int r = 0; r < 3; r++) {
                out[c * 4 + r] *= scale;
            }
        }
        return out;
    }

    private static String num(float v) {
        return String.format(Locale.ROOT, "%.4f", v).replaceAll("0+$", "").replaceAll("\\.$", "");
    }

    /** A mod's own entity class as a registry-style path, or null for vanilla and library classes. */
    static String modEntityPath(String clazz) {
        if (clazz == null || clazz.startsWith("net/minecraft/") || clazz.startsWith("java/")
                || clazz.startsWith("com/mojang/") || clazz.startsWith("net/neoforged/")) {
            return null;
        }
        return registryPath(clazz);
    }

    /** The registry-style path of an entity class: its simple name in snake_case ("PotatoProjectile" -> potato_projectile). */
    static String registryPath(String clazz) {
        if (clazz == null || clazz.isBlank()) {
            return null;
        }
        String simple = clazz.substring(Math.max(clazz.lastIndexOf('/'), clazz.lastIndexOf('$')) + 1);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < simple.length(); i++) {
            char c = simple.charAt(i);
            if (Character.isUpperCase(c)) {
                if (i > 0 && Character.isLowerCase(simple.charAt(i - 1))) {
                    sb.append('_');
                }
                sb.append(Character.toLowerCase(c));
            } else if (Character.isLetterOrDigit(c) || c == '_') {
                sb.append(c);
            } else {
                return null;
            }
        }
        return sb.length() == 0 ? null : sb.toString();
    }

    private static String sanitize(String name) {
        String s = name == null ? "" : name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_]", "_");
        return s.isEmpty() ? "_" : s;
    }

    /** The first texture reference of a renderer, as its path under {@code textures/} (e.g. {@code entity/x.png}). */
    static String textureOf(java.util.Collection<String> refs) {
        if (refs == null) {
            return null;
        }
        for (String ref : refs) {
            if (ref != null && ref.startsWith("textures/") && ref.endsWith(".png")) {
                return ref.substring("textures/".length());
            }
        }
        return null;
    }

    private static byte[] readEntry(List<Path> jars, List<ModScanner.Profile> profiles, String ns, String texturePath)
            throws IOException {
        for (ModScanner.Profile profile : profiles) {
            if (!ns.equals(profile.modId) || profile.jarFile == null || profile.jarFile.isEmpty()) {
                continue;
            }
            for (Path jar : jars) {
                if (!jar.getFileName().toString().equals(profile.jarFile)) {
                    continue;
                }
                try (ZipFile zip = new ZipFile(jar.toFile())) {
                    var entry = zip.getEntry("assets/" + ns + "/textures/" + texturePath);
                    return entry == null ? null : zip.getInputStream(entry).readAllBytes();
                }
            }
        }
        return null;
    }
}
