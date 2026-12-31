package dev.cim.f2v;
import java.util.*;
import io.netty.buffer.Unpooled;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.BundlerInfo;
import net.minecraft.network.protocol.game.*;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData.MapPatch;

/** Actual original stock network wire codecs, two distinct source render
 * command families, one native bundle per transaction. Source snapshots are
 * genuine, but this CPU-only proof does not create a client or renderer. */
public class NativeMixedSourceWireObservedProof {
 public static void main(String[] args)throws Exception{
  SharedConstants.tryDetectVersion();Bootstrap.bootStrap();
  var actors=NativeOriginalSceneCohortObservedProof.load(Arrays.copyOfRange(args,0,3));
  var ct=NativeGikConnectedContextCohortObservedProof.load(Arrays.copyOfRange(args,3,5));
  String pack=NativeOriginalSceneCohortObservedProof.PACK;
  var scene=new NativeOriginalSceneCohort(pack,actors.frames().firstEntry().getValue(),actors.equipmentCounts());
  var connected=new NativeGikConnectedContextCohort(pack,List.of(ct.frames().getFirst()));
  var session=new NativeRenderPageSession(pack);int id=1;
  Map<Integer,byte[]> nativeViews=new HashMap<>();
  for(var i:actors.frames().firstEntry().getValue()){session.register(i.key(),id,i.page().snapshot(),i.page().mutableRanges());nativeViews.put(id++,i.page().snapshot());}
  var c=ct.frames().getFirst();session.register(c.key(),id,c.frame().snapshot(),c.frame().mutableRanges());nativeViews.put(id,c.frame().snapshot());
  int[] counts={0,0,0};
  for(int n=1;n<5;n++)NativeSourceFramePlan.publishAll(List.of(scene.prepare(actors.frames().get(n)),connected.prepare(List.of(ct.frames().get(n)))),(sha,keys,revs,rect,bytes)->{
   if(keys.length!=46)throw new AssertionError("partial source family transaction");
   var delimiter=new ClientboundBundleDelimiterPacket();
   var info=BundlerInfo.createForPacket(GamePacketTypes.CLIENTBOUND_BUNDLE,ClientboundBundlePacket::new,delimiter);
   var nativeReceiver=info.startPacketBundling(delimiter);int expected=0;
   for(int i=0;i<keys.length;i++)for(int j=0;j<bytes[i].length;j++){
    int mid=session.mapId(keys[i]);int at=4*j;byte[] b=bytes[i][j];
    var packet=new ClientboundMapItemDataPacket(new MapId(mid),(byte)0,true,Optional.empty(),Optional.of(new MapPatch(rect[i][at],rect[i][at+1],rect[i][at+2],rect[i][at+3],b)));
    var buf=new RegistryFriendlyByteBuf(Unpooled.buffer(),RegistryAccess.EMPTY);
    try{
     ClientboundMapItemDataPacket.STREAM_CODEC.encode(buf,packet);counts[2]+=buf.readableBytes();
     var decoded=ClientboundMapItemDataPacket.STREAM_CODEC.decode(buf);
     if(buf.isReadable()||decoded.mapId().id()!=mid||!decoded.locked()||decoded.decorations().isPresent())throw new AssertionError("native exact locked map envelope");
     var d=decoded.colorPatch().orElseThrow();if(d.startX()!=rect[i][at]||d.startY()!=rect[i][at+1]||d.width()!=rect[i][at+2]||d.height()!=rect[i][at+3]||!Arrays.equals(d.mapColors(),b))throw new AssertionError("native patch changed during codec roundtrip");
     if(nativeReceiver.addPacket(decoded)!=null)throw new AssertionError("native bundle prematurely committed");expected++;
    }finally{buf.release();}
   }
   if(!(nativeReceiver.addPacket(delimiter) instanceof ClientboundBundlePacket committed))throw new AssertionError("missing native bundle");
   int received=0;for(var pkt:committed.subPackets()){
    var p=(ClientboundMapItemDataPacket)pkt;var d=p.colorPatch().orElseThrow();byte[] view=nativeViews.get(p.mapId().id());
    for(int y=0;y<d.height();y++)System.arraycopy(d.mapColors(),y*d.width(),view,(d.startY()+y)*128+d.startX(),d.width());received++;
   }
   if(received!=expected)throw new AssertionError("native bundle packet count");counts[0]++;counts[1]+=received;
   long[] ack=NativeOriginalSceneCohortObservedProof.send(session,sha,keys,revs,rect,bytes);
   for(String k:keys)if(!Arrays.equals(nativeViews.get(session.mapId(k)),session.snapshot(k).colors()))throw new AssertionError("native wire map result differs from host committed source view");return ack;
  });
  if(counts[0]!=4)throw new AssertionError("native source family split");
  System.out.printf("PASS actual stock packet codecs: 46 stable maps, %d complete bundles, %d exact map packets, %d encoded bytes; every native reconstructed source map matches host snapshot; no game/GPU.%n",counts[0],counts[1],counts[2]);
 }
}
