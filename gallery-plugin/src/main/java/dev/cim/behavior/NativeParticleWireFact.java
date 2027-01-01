package dev.cim.behavior;

import java.nio.*;
import java.security.*;
import java.util.*;

/** Authored source wire inspector for actual original 1.21.1 PLAY particle packet bytes.
 * Does not call a particle provider or option encoder; full opaque typed options are preserved.
 * Original packet header read is byte-exact and checked with original packet object fields;
 * any unadmitted native layout remains explicit unavailable. */
public final class NativeParticleWireFact {
 public static final int MAX_WIRE_BYTES=8192;
 public record Header(boolean overrideLimiter,long xBits,long yBits,long zBits,int xDistBits,int yDistBits,int zDistBits,int speedBits,int count,int nativeTypeId){
  public Header{if(nativeTypeId<0||count<0||count>16384||!Double.isFinite(Double.longBitsToDouble(xBits))||!Double.isFinite(Double.longBitsToDouble(yBits))||!Double.isFinite(Double.longBitsToDouble(zBits))||!Float.isFinite(Float.intBitsToFloat(xDistBits))||!Float.isFinite(Float.intBitsToFloat(yDistBits))||!Float.isFinite(Float.intBitsToFloat(zDistBits))||!Float.isFinite(Float.intBitsToFloat(speedBits)))throw new IllegalArgumentException("Unadmitted original particle packet raw header");}
 }
 public record Fact(int protocolPacketId,int optionTypeOffset,int optionPayloadOffset,int wireBytes,String wireSHA256,String optionsSHA256,byte[] nativeWire){
  public Fact{nativeWire=nativeWire.clone();} @Override public byte[] nativeWire(){return nativeWire.clone();}
 }
 private NativeParticleWireFact(){}
 private static int varint(ByteBuffer b){int value=0,bytes=0;for(int k=0;k<5;k++){int u=b.get()&255;bytes++;if(k==4&&(u&0xf0)!=0)throw new IllegalArgumentException("Original particle native VarInt overflow");value|=(u&127)<<(k*7);if((u&128)==0){if(value<0||bytes>1&&(u&127)==0)throw new IllegalArgumentException("Original particle native noncanonical VarInt");return value;}}throw new IllegalArgumentException("Original particle native VarInt extent");}
 public static Fact inspect(byte[] wire,Header expected){Objects.requireNonNull(expected);if(wire.length<46||wire.length>MAX_WIRE_BYTES)throw new IllegalArgumentException("Original particle native wire extent");
  try{ByteBuffer b=ByteBuffer.wrap(wire).order(ByteOrder.BIG_ENDIAN);int pid=varint(b);int limiter=b.get()&255;
   if(limiter!=(expected.overrideLimiter?1:0)||b.getLong()!=expected.xBits||b.getLong()!=expected.yBits||b.getLong()!=expected.zBits||b.getInt()!=expected.xDistBits||b.getInt()!=expected.yDistBits||b.getInt()!=expected.zDistBits||b.getInt()!=expected.speedBits||b.getInt()!=expected.count)throw new IllegalArgumentException("Original source packet object/wire raw fields differ");
   int typeAt=b.position();if(varint(b)!=expected.nativeTypeId)throw new IllegalArgumentException("Original source exact particle registry wire ID differs");int payload=b.position();return new Fact(pid,typeAt,payload,wire.length,hash(wire),hash(Arrays.copyOfRange(wire,typeAt,wire.length)),wire);
  }catch(BufferUnderflowException ex){throw new IllegalArgumentException("Truncated original particle native packet",ex);}
 }
 public static String hash(byte[] b){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}catch(NoSuchAlgorithmException e){throw new AssertionError(e);}}
}
