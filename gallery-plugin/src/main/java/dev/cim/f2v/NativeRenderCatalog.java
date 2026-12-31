package dev.cim.f2v;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;

/** Immutable compiler-produced native renderer page catalog. Never reads arbitrary
 * paths from source packet data and never uses generated screenshots as input. */
final class NativeRenderCatalog {
    record Carrier(String key, int x, int y, int z, String face) { }
    record Page(String key, String scope, String world, byte[] raw, int[] mutableRanges, List<Carrier> carriers) {
        Page {
            raw = raw.clone(); mutableRanges = mutableRanges.clone(); carriers = List.copyOf(carriers);
        }
        @Override public byte[] raw() { return raw.clone(); }
        @Override public int[] mutableRanges() { return mutableRanges.clone(); }
    }
    private final String packSha1;
    private final List<Page> pages;

    private NativeRenderCatalog(String packSha1, List<Page> pages) {
        this.packSha1 = packSha1; this.pages = List.copyOf(pages);
    }
    String packSha1() { return packSha1; }
    List<Page> pages() { return pages; }

    private static String text(JsonObject obj, String name) {
        String s = obj.get(name).getAsString();
        if (s.isEmpty() || s.length() > 512 || !s.equals(s.strip())) throw new IllegalArgumentException("Invalid " + name);
        return s;
    }

    private static void need(boolean yes, String reason) throws IOException {
        if (!yes) throw new IOException(reason);
    }

    private static String sha256(byte[] b) throws IOException {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b)); }
        catch (NoSuchAlgorithmException impossible) { throw new IOException(impossible); }
    }

    static NativeRenderCatalog load(Path manifest, String expectedPackSha1) throws IOException {
        Path actual = manifest.toRealPath();
        Path root = actual.getParent();
        need(root != null && Files.size(actual) <= 2_000_000, "Native renderer catalog extent");
        JsonObject doc = JsonParser.parseString(Files.readString(actual)).getAsJsonObject();
        need("cim.native-render-pages.v1".equals(text(doc, "schema")), "Native renderer catalog schema");
        String hash = text(doc, "packSha1");
        need(hash.matches("[0-9a-f]{40}") && hash.equals(expectedPackSha1), "Native renderer catalog pack identity");
        JsonArray rows = doc.getAsJsonArray("pages");
        need(rows.size() > 0 && rows.size() <= 4096, "Native page catalog capacity");
        List<Page> pages = new ArrayList<>();
        Set<String> keys = new HashSet<>();
        for (var element : rows) {
            JsonObject row = element.getAsJsonObject();
            String key = text(row, "logicalKey");
            need(keys.add(key), "Duplicate native renderer page");
            String scope = row.has("scope") ? text(row, "scope") : "viewer";
            need("viewer".equals(scope) || "world".equals(scope), "Invalid native renderer page scope");
            String world = row.has("world") ? text(row, "world") : "";
            need(!"world".equals(scope) || !world.isEmpty(), "World-scoped page requires exact world name");
            String rawName = text(row, "rawFile");
            Path rel = Path.of(rawName);
            need(!rel.isAbsolute(), "Native page raw file must be relative to catalog");
            Path rawPath = root.resolve(rel).normalize().toRealPath();
            need(rawPath.startsWith(root) && Files.isRegularFile(rawPath)
                    && Files.size(rawPath) == NativeRenderPageSession.PAGE_BYTES, "Native page raw file extent/path");
            byte[] raw = Files.readAllBytes(rawPath);
            String expected = text(row, "rawSHA256");
            need(expected.matches("[0-9a-f]{64}") && expected.equals(sha256(raw)), "Native page raw SHA256");
            var ranges = row.getAsJsonArray("mutableRanges");
            need(ranges.size() % 2 == 0 && ranges.size() <= NativeRenderPageSession.PAGE_BYTES * 2, "Native page mutable ranges");
            int[] mutable = new int[ranges.size()];
            int last = 0;
            for (int i = 0; i < mutable.length; i += 2) {
                int from = ranges.get(i).getAsInt(), to = ranges.get(i+1).getAsInt();
                need(from >= last && to > from && to <= NativeRenderPageSession.PAGE_BYTES, "Native mutable ranges order/extent");
                mutable[i] = from; mutable[i+1] = to; last = to;
            }
            List<Carrier> carriers = new ArrayList<>();
            Set<String> carrierKeys = new HashSet<>();
            if (row.has("carriers")) {
                var carrierRows = row.getAsJsonArray("carriers");
                need(carrierRows.size() <= 64, "Native page carrier capacity");
                for (var carrier : carrierRows) {
                    var q = carrier.getAsJsonObject();
                    String ck = text(q, "carrierKey"), face = text(q, "face");
                    int x = q.get("x").getAsInt(), y = q.get("y").getAsInt(), z = q.get("z").getAsInt();
                    need(carrierKeys.add(ck) && Set.of("DOWN", "UP", "NORTH", "SOUTH", "WEST", "EAST").contains(face)
                        && Math.abs((long)x) <= 30_000_000L && Math.abs((long)z) <= 30_000_000L && y >= -2048 && y <= 2048,
                        "Native carrier key or orientation/extent");
                    carriers.add(new Carrier(ck, x, y, z, face));
                }
            }
            pages.add(new Page(key, scope, world, raw, mutable, carriers));
        }
        return new NativeRenderCatalog(hash, pages);
    }
}
