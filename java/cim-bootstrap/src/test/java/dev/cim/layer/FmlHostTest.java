package dev.cim.layer;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** Pure ownership fixtures; no NeoForge classes or server runtime required. */
public final class FmlHostTest {
    private FmlHostTest() {
    }

    public static void main(String[] args) {
        String mod = "Lcim/shadow/neoforge/net/neoforged/fml/common/Mod;";
        List<FmlHost.ScanAnn> annotations = List.of(
                new FmlHost.ScanAnn(mod, "fixture/Base", null, Map.of("value", "base")),
                new FmlHost.ScanAnn(mod, "fixture/Extra", null, Map.of("value", "extra")),
                new FmlHost.ScanAnn(mod, "fixture/ExtraClient", null,
                        Map.of("value", "extra", "dist", "CLIENT")),
                new FmlHost.ScanAnn(mod, "fixture/ExtraServer", null,
                        Map.of("value", "extra", "dist", "DEDICATED_SERVER")));
        FmlHost.ModSpec file = new FmlHost.ModSpec("base", "/fixture.jar", "1",
                List.of("fixture.Base", "fixture.Extra", "fixture.ExtraClient", "fixture.ExtraServer"),
                Set.of("fixture"), List.of(), annotations);
        FmlHost.ModSpec base = FmlHost.forModId(file, "base");
        FmlHost.ModSpec extra = FmlHost.forModId(file, "extra");
        expect(base.entrypoints().equals(List.of("fixture.Base")), "primary owns only its entrypoint");
        expect(extra.entrypoints().equals(List.of("fixture.Extra", "fixture.ExtraClient", "fixture.ExtraServer")),
                "secondary owns all and only its entrypoints");
        expect(FmlHost.distFilteredEntrypoints(extra).equals(List.of("fixture.Extra", "fixture.ExtraServer")),
                "dedicated server excludes the client entrypoint");
        expect(extra.jar().equals(file.jar()) && extra.modulePackages().equals(file.modulePackages()),
                "containers retain the shared jar and packages");
        expect(extra.annotations() == annotations, "scan data remains shared and complete");
        // Raw scan manifests carry slash-form entrypoints (defineLayerEarly sees them
        // before Bootstrap dots them); the container constructor needs binary names.
        expect(FmlHost.entrypointNames(Map.of("entrypoints", List.of("fixture/Base", "fixture.Extra")))
                .equals(List.of("fixture.Base", "fixture.Extra")),
                "raw slash-form entrypoints are dotted for a non-layer mod");
        expect(FmlHost.forModId(file, "library").entrypoints().isEmpty(),
                "a mod without an entrypoint never borrows another mod's class");
        // The scan's real shape for @Mod(dist = {...}): a list of enum holders (AE2's AppEngServer).
        String holder = "EnumHolder[desc=Lcim/shadow/neoforge/net/neoforged/api/distmarker/Dist;, value=%s]";
        expect(FmlHost.servesDedicatedServer("[" + holder.formatted("DEDICATED_SERVER") + "]"),
                "an array naming DEDICATED_SERVER runs on the server");
        expect(!FmlHost.servesDedicatedServer("[" + holder.formatted("CLIENT") + "]"),
                "an array naming only CLIENT does not");
        expect(FmlHost.servesDedicatedServer("[" + holder.formatted("CLIENT") + ", " + holder.formatted("DEDICATED_SERVER") + "]"),
                "both sides listed runs on the server");
        expect(FmlHost.servesDedicatedServer("DEDICATED_SERVER") && !FmlHost.servesDedicatedServer("CLIENT"),
                "the single-name form keeps its meaning");
        layerAnnotationsFollowEntrypoints();
        System.out.println("FmlHost ownership fixtures: ALL OK");
    }

    /**
     * The layer-flavoured mod (neoforge) is read raw by defineLayerEarly: its entrypoints are
     * relocated, so its @Mod annotation must be relocated the same way or forModId drops the
     * entrypoint and distFilteredEntrypoints never sees it (the NewRegistryEvent failure).
     */
    private static void layerAnnotationsFollowEntrypoints() {
        java.util.function.UnaryOperator<String> saved = FmlHost.internalNameMapper;
        FmlHost.internalNameMapper = name -> name.startsWith("net/neoforged/")
                ? "cim/shadow/neoforge/" + name : name;
        try {
            Map<String, Object> rawAnn = Map.of("descriptor", "Lnet/neoforged/fml/common/Mod;",
                    "class", "net/neoforged/neoforge/common/NeoForgeMod",
                    "values", List.of(Map.of("name", "value", "value", "neoforge")));
            Map<String, Object> clientAnn = Map.of("descriptor", "Lnet/neoforged/fml/common/Mod;",
                    "class", "net/neoforged/neoforge/client/ClientNeoForgeMod",
                    "values", List.of(Map.of("name", "value", "value", "neoforge"),
                            Map.of("name", "dist", "value", "CLIENT")));
            Map<String, Object> neoforge = Map.of("id", "neoforge", "jar", "/neoforge.jar",
                    "version", "21.1", "layer", true,
                    "entrypoints", List.of("net/neoforged/neoforge/client/ClientNeoForgeMod",
                            "net/neoforged/neoforge/common/NeoForgeMod"),
                    "modulePackages", List.of(), "services", List.of(), "classes", List.of(),
                    "annotations", List.of(clientAnn, rawAnn));
            List<FmlHost.ModSpec> parsed = FmlHost.parseManifest(Map.of("mods", List.of(neoforge)));
            FmlHost.ModSpec file = parsed.get(0);
            expect(file.entrypoints().equals(List.of("cim.shadow.neoforge.net.neoforged.neoforge.client.ClientNeoForgeMod",
                    "cim.shadow.neoforge.net.neoforged.neoforge.common.NeoForgeMod")),
                    "layer entrypoints are relocated and dotted");
            expect(file.annotations().get(1).clazz().equals("cim/shadow/neoforge/net/neoforged/neoforge/common/NeoForgeMod")
                    && file.annotations().get(1).descriptor().equals("Lcim/shadow/neoforge/net/neoforged/fml/common/Mod;"),
                    "layer annotation class and descriptor are relocated like the entrypoints");
            FmlHost.ModSpec owned = FmlHost.forModId(file, "neoforge");
            expect(owned.entrypoints().size() == 2, "the neoforge container keeps its @Mod entrypoints");
            expect(FmlHost.distFilteredEntrypoints(owned).equals(List.of(
                    "cim.shadow.neoforge.net.neoforged.neoforge.common.NeoForgeMod")),
                    "the dedicated server keeps the NeoForgeMod entrypoint and drops the client one");
            // Every mod's annotation TYPE is relocated, as Bootstrap.relocateManifest does; a
            // non-layer mod keeps its original class name (its entrypoints stay original too).
            Map<String, Object> glitch = Map.of("id", "glitchcore", "jar", "/glitchcore.jar",
                    "version", "2.1.0.2", "entrypoints", List.of("glitchcore/neoforge/GlitchCoreNeoForge"),
                    "modulePackages", List.of(), "services", List.of(), "classes", List.of(),
                    "annotations", List.of(Map.of("descriptor", "Lnet/neoforged/fml/common/EventBusSubscriber;",
                            "class", "glitchcore/neoforge/handlers/RegistryEventHandler",
                            "values", List.of(Map.of("name", "bus", "value", "MOD")))));
            FmlHost.ModSpec plain = FmlHost.parseManifest(Map.of("mods", List.of(glitch))).get(0);
            expect(plain.annotations().get(0).descriptor()
                    .equals("Lcim/shadow/neoforge/net/neoforged/fml/common/EventBusSubscriber;")
                    && plain.annotations().get(0).clazz().equals("glitchcore/neoforge/handlers/RegistryEventHandler"),
                    "a non-layer mod's annotation type is relocated and its class is kept");
            // A manifest already relocated by Bootstrap.relocateManifest is a fixed point.
            FmlHost.ModSpec again = FmlHost.parseManifest(Map.of("mods", List.of(Map.of(
                    "id", "neoforge", "jar", "/neoforge.jar", "version", "21.1", "layer", true,
                    "entrypoints", List.of("cim.shadow.neoforge.net.neoforged.neoforge.common.NeoForgeMod"),
                    "modulePackages", List.of(), "services", List.of(), "classes", List.of(),
                    "annotations", List.of(Map.of("descriptor", "Lcim/shadow/neoforge/net/neoforged/fml/common/Mod;",
                            "class", "cim/shadow/neoforge/net/neoforged/neoforge/common/NeoForgeMod",
                            "values", List.of(Map.of("name", "value", "value", "neoforge")))))))).get(0);
            expect(FmlHost.forModId(again, "neoforge").entrypoints().size() == 1,
                    "relocating an already relocated manifest is a no-op");
        } finally {
            FmlHost.internalNameMapper = saved;
        }
    }

    private static void expect(boolean condition, String label) {
        if (!condition) {
            throw new AssertionError(label);
        }
    }
}
