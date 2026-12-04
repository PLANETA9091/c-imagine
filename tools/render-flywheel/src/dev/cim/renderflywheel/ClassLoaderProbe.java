package dev.cim.renderflywheel;

import java.lang.reflect.Method;

/** Asks the JVM whether a class has been defined by the system loader, without loading it. */
final class ClassLoaderProbe {

    private static final Method FIND_LOADED;

    static {
        try {
            FIND_LOADED = ClassLoader.class.getDeclaredMethod("findLoadedClass", String.class);
            FIND_LOADED.setAccessible(true);
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private ClassLoaderProbe() {}

    static boolean isLoaded(String binaryName) {
        try {
            return FIND_LOADED.invoke(ClassLoader.getSystemClassLoader(), binaryName) != null;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
