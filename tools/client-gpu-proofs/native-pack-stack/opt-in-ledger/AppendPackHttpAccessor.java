import java.nio.file.*;import java.util.jar.*;import org.objectweb.asm.*;import org.objectweb.asm.tree.*;
public class AppendPackHttpAccessor {
 public static void main(String[] args)throws Exception{
  String t="dev/cim/f2v/PackHttp";byte[] old;try(var j=new JarFile(args[0]);var i=j.getInputStream(j.getJarEntry(t+".class"))){old=i.readAllBytes();}
  var n=new ClassNode();new ClassReader(old).accept(n,0);var m=new MethodNode(0,"rawOverlayHttpServer","()Lcom/sun/net/httpserver/HttpServer;",null,null);m.visitVarInsn(Opcodes.ALOAD,0);m.visitFieldInsn(Opcodes.GETFIELD,t,"server","Lcom/sun/net/httpserver/HttpServer;");m.visitInsn(Opcodes.ARETURN);m.visitMaxs(1,1);m.visitEnd();n.methods.add(m);
  var w=new ClassWriter(new ClassReader(old),0);n.accept(w);Path p=Path.of(args[1],t+".class");Files.createDirectories(p.getParent());Files.write(p,w.toByteArray());
 }
}
