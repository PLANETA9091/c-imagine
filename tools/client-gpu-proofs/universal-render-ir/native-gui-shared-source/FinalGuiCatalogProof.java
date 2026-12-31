package dev.cim.f2v;
import java.nio.file.*;
public class FinalGuiCatalogProof {
 public static void main(String[] args)throws Exception{
  var prod=NativeRenderCatalog.load(Path.of(args[0]),args[2]);var qa=NativeRenderCatalog.load(Path.of(args[1]),args[2]);if(prod.pages().size()!=1||qa.pages().size()!=1)throw new AssertionError("CIMG exact catalog one page");
  var p=prod.pages().getFirst();var q=qa.pages().getFirst();if(!p.scope().equals("viewer")||!p.carriers().isEmpty()||!q.scope().equals("viewer")||q.carriers().size()!=1||!q.world().equals("qa-world"))throw new AssertionError("CIMG production inactive no carrier, QA explicit private world carrier");
  if(p.raw().length!=16384||q.raw().length!=16384||!java.util.Arrays.equals(p.mutableRanges(),new int[]{0,387})||!java.util.Arrays.equals(q.mutableRanges(),new int[]{0,387})||!java.util.Arrays.equals(p.raw(),387,16384,q.raw(),387,16384))throw new AssertionError("CIMG native raw catalog extent/immutable suffix");
  System.out.println("PASS actual root NativeRenderCatalog loads safe production inactive/no-carrier and explicit private QA active catalog bound to exact final full pack.");
 }
}
