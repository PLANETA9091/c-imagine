import java.nio.file.*;import java.util.*;import java.util.jar.*;import java.security.*;
import org.objectweb.asm.*;import org.objectweb.asm.tree.*;
public class SpliceRawCommitTarget implements Opcodes{
 static final String P="dev/cim/f2v/",PLUGIN="org/bukkit/plugin/Plugin",PLAYER="org/bukkit/entity/Player",RESOURCE="org/bukkit/event/player/PlayerResourcePackStatusEvent",LEDGER=P+"NativePackSingleLedger",TAP=P+"NativeRawCommitTap",RUNTIME=P+"NativeRawTrialRuntime",BLOCK="org/bukkit/block/Block",USE=P+"LiveBridge$UseOn";
 static void require(boolean b,String why){if(!b)throw new IllegalStateException(why);}
 static ClassNode read(byte[] b){var n=new ClassNode();new ClassReader(b).accept(n,0);return n;}
 static byte[] read(JarFile j,String n)throws Exception{try(var i=j.getInputStream(j.getJarEntry(n+".class"))){return i.readAllBytes();}}
 static byte[] methodBytes(MethodNode method){var w=new ClassWriter(0);w.visit(69,ACC_PUBLIC,"Canonical",null,"java/lang/Object",null);method.accept(w);w.visitEnd();return w.toByteArray();}
 static String sha(byte[] b)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}
 static void verifiedWrite(byte[] old,ClassNode n,Path out,Map<String,Integer> expected)throws Exception{
  var w=new ClassWriter(new ClassReader(old),ClassWriter.COMPUTE_MAXS);n.accept(w);byte[] next=w.toByteArray();var a=read(old);var b=read(next);var removed=new HashMap<String,Integer>();
  for(var m:b.methods)for(var i:m.instructions.toArray())if(i instanceof MethodInsnNode c&&(c.owner.equals(LEDGER)||c.owner.equals(TAP)||c.owner.equals(RUNTIME))){
   int prefix=switch(c.name){case "offered"->4;case "status","stop","start"->1;case "observe"->4;case "accepted"->3;case "requestBreak"->2;case "observeBreak"->7;default->throw new IllegalStateException(c.name);};
   for(int k=0;k<prefix;k++){var prev=i.getPrevious();require(prev!=null&&prev.getOpcode()>=0,"hook shape");m.instructions.remove(prev);}
   m.instructions.remove(i);removed.merge(c.owner.equals(RUNTIME)?"runtime"+c.name:c.name,1,Integer::sum);
  }
  require(removed.equals(expected)&&a.methods.size()==b.methods.size(),"actual hooks "+removed+" expected "+expected);
  int exact=0;for(int i=0;i<a.methods.size();i++){var x=a.methods.get(i);var y=b.methods.get(i);y.maxStack=x.maxStack;y.maxLocals=x.maxLocals;require(Arrays.equals(methodBytes(x),methodBytes(y)),"old method changed "+n.name+" "+x.name+x.desc);exact++;}
  Path dest=out.resolve(n.name+".class");Files.createDirectories(dest.getParent());Files.write(dest,next);System.out.println(n.name+" old methods normalized exact="+exact+" hooks="+removed);
 }
 static MethodNode method(ClassNode n,String name,String desc){return n.methods.stream().filter(m->m.name.equals(name)&&m.desc.equals(desc)).findFirst().orElseThrow();}
 static InsnList varsCall(int[] op,int[] v,String owner,String name,String desc){var q=new InsnList();for(int i=0;i<op.length;i++)q.add(new VarInsnNode(op[i],v[i]));q.add(new MethodInsnNode(INVOKESTATIC,owner,name,desc,false));return q;}
 public static void main(String[] args)throws Exception{
  Path out=Path.of(args[1]);try(var j=new JarFile(args[0])){
   String t=P+"GalleryPlugin";byte[] old=read(j,t);require(sha(old).equals("ba87bb5d9661ba4cef055c0f95550b7d5f38ce7df1bf75b54a76ada674cf28c4"),"exact current GalleryPlugin");var n=read(old);
   var offer=method(n,"offerVisualPack","(L"+PLAYER+";Z)V");int count=0;for(var ins:offer.instructions.toArray())if(ins.getOpcode()==RETURN){var q=new InsnList();q.add(new VarInsnNode(ALOAD,0));q.add(new VarInsnNode(ALOAD,1));q.add(new VarInsnNode(ALOAD,0));q.add(new FieldInsnNode(GETFIELD,t,"visualPack","L"+P+"PackHttp;"));q.add(new MethodInsnNode(INVOKESTATIC,LEDGER,"offered","(L"+PLUGIN+";L"+PLAYER+";L"+P+"PackHttp;)V",false));offer.instructions.insertBefore(ins,q);count++;}require(count==1,"actual pack offer exit");
   var status=method(n,"onResourcePackStatus","(L"+RESOURCE+";)V");count=0;for(var ins:status.instructions.toArray())if(ins.getOpcode()==RETURN){status.instructions.insertBefore(ins,varsCall(new int[]{ALOAD},new int[]{1},LEDGER,"status","(L"+RESOURCE+";)V"));count++;}require(count==1,"actual pack status exit");
   var enable=method(n,"onEnable","()V");int starts=0;for(var ins:enable.instructions.toArray())if(ins.getOpcode()==RETURN){enable.instructions.insertBefore(ins,varsCall(new int[]{ALOAD},new int[]{0},RUNTIME,"start","(L"+PLUGIN+";)V"));starts++;}
   require(starts>0,"runtime enable exit");
   var disable=method(n,"onDisable","()V");disable.instructions.insert(varsCall(new int[]{ALOAD},new int[]{0},LEDGER,"stop","(L"+PLUGIN+";)V"));disable.instructions.insert(varsCall(new int[]{ALOAD},new int[]{0},RUNTIME,"stop","(L"+PLUGIN+";)V"));
   verifiedWrite(old,n,out,Map.of("offered",1,"status",1,"stop",1,"runtimestart",starts,"runtimestop",1));
   t=P+"LiveBridge";old=read(j,t);require(sha(old).equals("f28275412cc1221a21d22e3e65e2e206f2798a859b7a40cf05bf655382cc7364"),"exact current LiveBridge");n=read(old);
   var use=method(n,"useOn","(L"+PLAYER+";L"+BLOCK+";Lorg/bukkit/block/BlockFace;Ljava/lang/String;ZLorg/bukkit/util/Vector;Ljava/util/function/Function;)L"+USE+";");
   count=0;for(var ins:use.instructions.toArray())if(ins.getOpcode()==ARETURN){
    var prev=ins.getPrevious();while(prev!=null&&prev.getOpcode()<0)prev=prev.getPrevious();require(prev instanceof MethodInsnNode m&&m.owner.equals(USE)&&m.name.equals("<init>"),"exact original UseOn return");
    var q=new InsnList();q.add(new VarInsnNode(ALOAD,2));q.add(new InsnNode(SWAP));q.add(new VarInsnNode(ALOAD,12));q.add(new InsnNode(SWAP));
    q.add(new MethodInsnNode(INVOKESTATIC,TAP,"observe","(L"+BLOCK+";Ljava/lang/String;L"+USE+";)L"+USE+";",false));use.instructions.insertBefore(ins,q);count++;}
   require(count==1,"one source use return");
   var accept=method(n,"commitDynamicAction","(L"+BLOCK+";L"+USE+";ZLjava/util/function/Function;)V");count=0;
   for(var ins:accept.instructions.toArray())if(ins.getOpcode()==RETURN){accept.instructions.insertBefore(ins,varsCall(new int[]{ALOAD,ALOAD,ILOAD},new int[]{1,2,3},TAP,"accepted","(L"+BLOCK+";L"+USE+";Z)V"));count++;}
   require(count==2,"two original target commit exits");
   var br=method(n,"breakBlock","(L"+PLAYER+";L"+BLOCK+";Ljava/lang/String;Ljava/util/function/Function;)L"+P+"LiveBridge$Broken;");
   int request=0,observe=0;
   for(var ins:br.instructions.toArray())if(ins instanceof MethodInsnNode m&&m.owner.equals(t)){
    if(m.name.equals("call")&&m.desc.equals("(Ljava/lang/String;)Ljava/lang/String;")){
     var str=ins.getPrevious();while(str.getOpcode()<0)str=str.getPrevious();require(str instanceof MethodInsnNode z&&z.owner.equals("java/lang/StringBuilder")&&z.name.equals("toString"),"actual source break request builder");
     var load=str.getPrevious();while(load.getOpcode()<0)load=load.getPrevious();require(load instanceof VarInsnNode v&&v.var==5&&v.getOpcode()==ALOAD,"actual source break input");
     br.instructions.insertBefore(load,varsCall(new int[]{ALOAD,ALOAD},new int[]{2,5},TAP,"requestBreak","(L"+BLOCK+";Ljava/lang/StringBuilder;)V"));request++;
    }
    if(m.name.equals("parse")&&m.desc.equals("(Ljava/lang/String;)L"+P+"LiveBridge$State;")){
     var store=ins.getNext();while(store.getOpcode()<0)store=store.getNext();require(store instanceof VarInsnNode v&&v.var==13&&v.getOpcode()==ASTORE,"actual break parse before PDC removal");
     var q=new InsnList();q.add(new VarInsnNode(ALOAD,0));q.add(new FieldInsnNode(GETFIELD,t,"plugin","L"+PLUGIN+";"));q.add(new VarInsnNode(ALOAD,2));q.add(new VarInsnNode(ALOAD,9));q.add(new VarInsnNode(ILOAD,10));q.add(new VarInsnNode(ALOAD,13));q.add(new VarInsnNode(ALOAD,12));
     q.add(new MethodInsnNode(INVOKESTATIC,TAP,"observeBreak","(L"+PLUGIN+";L"+BLOCK+";Ljava/lang/String;ZL"+P+"LiveBridge$State;Ljava/util/List;)V",false));br.instructions.insert(store,q);observe++;
    }
   }
   require(request==1&&observe==1,"one actual source break request and final reply");
   verifiedWrite(old,n,out,Map.of("observe",1,"accepted",2,"requestBreak",1,"observeBreak",1));
  }
 }
}
