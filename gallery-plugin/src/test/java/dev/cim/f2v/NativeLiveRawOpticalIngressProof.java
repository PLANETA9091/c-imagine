package dev.cim.f2v;

import com.google.gson.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.*;

/** Actual read-only original source RPC receipt parser/rebind controls; the
 * independent material/directional arrays here are parser fixtures only and
 * do not authorize any owner rendering or visual lighting parity. */
public final class NativeLiveRawOpticalIngressProof {
    private static String sha(byte[] b)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}
    public static void main(String[] args)throws Exception{
        JsonObject receipt=JsonParser.parseString(Files.readString(Path.of(args[0]))).getAsJsonObject();JsonObject raw=receipt.getAsJsonObject("optical");byte[] exactRaw=raw.toString().getBytes(StandardCharsets.UTF_8);String runtime=raw.get("nativeRegistrySHA256").getAsString();UUID lifetime=UUID.randomUUID();Path registryFile=Path.of(args[1]);var runtimeFingerprint=NativeRenderRegistryFingerprint.fromExport(registryFile);if(!runtime.equals(runtimeFingerprint.runtimeSHA256()))throw new AssertionError("Actual runtime fingerprint");var crosswalk=runtimeFingerprint.crosswalk(registryFile,sha(Files.readAllBytes(registryFile)));var id=new NativeLiveRawNeighborIngress.Identity(UUID.fromString(raw.get("world").getAsString()),raw.get("dimension").getAsString(),lifetime,crosswalk);
        var known=new HashMap<NativeRawNeighborOperation.Position,NativeRawNeighborOperation.Fact>();var all=new HashMap<NativeRawNeighborOperation.Position,NativeRawNeighborOperation.Fact>();
        for(var e:raw.getAsJsonArray("cells")){var row=e.getAsJsonObject();var at=row.getAsJsonArray("pos");var p=new NativeRawNeighborOperation.Position(at.get(0).getAsInt(),at.get(1).getAsInt(),at.get(2).getAsInt());var f=new NativeRawNeighborOperation.Fact(row.get("nativeStateId").getAsInt()+1,null);all.put(p,f);if(row.get("opticalKnown").getAsBoolean())known.put(p,f);}
        var material="fixture-only original material parser control".getBytes(StandardCharsets.UTF_8);var direction="fixture-only original direction parser control".getBytes(StandardCharsets.UTF_8);List<Integer> shades=Collections.nCopies(7,Float.floatToRawIntBits(1));byte[] compound=NativeLiveRawOpticalIngress.compoundReceipt(exactRaw,material,direction);long rev=raw.get("revision").getAsLong(),tick=raw.get("nativeTick").getAsLong();var source=new NativeRawNeighborOperation.SourceTick(lifetime,id.registrySHA256(),rev,tick,sha(compound),known);var result=NativeLiveRawOpticalIngress.admit(id,source,exactRaw,material,direction,shades);if(result.facts().size()!=124||all.size()!=125)throw new AssertionError("Actual original server optical coverage");
        for(var bad:List.of(new NativeRawNeighborOperation.SourceTick(lifetime,id.registrySHA256(),rev,tick,sha(compound),all),new NativeRawNeighborOperation.SourceTick(lifetime,id.registrySHA256(),rev,tick+1,sha(compound),known),new NativeRawNeighborOperation.SourceTick(lifetime,id.registrySHA256(),rev,tick,"0".repeat(64),known))){try{NativeLiveRawOpticalIngress.admit(id,bad,exactRaw,material,direction,shades);throw new AssertionError("Unknown/mixed source optics accepted");}catch(IllegalArgumentException expected){}}
        System.out.printf("PASS %d actual original server-native optical fields admitted under parser-only sidecar controls; missing actual Copycat and two mixed-receipt controls refused; no client lighting/material/activation claim%n",known.size());
    }
}
