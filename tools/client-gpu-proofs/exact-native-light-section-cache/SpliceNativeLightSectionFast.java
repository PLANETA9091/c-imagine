import java.nio.file.*;
import java.util.jar.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
/** Private opt-in splice. Existing exact source encoder is the fallback
 * for ABI mismatch, disabled option or unknown snapshot shape. */
public final class SpliceNativeLightSectionFast implements Opcodes {
 public static void main(String[] args)throws Exception{
  String name="dev/cim/f2v/NativeLightSnapshots";byte[] bytes;
  try(var jar=new JarFile(args[0]);var in=jar.getInputStream(jar.getJarEntry(name+".class"))){bytes=in.readAllBytes();}
  var n=new ClassNode();new ClassReader(bytes).accept(n,0);int count=0;
  for(var m:n.methods)if(m.name.equals("encodeSection")&&m.desc.equals("(Ldev/cim/f2v/NativeLightSnapshots$Column;ILjava/util/Map;)[B")){
   var q=new InsnList();var fallback=new LabelNode();
   q.add(new VarInsnNode(ALOAD,0));q.add(new VarInsnNode(ILOAD,1));q.add(new VarInsnNode(ALOAD,2));
   q.add(new MethodInsnNode(INVOKESTATIC,"dev/cim/f2v/NativeLightSectionFastTrial","tryEncode","(Ljava/lang/Object;ILjava/util/Map;)[B",false));
   q.add(new InsnNode(DUP));q.add(new JumpInsnNode(IFNULL,fallback));q.add(new InsnNode(ARETURN));
   q.add(fallback);q.add(new FrameNode(F_SAME1,0,null,1,new Object[]{"[B"}));q.add(new InsnNode(POP));
   m.instructions.insert(q);count++;
  }
  if(count!=1)throw new IllegalStateException("unknown exact NativeLightSnapshots encoder ABI");
  var cw=new ClassWriter(new ClassReader(bytes),ClassWriter.COMPUTE_MAXS);n.accept(cw);Files.write(Path.of(args[1]),cw.toByteArray());
 }
}
