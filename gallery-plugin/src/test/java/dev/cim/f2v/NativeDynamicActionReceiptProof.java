package dev.cim.f2v;
import java.io.IOException;
import java.util.*;
public final class NativeDynamicActionReceiptProof {
 static int n;
 static void check(boolean b){if(!b)throw new AssertionError("case "+n);n++;}
 static final UUID WORLD=UUID.fromString("12345678-0000-4000-8000-000000000001"),NONCE=UUID.fromString("12345678-0000-4000-8000-000000000002");
 static final NativeDynamicActionReceipt.Cell POS=new NativeDynamicActionReceipt.Cell(17,180,-2),OTHER=new NativeDynamicActionReceipt.Cell(18,180,-2);
 static final String STATE="test:dynamic[facing=west]";
 static final Map<NativeDynamicActionReceipt.Cell,String> EXPECTED=Map.of(POS,STATE,OTHER,STATE);
 static String row(UUID world,UUID nonce,NativeDynamicActionReceipt.Cell pos,String state,String emission,String nbt,String aux){
  return "native-dynamic-context\t"+world+"\t"+nonce+"\t"+pos.x()+"\t"+pos.y()+"\t"+pos.z()+"\t"+state+"\t"+emission+"\t"+nbt+"\t"+aux;
 }
 static String valid(){return row(WORLD,NONCE,POS,STATE,"15","CgABAgM=","CgQABQ==");}
 static void reject(String text)throws Exception{try{NativeDynamicActionReceipt.parse(text,WORLD,NONCE,EXPECTED);throw new AssertionError("accepted "+text.substring(0,Math.min(100,text.length())));}catch(IOException ok){n++;}}
 public static void main(String[] args)throws Exception{
  var r=NativeDynamicActionReceipt.parse("use-result\titem-on\n"+valid()+"\nblockacted\t1",WORLD,NONCE,EXPECTED);
  check(r.size()==1);var obs=r.get(POS);check(obs.world().equals(WORLD)&&obs.nonce().equals(NONCE)&&obs.cell().equals(POS));check(obs.state().equals(STATE)&&obs.emission()==15);
  check(Arrays.equals(obs.nativeEntityNbt(),new byte[]{10,0,1,2,3}));check(Arrays.equals(obs.nativeCellAuxNbt(),new byte[]{10,4,0,5}));
  var a=obs.nativeEntityNbt();a[0]=0;check(obs.nativeEntityNbt()[0]==10);var b=obs.nativeCellAuxNbt();b[0]=0;check(obs.nativeCellAuxNbt()[0]==10);
  var c=obs.entityCell();check(c.x()==17&&c.y()==180&&c.z()==-2&&Arrays.equals(c.nativeEntityNbt(),obs.nativeEntityNbt()));
  check(NativeDynamicActionReceipt.parse("legacy-row",WORLD,NONCE,EXPECTED).isEmpty());
  var second=row(WORLD,NONCE,OTHER,STATE,"0","CgABAgM=","-");
  var rs=NativeDynamicActionReceipt.parse(valid()+"\n"+second,WORLD,NONCE,EXPECTED);check(rs.size()==2);check(rs.get(OTHER).emission()==0&&rs.get(OTHER).nativeCellAuxNbt()==null);
  reject(valid()+"\n"+valid());reject(valid()+"\t");reject(valid().substring(0,valid().lastIndexOf('\t')));
  reject(row(NONCE,NONCE,POS,STATE,"15","CgABAgM=","-"));reject(row(WORLD,WORLD,POS,STATE,"15","CgABAgM=","-"));
  reject(row(WORLD,NONCE,new NativeDynamicActionReceipt.Cell(19,180,-2),STATE,"15","CgABAgM=","-"));reject(row(WORLD,NONCE,POS,"test:other","15","CgABAgM=","-"));
  for(String e:List.of("-1","16","NaN",""))reject(row(WORLD,NONCE,POS,STATE,e,"CgABAgM=","-"));
  for(String payload:List.of("-","","not base64","CgABAgM","A".repeat(350000)))reject(row(WORLD,NONCE,POS,STATE,"15",payload,"-"));
  reject(row(WORLD,NONCE,POS,STATE,"15","CgABAgM=","?"));reject(valid().replace("\t17\t","\tinvalid\t"));
  reject(valid()+"\n"+row(WORLD,WORLD,OTHER,STATE,"0","CgABAgM=","-"));
  System.out.println("CIM action-bound original context receipt PASS "+n+" pure transport assertions");
 }
}
