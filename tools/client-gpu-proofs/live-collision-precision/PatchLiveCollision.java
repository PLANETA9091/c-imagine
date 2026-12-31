import java.nio.file.*;import java.util.*;import org.objectweb.asm.*;import org.objectweb.asm.tree.*;import org.objectweb.asm.commons.*;
public class PatchLiveCollision{
 public static void main(String[] args)throws Exception{
  String owner="dev/cim/f2v/CarrierCollision",donor="dev/cim/f2v/LiveCollisionReplacement";
  byte[] exactOriginal=Files.readAllBytes(Path.of(args[0]));
  String originalSHA=java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(exactOriginal));
  if(!originalSHA.equals("75fd8854b1b49d2ce75bf91c48ef797856d465272d8543ab2633e60ffa4c3ac9"))throw new IllegalArgumentException("Unrecognized exact live CarrierCollision class");
  ClassNode original=new ClassNode();new ClassReader(exactOriginal).accept(original,0);
  ClassNode patch=new ClassNode();new ClassReader(Files.readAllBytes(Path.of(args[1]))).accept(new ClassRemapper(patch,new SimpleRemapper(donor,owner)),0);
  List<String> names=List.of("num","fullCell","place","cimExactBounds");int replaced=0;
  for(MethodNode m:patch.methods){if(!names.contains(m.name))continue;int i=-1;
   for(int j=0;j<original.methods.size();j++)if(original.methods.get(j).name.equals(m.name)&&original.methods.get(j).desc.equals(m.desc)){i=j;break;}
   if(m.name.equals("cimExactBounds")){if(i>=0)throw new AssertionError("Unexpected helper exists");original.methods.add(m);}
   else {if(i<0)throw new AssertionError("Missing exact live method "+m.name+m.desc);original.methods.set(i,m);replaced++;}
  }
  if(replaced!=3)throw new AssertionError("Exact method count");
  int tests=0,constant=0,slop=0;
  for(MethodNode m:original.methods)if(m.name.equals("selftest")){
   for(AbstractInsnNode i=m.instructions.getFirst();i!=null;i=i.getNext()){
    if(i instanceof LdcInsnNode x&&"0.438".equals(x.cst)){x.cst="0.4375";constant++;}
    if(i instanceof LdcInsnNode x&&"full cell with slop detected".equals(x.cst)){x.cst="near-full original source shape remains partial";}
    if(i instanceof MethodInsnNode x&&x.owner.equals(owner)&&x.name.equals("fullCell")&&++tests==2){InsnList add=new InsnList();add.add(new InsnNode(Opcodes.ICONST_1));add.add(new InsnNode(Opcodes.IXOR));m.instructions.insert(i,add);slop++;}
   }
  }
  if(constant!=1||slop!=1||tests!=4)throw new AssertionError("Exact live selftest change pattern "+constant+"/"+slop+"/"+tests);
  ClassWriter cw=new ClassWriter(ClassWriter.COMPUTE_MAXS);original.accept(cw);Files.write(Path.of(args[2]),cw.toByteArray());
  System.out.println("PASS exact live three method replacement, one helper, two test expectations; all remaining live methods preserved");
 }
}
