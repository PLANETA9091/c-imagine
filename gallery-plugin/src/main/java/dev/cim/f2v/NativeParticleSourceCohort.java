package dev.cim.f2v;

import com.google.gson.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;

/** Strict mode7 original-particle source admission and one shared native frame transaction.
 * No independent packet host; raw initial lifetime/program/material bytes immutable.
 * Historical original source evidence can stage dormant maps, never authorize live activation.
 * Only a trusted local source/world/render authority may construct verified source activation facts.
 * Target stock GameTime is NOT original Catnip client clock. Mode7 admits exact source age-zero
 * base-motion, binary-alpha raw source particles only. Unadmitted source classes never become visible. */
public final class NativeParticleSourceCohort {
    private static final long U32=0xffffffffL, MAGIC=0x43494d50L;
    private static final int BANK_END=15800,RANK_END=16120;
    private static final int[] MUTABLE={5,10,15,20,115,120};
    public record Scope(UUID sourceWorld,UUID sourceLifetime,String dimension,String registrySHA256,String resourceSHA256,
                        UUID targetWorld,UUID targetViewer){
        public Scope{Objects.requireNonNull(sourceWorld);Objects.requireNonNull(sourceLifetime);Objects.requireNonNull(targetWorld);
            if(dimension==null||!dimension.matches("[a-z0-9_.-]+:[a-z0-9_./-]+"))throw new IllegalArgumentException("Exact original particle source dimension required");
            digest(registrySHA256);digest(resourceSHA256);}
    }
    public record Pinned(String key,String packSHA1,Scope scope,String sourceGraphSHA256,String dormantMapSHA256,
                         String rankPaletteSHA256,String fixedRankTailSHA256){
        public Pinned{Objects.requireNonNull(scope);if(key==null||key.isBlank()||packSHA1==null||!packSHA1.matches("[0-9a-f]{40}"))throw new IllegalArgumentException("Exact particle render page/pack required");
            for(String s:List.of(sourceGraphSHA256,dormantMapSHA256,rankPaletteSHA256,fixedRankTailSHA256))digest(s);}
    }
    public record AirBounds(int minX,int minY,int minZ,int maxX,int maxY,int maxZ){
        public AirBounds{if(minX>=maxX||minY>=maxY||minZ>=maxZ||maxX-minX>256||maxY-minY>256||maxZ-minZ>256)throw new IllegalArgumentException("Invalid original particle physical world extent");}
    }
    public record LiveSource(UUID sourceClockEpoch,long sourceNativeCommitTick,long sourceAgeZeroTick,String eventCohortSHA256){
        public LiveSource{Objects.requireNonNull(sourceClockEpoch);if(sourceNativeCommitTick<0||sourceAgeZeroTick<0)throw new IllegalArgumentException("Exact native source particle age-zero clock required");digest(eventCohortSHA256);}
    }
    /** These facts must come from the trusted local renderer/source authority, never a remote player,
     * source particle options JSON, historical fixture or arbitrary callback from a source mod. */
    public record ActivationFacts(Pinned pinned,LiveSource liveSource,AirBounds verifiedAirBounds,
                                  long targetClientGameTick,long validUntilTargetClientTick,
                                  String verifiedAirAndCollisionSHA256,String verifiedNativeClockBindingSHA256,
                                  String verifiedOriginalLightmapParitySHA256,String verifiedTargetStockVisibilitySHA256){
        public ActivationFacts{Objects.requireNonNull(pinned);Objects.requireNonNull(liveSource);Objects.requireNonNull(verifiedAirBounds);
            if(targetClientGameTick<0||validUntilTargetClientTick<=targetClientGameTick||validUntilTargetClientTick-targetClientGameTick>65)throw new IllegalArgumentException("Bounded actual target client particle clock needed");
            for(String s:List.of(verifiedAirAndCollisionSHA256,verifiedNativeClockBindingSHA256,verifiedOriginalLightmapParitySHA256,verifiedTargetStockVisibilitySHA256))digest(s);}
    }
    @FunctionalInterface public interface Authority {
        /** Return exact independently verified facts or refuse; no guessed world air, clock or visibility. */
        ActivationFacts verify(Pinned binding,AirBounds nativePhysicalExtent,LiveSource actualOriginalSource);
    }
    public static final class Frame {
        private final Pinned pinned;private final byte[] raw,palette;private final long[] header;private final AirBounds bounds;
        private final LiveSource live;private final List<String> unknownStaticClasses;private final int graphAdmitted;
        private Frame(Pinned p,byte[] raw,byte[] palette,long[] h,AirBounds b,LiveSource live,List<String> unknown,int graphAdmitted){this.pinned=p;this.raw=raw.clone();this.palette=palette.clone();header=h.clone();bounds=b;this.live=live;unknownStaticClasses=List.copyOf(unknown);this.graphAdmitted=graphAdmitted;}
        public Pinned pinned(){return pinned;} public byte[] snapshot(){return raw.clone();} public int[] mutableRanges(){return MUTABLE.clone();}
        public AirBounds airBounds(){return bounds;} public int lifetimes(){return (int)header[2];} public int materials(){return (int)header[16];}
        public int staticLayerUnknownClasses(){return unknownStaticClasses.size();} public List<String> staticLayerUnknownClassNames(){return unknownStaticClasses;} public boolean hasCanonicalLiveSource(){return live!=null;}
    }
    public record Result(int pages,int changedRawBytes,int nativeRectangles,int actualPatchBytes,long targetClientAnchorTick,boolean active){}
    private final String pack;private final Thread owner=Thread.currentThread();private final LinkedHashMap<String,Frame> current=new LinkedHashMap<>();
    private final Map<String,Long> revisions=new HashMap<>();private final Map<String,byte[]> nativeRows=new LinkedHashMap<>();
    private final Map<String,ActivationFacts> activeFacts=new LinkedHashMap<>();private boolean publishing,uncertain,retired;
    public NativeParticleSourceCohort(String pack,List<Frame> frames){
        if(pack==null||!pack.matches("[0-9a-f]{40}")||frames.isEmpty()||frames.size()>16)throw new IllegalArgumentException("Original particle source group extent/pack");
        this.pack=pack;var first=frames.getFirst();int total=0;Set<String> uniqueRaw=new HashSet<>();for(var f:frames){total+=f.lifetimes();if(!uniqueRaw.add(f.pinned.dormantMapSHA256)||f.graphAdmitted!=first.graphAdmitted)throw new IllegalArgumentException("Duplicate/inconsistent original particle graph bank");if(!f.pinned.packSHA1.equals(pack)||!f.pinned.scope.equals(first.pinned.scope)||!f.pinned.sourceGraphSHA256.equals(first.pinned.sourceGraphSHA256)||!Objects.equals(f.live,first.live)||current.putIfAbsent(f.pinned.key,f)!=null)throw new IllegalArgumentException("Mixed original particle source graph, scope, pack or clock");revisions.put(f.pinned.key,0L);nativeRows.put(f.pinned.key,f.snapshot());}
        if(total!=first.graphAdmitted)throw new IllegalArgumentException("Original particle graph/raw bank coverage incohort extent");
    }
    private void live(){if(Thread.currentThread()!=owner||publishing||uncertain||retired)throw new IllegalStateException("Original particle source cohort stale, busy or retired");}
    public boolean active(){live();return !activeFacts.isEmpty();}
    public boolean requiresRetirement(long actualTargetClientTick,Scope actualScope,Map<String,String> actualVerifiedAirDigest){
        live();if(activeFacts.isEmpty())return false;
        for(var e:activeFacts.entrySet()){var v=e.getValue();if(!v.pinned.scope.equals(actualScope)||actualTargetClientTick<v.targetClientGameTick||actualTargetClientTick>=v.validUntilTargetClientTick||!v.verifiedAirAndCollisionSHA256.equals(actualVerifiedAirDigest.get(e.getKey())))return true;}
        return false;
    }
    public NativeSourceFramePlan<Result> prepareActivation(Authority authority){
        live();Objects.requireNonNull(authority);if(!activeFacts.isEmpty())throw new IllegalStateException("Particle lifetime already active");
        var facts=new LinkedHashMap<String,ActivationFacts>();long clock=-1;
        for(var entry:current.entrySet()){var f=entry.getValue();if(f.live==null)throw new IllegalArgumentException("Historical original source particle capture is dormant-only");
            var v=Objects.requireNonNull(authority.verify(f.pinned,f.bounds,f.live),"Actual original particle activation authority unavailable");
            if(!v.pinned.equals(f.pinned)||!v.liveSource.equals(f.live)||!v.verifiedAirBounds.equals(f.bounds)||clock>=0&&clock!=v.targetClientGameTick)
                throw new IllegalArgumentException("Foreign or incoherent actual source particle activation facts");
            clock=v.targetClientGameTick;facts.put(entry.getKey(),v);
        }
        return plan(true,clock,facts);
    }
    /** Retirement is deliberately possible despite lost authority, changed world/collision or expired clock.
     * Caller executes retirement immediately via same leased-page mixed source transaction. No revival. */
    public NativeSourceFramePlan<Result> prepareRetirement(){live();if(activeFacts.isEmpty())throw new IllegalStateException("Original particle cohort not active");return plan(false,activeFacts.values().iterator().next().targetClientGameTick,Map.of());}
    private NativeSourceFramePlan<Result> plan(boolean activate,long clock,Map<String,ActivationFacts> facts){
        List<String> keys=new ArrayList<>();List<Long> prior=new ArrayList<>();List<int[]> coords=new ArrayList<>();List<byte[][]> bytes=new ArrayList<>();Map<String,byte[]> next=new LinkedHashMap<>();int changed=0,rectangles=0,patchBytes=0;
        for(var entry:current.entrySet()){String key=entry.getKey();Frame f=entry.getValue();byte[] before=nativeRows.get(key),after=before.clone();long[] header=f.header.clone();header[1]=activate?7:0;header[3]=Math.floorMod(clock,24000);header[23]=fnv(header,23);for(int i=0;i<24;i++)put(after,5*i,header[i],f.palette);
            BitSet mutableBits=new BitSet(16384);for(int i=0;i<MUTABLE.length;i+=2)mutableBits.set(MUTABLE[i],MUTABLE[i+1]);
            var diff=NativeRenderPageSession.checkedDifference(before,after,mutableBits,-1,-1);changed+=diff.changed();
            var patches=diff.patches();if(patches.isEmpty())throw new IllegalStateException("Particle source frame transition has no native changes");
            int[] xywh=new int[patches.size()*4];byte[][] raw=new byte[patches.size()][];for(int j=0;j<patches.size();j++){var p=patches.get(j);xywh[4*j]=p.x();xywh[4*j+1]=p.y();xywh[4*j+2]=p.width();xywh[4*j+3]=p.height();raw[j]=p.colors();patchBytes+=raw[j].length;}
            keys.add(key);prior.add(revisions.get(key));coords.add(xywh);bytes.add(raw);next.put(key,after);rectangles+=patches.size();
        }
        var result=new Result(keys.size(),changed,rectangles,patchBytes,clock,activate);var plan=new NativeSourceFramePlan<>(pack,keys,prior,coords,bytes,result,
             ()->{for(int i=0;i<keys.size();i++){String k=keys.get(i);nativeRows.put(k,next.get(k));revisions.put(k,prior.get(i)+1);}activeFacts.clear();activeFacts.putAll(facts);if(!activate)retired=true;publishing=false;},
             ()->publishing=false,()->{publishing=false;uncertain=true;});publishing=true;return plan;
    }
    private static boolean mutable(int i){for(int k=0;k<MUTABLE.length;k+=2)if(i>=MUTABLE[k]&&i<MUTABLE[k+1])return true;return false;}
    /** Strict separate particle header ABI. NativeGikRankPaletteTransport CIJ1/GIK1..6 verifier is intentionally unchanged. */
    public static Frame admitDormant(Pinned p,NativeGikRankPaletteTransport.Generation generation,byte[] raw,byte[] canonicalGraph,byte[] layerCatalog){
        Objects.requireNonNull(p);Objects.requireNonNull(generation);if(raw.length!=16384||!hash(raw).equals(p.dormantMapSHA256)||!hash(canonicalGraph).equals(p.sourceGraphSHA256)||
            !generation.rankPaletteSHA256().equals(p.rankPaletteSHA256)||!generation.fixedTailSHA256().equals(p.fixedRankTailSHA256)||!hash(Arrays.copyOfRange(raw,BANK_END,RANK_END)).equals(p.fixedRankTailSHA256))throw new IllegalArgumentException("Original particle exact source graph/native map/rank generation digest mismatch");
        byte[] palette=generation.rankPalette();int[] inverse=new int[256];Arrays.fill(inverse,-1);for(int i=0;i<192;i++)inverse[palette[i]&255]=i;
        for(int i=0;i<BANK_END;i++)if(inverse[raw[i]&255]<0)throw new IllegalArgumentException("Original native particle rank symbol");for(int i=RANK_END;i<16384;i++)if(raw[i]!=palette[0])throw new IllegalArgumentException("Original native particle rank padding");
        var h=words(raw,inverse,0,24);if(h[0]!=MAGIC||h[1]!=0||h[2]<1||h[2]>72||h[3]!=0||h[13]!=128||h[14]!=32||h[15]<128+160*h[2]||h[16]<1||h[16]>8||h[17]<h[15]+15*h[16]||h[18]<h[17]||h[18]>BANK_END||h[22]<1||h[22]>8||h[23]!=fnv(h,23))throw new IllegalArgumentException("Original particle dormant header/record/material extent");
        for(int i=4;i<=6;i++)if(Math.abs((long)(int)h[i])>(i==5?2048:30000000))throw new IllegalArgumentException("Original particle world origin extent");
        for(int i=7;i<=9;i++)if((int)h[i]<-128||(int)h[i+3]>128||(int)h[i]>=(int)h[i+3])throw new IllegalArgumentException("Original native particle air bounds");for(int i=19;i<=21;i++)if(Math.abs((long)(int)h[i])>(i==20?2048:30000000))throw new IllegalArgumentException("Original source particle carrier extent");
        AirBounds bounds=new AirBounds((int)h[4]+(int)h[7],(int)h[5]+(int)h[8],(int)h[6]+(int)h[9],(int)h[4]+(int)h[10],(int)h[5]+(int)h[11],(int)h[6]+(int)h[12]);
        Set<Integer> referencedMaterials=new HashSet<>();for(int k=0;k<h[2];k++){
            var r=words(raw,inverse,128+160*k,32);if(r[31]!=fnv(r,31)||(r[0]!=1&&r[0]!=2)||r[1]>1||r[2]!=0||r[3]<1||r[3]>64||r[29]>=h[16]||r[30]!=0||r[27]!=0x3f800000L)throw new IllegalArgumentException("Unadmitted original particle motion/opacity/record checksum");
            for(int j=4;j<=27;j++)if(!Float.isFinite(Float.intBitsToFloat((int)r[j])))throw new IllegalArgumentException("Nonfinite original particle raw field");
            float friction=Float.intBitsToFloat((int)r[20]),size=Float.intBitsToFloat((int)r[21]),gravity=Float.intBitsToFloat((int)r[19]);if(friction<0||friction>1||size<=0||size>4||Math.abs(gravity)>10)throw new IllegalArgumentException("Unadmitted original particle physical field");
            for(int j=0;j<3;j++){float lo=Float.intBitsToFloat((int)r[13+j]),hi=Float.intBitsToFloat((int)r[16+j]);if(lo>hi||r[1]==1&&(lo<(int)h[7+j]||hi>(int)h[10+j]))throw new IllegalArgumentException("Original particle starting AABB outside certified air bounds");}
            int block=(int)(r[28]&65535),sky=(int)(r[28]>>>16);if(block>240||sky>240||(block&15)!=0||(sky&15)!=0)throw new IllegalArgumentException("Unadmitted native packed particle light");referencedMaterials.add((int)r[29]);
        }
        BitSet pixels=new BitSet(BANK_END);for(int k=0;k<h[16];k++){var m=words(raw,inverse,(int)h[15]+15*k,3);if(m[0]<1||m[0]>128||m[1]<1||m[1]>128||m[2]<h[17]||m[2]+5*m[0]*m[1]>h[18]||!referencedMaterials.contains(k))throw new IllegalArgumentException("Original particle material extent");
            for(int j=0;j<m[0]*m[1];j++){int off=(int)m[2]+5*j;if(pixels.get(off))throw new IllegalArgumentException("Overlapping original particle material words");pixels.set(off,off+5);long color=words(raw,inverse,off,1)[0];long alpha=color>>>24;if(alpha!=0&&alpha!=255)throw new IllegalArgumentException("Original particle alpha requires unsupported translucent ordering");}
        }
        var graph=JsonParser.parseString(new String(canonicalGraph,StandardCharsets.UTF_8)).getAsJsonObject();if(!text(graph,"schema").equals("cim.native-particle-source-graph.v1")||!hash(layerCatalog).equals(text(graph,"sourceLayerCatalogSHA256")))throw new IllegalArgumentException("Unqualified original particle source graph/layer catalog");
        var layer=JsonParser.parseString(new String(layerCatalog,StandardCharsets.UTF_8)).getAsJsonObject();if(!text(layer,"schema").equals("cim.original-particle-layer-capabilities.v1"))throw new IllegalArgumentException("Unknown original particle layer compiler schema");int unknown=layer.get("staticLayerDispatchRefused").getAsInt();if(unknown<0)throw new IllegalArgumentException("Invalid explicit source layer refusals");var unknownClasses=new ArrayList<String>();for(var a:layer.getAsJsonArray("particleClassBindings")){var row=a.getAsJsonObject();if(!row.has("constantSourceLayer")||row.get("constantSourceLayer").isJsonNull())unknownClasses.add(text(row,"class"));}if(unknownClasses.size()!=unknown||new HashSet<>(unknownClasses).size()!=unknown)throw new IllegalArgumentException("Original unknown layer class list differs from explicit refusal count");
        int visible=graph.get("nativeSourceVisibleLifetimeCount").getAsInt();if(visible<h[2])throw new IllegalArgumentException("Original particle source graph lacks observed submitted lifetimes");
        int admitted=0;for(var item:graph.getAsJsonArray("nativeLifetimeGraph")){var row=item.getAsJsonObject();if(row.get("sourceAuthorizedRenderObservation").getAsBoolean()&&text(row,"sourceMotionNode").startsWith("original-inherited-base-tick/move")&&text(row,"sourceGeometryNode").equals("original-native-quarter-sprite camera-facing quad"))admitted++;}
        if(admitted<h[2])throw new IllegalArgumentException("Original source raw lifetime bank exceeds source operation graph");
        LiveSource live=null;
        // Historical source fixture intentionally lacks this authenticated live commit scope. Integration must
        // add this only from original source observer authority, never infer from a raw page or world tick.
        if(graph.has("liveSourceScope")){var g=graph.getAsJsonObject("liveSourceScope");var scope=p.scope;if(!text(g,"sourceWorld").equals(scope.sourceWorld.toString())||!text(g,"sourceLifetime").equals(scope.sourceLifetime.toString())||!text(g,"dimension").equals(scope.dimension)||!text(g,"registrySHA256").equals(scope.registrySHA256)||!text(g,"resourceSHA256").equals(scope.resourceSHA256)||!text(g,"clockDomain").equals("native-particle-age")||g.get("sourceAgeAtAnchor").getAsInt()!=0)throw new IllegalArgumentException("Foreign/unqualified original live particle source identity or clock domain");
            live=new LiveSource(UUID.fromString(text(g,"sourceClockEpoch")),g.get("sourceNativeCommitTick").getAsLong(),g.get("sourceAgeZeroTick").getAsLong(),text(g,"eventCohortSHA256"));}
        return new Frame(p,raw,palette,h,bounds,live,unknownClasses,admitted);
    }
    private static String text(JsonObject o,String key){return o.get(key).getAsString();}
    private static void digest(String s){if(s==null||!s.matches("[0-9a-f]{64}"))throw new IllegalArgumentException("Original particle exact SHA256 required");}
    private static String hash(byte[] b){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}catch(NoSuchAlgorithmException e){throw new AssertionError(e);}}
    private static long[] words(byte[] raw,int[] inverse,int at,int n){if(at<0||n<0||at+5L*n>BANK_END)throw new IllegalArgumentException("Original particle native word extent");long[] a=new long[n];for(int i=0;i<n;i++){for(int k=0;k<5;k++){int v=inverse[raw[at+5*i+k]&255];if(v<0)throw new IllegalArgumentException("Unknown original particle rank symbol");a[i]=a[i]*192+v;}if(a[i]>U32)throw new IllegalArgumentException("Original particle native word overflow");}return a;}
    private static long fnv(long[] a,int n){long h=0x811c9dc5L;for(int i=0;i<n;i++)h=((h^a[i])*0x01000193L)&U32;return h;}
    private static void put(byte[] raw,int at,long v,byte[] palette){if(v<0||v>U32)throw new IllegalArgumentException("Original particle word extent");for(int k=4;k>=0;k--){raw[at+k]=palette[(int)(v%192)];v/=192;}}
}
