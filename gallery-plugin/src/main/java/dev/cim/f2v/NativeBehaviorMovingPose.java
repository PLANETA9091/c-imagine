package dev.cim.f2v;

import com.google.gson.*;
import java.util.*;
import java.nio.charset.StandardCharsets;
import java.security.*;

/** Convert exact native Sable pose receipts to the generic stock-client
 * pose wire, retaining original source tracking clock and plot origin.
 * A native Create affine endpoint is not falsely identified as a Sable
 * quaternion; its typed source lowering remains a separate capability. */
public final class NativeBehaviorMovingPose {
    private NativeBehaviorMovingPose(){}
    public static NativeScenePoseWire.SourcePair root(JsonObject originalSnapshot,JsonObject previousReceipt,JsonObject currentReceipt,
                    long alias,long geometryRevision,String compilerBindingSHA256){
        return root(originalSnapshot,previousReceipt,currentReceipt,alias,geometryRevision,currentReceipt.get("resourceGenerationSHA256").getAsString(),compilerBindingSHA256);
    }
    public static NativeScenePoseWire.SourcePair root(JsonObject originalSnapshot,JsonObject previousReceipt,JsonObject currentReceipt,
                    long alias,long geometryRevision,String authorizedPoseGenerationSHA256,String compilerBindingSHA256){
        if(!"scene-raw-cells".equals(originalSnapshot.get("event").getAsString())
             ||!"scene-transform".equals(currentReceipt.get("event").getAsString())
             ||!"sable".equals(originalSnapshot.get("kind").getAsString())
             ||!"sable".equals(currentReceipt.get("kind").getAsString()))throw new IllegalArgumentException("Unadmitted moving source operation");
        same(originalSnapshot,currentReceipt);
        var previous=pose(currentReceipt.getAsJsonObject("previous"));var current=pose(currentReceipt.getAsJsonObject("current"));
        long tick=currentReceipt.get("trackingTick").getAsLong(),prior=tick;
        if(previousReceipt==null){
            if(!Arrays.equals(previous.nativeBinary64LE(),current.nativeBinary64LE()))throw new IllegalArgumentException("Original previous pose requires actual prior source tracking receipt");
        }else{
            same(previousReceipt,currentReceipt);prior=previousReceipt.get("trackingTick").getAsLong();
            if(tick!=prior+1||!Arrays.equals(previous.nativeBinary64LE(),pose(previousReceipt.getAsJsonObject("current")).nativeBinary64LE()))
                throw new IllegalArgumentException("Original source pose/clock discontinuity");
        }
        var center=originalSnapshot.getAsJsonArray("plotCenter");if(center.size()!=3)throw new IllegalArgumentException("Unknown source plot origin");
        var origin=new NativeScenePoseWire.Vec(center.get(0).getAsInt(),center.get(1).getAsInt(),center.get(2).getAsInt());
        var basis=new NativeScenePoseWire.Basis(UUID.fromString(currentReceipt.get("sceneUUID").getAsString()),null,NativeScenePoseWire.Space.WORLD_ROOT,origin);
        return new NativeScenePoseWire.SourcePair(basis,alias,geometryRevision,prior,tick,
                NativeScenePoseWire.Operation.SOURCE_HEADLESS_PHYSICAL_F32,previous,current,
                authorizedPoseGenerationSHA256,compilerBindingSHA256,digest(currentReceipt.toString()));
    }
    private static void same(JsonObject a,JsonObject b){
        for(String key:List.of("worldUUID","dimension","sourceLifetime","registrySHA256","resourceGenerationSHA256","sceneUUID","kind"))
            if(!a.has(key)||!b.has(key)||!a.get(key).equals(b.get(key)))throw new IllegalArgumentException("Original moving source scope mismatch: "+key);
    }
    private static NativeScenePoseWire.Pose pose(JsonObject p){
        var rotation=p.getAsJsonArray("quaternionXYZWF64");if(rotation.size()!=4)throw new IllegalArgumentException("Invalid raw source quaternion");
        return new NativeScenePoseWire.Pose(vec(p,"positionF64"),new NativeScenePoseWire.Quat(f64(rotation.get(0)),f64(rotation.get(1)),f64(rotation.get(2)),f64(rotation.get(3))),vec(p,"scaleF64"),vec(p,"pivotF64"));
    }
    private static NativeScenePoseWire.Vec vec(JsonObject row,String field){var v=row.getAsJsonArray(field);if(v.size()!=3)throw new IllegalArgumentException("Invalid original scene vector");return new NativeScenePoseWire.Vec(f64(v.get(0)),f64(v.get(1)),f64(v.get(2)));}
    private static double f64(JsonElement e){String s=e.getAsString();if(!s.matches("[0-9a-f]{16}"))throw new IllegalArgumentException("Invalid original binary64 source value");return Double.longBitsToDouble(Long.parseUnsignedLong(s,16));}
    private static String digest(String s){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));}catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}}
}
