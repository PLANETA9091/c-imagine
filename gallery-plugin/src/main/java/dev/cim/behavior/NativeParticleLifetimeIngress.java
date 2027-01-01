package dev.cim.behavior;

import com.google.gson.*;
import dev.cim.behavior.transport.PrivateParticleWireTransport;
import java.util.*;

/** Exact private source event/attempt/lifetime receipt connector. The result is a
 * source-candidate only, NOT a NativeParticleSourceCohort.LiveSource. Local source
 * witness authenticity and same-connection binding must be established separately.
 * Never turn historic fixtures, opaque constructor RNG or positional submission
 * into trusted native mode7 activation facts. */
public final class NativeParticleLifetimeIngress {
 public interface OriginalClientBinding {
  /** Trusted source fixture orchestrator: verify actual peer channel/session,
   * private process receipt and source registry/resource/lifetime scope. An event
   * digest or viewer UUID alone is expressly insufficient. */
  boolean independentlyVerifiedExactConnection(PrivateParticleWireTransport.Identity serverScope,String sourceClientConnectionId);
 }
 public record SourceCandidate(NativeParticleEventIngress.Fact source,long clientEventId,int attemptOrdinal,long lifetimeId,long clientAgeZeroObservedGameTime,
                               String providerClass,String providerSHA256,String particleClass,String particleSHA256,JsonObject exactRawInitialState,
                               long firstNativePositionObservedGameTime,int firstNativePositionObservedAge,String exactSourceCandidateSHA256){
  public SourceCandidate{exactRawInitialState=exactRawInitialState.deepCopy();}
  @Override public JsonObject exactRawInitialState(){return exactRawInitialState.deepCopy();}
  public boolean liveRenderAuthorityAdmitted(){return false;}
  public void requireLiveRenderAuthority(){throw new IllegalStateException("Native source client initial RNG/provider state completeness, original clock binding, full mesh/framebuffer visibility and certified physical/light/target facts missing; no mode7 activation");}
 }
 private NativeParticleLifetimeIngress(){}
 public static SourceCandidate join(NativeParticleEventIngress.Batch authenticatedServerBatch,OriginalClientBinding binding,JsonObject exactAttempt,JsonObject providerReturn,JsonObject firstSubmission){
  Objects.requireNonNull(authenticatedServerBatch);Objects.requireNonNull(binding);
  need(text(exactAttempt,"kind").equals("actualOriginalDecodedParticleAttempt")&&text(providerReturn,"kind").equals("actualOriginalNativeProviderReturn")&&text(firstSubmission,"kind").equals("actualOriginalFirstNativePositionSubmission"),"Missing fresh source-native lifetime receipts");
  var scope=authenticatedServerBatch.identity();String conn=text(exactAttempt,"actualSourceClientConnectionId");need(conn.length()>0&&conn.length()<256&&binding.independentlyVerifiedExactConnection(scope,conn),"Source original channel/receipt not independently bound");
  long ordinal=positive(exactAttempt,"sourceClientChannelOrdinal"),eventId=positive(exactAttempt,"actualOriginalClientEventId");int attempt=Math.toIntExact(positive(exactAttempt,"actualSourceAttemptOrdinal"));String prefix=sha(exactAttempt,"sourceClientChannelParticlePrefixSHA256"),digest=sha(exactAttempt,"actualOriginalInboundWireSHA256");
  long type=exactAttempt.get("sourceNativeParticleTypeId").getAsLong();need(type>=0&&type<=Integer.MAX_VALUE,"Invalid native source registry ID");
  for(var row:List.of(exactAttempt,providerReturn,firstSubmission)){
   need(text(row,"actualSourceClientConnectionId").equals(conn)&&text(row,"sourceClientViewerUUID").equals(scope.viewer().toString())&&text(row,"sourceDimension").equals(scope.dimension())&&positive(row,"sourceClientChannelOrdinal")==ordinal&&positive(row,"actualOriginalClientEventId")==eventId&&positive(row,"actualSourceAttemptOrdinal")==attempt&&row.get("sourceNativeParticleTypeId").getAsLong()==type&&sha(row,"sourceClientChannelParticlePrefixSHA256").equals(prefix)&&sha(row,"actualOriginalInboundWireSHA256").equals(digest),"Mixed original client event/lifetime/scope");
   need(!row.get("serverEventJoinAuthenticated").getAsBoolean(),"Untrusted client asserted joined event");}
  NativeParticleEventIngress.Fact source=null;
  for(var f:authenticatedServerBatch.facts()){var p=f.connectionPrefix();if(p.isPresent()&&p.get().ordinal()==ordinal){need(source==null,"Duplicate original native channel ordinal");source=f;}}
  need(source!=null,"Missing original native server connection transcript event");need(source.connectionPrefix().orElseThrow().sha256().equals(prefix)&&source.wire().wireSHA256().equals(digest)&&source.header().nativeTypeId()==type,"Original source/client wire transcript mismatch");
  int actualAttempts=source.header().count()==0?1:source.header().count();need(attempt<=actualAttempts,"Original source client attempt exceeds original packet count");
  // Original packet bytes are present on attempt ordinal one. Other attempts of the
  // same event have the same trusted wire digest/prefix but no duplicate raw payload.
  if(attempt==1){byte[] original=HexFormat.of().parseHex(text(exactAttempt,"originalEventPacketWireHex"));need(Arrays.equals(original,source.wire().nativeWire()),"Exact source/client packet bytes mismatch");}
  need(!providerReturn.get("originalNativeProviderReturnedNull").getAsBoolean()&&providerReturn.get("actualProviderReturnNativeAge").getAsInt()==0&&providerReturn.get("observedAgeZeroAtProviderReturn").getAsBoolean(),"Original provider did not return observed age-zero particle");
  long life=positive(providerReturn,"actualNativeLifetimeId");need(positive(firstSubmission,"actualNativeLifetimeId")==life&&positive(firstSubmission,"actualNativeSuccessfulPositionCalls")>0,"Original first native position lifetime mismatch");
  long birth=providerReturn.get("sourceClientGameTime").getAsLong(),draw=firstSubmission.get("sourceClientGameTime").getAsLong(),attemptTick=exactAttempt.get("sourceClientGameTime").getAsLong();int age=firstSubmission.get("actualNativeRenderAge").getAsInt();need(attemptTick>=0&&birth>=attemptTick&&draw>=birth&&age>=0,"Original native client observation order");
  // Client game time is observed, not mapped to source commit tick or target GameTime.
  need(!providerReturn.get("originalConstructorRngInitialSeedKnown").getAsBoolean()&&!firstSubmission.get("completeNativeMeshVisibilityProven").getAsBoolean()&&!firstSubmission.get("liveRenderAuthority").getAsBoolean(),"Unqualified source-client RNG/visibility claim");
  JsonObject raw=providerReturn.getAsJsonObject("actualProviderReturnRawFields");need(raw!=null&&!raw.isEmpty()&&raw.size()<=1024,"No actual original typed provider raw state");
  String provider=text(providerReturn,"actualProviderClass"),particle=text(providerReturn,"actualParticleClass");need(provider.length()>0&&particle.length()>0&&provider.length()<1024&&particle.length()<1024,"Invalid original source class identity");
  String evidence=NativeParticleWireFact.hash((source.wire().wireSHA256()+"\n"+source.connectionPrefix().orElseThrow().sha256()+"\n"+exactAttempt+"\n"+providerReturn+"\n"+firstSubmission).getBytes(java.nio.charset.StandardCharsets.UTF_8));
  return new SourceCandidate(source,eventId,attempt,life,birth,provider,sha(providerReturn,"actualProviderClassSHA256"),particle,sha(providerReturn,"actualParticleClassSHA256"),raw,draw,age,evidence);
 }
 private static void need(boolean b,String m){if(!b)throw new IllegalArgumentException(m);}
 private static String text(JsonObject row,String name){var v=row.get(name);if(v==null||!v.isJsonPrimitive())throw new IllegalArgumentException("Missing original source receipt field "+name);return v.getAsString();}
 private static String sha(JsonObject row,String name){String s=text(row,name);need(s.matches("[0-9a-f]{64}"),"Invalid exact source evidence digest");return s;}
 private static long positive(JsonObject row,String name){long n=Long.parseLong(text(row,name));need(n>0,"Invalid original native source ordinal");return n;}
}
