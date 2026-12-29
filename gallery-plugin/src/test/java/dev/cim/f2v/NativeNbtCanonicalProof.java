package dev.cim.f2v;
import java.io.*;
import java.util.*;
public final class NativeNbtCanonicalProof {
 static int n;
 static void check(boolean b){if(!b)throw new AssertionError("case "+n);n++;}
 static byte[] tag(boolean reverse,int x,int kind,boolean reverseList)throws IOException{
  var b=new ByteArrayOutputStream();try(var d=new DataOutputStream(b)){
   d.writeByte(10);d.writeUTF("");
   if(reverse){d.writeByte(1);d.writeUTF("y");d.writeByte(2);}
   d.writeByte(kind);d.writeUTF("x");if(kind==3)d.writeInt(x);else d.writeShort(x);
   d.writeByte(10);d.writeUTF("Material");if(reverse){d.writeByte(8);d.writeUTF("b");d.writeUTF("glowstone");}
   d.writeByte(8);d.writeUTF("a");d.writeUTF("native:text");
   if(!reverse){d.writeByte(8);d.writeUTF("b");d.writeUTF("glowstone");}d.writeByte(0);
   d.writeByte(9);d.writeUTF("list");d.writeByte(3);d.writeInt(2);d.writeInt(reverseList?2:1);d.writeInt(reverseList?1:2);
   if(!reverse){d.writeByte(1);d.writeUTF("y");d.writeByte(2);}
   d.writeByte(0);
  }return b.toByteArray();
 }
 static void reject(byte[] raw)throws Exception{try{NativeNbtCanonical.ordered(raw);throw new AssertionError("accepted malformed");}catch(IOException ok){n++;}}
 public static void main(String[] args)throws Exception{
  byte[] a=tag(false,320,3,false),b=tag(true,320,3,false);
  check(!Arrays.equals(a,b));check(Arrays.equals(NativeNbtCanonical.ordered(a),NativeNbtCanonical.ordered(b)));
  check(NativeNbtCanonical.sha256(a).equals(NativeNbtCanonical.sha256(b)));check(!NativeNbtCanonical.sha256(a).equals(NativeNbtCanonical.sha256(tag(false,321,3,false))));
  check(!NativeNbtCanonical.sha256(a).equals(NativeNbtCanonical.sha256(tag(false,320,2,false))));check(!NativeNbtCanonical.sha256(a).equals(NativeNbtCanonical.sha256(tag(false,320,3,true))));
  check(Arrays.equals(NativeNbtCanonical.ordered(a),NativeNbtCanonical.ordered(NativeNbtCanonical.ordered(a))));
  reject(Arrays.copyOf(a,a.length-1));reject(Arrays.copyOf(a,a.length+1));reject(new byte[]{1,0,0,0});reject(new byte[262145]);
  reject(new byte[]{10,0,0,1,0,1,120,1,1,0,1,120,2,0});
  System.out.println("CIM native typed NBT order-only identity PASS "+n+" assertions");
 }
}
