package dev.cim.rendercapture;

import com.mojang.blaze3d.vertex.PoseStack;
import java.io.IOException;
import java.io.PrintWriter;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import org.joml.Matrix4f;
import samebutdifferent.ecologics.client.model.SquirrelModel;

/**
 * Runs the real Ecologics {@code SquirrelModel.setupAnim} headless, reads every ModelPart pose,
 * converts it to a display transform (translation in blocks plus a quaternion, composed down the
 * hierarchy) and checks that transform against vanilla's own matrices.
 *
 * <p>Usage: {@code SquirrelPoseCheck <outDir> name:limbSwing:limbSwingAmount:ageInTicks:netHeadYaw:headPitch:baby ...}
 * (degrees for yaw and pitch, as the entity renderer passes them). Writes {@code poses-rest.csv}
 * (the baked pose before any setupAnim) and one {@code poses-<name>.csv} per case.
 *
 * <p>The vanilla check uses only vanilla code: {@code ModelPart.translateAndRotate} on a PoseStack,
 * chained root to part. The composition under test is {@link PoseMath}. Quaternion order (Z, Y, X)
 * is therefore checked against vanilla, not against a formula of ours.
 */
public final class SquirrelPoseCheck {

    /** Max abs difference allowed for pose fields (pixels or radians) and for matrix entries. */
    static final double TOL = 1e-5;

    /** One part in tree order, root first. parent is the index of its parent, -1 for the root. */
    record Part(String name, int parent, ModelPart part) {}

    private SquirrelPoseCheck() {}

    public static void main(String[] args) throws Exception {
        if (args.length < 1) {
            System.err.println("usage: SquirrelPoseCheck <outDir> [name:L:A:T:Y:P:baby ...]");
            System.exit(2);
        }
        Path outDir = Path.of(args[0]);
        Files.createDirectories(outDir);
        Locale.setDefault(Locale.ROOT);
        String forced = System.getProperty("stage2.forceLoad");
        if (forced != null) {
            // Guard self-test only: load (not initialise) a class the guard must reject.
            Class.forName(forced, false, SquirrelPoseCheck.class.getClassLoader());
            System.out.println("forced load of " + forced + " (guard self-test)");
        }
        HeadlessBoot.boot();

        // Rest pose: a fresh bake, before any setupAnim.
        ModelPart restRoot = bake();
        List<Part> restParts = traverse(restRoot);
        System.out.println("tree parts=" + restParts.size() + " (root included)");
        checkFieldMap(new SquirrelModel(restRoot), restParts);
        writeCsv(outDir.resolve("poses-rest.csv"), restParts, worldTransforms(restParts, false));

        boolean allOk = true;
        for (int a = 1; a < args.length; a++) {
            String[] f = args[a].split(":");
            if (f.length != 7) {
                throw new IllegalArgumentException("case must be name:L:A:T:Y:P:baby, got " + args[a]);
            }
            String name = f[0];
            float limbSwing = Float.parseFloat(f[1]);
            float limbSwingAmount = Float.parseFloat(f[2]);
            float ageInTicks = Float.parseFloat(f[3]);
            float netHeadYaw = Float.parseFloat(f[4]);
            float headPitch = Float.parseFloat(f[5]);
            boolean baby = f[6].equals("1");

            // Fresh bake and model per case, so no state carries over between cases.
            ModelPart root = bake();
            SquirrelModel model = new SquirrelModel(root);
            List<Part> parts = traverse(root);
            SquirrelStub entity = SquirrelStub.allocate(baby);

            model.setupAnim(entity, limbSwing, limbSwingAmount, ageInTicks, netHeadYaw, headPitch);

            double[][] world = worldTransforms(parts, false);
            double maxDiff = 0;
            int orderMismatch = 0;
            StringBuilder perPart = new StringBuilder();
            for (int i = 0; i < parts.size(); i++) {
                Part p = parts.get(i);
                requireUnitScale(p);
                Matrix4f vanilla = vanillaWorld(parts, i);
                float[] ours = new float[16];
                PoseMath.toMatrix(world[i], ours);
                float[] v = new float[16];
                vanilla.get(v);
                double d = 0;
                for (int k = 0; k < 16; k++) {
                    d = Math.max(d, Math.abs(ours[k] - v[k]));
                }
                maxDiff = Math.max(maxDiff, d);
                perPart.append(String.format(Locale.ROOT, "  %-10s t=(%8.4f %8.4f %8.4f) q=(%7.4f %7.4f %7.4f %7.4f) vanillaDiff=%.2e%n",
                        p.name(), world[i][0], world[i][1], world[i][2],
                        world[i][3], world[i][4], world[i][5], world[i][6], d));
            }
            // Negative control: compose Z, Y, X in the wrong order (X, Y, Z). Must disagree with vanilla.
            double[][] wrong = worldTransforms(parts, true);
            for (int i = 0; i < parts.size(); i++) {
                float[] m = new float[16];
                PoseMath.toMatrix(wrong[i], m);
                float[] v = new float[16];
                vanillaWorld(parts, i).get(v);
                double d = 0;
                for (int k = 0; k < 16; k++) {
                    d = Math.max(d, Math.abs(m[k] - v[k]));
                }
                if (d > TOL) {
                    orderMismatch++;
                }
            }

            boolean ok = maxDiff <= TOL;
            allOk &= ok;
            System.out.printf(Locale.ROOT, "case=%s limbSwing=%s limbSwingAmount=%s ageInTicks=%s netHeadYaw=%s headPitch=%s baby=%s%n",
                    name, f[1], f[2], f[3], f[4], f[5], f[6]);
            System.out.printf(Locale.ROOT, "  vanilla matrix check: parts=%d maxAbsDiff=%.3e tol=%.0e -> %s%n",
                    parts.size(), maxDiff, TOL, ok ? "PASS" : "FAIL");
            System.out.printf(Locale.ROOT, "  order negative control (X,Y,Z instead of Z,Y,X): %d/%d parts disagree with vanilla (expected > 0)%n",
                    orderMismatch, parts.size());
            System.out.print(perPart);
            writeCsv(outDir.resolve("poses-" + name + ".csv"), parts, world);
        }
        System.out.println(allOk ? "ALL VANILLA MATRIX CHECKS PASS" : "VANILLA MATRIX CHECK FAILURE");
        if (!allOk) {
            System.exit(1);
        }
    }

    static ModelPart bake() {
        LayerDefinition def = SquirrelModel.createBodyLayer();
        return def.bakeRoot();
    }

    /** Parts in tree order (children sorted by name), via the private children map of ModelPart. */
    static List<Part> traverse(ModelPart root) throws ReflectiveOperationException {
        List<Part> out = new ArrayList<>();
        walk(root, "root", -1, out);
        return out;
    }

    private static void walk(ModelPart p, String name, int parent, List<Part> out) throws ReflectiveOperationException {
        int idx = out.size();
        out.add(new Part(name, parent, p));
        for (Map.Entry<String, ModelPart> e : childrenOf(p).entrySet()) {
            walk(e.getValue(), e.getKey(), idx, out);
        }
    }

    @SuppressWarnings("unchecked")
    static Map<String, ModelPart> childrenOf(ModelPart p) throws ReflectiveOperationException {
        Field f = ModelPart.class.getDeclaredField("children");
        f.setAccessible(true);
        Map<String, ModelPart> raw = (Map<String, ModelPart>) f.get(p);
        return new TreeMap<>(raw);
    }

    /** Every ModelPart field of the model must be a part of the tree, and vice versa. */
    static void checkFieldMap(SquirrelModel model, List<Part> parts) throws IllegalAccessException {
        int named = 0;
        for (Field f : SquirrelModel.class.getDeclaredFields()) {
            if (f.getType() != ModelPart.class || Modifier.isStatic(f.getModifiers())) {
                continue;
            }
            f.setAccessible(true);
            ModelPart mp = (ModelPart) f.get(model);
            boolean found = parts.stream().anyMatch(p -> p.part() == mp);
            if (!found) {
                throw new IllegalStateException("model field " + f.getName() + " is not in the part tree");
            }
            named++;
        }
        System.out.println("field map: " + named + " ModelPart fields of SquirrelModel, all in the tree; tree parts="
                + parts.size());
        if (named != parts.size() - 1) {
            throw new IllegalStateException("expected every non-root part to be a model field");
        }
    }

    static void requireUnitScale(Part p) {
        ModelPart m = p.part();
        if (m.xScale != 1f || m.yScale != 1f || m.zScale != 1f) {
            throw new IllegalStateException("part " + p.name() + " has a non-unit scale; PoseMath does not represent scale");
        }
    }

    /**
     * World (t, q) of every part, composed down the hierarchy. wrongOrder=true builds the local
     * rotation as qx * qy * qz, which is the negative control.
     */
    static double[][] worldTransforms(List<Part> parts, boolean wrongOrder) {
        double[][] world = new double[parts.size()][PoseMath.STRIDE];
        double[] local = new double[PoseMath.STRIDE];
        double[] scratch = PoseMath.newScratch();
        for (int i = 0; i < parts.size(); i++) {
            ModelPart m = parts.get(i).part();
            if (wrongOrder) {
                localWrongOrder(m, local, scratch);
            } else {
                PoseMath.local(m, local, scratch);
            }
            int parent = parts.get(i).parent();
            if (parent < 0) {
                System.arraycopy(local, 0, world[i], 0, PoseMath.STRIDE);
            } else {
                PoseMath.compose(world[parent], local, world[i]);
            }
        }
        return world;
    }

    /** Same as PoseMath.local but with the rotations multiplied as qx * qy * qz. Negative control only. */
    static void localWrongOrder(ModelPart p, double[] out, double[] s) {
        PoseMath.halfAxis(p.xRot, 0, s, 0);
        PoseMath.halfAxis(p.yRot, 1, s, 4);
        PoseMath.halfAxis(p.zRot, 2, s, 8);
        double[] tmp = new double[4];
        PoseMath.mul(s, 0, s, 4, tmp, 0);
        PoseMath.mul(tmp, 0, s, 8, out, 3);
        out[0] = p.x / 16.0;
        out[1] = p.y / 16.0;
        out[2] = p.z / 16.0;
    }

    /** Vanilla world matrix of part i: translateAndRotate for every node from the root down to it. */
    static Matrix4f vanillaWorld(List<Part> parts, int i) {
        List<Integer> chain = new ArrayList<>();
        for (int c = i; c >= 0; c = parts.get(c).parent()) {
            chain.add(0, c);
        }
        PoseStack ps = new PoseStack();
        for (int c : chain) {
            parts.get(c).part().translateAndRotate(ps);
        }
        return new Matrix4f(ps.last().pose());
    }

    static void writeCsv(Path file, List<Part> parts, double[][] world) throws IOException {
        try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(file))) {
            w.println("name,parent,x,y,z,xRot,yRot,zRot,xScale,yScale,zScale,tx,ty,tz,qx,qy,qz,qw");
            for (int i = 0; i < parts.size(); i++) {
                Part p = parts.get(i);
                ModelPart m = p.part();
                StringBuilder sb = new StringBuilder();
                sb.append(p.name()).append(',').append(p.parent()).append(',')
                        .append(m.x).append(',').append(m.y).append(',').append(m.z).append(',')
                        .append(m.xRot).append(',').append(m.yRot).append(',').append(m.zRot).append(',')
                        .append(m.xScale).append(',').append(m.yScale).append(',').append(m.zScale);
                if (world == null) {
                    sb.append(",,,,,,");
                } else {
                    for (int k = 0; k < PoseMath.STRIDE; k++) {
                        sb.append(',').append(world[i][k]);
                    }
                }
                w.println(sb);
            }
        }
    }
}
