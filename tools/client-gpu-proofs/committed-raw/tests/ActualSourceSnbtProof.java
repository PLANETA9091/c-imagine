package dev.cim.f2v;
import java.nio.file.*;
public final class ActualSourceSnbtProof {
 public static void main(String[] args)throws Exception{
  var p=Path.of(args[0]);int n=0;
  for(String step:new String[]{"blank","fill"}){
   String text=Files.readString(p.resolve(step+"-original-response.txt"));
   String raw=text.lines().filter(l->l.startsWith("native-raw-action-row\t")).findFirst().orElseThrow();
   String snbt=text.lines().filter(l->l.startsWith(step.equals("blank")?"placedbe\t":"usedbe\t")).findFirst().orElseThrow().split("\t",2)[1];
   String wanted=raw.split("\t")[16];String actual=NativeRawPaperCommitAdapter.canonicalSnbt(snbt);
   if(!wanted.equals(actual))throw new AssertionError(step+" expected="+wanted+" actual="+actual);n++;
   System.out.println("actual original "+step+" canonical typed SNBT matches independently logged native action hash");
  }
  System.out.println("ACTUAL_SOURCE_SNBT_PROOF checks="+n);
 }
}
