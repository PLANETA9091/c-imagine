package dev.cim.f2v;
import java.io.*;
import java.util.*;
import java.util.function.Function;
/** Detached opaque-byte transport proof. Does not fabricate or interpret original NBT. */
public final class NativeDynamicContextWireProof {
 static int checks;static void check(boolean b){if(!b)throw new AssertionError("case "+checks);checks++;}
 static byte[] readBlob(DataInputStream d)throws IOException{int n=d.readInt();return d.readNBytes(n);}
 static int expected=4;
 static byte[] originalEntity={10,0,1,2,3},originalAux={10,4,0,5};
 static byte[] inspect(byte[] data){
  try(var d=new DataInputStream(new ByteArrayInputStream(data))){
   check(d.readInt()==0x43494d42&&d.readInt()==1);
   check(d.readUnsignedByte()==expected);check(d.readUTF().equals("test-world"));check(d.readInt()==0&&d.readInt()==0);
   long rev=d.readLong();long prior=d.readLong();check(d.readInt()==176&&d.readInt()==16&&!d.readBoolean());
   if(expected==5)check(d.readInt()==0);
   check(d.readInt()==9);int complete=0;
   for(int i=0;i<9;i++){
    int x=d.readInt(),z=d.readInt();
    if(expected!=5){check(d.readInt()==1);check(readBlob(d).length==16);}
    if(expected==0)continue;
    boolean context=d.readBoolean();if(!context)continue;complete++;check(x==0&&z==0);check(d.readInt()==1);
    check(d.readInt()==0&&d.readInt()==180&&d.readInt()==0);
    check(Arrays.equals(readBlob(d),originalEntity));check(d.readBoolean());check(Arrays.equals(readBlob(d),originalAux));
   }
   check(complete==(expected==0?0:1));check(d.read()==-1);check((expected==5?prior==1:prior==-1));
   var out=new ByteArrayOutputStream();try(var w=new DataOutputStream(out)){w.writeInt(0x43494d42);w.writeInt(1);w.writeByte(1);w.writeLong(rev);w.writeBoolean(true);w.writeInt(10);w.writeInt(13);w.writeInt(1);w.writeInt(7);w.writeDouble(0.1);w.writeInt(0);w.writeInt(0);}
   return out.toByteArray();
  }catch(IOException ex){throw new UncheckedIOException(ex);}
 }
 public static void main(String[] args)throws Exception{
  var f=new NativeLightWire.Field("test-world",0,0,176,16,false);
  var source=new ArrayList<NativeLightWire.Column>();var plain=new ArrayList<NativeLightWire.Column>();
  byte[] entity=originalEntity.clone(),aux=originalAux.clone();var context=new NativeLightWire.ColumnContext(true,List.of(new NativeLightWire.ContextCell(0,180,0,entity)),aux);entity[0]=0;aux[0]=0;
  check(context.cells().get(0).nativeEntityNbt()[0]==10);byte[] leaked=context.nativeAuxCompoundNbt();leaked[0]=0;check(context.nativeAuxCompoundNbt()[0]==10);
  for(int z=-1;z<=1;z++)for(int x=-1;x<=1;x++){var c=new NativeLightWire.Column(x,z,List.of(new byte[16]));plain.add(c);source.add(x==0&&z==0?new NativeLightWire.Column(x,z,c.sections(),context):c);}
  System.getProperties().put(NativeLightWire.KEY,(Function<byte[],byte[]>)NativeDynamicContextWireProof::inspect);
  System.setProperty("cim.native.light.context.version","1");
  check(NativeLightWire.full(f,1,source).revision()==1);expected=5;check(NativeLightWire.deltaWithContext(f,1,2,List.of(),source).changedStates()==1);
  expected=0;check(NativeLightWire.full(f,3,plain).revision()==3);
  try{NativeLightWire.deltaWithContext(f,1,2,List.of(),source.subList(0,8));throw new AssertionError("missing context columns");}catch(IOException accepted){checks++;}
  System.clearProperty("cim.native.light.context.version");
  try{NativeLightWire.full(f,1,source);throw new AssertionError("legacy source accepted context");}catch(IOException accepted){checks++;}
  System.getProperties().remove(NativeLightWire.KEY);
  System.out.println("CIM dynamic context wire front proof PASS "+checks+" pure transport assertions");
 }
}
