package dev.cim.f2v;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.plugin.Plugin;

/** Server-native raw optical operands, not source-client lighting parity.
 * Original material/model context and client dimension directional shade
 * must come from the already authenticated original source compiler. */
public final class NativeLiveRawOpticalIngress {
    @FunctionalInterface public interface CertifiedLight {int[] exactPair(NativeRawNeighborOperation.Position position,long sourceRevision);}
    public static final class Prepared {
        private final NativeRawSourceBridge.Prepared original;
        private Prepared(NativeRawSourceBridge.Prepared original){this.original=original;}
        public byte[] read(){return original.read().getBytes(StandardCharsets.UTF_8);}
    }
    private NativeLiveRawOpticalIngress(){}
    /** Snapshot actual gallery source canonical states and explicitly certified
     * original sky/block values. Target Bukkit light is never substituted. */
    public static Prepared prepare(Plugin plugin,NativeLiveRawNeighborIngress.Identity identity,long revision,Set<NativeRawNeighborOperation.Position> sourceContext,CertifiedLight originalLight){
        if(!Bukkit.isPrimaryThread())throw new IllegalStateException("Original source optical snapshot requires owner thread");if(identity.crosswalk()==null)throw new IllegalStateException("Exact source/client registry crosswalk required");
        World world=Bukkit.getWorld(identity.world());if(world==null||!world.getKey().toString().equals(identity.dimension())||sourceContext.isEmpty()||sourceContext.size()>256)throw new IllegalArgumentException("Unbound source optical context");
        var ordered=new ArrayList<>(sourceContext);ordered.sort(Comparator.comparingInt(NativeRawNeighborOperation.Position::x).thenComparingInt(NativeRawNeighborOperation.Position::y).thenComparingInt(NativeRawNeighborOperation.Position::z));int n=ordered.size();int[][] xyz=new int[n][3];String[] states=new String[n];int[] sky=new int[n],light=new int[n];
        for(int i=0;i<n;i++){var p=ordered.get(i);if(p.y()<world.getMinHeight()||p.y()>=world.getMaxHeight()||!world.isChunkLoaded(p.x()>>4,p.z()>>4))throw new IllegalStateException("Unloaded original source optical cell");var block=world.getBlockAt(p.x(),p.y(),p.z());String state=LiveBridge.placedState(plugin,block);if(state==null&&DisplayCarriers.idAt(block)!=null)throw new IllegalStateException("Carrier without original source state");states[i]=state==null?block.getBlockData().getAsString():state;xyz[i]=new int[]{p.x(),p.y(),p.z()};int[] pair=originalLight.exactPair(p,revision);if(pair==null||pair.length!=2||pair[0]<0||pair[0]>15||pair[1]<0||pair[1]>15)throw new IllegalStateException("Original source light unqualified");sky[i]=pair[0];light[i]=pair[1];}
        return new Prepared(NativeRawSourceBridge.prepareOptical(identity.world().toString(),identity.dimension(),revision,xyz,states,sky,light));
    }
    /** Preserve all exact authenticated original source input receipts under
     * one unambiguous length-framed context identity. The caller must bind
     * actual material and directional receipts to the original source scope
     * before constructing the existing authenticated SourceTick. */
    public static byte[] compoundReceipt(byte[] rawOptical,byte[] originalMaterial,byte[] sourceClientDirectional){
        try{var bytes=new ByteArrayOutputStream();try(var out=new DataOutputStream(bytes)){out.writeUTF("cim-original-source-optical-context-v1");for(byte[] x:List.of(rawOptical,originalMaterial,sourceClientDirectional)){if(x.length<1||x.length>16_777_216)throw new IllegalArgumentException("Source receipt extent");out.writeInt(x.length);out.write(x);}}return bytes.toByteArray();}catch(IOException impossible){throw new AssertionError(impossible);}
    }
    /** Check actual native state IDs and source tick against the exact material
     * compiler receipt. Accept only complete server-native optical cells, with
     * certified original sky/block values and independent source-client shade. */
    public static NativeRawOpticalSidebandOperation.Tick admit(NativeLiveRawNeighborIngress.Identity identity,NativeRawNeighborOperation.SourceTick originalState,byte[] rawOptical,byte[] originalMaterial,byte[] sourceClientDirectional,List<Integer> independentlyCertifiedDirectionShade){
        byte[] receipt=compoundReceipt(rawOptical,originalMaterial,sourceClientDirectional);String sha=sha(receipt);if(!sha.equals(originalState.actualContextSHA256())||!identity.lifetime().equals(originalState.lifetime())||!identity.registrySHA256().equals(originalState.registrySHA256()))throw new IllegalArgumentException("Mixed original source optical/material context");
        var j=JsonParser.parseString(new String(rawOptical,StandardCharsets.UTF_8)).getAsJsonObject();if(!"cim-native-source-raw-delta-v1".equals(j.get("schema").getAsString())||!identity.world().toString().equals(j.get("world").getAsString())||!identity.dimension().equals(j.get("dimension").getAsString())||j.get("revision").getAsLong()!=originalState.revision()||j.get("nativeTick").getAsLong()!=originalState.nativeTick()||!identity.runtimeRegistrySHA256().equals(j.get("nativeRegistrySHA256").getAsString())||j.get("originalRegistryCount").getAsInt()!=identity.registryCount()||!"caller-certified-original-revision".equals(j.get("lightAuthority").getAsString())||!"server-native-original-strict-supplied-context".equals(j.get("opticalAuthority").getAsString())||!"unavailable-source-client-directional-context-required".equals(j.get("directionShadeAuthority").getAsString()))throw new IllegalArgumentException("Unqualified original source optical scope");
        Map<NativeRawNeighborOperation.Position,NativeRawOpticalSidebandOperation.Fact> facts=new HashMap<>();var seen=new HashSet<NativeRawNeighborOperation.Position>();var sourceRows=j.getAsJsonArray("cells");if(sourceRows.size()!=j.get("sourceCellCount").getAsInt()||sourceRows.size()>256)throw new IllegalArgumentException("Source optical row extent");
        for(var item:sourceRows){var row=item.getAsJsonObject();var at=row.getAsJsonArray("pos");if(at.size()!=3)throw new IllegalArgumentException("Source optical position");var pos=new NativeRawNeighborOperation.Position(at.get(0).getAsInt(),at.get(1).getAsInt(),at.get(2).getAsInt());if(!seen.add(pos))throw new IllegalArgumentException("Duplicate source optical position");var state=originalState.facts().get(pos);if(state==null)continue;if(!row.get("known").getAsBoolean()||!row.get("opticalKnown").getAsBoolean())throw new IllegalArgumentException("Original source optical cell unavailable");var f=row.getAsJsonObject("optical");int runtimeId=f.get("nativeStatePlusOne").getAsInt(),sky=f.get("sky").getAsInt(),light=f.get("block").getAsInt();if(runtimeId!=row.get("nativeStateId").getAsInt()+1||runtimeId>identity.registryCount()||sky!=row.get("sky").getAsInt()||light!=row.get("block").getAsInt())throw new IllegalArgumentException("Mixed original source raw state/light cell");int id=identity.compilerNativeId(runtimeId-1,row.get("state").getAsString())+1;if(id!=state.nativeStatePlusOne())throw new IllegalArgumentException("Original source runtime/compiler state crosswalk mismatch");facts.put(pos,new NativeRawOpticalSidebandOperation.Fact(id,sky,light,f.get("shadeBrightnessBits").getAsInt(),f.get("lightBlock").getAsInt(),f.get("lightEmission").getAsInt(),f.get("flags").getAsInt()));}
        if(!facts.keySet().equals(originalState.facts().keySet()))throw new IllegalArgumentException("Incomplete original exact source optical closure");return new NativeRawOpticalSidebandOperation.Tick(identity.lifetime(),identity.registrySHA256(),originalState.revision(),originalState.nativeTick(),sha,facts,independentlyCertifiedDirectionShade);
    }
    private static String sha(byte[] b){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}catch(NoSuchAlgorithmException e){throw new AssertionError(e);}}
}
