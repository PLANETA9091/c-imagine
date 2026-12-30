package dev.cim.f2v;
import java.util.*;import java.io.*;
public class NativeRawActionReceiptProof{
 static int n;static void check(boolean b,String why){n++;if(!b)throw new AssertionError(why);}
 interface IO{void run()throws Exception;}
 static void deny(IO f)throws Exception{boolean refused=false;try{f.run();}catch(IOException e){refused=true;}check(refused,"refusal expected");}
 static String sha="a".repeat(64),state="create:copycat_step[facing=north,half=bottom,waterlogged=false]",air="minecraft:air";
 static String row="native-raw-action-row\t0\t96\t0\t48309\t"+state+"\t45903\t0\t0\t"+sha+"\t"+sha+"\t1\t"+air+"\t0\t0\t0\t-\t"+sha+"\n";
 static String answer(UUID w,UUID a,String body,int count){return "use-result\titem-on\tCONSUME\tfalse\t-\n"+"native-raw-action\t"+w+"\t"+a+"\t"+count+"\t"+NativeRawActionReceipt.sha(body)+"\n"+body;}
 public static void main(String[] args)throws Exception{
  var world=UUID.randomUUID();var nonce=UUID.randomUUID();var session=UUID.randomUUID();var msg=answer(world,nonce,row,1);
  var receipt=NativeRawActionReceipt.parse(msg,world,nonce);check(receipt.rows().size()==1,"row count");
  deny(()->NativeRawActionReceipt.parse(msg,world,UUID.randomUUID()));deny(()->NativeRawActionReceipt.parse(msg.replace("45903","45904"),world,nonce));
  deny(()->NativeRawActionReceipt.parse(answer(world,nonce,row+row,2),world,nonce));deny(()->NativeRawActionReceipt.parse(answer(world,nonce,row,2),world,nonce));
  check(NativeRawActionReceipt.parse("use-result\titem-on",world,nonce)==null,"no receipt is no evidence");
  var oldPhysical=new CommittedRawDelta.Physical(CommittedRawDelta.Kind.CUSTOM_COPYCAT,CommittedRawDelta.RawOnlyModel.NONE,UUID.randomUUID(),sha,"0,0,0,1,.5,.5",Map.of(23,UUID.randomUUID()));
  var airPhysical=new CommittedRawDelta.Physical(CommittedRawDelta.Kind.AIR,CommittedRawDelta.RawOnlyModel.NONE,null,null,null,Map.of());
  var oldFact=new CommittedRawDelta.Fact(48309,state,45903,0,0,sha,oldPhysical);var newFact=new CommittedRawDelta.Fact(1,air,0,0,0,sha,airPhysical);
  var p=receipt.rows().getFirst().at();var revisions=Map.of(new OwnerRawTileGate.Column(0,0),2L);
  var valid=new NativeRawActionReceipt.Accepted(world,session,nonce,1,Map.of(p,oldFact),Map.of(p,newFact),revisions);
  var d=NativeRawActionReceipt.bind(receipt,valid);check(d.sequence()==2&&d.edits().size()==1,"accepted actual target envelope");
  deny(()->NativeRawActionReceipt.bind(receipt,new NativeRawActionReceipt.Accepted(world,session,nonce,1,Map.of(),Map.of(),revisions)));
  deny(()->NativeRawActionReceipt.bind(receipt,new NativeRawActionReceipt.Accepted(world,session,nonce,1,Map.of(p,oldFact),Map.of(p,oldFact),revisions)));
  deny(()->NativeRawActionReceipt.bind(receipt,new NativeRawActionReceipt.Accepted(world,session,UUID.randomUUID(),1,Map.of(p,oldFact),Map.of(p,newFact),revisions)));
  System.out.println("NATIVE_ACTION_RECEIPT_PROOF checks="+n+" controlledAuthorityOnly=true");
 }
}
