package dev.cim.renderir;
import java.nio.file.*;
import java.util.*;
import static dev.cim.renderir.ResidentScenePage.*;
/** Actual source-authentic raw page transaction and per-viewer cohort proof. */
public class ResidentScenePageProof {
 static int checks=0;static void check(boolean b,String m){checks++;if(!b)throw new AssertionError(m);}
 static void refuses(Runnable r,String why){try{r.run();}catch(IllegalArgumentException ex){checks++;return;}throw new AssertionError(why);}
 static ResidentScenePage read(Identity id,Path file,byte[] palette)throws Exception{return ResidentScenePage.read(id,Files.readAllBytes(file),palette,77600);}
 public static void main(String[] args)throws Exception{
  Path source=Path.of(args[0]);byte[] palette=Files.readAllBytes(Path.of(args[1]));
  var dirs=Files.list(source).filter(Files::isDirectory).filter(p->p.getFileName().toString().startsWith("tile-")).sorted().toList();
  if(dirs.isEmpty())dirs=List.of(source);
  String[] phases={"baseline","state-edit","neighbor-edit","diagonal-edit","restore"};
  UUID world=UUID.fromString("11111111-2222-3333-4444-555555555555"),scene=UUID.fromString("11111111-2222-3333-4444-555555555556");
  String generation="actual-original-source-registry-a1b1eddc6f9a308cd1581daec40f0d7a2b654c352a90c910b609767cd96131f5";
  Map<Identity,ResidentScenePage> current=new LinkedHashMap<>();
  Map<Identity,Publication> a=new LinkedHashMap<>(),b=new LinkedHashMap<>();
  int k=0;
  for(Path dir:dirs){Identity id=new Identity(world,scene,generation,k,0,0);ResidentScenePage p=read(id,dir.resolve(phases[0]+".map"),palette);current.put(id,p);
   a.put(id,new Publication(id,new UUID(0,100+k),100+k));b.put(id,new Publication(id,new UUID(1,100+k),200+k));k++;
   var first=a.get(id).prepare(p);check(first.patches().size()==1&&first.patches().get(0).rawMapSymbols().length==16384,"initial full actual page");
   check(a.get(id).publishedSha()==null,"publication not advanced before native success");a.get(id).commit(first);check(a.get(id).publishedSha().equals(p.sha256()),"native success advances");
  }
  long totalBytes=0;int transitions=0,overlap=0;
  for(int phase=1;phase<5;phase++){
   Map<Identity,ResidentScenePage> expected=new LinkedHashMap<>();Map<Cell,Optical> delta=new LinkedHashMap<>(),rawKnown=new LinkedHashMap<>();long epoch=-1;
   k=0;
   for(var e:current.entrySet()){
    ResidentScenePage old=e.getValue(),next=read(e.getKey(),dirs.get(k++).resolve(phases[phase]+".map"),palette);
    expected.put(e.getKey(),next);if(epoch<0)epoch=next.epoch();else check(epoch==next.epoch(),"actual common epoch");
    for(int i=0;i<next.count();i++){
     Cell cell=next.coordinate(i);Optical fact=next.optical(cell),prev=old.optical(cell);if(fact.packedStateSkyBlock()==0)continue;
     Optical prior=rawKnown.putIfAbsent(cell,fact);if(prior!=null){check(prior.equals(fact),"actual overlapping known source cells");overlap++;}
     if(!prev.equals(fact)){Optical d=delta.putIfAbsent(cell,fact);check(d==null||d.equals(fact),"actual overlapping raw change agreement");}
    }
   }
   List<Update> updates=delta.entrySet().stream().map(e->new Update(e.getKey(),e.getValue())).toList();
   Map<Identity,ResidentScenePage> next=ResidentScenePage.cohort(current.values(),epoch,updates);
   for(var e:next.entrySet()){
    Identity id=e.getKey();ResidentScenePage old=current.get(id),target=e.getValue(),exp=expected.get(id);
    check(Arrays.equals(target.rawBytes(),exp.rawBytes()),"exact actual source native page reconstruction "+phase+" "+id.tileX());
    check(target.immutableSha256().equals(old.immutableSha256()),"immutable actual source program");
    var pub=a.get(id);var plan=pub.prepare(target);check(pub.publishedSha().equals(old.sha256()),"prepare not commit");
    check(Arrays.equals(ResidentScenePage.applyPatches(old.rawBytes(),plan.patches()),target.rawBytes()),"actual raw patch exact");
    totalBytes+=plan.patches().stream().mapToInt(p->p.rawMapSymbols().length).sum();pub.commit(plan);
    refuses(()->pub.commit(plan),"same publication replay refused");
    // Viewer B receives only phase2 and phase4, with independent lineage.
    if(phase==2||phase==4){var bp=b.get(id);var q=bp.prepare(target);byte[] prev=phase==2?new byte[16384]:read(id,dirs.get(id.tileX()).resolve(phases[2]+".map"),palette).rawBytes();
     check(Arrays.equals(ResidentScenePage.applyPatches(prev,q.patches()),target.rawBytes()),"delayed independent viewer exact");
     refuses(()->bp.commit(plan),"different viewer frame/map lineage refused");bp.commit(q);}
    refuses(()->old.update(old.epoch(),List.of()),"stale source epoch refused");
    refuses(()->target.update(target.epoch()+1,List.of(new Update(new Cell(Integer.MAX_VALUE,0,0),new Optical(0,0,0)))),"outside tile refused");
    byte[] corrupt=target.rawBytes();corrupt[0]=palette[(index(palette,corrupt[0])+1)%palette.length];
    refuses(()->ResidentScenePage.read(id,corrupt,palette,77600),"corrupt header refused");
   }
   current=next;transitions++;
  }
  System.out.printf("PASS actual source resident cohort tiles=%d phases=%d checks=%d overlappingKnownControls=%d incrementalRawPayload=%d fullPageEquivalent=%d%n",dirs.size(),transitions,checks,overlap,totalBytes,dirs.size()*transitions*16384);
 }
 static int index(byte[] p,byte v){for(int i=0;i<p.length;i++)if(p[i]==v)return i;throw new IllegalArgumentException();}
}
