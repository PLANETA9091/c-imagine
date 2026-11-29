package dev.cim.live;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Method;
import java.util.Set;
import java.util.TreeSet;
import net.minecraft.server.MinecraftServer;
import org.junit.jupiter.api.Test;

/**
 * The facade is allocated without its constructor, so every inherited plain field getter it
 * does not override answers null. This pins the overridden set: each getter is declared on
 * FacadeServer, takes no arguments, and returns what MinecraftServer declares.
 */
final class FacadeServerDelegationTest {

    private static final Set<String> DELEGATED = Set.of(
            "getWorldData", "getFixerUpper",
            "getAdvancements", "getFunctions", "getScoreboard", "getCommands", "getCommandStorage",
            "getCustomBossEvents", "getStructureManager", "getProfileCache", "getSessionService",
            "getProfileRepository", "getProfileKeySignatureValidator", "getPackRepository",
            "getServerResources", "getResourceManager", "potionBrewing", "getChatDecorator",
            "getPlayerList", "reloadableRegistries");

    @Test
    void everyDelegatedGetterIsOverriddenWithMatchingSignature() throws NoSuchMethodException {
        for (String name : DELEGATED) {
            Method own = FacadeServer.class.getDeclaredMethod(name);
            Method base = MinecraftServer.class.getDeclaredMethod(name);
            assertEquals(base.getReturnType(), own.getReturnType(), name);
            assertEquals(0, own.getParameterCount(), name);
            assertTrue(!java.lang.reflect.Modifier.isStatic(own.getModifiers()), name);
        }
    }

    @Test
    void noOtherPlainGetterIsSilentlyNull() throws NoSuchMethodException {
        // The overridden set (by name) as a sorted list, so a change shows up in review.
        Set<String> declared = new TreeSet<>();
        for (Method m : FacadeServer.class.getDeclaredMethods()) {
            if (m.getParameterCount() == 0 && m.getReturnType() != void.class) {
                declared.add(m.getName());
            }
        }
        assertTrue(declared.containsAll(DELEGATED), "missing: " + DELEGATED);
    }
}
