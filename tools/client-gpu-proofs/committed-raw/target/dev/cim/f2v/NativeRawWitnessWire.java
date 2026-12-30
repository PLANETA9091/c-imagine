package dev.cim.f2v;
import java.io.*;
import java.util.*;
import java.util.function.Function;

/** Additive binary raw witness opcode on existing original-native bridge. */
final class NativeRawWitnessWire {
 static final int MAGIC=0x43495257,VERSION=1,MAX=1728;
 static final String CANONICAL_SHA="4aeac836da76f4c47e897117a72ad445f93bfcdf681d99e7074134ff558c6c34";
 record Attestation(UUID sourceSession,int count,String registrySha,String canonicalSha){
  Attestation {Objects.requireNonNull(sourceSession);Objects.requireNonNull(registrySha);Objects.requireNonNull(canonicalSha);}
  boolean exact(){return count==77600&&OwnerRawTileGate.REGISTRY_SHA.equals(registrySha)&&CANONICAL_SHA.equals(canonicalSha);}
 }
 record Witness(int wire,int block,int sky,boolean occludes,int emission,int shape){}
 @SuppressWarnings("unchecked") private static Function<byte[],byte[]> bridge()throws IOException{
  Object v=System.getProperties().get(NativeLightWire.KEY);
  if(!(v instanceof Function<?,?> f))throw new IOException("native raw witness bridge absent");
  return (Function<byte[],byte[]>)f;
 }
 private static DataInputStream call(byte[] req,int op)throws IOException{
  byte[] reply=bridge().apply(req);if(reply==null||reply.length>128*1024)throw new IOException("raw witness reply bound");
  var d=new DataInputStream(new ByteArrayInputStream(reply));
  if(d.readInt()!=MAGIC||d.readInt()!=VERSION)throw new IOException("source raw witness protocol mismatch");
  int status=d.readUnsignedByte();if(status==0)throw new IOException("source raw witness refused: "+d.readUTF());
  if(status!=1||d.readUnsignedByte()!=op)throw new IOException("raw witness status/opcode");
  return d;
 }
 private static UUID nonce(DataInputStream d)throws IOException{return new UUID(d.readLong(),d.readLong());}
 static Attestation attest()throws IOException{
  var bytes=new ByteArrayOutputStream();try(var d=new DataOutputStream(bytes)){d.writeInt(MAGIC);d.writeInt(VERSION);d.writeByte(0);d.writeUTF(OwnerRawTileGate.REGISTRY_SHA);}
  try(var d=call(bytes.toByteArray(),0)){var a=new Attestation(nonce(d),d.readInt(),d.readUTF(),d.readUTF());if(!a.exact()||d.read()!=-1)throw new IOException("native registry attestation mismatch");return a;}
 }
 static Map<NativeLightWire.SamplePos,Witness> sample(NativeLightWire.Field field,long backendRevision,List<NativeLightWire.SamplePos> positions,Attestation a)throws IOException{
  if(!a.exact()||backendRevision<0||positions.isEmpty()||positions.size()>MAX)throw new IOException("raw witness request bound/attestation");
  var bytes=new ByteArrayOutputStream();try(var d=new DataOutputStream(bytes)){
   d.writeInt(MAGIC);d.writeInt(VERSION);d.writeByte(1);d.writeLong(a.sourceSession.getMostSignificantBits());d.writeLong(a.sourceSession.getLeastSignificantBits());
   d.writeUTF(field.world());d.writeInt(field.centerX());d.writeInt(field.centerZ());d.writeLong(backendRevision);d.writeInt(positions.size());
   var seen=new HashSet<NativeLightWire.SamplePos>();
   for(var p:positions){if(p.x()>>4!=field.centerX()||p.z()>>4!=field.centerZ()||p.y()<field.minY()||p.y()>=field.minY()+field.height()||!seen.add(p))throw new IOException("raw witness position outside source column");d.writeInt(p.x());d.writeInt(p.y());d.writeInt(p.z());}
  }
  try(var d=call(bytes.toByteArray(),1)){
   if(!a.sourceSession.equals(nonce(d))||d.readLong()!=backendRevision||d.readInt()!=positions.size())throw new IOException("stale raw source witness");
   var r=new LinkedHashMap<NativeLightWire.SamplePos,Witness>();for(var p:positions){
    int wire=d.readInt(),block=d.readUnsignedByte(),sky=d.readUnsignedByte(),oc=d.readUnsignedByte(),emission=d.readUnsignedByte(),shape=d.readUnsignedByte();
    if(wire<1||wire>77600||block>15||sky>15||oc>1||emission>15||shape>2)throw new IOException("invalid raw source witness values");
    r.put(p,new Witness(wire,block,sky,oc==1,emission,shape));
   }
   if(d.read()!=-1)throw new IOException("raw witness tail");return Map.copyOf(r);
  }
 }
 /** Additive opcode2, original opcode1 stays byte-for-byte unchanged. */
 record ContextWitness(Witness base,int materialWire,int flags){
  ContextWitness {Objects.requireNonNull(base);if(materialWire<0||materialWire>77600||flags<0||flags>32767)throw new IllegalArgumentException("native raw context range");}
  boolean known(){return (flags&8192)==0;}
 }
 static Map<NativeLightWire.SamplePos,ContextWitness> sampleContext(NativeLightWire.Field field,long backendRevision,List<NativeLightWire.SamplePos> positions,Attestation a)throws IOException{
  if(!a.exact()||backendRevision<0||positions.isEmpty()||positions.size()>MAX)throw new IOException("raw context request bound/attestation");
  var bytes=new ByteArrayOutputStream();try(var d=new DataOutputStream(bytes)){
   d.writeInt(MAGIC);d.writeInt(VERSION);d.writeByte(2);d.writeLong(a.sourceSession.getMostSignificantBits());d.writeLong(a.sourceSession.getLeastSignificantBits());
   d.writeUTF(field.world());d.writeInt(field.centerX());d.writeInt(field.centerZ());d.writeLong(backendRevision);d.writeInt(positions.size());var seen=new HashSet<NativeLightWire.SamplePos>();
   for(var p:positions){if(p.x()>>4!=field.centerX()||p.z()>>4!=field.centerZ()||p.y()<field.minY()||p.y()>=field.minY()+field.height()||!seen.add(p))throw new IOException("raw context outside source column");d.writeInt(p.x());d.writeInt(p.y());d.writeInt(p.z());}
  }
  try(var d=call(bytes.toByteArray(),2)){return decodeContext(d,backendRevision,positions,a);}
 }
 static Map<NativeLightWire.SamplePos,ContextWitness> decodeContext(DataInputStream d,long backendRevision,List<NativeLightWire.SamplePos> positions,Attestation a)throws IOException{
  if(!a.exact()||!a.sourceSession.equals(nonce(d))||d.readLong()!=backendRevision||d.readInt()!=positions.size()||positions.isEmpty()||positions.size()>MAX)throw new IOException("stale raw source context");
  var r=new LinkedHashMap<NativeLightWire.SamplePos,ContextWitness>();for(var p:positions){
   int wire=d.readInt(),block=d.readUnsignedByte(),sky=d.readUnsignedByte(),oc=d.readUnsignedByte(),emission=d.readUnsignedByte(),shape=d.readUnsignedByte(),material=d.readInt(),flags=d.readUnsignedShort();
   if(wire<1||wire>77600||block>15||sky>15||oc>1||emission>15||shape>2||material<0||material>77600||flags>32767)throw new IOException("invalid raw source context row");
   if(r.put(p,new ContextWitness(new Witness(wire,block,sky,oc==1,emission,shape),material,flags))!=null)throw new IOException("duplicate raw source context row");
  }if(d.read()!=-1)throw new IOException("raw context tail");return Map.copyOf(r);
 }

}
