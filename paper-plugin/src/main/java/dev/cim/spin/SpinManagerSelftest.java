package dev.cim.spin;

/** Self-test for the pure parts of {@link SpinManager}: reply lines, part names and item selection. */
public final class SpinManagerSelftest {

    private SpinManagerSelftest() {
    }

    public static void main(String[] args) {
        int failures = run();
        System.out.println(failures == 0 ? "SpinManagerSelftest: all checks pass" : "SpinManagerSelftest: " + failures + " failures");
        if (failures != 0) {
            System.exit(1);
        }
    }

    public static int run() {
        int fail = 0;
        int checks = 0;
        SpinManager.Line l = SpinManager.parse("kinetic\t4\t64\t-2\tcreate:shaft\t-32.0\tx");
        checks++;
        if (l == null || l.gone() || l.x() != 4 || l.y() != 64 || l.z() != -2 || !l.blockId().equals("create:shaft")
                || l.speed() != -32.0 || !l.axis().equals("x")) {
            fail++;
            System.out.println("FAIL parse kinetic");
        }
        SpinManager.Line g = SpinManager.parse("kinetic-gone\t4\t64\t-2");
        checks++;
        if (g == null || !g.gone() || g.y() != 64) {
            fail++;
            System.out.println("FAIL parse gone");
        }
        checks++;
        if (SpinManager.parse("placed\tcreate:shaft\t1\t2\t3\tstate") != null || SpinManager.parse("kinetic\tbad") != null) {
            fail++;
            System.out.println("FAIL non-kinetic or malformed line accepted");
        }
        checks++;
        if (!SpinManager.partOf("create:shaft").equals("create/shaft")) {
            fail++;
            System.out.println("FAIL partOf");
        }
        // Selection: unknown part is null; known part with axis and rounded speed gives the RPM item.
        checks++;
        if (SpinManager.itemIdFor("create:shaft", "y", 32.0) != null) {
            fail++;
            System.out.println("FAIL selected a part that is not registered");
        }
        SpinManager.registerPart("create/shaft");
        checks++;
        if (!"c-imagine:_spin/create/shaft/y/32".equals(SpinManager.itemIdFor("create:shaft", "y", 32.0))) {
            fail++;
            System.out.println("FAIL item id for y 32");
        }
        checks++;
        if (!"c-imagine:_spin/create/shaft/z/-256".equals(SpinManager.itemIdFor("create:shaft", "z", -256.0))) {
            fail++;
            System.out.println("FAIL item id for z -256");
        }
        checks++;
        if (!"c-imagine:_spin/create/shaft/x/33".equals(SpinManager.itemIdFor("create:shaft", "x", 32.6))) {
            fail++;
            System.out.println("FAIL fractional speed not rounded to 33");
        }
        checks++;
        if (SpinManager.itemIdFor("create:shaft", "w", 32.0) != null) {
            fail++;
            System.out.println("FAIL unknown axis accepted");
        }
        System.out.println("SpinManagerSelftest checks: " + checks);
        return fail;
    }
}
