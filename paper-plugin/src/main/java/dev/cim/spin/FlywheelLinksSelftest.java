package dev.cim.spin;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/** Self-test for {@link FlywheelLinks}: a synthetic link file, and the real file when CIM_FLYWHEEL_LINKS names it. */
public final class FlywheelLinksSelftest {

    private FlywheelLinksSelftest() {
    }

    public static void main(String[] args) throws Exception {
        int failures = run();
        System.out.println(failures == 0 ? "FlywheelLinksSelftest: all checks pass" : "FlywheelLinksSelftest: " + failures + " failures");
        if (failures != 0) {
            System.exit(1);
        }
    }

    public static int run() throws Exception {
        int fail = 0;
        int checks = 0;
        Path tmp = Files.createTempFile("links", ".json");
        Files.writeString(tmp, "{\"ns:be\": {\"instancers\": [{\"model\": {\"partial_model\": \"ns:block/part\"},"
                + " \"instances\": [{\"rotationAxisX\": \"0\", \"rotationAxisY\": \"127\", \"rotationAxisZ\": \"0\","
                + " \"rotationalSpeed\": \"192.0\", \"rotationOffset\": \"22.5\"},"
                + " {\"rotationAxisX\": \"0\", \"rotationAxisY\": \"0\", \"rotationAxisZ\": \"0\","
                + " \"rotationalSpeed\": \"0.0\", \"rotationOffset\": \"0\"}]}]}}");
        Map<String, List<FlywheelLinks.Rotating>> m = FlywheelLinks.read(tmp);
        checks++;
        List<FlywheelLinks.Rotating> r = m.get("ns:be");
        if (r == null || r.size() != 1 || r.get(0).axis() != 1 || Math.abs(r.get(0).rpm() - 32.0) > 1e-9
                || Math.abs(r.get(0).offsetDeg() - 22.5) > 1e-9 || !r.get(0).partialModel().equals("ns:block/part")) {
            fail++;
            System.out.println("FAIL synthetic link");
        }
        Files.delete(tmp);
        String real = System.getenv("CIM_FLYWHEEL_LINKS");
        if (real != null && Files.isRegularFile(Path.of(real))) {
            Map<String, List<FlywheelLinks.Rotating>> all = FlywheelLinks.read(Path.of(real));
            checks++;
            if (all.isEmpty()) {
                fail++;
                System.out.println("FAIL real link file has no rotating instances");
            }
            System.out.println("real: " + all.size() + " block entities with rotating instances; unnamed instancers skipped: " + FlywheelLinks.unnamed);
        }
        System.out.println("FlywheelLinksSelftest checks: " + checks);
        return fail;
    }
}
