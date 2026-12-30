import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import static org.objectweb.asm.Opcodes.*;
import java.util.*;
import java.nio.file.*;
import java.io.*;
import java.util.jar.*;

/** Exact active source class add-only accessors and a new magic-only prefix dispatch. */
public class SpliceSourceWitness {
 static final String P="dev/cim/live/",B=P+"NativeLightBridge",K=B+"$Key",F=B+"$Field",S=P+"NativeSourceLightField$Session",W=P+"NativeSourceLightField$World",H=P+"NativeRawSourceWitness";
 static byte[] read(JarFile j,String n)throws Exception{try(var i=j.getInputStream(j.getJarEntry(n+".class"))){return i.readAllBytes();}}
 static ClassNode node(byte[] b){var n=new ClassNode();new ClassReader(b).accept(n,0);return n;}
 static void write(byte[] orig,ClassNode n,Path o)throws Exception{var w=new ClassWriter(new ClassReader(orig),0);n.accept(w);var p=o.resolve(n.name+".class");Files.createDirectories(p.getParent());Files.write(p,w.toByteArray());}
 public static void main(String[] args)throws Exception{
  Path out=Path.of(args[1]);try(var j=new JarFile(args[0])){
   byte[] sb=read(j,S);ClassNode session=node(sb);
   var m=new MethodNode(ACC_SYNCHRONIZED,"rawWitnessWorld","()Lnet/minecraft/world/level/BlockGetter;",null,null);
   m.visitVarInsn(ALOAD,0);m.visitFieldInsn(GETFIELD,S,"world","L"+W+";");m.visitInsn(ARETURN);m.visitMaxs(1,1);m.visitEnd();session.methods.add(m);write(sb,session,out);
   byte[] bb=read(j,B);ClassNode bridge=node(bb);
   var a=new MethodNode(ACC_SYNCHRONIZED,"rawWitnessSession","(Ljava/lang/String;IIJ)L"+S+";",null,new String[]{"java/io/IOException"});
   a.visitVarInsn(ALOAD,0);a.visitFieldInsn(GETFIELD,B,"cache","Ljava/util/LinkedHashMap;");
   a.visitTypeInsn(NEW,K);a.visitInsn(DUP);a.visitVarInsn(ALOAD,1);a.visitVarInsn(ILOAD,2);a.visitVarInsn(ILOAD,3);a.visitMethodInsn(INVOKESPECIAL,K,"<init>","(Ljava/lang/String;II)V",false);
   a.visitMethodInsn(INVOKEVIRTUAL,"java/util/LinkedHashMap","get","(Ljava/lang/Object;)Ljava/lang/Object;",false);a.visitTypeInsn(CHECKCAST,F);a.visitVarInsn(ASTORE,6);
   Label fail=new Label();a.visitVarInsn(ALOAD,6);a.visitJumpInsn(IFNULL,fail);
   a.visitVarInsn(ALOAD,6);a.visitMethodInsn(INVOKEVIRTUAL,F,"revision","()J",false);a.visitVarInsn(LLOAD,4);a.visitInsn(LCMP);a.visitJumpInsn(IFNE,fail);
   a.visitVarInsn(ALOAD,6);a.visitMethodInsn(INVOKEVIRTUAL,F,"session","()L"+S+";",false);a.visitInsn(ARETURN);
   a.visitLabel(fail);a.visitFrame(F_APPEND,1,new Object[]{F},0,null);a.visitTypeInsn(NEW,"java/io/IOException");a.visitInsn(DUP);a.visitLdcInsn("raw source field stale/missing");a.visitMethodInsn(INVOKESPECIAL,"java/io/IOException","<init>","(Ljava/lang/String;)V",false);a.visitInsn(ATHROW);a.visitMaxs(6,7);a.visitEnd();bridge.methods.add(a);
   var call=bridge.methods.stream().filter(x->x.name.equals("call")&&x.desc.equals("([B)[B")).findFirst().orElseThrow();
   LabelNode legacy=new LabelNode();InsnList prefix=new InsnList();prefix.add(new VarInsnNode(ALOAD,1));prefix.add(new MethodInsnNode(INVOKESTATIC,H,"isRequest","([B)Z",false));prefix.add(new JumpInsnNode(IFEQ,legacy));prefix.add(new VarInsnNode(ALOAD,0));prefix.add(new VarInsnNode(ALOAD,1));prefix.add(new MethodInsnNode(INVOKESTATIC,H,"handle","(L"+B+";[B)[B",false));prefix.add(new InsnNode(ARETURN));prefix.add(legacy);prefix.add(new FrameNode(F_SAME,0,null,0,null));
   call.instructions.insert(prefix);call.maxStack=Math.max(call.maxStack,2);write(bb,bridge,out);
   System.out.println("Source exact active classes: Session + one world accessor, Bridge + one cached revision accessor and raw magic prefix; old logic untouched.");
  }
 }
}
