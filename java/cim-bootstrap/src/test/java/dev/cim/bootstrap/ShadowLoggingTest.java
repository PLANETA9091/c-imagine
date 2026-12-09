package dev.cim.bootstrap;

import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.util.logging.LogManager;

/** Run in a fresh JVM: ShadowLoggingTest <bootstrap.jar> <log4j-api.jar> <log4j-core.jar>. */
public final class ShadowLoggingTest {
    private static boolean hostManagerConstructed;

    public static final class HostManager extends LogManager {
        public HostManager() { hostManagerConstructed = true; }
    }

    public static void main(String[] args) throws Exception {
        System.setProperty("java.util.logging.manager", HostManager.class.getName());
        URL[] urls = new URL[args.length];
        for (int i = 0; i < args.length; i++) urls[i] = Path.of(args[i]).toUri().toURL();
        Thread.currentThread().setContextClassLoader(null); // JNI bootstrap thread
        try (var layer = new URLClassLoader(urls, ClassLoader.getPlatformClassLoader())) {
            var log = Class.forName("org.apache.logging.log4j.LogManager", true, layer);
            Object context = log.getMethod("getContext", boolean.class).invoke(null, false);
            if (!context.getClass().getName().equals("org.apache.logging.log4j.core.LoggerContext")) {
                throw new AssertionError("Expected real log4j-core context: " + context);
            }
            if (hostManagerConstructed) throw new AssertionError("Shadow logging initialized host JUL");
            Thread.currentThread().setContextClassLoader(ShadowLoggingTest.class.getClassLoader());
            if (!(LogManager.getLogManager() instanceof HostManager) || !hostManagerConstructed) {
                throw new AssertionError("Host did not initialize its chosen manager");
            }
        }
    }
}
