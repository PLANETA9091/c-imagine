package dev.cim.spin;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/** Self-test for {@link HandoffTable}: a synthetic table, and the real table when CIM_HANDOFF names it. */
public final class HandoffTableSelftest {

    private HandoffTableSelftest() {
    }

    public static void main(String[] args) throws Exception {
        int failures = run();
        System.out.println(failures == 0 ? "HandoffTableSelftest: all checks pass" : "HandoffTableSelftest: " + failures + " failures");
        if (failures != 0) {
            System.exit(1);
        }
    }

    public static int run() throws Exception {
        int fail = 0;
        int checks = 0;
        Path tmp = Files.createTempFile("handoff", ".json");
        Files.writeString(tmp, "{\"ns:be\": {\"visual_class\": \"x\", \"instancers\": ["
                + "{\"status\": \"model\", \"model\": \"ns:block/part\", \"instances\": ["
                + "{\"pivot\": [0.5, 0.5, 0.5], \"axis\": [0, 2, 0], \"speed_driven\": true, \"speed_at_capture\": 0.0, \"offset\": 22.5},"
                + "{\"pivot\": [0.5, 0.5, 0.5], \"axis\": [1, 0, 0], \"speed_driven\": false}]},"
                + "{\"status\": \"unnamed\", \"model_class\": \"m\", \"mesh_count\": 1, \"instances\": 1},"
                + "{\"status\": \"model_missing\", \"model\": \"ns:block/gone\", \"instances\": []}]}}");
        HandoffTable.Counts counts = new HandoffTable.Counts();
        Map<String, List<HandoffTable.Instance>> m = HandoffTable.read(tmp, counts);
        Files.delete(tmp);
        checks++;
        List<HandoffTable.Instance> r = m.get("ns:be");
        if (r == null || r.size() != 2 || !r.get(0).speedDriven() || Math.abs(r.get(0).axis()[1] - 1.0) > 1e-12
                || Math.abs(r.get(0).offsetDeg() - 22.5) > 1e-12 || r.get(1).speedDriven()) {
            fail++;
            System.out.println("FAIL synthetic table");
        }
        checks++;
        if (counts.named != 1 || counts.unnamed != 1 || counts.missing != 1) {
            fail++;
            System.out.println("FAIL counts " + counts.named + "/" + counts.missing + "/" + counts.unnamed);
        }
        String real = System.getenv("CIM_HANDOFF");
        if (real != null && Files.isRegularFile(Path.of(real))) {
            HandoffTable.Counts c = new HandoffTable.Counts();
            Map<String, List<HandoffTable.Instance>> all = HandoffTable.read(Path.of(real), c);
            checks++;
            if (all.get("create:simple_kinetic") == null) {
                fail++;
                System.out.println("FAIL real table lacks create:simple_kinetic");
            }
            System.out.println("real: " + all.size() + " block entities; named " + c.named + ", missing " + c.missing + ", unnamed " + c.unnamed);
        }
        System.out.println("HandoffTableSelftest checks: " + checks);
        return fail;
    }
}
