package dev.cim.f2v;
import java.io.*;
import java.util.*;
import java.util.function.Function;
public final class NativeDynamicActionColumnWireProof{
 static final UUID W=UUID.fromString("12345678-1000-4000-8000-000000000001"),N=UUID.fromString("12345678-1000-4000-8000-000000000002");
 static final NativeLightWire.Field FIELD=new NativeLightWire.Field(W.toString(),0,0,176,16,false);
 static final byte[] ENTITY={10,0,1,2,3},AUX={10,3,4,0,5};
 static int checks,op=6;
 static void check(boolean b){if(!b)throw new AssertionError("case "+checks);checks++;}
 static byte[] blob(DataInputStream d)throws IOException{int len=d.readInt();return d.readNBytes(len);}
 static NativeDynamicActionReceipt.Observation obs(UUID world,int x,int y,int z,byte[] aux){return new NativeDynamicActionReceipt.Observation(world,N,new NativeDynamicActionReceipt.Cell(x,y,z),"test:dynamic",aux==null?0:15,ENTITY,aux);}
 static List<NativeLightWire.ActionColumn> cols(List<NativeDynamicActionReceipt.Observation> center){
  var out=new ArrayList<NativeLightWire.ActionColumn>();for(int z=-1;z<=1;z++)for(int x=-1;x<=1;x++){boolean c=x==0&&z==0;out.add(new NativeLightWire.ActionColumn(new NativeLightWire.Column(x,z,List.of(new byte[16])),c,c?center:List.of()));}return out;
 }
 static byte[] inspect(byte[] input){
  try(var d=new DataInputStream(new ByteArrayInputStream(input))){
   check(d.readInt()==0x43494d42&&d.readInt()==1&&d.readUnsignedByte()==op);
   check(d.readUTF().equals(W.toString()));check(d.readInt()==0&&d.readInt()==0);
   long rev=d.readLong();long prior=d.readLong();check((op==6?prior==-1:prior==1)&&d.readInt()==176&&d.readInt()==16&&!d.readBoolean());
   if(op==7)check(d.readInt()==0);check(d.readInt()==9);int complete=0;
   for(int i=0;i<9;i++){
    int x=d.readInt(),z=d.readInt();if(op==6){check(d.readInt()==1);check(blob(d).length==16);}
    boolean c=d.readBoolean();if(!c)continue;complete++;check(x==0&&z==0);check(d.readInt()==2);
    check(d.readInt()==0&&d.readInt()==180&&d.readInt()==0);check(Arrays.equals(blob(d),ENTITY));check(d.readBoolean());check(Arrays.equals(blob(d),AUX));
    check(d.readInt()==1&&d.readInt()==180&&d.readInt()==0);check(Arrays.equals(blob(d),ENTITY));check(!d.readBoolean());
   }
   check(complete==1&&d.read()==-1);var out=new ByteArrayOutputStream();try(var w=new DataOutputStream(out)){w.writeInt(0x43494d42);w.writeInt(1);w.writeByte(1);w.writeLong(rev);w.writeBoolean(true);w.writeInt(10);w.writeInt(13);w.writeInt(2);w.writeInt(7);w.writeDouble(0.1);w.writeInt(0);w.writeInt(0);}return out.toByteArray();
  }catch(IOException ex){throw new UncheckedIOException(ex);}
 }
 static void reject(List<NativeLightWire.ActionColumn> c)throws Exception{try{NativeLightWire.fullActionContext(FIELD,3,c);throw new AssertionError("expected rejection");}catch(IOException accepted){checks++;}}
 public static void main(String[] args)throws Exception{
  var a=obs(W,0,180,0,AUX);var b=obs(W,1,180,0,null);var c=cols(List.of(a,b));
  System.getProperties().put(NativeLightWire.KEY,(Function<byte[],byte[]>)NativeDynamicActionColumnWireProof::inspect);
  System.setProperty("cim.native.light.context.version","1");System.setProperty("cim.native.light.action.context.version","1");
  check(NativeLightWire.fullActionContext(FIELD,1,c).revision()==1);op=7;check(NativeLightWire.deltaActionContext(FIELD,1,2,List.of(),c).changedStates()==2);
  reject(cols(List.of(a,a)));reject(cols(List.of(a,obs(UUID.randomUUID(),1,180,0,null))));reject(cols(List.of(a,obs(W,16,180,0,null))));reject(cols(List.of(a,obs(W,1,200,0,null))));reject(c.subList(0,8));
  System.clearProperty("cim.native.light.action.context.version");reject(c);System.getProperties().remove(NativeLightWire.KEY);System.clearProperty("cim.native.light.context.version");
  System.out.println("CIM dynamic per-cell native action column wire PASS "+checks+" pure transport assertions");
 }
}
