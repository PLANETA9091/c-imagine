import java.nio.file.*;import java.util.jar.*;import org.objectweb.asm.*;import org.objectweb.asm.tree.*;
public final class SpliceShulkerPlacementSpeed implements Opcodes{
 public static void main(String[] args)throws Exception{
  String name=args[1];byte[] old;
  try(var j=new JarFile(args[0]);var in=j.getInputStream(j.getJarEntry(name+".class"))){old=in.readAllBytes();}
  var n=new ClassNode();new ClassReader(old).accept(n,0);int wraps=0,equals=0;
  for(var m:n.methods.toArray(MethodNode[]::new)){
   if(name.endsWith("/CarrierCollision")&&m.name.equals("place")&&m.desc.equals("(Lorg/bukkit/block/Block;Ljava/util/List;Z)V")){
    for(var i:m.instructions.toArray())if(i instanceof MethodInsnNode x&&x.owner.equals("java/util/List")&&x.name.equals("equals")&&x.desc.equals("(Ljava/lang/Object;)Z")){
     m.instructions.set(x,new MethodInsnNode(INVOKESTATIC,"dev/cim/f2v/ShulkerPlacementSpeedTrial","sameStored","(Ljava/util/List;Ljava/lang/Object;)Z",false));equals++;}
   }
   String target=null,helper=null;
   if(name.endsWith("/CarrierCollision")&&m.name.equals("yieldHolder")&&m.desc.equals("(Lorg/bukkit/block/Block;Z)V")){target="yieldHolder";helper="yieldMaybe";}
   if(name.endsWith("/DoorCollision")&&m.name.equals("positionProxy")&&m.desc.equals("(Lorg/bukkit/entity/ItemDisplay;Lorg/bukkit/entity/Shulker;)V")){target="positionProxy";helper="positionMaybe";}
   if(target!=null){
    m.name=target+"LegacySpeedTrial";var w=new MethodNode(m.access,target,m.desc,m.signature,null);var no=new LabelNode();
    int op=m.desc.endsWith(";Z)V")?ILOAD:ALOAD;
    w.instructions.add(new VarInsnNode(ALOAD,0));w.instructions.add(new VarInsnNode(op,1));
    w.instructions.add(new MethodInsnNode(INVOKESTATIC,"dev/cim/f2v/ShulkerPlacementSpeedTrial",helper,m.desc.substring(0,m.desc.length()-1)+"Z",false));
    w.instructions.add(new JumpInsnNode(IFEQ,no));w.instructions.add(new InsnNode(RETURN));w.instructions.add(no);w.instructions.add(new FrameNode(F_SAME,0,null,0,null));
    w.instructions.add(new VarInsnNode(ALOAD,0));w.instructions.add(new VarInsnNode(op,1));w.instructions.add(new MethodInsnNode(INVOKESTATIC,name,m.name,m.desc,false));w.instructions.add(new InsnNode(RETURN));n.methods.add(w);wraps++;
   }
  }
  if(wraps!=1||equals!=(name.endsWith("/CarrierCollision")?1:0))throw new IllegalStateException("mismatched ABI "+wraps+"/"+equals);
  var cw=new ClassWriter(new ClassReader(old),ClassWriter.COMPUTE_MAXS);n.accept(cw);Files.write(Path.of(args[2]),cw.toByteArray());
 }
}
