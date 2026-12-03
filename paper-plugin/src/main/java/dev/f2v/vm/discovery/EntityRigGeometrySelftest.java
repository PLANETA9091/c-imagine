package dev.f2v.vm.discovery;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * Selftest for {@link EntityRigGeometry}.
 *
 * <p>Pure checks (always run): rest-pose composition (vanilla Z, Y, X order) and the block-model
 * element range. Jar check (needs a NeoForge 1.21.1 mod jar as argument 1 or in CIM_ENTITY_JAR,
 * otherwise SKIP): the Ecologics PenguinModel, a real entity model, with oracle values read from
 * {@code javap -c -p} of its {@code createBodyLayer}; then a whole-jar scan that prints the
 * feasibility numbers (candidate factories, recovered rigs, failures).
 */
public final class EntityRigGeometrySelftest {

    private static final float EPS = 1e-4f;
    private static final String PENGUIN = "samebutdifferent/ecologics/client/model/PenguinModel";

    private EntityRigGeometrySelftest() {
    }

    public static void main(String[] args) throws Exception {
        int bad = 0;
        bad += pureChecks();
        String jar = args.length > 0 ? args[0] : System.getenv("CIM_ENTITY_JAR");
        if (jar == null || !Files.isRegularFile(Path.of(jar))) {
            System.out.println("EntityRigGeometrySelftest: jar checks SKIP (no entity jar given)");
        } else {
            bad += jarChecks(Path.of(jar));
        }
        System.out.println(bad == 0 ? "EntityRigGeometrySelftest: ALL PASS" : "EntityRigGeometrySelftest: " + bad + " FAILED");
        System.exit(bad == 0 ? 0 : 1);
    }

    private static int pureChecks() {
        int bad = 0;
        // Z then Y then X, as vanilla ModelPart.translateAndRotate: child of a part rotated 90 deg about Z.
        var parentZ = new EntityRigGeometry.Rig("T", false, 16, 16, List.of(
                new EntityRigGeometry.Part("p", "", 0, 0, 0, 0, 0, (float) (Math.PI / 2)),
                new EntityRigGeometry.Part("c", "p", 10, 0, 0, 0, 0, 0)), List.of(), null);
        float[] c = parentZ.restTransform("c");
        bad += check(c != null && near(c[12], 0) && near(c[13], 10) && near(c[14], 0),
                "child of a Z-90 parent sits at (0,10,0): " + (c == null ? "null" : c[12] + "," + c[13] + "," + c[14]));

        // Rx(90) then Ry(90) applied to a point: (1,0,0) -> (0,0,-1). The opposite order gives (0,1,0).
        var rotated = new EntityRigGeometry.Rig("T", false, 16, 16, List.of(
                new EntityRigGeometry.Part("q", "", 0, 0, 0, (float) (Math.PI / 2), (float) (Math.PI / 2), 0)),
                List.of(), null);
        float[] q = rotated.restTransform("q");
        bad += check(q != null && near(q[0], 0) && near(q[1], 0) && near(q[2], -1),
                "rotX90 then rotY90 maps +X to -Z (rotationZYX order)");

        bad += check(rotated.restTransform("missing") == null, "unknown part has no rest transform");

        // Centred item display: part-local c sits at element c + 8, so local [-24, 24] is the element window.
        var inside = new EntityRigGeometry.Box("p", -24, 0, 0, 48, 16, 16, 0, 0, 0, false);
        var outside = new EntityRigGeometry.Box("p", -24, 0, 0, 49, 16, 16, 0, 0, 0, false);
        var inflated = new EntityRigGeometry.Box("p", -24, 0, 0, 16, 16, 16, 1, 0, 0, false);
        bad += check(inside.inElementRange(), "box at local [-24, 24] fits the centred element window [-16, 32]");
        bad += check(!outside.inElementRange(), "box reaching element 33 is out of element range");
        bad += check(!inflated.inElementRange(), "inflate pushes a box at element -17 past the minimum");
        var corner = new EntityRigGeometry.Box("p", -16, 0, 0, 48, 16, 16, 0, 0, 0, false);
        bad += check(corner.inElementRange(0) && !corner.inElementRange(),
                "pivot offset matters: [-16, 32] fits a corner origin only");
        bad += check(new EntityRigGeometry.Rig("T", false, 16, 16, List.of(), List.of(outside, inside), null)
                .boxesOutsideElementRange() == 1, "rig counts one out-of-range box");

        bad += check(EntityRigGeometry.scan(Map.of()).candidates() == 0, "empty class map has no candidates");
        System.out.println("pure checks: " + (bad == 0 ? "ok" : bad + " failed"));
        return bad;
    }

    private static int jarChecks(Path jar) throws Exception {
        int bad = 0;
        Map<String, org.objectweb.asm.tree.ClassNode> classes = EntityRigGeometry.readClasses(jar);
        var penguinNode = classes.get(PENGUIN);
        bad += check(penguinNode != null, "jar contains " + PENGUIN.replace('/', '.'));
        if (penguinNode == null) return bad;

        EntityRigGeometry.Rig penguin = EntityRigGeometry.rig(penguinNode, classes);
        bad += check(penguin != null, "PenguinModel yields a rig");
        if (penguin == null) return bad;

        // Oracle: javap -c -p of createBodyLayer (ldc/fconst/bipush operands, PartPose.offset, texOffs, mirror).
        bad += check(penguin.textureWidth() == 64 && penguin.textureHeight() == 64, "texture 64x64");
        bad += check(penguin.parts().size() == 7 && penguin.boxes().size() == 8,
                "7 parts and 8 cubes (got " + penguin.parts().size() + "/" + penguin.boxes().size() + ")");
        bad += checkPart(penguin, "head", "", 0, 15, 0);
        bad += checkPart(penguin, "body", "", 0, 17, 0);
        bad += checkPart(penguin, "leftFlipper", "body", 4, -1, 0);
        bad += checkPart(penguin, "rightFlipper", "body", -4, -1, 0);
        bad += checkPart(penguin, "egg", "body", 0, 7, 0);
        bad += checkPart(penguin, "leftFoot", "body", 2, 7, -3);
        bad += checkPart(penguin, "rightFoot", "body", -2, 7, -3);
        bad += checkBox(penguin, 0, "head", -3, -5, -3, 6, 5, 6, 0, 16, false);
        bad += checkBox(penguin, 1, "head", -1, -2, -5, 2, 2, 2, 23, 0, false);
        bad += checkBox(penguin, 2, "body", -4, -2, -3, 8, 9, 7, 0, 0, false);
        bad += checkBox(penguin, 3, "leftFlipper", 0, -1, -3, 1, 8, 6, 18, 21, false);
        bad += checkBox(penguin, 4, "rightFlipper", -1, -1, -3, 1, 8, 6, 18, 21, true);
        bad += checkBox(penguin, 5, "egg", -1.5f, -4, -6, 3, 4, 3, 31, 0, false);
        bad += checkBox(penguin, 6, "leftFoot", -1, 0, -2, 3, 0, 2, 16, 16, false);
        bad += checkBox(penguin, 7, "rightFoot", -2, 0, -2, 3, 0, 2, 16, 16, true);

        // Chained pose: leftFoot = body(0,17,0) then foot pivot (2,7,-3) -> root-relative (2,24,-3).
        float[] foot = penguin.restTransform("leftFoot");
        bad += check(foot != null && near(foot[12], 2) && near(foot[13], 24) && near(foot[14], -3),
                "leftFoot rest origin is (2,24,-3) through body");
        bad += check(penguin.animation() != null, "setupAnim interpreted (animation program present)");
        bad += check(penguin.boxesOutsideElementRange() == 0, "all Penguin cubes fit one block-model element");

        // Whole-jar feasibility (not an oracle): what the scanner recovers from this mod.
        EntityRigGeometry.Scan scan = EntityRigGeometry.scan(classes);
        System.out.println("jar scan: candidates=" + scan.candidates() + " rigs=" + scan.rigs().size()
                + " failed=" + scan.failed().size());
        for (EntityRigGeometry.Rig rig : scan.rigs()) {
            System.out.println("  rig " + rig.modelClass() + " entity=" + rig.entityModel() + " parts="
                    + rig.parts().size() + " boxes=" + rig.boxes().size() + " outOfRange="
                    + rig.boxesOutsideElementRange() + " anim=" + (rig.animation() != null));
        }
        for (String f : scan.failed()) System.out.println("  unrecovered " + f);
        return bad;
    }

    private static int checkPart(EntityRigGeometry.Rig rig, String name, String parent, float x, float y, float z) {
        EntityRigGeometry.Part p = rig.parts().stream().filter(q -> q.name().equals(name)).findFirst().orElse(null);
        boolean ok = p != null && p.parent().equals(parent) && p.pivotX() == x && p.pivotY() == y
                && p.pivotZ() == z && p.rotX() == 0 && p.rotY() == 0 && p.rotZ() == 0;
        return check(ok, "part " + name + " parent='" + parent + "' pivot (" + x + "," + y + "," + z + ")");
    }

    private static int checkBox(EntityRigGeometry.Rig rig, int index, String part, float x, float y, float z,
                                float dx, float dy, float dz, int u, int v, boolean mirror) {
        EntityRigGeometry.Box b = rig.boxes().get(index);
        boolean ok = b.part().equals(part) && b.x() == x && b.y() == y && b.z() == z && b.dx() == dx
                && b.dy() == dy && b.dz() == dz && b.inflate() == 0 && b.texU() == u && b.texV() == v
                && b.mirror() == mirror;
        return check(ok, "cube " + index + " " + part + " origin (" + x + "," + y + "," + z + ") size (" + dx + ","
                + dy + "," + dz + ") uv (" + u + "," + v + ") mirror=" + mirror);
    }

    private static boolean near(float a, float b) {
        return Math.abs(a - b) < EPS;
    }

    private static int check(boolean ok, String what) {
        System.out.println((ok ? "  PASS " : "  FAIL ") + what);
        return ok ? 0 : 1;
    }
}
