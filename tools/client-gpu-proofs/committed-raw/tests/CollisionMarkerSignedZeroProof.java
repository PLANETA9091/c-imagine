package dev.cim.f2v;
public final class CollisionMarkerSignedZeroProof{
 public static void main(String[] args){
  var nativeEast=OwnerRawContextGate.expectedCollisionMarker(48325);
  if(!"0,0,0,0.188,1,1".equals(nativeEast))throw new AssertionError(nativeEast);
  if(!nativeEast.equals(OwnerRawContextGate.canonicalCollisionMarker("-0,0,0,0.188,1,1")))throw new AssertionError("actual persisted east panel marker");
  if(nativeEast.equals(OwnerRawContextGate.canonicalCollisionMarker("-0.001,0,0,0.188,1,1")))throw new AssertionError("actual geometric mismatch accepted");
  if(nativeEast.equals(OwnerRawContextGate.canonicalCollisionMarker("0,0,0,0.187,1,1")))throw new AssertionError("actual thickness mismatch accepted");
  if(OwnerRawContextGate.canonicalCollisionMarker(null)!=null)throw new AssertionError("missing marker");
  System.out.println("5 signed-zero collision marker checks passed; no physical mutation");
 }
}
