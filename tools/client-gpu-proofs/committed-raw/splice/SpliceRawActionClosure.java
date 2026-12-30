import java.nio.file.*;import java.util.*;import java.security.*;
import org.objectweb.asm.*;import org.objectweb.asm.tree.*;
public class SpliceRawActionClosure implements Opcodes{
 static final String HELPER="dev/cim/live/NativeRawActionClosure",LEVEL="Ldev/cim/live/FacadeServerLevel;",POS="Lnet/minecraft/core/BlockPos;";
 static void require(boolean b,String why){if(!b)throw new IllegalStateException(why);}
 static byte[] canonical(MethodNode m){ClassWriter w=new ClassWriter(0);w.visit(65,ACC_PUBLIC,"Canonical",null,"java/lang/Object",null);m.accept(w);w.visitEnd();return w.toByteArray();}
 static void normalized(byte[] old,byte[] candidate){
  ClassNode a=new ClassNode(),b=new ClassNode();new ClassReader(old).accept(a,0);new ClassReader(candidate).accept(b,0);
  Map<String,Integer> seen=new HashMap<>();
  for(var m:b.methods)for(var i:m.instructions.toArray())if(i instanceof MethodInsnNode call&&call.owner.equals(HELPER)){
   int prefix=switch(call.name){case "startScoped","startBreakScoped"->4;case "finishScoped"->6;case "finishBreakScoped"->4;default->throw new IllegalStateException(call.name);};
   if(call.name.startsWith("finish")){var app=i.getNext();var pop=app.getNext();require(app instanceof MethodInsnNode x&&x.name.equals("append")&&pop.getOpcode()==POP,"actual source append hook");m.instructions.remove(pop);m.instructions.remove(app);}
   for(int k=0;k<prefix;k++){var x=i.getPrevious();require(x.getOpcode()>=0,"actual source input hook");m.instructions.remove(x);}
   m.instructions.remove(i);seen.merge(call.name,1,Integer::sum);
  }
  require(seen.equals(Map.of("startScoped",1,"finishScoped",1,"startBreakScoped",1,"finishBreakScoped",1)),"actual source exact hooks");
  require(a.methods.size()==b.methods.size(),"actual source method count");for(int i=0;i<a.methods.size();i++){var x=a.methods.get(i);var y=b.methods.get(i);y.maxStack=x.maxStack;y.maxLocals=x.maxLocals;require(Arrays.equals(canonical(x),canonical(y)),"old source method changed "+x.name+x.desc);}
  System.out.println("ORIGINAL_SOURCE_NORMALIZED_EXACT methods="+a.methods.size()+" hooks="+seen);
 }
 static AbstractInsnNode prev(AbstractInsnNode n){while((n=n.getPrevious()).getOpcode()<0);return n;}
 static AbstractInsnNode next(AbstractInsnNode n){while((n=n.getNext()).getOpcode()<0);return n;}
 static boolean var(AbstractInsnNode n,int op,int id){return n instanceof VarInsnNode v&&v.getOpcode()==op&&v.var==id;}
 public static void main(String[] args)throws Exception{
  byte[] old=Files.readAllBytes(Path.of(args[0]));String digest=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(old));
  require(digest.equals("6f8576739cfb330f65f46d91809627e06c4f97be616fc0b84057593a321b77f6"),"exact current source LiveProtocol");
  ClassNode c=new ClassNode();new ClassReader(old).accept(c,0);
  int starts=0,ends=0,breakStarts=0,breakEnds=0;String selected=null;
  for(MethodNode m:c.methods){AbstractInsnNode begin=null,finish=null,breakBefore=null,breakAfter=null;
   for(AbstractInsnNode n:m.instructions.toArray()){
    if(n instanceof MethodInsnNode call&&call.owner.equals("dev/cim/live/NativePlacementObstructions")&&call.name.equals("parse")){
     require(begin==null,"multiple action anchors in method");begin=next(n);
     require(var(begin,ASTORE,25)&&var(next(begin),ALOAD,24)&&next(next(begin)) instanceof MethodInsnNode x&&x.owner.equals("dev/cim/live/FacadeLevel")&&x.name.equals("beginPlacement"),"exact source begin anchor");
    }
    if(n instanceof LdcInsnNode k&&"broken\t".equals(k.cst)){
     require(breakAfter==null,"multiple actual break result anchors");var q=n;int count=0;while(q.getOpcode()!=POP&&count++<15)q=next(q);require(q.getOpcode()==POP&&var(prev(n),ALOAD,20),"actual break output builder");breakAfter=q;
    }
    if(n instanceof MethodInsnNode k&&k.owner.equals("dev/cim/live/FacadeServerLevel")&&k.name.equals("getBlockState")&&var(prev(n),ALOAD,8)&&var(prev(prev(n)),ALOAD,9)&&var(next(n),ASTORE,13)){
     require(breakBefore==null,"multiple actual break before-state anchors");breakBefore=prev(prev(n));
    }
    if(n instanceof LdcInsnNode x&&"use-result\t".equals(x.cst)){
     require(finish==null,"multiple use-result anchors");var q=n;int count=0;while(q.getOpcode()!=POP&&count++<40)q=next(q);require(q.getOpcode()==POP&&var(next(q),ALOAD,26),"exact original output completion");finish=q;
     require(var(prev(n),ALOAD,32),"exact output builder");
    }
   }
   if(begin==null&&finish==null)continue;require(begin!=null&&finish!=null&&breakBefore!=null&&breakAfter!=null,"same original use/break method");selected=m.name+m.desc;
   InsnList a=new InsnList();a.add(new VarInsnNode(ALOAD,10));a.add(new VarInsnNode(ALOAD,2));a.add(new VarInsnNode(ALOAD,13));a.add(new VarInsnNode(ALOAD,8));
   a.add(new MethodInsnNode(INVOKESTATIC,HELPER,"startScoped","("+LEVEL+"[Ljava/lang/String;Ljava/util/Map;"+POS+")V",false));m.instructions.insert(begin,a);starts++;
   InsnList z=new InsnList();z.add(new VarInsnNode(ALOAD,32));z.add(new VarInsnNode(ALOAD,10));z.add(new VarInsnNode(ALOAD,26));z.add(new VarInsnNode(ILOAD,28));z.add(new VarInsnNode(ALOAD,30));z.add(new VarInsnNode(ALOAD,31));
   z.add(new MethodInsnNode(INVOKESTATIC,HELPER,"finishScoped","("+LEVEL+"Ljava/util/Map;ZLnet/minecraft/world/InteractionResult;Ljava/lang/String;)Ljava/lang/String;",false));
   z.add(new MethodInsnNode(INVOKEVIRTUAL,"java/lang/StringBuilder","append","(Ljava/lang/String;)Ljava/lang/StringBuilder;",false));z.add(new InsnNode(POP));m.instructions.insert(finish,z);ends++;
   InsnList bb=new InsnList();bb.add(new VarInsnNode(ALOAD,9));bb.add(new VarInsnNode(ALOAD,1));bb.add(new VarInsnNode(ALOAD,10));bb.add(new VarInsnNode(ALOAD,8));
   bb.add(new MethodInsnNode(INVOKESTATIC,HELPER,"startBreakScoped","("+LEVEL+"[Ljava/lang/String;Ljava/util/Map;"+POS+")V",false));m.instructions.insertBefore(breakBefore,bb);breakStarts++;
   InsnList ba=new InsnList();ba.add(new VarInsnNode(ALOAD,20));ba.add(new VarInsnNode(ALOAD,9));ba.add(new VarInsnNode(ALOAD,19));ba.add(new VarInsnNode(ILOAD,18));
   ba.add(new MethodInsnNode(INVOKESTATIC,HELPER,"finishBreakScoped","("+LEVEL+"Ljava/util/Map;Z)Ljava/lang/String;",false));ba.add(new MethodInsnNode(INVOKEVIRTUAL,"java/lang/StringBuilder","append","(Ljava/lang/String;)Ljava/lang/StringBuilder;",false));ba.add(new InsnNode(POP));m.instructions.insert(breakAfter,ba);breakEnds++;

  }
  require(starts==1&&ends==1&&breakStarts==1&&breakEnds==1,"one exact native use and break action hook");
  ClassWriter cw=new ClassWriter(new ClassReader(old),ClassWriter.COMPUTE_MAXS);c.accept(cw);byte[] next=cw.toByteArray();normalized(old,next);Files.write(Path.of(args[1]),next);
  System.out.println("SOURCE_ACTION_APPEND "+selected+" exact source SHA="+digest+" useStart=1 useFinish=1 breakStart=1 breakFinish=1");
 }
}
