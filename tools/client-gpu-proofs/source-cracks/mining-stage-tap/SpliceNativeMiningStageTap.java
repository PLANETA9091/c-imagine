import java.nio.file.*;
import java.util.*;
import java.util.jar.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** Add two narrowly constrained observer hooks to the exact active V54 native mining class. */
public class SpliceNativeMiningStageTap {
    static final String TYPE="dev/cim/f2v/NativeMining",TAP="dev/cim/f2v/NativeCrackStageTap";
    public static void main(String[] args)throws Exception{
        byte[] orig;try(var j=new JarFile(args[0]);var i=j.getInputStream(j.getJarEntry(TYPE+".class"))){orig=i.readAllBytes();}
        var node=new ClassNode();new ClassReader(orig).accept(node,0);
        int tick=0,disable=0;
        for(var m:node.methods){
            if(m.name.equals("tick")&&m.desc.equals("()V")){
                for(var ins:m.instructions.toArray())if(ins instanceof MethodInsnNode call&&call.owner.equals("dev/cim/f2v/NativeCrack")&&call.name.equals("refresh")&&call.desc.equals("(Ljava/util/Map;)V")){
                    var add=new InsnList();add.add(new VarInsnNode(Opcodes.ALOAD,1));add.add(new VarInsnNode(Opcodes.ALOAD,0));add.add(new FieldInsnNode(Opcodes.GETFIELD,TYPE,"lane","Ldev/cim/f2v/LiveLane;"));add.add(new VarInsnNode(Opcodes.ALOAD,0));add.add(new FieldInsnNode(Opcodes.GETFIELD,TYPE,"clock","J"));add.add(new MethodInsnNode(Opcodes.INVOKESTATIC,TAP,"publish","(Ljava/util/Map;Ldev/cim/f2v/LiveLane;J)V",false));m.instructions.insert(ins,add);m.maxStack=Math.max(m.maxStack,4);tick++;
                }
            }
            if(m.name.equals("disable")&&m.desc.equals("(Lorg/bukkit/event/server/PluginDisableEvent;)V")){
                for(var ins:m.instructions.toArray())if(ins instanceof MethodInsnNode call&&call.owner.equals("dev/cim/f2v/NativeCrack")&&call.name.equals("clear")&&call.desc.equals("()V")){
                    m.instructions.insert(ins,new MethodInsnNode(Opcodes.INVOKESTATIC,TAP,"disable","()V",false));disable++;
                }
            }
        }
        if(tick!=1||disable!=1)throw new IllegalStateException("unexpected exact hook count "+tick+" "+disable);
        var writer=new ClassWriter(new ClassReader(orig),0);node.accept(writer);
        // Verify exact existing code reconstruction after removing only the known instructions.
        var candidate=new ClassNode();new ClassReader(writer.toByteArray()).accept(candidate,0);
        int stripped=0;
        for(var m:candidate.methods)for(var ins:m.instructions.toArray())if(ins instanceof MethodInsnNode c&&c.owner.equals(TAP)){
            int n=c.name.equals("publish")?6:1;if(!c.name.equals("publish")&&!c.name.equals("disable"))throw new IllegalStateException("unexpected hook");
            for(int i=1;i<n;i++){var prev=ins.getPrevious();if(prev==null||prev.getOpcode()<0)throw new IllegalStateException("hook shape");m.instructions.remove(prev);}
            m.instructions.remove(ins);stripped++;
        }
        if(stripped!=2)throw new IllegalStateException();
        var baseline=new ClassNode();new ClassReader(orig).accept(baseline,0);
        if(candidate.methods.size()!=baseline.methods.size())throw new IllegalStateException();
        // Compare method instruction stream after stripping by emitting each into identical canonical ClassWriter.
        int checked=0;
        for(int i=0;i<baseline.methods.size();i++){
            var a=baseline.methods.get(i);var b=candidate.methods.get(i);b.maxStack=a.maxStack;
            if(!Arrays.equals(methodBytes(a),methodBytes(b)))throw new IllegalStateException("old method changed: "+a.name+a.desc);
            checked++;
        }
        Path out=Path.of(args[1],TYPE+".class");Files.createDirectories(out.getParent());Files.write(out,writer.toByteArray());
        System.out.println("NativeMining existing methods normalized byte-exact="+checked+"; one stage tap, one plugin-disable hook");
    }
    static byte[] methodBytes(MethodNode method){var w=new ClassWriter(0);w.visit(65,Opcodes.ACC_PUBLIC,"Canonical",null,"java/lang/Object",null);method.accept(w);w.visitEnd();return w.toByteArray();}
}
