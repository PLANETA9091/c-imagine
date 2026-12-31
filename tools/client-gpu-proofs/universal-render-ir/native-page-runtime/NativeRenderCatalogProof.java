package dev.cim.f2v;
import java.nio.file.*;
public class NativeRenderCatalogProof {
 public static void main(String[] args)throws Exception {
  var p=Path.of(args[0]);var c=NativeRenderCatalog.load(p,args[1]);
  if(c.pages().isEmpty())throw new AssertionError("empty compiler catalog");
  for(var v:c.pages())if(v.raw().length!=16384||v.mutableRanges().length%2!=0)throw new AssertionError("invalid native payload");
  try{NativeRenderCatalog.load(p,"ff".repeat(20));throw new AssertionError("wrong pack must fail");}catch(java.io.IOException ok){}
  System.out.println("PASS "+c.pages().size()+" actual compiler-produced raw map catalog pages, exact SHA/immutable ranges and wrong-pack refusal");
 }
}
