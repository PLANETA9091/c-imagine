package dev.cim.renderir;
import java.nio.file.*;
import java.util.*;
import io.netty.buffer.Unpooled;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData.MapPatch;
import static dev.cim.renderir.ResidentScenePage.*;
/** Actual stock 26.3 MapPatch codec roundtrip of production-style raw page
 * transactions across 3 actual source scene tile lineages. No graphics. */
public class ResidentSceneNativeCodecProof {
 public static void main(String[] args)throws Exception{
  net.minecraft.SharedConstants.tryDetectVersion();net.minecraft.server.Bootstrap.bootStrap();
  Path source=Path.of(args[0]);byte[] palette=Files.readAllBytes(Path.of(args[1]));
  var dirs=Files.list(source).filter(Files::isDirectory).filter(p->p.getFileName().toString().startsWith("tile-")).sorted().toList();
  String[] phases={"baseline","state-edit","neighbor-edit","diagonal-edit","restore"};
  UUID w=new UUID(1,2),s=new UUID(1,3);long payload=0,wire=0;int patches=0,cohorts=0,k=0;
  Map<Identity,ResidentScenePage> current=new LinkedHashMap<>();
  Map<Identity,Publication> pubs=new LinkedHashMap<>();
  for(Path dir:dirs){Identity id=new Identity(w,s,"actual-source-registry",k,0,0);ResidentScenePage p=ResidentScenePage.read(id,Files.readAllBytes(dir.resolve(phases[0]+".map")),palette,77600);current.put(id,p);
   Publication pub=new Publication(id,new UUID(4,k),200+k++);pubs.put(id,pub);pub.commit(pub.prepare(p));}
  for(int phase=1;phase<5;phase++){
   Map<Identity,ResidentScenePage> expected=new LinkedHashMap<>();Map<Cell,Optical> delta=new LinkedHashMap<>();long epoch=-1;k=0;
   for(var e:current.entrySet()){
    ResidentScenePage old=e.getValue(),next=ResidentScenePage.read(e.getKey(),Files.readAllBytes(dirs.get(k++).resolve(phases[phase]+".map")),palette,77600);expected.put(e.getKey(),next);epoch=next.epoch();
    for(int i=0;i<next.count();i++){Cell pos=next.coordinate(i);Optical fact=next.optical(pos);if(fact.packedStateSkyBlock()==0||fact.equals(old.optical(pos)))continue;Optical prior=delta.putIfAbsent(pos,fact);if(prior!=null&&!prior.equals(fact))throw new AssertionError("actual source overlap");}
   }
   var changes=delta.entrySet().stream().map(e->new Update(e.getKey(),e.getValue())).toList();
   var next=ResidentScenePage.cohort(current.values(),epoch,changes);
   var entries=new ArrayList<ResidentNativeMapTransport.Entry>();
   for(var e:next.entrySet()){
    var pub=pubs.get(e.getKey());var plan=pub.prepare(e.getValue());entries.add(new ResidentNativeMapTransport.Entry(pub,plan));
    byte[] decoded=current.get(e.getKey()).rawBytes();
    for(Patch p:plan.patches()){
     MapPatch q=ResidentNativeMapTransport.nativePatch(p);var buf=Unpooled.buffer();
     try{MapPatch.STREAM_CODEC.encode(buf,Optional.of(q));wire+=buf.readableBytes();var r=MapPatch.STREAM_CODEC.decode(buf).orElseThrow();
      if(buf.isReadable()||r.startX()!=q.startX()||r.startY()!=q.startY()||r.width()!=q.width()||r.height()!=q.height()||!Arrays.equals(r.mapColors(),q.mapColors()))throw new AssertionError("native MapPatch codec");
      for(int y=0;y<r.height();y++)System.arraycopy(r.mapColors(),y*r.width(),decoded,(y+r.startY())*128+r.startX(),r.width());
      payload+=r.mapColors().length;patches++;
     }finally{buf.release();}
    }
    if(!Arrays.equals(decoded,expected.get(e.getKey()).rawBytes()))throw new AssertionError("exact stock native source page");
   }
   var bundle=ResidentNativeMapTransport.bundle(entries);int count=0;for(var q:bundle.subPackets())count++;
   if(count!=entries.stream().mapToInt(e->e.plan().patches().size()).sum())throw new AssertionError("actual native cohort bundle");
   for(var e:entries)e.publication().commit(e.plan());current=next;cohorts++;
  }
  System.out.printf("PASS actual stock native packet codec source cohorts=%d tiles=%d patches=%d rawPayloadBytes=%d nativeMapPatchCodecBytes=%d fullPageEquivalent=%d%n",cohorts,dirs.size(),patches,payload,wire,dirs.size()*cohorts*16384);
 }
}
