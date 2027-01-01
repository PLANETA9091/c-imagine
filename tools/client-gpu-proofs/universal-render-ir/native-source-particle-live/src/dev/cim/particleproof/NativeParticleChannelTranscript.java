package dev.cim.particleproof;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.HexFormat;

/** Exact uninterrupted native particle wire prefix. Includes untracked original
 * particle packets; equal payloads alone never identify a lifetime. Each endpoint
 * must independently verify it is observing the corresponding native connection. */
public final class NativeParticleChannelTranscript {
 public record Entry(long ordinal,String prefixSHA256){}
 private long ordinal;private byte[] digest="CIM-NATIVE-PARTICLE-CHANNEL-PREFIX-V1".getBytes(StandardCharsets.US_ASCII);private boolean invalid;
 public synchronized Entry accept(byte[] fullOriginalWire){
  if(invalid||ordinal==Long.MAX_VALUE||fullOriginalWire.length<1||fullOriginalWire.length>8192){invalid=true;throw new IllegalStateException("Native particle transcript unavailable");}
  try{var h=MessageDigest.getInstance("SHA-256");h.update(digest);h.update(ByteBuffer.allocate(Long.BYTES+Integer.BYTES).putLong(++ordinal).putInt(fullOriginalWire.length).array());h.update(fullOriginalWire);digest=h.digest();return new Entry(ordinal,HexFormat.of().formatHex(digest));}catch(NoSuchAlgorithmException e){throw new AssertionError(e);}
 }
 public synchronized void invalidate(){invalid=true;}
}
