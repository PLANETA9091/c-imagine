package dev.cim.f2v;

import dev.cim.rig.RigTable;
import dev.f2v.vm.discovery.EntityRigGeometry;
import org.objectweb.asm.tree.ClassNode;
import dev.f2v.vm.discovery.EntityRendererBindings;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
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
     * Builds the rigs of the entity renderers the mods register in their client code (bytecode bindings, see
     * {@link EntityRendererBindings}) and writes their models, items definitions and textures into
     * {@code entries}. An entity that does not resolve or cannot be packed is logged in the result; it never
     * fails the pack.
     */
    public static Result build(List<Path> jars, TreeMap<String, byte[]> entries, List<String> warnings)
            throws IOException {
        Map<String, List<RigTable.Part>> table = new TreeMap<>();
        List<String> skipped = new ArrayList<>();
        if (jars == null || jars.isEmpty()) {
            return new Result(table, skipped);
        }
        for (Path jar : jars) {
            Map<String, ClassNode> nodes;
            try {
                nodes = EntityRigGeometry.readClasses(jar);
            } catch (IOException | RuntimeException ex) {
                skipped.add(jar.getFileName() + " (unreadable: " + ex.getClass().getSimpleName() + ")");
                continue;
            }
            EntityRendererBindings.Result found = EntityRendererBindings.scan(nodes);
            for (String reason : found.unresolved()) {
                warnings.add("entity renderer not bound: " + reason);
            }
            for (EntityRendererBindings.Binding binding : found.bindings()) {
                try {
                    if (table.containsKey(binding.key())) {
                        skipped.add(binding.key() + " (bound twice)");
                        continue;
                    }
                    rig(jar, nodes, binding, entries, table, skipped, warnings);
                } catch (IOException | RuntimeException ex) {
                    skipped.add(binding.key() + " (" + ex.getClass().getSimpleName() + ")");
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
                        .append('\t').append(part.itemModel()).append('\t').append(part.scale()).append('\t');
                for (int i = 0; i < part.chain().size(); i++) {
                    RigTable.Link link = part.chain().get(i);
                    if (i > 0) {
                        sb.append(';');
                    }
                    sb.append(link.name()).append(',').append(link.px()).append(',').append(link.py()).append(',')
                            .append(link.pz()).append(',').append(link.rx()).append(',').append(link.ry()).append(',')
                            .append(link.rz());
                }
                sb.append('\n');
            }
        }
        return sb.toString();
    }

    private static void rig(Path jar, Map<String, ClassNode> nodes, EntityRendererBindings.Binding binding,
                            Map<String, byte[]> entries, Map<String, List<RigTable.Part>> table,
                            List<String> skipped, List<String> warnings) throws IOException {
        String key = binding.key();
        ClassNode model = nodes.get(binding.modelClass());
        EntityRigGeometry.Rig rig = model == null ? null : EntityRigGeometry.rig(model, nodes);
        if (rig == null) {
            skipped.add(key + " (no model geometry for " + binding.modelClass() + ")");
            return;
        }
        long renderedParts = rig.parts().stream()
                .filter(p -> rig.boxes().stream().anyMatch(b -> b.part().equals(p.name()))).count();
        if (renderedParts > MAX_PARTS) {
            skipped.add(key + " (" + renderedParts + " parts > " + MAX_PARTS + ")");
            return;
        }
        if (binding.texturePath() == null || binding.textureNamespace() == null) {
            skipped.add(key + " (no texture reference in " + binding.rendererClass() + ")");
            return;
        }
        byte[] png = readEntry(jar, binding.textureNamespace(), binding.texturePath());
        if (png == null) {
            skipped.add(key + " (texture " + binding.textureNamespace() + ":" + binding.texturePath()
                    + " not in the jar)");
            return;
        }
        int colon = key.indexOf(':');
        String ns = key.substring(0, colon);
        String entity = sanitize(key.substring(colon + 1));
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
            List<RigTable.Link> chain = chainOf(rig, part.name());
            if (chain.isEmpty()) {
                continue;
            }
            String parent = part.parent() == null || part.parent().isEmpty() ? "" : sanitize(part.parent());
            parts.add(new RigTable.Part(partName, parent, modelRef, scale, chain));
        }
        if (parts.isEmpty()) {
            skipped.add(key + " (no part packable)");
            return;
        }
        table.put(key, parts);
        warnings.add("entity rig " + key + ": " + parts.size() + " parts from " + binding.rendererClass());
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

    /** The chain of a part: its ModelPart links from the model root to the part (raw names, pivots, rest rotations). */
    static List<RigTable.Link> chainOf(EntityRigGeometry.Rig rig, String part) {
        Map<String, EntityRigGeometry.Part> byName = new HashMap<>();
        for (EntityRigGeometry.Part p : rig.parts()) {
            byName.put(p.name(), p);
        }
        List<RigTable.Link> chain = new ArrayList<>();
        EntityRigGeometry.Part current = byName.get(part);
        for (int depth = 0; current != null && depth < 64; depth++) {
            chain.add(0, new RigTable.Link(current.name(), current.pivotX(), current.pivotY(), current.pivotZ(),
                    current.rotX(), current.rotY(), current.rotZ()));
            current = current.parent() == null || current.parent().isEmpty() ? null : byName.get(current.parent());
        }
        return chain;
    }

    private static String num(float v) {
        return String.format(Locale.ROOT, "%.4f", v).replaceAll("0+$", "").replaceAll("\\.$", "");
    }

    private static String sanitize(String name) {
        String s = name == null ? "" : name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_]", "_");
        return s.isEmpty() ? "_" : s;
    }

    private static byte[] readEntry(Path jar, String ns, String texturePath) throws IOException {
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            var entry = zip.getEntry("assets/" + ns + "/" + texturePath);
            return entry == null ? null : zip.getInputStream(entry).readAllBytes();
        }
    }
}
