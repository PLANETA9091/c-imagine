package dev.f2v.vm.discovery;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Selftest for the scan cache round trip: a cold scan (cache written) and a warm scan (every
 * profile read back from the cache) must dump byte for byte the same Profile state.
 *
 * Usage: ScanCacheRoundTripSelftest <fresh-work-dir> <mod.jar>...
 *
 * The work dir must not exist yet or be empty. It receives the cache (work/cache), the two dumps
 * (cold.txt, warm.txt) and nothing else. Exit status 0 means warm == cold; any mismatch throws.
 * Container implementation classes (HashMap vs LinkedHashMap) are not dumped, only their size and
 * their entries in iteration order, which is the contract consumers depend on.
 */
public final class ScanCacheRoundTripSelftest {
    private ScanCacheRoundTripSelftest() {}

    public static void main(String[] args) throws Exception {
        if (args.length < 2) throw new IllegalArgumentException("usage: work-dir mod.jar...");
        Path work = Path.of(args[0]).toAbsolutePath().normalize();
        if (Files.isDirectory(work) && Files.list(work).findAny().isPresent()) {
            throw new IllegalStateException("work dir must be empty: " + work);
        }
        Path cache = work.resolve("cache");
        Files.createDirectories(cache);
        List<Path> jars = new ArrayList<>();
        for (int i = 1; i < args.length; i++) jars.add(Path.of(args[i]).toAbsolutePath().normalize());
        System.setProperty("f2v.scanCache", cache.toString());

        List<ModScanner.Profile> cold = ModScanner.scanAll(jars);
        long cacheFiles = Files.list(cache).count();
        if (cacheFiles < jars.size()) {
            throw new IllegalStateException("cold scan wrote " + cacheFiles + " cache files for " + jars.size() + " jars");
        }
        Map<Path, String> before = cacheState(cache);
        List<ModScanner.Profile> warm = ModScanner.scanAll(jars);
        if (!before.equals(cacheState(cache))) {
            throw new IllegalStateException("warm scan re-stored cache files: a miss hid behind the round trip");
        }
        if (cold.size() != warm.size()) throw new IllegalStateException("profile count differs");

        Path coldDump = work.resolve("cold.txt");
        Path warmDump = work.resolve("warm.txt");
        long coldLines = dump(coldDump, cold);
        long warmLines = dump(warmDump, warm);
        if (coldLines != warmLines) {
            throw new IllegalStateException("dump line count differs: cold " + coldLines + " warm " + warmLines);
        }
        long diff = Files.mismatch(coldDump, warmDump);
        if (diff != -1) {
            throw new IllegalStateException("cold and warm dumps differ at byte " + diff + " (" + coldDump + " vs " + warmDump + ")");
        }
        System.out.println("ScanCacheRoundTripSelftest OK: " + jars.size() + " profiles, " + coldLines + " dump lines, warm == cold");
    }

    /** Name, size and mtime of every cache file: a warm scan must not rewrite any of them. */
    private static Map<Path, String> cacheState(Path cache) throws IOException {
        Map<Path, String> state = new java.util.TreeMap<>();
        try (var files = Files.list(cache)) {
            for (Path f : files.toList()) {
                state.put(f.getFileName(), Files.size(f) + "@" + Files.getLastModifiedTime(f).toMillis());
            }
        }
        return state;
    }

    private static long dump(Path out, List<ModScanner.Profile> profiles) throws IOException {
        long[] lines = {0};
        try (Writer w = new BufferedWriter(Files.newBufferedWriter(out))) {
            IdentityHashMap<Object, Boolean> seen = new IdentityHashMap<>();
            for (int i = 0; i < profiles.size(); i++) {
                walk(w, lines, "P" + i, profiles.get(i), seen, 0);
            }
        }
        return lines[0];
    }

    private static void emit(Writer w, long[] lines, String path, String value) {
        try {
            w.write(path);
            w.write(" = ");
            w.write(value);
            w.write('\n');
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        lines[0]++;
    }

    private static void walk(Writer w, long[] lines, String path, Object o,
                             IdentityHashMap<Object, Boolean> seen, int depth) throws IOException {
        if (o == null) { emit(w, lines, path, "null"); return; }
        Class<?> c = o.getClass();
        if (c.isPrimitive() || o instanceof Number || o instanceof CharSequence || o instanceof Boolean
                || o instanceof Character || o instanceof Enum<?> || o instanceof Path) {
            emit(w, lines, path, c.getSimpleName() + ":" + o);
            return;
        }
        if (depth > 40) { emit(w, lines, path, "<deep>"); return; }
        if (seen.put(o, Boolean.TRUE) != null) { emit(w, lines, path, "<seen " + c.getSimpleName() + ">"); return; }
        if (c.isArray()) {
            int n = Array.getLength(o);
            emit(w, lines, path + ".length", Integer.toString(n));
            for (int i = 0; i < n; i++) walk(w, lines, path + "[" + i + "]", Array.get(o, i), seen, depth + 1);
        } else if (o instanceof Map<?, ?> m) {
            emit(w, lines, path + ".size", Integer.toString(m.size()));
            int i = 0;
            for (Map.Entry<?, ?> e : m.entrySet()) {
                walk(w, lines, path + "{key" + i + "}", e.getKey(), seen, depth + 1);
                walk(w, lines, path + "{val" + i + "}", e.getValue(), seen, depth + 1);
                i++;
            }
        } else if (o instanceof Collection<?> col) {
            emit(w, lines, path + ".size", Integer.toString(col.size()));
            int i = 0;
            for (Object e : col) walk(w, lines, path + "[" + i++ + "]", e, seen, depth + 1);
        } else if (c.getName().startsWith("dev.")) {
            List<Field> fields = new ArrayList<>();
            for (Class<?> k = c; k != null && k != Object.class; k = k.getSuperclass()) {
                for (Field f : k.getDeclaredFields()) {
                    if (!Modifier.isStatic(f.getModifiers())) fields.add(f);
                }
            }
            fields.sort(Comparator.comparing(Field::getName));
            emit(w, lines, path, "<" + c.getName() + ">");
            for (Field f : fields) {
                try {
                    f.setAccessible(true);
                    walk(w, lines, path + "." + f.getName(), f.get(o), seen, depth + 1);
                } catch (IllegalAccessException e) {
                    throw new IllegalStateException("cannot read " + c.getName() + "." + f.getName(), e);
                }
            }
        } else {
            emit(w, lines, path, c.getName() + ":" + o);
        }
        seen.remove(o);
    }
}
