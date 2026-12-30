package dev.cim.f2v;
import java.nio.file.*;import java.util.*;
/** Actual original headless use-on/break replies, private controlled physical
 * envelope only; full Paper source/recipient runtime remains separate. */
class NativeRawActionReceiptActualProof{
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 public static void main(String[] args)throws Exception{
  Path source=Path.of(args[0]);NativeRawActionReceipt.Row last=null;int rows=0,canonical=0,optical=0;
  UUID world=UUID.fromString("12345678-1000-4000-8000-000000000054");
  for(String name:List.of("blank","fill","mine")){
   String reply=Files.readString(source.resolve(name+"-original-response.txt"));String[] head=reply.lines().filter(l->l.startsWith("native-raw-action\t")).findFirst().orElseThrow().split("\t",-1);
   var r=NativeRawActionReceipt.parse(reply,world,UUID.fromString(head[2]));check(r!=null&&r.rows().size()==1,"actual source receipt");
   var row=r.rows().getFirst();rows++;if(last!=null)check(last.after().equals(row.before())&&last.at().equals(row.at()),"actual source before/after chain");
   for(String line:reply.lines().filter(l->l.startsWith("native-dynamic-context\t")).toList()){
    var fields=line.split("\t",-1);check(row.after().entitySha().equals(NativeRawNbtCanonical.sha(Base64.getDecoder().decode(fields[8]))),"canonical native ledger exact");canonical++;
   }
   if(row.before().opticsSha().equals(row.after().opticsSha()))optical++;last=row;
  }
  check(rows==3&&canonical==2&&optical==3,"actual source optical and native identity proof");
  System.out.println("ACTUAL_SOURCE_TARGET_WIRE rows="+rows+" canonicalOriginalLedgerMatches="+canonical+" opticalUnchanged="+optical+" actualPaperPhysicalCommit=false");
 }
}
