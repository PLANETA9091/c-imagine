package dev.cim.f2v;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/**
 * Selftest for the companion plan ({@link BerPackBuild#plan}), the host parse, and the pack hooks ({@link BerPack}):
 * static Flywheel instances become companions after the draw groups, speed-driven ones go to the spin table, unnamed and
 * missing-model instancers are not planned, and the slice's files reach the pack entries and the table file.
 */
public final class BerPackSelftest {

    private BerPackSelftest() {
    }

    private static int bad;
    private static int checks;

    private static void check(boolean ok, String what) {
        checks++;
        if (!ok) {
            bad++;
            System.out.println("FAIL: " + what);
        }
    }

    static final String HANDOFF = "{\"create:x\":{\"block_state\":\"Block{create:x}[facing=north]\",\"visual_class\":\"V\","
            + "\"instancers\":["
            + "{\"status\":\"model\",\"model\":\"create:block/shaft\",\"instances\":["
            + " {\"translation\":[1,2,3],\"left_rotation\":[0,0,0,1],\"scale\":[1,1,1],\"right_rotation\":[0,0,0,1],"
            + "  \"mirrored\":false,\"pivot\":[1,1,1],\"axis\":[0,0,1],\"speed_driven\":false},"
            + " {\"translation\":[0,0,0],\"left_rotation\":[0,0,0,1],\"scale\":[1,1,1],\"right_rotation\":[0,0,0,1],"
            + "  \"mirrored\":false,\"pivot\":[0.5,0.5,0.5],\"axis\":[0,1,0],\"speed_driven\":true,\"speed_at_capture\":0.0,"
            + "  \"offset\":0.0}]},"
            + "{\"status\":\"unnamed\",\"model_class\":\"S\",\"mesh_count\":1,\"instances\":1},"
            + "{\"status\":\"model_missing\",\"model\":\"create:block/gone\",\"instances\":[{\"translation\":[0,0,0],"
            + " \"left_rotation\":[0,0,0,1],\"scale\":[1,1,1],\"right_rotation\":[0,0,0,1],\"mirrored\":false,"
            + " \"pivot\":[0.5,0.5,0.5],\"axis\":[0,0,0],\"speed_driven\":false}]}"
            + "]}}";

    public static void main(String[] args) throws Exception {
        plan();
        hostParse();
        packHooks();
        System.out.println(bad == 0 ? "BerPackSelftest: ALL PASS (" + checks + " checks)"
                : "BerPackSelftest: " + bad + " of " + checks + " FAILED");
        System.exit(bad == 0 ? 0 : 1);
    }

    static void plan() {
        JsonObject handoff = JsonParser.parseString(HANDOFF).getAsJsonObject();
        // the table already holds one exact draw group for the host
        JsonObject table = JsonParser.parseString("{\"create:x\":{\"block_entity\":\"create:x\",\"groups\":[{\"model\":"
                + "\"c-imagine:_ber/create/x/0\",\"translation\":[0,0,0],\"left_rotation\":[0,0,0,1],\"scale\":[1,1,1],"
                + "\"right_rotation\":[0,0,0,1],\"mirrored\":false}]}}").getAsJsonObject();
        Map<String, Integer> counts = new HashMap<>();
        BerPackBuild.Plan p = BerPackBuild.plan(handoff, table, counts);
        check(p.companions().size() == 1, "one static instance becomes a companion");
        check(counts.getOrDefault("spin_instances", 0) == 1, "one speed-driven instance goes to the spin table");
        BerPackBuild.Companion c = p.companions().get(0);
        check("create:x".equals(c.host()), "companion host is the block id from block_state");
        check("c-imagine:_ber/flw/create/block/shaft/1".equals(c.itemId()), "companion comes after the draw group (index 1)");
        check("create:block/shaft".equals(c.partialModel()), "companion shows the mod's partial model id");
        check(p.table().getAsJsonObject("create:x").getAsJsonArray("groups").size() == 2,
                "the host has the draw group and the companion");
        check(p.spin().getAsJsonObject("create:x").getAsJsonArray("entries").size() == 1,
                "spin table has the speed-driven entry under its block entity");
        // parsed by the runtime loader: two companions for the host, in order
        java.util.List<BerTable.Companion> parsed = BerTable.parse(p.table().toString()).get("create:x");
        check(parsed.size() == 2 && parsed.get(1).model().equals("c-imagine:_ber/flw/create/block/shaft/1"),
                "BerTable parses the merged table");
    }

    static void hostParse() {
        check("create:x".equals(BerPackBuild.hostOf("Block{create:x}[facing=north]")), "host from a state with properties");
        check("".equals(BerPackBuild.hostOf("nothing")), "a state without braces has no host");
    }

    static void packHooks() {
        try {
            Path slice = Files.createTempDirectory("slice");
            Path item = slice.resolve("assets/c-imagine/items/_ber/flw/create/block/shaft/1.json");
            Files.createDirectories(item.getParent());
            Files.writeString(item, "{}");
            Files.writeString(slice.resolve(BerTable.FILE), "{\"create:x\":{\"groups\":[]}}");
            System.setProperty(BerPack.SLICE_PROPERTY, slice.toString());
            Map<String, byte[]> entries = new java.util.TreeMap<>();
            BerPack.contribute(entries);
            check(entries.containsKey("assets/c-imagine/items/_ber/flw/create/block/shaft/1.json"),
                    "slice assets reach the pack entries");
            check(!entries.containsKey(BerTable.FILE), "the table file is not a zip entry (it is read from the f2v dir)");
            Path pack = Files.createTempDirectory("pack");
            BerPack.writeTable(pack);
            check(BerTable.loadOrEmpty(pack).containsKey("create:x"), "the pack directory gets the table");
            System.clearProperty(BerPack.SLICE_PROPERTY);
            Map<String, byte[]> none = new java.util.TreeMap<>();
            BerPack.contribute(none);
            check(none.isEmpty(), "unset property: nothing contributed");
        } catch (java.io.IOException io) {
            check(false, "pack hooks io: " + io);
        }
    }
}
