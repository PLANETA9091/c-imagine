package dev.cim.f2v;
import java.util.*;
import static dev.cim.f2v.NativeOcclusionCertificates.Decision.*;
public final class NativeOcclusionCertificateProof {
 static int count;static void check(boolean b){if(!b)throw new AssertionError("case "+count);count++;}
 public static void main(String[] args){
  var s=new NativeOcclusionCertificates();var a=UUID.randomUUID();var b=UUID.randomUUID();var world=UUID.randomUUID();var other=UUID.randomUUID();
  var ctx=new NativeOcclusionCertificates.Context(world,1,-64,320);
  var k=new NativeOcclusionCertificates.ChunkKey(8,8);
  var p=new NativeOcclusionCertificates.Cell(130,100,130);var q=new NativeOcclusionCertificates.Cell(131,100,130);
  var scopeOther=new NativeOcclusionCertificates.Context(other,1,-64,320);
  var source=new HashSet<>(Set.of(p));var cert=new NativeOcclusionCertificates.Certificate(2,source);source.add(q);
  check(NativeOcclusionCertificates.decide(s.snapshot(a),p,true,false)==UNCHANGED);
  s.activate(a,ctx);s.activate(b,ctx);long ta=s.track(a,ctx,k),tb=s.track(b,ctx,k);check(ta>0&&tb>ta);
  check(NativeOcclusionCertificates.decide(s.snapshot(a),q,false,true)==GENUINE_RESERVED_ESCAPE);
  check(!s.publish(a,ctx,k,ta,cert));s.invalidate(world,k,2);
  check(s.publish(a,ctx,k,ta,cert));check(s.publish(b,ctx,k,tb,cert));
  var old=s.snapshot(a);check(s.current(a,old));
  check(NativeOcclusionCertificates.decide(old,p,true,false)==SOURCE_OPAQUE_ALIAS);
  check(NativeOcclusionCertificates.decide(old,q,true,false)==UNCHANGED);
  check(NativeOcclusionCertificates.decide(old,p,false,false)==UNCHANGED);
  check(NativeOcclusionCertificates.decide(old,p,false,true)==GENUINE_RESERVED_ESCAPE);
  s.invalidate(world,k,3);
  check(!s.current(a,old));check(NativeOcclusionCertificates.decide(s.snapshot(a),p,true,false)==UNCHANGED);
  check(NativeOcclusionCertificates.decide(s.snapshot(b),p,true,false)==UNCHANGED);
  check(!s.publish(a,ctx,k,ta,cert));s.invalidate(world,k,1);check(!s.publish(a,ctx,k,ta,cert));
  var c3=new NativeOcclusionCertificates.Certificate(3,Set.of(p));check(s.publish(a,ctx,k,ta,c3));
  check(!s.publish(a,ctx,k,ta,new NativeOcclusionCertificates.Certificate(3,Set.of(new NativeOcclusionCertificates.Cell(160,100,130)))));
  check(!s.publish(a,ctx,k,ta,new NativeOcclusionCertificates.Certificate(3,Set.of(new NativeOcclusionCertificates.Cell(130,320,130)))));
  s.activate(a,scopeOther);check(!s.publish(a,ctx,k,ta,c3));
  check(NativeOcclusionCertificates.decide(s.snapshot(a),p,true,false)==UNCHANGED);
  check(NativeOcclusionCertificates.decide(s.snapshot(a),p,false,true)==GENUINE_RESERVED_ESCAPE);
  s.activate(a,new NativeOcclusionCertificates.Context(world,2,-64,320));check(!s.publish(a,ctx,k,ta,c3));
  var next=new NativeOcclusionCertificates.Context(world,2,-64,320);long tn=s.track(a,next,k);check(s.publish(a,next,k,tn,c3));
  s.untrack(a,k);check(NativeOcclusionCertificates.decide(s.snapshot(a),p,true,false)==UNCHANGED);check(!s.publish(a,next,k,tn,c3));long fresh=s.track(a,next,k);check(!s.publish(a,next,k,tn,c3));check(s.publish(a,next,k,fresh,c3));
  s.forgetChunk(world,k);check(!s.publish(a,next,k,fresh,c3));s.deactivate(a);
  check(NativeOcclusionCertificates.decide(s.snapshot(a),p,false,true)==UNCHANGED);
  System.out.println("CIM certificate proof PASS "+count+" lifecycle cases");
 }
}
