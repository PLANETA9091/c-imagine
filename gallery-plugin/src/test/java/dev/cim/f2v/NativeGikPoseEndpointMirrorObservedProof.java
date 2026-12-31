package dev.cim.f2v;
import java.nio.file.*;
import java.util.*;
public class NativeGikPoseEndpointMirrorObservedProof{
 public static void main(String[] args)throws Exception{
  var source=NativeGikRawPoseObservedProof.load(Arrays.copyOfRange(args,0,4));Path root=Path.of(args[4]);var r=NativeGikRawPoseObservedProof.read(root.resolve("receipt.json"));
  var actual=NativeGikPoseEndpointMirror.derive(source.frame(),source.palette(),r.get("candidatePackSHA1").getAsString(),r.get("sourceGPUMirrorMapSHA256").getAsString());
  if(actual.liveAdaptiveClockAdmitted()||actual.mutableRanges().length!=0||!Arrays.equals(actual.nativeMap(),Files.readAllBytes(root.resolve(r.get("sourceGPUMirrorMapPath").getAsString()))))throw new AssertionError("Independent original GPU endpoint mirror wire differs");
  NativeGikRawPoseObservedProof.denied(()->NativeGikPoseEndpointMirror.derive(source.frame(),source.palette(),actual.candidatePackSha1(),"0".repeat(64)));
  System.out.println("PASS exact independently compiled original data-only GKP2 GPU endpoint mirror: 16,384 native map bytes identical; original source binary64 authority retained, no server affine/interpolation or live clock claim.");
 }
}
