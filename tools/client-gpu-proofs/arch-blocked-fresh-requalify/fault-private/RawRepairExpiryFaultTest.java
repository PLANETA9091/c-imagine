package dev.cim.f2v;
import java.util.*;
public class RawRepairExpiryFaultTest{
 static int n;
 static void ok(boolean b){if(!b)throw new AssertionError("case "+n);n++;}
 public static void main(String[] args){
  UUID v=new UUID(1,1),w=new UUID(1,2),s=new UUID(1,3);
  String h="a".repeat(64);
  RawRepairExpiryFault.Key key=new RawRepairExpiryFault.Key(v,w,0,96,0,s,1,120);
  for(long t=95;t<=125;t++){
   var f=new RawRepairExpiryFault();
   boolean expected=t>=100&&t<120;
   ok(f.withholdOnce(key,t,5,4,h,1728)==expected);
   ok(f.withholding(key,t)==expected);
   if(expected){
    ok(!f.withholdOnce(key,t,6,5,h,1728));
    ok(f.withholding(key,119));ok(!f.withholding(key,120));
    ok(f.releaseAtDeadline(119)==null);ok(f.releaseAtDeadline(120).equals(key));ok(f.releaseAtDeadline(121)==null);
    ok(!f.withholdOnce(key,110,6,5,h,1728));
   }
  }
  var f=new RawRepairExpiryFault();
  ok(!f.withholdOnce(key,110,4,4,h,1728));ok(!f.withholdOnce(key,110,3,4,h,1728));
  ok(!f.withholdOnce(key,110,5,4,"bad",1728));ok(!f.withholdOnce(key,110,5,4,null,1728));
  ok(!f.withholdOnce(key,110,5,4,h,1727));ok(!f.withholdOnce(key,110,5,4,h,1729));
  ok(!f.withholdOnce(new RawRepairExpiryFault.Key(v,w,0,96,0,s,0,120),110,5,4,h,1728));
  ok(!f.withholdOnce(new RawRepairExpiryFault.Key(v,w,0,96,0,s,2,120),110,5,4,h,1728));
  ok(f.withholdOnce(key,110,5,4,h,1728));ok(f.withholding(key,115));
  for(var other:List.of(
   new RawRepairExpiryFault.Key(new UUID(2,1),w,0,96,0,s,1,120),
   new RawRepairExpiryFault.Key(v,new UUID(2,2),0,96,0,s,1,120),
   new RawRepairExpiryFault.Key(v,w,1,96,0,s,1,120),
   new RawRepairExpiryFault.Key(v,w,0,97,0,s,1,120),
   new RawRepairExpiryFault.Key(v,w,0,96,1,s,1,120),
   new RawRepairExpiryFault.Key(v,w,0,96,0,new UUID(2,3),1,120),
   new RawRepairExpiryFault.Key(v,w,0,96,0,s,2,120),
   new RawRepairExpiryFault.Key(v,w,0,96,0,s,1,121)
  ))ok(!f.withholding(other,115));
  ok(f.releaseAtDeadline(120).equals(key));ok(!f.withholding(key,121));ok(!f.withholdOnce(key,115,6,5,h,1728));
  System.out.println("RawRepairExpiryFault "+n+" Java checks pass: actual generation1 exact metadata, bounded deadline, one-shot, identity isolation, never held/replayed after expiry.");
 }
}
