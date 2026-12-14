package dev.cim.scenemod;

import java.util.List;

/**
 * Agent-85 S2 Step 0 probe contract, no game/GL/FML init (EntityProbe is
 * pure Java): the gate is presence-only and OFF by default, the subject
 * set is exactly the two S2 pilots, and the .entbt row grammar is pinned
 * (12 tab-separated fields; a field carrying a tab would shift every
 * downstream column, so the row shape is asserted here).
 */
public final class EntityProbeTest {
    public static void main(String[] args) {
        String prop = EntityProbe.PROP;
        String saved = System.getProperty(prop);
        try {
            System.clearProperty(prop);
            if (EntityProbe.enabled()) throw new AssertionError("probe on with no property set");
            System.setProperty(prop, "1");
            if (!EntityProbe.enabled()) throw new AssertionError("probe off with property=1");
            System.setProperty(prop, "");
            if (!EntityProbe.enabled()) throw new AssertionError("probe off with empty property (presence law)");
            System.clearProperty(prop);
            if (EntityProbe.enabled()) throw new AssertionError("probe stuck on after clear");
        } finally {
            if (saved == null) {
                System.clearProperty(prop);
            } else {
                System.setProperty(prop, saved);
            }
        }

        if (!EntityProbe.isSubject("mekanism:robit")) throw new AssertionError("robit not a subject");
        if (!EntityProbe.isSubject("supplementaries:plunderer")) throw new AssertionError("plunderer not a subject");
        for (String other : List.of("minecraft:pig", "create:contraption", "mekanism:robit2",
                "mekanism:robit ", " mekanism:robit", "MEKANISM:ROBIT")) {
            if (EntityProbe.isSubject(other)) throw new AssertionError("non-subject accepted: '" + other + "'");
        }

        String header = "cell\tx\ty\tz\tentity\tnbt\tyaw\tpitch\theadYaw\ttickCount\tpassengerChain\tsupport";
        if (!header.equals(EntityProbe.HEADER)) throw new AssertionError("entbt header drifted: " + EntityProbe.HEADER);
        if (EntityProbe.HEADER.split("\t").length != 12) throw new AssertionError("entbt header width");

        String row = EntityProbe.row(2, -60, 0, "mekanism:robit", "QUJD", 180.0f, -0.5f, 180.0f, 42, "-", "-");
        String expect = "cell\t2\t-60\t0\tmekanism:robit\tQUJD\t180.0\t-0.5\t180.0\t42\t-\t-";
        if (!expect.equals(row)) throw new AssertionError("entbt row drifted:\n got: " + row + "\nwant: " + expect);
        if (row.split("\t").length != 12) throw new AssertionError("entbt row width: " + row);

        if (!"-".equals(EntityProbe.chainJoin(List.of()))) throw new AssertionError("empty chain");
        if (!"a;b".equals(EntityProbe.chainJoin(List.of("a", "b")))) throw new AssertionError("chain join");
        if (!"-".equals(EntityProbe.supportJoin(List.of()))) throw new AssertionError("empty support");
        String entry = EntityProbe.supportEntry("mekanism:chargepad", 0, -1, 0);
        if (!"mekanism:chargepad@0,-1,0".equals(entry)) throw new AssertionError("support entry: " + entry);
        String sup = EntityProbe.supportJoin(List.of(entry,
                EntityProbe.supportEntry("minecraft:stone", 0, -2, 0)));
        if (!"mekanism:chargepad@0,-1,0;minecraft:stone@0,-2,0".equals(sup)) {
            throw new AssertionError("support join: " + sup);
        }

        System.out.println("entity probe gate/subjects/entbt grammar: ALL OK");
    }
}
