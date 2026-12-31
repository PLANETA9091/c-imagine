package dev.cim.renderir;
import java.nio.file.*;
import java.util.*;
import static dev.cim.renderir.ResidentScenePage.*;
/** Actual original source moving Sable rendered pose rows, held private QA
 * source authority not live clock target-bound; exact raw scene updates. */
public class ResidentSceneMovingPageProof {
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 static void refuses(Runnable r){try{r.run();}catch(IllegalArgumentException ex){return;}throw new AssertionError("invalid moving delta accepted");}
 public static void main(String[] args)throws Exception{
  Path d=Path.of(args[0]);byte[] pal=Files.readAllBytes(Path.of(args[1]));
  var id=new Identity(new UUID(1,2),new UUID(3,4),"actual-source-Sable-generation8d465813",0,0,0);
  String[] frames={"frame352.map","frame387.map","frame460.map","frame512.map"};
  var current=read(id,Files.readAllBytes(d.resolve(frames[0])),pal,77600);int bytes=0,patches=0;
  for(int f=1;f<frames.length;f++){
   var old=current;var exp=read(id,Files.readAllBytes(d.resolve(frames[f])),pal,77600);
   var raw=new ArrayList<Update>();for(int j=0;j<exp.count();j++){Cell c=exp.coordinate(j);if(!old.optical(c).equals(exp.optical(c)))raw.add(new Update(c,exp.optical(c)));}
   byte[] pose=exp.rawPoseRow().orElseThrow();
   var next=old.update(exp.epoch(),raw,pose);
   check(Arrays.equals(next.rawBytes(),exp.rawBytes()),"exact actual moving source page");
   var pp=patches(old.rawBytes(),next.rawBytes());bytes+=pp.stream().mapToInt(x->x.rawMapSymbols().length).sum();patches+=pp.size();
   check(Arrays.equals(applyPatches(old.rawBytes(),pp),exp.rawBytes()),"exact actual moving raw patch");
   byte[] bad=pose.clone();bad[0]=pal[(index(pal,bad[0])+1)%pal.length];
   refuses(()->old.update(exp.epoch(),raw,bad));refuses(()->next.update(exp.epoch()+1,List.of(),old.rawPoseRow().orElseThrow()));
   check(old.immutableSha256().equals(next.immutableSha256()),"source original geometry unchanged");current=next;
  }
  System.out.printf("PASS actual moving native Sable pose+raw page transactions=%d patches=%d incrementalRawBytes=%d fullPageEquivalent=%d invalidPoseControls=%d%n",frames.length-1,patches,bytes,(frames.length-1)*16384,(frames.length-1)*2);
 }
 static int index(byte[] p,byte v){for(int i=0;i<p.length;i++)if(p[i]==v)return i;throw new IllegalArgumentException();}
}
