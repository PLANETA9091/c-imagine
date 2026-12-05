package dev.cim.f2v;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.stream.Stream;

/**
 * The pack side of the catalog slice: {@code BerPackBuild} writes a slice directory (the block-entity companion table
 * {@link BerTable#FILE}, and {@code assets/...} files for the companion item models and the mod model JSON they
 * reference). These two hooks put that slice into a pack build. Both are inert unless the system property
 * {@code cim.catalog.slice} names an existing directory, so a normal build is unchanged.
 */
public final class BerPack {

    /** System property naming the slice directory (BerPackBuild output). */
    public static final String SLICE_PROPERTY = "cim.catalog.slice";

    private BerPack() {
    }

    /** The slice directory, or null when the property is unset or not a directory. */
    static Path slice() {
        String p = System.getProperty(SLICE_PROPERTY, "");
        if (p.isBlank()) {
            return null;
        }
        Path dir = Path.of(p);
        return Files.isDirectory(dir) ? dir : null;
    }

    /** Copies the slice's companion table into the pack's f2v directory (where {@link BerTable#loadOrEmpty} reads). */
    public static void writeTable(Path packDir) throws IOException {
        Path dir = slice();
        if (dir == null || !Files.isRegularFile(dir.resolve(BerTable.FILE))) {
            return;
        }
        Files.copy(dir.resolve(BerTable.FILE), packDir.resolve(BerTable.FILE),
                java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }

    /** Adds every file under the slice's {@code assets/} directory to the pack's zip entries. */
    public static void contribute(Map<String, byte[]> entries) throws IOException {
        Path dir = slice();
        if (dir == null || !Files.isDirectory(dir.resolve("assets"))) {
            return;
        }
        Path assets = dir.resolve("assets");
        try (Stream<Path> s = Files.walk(assets)) {
            for (Path f : s.filter(Files::isRegularFile).toList()) {
                String entry = dir.relativize(f).toString().replace('\\', '/');
                entries.put(entry, Files.readAllBytes(f));
            }
        }
    }

    /** UTF-8 text of a slice file, or null when it is absent (selftest and diagnostics). */
    static String readText(Path dir, String name) throws IOException {
        Path f = dir.resolve(name);
        return Files.isRegularFile(f) ? Files.readString(f, StandardCharsets.UTF_8) : null;
    }
}
