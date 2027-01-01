package dev.cim.behavior;

import com.google.gson.*;
import dev.cim.behavior.transport.PrivateParticleWireTransport;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Private source fact adapter, not particle synthesis. Actual server recipient-send
 * observations retain original packet bytes, type ID, world time and source event/commit
 * ticks, which are separate clocks. Only authenticated source viewer data is accepted;
 * neither a raw source server packet nor historical source graphs can authorize a live
 * source-client render lifetime. No source event is added to a public world ledger. */
public final class NativeParticleEventIngress {
 public record ConnectionPrefix(long ordinal,String sha256){public ConnectionPrefix{if(ordinal<1||sha256==null||!sha256.matches("[0-9a-f]{64}"))throw new IllegalArgumentException("Invalid exact native connection particle prefix");}}
 public record Fact(long sequence,long eventOrdinal,long eventTick,long commitTick,long worldGameTime,
                    String origin,String nativeType,String nativeOptionsClass,NativeParticleWireFact.Header header,
                    NativeParticleWireFact.Fact wire,Optional<ConnectionPrefix> connectionPrefix){}
 public static final class Registry {
  private final PrivateParticleWireTransport.Identity identity;private final Map<Integer,String> types;
  private Registry(PrivateParticleWireTransport.Identity identity,Map<Integer,String> types){this.identity=identity;this.types=Map.copyOf(types);}
  /** Public registry pages contain only original raw type IDs and canonical registry names. */
  public static Registry admit(PrivateParticleWireTransport.Identity identity,List<JsonObject> pages){
   Objects.requireNonNull(identity);if(pages.isEmpty())throw new IllegalArgumentException("No exact source particle registry");
   String previous=null;int expectedOffset=0,total=-1;var types=new HashMap<Integer,String>();StringBuilder digest=new StringBuilder();
   for(var page:pages){base(page,identity);need(text(page,"schema").equals("cim.native-source-particle-registry-page.v1"),"Source particle registry schema");
    int count=num(page,"particleTypeCount"),off=num(page,"offset");if(total<0)total=count;need(total==count&&total>=1&&total<=65536&&off==expectedOffset,"Source particle registry page range");
    var rows=page.getAsJsonArray("rows");need(!rows.isEmpty()&&rows.size()<=512&&off+rows.size()<=total,"Source particle registry page extent");
    for(var e:rows){var row=e.getAsJsonObject();int id=num(row,"nativeTypeId");String name=text(row,"sourceParticleType");need(id>=0&&name.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")&&(previous==null||previous.compareTo(name)<0)&&types.putIfAbsent(id,name)==null,"Source particle registry noncanonical/duplicate");digest.append(id).append('\t').append(name).append('\n');previous=name;expectedOffset++;}
   }
   need(expectedOffset==total&&NativeParticleWireFact.hash(digest.toString().getBytes(StandardCharsets.UTF_8)).equals(identity.particleRegistrySHA256()),"Source particle registry digest mismatch");return new Registry(identity,types);
  }
 }
 public static final class Batch {
  private final NativeParticleEventIngress owner;private final long after,highWater,commit;private final List<Fact> facts;
  private Batch(NativeParticleEventIngress owner,long after,long highWater,long commit,List<Fact> facts){this.owner=owner;this.after=after;this.highWater=highWater;this.commit=commit;this.facts=List.copyOf(facts);}
  public PrivateParticleWireTransport.Identity identity(){return owner.registry.identity;}public long after(){return after;}public long highWater(){return highWater;}public long commitTick(){return commit;}public List<Fact> facts(){return facts;}public long through(){return facts.isEmpty()?after:facts.getLast().sequence();}
  /** These are native server send facts, not source local client lifetimes. */
  public boolean liveRenderAuthorityAdmitted(){return false;}
  public void requireLiveRenderAuthority(){throw new IllegalStateException("Original source-client provider/RNG/age-zero/visibility correlation missing; server particle send facts cannot activate shared source render plan");}
 }
 private final Registry registry;private final Thread owner=Thread.currentThread();private long cursor,lastOrdinal,lastConnectionOrdinal,lastEventTick=-1,lastEventCommit=-1,lastCommit=-1,lastHighWater;private Batch pending;private boolean uncertain;
 public NativeParticleEventIngress(Registry registry){this.registry=Objects.requireNonNull(registry);}
 private void live(){if(Thread.currentThread()!=owner||uncertain)throw new IllegalStateException("Private source particle ingress requires independent rebind");}
 public long cursor(){live();return cursor;}
 public Batch poll(PrivateParticleWireTransport.Client client,int limit)throws IOException{
  live();need(client.endpoint().identity().equals(registry.identity),"Foreign private particle endpoint");need(pending==null,"Previous private particle batch not committed");try{return stage(JsonParser.parseString(client.query(new PrivateParticleWireTransport.Poll(cursor,limit))).getAsJsonObject());}catch(IOException|RuntimeException ex){uncertain=true;throw ex;}
 }
 /** Only call on a response authenticated by the private particle wire transport. */
 Batch stage(JsonObject raw){
  live();need(pending==null,"Previous private particle batch not committed");var identity=registry.identity;scope(raw,identity);need(text(raw,"schema").equals("cim.private-native-particle-delta.v1"),"Private event schema");long after=lng(raw,"after"),high=lng(raw,"highWater"),commit=lng(raw,"throughNativeCommitTick");need(after==cursor&&high>=after&&high>=lastHighWater&&commit>=lastCommit&&commit>=-1,"Private particle cursor/clock rollback");var events=raw.getAsJsonArray("events");need(events.size()<=64&&events.size()<=high-after&&(!events.isEmpty()||high==after),"Private source event page incomplete");
  List<Fact> out=new ArrayList<>();long sequence=after,ordinal=lastOrdinal,tick=lastEventTick,observed=lastEventCommit,connectionOrdinal=lastConnectionOrdinal;
  for(var v:events){var row=v.getAsJsonObject();scope(row,identity);need(text(row,"schema").equals("cim.private-native-particle-event.v1"),"Private native particle event schema");long seq=lng(row,"privateSequence"),o=lng(row,"sourceNativeEventOrdinal"),t=lng(row,"sourceNativeEventTick"),c=lng(row,"sourceCommitObservedTick"),world=lng(row,"sourceOriginalWorldGameTime");need(sequence<Long.MAX_VALUE&&seq==sequence+1&&o>ordinal&&t>=0&&t>=tick&&c>=t&&c>=observed&&c<=commit&&world>=0,"Private particle original native sequence/clock mismatch");
   String origin=text(row,"nativePacketOrigin"),type=text(row,"sourceNativeParticleType"),options=text(row,"sourceNativeOptionsClass");int id=num(row,"sourceNativeTypeId");need(Set.of("native-broadcast-recipient","native-targeted-recipient").contains(origin)&&Boolean.TRUE.equals(row.get("nativeRecipientAccepted").getAsBoolean())&&row.get("nativeRecipientExactChannelEncoded").getAsBoolean()&&text(row,"sourceNativeProtocol").equals("PLAY/CLIENTBOUND")&&row.get("sourceNativePacketCodecBodyIncludesPacketId").getAsBoolean()&&type.equals(registry.types.get(id))&&!options.isEmpty()&&options.length()<1024,"Unqualified actual original source particle recipient/type");
   need(text(row,"sourceClockDomain").equals("native-server-particle-send"),"Original particle source clock domain");for(String flag:List.of("sourceClientProviderIdentityKnown","sourceClientInitialRngSeedKnown","sourceClientAgeZeroTickKnown","sourceClientActualVisibilityKnown","sourceClientLocalProviderOnlyEventsIncluded","targetNativeVisualAdmitted"))need(!row.get(flag).getAsBoolean(),"Server packet forged source-client render authority");
   var p=row.getAsJsonArray("sourceRawPositionF64Bits");var m=row.getAsJsonArray("sourceRawSpreadSpeedF32Bits");need(p.size()==3&&m.size()==4,"Original source particle bit extent");var header=new NativeParticleWireFact.Header(row.get("sourceOverrideLimiter").getAsBoolean(),u64(p.get(0)),u64(p.get(1)),u64(p.get(2)),u32(m.get(0)),u32(m.get(1)),u32(m.get(2)),u32(m.get(3)),num(row,"sourceCount"),id);
   String wireHex=text(row,"sourceNativeEncodedWireHex");need(wireHex.length()<=NativeParticleWireFact.MAX_WIRE_BYTES*2,"Private original source packet extent");byte[] bytes=HexFormat.of().parseHex(wireHex);var wire=NativeParticleWireFact.inspect(bytes,header);need(wire.protocolPacketId()==num(row,"sourceNativePacketId")&&wire.wireBytes()==num(row,"sourceNativeEncodedWireBytes")&&wire.optionTypeOffset()==num(row,"sourceNativeOptionTypeOffset")&&wire.optionPayloadOffset()==num(row,"sourceNativeOptionPayloadOffset")&&wire.wireSHA256().equals(text(row,"sourceNativeEncodedWireSHA256"))&&wire.optionsSHA256().equals(text(row,"sourceNativeOptionsSHA256")),"Original source particle wire digest/offset mismatch");
   Optional<ConnectionPrefix> prefix=Optional.empty();if(row.has("sourceNativeConnectionParticleOrdinal")||row.has("sourceNativeConnectionParticlePrefixSHA256")){
    var pfx=new ConnectionPrefix(lng(row,"sourceNativeConnectionParticleOrdinal"),text(row,"sourceNativeConnectionParticlePrefixSHA256"));need(pfx.ordinal()>connectionOrdinal,"Original native connection particle ordinal rollback");connectionOrdinal=pfx.ordinal();prefix=Optional.of(pfx);
   }out.add(new Fact(seq,o,t,c,world,origin,type,options,header,wire,prefix));sequence=seq;ordinal=o;tick=t;observed=c;
  }
  pending=new Batch(this,after,high,commit,out);return pending;
 }
 /** Acknowledge only after the caller has accepted the raw observation facts. Failed or
  * uncertain ACK requires rebinding; no duplicate private visual events are invented. */
 public void acknowledge(PrivateParticleWireTransport.Client client,Batch accepted)throws IOException{
  live();need(client.endpoint().identity().equals(registry.identity),"Foreign private source ACK endpoint");need(accepted!=null&&accepted.owner==this&&pending==accepted,"Foreign private particle batch");
  try{if(accepted.through()>cursor){var r=JsonParser.parseString(client.query(new PrivateParticleWireTransport.Acknowledge(accepted.through()))).getAsJsonObject();need(text(r,"status").equals("private-particle-acknowledged")&&lng(r,"through")==accepted.through(),"Uncertain private particle ACK");}commit(accepted);}catch(IOException|RuntimeException ex){uncertain=true;throw ex;}
 }
 private void commit(Batch b){cursor=b.through();lastCommit=b.commit;lastHighWater=b.highWater;if(!b.facts.isEmpty()){var x=b.facts.getLast();lastOrdinal=x.eventOrdinal;lastEventTick=x.eventTick;lastEventCommit=x.commitTick;for(var f:b.facts)if(f.connectionPrefix.isPresent())lastConnectionOrdinal=f.connectionPrefix.get().ordinal();}pending=null;}
 private static void base(JsonObject j,PrivateParticleWireTransport.Identity i){need(text(j,"worldUUID").equals(i.worldUUID().toString())&&text(j,"sourceLifetime").equals(i.sourceLifetime().toString())&&text(j,"registrySHA256").equals(i.registrySHA256())&&text(j,"resourceGenerationSHA256").equals(i.resourceGenerationSHA256())&&text(j,"particleRegistrySHA256").equals(i.particleRegistrySHA256()),"Foreign original source particle scope");}
 private static void scope(JsonObject j,PrivateParticleWireTransport.Identity i){base(j,i);need(text(j,"viewer").equals(i.viewer().toString())&&text(j,"channel").equals(i.channel().toString())&&text(j,"dimension").equals(i.dimension()),"Foreign private source particle viewer/dimension");}
 private static void need(boolean b,String m){if(!b)throw new IllegalArgumentException(m);}
 private static String text(JsonObject j,String k){return j.get(k).getAsString();}
 private static long lng(JsonObject j,String k){return Long.parseLong(text(j,k));}
 private static int num(JsonObject j,String k){return Integer.parseInt(text(j,k));}
 private static long u64(JsonElement e){return Long.parseUnsignedLong(e.getAsString());}
 private static int u32(JsonElement e){return Integer.parseUnsignedInt(e.getAsString());}
}
