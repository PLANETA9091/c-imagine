package dev.cim.f2v;
import java.security.*;
import java.util.*;

/** Retain authoritative raw source fact neighborhoods, apply only original
 * source event deltas, and never infer unloaded/unknown cells as air.
 * Publishing the exact client raw operation frame is the transaction boundary. */
public final class NativeRawNeighborFactCache {
 public record Delta(UUID lifetime,String registrySHA256,long previousRevision,long revision,long nativeTick,String receiptSHA256,
                     Map<NativeRawNeighborOperation.Position,NativeRawNeighborOperation.Fact> changed){
  public Delta{Objects.requireNonNull(lifetime);if(previousRevision<0||revision<=previousRevision||nativeTick<0||nativeTick>0xffffffffL||!registrySHA256.matches("[0-9a-f]{64}")||!receiptSHA256.matches("[0-9a-f]{64}"))throw new IllegalArgumentException("Exact raw event source scope/revision");changed=Map.copyOf(changed);}
 }
 @FunctionalInterface public interface Sink<R>{R publish(NativeRawNeighborOperation.SourceTick tick,byte[] exactReceipt)throws Exception;}
 private final UUID lifetime;private final String registry;private final Thread owner=Thread.currentThread();private final Set<NativeRawNeighborOperation.Position> required;
 private Map<NativeRawNeighborOperation.Position,NativeRawNeighborOperation.Fact> facts;private long revision,nativeTick;private byte[] exactCurrentReceipt;private boolean publishing,uncertain;
 public NativeRawNeighborFactCache(NativeRawNeighborOperation.SourceTick initial,Set<NativeRawNeighborOperation.Position> required,byte[] exactReceipt){
  lifetime=initial.lifetime();registry=initial.registrySHA256();revision=initial.revision();nativeTick=initial.nativeTick();this.required=Set.copyOf(required);
  if(required.isEmpty()||required.size()>256*125||!initial.facts().keySet().containsAll(required)||!sha(exactReceipt).equals(initial.actualContextSHA256()))throw new IllegalArgumentException("Original source initial neighborhood incomplete");
  Map<NativeRawNeighborOperation.Position,NativeRawNeighborOperation.Fact> selected=new HashMap<>();for(var p:required)selected.put(p,initial.facts().get(p));facts=Map.copyOf(selected);exactCurrentReceipt=exactReceipt.clone();
 }
 public <R> R publish(Delta delta,byte[] exactReceipt,Sink<R> sink)throws Exception{
  if(Thread.currentThread()!=owner||publishing||uncertain)throw new IllegalStateException("Original source neighborhood needs exact resync");Objects.requireNonNull(sink);
  if(!lifetime.equals(delta.lifetime)||!registry.equals(delta.registrySHA256)||delta.previousRevision!=revision||delta.nativeTick<nativeTick||!sha(exactReceipt).equals(delta.receiptSHA256)||!required.containsAll(delta.changed.keySet()))throw new IllegalArgumentException("Out-of-scope original source raw event");
  Map<NativeRawNeighborOperation.Position,NativeRawNeighborOperation.Fact> next=new HashMap<>(facts);next.putAll(delta.changed);var tick=new NativeRawNeighborOperation.SourceTick(lifetime,registry,delta.revision,delta.nativeTick,delta.receiptSHA256,next);
  publishing=true;try{R result=sink.publish(tick,exactReceipt.clone());facts=tick.facts();revision=delta.revision;nativeTick=delta.nativeTick;exactCurrentReceipt=exactReceipt.clone();return result;}catch(Exception failure){uncertain=true;throw failure;}finally{publishing=false;}
 }
 public byte[] currentReceipt(){if(Thread.currentThread()!=owner||publishing||uncertain)throw new IllegalStateException("Original source raw cache receipt unavailable");return exactCurrentReceipt.clone();}
 public boolean matchesSource(UUID source,String registrySHA256){if(Thread.currentThread()!=owner||uncertain||publishing)throw new IllegalStateException("Original source raw cache uncertain");return lifetime.equals(source)&&registry.equals(registrySHA256);}
 public boolean coversRequired(Set<NativeRawNeighborOperation.Position> expected){if(Thread.currentThread()!=owner||uncertain||publishing)throw new IllegalStateException("Original source raw cache uncertain");return required.equals(expected);}
 public long revision(){if(uncertain)throw new IllegalStateException("Original source raw cache uncertain");return revision;}
 private static String sha(byte[] b){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}catch(NoSuchAlgorithmException e){throw new AssertionError(e);}}
}
