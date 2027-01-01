package dev.cim.f2v;
import com.google.gson.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;

/** Parser and transactional callback controls only; no simulated native result. */
public final class NativeLiveRawNeighborIngressProof {
 static String sha(byte[] b)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}
 static void refuse(Runnable r){try{r.run();throw new AssertionError("Accepted foreign/unqualified source");}catch(IllegalArgumentException expected){}}
 public static void main(String[] args)throws Exception{
  var p=new NativeRawNeighborOperation.Position(12,65,-10);var world=UUID.randomUUID();var life=UUID.randomUUID();String registry="1".repeat(64);var id=new NativeLiveRawNeighborIngress.Identity(world,"minecraft:overworld",life,registry,77600);
  JsonObject j=new JsonObject();j.addProperty("schema","cim-native-source-raw-delta-v1");j.addProperty("world",world.toString());j.addProperty("dimension","minecraft:overworld");j.addProperty("revision",12);j.addProperty("nativeTick",99);j.addProperty("originalRegistryCount",77600);j.addProperty("nativeRegistrySHA256",registry);j.addProperty("completeStates",true);j.addProperty("knownStateCount",1);j.addProperty("sourceCellCount",1);j.addProperty("lightAuthority","unavailable");j.addProperty("knownLightPairCount",0);j.addProperty("needsNativeContextCount",0);
  JsonObject c=new JsonObject();JsonArray xyz=new JsonArray();xyz.add(p.x());xyz.add(p.y());xyz.add(p.z());c.add("pos",xyz);c.addProperty("known",true);c.addProperty("state","minecraft:stone");c.addProperty("nativeStateId",4);c.addProperty("stateAuthority","caller-raw-state-exact-original-registry");c.addProperty("needsNativeContext",false);c.addProperty("hasBlockEntity",false);c.addProperty("hasDynamicLightEmission",false);c.add("sky",JsonNull.INSTANCE);c.add("block",JsonNull.INSTANCE);var cells=new JsonArray();cells.add(c);j.add("cells",cells);
  var expected=Set.of(p);var receipt=NativeLiveRawNeighborIngress.decodeStaticReply(id,11,12,99,expected,j.toString());if(!receipt.delta().changed().get(p).equals(new NativeRawNeighborOperation.Fact(5,null))||!sha(receipt.exactSourceReceipt()).equals(receipt.delta().receiptSHA256()))throw new AssertionError("Raw registry identity mismatch");
  byte[] first="initial admission".getBytes(StandardCharsets.UTF_8);var initial=new NativeRawNeighborOperation.SourceTick(life,registry,11,97,sha(first),Map.of(p,new NativeRawNeighborOperation.Fact(4,null)));var cache=new NativeRawNeighborFactCache(initial,expected,first);
  int result=NativeLiveRawNeighborIngress.publishStatic(cache,receipt,(tick,raw)->{if(tick.revision()!=12||!tick.facts().get(p).equals(new NativeRawNeighborOperation.Fact(5,null))||!Arrays.equals(raw,receipt.exactSourceReceipt()))throw new AssertionError("Source cache ingress mismatch");return 9;});if(result!=9||cache.revision()!=12)throw new AssertionError("Transactional source cache did not advance");
  for(String field:List.of("hasBlockEntity","hasDynamicLightEmission","needsNativeContext")){c.addProperty(field,true);refuse(()->NativeLiveRawNeighborIngress.decodeStaticReply(id,11,12,99,expected,j.toString()));c.addProperty(field,false);}
  c.addProperty("nativeStateId",77600);refuse(()->NativeLiveRawNeighborIngress.decodeStaticReply(id,11,12,99,expected,j.toString()));c.addProperty("nativeStateId",4);
  c.addProperty("sky",15);refuse(()->NativeLiveRawNeighborIngress.decodeStaticReply(id,11,12,99,expected,j.toString()));c.add("sky",JsonNull.INSTANCE);
  j.addProperty("world",UUID.randomUUID().toString());refuse(()->NativeLiveRawNeighborIngress.decodeStaticReply(id,11,12,99,expected,j.toString()));j.addProperty("world",world.toString());
  refuse(()->NativeLiveRawNeighborIngress.decodeStaticReply(id,11,13,99,expected,j.toString()));refuse(()->NativeLiveRawNeighborIngress.decodeStaticReply(id,11,12,99,Set.of(new NativeRawNeighborOperation.Position(12,65,-11)),j.toString()));
  refuse(()->NativeLiveRawNeighborIngress.decodeStaticReply(id,11,12,98,expected,j.toString()));
  j.addProperty("nativeRegistrySHA256","2".repeat(64));refuse(()->NativeLiveRawNeighborIngress.decodeStaticReply(id,11,12,99,expected,j.toString()));
  System.out.println("PASS exact raw registry parser, transactional cache handoff, 10 static source refusal controls; schema fixtures only, no live RPC or dynamic/material/optical parity claim");
 }
}
