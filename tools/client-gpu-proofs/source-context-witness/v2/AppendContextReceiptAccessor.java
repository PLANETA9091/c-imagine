import java.nio.file.*;
import java.util.jar.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
public class AppendContextReceiptAccessor {
 public static void main(String[] args)throws Exception{
  String t="dev/cim/live/NativeSourceLightField$Session",ctx=t+"$Context";
  byte[] old;try(var j=new JarFile(args[0]);var i=j.getInputStream(j.getJarEntry(t+".class"))){old=i.readAllBytes();}
  var n=new ClassNode();new ClassReader(old).accept(n,0);if(n.methods.stream().anyMatch(x->x.name.equals("rawWitnessHasOriginalEntity")))throw new IllegalStateException("already exists");
  var m=new MethodNode(Opcodes.ACC_SYNCHRONIZED,"rawWitnessHasOriginalEntity","(Lnet/minecraft/core/BlockPos;)Z",null,null);
  m.visitCode();m.visitVarInsn(Opcodes.ALOAD,0);m.visitFieldInsn(Opcodes.GETFIELD,t,"contexts","Ljava/util/Map;");
  m.visitVarInsn(Opcodes.ALOAD,1);m.visitMethodInsn(Opcodes.INVOKEVIRTUAL,"net/minecraft/core/BlockPos","getX","()I",false);m.visitInsn(Opcodes.ICONST_4);m.visitInsn(Opcodes.ISHR);
  m.visitVarInsn(Opcodes.ALOAD,1);m.visitMethodInsn(Opcodes.INVOKEVIRTUAL,"net/minecraft/core/BlockPos","getZ","()I",false);m.visitInsn(Opcodes.ICONST_4);m.visitInsn(Opcodes.ISHR);
  m.visitMethodInsn(Opcodes.INVOKESTATIC,"dev/cim/live/NativeSourceLightField","key","(II)J",false);m.visitMethodInsn(Opcodes.INVOKESTATIC,"java/lang/Long","valueOf","(J)Ljava/lang/Long;",false);
  m.visitMethodInsn(Opcodes.INVOKEINTERFACE,"java/util/Map","get","(Ljava/lang/Object;)Ljava/lang/Object;",true);m.visitTypeInsn(Opcodes.CHECKCAST,ctx);m.visitVarInsn(Opcodes.ASTORE,2);
  var missing=new Label();m.visitVarInsn(Opcodes.ALOAD,2);m.visitJumpInsn(Opcodes.IFNULL,missing);
  m.visitVarInsn(Opcodes.ALOAD,2);m.visitMethodInsn(Opcodes.INVOKEVIRTUAL,ctx,"entities","()Ljava/util/Map;",false);m.visitVarInsn(Opcodes.ALOAD,1);m.visitMethodInsn(Opcodes.INVOKEINTERFACE,"java/util/Map","containsKey","(Ljava/lang/Object;)Z",true);m.visitInsn(Opcodes.IRETURN);
  m.visitLabel(missing);m.visitFrame(Opcodes.F_APPEND,1,new Object[]{ctx},0,null);m.visitInsn(Opcodes.ICONST_0);m.visitInsn(Opcodes.IRETURN);m.visitMaxs(4,3);m.visitEnd();
  n.methods.add(m);var w=new ClassWriter(new ClassReader(old),0);n.accept(w);
  var p=Path.of(args[1],t+".class");Files.createDirectories(p.getParent());Files.write(p,w.toByteArray());
  var newNode=new ClassNode();new ClassReader(w.toByteArray()).accept(newNode,0);var oldNode=new ClassNode();new ClassReader(old).accept(oldNode,0);
  int check=0;for(int i=0;i<oldNode.methods.size();i++){if(!java.util.Arrays.equals(methodBytes(oldNode.methods.get(i)),methodBytes(newNode.methods.get(i))))throw new IllegalStateException("old source session method changed "+oldNode.methods.get(i).name);check++;}
  System.out.println("Original cached source session existing methods byte-normalized exact="+check+"; appended original NBT receipt membership only.");
 }
 static byte[] methodBytes(MethodNode method){var w=new ClassWriter(0);w.visit(65,Opcodes.ACC_PUBLIC,"Canonical",null,"java/lang/Object",null);method.accept(w);w.visitEnd();return w.toByteArray();}
}
