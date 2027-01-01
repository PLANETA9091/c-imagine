package dev.cim.particleproof;

import com.google.gson.Gson;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.netty.buffer.ByteBuf;
import io.netty.channel.Channel;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import java.nio.file.*;
import java.util.*;
import java.security.*;

/** Private, opt-in observation of original client packet/actual provider/lifetime.
 * Source-only evidence; no simulated RNG, packet encoding, or rendering call.
 * The decoder's incoming packet object and channel establish local provenance;
 * server-event join and actual screen visibility are NOT thereby established. */
public final class NativeOriginalParticleLifetimeObserver {
 private static final String PATH=System.getProperty("cim.nativeOriginalParticleLifetimePrivateFile");
 private static final int CAP=4096, MAX_WIRE=8192;
 private static final Gson JSON=new Gson();
 private static final Map<ClientboundLevelParticlesPacket,Event> packets=new IdentityHashMap<>();
 private static final Map<Particle,Life> lives=new IdentityHashMap<>();
 private static final ThreadLocal<Attempt> attempt=new ThreadLocal<>();
 private static final ThreadLocal<Draw> draw=new ThreadLocal<>();
 private static final IdentityHashMap<Channel,NativeParticleChannelTranscript> channels=new IdentityHashMap<>();
 private static long nextEvent,nextLife,rows;
 private static volatile boolean refused;
 private static Path file;
 private record Event(long id,Channel channel,long channelOrdinal,String prefixDigest,String wireDigest,byte[] nativeWire,int typeId){}
 private record Attempt(Event event,ClientLevel level,int ordinal,ParticleOptions originalOptions){}
 private record Life(long id,Event event,int attempt,ClientLevel level){}
 private static final class Draw {final Particle particle;int positions;Draw(Particle p){particle=p;}}
 public static boolean enabled(){return PATH!=null&&System.getProperty("cim.nativeParticleProof")==null&&!refused;}
 private static synchronized void fail(){refused=true;packets.clear();lives.clear();channels.clear();ATTEMPTS.clear();}
 private static String hash(byte[] bytes)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));}
 private static synchronized void emit(Map<String,Object> row){
  if(!enabled())return;
  try{
   if(rows>=CAP)throw new IllegalStateException("private receipt cap");
   if(file==null){
    Path p=Path.of(PATH).toAbsolutePath();if(!Files.isDirectory(p.getParent()))throw new IllegalStateException("private output parent must exist");
    file=Files.createFile(p,java.nio.file.attribute.PosixFilePermissions.asFileAttribute(java.nio.file.attribute.PosixFilePermissions.fromString("rw-------")));
   }
   Files.writeString(file,JSON.toJson(row)+"\n",StandardOpenOption.APPEND);rows++;
  }catch(Exception e){fail();}
 }
 private static Map<String,Object> clock(ClientLevel level){
  var out=new LinkedHashMap<String,Object>();
  out.put("sourceClientGameTime",level.getGameTime());
  out.put("sourceDimension",level.dimension().location().toString());
  var mc=Minecraft.getInstance();if(mc.player!=null)out.put("sourceClientViewerUUID",mc.player.getUUID().toString());
  return out;
 }
 private static int readVar(java.nio.ByteBuffer b){
  int value=0;for(int i=0;i<5;i++){int x=b.get()&255;if(i==4&&(x&0xf0)!=0)throw new IllegalArgumentException("wire VarInt");value|=(x&127)<<(7*i);
   if((x&128)==0){if(value<0||i>0&&(x&127)==0)throw new IllegalArgumentException("wire VarInt canonicality");return value;}}
  throw new IllegalArgumentException("wire VarInt extent");
 }
 private static void validateHeader(byte[] raw,ClientboundLevelParticlesPacket p,int type){
  var b=java.nio.ByteBuffer.wrap(raw);readVar(b);
  if((b.get()&255)!=(p.isOverrideLimiter()?1:0)||b.getLong()!=Double.doubleToRawLongBits(p.getX())||b.getLong()!=Double.doubleToRawLongBits(p.getY())||b.getLong()!=Double.doubleToRawLongBits(p.getZ())||b.getInt()!=Float.floatToRawIntBits(p.getXDist())||b.getInt()!=Float.floatToRawIntBits(p.getYDist())||b.getInt()!=Float.floatToRawIntBits(p.getZDist())||b.getInt()!=Float.floatToRawIntBits(p.getMaxSpeed())||b.getInt()!=p.getCount()||readVar(b)!=type)throw new IllegalArgumentException("native decoded object/wire header mismatch");
 }
 private static String bits(double x){return Long.toUnsignedString(Double.doubleToRawLongBits(x));}
 public static synchronized void decoded(Channel channel,ByteBuf bytes,int start,int length,ClientboundLevelParticlesPacket packet){
  if(!enabled())return;
  try{
   if(length<46||length>MAX_WIRE||packets.size()>=CAP||channels.size()>=16&&!channels.containsKey(channel))throw new IllegalArgumentException("wire/queue bounds");
   byte[] raw=new byte[length];bytes.getBytes(start,raw);
   int type=BuiltInRegistries.PARTICLE_TYPE.getId(packet.getParticle().getType());validateHeader(raw,packet,type);
   var prefix=channels.computeIfAbsent(channel,k->new NativeParticleChannelTranscript()).accept(raw);
   Event e=new Event(++nextEvent,channel,prefix.ordinal(),prefix.prefixSHA256(),hash(raw),raw,type);
   if(e.typeId<0||packets.put(packet,e)!=null)throw new IllegalArgumentException("unregistered or repeated original decoded packet object");
  }catch(Exception x){fail();}
 }
 public static void originalAttempt(ClientPacketListener listener,ClientboundLevelParticlesPacket packet,ClientLevel level,ParticleOptions o,boolean override,double x,double y,double z,double vx,double vy,double vz){
  Attempt prior=attempt.get();Attempt active=null;
  if(enabled())try{
   Event event; synchronized(NativeOriginalParticleLifetimeObserver.class){event=packets.get(packet);}
   if(event!=null&&event.channel==listener.getConnection().channel()&&level==listener.getLevel()&&o==packet.getParticle()){
    // The ordinal is exact per original call in this packet, not guessed from its count.
    int ordinal; synchronized(NativeOriginalParticleLifetimeObserver.class){ordinal=ATTEMPTS.merge(event.id,1,Integer::sum);}
    active=new Attempt(event,level,ordinal,o);
    var m=clock(level);m.put("kind","actualOriginalDecodedParticleAttempt");eventFields(m,event);m.put("actualSourceAttemptOrdinal",ordinal);if(ordinal==1)m.put("originalEventPacketWireHex",HexFormat.of().formatHex(event.nativeWire));
    m.put("actualRawProviderUpstreamInput",List.of(bits(x),bits(y),bits(z),bits(vx),bits(vy),bits(vz)));m.put("actualOverrideLimiter",override);emit(m);
   }
  }catch(Exception x1){fail();}
  if(active!=null)attempt.set(active);else attempt.remove();
  try{level.addParticle(o,override,x,y,z,vx,vy,vz);}
  finally{if(prior==null)attempt.remove();else attempt.set(prior);}
 }
 private static final Map<Long,Integer> ATTEMPTS=new HashMap<>();
 public static synchronized void packetHandled(ClientboundLevelParticlesPacket packet){Event event=packets.remove(packet);if(event!=null)ATTEMPTS.remove(event.id);}
 private static void eventFields(Map<String,Object> m,Event e){m.put("actualOriginalClientEventId",e.id);m.put("actualSourceClientConnectionId",e.channel.id().asLongText());m.put("sourceClientChannelOrdinal",e.channelOrdinal);m.put("sourceClientChannelParticlePrefixSHA256",e.prefixDigest);m.put("sourceNativeParticleTypeId",e.typeId);m.put("actualOriginalInboundWireSHA256",e.wireDigest);m.put("serverEventJoinAuthenticated",false);}
 @SuppressWarnings({"rawtypes","unchecked"})
 public static Particle originalProvider(ParticleProvider provider,ParticleOptions options,ClientLevel level,double x,double y,double z,double vx,double vy,double vz){
  Particle p=provider.createParticle(options,level,x,y,z,vx,vy,vz); // exact original invocation, once
  Attempt a=attempt.get();
  if(!enabled()||a==null||a.level!=level||a.originalOptions!=options)return p;
  try{
   var m=clock(level);m.put("kind","actualOriginalNativeProviderReturn");eventFields(m,a.event);m.put("actualSourceAttemptOrdinal",a.ordinal);
   m.put("actualProviderClass",provider.getClass().getName());m.put("actualProviderClassSHA256",NativeParticleRuntimeSnapshot.classSha(provider.getClass()));
   m.put("actualProviderRawInput",List.of(bits(x),bits(y),bits(z),bits(vx),bits(vy),bits(vz)));m.put("originalNativeProviderReturnedNull",p==null);
   if(p!=null){
    final Life life;synchronized(NativeOriginalParticleLifetimeObserver.class){if(lives.size()>=CAP||lives.containsKey(p))throw new IllegalStateException("unadmitted lifetime identity");life=new Life(++nextLife,a.event,a.ordinal,level);lives.put(p,life);}
    m.put("actualNativeLifetimeId",life.id);m.put("actualParticleClass",p.getClass().getName());m.put("actualParticleClassSHA256",NativeParticleRuntimeSnapshot.classSha(p.getClass()));
    int age=NativeParticleRuntimeSnapshot.f(p.getClass(),"age").getInt(p);m.put("actualProviderReturnNativeAge",age);m.put("observedAgeZeroAtProviderReturn",age==0);
    m.put("actualProviderReturnRawFields",NativeParticleRuntimeSnapshot.rawFields(p,new IdentityHashMap<>()));
    m.put("originalConstructorRngInitialSeedKnown",false);
   }
   emit(m);
  }catch(Exception x1){fail();}
  return p;
 }
 public static void submittedPosition(){Draw d=draw.get();if(d!=null)d.positions++;}
 public static void observedNativeRender(Particle p,VertexConsumer sink,Camera camera,float partial){
  Life life;synchronized(NativeOriginalParticleLifetimeObserver.class){life=enabled()?lives.get(p):null;}
  if(life==null){NativeParticleLiveProof.render(p,sink,camera,partial);return;}
  Draw prior=draw.get(), current=new Draw(p);draw.set(current);
  Map<String,Object> pre=null;
  try{
   pre=clock(life.level);pre.put("kind","actualOriginalFirstNativePositionSubmission");eventFields(pre,life.event);pre.put("actualSourceAttemptOrdinal",life.attempt);
   pre.put("actualNativeLifetimeId",life.id);pre.put("actualSourceRenderSinkClass",sink.getClass().getName());pre.put("actualNativeRenderAge",NativeParticleRuntimeSnapshot.f(p.getClass(),"age").getInt(p));pre.put("actualSourcePreRenderFields",NativeParticleRuntimeSnapshot.rawFields(p,new IdentityHashMap<>()));
   pre.put("actualRenderPartialF32",Integer.toUnsignedLong(Float.floatToRawIntBits(partial)));
  }catch(Exception failure){fail();pre=null;}
  boolean returned=false;
  try{NativeParticleLiveProof.render(p,sink,camera,partial);returned=true;}
  finally{
   if(prior==null)draw.remove();else draw.set(prior);
   // Native BufferBuilder position submission is not complete mesh/framebuffer visibility.
   if(returned&&current.positions>0&&pre!=null){
    pre.put("actualNativeSuccessfulPositionCalls",current.positions);pre.put("completeNativeMeshVisibilityProven",false);pre.put("liveRenderAuthority",false);
    emit(pre);synchronized(NativeOriginalParticleLifetimeObserver.class){lives.remove(p);}
   }
  }
 }
}
