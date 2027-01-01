package dev.cim.f2v;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.Objects;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.World;

/** Bounded values-only bridge to original native registered source states.
 * Does not expose a caller-supplied arbitrary live RPC command. */
final class NativeRawSourceBridge {
    private static final String SCHEMA = "cim-native-source-raw-delta-v1";
    private NativeRawSourceBridge() { }

    static String read(String worldId, String dimension, long revision, long certifiedLightRevision,
                       int[][] positions, String[] rawStates, int[] sky, int[] block) {
        return prepare(worldId,dimension,revision,certifiedLightRevision,positions,rawStates,sky,block).read();
    }

    /** Bukkit/world validation and immutable request construction occur on
     * the owner thread. The read-only source RPC is serialized by the actual
     * LiveProtocol.call monitor and may run on a bounded worker. */
    static Prepared prepare(String worldId,String dimension,long revision,long certifiedLightRevision,
                            int[][] positions,String[] rawStates,int[] sky,int[] block) {
        return prepare(false,worldId,dimension,revision,certifiedLightRevision,positions,rawStates,sky,block);
    }
    static Prepared prepareOptical(String worldId,String dimension,long revision,int[][] positions,String[] rawStates,int[] sky,int[] block){
        return prepare(true,worldId,dimension,revision,revision,positions,rawStates,sky,block);
    }
    private static Prepared prepare(boolean optical,String worldId,String dimension,long revision,long certifiedLightRevision,
                            int[][] positions,String[] rawStates,int[] sky,int[] block) {
        if (!Bukkit.isPrimaryThread()) throw new IllegalStateException("Native raw source snapshot must use main thread");
        UUID worldUuid = UUID.fromString(worldId);
        if (!worldUuid.toString().equals(worldId)) throw new IllegalArgumentException("Invalid world UUID");
        World world = Bukkit.getWorld(worldUuid);
        if (world == null || !world.getKey().toString().equals(dimension) || !"minecraft:overworld".equals(dimension)) {
            throw new IllegalArgumentException("Original source dimension not available");
        }
        int count = positions.length;
        if (revision <= 0 || count == 0 || count > 256 || rawStates.length != count
                || sky.length != count || block.length != count
                || (certifiedLightRevision != -1 && certifiedLightRevision != revision)) {
            throw new IllegalArgumentException("Native source delta extent/revision");
        }
        var entry = LiveBridge.entry();
        if (entry == null) throw new IllegalStateException("Original source raw delta bridge not available");
        String nonce = UUID.randomUUID().toString();
        StringBuilder out = new StringBuilder(optical?"native-render-raw-optical-delta\t":"native-render-raw-delta\t")
                .append(worldId).append('\t').append(nonce).append('\t').append(revision)
                .append('\t').append(System.currentTimeMillis() + 15_000L).append('\t').append(dimension)
                .append('\t').append(certifiedLightRevision == -1 ? "-" : Long.toString(certifiedLightRevision))
                .append('\t').append(count).append('\n').append("source-world\t").append(worldId);
        for (int i = 0; i < count; i++) {
            int[] p = Objects.requireNonNull(positions[i]);
            if (p.length != 3 || Math.abs((long)p[0]) > 30_000_000L || Math.abs((long)p[2]) > 30_000_000L
                    || p[1] < world.getMinHeight() || p[1] >= world.getMaxHeight()) {
                throw new IllegalArgumentException("Native source raw position outside existing world");
            }
            String state = rawStates[i] == null ? "-" : rawStates[i];
            if (state.isEmpty() || state.length() > 4096 || state.indexOf('\t') >= 0
                    || state.indexOf('\r') >= 0 || state.indexOf('\n') >= 0) {
                throw new IllegalArgumentException("Invalid canonical raw source state");
            }
            if (sky[i] < -1 || sky[i] > 15 || block[i] < -1 || block[i] > 15
                    || (certifiedLightRevision == -1 && (sky[i] != -1 || block[i] != -1))) {
                throw new IllegalArgumentException("Uncertified source light");
            }
            out.append('\n').append("cell\t").append(p[0]).append('\t').append(p[1]).append('\t')
               .append(p[2]).append('\t').append(state)
               .append('\t').append(sky[i] == -1 ? "-" : Integer.toString(sky[i]))
               .append('\t').append(block[i] == -1 ? "-" : Integer.toString(block[i]));
        }
        return new Prepared(entry,out.toString(),worldId,dimension,nonce,revision,count);
    }

    static final class Prepared {
        private final java.util.function.Function<String,String> entry;
        private final String request,worldId,dimension,nonce;
        private final long revision;private final int count;
        private Prepared(java.util.function.Function<String,String> entry,String request,String worldId,String dimension,String nonce,long revision,int count){this.entry=entry;this.request=request;this.worldId=worldId;this.dimension=dimension;this.nonce=nonce;this.revision=revision;this.count=count;}
        String read(){
        if(LiveBridge.entry()!=entry)throw new IllegalStateException("Original source lifetime changed before raw read");
        String reply = entry.apply(request);
        if(LiveBridge.entry()!=entry)throw new IllegalStateException("Original source lifetime changed during raw read");
        if (reply == null || !reply.startsWith("{")) {
            throw new IllegalStateException("Original native raw delta refused");
        }
        JsonObject j = JsonParser.parseString(reply).getAsJsonObject();
        if (!SCHEMA.equals(j.get("schema").getAsString())
                || !worldId.equals(j.get("world").getAsString()) || !nonce.equals(j.get("request").getAsString())
                || !dimension.equals(j.get("dimension").getAsString()) || j.get("revision").getAsLong() != revision
                || j.get("sourceCellCount").getAsInt() != count || j.getAsJsonArray("cells").size() != count) {
            throw new IllegalStateException("Native source delta identity mismatch");
        }
        return reply;
        }
    }
}
