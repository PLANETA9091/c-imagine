package dev.cim.live;
import java.io.*;import java.security.MessageDigest;import java.util.*;
/** Canonical typed native NBT identity. NBT compounds are unordered; two
 * real original source serializers can emit different entry order. Keep
 * all tag types, names, ordered list/array values and exact primitive bits.
 * No comparison of pretty SNBT strings or untyped JSON. */
final class NativeRawNbtCanonical {
 private static final int MAX=262144,DEPTH=64;
 static String sha(byte[] raw)throws IOException{
  if(raw==null||raw.length==0||raw.length>MAX)throw new IOException("native NBT extent");
  try(var in=new DataInputStream(new ByteArrayInputStream(raw));var bytes=new ByteArrayOutputStream();var out=new DataOutputStream(bytes)){
   int type=in.readUnsignedByte();if(type!=10)throw new IOException("native NBT root must be compound");out.writeByte(type);out.writeUTF(in.readUTF());payload(type,in,out,0);
   if(in.available()!=0||bytes.size()!=raw.length)throw new IOException("native NBT tail/extent");
   try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes.toByteArray()));}catch(java.security.NoSuchAlgorithmException e){throw new IOException(e);}
  }
 }
 record Entry(int type,byte[] payload){}
 private static int length(DataInputStream in,int stride)throws IOException{int n=in.readInt();if(n<0||n>MAX||stride>0&&(long)n*stride>in.available())throw new IOException("native NBT list/array extent");return n;}
 private static void copy(DataInputStream in,DataOutputStream out,int n)throws IOException{if(n<0||n>in.available())throw new EOFException("native tag extent");byte[] b=in.readNBytes(n);out.write(b);}
 private static void payload(int type,DataInputStream in,DataOutputStream out,int depth)throws IOException{
  if(depth>DEPTH)throw new IOException("native NBT nesting");
  switch(type){
   case 1->copy(in,out,1);case 2->copy(in,out,2);case 3,5->copy(in,out,4);case 4,6->copy(in,out,8);
   case 7->{int n=length(in,1);out.writeInt(n);copy(in,out,n);}
   case 8->out.writeUTF(in.readUTF());
   case 9->{int item=in.readUnsignedByte();int n=length(in,0);if(item>12||item==0&&n!=0)throw new IOException("native NBT list type");out.writeByte(item);out.writeInt(n);for(int i=0;i<n;i++)payload(item,in,out,depth+1);}
   case 10->{var entries=new TreeMap<String,Entry>();while(true){int item=in.readUnsignedByte();if(item==0)break;if(item>12)throw new IOException("native compound type");String key=in.readUTF();var bytes=new ByteArrayOutputStream();try(var value=new DataOutputStream(bytes)){payload(item,in,value,depth+1);}
    if(entries.put(key,new Entry(item,bytes.toByteArray()))!=null)throw new IOException("duplicate native compound key");}
    for(var e:entries.entrySet()){out.writeByte(e.getValue().type);out.writeUTF(e.getKey());out.write(e.getValue().payload);}out.writeByte(0);}
   case 11->{int n=length(in,4);out.writeInt(n);copy(in,out,n*4);}
   case 12->{int n=length(in,8);out.writeInt(n);copy(in,out,n*8);}
   default->throw new IOException("unknown native NBT tag type");
  }
 }
}
