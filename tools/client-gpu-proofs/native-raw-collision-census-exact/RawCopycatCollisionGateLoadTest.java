package dev.cim.f2v;
import java.nio.file.*;import java.io.*;
public final class RawCopycatCollisionGateLoadTest {
 public static void main(String[] a)throws Exception{
  var reg=Path.of(a[0]);var shapes=Path.of(a[1]);var mats=Path.of(a[2]);var gate0=OwnerRawTileGate.load(reg,shapes,mats);var gate=OwnerRawContextGate.load(reg,shapes,gate0);
  for(var r:RawCopycatCollisionCensusTest.ROWS){var src=gate.source(r.state());if(src==null||src.wire()!=r.wire()||!src.copycat()||!src.expectedCollisionMarker().equals(RawCopycatCollisionCensus.marker(r.wire())))throw new AssertionError(r.state());}
  System.out.println("PASS real full 77600 native-state census gate load; all 14 dry state markers installed exactly");
  try{OwnerRawContextGate.load(reg,Path.of(a[3]),gate0);throw new AssertionError("wrong authenticated source orientation digest admitted");}catch(IOException ex){if(!ex.getMessage().contains("source copycat collision census identity"))throw ex;System.out.println("PASS actual source gate rejects substituted existing west collision digest for north before incomplete fixture can be admitted: "+ex.getMessage());}
 }
}
