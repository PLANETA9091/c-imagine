import java.util.*;import java.util.jar.*;import org.objectweb.asm.*;import org.objectweb.asm.tree.*;import org.objectweb.asm.util.*;
public final class VerifyCollisionScope {
 static ClassNode read(JarFile j,String c)throws Exception{var n=new ClassNode();try(var in=j.getInputStream(j.getJarEntry("dev/cim/f2v/"+c+".class"))){new ClassReader(in.readAllBytes()).accept(n,ClassReader.SKIP_DEBUG|ClassReader.SKIP_FRAMES);}return n;}
 static String body(MethodNode m){var p=new Textifier();m.accept(new TraceMethodVisitor(p));return p.text.toString();}
 public static void main(String[] args)throws Exception{
  var allowed=Map.of("OwnerRawContextGate",Set.of("load","expectedCollisionMarker"),"NativeRawPaperCommitAdapter",Set.<String>of(),"NativeRawPaperCommitAdapter$Current",Set.of("capture"),"OwnerRawPaperContextSnapshot",Set.of("capture"),"OwnerRawPaperContextSnapshot$1",Set.<String>of());int exact=0;
  try(var a=new JarFile(args[0]);var b=new JarFile(args[1])){for(var e:new TreeMap<>(allowed).entrySet()){
   var x=read(a,e.getKey());var y=read(b,e.getKey());if(x.methods.size()!=y.methods.size())throw new AssertionError("method count "+e.getKey());Map<String,MethodNode> ym=new HashMap<>();for(var v:y.methods)ym.put(v.name+v.desc,v);
   for(var m:x.methods){var n=ym.get(m.name+m.desc);if(n==null)throw new AssertionError("method lost "+m.name);m.maxStack=n.maxStack;m.maxLocals=n.maxLocals;boolean same=body(m).equals(body(n));if(!same&&!e.getValue().contains(m.name))throw new AssertionError("other method changed "+e.getKey()+"."+m.name+m.desc);if(same)exact++;else System.out.println("EXPECTED METHOD CHANGE "+e.getKey()+"."+m.name+m.desc);}
  }}System.out.println("PASS "+exact+" unchanged exact semantic method bodies; only 4 authorized witness/diagnostic methods changed");
 }
}
