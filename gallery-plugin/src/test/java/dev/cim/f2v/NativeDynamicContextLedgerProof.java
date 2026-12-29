package dev.cim.f2v;
import java.io.IOException;
import java.util.*;
public final class NativeDynamicContextLedgerProof {
 static int n;
 static void check(boolean b){if(!b)throw new AssertionError("case "+n);n++;}
 static final UUID W=UUID.fromString("12345678-1000-4000-8000-000000000001"), W2=UUID.fromString("12345678-1000-4000-8000-000000000002"),
                   N1=UUID.fromString("12345678-1000-4000-8000-000000000003"),N2=UUID.fromString("12345678-1000-4000-8000-000000000004");
 static final NativeDynamicActionReceipt.Cell A=new NativeDynamicActionReceipt.Cell(17,180,4),B=new NativeDynamicActionReceipt.Cell(18,180,3);
 static final NativeDynamicContextLedger.Cell CA=new NativeDynamicContextLedger.Cell(W,A),CB=new NativeDynamicContextLedger.Cell(W,B),OTHER=new NativeDynamicContextLedger.Cell(W2,A);
 static final String STATE="test:dynamic[facing=west]";
 static NativeDynamicContextLedger.Marker marker(long g,String entity){return new NativeDynamicContextLedger.Marker(STATE,"exact-marker",entity,g);}
 static NativeDynamicActionReceipt.Observation receipt(UUID w,UUID nonce,NativeDynamicActionReceipt.Cell p,String state){
  return new NativeDynamicActionReceipt.Observation(w,nonce,p,state,15,new byte[]{10,1,2},new byte[]{10,3});
 }
 static void missing(NativeDynamicContextLedger ledger,Map<NativeDynamicActionReceipt.Cell,NativeDynamicContextLedger.Marker> expect)throws Exception{
  try{ledger.snapshot(W,1,0,expect);throw new AssertionError("stale receipt accepted");}catch(IOException ok){n++;}
 }
 public static void main(String[] args)throws Exception{
  var l=new NativeDynamicContextLedger(2);var m1=marker(1,"tag-a");var m2=marker(2,"tag-b");
  var r1=receipt(W,N1,A,STATE);var r2=receipt(W,N2,B,STATE);
  check(!l.accept(CA,N1,1,r1));check(l.expect(CA,N1,m1));missing(l,Map.of(A,m1));check(l.accept(CA,N1,1,r1));
  check(!l.accept(CA,N1,1,r1));check(l.snapshot(W,1,0,Map.of(A,m1)).size()==1);
  missing(l,Map.of(A,m2));missing(l,Map.of(A,m1,B,m1));
  check(!l.expect(CA,N2,m1));check(l.snapshot(W,1,0,Map.of(A,m1)).size()==1);
  check(l.expect(CA,N2,m2));check(!l.accept(CA,N1,1,r1));missing(l,Map.of(A,m1));missing(l,Map.of(A,m2));
  check(l.accept(CA,N2,2,receipt(W,N2,A,STATE)));
  check(l.expect(CB,N2,m1));check(l.accept(CB,N2,1,r2));var both=l.snapshot(W,1,0,Map.of(A,m2,B,m1));
  check(both.size()==2&&both.get(0).cell().equals(B)&&both.get(1).cell().equals(A));
  check(!l.expect(OTHER,N1,m1));
  missing(l,Map.of(A,new NativeDynamicContextLedger.Marker(STATE,"changed-marker","tag-b",2)));
  missing(l,Map.of(A,new NativeDynamicContextLedger.Marker(STATE,"exact-marker","different-NBT",2)));
  l.invalidate(CA);check(!l.accept(CA,N2,2,receipt(W,N2,A,STATE)));missing(l,Map.of(A,m2,B,m1));check(l.snapshot(W,1,0,Map.of(B,m1)).size()==1);
  check(l.expect(OTHER,N1,m1));check(l.accept(OTHER,N1,1,receipt(W2,N1,A,STATE)));check(l.snapshot(W2,1,0,Map.of(A,m1)).size()==1);
  l.forgetColumn(W,1,0);check(!l.accept(CB,N2,1,r2));missing(l,Map.of(B,m1));check(l.snapshot(W2,1,0,Map.of(A,m1)).size()==1);
  l.forgetWorld(W2);check(!l.accept(OTHER,N1,1,receipt(W2,N1,A,STATE)));check(l.snapshot(W2,1,0,Map.of()).isEmpty());
  check(l.expect(CA,N1,m1));check(!l.accept(CA,N1,1,receipt(W2,N1,A,STATE)));missing(l,Map.of(A,m1));check(!l.accept(CA,N1,1,r1));
  check(l.expect(CA,N1,m1));check(!l.accept(CA,N1,1,receipt(W,N1,B,STATE)));
  check(l.expect(CA,N1,m1));check(!l.accept(CA,N1,1,receipt(W,N1,A,"test:changed")));
  check(l.expect(CA,N1,m1));check(!l.accept(CA,N1,1,null));
  check(l.expect(CA,N1,m1));check(l.accept(CA,N1,1,r1));byte[] leaked=l.snapshot(W,1,0,Map.of(A,m1)).getFirst().nativeEntityNbt();leaked[0]=0;
  check(l.snapshot(W,1,0,Map.of(A,m1)).getFirst().nativeEntityNbt()[0]==10);
  System.out.println("CIM dynamic committed context ledger PASS "+n+" pure lifecycle assertions");
 }
}
