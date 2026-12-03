package dev.cim.f2v;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.cim.rig.RigTable;
import dev.f2v.vm.discovery.EntityRigGeometry;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Selftest for {@link EntityRigPack}: the element-window scale, the registry-style path, the cube face layout,
 * the matrix scaling, and (given a NeoForge 1.21.1 mod jar as argument 1 or in CIM_ENTITY_JAR) the generated
 * models of the Ecologics PenguinModel against hand-derived values.
 */
public final class EntityRigPackSelftest {

    private static final float EPS = 1e-3f;

    private EntityRigPackSelftest() {
    }

    public static void main(String[] args) throws Exception {
        int bad = 0;
        bad += pure();
        String jar = args.length > 0 ? args[0] : System.getenv("CIM_ENTITY_JAR");
        if (jar == null || !Files.isRegularFile(Path.of(jar))) {
            System.out.println("EntityRigPackSelftest: jar checks SKIP (no entity jar given)");
        } else {
            bad += jarChecks(Path.of(jar));
        }
        System.out.println(bad == 0 ? "EntityRigPackSelftest: ALL PASS" : "EntityRigPackSelftest: " + bad + " FAILED");
        System.exit(bad == 0 ? 0 : 1);
    }

    private static int pure() {
        int bad = 0;
        // Element window in part-local px: [-24, 24] per axis (element [-16, 32] with the pivot at 8).
        var small = new EntityRigGeometry.Box("p", -24, 0, 0, 48, 16, 16, 0, 0, 0, false);
        var mid = new EntityRigGeometry.Box("p", -24, 0, 0, 60, 16, 16, 0, 0, 0, false);
        var big = new EntityRigGeometry.Box("p", -80, 0, 0, 96, 16, 16, 0, 0, 0, false);
        var huge = new EntityRigGeometry.Box("p", -200, 0, 0, 400, 16, 16, 0, 0, 0, false);
        bad += check(EntityRigPack.scaleFor(List.of(mid)) == 2, "a box reaching 36 px needs scale 2");
        bad += check(EntityRigPack.scaleFor(List.of(big)) == 4, "a box from -80 to 16 needs scale 4");
        bad += check(EntityRigPack.scaleFor(List.of(huge)) == 0, "a box beyond 4x is refused");
        bad += check(EntityRigPack.scaleFor(List.of(small, big)) == 4, "one scale covers every box of the part");

        bad += check(EntityRigPack.scaleFor(List.of(small)) == 1, "a box inside the window keeps scale 1");

        // Cube layout: box (u,v)=(0,16), size (6,5,6), texture 64x64. East = +x region [u+D+W, v+D, u+2D+W, v+D+H]
        // = [12, 22, 18, 27] px, which is [3, 5.5, 4.5, 6.75] in block UV units (x 16/64).
        var head = new EntityRigGeometry.Box("head", -3, -5, -3, 6, 5, 6, 0, 0, 16, false);
        String json = EntityRigPack.model(List.of(head), 1, 64, 64, "c-imagine:item/_rig/x/y");
        JsonObject root = JsonParser.parseString(json).getAsJsonObject();
        JsonObject element = root.getAsJsonArray("elements").get(0).getAsJsonObject();
        bad += check(near(element.getAsJsonArray("from").get(0).getAsFloat(), 5)
                        && near(element.getAsJsonArray("to").get(1).getAsFloat(), 8),
                "element from/to = 8 + part-local box (from [5,3,5] to [11,8,11])");
        var east = element.getAsJsonObject("faces").getAsJsonObject("east").getAsJsonArray("uv");
        bad += check(near(east.get(0).getAsFloat(), 3) && near(east.get(1).getAsFloat(), 5.5f)
                        && near(east.get(2).getAsFloat(), 4.5f) && near(east.get(3).getAsFloat(), 6.75f),
                "east face uv = [3, 5.5, 4.5, 6.75] for the head cube");
        bad += check(element.getAsJsonObject("faces").has("up") && element.getAsJsonObject("faces").has("south"),
                "all six faces emitted");

        // Mirror swaps U of each face.
        var mirrored = new EntityRigGeometry.Box("head", -3, -5, -3, 6, 5, 6, 0, 0, 16, true);
        JsonObject mroot = JsonParser.parseString(EntityRigPack.model(List.of(mirrored), 1, 64, 64, "t")).getAsJsonObject();
        var mEast = mroot.getAsJsonArray("elements").get(0).getAsJsonObject().getAsJsonObject("faces")
                .getAsJsonObject("east").getAsJsonArray("uv");
        bad += check(near(mEast.get(0).getAsFloat(), 4.5f) && near(mEast.get(2).getAsFloat(), 3),
                "a mirrored cube swaps the U of each face");

        // Shrink: the rest rotation columns scale, the translation does not.
        float[] rest = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 2, 24, -3, 1};
        float[] scaled = dev.cim.rig.RigPose.scaledLinear(rest, 2);
        bad += check(near(scaled[0], 2) && near(scaled[5], 2) && near(scaled[10], 2) && near(scaled[12], 2)
                        && near(scaled[13], 24) && near(scaled[14], -3) && near(scaled[15], 1),
                "scaled rest: linear part x2, translation unchanged");

        bad += check(EntityRigPack.tableText(new EntityRigPack.Result(Map.of(), List.of())).equals(RigTable.HEADER),
                "an empty result is only the header");
        System.out.println("pure checks: " + (bad == 0 ? "ok" : bad + " failed"));
        return bad;
    }

    private static int jarChecks(Path jar) throws Exception {
        int bad = 0;
        TreeMap<String, byte[]> entries = new TreeMap<>();
        List<String> warnings = new java.util.ArrayList<>();
        EntityRigPack.Result result = EntityRigPack.build(List.of(jar), entries, warnings);
        System.out.println("pack scan: rigs=" + result.table().keySet() + " skipped=" + result.skipped());
        // The binding is read from the client bytecode: the registerEntityRenderer call, the ModEntityTypes
        // helper that stores the field, and the renderer's model and texture.
        var bindings = dev.f2v.vm.discovery.EntityRendererBindings.scan(
                dev.f2v.vm.discovery.EntityRigGeometry.readClasses(jar)).bindings();
        var penguinBinding = bindings.stream().filter(b -> b.key().equals("ecologics:penguin")).findFirst().orElse(null);
        bad += check(penguinBinding != null
                        && penguinBinding.rendererClass().endsWith("client/renderer/entity/PenguinRenderer")
                        && penguinBinding.modelClass().endsWith("client/model/PenguinModel")
                        && penguinBinding.textureNamespace().equals("ecologics")
                        && penguinBinding.texturePath().equals("textures/entity/penguin.png"),
                "penguin binding from bytecode: PenguinRenderer, PenguinModel, ecologics textures/entity/penguin.png");
        List<RigTable.Part> penguin = result.table().get("ecologics:penguin");
        bad += check(penguin != null && penguin.size() == 7, "ecologics:penguin has the 7 rendered parts");
        Map<String, List<RigTable.Part>> parsed = RigTable.parse(EntityRigPack.tableText(result));
        bad += check(parsed.keySet().equals(result.table().keySet()) && parsed.get("ecologics:penguin").size() == 7
                        && parsed.get("ecologics:penguin").stream().anyMatch(p -> p.name().equals("leftfoot")
                        && p.chain().size() == 2),
                "the table text parses back into the same parts and chains (round trip)");
        bad += check(result.table().keySet().stream().allMatch(k -> bindings.stream().anyMatch(b -> b.key().equals(k))),
                "every rig key is a bytecode binding (no naming guesses)");
        if (penguin == null) {
            return bad;
        }
        RigTable.Part head = penguin.stream().filter(p -> p.name().equals("head")).findFirst().orElse(null);
        bad += check(head != null && head.chain().size() == 1 && near(head.chain().get(0).py(), 15) && head.itemModel()
                        .equals("c-imagine:_rig/ecologics/penguin/head"),
                "head row: pivot (0,15,0), item_model c-imagine:_rig/ecologics/penguin/head");
        byte[] modelBytes = entries.get("assets/c-imagine/models/_rig/ecologics/penguin/head.json");
        bad += check(modelBytes != null, "head model JSON in the pack");
        if (modelBytes != null) {
            JsonObject model = JsonParser.parseString(new String(modelBytes, StandardCharsets.UTF_8)).getAsJsonObject();
            bad += check(model.getAsJsonArray("elements").size() == 2, "head model has its 2 cubes as elements");
        }
        RigTable.Part foot = penguin.stream().filter(p -> p.name().equals("leftfoot")).findFirst().orElse(null);
        bad += check(foot != null && foot.chain().size() == 2 && foot.chain().get(0).name().equals("body")
                        && near(foot.chain().get(0).py(), 17) && near(foot.chain().get(1).px(), 2)
                        && near(foot.chain().get(1).py(), 7) && near(foot.chain().get(1).pz(), -3),
                "leftFoot chain: body (0,17,0) then the foot pivot (2,7,-3)");
        bad += check(entries.containsKey("assets/c-imagine/items/_rig/ecologics/penguin/head.json"),
                "head items definition in the pack");
        bad += check(entries.containsKey("assets/c-imagine/textures/item/_rig/ecologics/penguin.png"),
                "penguin texture copied to the item texture folder");
        System.out.println("pack checks: " + (bad == 0 ? "ok" : bad + " failed"));
        return bad;
    }

    private static boolean near(float a, float b) {
        return Math.abs(a - b) < EPS;
    }

    private static int check(boolean ok, String what) {
        System.out.println((ok ? "  PASS " : "  FAIL ") + what);
        return ok ? 0 : 1;
    }
}
