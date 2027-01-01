package dev.cim.f2v;

import com.google.gson.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.plugin.Plugin;

/** Owner-thread bridge for admitted live raw CFC pages. Read the actual
 * post-commit source cells from the existing gallery state store and resolve
 * canonical original registry identity in the source layer. Never infer
 * unloaded cells, carrier host substitutes, dynamic material or optical data.
 * This ingress is deliberately separate from legacy per-center visual queries.
 */
public final class NativeLiveRawNeighborIngress {
    public record Identity(UUID world,String dimension,UUID lifetime,String registrySHA256,int registryCount,String runtimeRegistrySHA256,NativeRenderRegistryFingerprint.Crosswalk crosswalk) {
        public Identity {Objects.requireNonNull(world);Objects.requireNonNull(lifetime);if(!"minecraft:overworld".equals(dimension)||registrySHA256==null||!registrySHA256.matches("[a-f0-9]{64}")||registryCount<1||registryCount>131071||runtimeRegistrySHA256==null||!runtimeRegistrySHA256.matches("[a-f0-9]{64}"))throw new IllegalArgumentException("Unbound source registry/dimension");if(crosswalk!=null&&(!runtimeRegistrySHA256.equals(crosswalk.runtimeSHA256())||!registrySHA256.equals(crosswalk.compilerRegistrySHA256())||registryCount!=crosswalk.count()))throw new IllegalArgumentException("Foreign original source/client crosswalk");}
        public Identity(UUID world,String dimension,UUID lifetime,String registrySHA256,int registryCount){this(world,dimension,lifetime,registrySHA256,registryCount,registrySHA256,null);}
        public Identity(UUID world,String dimension,UUID lifetime,String registrySHA256,int registryCount,String runtimeRegistrySHA256){this(world,dimension,lifetime,registrySHA256,registryCount,runtimeRegistrySHA256,null);}
        public Identity(UUID world,String dimension,UUID lifetime,NativeRenderRegistryFingerprint.Crosswalk crosswalk){this(world,dimension,lifetime,crosswalk.compilerRegistrySHA256(),crosswalk.count(),crosswalk.runtimeSHA256(),crosswalk);}
        int compilerNativeId(int runtimeId,String canonical){if(crosswalk==null)throw new IllegalStateException("Exact source/client registry crosswalk required");return crosswalk.compilerNativeId(runtimeId,canonical);}
    }
    public record Receipt(NativeRawNeighborFactCache.Delta delta,byte[] exactSourceReceipt) {
        public Receipt {exactSourceReceipt=exactSourceReceipt.clone();}
        @Override public byte[] exactSourceReceipt(){return exactSourceReceipt.clone();}
    }
    private NativeLiveRawNeighborIngress(){}

    /** Read once per coalesced post-event dirty set. Exact source registry
     * identity is required from the initial source program admission; a
     * source count alone must never establish this identity. */
    public static Receipt readStaticChanges(Plugin plugin,Identity id,long previousRevision,long revision,long sourceTick,Set<NativeRawNeighborOperation.Position> changed){
        return prepareStaticChanges(plugin,id,previousRevision,revision,sourceTick,changed).read();
    }
    static final class Prepared {
        private final NativeRawSourceBridge.Prepared original;
        private final Identity id;private final long previousRevision,revision,sourceTick;
        private final Set<NativeRawNeighborOperation.Position> changed;
        private Prepared(NativeRawSourceBridge.Prepared original,Identity id,long previousRevision,long revision,long sourceTick,Set<NativeRawNeighborOperation.Position> changed){this.original=original;this.id=id;this.previousRevision=previousRevision;this.revision=revision;this.sourceTick=sourceTick;this.changed=Set.copyOf(changed);}
        Receipt read(){return decodeStaticReply(id,previousRevision,revision,sourceTick,changed,original.read());}
    }
    static Prepared prepareStaticChanges(Plugin plugin,Identity id,long previousRevision,long revision,long sourceTick,Set<NativeRawNeighborOperation.Position> changed){
        if(!Bukkit.isPrimaryThread())throw new IllegalStateException("Source owner thread required");if(id.crosswalk()==null)throw new IllegalStateException("Exact source/client registry crosswalk required");
        World world=Bukkit.getWorld(id.world());if(world==null||!world.getKey().toString().equals(id.dimension()))throw new IllegalArgumentException("Source world is unavailable");
        if(changed.isEmpty()||changed.size()>256)throw new IllegalArgumentException("Source change cohort extent");
        var ordered=new ArrayList<>(changed);ordered.sort(Comparator.comparingInt(NativeRawNeighborOperation.Position::x).thenComparingInt(NativeRawNeighborOperation.Position::y).thenComparingInt(NativeRawNeighborOperation.Position::z));
        int n=ordered.size();int[][] positions=new int[n][3];String[] state=new String[n];int[] sky=new int[n],light=new int[n];Arrays.fill(sky,-1);Arrays.fill(light,-1);
        for(int i=0;i<n;i++){
            var p=ordered.get(i);if(p.y()<world.getMinHeight()||p.y()>=world.getMaxHeight()||!world.isChunkLoaded(p.x()>>4,p.z()>>4))throw new IllegalStateException("Unloaded original source cell requires resync");
            Block at=world.getBlockAt(p.x(),p.y(),p.z());String original=LiveBridge.placedState(plugin,at);
            if(original==null&&DisplayCarriers.idAt(at)!=null)throw new IllegalStateException("Carrier without original source state");
            positions[i]=new int[]{p.x(),p.y(),p.z()};state[i]=original==null?at.getBlockData().getAsString():original;
        }
        return new Prepared(NativeRawSourceBridge.prepare(id.world().toString(),id.dimension(),revision,-1,positions,state,sky,light),id,previousRevision,revision,sourceTick,changed);
    }
    /** Owner dirty journal callers need not guess the original source tick. */
    public static Receipt readStaticChanges(Plugin plugin,Identity id,long previousRevision,long revision,Set<NativeRawNeighborOperation.Position> changed){
        return readStaticChanges(plugin,id,previousRevision,revision,-1,changed);
    }
    /** Only the already authenticated LiveBridge source reply belongs here.
     * Refuse dynamic fields instead of guessing copied material or accepting
     * target vanilla host light. Exact dynamic/optical compiler receipts take
     * the authenticated original-source full-context path. */
    static Receipt decodeStaticReply(Identity id,long previousRevision,long revision,long sourceTick,Set<NativeRawNeighborOperation.Position> expected,String reply){
        if(expected.isEmpty()||expected.size()>256||reply==null||reply.length()>2_097_152)throw new IllegalArgumentException("Source raw reply extent");
        JsonObject j=JsonParser.parseString(reply).getAsJsonObject();
        if(!"cim-native-source-raw-delta-v1".equals(j.get("schema").getAsString())||!id.world().toString().equals(j.get("world").getAsString())||!id.dimension().equals(j.get("dimension").getAsString())||j.get("revision").getAsLong()!=revision||j.get("originalRegistryCount").getAsInt()!=id.registryCount()||!j.has("nativeRegistrySHA256")||!id.runtimeRegistrySHA256().equals(j.get("nativeRegistrySHA256").getAsString())||!j.get("completeStates").getAsBoolean()||j.get("knownStateCount").getAsInt()!=expected.size()||j.get("sourceCellCount").getAsInt()!=expected.size()||!"unavailable".equals(j.get("lightAuthority").getAsString())||j.get("knownLightPairCount").getAsInt()!=0||j.get("needsNativeContextCount").getAsInt()!=0)throw new IllegalArgumentException("Unqualified original static source receipt");
        long actualNativeTick=j.get("nativeTick").getAsLong();
        if(actualNativeTick<0||actualNativeTick>0xffffffffL||sourceTick!=-1&&sourceTick!=actualNativeTick)throw new IllegalArgumentException("Foreign or guessed native source tick");
        Map<NativeRawNeighborOperation.Position,NativeRawNeighborOperation.Fact> facts=new HashMap<>();
        for(JsonElement elem:j.getAsJsonArray("cells")){
            var row=elem.getAsJsonObject();var pos=row.getAsJsonArray("pos");if(pos.size()!=3)throw new IllegalArgumentException("Source cell position");
            var p=new NativeRawNeighborOperation.Position(pos.get(0).getAsInt(),pos.get(1).getAsInt(),pos.get(2).getAsInt());
            int nativeId=row.get("nativeStateId").getAsInt();String authority=row.get("stateAuthority").getAsString();
            if(!expected.contains(p)||nativeId<0||nativeId>=id.registryCount()||!row.get("known").getAsBoolean()||row.get("state").getAsString().isBlank()||!Set.of("original-tracked-source","caller-raw-state-exact-original-registry").contains(authority)||row.get("needsNativeContext").getAsBoolean()||row.get("hasBlockEntity").getAsBoolean()||row.get("hasDynamicLightEmission").getAsBoolean()||!row.get("sky").isJsonNull()||!row.get("block").isJsonNull()||facts.putIfAbsent(p,new NativeRawNeighborOperation.Fact(id.compilerNativeId(nativeId,row.get("state").getAsString())+1,null))!=null)throw new IllegalArgumentException("Unresolved original state/material context");
        }
        if(!facts.keySet().equals(expected))throw new IllegalArgumentException("Missing original source raw cells");
        byte[] raw=reply.getBytes(StandardCharsets.UTF_8);return new Receipt(new NativeRawNeighborFactCache.Delta(id.lifetime(),id.registrySHA256(),previousRevision,revision,actualNativeTick,sha(raw),facts),raw);
    }
    /** The caller acknowledges its dirty journal only after this commits. */
    public static <R> R publishStatic(NativeRawNeighborFactCache cache,Receipt receipt,NativeRawNeighborFactCache.Sink<R> sink)throws Exception {
        return cache.publish(receipt.delta(),receipt.exactSourceReceipt(),sink);
    }
    private static String sha(byte[] b){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}catch(NoSuchAlgorithmException e){throw new AssertionError(e);}}
}
