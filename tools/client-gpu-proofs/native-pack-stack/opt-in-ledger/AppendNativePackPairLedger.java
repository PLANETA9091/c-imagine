import java.nio.file.*;
import java.util.*;
import java.util.jar.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
public class AppendNativePackPairLedger {
 static final String P="dev/cim/f2v/",PLUGIN="org/bukkit/plugin/Plugin",PLAYER="org/bukkit/entity/Player",RESOURCE="org/bukkit/event/player/PlayerResourcePackStatusEvent",STATUS=RESOURCE+"$Status",LEDGER=P+"NativePackPairLedger";
 static ClassNode read(byte[] b){var n=new ClassNode();new ClassReader(b).accept(n,0);return n;}
 static byte[] read(JarFile j,String n)throws Exception{try(var i=j.getInputStream(j.getJarEntry(n+".class"))){return i.readAllBytes();}}
 static byte[] methodBytes(MethodNode method){var w=new ClassWriter(0);w.visit(69,Opcodes.ACC_PUBLIC,"Canonical",null,"java/lang/Object",null);method.accept(w);w.visitEnd();return w.toByteArray();}
 static void verifiedWrite(byte[] old,ClassNode n,Path out,Map<String,Integer> expected)throws Exception{
  var w=new ClassWriter(new ClassReader(old),0);n.accept(w);byte[] next=w.toByteArray();var a=read(old);var b=read(next);var removed=new HashMap<String,Integer>();
  for(var m:b.methods)for(var i:m.instructions.toArray())if(i instanceof MethodInsnNode c&&c.owner.equals(LEDGER)){
   if(c.name.equals("baseStatus")){c.owner=PLAYER;c.name="getResourcePackStatus";c.desc="()L"+STATUS+";";c.setOpcode(Opcodes.INVOKEINTERFACE);c.itf=true;removed.merge("baseStatus",1,Integer::sum);continue;}
   int prefix=switch(c.name){case "baseOffered"->4;case "onStatus","stop"->1;default->throw new IllegalStateException(c.name);};
   for(int k=0;k<prefix;k++){var prev=i.getPrevious();if(prev==null||prev.getOpcode()<0)throw new IllegalStateException("hook shape");m.instructions.remove(prev);}
   m.instructions.remove(i);removed.merge(c.name,1,Integer::sum);
  }
  if(!removed.equals(expected)||a.methods.size()!=b.methods.size())throw new IllegalStateException(n.name+" hooks "+removed+" expected "+expected);
  int exact=0;for(int i=0;i<a.methods.size();i++){var x=a.methods.get(i);var y=b.methods.get(i);y.maxStack=x.maxStack;if(!Arrays.equals(methodBytes(x),methodBytes(y)))throw new IllegalStateException("old method changed "+n.name+" "+x.name+x.desc);exact++;}
  Path dest=out.resolve(n.name+".class");Files.createDirectories(dest.getParent());Files.write(dest,next);System.out.println(n.name+" old methods normalized exact="+exact+" hooks="+removed);
 }
 static void beforeReturn(MethodNode m,InsnListFactory factory){int count=0;for(var ins:m.instructions.toArray())if(ins.getOpcode()==Opcodes.RETURN){m.instructions.insertBefore(ins,factory.create());count++;}if(count!=1)throw new IllegalStateException("unexpected return count "+m.name+" "+count);m.maxStack=Math.max(m.maxStack,3);}
 interface InsnListFactory{InsnList create();}
 public static void main(String[] args)throws Exception{
  Path out=Path.of(args[1]);try(var j=new JarFile(args[0])){
   String t=P+"GalleryPlugin";final String gallery=t;byte[] old=read(j,t);var n=read(old);
   var offer=n.methods.stream().filter(m->m.name.equals("offerVisualPack")&&m.desc.equals("(L"+PLAYER+";Z)V")).findFirst().orElseThrow();
   beforeReturn(offer,()->{var q=new InsnList();q.add(new VarInsnNode(Opcodes.ALOAD,0));q.add(new VarInsnNode(Opcodes.ALOAD,1));q.add(new VarInsnNode(Opcodes.ALOAD,0));q.add(new FieldInsnNode(Opcodes.GETFIELD,gallery,"visualPack","L"+P+"PackHttp;"));q.add(new MethodInsnNode(Opcodes.INVOKESTATIC,LEDGER,"baseOffered","(L"+PLUGIN+";L"+PLAYER+";L"+P+"PackHttp;)V",false));return q;});
   var status=n.methods.stream().filter(m->m.name.equals("onResourcePackStatus")&&m.desc.equals("(L"+RESOURCE+";)V")).findFirst().orElseThrow();
   beforeReturn(status,()->{var q=new InsnList();q.add(new VarInsnNode(Opcodes.ALOAD,1));q.add(new MethodInsnNode(Opcodes.INVOKESTATIC,LEDGER,"onStatus","(L"+RESOURCE+";)V",false));return q;});
   var disable=n.methods.stream().filter(m->m.name.equals("onDisable")&&m.desc.equals("()V")).findFirst().orElseThrow();
   var q=new InsnList();q.add(new VarInsnNode(Opcodes.ALOAD,0));q.add(new MethodInsnNode(Opcodes.INVOKESTATIC,LEDGER,"stop","(L"+PLUGIN+";)V",false));disable.instructions.insert(q);disable.maxStack=Math.max(disable.maxStack,1);
   verifiedWrite(old,n,out,Map.of("baseOffered",1,"onStatus",1,"stop",1));
   for(String type:List.of("NativeCrack","PartialMiningTarget")){
    t=P+type;old=read(j,t);n=read(old);int found=0;
    for(var m:n.methods)for(var ins:m.instructions.toArray())if(ins instanceof MethodInsnNode c&&c.owner.equals(PLAYER)&&c.name.equals("getResourcePackStatus")&&c.desc.equals("()L"+STATUS+";")){
       c.setOpcode(Opcodes.INVOKESTATIC);c.owner=LEDGER;c.name="baseStatus";c.desc="(L"+PLAYER+";)L"+STATUS+";";c.itf=false;found++;
    }
    if(found!=1)throw new IllegalStateException(type+" actual pack check count "+found);
    verifiedWrite(old,n,out,Map.of("baseStatus",1));
   }
  }
 }
}
