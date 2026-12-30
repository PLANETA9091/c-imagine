import java.nio.file.*;import java.util.jar.*;import org.objectweb.asm.*;import org.objectweb.asm.tree.*;
public final class SplicePlayerBreakReturn implements Opcodes{
 public static void main(String[] args)throws Exception{
  String name=args[1];byte[] old;
  try(var j=new JarFile(args[0]);var in=j.getInputStream(j.getJarEntry(name+".class"))){old=in.readAllBytes();}
  var n=new ClassNode();new ClassReader(old).accept(n,0);int count=0;
  for(var m:n.methods)if(m.name.equals(args[4]))for(var i:m.instructions.toArray())if(i instanceof MethodInsnNode x&&x.owner.equals("org/bukkit/entity/Player")&&x.name.equals("breakBlock")&&x.desc.equals("(Lorg/bukkit/block/Block;)Z")){
   var ins=new InsnList();ins.add(new InsnNode(DUP));ins.add(new MethodInsnNode(INVOKESTATIC,"dev/cim/f2v/NativeRawCommitTap","afterPlayerBreak","(Z)V",false));m.instructions.insert(i,ins);count++;
  }
  int expected=Integer.parseInt(args[3]);if(count!=expected)throw new IllegalStateException("actual break sites "+count+" expected "+expected);
  var cw=new ClassWriter(new ClassReader(old),ClassWriter.COMPUTE_MAXS);n.accept(cw);Files.write(Path.of(args[2]),cw.toByteArray());
  System.out.println("verified hook callsites "+name+" "+count);
 }
}
