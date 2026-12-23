package dev.cim.f2v.discovery;

import dev.cim.f2v.discovery.F2VLog;

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.stream.Collectors;

/**
 * Reaches the Rust class-hierarchy index ({@code dev.cim.bootstrap.NativeClassGraph}, crate
 * cim-classgraph) by reflection: no compile dependency, and the Java walk in {@link ModScanner}
 * stays the fallback when the class or the native library is absent (CI unit tests).
 */
final class NativeClassIndex {
    private NativeClassIndex() {}

    private static final String TARGET = "dev.cim.bootstrap.NativeClassGraph";

    private static volatile boolean resolved;
    private static Method build;
    private static Method known;
    private static Method ancestorsOf;
    private static final java.util.Map<String, List<String>> ANCESTORS = new java.util.concurrent.ConcurrentHashMap<>();
    private static String builtFor;
    /**
     * Guards the index generation: lookups hold the read side across check, native query and put;
     * a rebuild (which swaps the native archive set and clears ANCESTORS) holds the write side, so a
     * stale answer can never be cached after a clear.
     */
    private static final ReentrantReadWriteLock INDEX_LOCK = new ReentrantReadWriteLock();

    private static void resolve() {
        if (resolved) return;
        resolved = true;
        Class<?> c = null;
        for (ClassLoader cl : new ClassLoader[] {NativeClassIndex.class.getClassLoader(),
                ClassLoader.getSystemClassLoader()}) {
            if (cl == null) continue;
            try {
                c = Class.forName(TARGET, false, cl);
                break;
            } catch (ClassNotFoundException | LinkageError ignored) {
                // try the next loader
            }
        }
        if (c == null) return;
        try {
            Method b = c.getMethod("buildMapped", String[].class, String.class, String[].class);
            Method k = c.getMethod("known", String.class);
            Method s = c.getMethod("ancestors", String.class);
            Method av = c.getMethod("available");
            if (!(Boolean) av.invoke(null)) return;
            build = b;
            known = k;
            ancestorsOf = s;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            F2VLog.warn("[vm] native class index unavailable: " + e);
        }
    }

    /** True when the native index is loaded (after the last successful {@link #ensure}). */
    static synchronized boolean available() {
        resolve();
        return build != null && builtFor != null;
    }

    /**
     * Builds the native index over {@code archives} (once per distinct list). The vanilla client
     * jar, when present in the archive list, is indexed like any other archive.
     *
     * @return true when the native index covers these archives
     */
    static synchronized boolean ensure(List<Path> archives, Path userDir) {
        resolve();
        if (build == null) return false;
        String key = archives.stream().map(p -> p.toAbsolutePath().normalize().toString())
                .collect(Collectors.joining("\n"));
        if (key.equals(builtFor)) return true;
        // Until the rebuild succeeds the index answers nothing: a failed rebuild must not leave the
        // previous archive set live (ancestors would then answer from a stale hierarchy).
        INDEX_LOCK.writeLock().lock();
        try {
            builtFor = null;
            ANCESTORS.clear();
        } finally {
            INDEX_LOCK.writeLock().unlock();
        }
        Path cache = userDir == null ? null : userDir.resolve("cache").resolve("classgraph");
        List<Path> present = archives.stream().filter(Files::isRegularFile).toList();
        String[] jars = present.stream().map(p -> p.toAbsolutePath().normalize().toString()).toArray(String[]::new);
        // Obfuscated client jars are renamed through the cached official mappings, when present.
        String[] pairs = present.stream()
                .filter(p -> VanillaClientJar.mappingsFor(p) != null)
                .map(p -> p.toAbsolutePath().normalize() + "\t" + VanillaClientJar.mappingsFor(p).toAbsolutePath().normalize())
                .toArray(String[]::new);
        INDEX_LOCK.writeLock().lock();
        try {
            Object n = build.invoke(null, (Object) jars, cache == null ? "" : cache.toString(), (Object) pairs);
            ANCESTORS.clear();
            if (!(n instanceof Integer count) || count < 0) {
                F2VLog.warn("[vm] native class index build returned no index, using Java walk");
                return false;
            }
            builtFor = key;
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            ANCESTORS.clear();
            F2VLog.warn("[vm] native class index build failed, using Java walk: " + e);
            return false;
        } finally {
            INDEX_LOCK.writeLock().unlock();
        }
    }

    /**
     * Transitive ancestors (superclass chain and interfaces, BFS). Names outside the indexed archives
     * appear as leaves. Null when the native index does not know the class (caller walks the Java side).
     */
    static List<String> ancestors(String cls) {
        if (cls == null || !available()) return null;
        INDEX_LOCK.readLock().lock();
        try {
            if (builtFor == null) return null;
            List<String> cached = ANCESTORS.get(cls);
            if (cached != null) return cached;
            if (!(Boolean) known.invoke(null, cls)) return null;
            String[] out = (String[]) ancestorsOf.invoke(null, cls);
            List<String> list = List.of(out);
            ANCESTORS.put(cls, list);
            return list;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        } finally {
            INDEX_LOCK.readLock().unlock();
        }
    }
}
