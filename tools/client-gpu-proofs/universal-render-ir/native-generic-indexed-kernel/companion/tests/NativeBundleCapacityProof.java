package dev.cim.compact;
import java.util.*;
import net.minecraft.network.protocol.BundlerInfo;
import net.minecraft.network.protocol.game.*;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;

/** Actual original bundle decoder accepts 4096 packets and rejects the 4097th.
 * The host guard matches it before any packet is sent to any viewer. */
public class NativeBundleCapacityProof {
 public static void main(String[] args) {
  int limit=BundlerInfo.BUNDLE_SIZE_LIMIT;
  if(limit<=0)throw new AssertionError("native cap");
  var end=new ClientboundBundleDelimiterPacket();
  var nativeInfo=BundlerInfo.createForPacket(GamePacketTypes.CLIENTBOUND_BUNDLE,ClientboundBundlePacket::new,end);
  var pkt=new ClientboundKeepAlivePacket(7L);
  for(int n:new int[]{0,1,45,1617,limit-1,limit}) {
   NativeCompactPacketAccess.requireCoherentPacketCount(n,limit);
   var receiver=nativeInfo.startPacketBundling(end);
   for(int j=0;j<n;j++)if(receiver.addPacket(pkt)!=null)throw new AssertionError("early native commit");
   if(!(receiver.addPacket(end) instanceof ClientboundBundlePacket result))throw new AssertionError("native bundle absent");
   int count=0;for(var ignored:result.subPackets())count++;
   if(count!=n)throw new AssertionError("native count mismatch");
  }
  var receiver=nativeInfo.startPacketBundling(end);
  for(int j=0;j<limit;j++)receiver.addPacket(pkt);
  try { receiver.addPacket(pkt);throw new AssertionError("native cap not enforced"); } catch(IllegalStateException expected){}
  for(long n:new long[]{-1,limit+1L,Long.MAX_VALUE})try{NativeCompactPacketAccess.requireCoherentPacketCount(n,limit);throw new AssertionError("host guard accepted invalid count");}catch(IllegalArgumentException expected){}
  System.out.println("PASS exact native bundle limit="+limit+"; six admitted cohorts and three host-side refusals; no socket or GPU");
 }
}
