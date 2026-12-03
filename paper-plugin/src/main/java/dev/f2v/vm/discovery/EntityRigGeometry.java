package dev.f2v.vm.discovery;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Entity rig geometry (plan step 2): the ModelParts and cubes of every vanilla-style entity model in
 * a mod jar, recovered from bytecode.
 *
 * <p>Input is a jar; output is one {@link Rig} per class that declares a static no-argument
 * {@code LayerDefinition} factory (the {@code createBodyLayer} pattern). The geometry comes from
 * {@link ArmorVisualBytecodeScanner#parseLayerModel}, so the existing bytecode interpreters do the
 * work; this class adds the rest pose composition and the element-range check that the pack
 * generator needs. The class is pure: no Paper, no Bukkit, and no class of the jar is loaded or run.
 *
 * <p>Units: all coordinates are vanilla ModelPart pixels (16 px = 1 block). Part pivots are relative
 * to the parent part, rotations are radians, and cube origins and sizes are relative to the owning
 * part's pivot. Nested jars (jar-in-jar) are not opened; they are out of scope here.
 */
public final class EntityRigGeometry {

    /** Block-model element bounds: each from/to coordinate must lie in [-16, 32] (model space, 16 = 1 block). */
    public static final float ELEMENT_MIN = -16f;
    public static final float ELEMENT_MAX = 32f;

    /**
     * Element-space coordinate of a part pivot when one part is one centred item display: block and item
     * models are centred on the display origin, so model (8, 8, 8) sits at the pivot. A part-local
     * coordinate c therefore lands at element coordinate c + 8.
     */
    public static final float DISPLAY_PIVOT = 8f;

    private static final int MAX_PARENT_DEPTH = 64;

    /** One ModelPart: authored pivot (parent-relative, pixels) and rest rotation (radians, applied Z, then Y, then X). */
    public record Part(String name, String parent, float pivotX, float pivotY, float pivotZ,
                       float rotX, float rotY, float rotZ) {
    }

    /** One cube: owning part, origin and size in pixels relative to that part's pivot, UV origin, inflate, mirror. */
    public record Box(String part, float x, float y, float z, float dx, float dy, float dz,
                      float inflate, int texU, int texV, boolean mirror) {

        /** True when the inflated box fits one block-model element on every axis, as one centred item display. */
        public boolean inElementRange() {
            return inElementRange(DISPLAY_PIVOT);
        }

        /** Same check with the part pivot at {@code pivot} in element space (0 = the model's corner origin). */
        public boolean inElementRange(float pivot) {
            return fits(pivot + x - inflate, pivot + x + dx + inflate)
                    && fits(pivot + y - inflate, pivot + y + dy + inflate)
                    && fits(pivot + z - inflate, pivot + z + dz + inflate);
        }

        private static boolean fits(float from, float to) {
            return from >= ELEMENT_MIN && to <= ELEMENT_MAX;
        }
    }

    /**
     * One recovered entity model. {@code restTransform} is the 4x4 column-major matrix from the model
     * root to a part (pixels, not divided by 16), composed as vanilla {@code ModelPart.translateAndRotate}
     * does: parent, then translate(pivot), then rotate Z, Y, X.
     */
    public record Rig(String modelClass, boolean entityModel, int textureWidth, int textureHeight,
                      List<Part> parts, List<Box> boxes, ModelPartAnimationScanner.Program animation) {

        /** Number of cubes whose inflated extent does not fit one block-model element. */
        public int boxesOutsideElementRange() {
            int n = 0;
            for (Box box : boxes) {
                if (!box.inElementRange()) n++;
            }
            return n;
        }

        /** Rest transform of a part from the model root, or null when the part is unknown. */
        public float[] restTransform(String part) {
            Map<String, Part> byName = new HashMap<>();
            for (Part p : parts) byName.put(p.name(), p);
            return restTransform(part, byName, 0);
        }

        private static float[] restTransform(String name, Map<String, Part> byName, int depth) {
            Part p = byName.get(name);
            if (p == null) return null;
            float[] local = mul(translation(p.pivotX(), p.pivotY(), p.pivotZ()),
                    mul(rotZ(p.rotZ()), mul(rotY(p.rotY()), rotX(p.rotX()))));
            Part parent = p.parent() == null || p.parent().isEmpty() ? null : byName.get(p.parent());
            if (parent == null || depth >= MAX_PARENT_DEPTH) return local;
            float[] above = restTransform(parent.name(), byName, depth + 1);
            return above == null ? local : mul(above, local);
        }
    }

    /** A scan result: the recovered rigs, the candidate classes that did not yield geometry, and the candidate count. */
    public record Scan(List<Rig> rigs, List<String> failed, int candidates) {
    }

    private EntityRigGeometry() {
    }

    /** Reads every class of the jar (no nested jars, no META-INF) and scans it. */
    public static Scan scanJar(Path jar) throws IOException {
        return scan(readClasses(jar));
    }

    /** Parsed class nodes of a jar, keyed by internal name. */
    public static Map<String, ClassNode> readClasses(Path jar) throws IOException {
        Map<String, ClassNode> nodes = new TreeMap<>();
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            for (ZipEntry e : Collections.list(zip.entries())) {
                String name = e.getName();
                if (!name.endsWith(".class") || name.startsWith("META-INF/") || name.endsWith("module-info.class")) continue;
                ClassNode node = new ClassNode();
                new ClassReader(zip.getInputStream(e).readAllBytes()).accept(node, ClassReader.SKIP_FRAMES);
                if (node.name != null) nodes.put(node.name, node);
            }
        }
        return nodes;
    }

    /** Scans already-parsed classes. Output order is by model class name, so runs are deterministic. */
    public static Scan scan(Map<String, ClassNode> classes) {
        List<Rig> rigs = new ArrayList<>();
        List<String> failed = new ArrayList<>();
        int candidates = 0;
        for (ClassNode node : new TreeMap<>(classes).values()) {
            if (!declaresLayerFactory(node)) continue;
            candidates++;
            try {
                Rig rig = rig(node, classes);
                if (rig == null) failed.add(node.name);
                else rigs.add(rig);
            } catch (RuntimeException ex) {
                failed.add(node.name + " (" + ex.getClass().getSimpleName() + ")");
            }
        }
        rigs.sort(Comparator.comparing(Rig::modelClass));
        failed.sort(Comparator.naturalOrder());
        return new Scan(List.copyOf(rigs), List.copyOf(failed), candidates);
    }

    /** Recovers one model, or returns null when the factory yields no cubes. */
    public static Rig rig(ClassNode model, Map<String, ClassNode> classes) {
        ArmorVisualBytecodeScanner.LayerModel layer = ArmorVisualBytecodeScanner.parseLayerModel(model, classes);
        if (layer == null || layer.cubes.isEmpty()) return null;
        return fromLayer(model.name, extendsEntityModel(model, classes), layer);
    }

    /** A rig from an already recovered layer (the renderer surface's geometry), or null without cubes. */
    public static Rig fromLayer(String modelClass, boolean entityModel, ArmorVisualBytecodeScanner.LayerModel layer) {
        if (layer == null || layer.cubes.isEmpty()) return null;
        List<Part> parts = new ArrayList<>();
        for (ArmorVisualBytecodeScanner.PartPose pose : layer.parts) {
            parts.add(new Part(pose.name, pose.parent == null ? "" : pose.parent,
                    pose.pivotX, pose.pivotY, pose.pivotZ, pose.rotX, pose.rotY, pose.rotZ));
        }
        List<Box> boxes = new ArrayList<>();
        for (ArmorVisualBytecodeScanner.Cube cube : layer.cubes) {
            boxes.add(new Box(cube.part, cube.x, cube.y, cube.z, cube.dx, cube.dy, cube.dz,
                    cube.inflate, cube.texU, cube.texV, cube.mirror));
        }
        return new Rig(modelClass, entityModel, layer.textureWidth, layer.textureHeight,
                List.copyOf(parts), List.copyOf(boxes), layer.animation);
    }

    /** A static, no-argument method that returns a LayerDefinition. */
    static boolean declaresLayerFactory(ClassNode node) {
        if (node.methods == null) return false;
        for (MethodNode method : node.methods) {
            if ((method.access & Opcodes.ACC_STATIC) != 0 && method.desc.startsWith("()")
                    && method.desc.endsWith("/LayerDefinition;")) {
                return true;
            }
        }
        return false;
    }

    /** Whether the superclass chain (inside the jar) reaches a vanilla entity-model base. */
    static boolean extendsEntityModel(ClassNode node, Map<String, ClassNode> classes) {
        String sup = node.superName;
        for (int i = 0; i < 8 && sup != null; i++) {
            if (sup.endsWith("/EntityModel") || sup.endsWith("/ListModel") || sup.endsWith("/HierarchicalModel")
                    || sup.endsWith("/HumanoidModel") || sup.endsWith("/AgeableListModel")) {
                return true;
            }
            ClassNode parent = classes.get(sup);
            sup = parent == null ? null : parent.superName;
        }
        return false;
    }

    // ---- 4x4 column-major helpers: element (row r, column c) lives at m[c * 4 + r] ----

    static float[] translation(float x, float y, float z) {
        return new float[] {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, x, y, z, 1};
    }

    static float[] rotX(float a) {
        float c = (float) Math.cos(a), s = (float) Math.sin(a);
        return new float[] {1, 0, 0, 0, 0, c, s, 0, 0, -s, c, 0, 0, 0, 0, 1};
    }

    static float[] rotY(float a) {
        float c = (float) Math.cos(a), s = (float) Math.sin(a);
        return new float[] {c, 0, -s, 0, 0, 1, 0, 0, s, 0, c, 0, 0, 0, 0, 1};
    }

    static float[] rotZ(float a) {
        float c = (float) Math.cos(a), s = (float) Math.sin(a);
        return new float[] {c, s, 0, 0, -s, c, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};
    }

    /** a * b for column-major 4x4 matrices. */
    static float[] mul(float[] a, float[] b) {
        float[] out = new float[16];
        for (int c = 0; c < 4; c++) {
            for (int r = 0; r < 4; r++) {
                float sum = 0;
                for (int k = 0; k < 4; k++) sum += a[k * 4 + r] * b[c * 4 + k];
                out[c * 4 + r] = sum;
            }
        }
        return out;
    }
}
