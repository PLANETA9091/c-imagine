import java.nio.file.*;import java.util.jar.*;import org.objectweb.asm.*;import org.objectweb.asm.tree.*;
public class SpliceRegistryStartupWarm implements Opcodes{
 public static void main(String[] args)throws Exception{
  byte[] old;try(var j=new JarFile(args[0]);var in=j.getInputStream(j.getJarEntry("dev/cim/live/CimLiveMod.class"))){old=in.readAllBytes();}
  var n=new ClassNode();new ClassReader(old).accept(n,0);int count=0;
  for(var m:n.methods)if(m.name.equals("lambda$new$0")&&m.desc.equals("(Lnet/neoforged/neoforge/event/server/ServerStartedEvent;)V"))
   for(var i:m.instructions.toArray())if(i.getOpcode()==RETURN){m.instructions.insertBefore(i,new MethodInsnNode(INVOKESTATIC,"dev/cim/live/NativeRawRegistryMap","warmAtServerStart","()V",false));count++;}
  if(count!=1)throw new IllegalStateException("exact server started callback not located");var w=new ClassWriter(new ClassReader(old),ClassWriter.COMPUTE_MAXS);n.accept(w);Files.write(Path.of(args[1]),w.toByteArray());
 }
}
