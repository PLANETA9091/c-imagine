package dev.cim.live;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

/**
 * First-boot check of the reflection path (spin runtime): Create's KineticBlockEntity, loaded from a real Create
 * jar, resolves getSpeed() as a float. Needs CREATE_JAR (a Create 1.21.1 jar) and CREATE_DEPS (its Flywheel, Ponder, Registrate jars); skipped otherwise, so the
 * build never depends on a machine path.
 */
class KineticReflectionTest {

    @Test
    void createKineticBaseResolvesGetSpeed() throws Exception {
        String jar = System.getenv("CREATE_JAR");
        Assumptions.assumeTrue(jar != null && Files.isRegularFile(Path.of(jar)), "CREATE_JAR not set");
        // Create's own classes need Flywheel, Ponder and Registrate at load time: CREATE_DEPS lists them (colon-separated).
        List<URL> urls = new ArrayList<>();
        urls.add(Path.of(jar).toUri().toURL());
        String deps = System.getenv("CREATE_DEPS");
        if (deps != null) {
            for (String d : deps.split(":")) {
                if (!d.isBlank()) {
                    urls.add(Path.of(d).toUri().toURL());
                }
            }
        }
        try (URLClassLoader loader = new URLClassLoader(urls.toArray(URL[]::new), getClass().getClassLoader())) {
            Class<?> base = Class.forName(KineticLines.KINETIC_BASE, false, loader);
            Method m = KineticLines.speedMethod(base);
            assertNotNull(m, "getSpeed not resolved on " + KineticLines.KINETIC_BASE);
            assertEquals("getSpeed", m.getName());
            assertEquals(float.class, m.getReturnType());
        }
    }

    @Test
    void nonKineticClassResolvesNothing() {
        assertNull(KineticLines.speedMethod(String.class));
    }
}
