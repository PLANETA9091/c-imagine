package dev.cim.f2v;

import com.google.gson.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;

/** Admit actual original source-client raw optical inputs captured from native
 * BlockAndTintGetter, regardless of block/mod/model class. These are source
 * facts, not a server-rendered visual or a manually selected mod renderer.
 * Unknown cells, conflicting overlaps and mixed native frames fail closed. */
public final class NativeObservedOpticalContextIngress {
    private static final String SCHEMA="cim.native-multi-root-original-context.v1";
    private static final List<String> RECIPE_WORDS=List.of("skyDarken","skyFlashTicks","dimensionAmbient","forceBrightMap","blockFlicker","darknessOption","darknessGammaRaw","darknessPulseBeforeOption","hasNightVision","nightVisionScale","waterVision","conduitPower","worldDarken","gamma","nativeJomlFma","nativeDimensionHookNoop");
    public record Expected(UUID sourceLifetime,String sourceRegistrySHA256,long revision,long nativeTick,Set<NativeRawNeighborOperation.Position> roots,String sourceScreenshotSHA256){
        public Expected {Objects.requireNonNull(sourceLifetime);digest(sourceRegistrySHA256);digest(sourceScreenshotSHA256);roots=Set.copyOf(roots);if(revision<0||nativeTick<0||nativeTick>0xffffffffL||roots.isEmpty()||roots.size()>256)throw new IllegalArgumentException("Unbound original optical frame");}
    }
    private NativeObservedOpticalContextIngress(){}
    private static void digest(String s){if(s==null||!s.matches("[0-9a-f]{64}"))throw new IllegalArgumentException("Exact original source digest required");}
    private static String sha(byte[] b){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}catch(NoSuchAlgorithmException e){throw new AssertionError(e);}}
    private static NativeRawNeighborOperation.Position pos(JsonArray x){if(x.size()!=3)throw new IllegalArgumentException("Original source cell xyz");return new NativeRawNeighborOperation.Position(x.get(0).getAsInt(),x.get(1).getAsInt(),x.get(2).getAsInt());}
    private static JsonObject frame(Expected e,NativeRawNeighborOperation.SourceTick state,byte[] nativeReceipt){
        if(nativeReceipt.length<1||nativeReceipt.length>32_000_000||!sha(nativeReceipt).equals(state.actualContextSHA256())||!e.sourceLifetime.equals(state.lifetime())||!e.sourceRegistrySHA256.equals(state.registrySHA256())||e.revision!=state.revision()||e.nativeTick!=state.nativeTick())throw new IllegalArgumentException("Unqualified original source optical receipt");
        var j=JsonParser.parseString(new String(nativeReceipt,StandardCharsets.UTF_8)).getAsJsonObject();if(!SCHEMA.equals(j.get("schema").getAsString())||!e.sourceLifetime.toString().equals(j.get("sourceFixtureLifetime").getAsString())||!e.sourceRegistrySHA256.equals(j.get("sourceRegistrySha256").getAsString())||e.revision!=j.get("sourceCaptureRevision").getAsLong()||e.nativeTick!=j.get("tick").getAsLong()||e.nativeTick!=j.get("sourceEpoch").getAsLong()||!j.get("sourceSameRenderFrame").getAsBoolean()||!e.sourceScreenshotSHA256.equals(j.get("sourceScreenshotSha256").getAsString()))throw new IllegalArgumentException("Mixed original source native optical frame");return j;
    }
    public static NativeRawOpticalSidebandOperation.Tick admit(Expected expected,NativeRawNeighborOperation.SourceTick state,byte[] nativeReceipt){
        var j=frame(expected,state,nativeReceipt);Map<NativeRawNeighborOperation.Position,Integer> nativeStates=new HashMap<>();Map<NativeRawNeighborOperation.Position,String> nativeNames=new HashMap<>();
        for(var elem:j.getAsJsonArray("cells")){var row=elem.getAsJsonObject();var p=pos(row.getAsJsonArray("pos"));int wireId=row.get("wireNativeId").getAsInt();String canonical=row.get("id").getAsString();var q=state.facts().get(p);if(wireId<0||wireId>=131071||canonical.isBlank()||q==null||q.nativeStatePlusOne()!=wireId+1||nativeStates.putIfAbsent(p,wireId+1)!=null)throw new IllegalArgumentException("Source raw state mismatch/duplicate");nativeNames.put(p,canonical);}
        if(!nativeStates.keySet().equals(state.facts().keySet())||nativeStates.size()>256*125)throw new IllegalArgumentException("Incomplete original source state closure");
        Map<NativeRawNeighborOperation.Position,NativeRawOpticalSidebandOperation.Fact> optical=new HashMap<>();Set<NativeRawNeighborOperation.Position> roots=new HashSet<>();
        for(var elem:j.getAsJsonArray("samples")){
            var sample=elem.getAsJsonObject();var root=pos(sample.getAsJsonArray("sourcePosition"));if(!expected.roots.contains(root)||!roots.add(root)||nativeStates.getOrDefault(root,0)!=sample.get("sourceNativeId").getAsInt()+1||!nativeNames.get(root).equals(sample.get("sourceState").getAsString())||!sample.get("geometryComplete").getAsBoolean())throw new IllegalArgumentException("Unqualified original source optical root");
            Set<NativeRawNeighborOperation.Position> offsets=new HashSet<>();
            for(var cell0:sample.getAsJsonArray("sourceOpticalContext")){
                var cell=cell0.getAsJsonObject();var offset=pos(cell.getAsJsonArray("offset"));if(Math.abs(offset.x())>2||Math.abs(offset.y())>2||Math.abs(offset.z())>2||!offsets.add(offset))throw new IllegalArgumentException("Original optical halo offset/duplicate");
                var at=new NativeRawNeighborOperation.Position(Math.addExact(root.x(),offset.x()),Math.addExact(root.y(),offset.y()),Math.addExact(root.z(),offset.z()));var raw=cell.getAsJsonObject("facts");int id=raw.get("nativeStatePlusOne").getAsInt();if(nativeStates.getOrDefault(at,0)!=id)throw new IllegalArgumentException("Mixed original optical/native state ID");
                var fact=new NativeRawOpticalSidebandOperation.Fact(id,raw.get("sky").getAsInt(),raw.get("block").getAsInt(),raw.get("shadeBrightnessBits").getAsInt(),raw.get("lightBlock").getAsInt(),raw.get("lightEmission").getAsInt(),raw.get("flags").getAsInt());var prior=optical.putIfAbsent(at,fact);if(prior!=null&&!prior.equals(fact))throw new IllegalArgumentException("Conflicting original source optical overlaps");
            }if(offsets.size()!=125)throw new IllegalArgumentException("Incomplete original 5x5x5 optical halo");
        }
        if(!roots.equals(expected.roots)||!optical.keySet().equals(nativeStates.keySet()))throw new IllegalArgumentException("Original source optical closure differs from state/roots");
        var direction=j.getAsJsonObject("sourceDimensionShade");var shaded=direction.getAsJsonArray("shadedF32Bits");var unshaded=direction.getAsJsonArray("unshadedF32Bits");if(shaded.size()!=6||unshaded.size()!=6)throw new IllegalArgumentException("Original client dimension shade extent");var words=new ArrayList<Integer>();for(var x:shaded)words.add(x.getAsInt());int us=unshaded.get(0).getAsInt();for(var x:unshaded)if(x.getAsInt()!=us)throw new IllegalArgumentException("Unsupported original direction-dependent unshaded light");words.add(us);return new NativeRawOpticalSidebandOperation.Tick(state.lifetime(),state.registrySHA256(),state.revision(),state.nativeTick(),state.actualContextSHA256(),optical,words);
    }
    /** Optional source-era native recipe from the same raw observation, only
     * with the independently certified native palette equality receipt. The
     * palette itself never becomes renderer output. */
    public static NativeRawSourceRecipeOperation.RecipeTick recipe(Expected expected,NativeRawNeighborOperation.SourceTick state,byte[] nativeReceipt,JsonObject independent){
        var j=frame(expected,state,nativeReceipt);var witness=j.getAsJsonObject("sourceLightmapRecipeInput");if(witness==null||!witness.get("sourceNativeUpdateRecipeReadOnly").getAsBoolean()||witness.get("sourceEpoch").getAsLong()!=expected.nativeTick||!state.actualContextSHA256().equals(independent.get("sourceContextSHA256").getAsString())||independent.get("sourceEpoch").getAsLong()!=expected.nativeTick||independent.get("sourceNativeUpdateSerial").getAsLong()!=witness.get("sourceNativeLightUpdateSerial").getAsLong()||independent.get("sourceNativePaletteTexelsExact").getAsInt()!=256||independent.get("sourcePalettePixelsTransported").getAsBoolean())throw new IllegalArgumentException("Original source recipe not independently qualified");
        var sourceWords=new ArrayList<Integer>();var qualified=independent.getAsJsonArray("rawRecipeWords");if(qualified.size()!=RECIPE_WORDS.size())throw new IllegalArgumentException("Original source recipe word extent");for(int i=0;i<RECIPE_WORDS.size();i++){var field=witness.get(RECIPE_WORDS.get(i)).getAsJsonPrimitive();int exact=field.isBoolean()?(field.getAsBoolean()?1:0):(int)field.getAsLong();if(exact!=(int)qualified.get(i).getAsLong())throw new IllegalArgumentException("Mixed original source recipe inputs");sourceWords.add(exact);}
        String update=witness.get("sourceNativeUpdatePaletteRGBAHash").getAsString(),actual=witness.get("sourceNativeFramePaletteRGBAHash").getAsString(),computed=independent.get("sourceComputedPaletteRGBAHash").getAsString();if(!actual.equals(independent.get("sourcePaletteRGBAHash").getAsString())||!update.equals(actual)||!computed.equals(actual))throw new IllegalArgumentException("Original source native light recipe palettes differ");return new NativeRawSourceRecipeOperation.RecipeTick(state.lifetime(),state.registrySHA256(),state.revision(),state.nativeTick(),state.actualContextSHA256(),witness.get("sourceNativeLightUpdateSerial").getAsLong(),sourceWords,update,actual,computed);
    }
}
