package dev.cim.hud;

import dev.cim.f2v.F2vPack;
import org.bukkit.block.Block;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * docs/bugs.md #13 THE LIVE BIOME TINT (the plugin half): the display defs' tint sources
 * read the display stack's custom_model_data COLORS (the 26.3 custom_model_data tint
 * source, client-jar-verified: CustomModelDataSource reads CustomModelData.getColor(index))
 * — and the stack is the plugin's. The tint this class computes rides the biome at the
 * display's position: the vanilla grass law is {@code Biome.getGrassColor(x, z)} (the
 * climate-indexed colormap plus the biome's own modifiers) and the foliage law is
 * {@code Biome.getFoliageColor()} (the biome's own override) — both are COMMON server
 * classes, reachable reflectively exactly like the LightPoke chain, degrading to a message
 * (the def's vanilla-grass default stands) when the runtime does not answer.
 *
 * <p>THE COLORMAP: the server's {@code GrassColor.pixels} never initializes (the client
 * asset is not on the server), so {@code get} would answer the missing color. The pack
 * ships the client jar's own colormap PNGs ({@code visual-colormaps.tsv}, base64); this
 * class decodes them and injects them into the vanilla {@code GrassColor.init(int[])} —
 * the same pixels the client itself rides, so the server's computed color = the client's.
 *
 * <p>THE TINT CLASS per block id ({@code visual-tintclasses.tsv}: {@code block_id TAB
 * grass|foliage}): a mod's plants ride the grass colormap, its leaves ride the foliage
 * override; a row absent = grass (the plant class — the owner's clover case). The class
 * census rides the owner/layer census.
 */
final class LiveBiomeTint {
    /** block id -> grass|foliage (the tint class table; absent = grass). */
    private static volatile Map<String, String> CLASSES = Map.of();

    /** The vanilla colormap init rode (the server-side GrassColor pixels are live). */
    private static volatile boolean colormapReady;

    /** The NMS chain failed once: the defaults stand for the rest of the boot (one warning). */
    private static volatile boolean nmsDead;

    private LiveBiomeTint() {
    }

    /** Loads the tint class table and injects the colormap tables into the vanilla classes. */
    static void load(Path f2vDir) {
        CLASSES = loadClasses(f2vDir.resolve("visual-tintclasses.tsv"));
        injectColormaps(f2vDir.resolve(F2vPack.COLORMAPS));
    }

    /** The tint class table (optional; malformed/unknown rows are skipped). */
    static Map<String, String> loadClasses(Path file) {
        Map<String, String> out = new HashMap<>();
        if (Files.isRegularFile(file)) {
            try {
                for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                    if (line.startsWith("#")) {
                        continue;
                    }
                    String[] c = line.split("\t", -1);
                    if (c.length < 2) {
                        continue;
                    }
                    String cls = c[1].trim().toLowerCase();
                    if (cls.equals("grass") || cls.equals("foliage")) {
                        out.put(c[0].trim(), cls);
                    }
                }
            } catch (java.io.IOException readFailed) {
                // the table is advisory, the grass class stands
            }
        }
        return Map.copyOf(out);
    }

    /** The class of {@code moddedId} (the table's row, or grass). */
    static String classOf(String moddedId) {
        if (moddedId == null) {
            return "grass";
        }
        return CLASSES.getOrDefault(moddedId, "grass");
    }

    /**
     * The colormap PNGs -> the vanilla init (once). The decode law: the 256x256 RGB grid,
     * row-major, exactly the array the client's own boot injects ({@code GrassColor.init}).
     */
    static void injectColormaps(Path file) {
        if (colormapReady || !Files.isRegularFile(file)) {
            return;
        }
        try {
            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                if (line.startsWith("#") || line.isBlank()) {
                    continue;
                }
                String[] c = line.split("\t", -1);
                if (c.length != 2) {
                    continue;
                }
                int[] pixels = decode(c[1]);
                if (pixels == null) {
                    continue;
                }
                String cls = "net.minecraft.world.level."
                        + (c[0].trim().equals("grass") ? "GrassColor" : "FoliageColor");
                Class.forName(cls).getMethod("init", int[].class).invoke(null, pixels);
                if (c[0].trim().equals("grass")) {
                    colormapReady = true; // the grass law needs the table; the foliage override does not
                }
            }
        } catch (ReflectiveOperationException | RuntimeException | java.io.IOException notHere) {
            // no vanilla classes on this runtime (or the decode failed): the defaults stand
            colormapReady = false;
        }
    }

    /** The base64 PNG as the 256x256 ARGB row-major grid, or null. */
    static int[] decode(String base64) {
        try {
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(Base64.getDecoder().decode(base64)));
            if (img == null || img.getWidth() != 256 || img.getHeight() != 256) {
                return null;
            }
            int[] out = new int[256 * 256];
            img.getRGB(0, 0, 256, 256, out, 0, 256);
            return out;
        } catch (java.io.IOException | RuntimeException malformed) {
            return null;
        }
    }

    /**
     * The live biome tint at {@code at} for {@code moddedId}, or -1 (the route cannot answer:
     * the NMS chain is dead, or the colormap never rode — the caller keeps the def's default
     * and writes no colors). The chain = CraftBlock.getHandle().getBiome().value(), then
     * getGrassColor(x, z) for the grass class, getFoliageColor() for the foliage class.
     */
    static int tintAt(Block at, String moddedId) {
        if (nmsDead || at == null) {
            return -1;
        }
        try {
            Object craftBlock = at.getClass().getMethod("getHandle").invoke(at);
            Object holder = craftBlock.getClass().getMethod("getBiome").invoke(craftBlock);
            Object biome = holder.getClass().getMethod("value").invoke(holder);
            if (classOf(moddedId).equals("foliage")) {
                return (Integer) biome.getClass().getMethod("getFoliageColor").invoke(biome);
            }
            return (Integer) biome.getClass().getMethod("getGrassColor", double.class, double.class)
                    .invoke(biome, (double) at.getX(), (double) at.getZ());
        } catch (ReflectiveOperationException | RuntimeException failure) {
            nmsDead = true;
            java.util.logging.Logger.getLogger("cim.tint").warning(
                    "[c-imagine] live biome tint unavailable (the def defaults stand): " + failure);
            return -1;
        }
    }

    /** True when the colormap injection rode (the grass law computes real colors). */
    static boolean colormapReady() {
        return colormapReady;
    }

    // ---------------------------------------------------------------- selftest

    public static void main(String[] args) throws Exception {
        if (args.length == 1 && args[0].equals("--selftest")) {
            System.exit(selftest() ? 0 : 1);
        }
        System.err.println("usage: LiveBiomeTint --selftest");
        System.exit(2);
    }

    static boolean selftest() throws Exception {
        List<String> fails = new ArrayList<>();
        // the class table: the two classes ride, the unknown and the malformed skip, absent = grass
        Path dir = Files.createTempDirectory("cim-tint");
        Files.writeString(dir.resolve("visual-tintclasses.tsv"), """
                # the tint class census
                fakemod:clover\tgrass
                fakemod:leaves\tfoliage
                fakemod:moss\tblue
                fakemod:short
                """, StandardCharsets.UTF_8);
        Map<String, String> classes = loadClasses(dir.resolve("visual-tintclasses.tsv"));
        check(fails, "the class table carries the two valid rows", classes.size() == 2
                && "grass".equals(classes.get("fakemod:clover")) && "foliage".equals(classes.get("fakemod:leaves")));
        // classOf: the absent row = grass
        Map<String, String> empty = loadClasses(dir.resolve("no-such-file.tsv"));
        check(fails, "a missing file = the empty table", empty.isEmpty());
        // the colormap decode: a synthetic 256x256 grid round trips through the TSV
        java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(256, 256,
                java.awt.image.BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 256; y++) {
            for (int x = 0; x < 256; x++) {
                img.setRGB(x, y, (y << 8) | x);
            }
        }
        java.io.ByteArrayOutputStream png = new java.io.ByteArrayOutputStream();
        ImageIO.write(img, "png", png);
        String b64 = Base64.getEncoder().encodeToString(png.toByteArray());
        int[] grid = decode(b64);
        // ColorMapColorUtil's law (the client bytecode, this session's receipt):
        // row = (1 - temperature) * 255, col = (1 - downfall*temperature) * 255, i = row<<8 | col
        int row = (int) ((1 - 0.5) * 255);
        int col = (int) ((1 - 1.0 * 0.5) * 255);
        check(fails, "the decode = the full 256x256 grid", grid != null && grid.length == 256 * 256);
        check(fails, "the grid index law vs the ColorMapColorUtil bytecode",
                grid[row * 256 + col] == ((row << 8) | col));
        // the default-grass pixel of the synthetic grid (the same law the pack receipt rides)
        check(fails, "the default (0.5,1.0) lands at row 127 col 127", row == 127 && col == 127);
        // the NMS route degrades on a classpath without the server classes (the def defaults stand)
        Path cmapFile = dir.resolve("visual-colormaps.tsv");
        Files.writeString(cmapFile, "# t\ngrass\t" + b64 + "\n", StandardCharsets.UTF_8);
        injectColormaps(cmapFile);
        check(fails, "no NMS on this classpath: the colormap init degrades",
                !colormapReady());
        check(fails, "tintAt(null) = -1 (the caller keeps the default)", tintAt(null, "fakemod:clover") == -1);
        System.out.println(fails.isEmpty() ? "LiveBiomeTint selftest ALL OK"
                : "LiveBiomeTint selftest FAILED: " + fails);
        return fails.isEmpty();
    }

    private static void check(List<String> fails, String what, boolean ok) {
        if (!ok) {
            fails.add(what);
        }
    }
}
