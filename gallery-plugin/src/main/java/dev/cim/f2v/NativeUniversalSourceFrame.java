package dev.cim.f2v;
import java.security.*;
import java.util.*;

/** Complete original source render frame across independent operation
 * adapters, one atomic native transport. No mods/screen/entity types or
 * guessed shared clock. A caller must bind actual original source frame
 * receipts before constructing a plan; this coordinator checks identity,
 * resource generation, required leases and monotonic source sequence. */
public final class NativeUniversalSourceFrame {
 public record Scope(UUID sourceLifetime,String nativeRegistrySHA256,String nativeResourceGenerationSHA256,String packSHA1,UUID targetWorld,UUID targetViewer){
  public Scope{Objects.requireNonNull(sourceLifetime);Objects.requireNonNull(targetWorld);Objects.requireNonNull(targetViewer);digest(nativeRegistrySHA256);digest(nativeResourceGenerationSHA256);if(packSHA1==null||!packSHA1.matches("[0-9a-f]{40}"))throw new IllegalArgumentException("Exact native source renderer pack");}
 }
 public record Frame(Scope scope,long sequence,long originalLocalTick,int originalPartialF32Bits,String originalFrameAuthoritySHA256){
  public Frame{Objects.requireNonNull(scope);digest(originalFrameAuthoritySHA256);float p=Float.intBitsToFloat(originalPartialF32Bits);if(sequence<0||originalLocalTick<0||!Float.isFinite(p)||p<0f||p>1f)throw new IllegalArgumentException("Exact original source local frame clock");}
 }
 public record Operation(Frame frame,String group,String originalOperationReceiptSHA256,byte[] originalOperationReceipt,NativeSourceFramePlan<?> nativePlan){
  public Operation{Objects.requireNonNull(frame);Objects.requireNonNull(nativePlan);digest(originalOperationReceiptSHA256);if(group==null||group.isBlank()||originalOperationReceipt==null||originalOperationReceipt.length==0||originalOperationReceipt.length>32_000_000||!sha(originalOperationReceipt).equals(originalOperationReceiptSHA256))throw new IllegalArgumentException("Unqualified original operation receipt");originalOperationReceipt=originalOperationReceipt.clone();}
  @Override public byte[] originalOperationReceipt(){return originalOperationReceipt.clone();}
 }
 @FunctionalInterface public interface Sink{void publish(Map<String,NativeSourceFramePlan<?>> plans)throws Exception;}
 private final Scope scope;private final Map<String,Set<String>> expected;private final Thread owner=Thread.currentThread();private long sequence=-1,originalLocalTick=-1;private boolean publishing,uncertain;
 public NativeUniversalSourceFrame(Scope scope,Map<String,Set<String>> requiredGroups){
  this.scope=Objects.requireNonNull(scope);if(requiredGroups.isEmpty()||requiredGroups.size()>256)throw new IllegalArgumentException("Empty original source frame leases");Map<String,Set<String>> groups=new LinkedHashMap<>();Set<String> pages=new HashSet<>();
  for(var e:requiredGroups.entrySet()){Set<String> keys=Set.copyOf(e.getValue());if(e.getKey().isBlank()||keys.isEmpty()||keys.stream().anyMatch(k->k.isBlank()||!pages.add(k)))throw new IllegalArgumentException("Overlapping source frame lease");groups.put(e.getKey(),keys);}
  expected=Collections.unmodifiableMap(groups);
 }
 public long committedSequence(){if(uncertain)throw new IllegalStateException("Original source frame needs resync");return sequence;}
 public void publish(Frame frame,byte[] originalFrameAuthority,List<Operation> operations,Sink sink)throws Exception{
  if(Thread.currentThread()!=owner||publishing||uncertain)throw new IllegalStateException("Original source frame needs resync");
  Map<String,NativeSourceFramePlan<?>> plans=new LinkedHashMap<>();boolean sent=false;
  try{
   Objects.requireNonNull(sink);
   if(!scope.equals(frame.scope)||frame.sequence<=sequence||frame.originalLocalTick<originalLocalTick||originalFrameAuthority.length==0||originalFrameAuthority.length>32_000_000||!sha(originalFrameAuthority).equals(frame.originalFrameAuthoritySHA256)||operations.size()!=expected.size())throw new IllegalArgumentException("Foreign or incomplete original source frame authority");
   for(var op:operations){
    var keys=expected.get(op.group);if(keys==null||!frame.equals(op.frame)||!scope.packSHA1.equals(op.nativePlan.packSha1())||!keys.equals(op.nativePlan.pageKeys())||plans.putIfAbsent(op.group,op.nativePlan)!=null)throw new IllegalArgumentException("Mixed original source frame clock/resource leases");
   }
   if(!plans.keySet().equals(expected.keySet()))throw new IllegalArgumentException("Missing original source operation group");
   publishing=true;sent=true;sink.publish(Collections.unmodifiableMap(plans));sequence=frame.sequence;originalLocalTick=frame.originalLocalTick;
  }catch(Exception|Error failure){
   if(sent)uncertain=true;
   else for(var op:operations)try{op.nativePlan.abandon();}catch(IllegalStateException alreadyClosed){}
   throw failure;
  }finally{publishing=false;}
 }
 private static boolean digestValue(String s){return s!=null&&s.matches("[0-9a-f]{64}");}private static void digest(String s){if(!digestValue(s))throw new IllegalArgumentException("Exact original source digest");}
 private static String sha(byte[] b){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}catch(NoSuchAlgorithmException e){throw new AssertionError(e);}}
}
