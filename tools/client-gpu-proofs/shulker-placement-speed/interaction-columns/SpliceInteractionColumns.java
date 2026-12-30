import java.nio.file.*;import java.util.jar.*;import org.objectweb.asm.*;import org.objectweb.asm.tree.*;
public final class SpliceInteractionColumns implements Opcodes{
 public static void main(String[] args)throws Exception{
  String name="dev/cim/f2v/CarrierCollision";byte[] old;
  try(var j=new JarFile(args[0]);var in=j.getInputStream(j.getJarEntry(name+".class"))){old=in.readAllBytes();}
  var n=new ClassNode();new ClassReader(old).accept(n,0);int count=0;
  for(var m:n.methods)if(m.name.equals("spawnTargets")&&m.desc.equals("(Lorg/bukkit/block/Block;Ljava/util/List;)V"))for(var i:m.instructions.toArray())if(i instanceof MethodInsnNode x&&x.owner.equals("dev/cim/f2v/DoorCollision")&&x.name.equals("cubes")&&x.desc.equals("(Lorg/bukkit/util/BoundingBox;)Ljava/util/List;")){
   m.instructions.insertBefore(x,new VarInsnNode(ALOAD,0));m.instructions.set(x,new MethodInsnNode(INVOKESTATIC,"dev/cim/f2v/InteractionColumnTrial","targets","(Lorg/bukkit/util/BoundingBox;Lorg/bukkit/block/Block;)Ljava/util/List;",false));count++;
  }
  if(count!=1)throw new IllegalStateException("mismatched target ABI "+count);
  var cw=new ClassWriter(new ClassReader(old),ClassWriter.COMPUTE_MAXS);n.accept(cw);Files.write(Path.of(args[1]),cw.toByteArray());
 }
}
