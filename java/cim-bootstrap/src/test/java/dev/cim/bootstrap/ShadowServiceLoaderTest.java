package dev.cim.bootstrap;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.ServiceLoader;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.stream.Stream;
import javax.tools.ToolProvider;

/**
 * ServiceLoader through the shadow loader, with a fake nested jar:
 *
 * <ul>
 *   <li>a plain service ({@code fixture.bare.Bare}, not relocated);</li>
 *   <li>a service whose interface is in the relocation space
 *       ({@code com.mojang.logging.plugins.FakePlatform} lives at its
 *       {@code cim.shadow.*} runtime name), so its service file ships under the
 *       original name and names the original provider.</li>
 * </ul>
 *
 * The relocated case needs the native relocation stage: pass the built
 * {@code libimagine.so} as the first argument (or {@code -Dcim.test.lib=...}).
 * Without it the test prints SKIP and exits 0. Scratch output goes to
 * {@code -Dcim.test.dir} (default {@code build/shadow-service-test}).
 */
public final class ShadowServiceLoaderTest {
    private ShadowServiceLoaderTest() {
    }

    private static int failures;

    public static void main(String[] args) throws Exception {
        String lib = args.length > 0 ? args[0] : System.getProperty("cim.test.lib", "");
        if (lib.isEmpty()) {
            System.out.println("SKIP ShadowServiceLoaderTest: no libimagine.so (pass its path)");
            return;
        }
        Path dir = Path.of(System.getProperty("cim.test.dir", "build/shadow-service-test"))
                .toAbsolutePath();
        Path classes = dir.resolve("classes");
        Path jar = dir.resolve("fake-nested.jar");
        build(dir, classes, jar);

        NativeReloc.setup(lib);
        ShadowClassLoader.prepare(jar.toString(), null);
        ClassLoader sl = ShadowClassLoader.get();

        String relocatedIface = NativeReloc.mapInternal("com/mojang/logging/plugins/FakePlatform");
        expect(relocatedIface != null, "com/mojang/logging/plugins/FakePlatform is in the relocation space");
        if (relocatedIface == null) {
            finish();
            return;
        }
        Class<?> bare = Class.forName("fixture.bare.Bare", false, sl);
        Class<?> platform = Class.forName(relocatedIface.replace('/', '.'), false, sl);

        // 1) plain service, explicit loader: the baseline that always worked.
        List<Object> bareProviders = providers(bare, sl);
        expect(bareProviders.size() == 1 && bare.isInstance(bareProviders.get(0)),
                "plain service: the nested provider is found and is a Bare");

        // 2) relocated interface, explicit loader: the file is under the original
        //    name and names the original provider; both must be translated.
        List<Object> platformProviders = providers(platform, sl);
        expect(platformProviders.size() == 1, "relocated service: provider found through its runtime name");
        if (!platformProviders.isEmpty()) {
            expect(platform.isInstance(platformProviders.get(0)),
                    "relocated service: provider is a FakePlatform of the same loader");
        }

        // 3) the Veil symptom: ServiceLoader.load(Class) follows the TCCL.
        ClassLoader host = ShadowServiceLoaderTest.class.getClassLoader();
        Thread t = Thread.currentThread();
        ClassLoader old = t.getContextClassLoader();
        try {
            t.setContextClassLoader(host);
            expect(!ServiceLoader.load(bare).iterator().hasNext(),
                    "host TCCL cannot see the layer's service (the Veil failure mode)");
            t.setContextClassLoader(sl);
            expect(ServiceLoader.load(bare).iterator().hasNext(),
                    "shadow TCCL finds the layer's service");
        } finally {
            t.setContextClassLoader(old);
        }
        finish();
    }

    private static List<Object> providers(Class<?> service, ClassLoader loader) {
        List<Object> out = new java.util.ArrayList<>();
        for (Object provider : ServiceLoader.load(service, loader)) {
            out.add(provider);
        }
        return out;
    }

    private static void build(Path dir, Path classes, Path jar) throws Exception {
        if (Files.exists(dir)) {
            try (Stream<Path> walk = Files.walk(dir)) {
                walk.sorted(Comparator.reverseOrder()).filter(p -> !p.equals(dir)).forEach(p -> {
                    try {
                        Files.deleteIfExists(p);
                    } catch (Exception e) {
                        throw new IllegalStateException(e);
                    }
                });
            }
        }
        Path src = dir.resolve("src");
        write(src.resolve("com/mojang/logging/plugins/FakePlatform.java"),
                "package com.mojang.logging.plugins;\n"
                        + "public interface FakePlatform { String id(); }\n");
        write(src.resolve("com/mojang/logging/plugins/FakeProvider.java"),
                "package com.mojang.logging.plugins;\n"
                        + "public final class FakeProvider implements FakePlatform {\n"
                        + "    public String id() { return \"fake\"; }\n}\n");
        write(src.resolve("fixture/bare/Bare.java"),
                "package fixture.bare;\npublic interface Bare { }\n");
        write(src.resolve("fixture/bare/impl/BareImpl.java"),
                "package fixture.bare.impl;\npublic final class BareImpl implements fixture.bare.Bare { }\n");
        var javac = ToolProvider.getSystemJavaCompiler();
        Files.createDirectories(classes);
        int rc = javac.run(null, null, null, "--release", "21", "-d", classes.toString(),
                src.resolve("com/mojang/logging/plugins/FakePlatform.java").toString(),
                src.resolve("com/mojang/logging/plugins/FakeProvider.java").toString(),
                src.resolve("fixture/bare/Bare.java").toString(),
                src.resolve("fixture/bare/impl/BareImpl.java").toString());
        if (rc != 0) {
            throw new IllegalStateException("fixture compile failed: " + rc);
        }
        write(classes.resolve("META-INF/services/com.mojang.logging.plugins.FakePlatform"),
                "com.mojang.logging.plugins.FakeProvider\n");
        write(classes.resolve("META-INF/services/fixture.bare.Bare"),
                "fixture.bare.impl.BareImpl\n");
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(jar))) {
            try (Stream<Path> walk = Files.walk(classes)) {
                for (Path p : (Iterable<Path>) walk.filter(Files::isRegularFile)::iterator) {
                    String entry = classes.relativize(p).toString().replace('\\', '/');
                    out.putNextEntry(new JarEntry(entry));
                    out.write(Files.readAllBytes(p));
                    out.closeEntry();
                }
            }
        }
    }

    private static void write(Path file, String text) throws Exception {
        Files.createDirectories(file.getParent());
        try (OutputStream out = Files.newOutputStream(file)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
        }
    }

    private static void expect(boolean ok, String what) {
        System.out.println((ok ? "ok   " : "FAIL ") + what);
        if (!ok) {
            failures++;
        }
    }

    private static void finish() {
        if (failures > 0) {
            throw new AssertionError(failures + " ShadowServiceLoaderTest check(s) failed");
        }
        System.out.println("ShadowServiceLoaderTest: all checks passed");
    }
}
