package dev.cim.behavior;
import com.google.gson.*;
import dev.cim.behavior.transport.PrivateParticleWireTransport;
import java.nio.file.*;import java.util.*;
import static dev.cim.behavior.NativeParticleEventIngressProof.*;
/** Existing original source receipt negative + controlled prefix join. No native runtime activation. */
public class NativeParticleLifetimeIngressProof {
 static JsonObject receipt(PrivateParticleWireTransport.Identity i,JsonObject event,String prefix,String kind){
  var j=new JsonObject();j.addProperty("kind",kind);j.addProperty("sourceClientViewerUUID",i.viewer().toString());j.addProperty("sourceDimension",i.dimension());j.addProperty("actualSourceClientConnectionId","controlled-private-fixture");j.addProperty("sourceClientChannelOrdinal",2);j.addProperty("actualOriginalClientEventId",2);j.addProperty("actualSourceAttemptOrdinal",1);j.addProperty("sourceNativeParticleTypeId",7);j.addProperty("sourceClientChannelParticlePrefixSHA256",prefix);j.addProperty("actualOriginalInboundWireSHA256",event.get("sourceNativeEncodedWireSHA256").getAsString());j.addProperty("serverEventJoinAuthenticated",false);j.addProperty("sourceClientGameTime",31);return j;
 }
 public static void main(String[] args)throws Exception{
  String digest=NativeParticleWireFact.hash("7\tminecraft:controlled\n".getBytes(java.nio.charset.StandardCharsets.UTF_8));var i=new PrivateParticleWireTransport.Identity(UUID.randomUUID(),UUID.randomUUID(),"a".repeat(64),"b".repeat(64),digest,UUID.randomUUID(),UUID.randomUUID(),"minecraft:overworld");
  var reg=NativeParticleEventIngress.Registry.admit(i,List.of(registry(i)));var d=delta(i,0,2);var rows=d.getAsJsonArray("events");var sr=new NativeParticleChannelTranscript();var cl=new dev.cim.particleproof.NativeParticleChannelTranscript();
  byte[] bytes=HexFormat.of().parseHex(rows.get(0).getAsJsonObject().get("sourceNativeEncodedWireHex").getAsString());
  var s1=sr.accept(bytes);var c1=cl.accept(bytes);need(s1.ordinal()==c1.ordinal()&&s1.prefixSHA256().equals(c1.prefixSHA256()));var s2=sr.accept(bytes);var c2=cl.accept(bytes);need(s2.ordinal()==c2.ordinal()&&s2.prefixSHA256().equals(c2.prefixSHA256())&&!s1.prefixSHA256().equals(s2.prefixSHA256())); // same exact payload twice, distinct prefix
  for(int n=0;n<2;n++){var e=rows.get(n).getAsJsonObject();var p=n==0?s1:s2;e.addProperty("sourceNativeConnectionParticleOrdinal",p.ordinal());e.addProperty("sourceNativeConnectionParticlePrefixSHA256",p.prefixSHA256());}
  var e=rows.get(1).getAsJsonObject();var a=receipt(i,e,s2.prefixSHA256(),"actualOriginalDecodedParticleAttempt");a.add("originalEventPacketWireHex",e.get("sourceNativeEncodedWireHex"));
  var b=receipt(i,e,s2.prefixSHA256(),"actualOriginalNativeProviderReturn");b.addProperty("originalNativeProviderReturnedNull",false);b.addProperty("actualProviderReturnNativeAge",0);b.addProperty("observedAgeZeroAtProviderReturn",true);b.addProperty("actualNativeLifetimeId",77L);b.addProperty("originalConstructorRngInitialSeedKnown",false);b.addProperty("actualProviderClass","controlled.Provider");b.addProperty("actualProviderClassSHA256","c".repeat(64));b.addProperty("actualParticleClass","controlled.Particle");b.addProperty("actualParticleClassSHA256","d".repeat(64));JsonObject raw=new JsonObject();raw.addProperty("controlled.rawAge:int",0);b.add("actualProviderReturnRawFields",raw);
  var c=receipt(i,e,s2.prefixSHA256(),"actualOriginalFirstNativePositionSubmission");c.addProperty("actualNativeLifetimeId",77L);c.addProperty("actualNativeSuccessfulPositionCalls",4);c.addProperty("actualNativeRenderAge",1);c.addProperty("completeNativeMeshVisibilityProven",false);c.addProperty("liveRenderAuthority",false);c.addProperty("sourceClientGameTime",32);
  var batch=new NativeParticleEventIngress(reg).stage(d);var joined=NativeParticleLifetimeIngress.join(batch,(scope,conn)->scope.equals(i)&&conn.equals("controlled-private-fixture"),a,b,c);need(joined.source().sequence()==2&&joined.clientAgeZeroObservedGameTime()==31&&joined.source().eventTick()==42&&joined.firstNativePositionObservedAge()==1&&!joined.liveRenderAuthorityAdmitted());refuse(joined::requireLiveRenderAuthority);
  refuse(()->NativeParticleLifetimeIngress.join(batch,(scope,conn)->false,a,b,c));
  var wrong=a.deepCopy();wrong.addProperty("sourceClientChannelParticlePrefixSHA256",s1.prefixSHA256());refuse(()->NativeParticleLifetimeIngress.join(batch,(scope,conn)->true,wrong,b,c));
  var wrongBirth=b.deepCopy();wrongBirth.addProperty("actualProviderReturnNativeAge",1);refuse(()->NativeParticleLifetimeIngress.join(batch,(scope,conn)->true,a,wrongBirth,c));
  var wrongLife=c.deepCopy();wrongLife.addProperty("actualNativeLifetimeId",78);refuse(()->NativeParticleLifetimeIngress.join(batch,(scope,conn)->true,a,b,wrongLife));
  var wrongVis=c.deepCopy();wrongVis.addProperty("completeNativeMeshVisibilityProven",true);refuse(()->NativeParticleLifetimeIngress.join(batch,(scope,conn)->true,a,b,wrongVis));
  // Existing ACTUAL original source receipt: historical native runtime captures may
  // have genuine particles but no native fresh wire-prefix identity, must refuse.
  var actual=JsonParser.parseString(Files.readString(Path.of(args[0]))).getAsJsonObject();need(actual.has("actualNativeSourceEvents")&&actual.has("actualNativeSourceDraws"));boolean refused=false;
  for(var v:actual.getAsJsonArray("actualNativeSourceEvents")){var row=v.getAsJsonObject();refuse(()->NativeParticleLifetimeIngress.join(batch,(scope,conn)->true,row,b,c));refused=true;break;}
  need(refused);
  System.out.println("PASS duplicate exact packets separate ordered source/client transcript prefixes, controlled exact source lifetime join, six gate refusals plus actual historical native source receipt refusal; no mode7 activation, source clock mapping or visibility claim.");
 }
}
