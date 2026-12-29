package dev.cim.f2v;
import java.io.*;
public final class NativeVisualIdentityProof {
 static int n;
 static void check(boolean b){if(!b)throw new AssertionError("case "+n);n++;}
 static byte[] tag(int x,int y,int z,String material,int nestedX,boolean xyz,boolean wrongType)throws IOException{
  var b=new ByteArrayOutputStream();try(var d=new DataOutputStream(b)){
   d.writeByte(10);d.writeUTF("");
   if(xyz){d.writeByte(wrongType?2:3);d.writeUTF("x");if(wrongType)d.writeShort(x);else d.writeInt(x);}
   d.writeByte(10);d.writeUTF("Material");d.writeByte(8);d.writeUTF("Name");d.writeUTF(material);d.writeByte(3);d.writeUTF("x");d.writeInt(nestedX);d.writeByte(0);
   d.writeByte(3);d.writeUTF("z");d.writeInt(z);
   d.writeByte(8);d.writeUTF("id");d.writeUTF("create:copycat");
   d.writeByte(3);d.writeUTF("y");d.writeInt(y);
   d.writeByte(0);
  }return b.toByteArray();
 }
 static void reject(byte[] r,int x,int y,int z)throws Exception{try{NativeNbtCanonical.visualIdentity(r,x,y,z);throw new AssertionError("accepted invalid");}catch(IOException ok){n++;}}
 public static void main(String[] args)throws Exception{
  var a=tag(320,180,320,"minecraft:stone",7,true,false);
  var b=tag(22,-60,14,"minecraft:stone",7,true,false);
  check(!NativeNbtCanonical.sha256(a).equals(NativeNbtCanonical.sha256(b)));
  check(NativeNbtCanonical.visualIdentity(a,320,180,320).equals(NativeNbtCanonical.visualIdentity(b,22,-60,14)));
  check(!NativeNbtCanonical.visualIdentity(a,320,180,320).equals(NativeNbtCanonical.visualIdentity(tag(320,180,320,"minecraft:glowstone",7,true,false),320,180,320)));
  check(!NativeNbtCanonical.visualIdentity(a,320,180,320).equals(NativeNbtCanonical.visualIdentity(tag(320,180,320,"minecraft:stone",8,true,false),320,180,320)));
  reject(a,321,180,320);reject(tag(320,180,320,"minecraft:stone",7,false,false),320,180,320);reject(tag(320,180,320,"minecraft:stone",7,true,true),320,180,320);
  System.out.println("PASS "+n+" native visual-coordinate identity gates");
 }
}
