package dev.cim.f2v;

import com.google.gson.JsonObject;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * The 14-e320 offline probe: GalleryPack.itemGuiDisplay against the REAL
 * ladder jars (Mekanism 10.7.19.85, sophisticatedbackpacks 3.26.20.2244,
 * supplementaries 4.0.2, ae2 19.2.18, create 6.0.10) — the measured
 * #674 inv-census classes and the poses the chain walk must now return.
 */
public final class BewlrProbe {
    public static void main(String[] args) throws Exception {
        List<Path> jars = new ArrayList<>();
        for (String a : args) {
            jars.add(Path.of(a));
        }
        int bad = 0;
        // [item, expectRot0, expectRot1, expectScale, expectNull]
        String[][] cases = {
                // the BEWLR class: display present, elements absent
                {"mekanism:basic_mechanical_pipe", "30", "225", "1.0", "no"},
                {"mekanism:advanced_logistical_transporter", "30", "225", "1.0", "no"},
                {"mekanism:basic_energy_cube", "30", "315", "0.625", "no"},
                {"mekanism:ultimate_fluid_tank", "30", "225", "0.625", "no"},
                {"mekanism:jetpack", "30", "45", "0.625", "no"},
                {"mekanism:free_runners", "30", "45", "1.25", "no"},
                {"mekanism:flamethrower", "90", "135", "0.625", "no"},
                {"mekanism:atomic_disassembler", "90", "45", "0.525", "no"},
                {"sophisticatedbackpacks:backpack", "30", "225", "0.9", "no"},
                {"supplementaries:flag_red", "30", "30", "0.625", "no"},
                {"supplementaries:blackboard", "30", "225", "0.625", "no"},
                {"supplementaries:cage", "30", "225", "0.625", "no"},
                // the display-bearing chains that ALREADY resolved (elements
                // present) — must resolve EXACTLY what they did before
                {"create:packager", "30", "45", "0.625", "no"},
                {"create:mechanical_plough", "30", "45", "0.625", "no"},
                {"mekanism:cardboard_box", "30", "225", "0.625", "no"},
                // the identity contract: no display anywhere in the chain
                {"ae2:portable_item_cell_4k", "", "", "", "yes"},
                {"ae2:facade", "", "", "", "yes"},
                {"mekanism:canteen", "", "", "", "yes"},
                {"mekanism:electric_bow", "", "", "", "yes"},
                {"supplementaries:bomb", "", "", "", "yes"},
        };
        for (String[] c : cases) {
            List<String> warnings = new ArrayList<>();
            JsonObject d = GalleryPack.itemGuiDisplay(jars, c[0], warnings);
            String rot = "", scale = "";
            if (d != null && d.has("rotation")) {
                rot = d.getAsJsonArray("rotation").get(0).getAsInt() + ","
                        + d.getAsJsonArray("rotation").get(1).getAsInt();
                scale = String.valueOf(d.getAsJsonArray("scale").get(0).getAsDouble());
            }
            boolean ok;
            if (c[4].equals("yes")) {
                ok = d == null;
            } else {
                String expect = c[1] + "," + c[2];
                ok = d != null && rot.equals(expect)
                        && Math.abs(Double.parseDouble(scale)
                                - Double.parseDouble(c[3])) < 1e-9;
            }
            System.out.println((ok ? "OK   " : "FAIL ") + c[0]
                    + " -> " + (d == null ? "null" : "rot=[" + rot + "] scale=" + scale)
                    + (ok ? "" : "  EXPECT " + (c[4].equals("yes") ? "null"
                            : "rot=[" + c[1] + "," + c[2] + "] scale=" + c[3])));
            if (!ok) {
                bad++;
            }
        }
        System.out.println(bad == 0 ? "BEWLR PROBE: ALL OK (" + cases.length + " cases)"
                : "BEWLR PROBE: " + bad + " FAILURES");
        System.exit(bad == 0 ? 0 : 1);
    }
}
