package dev.cim.instrument;

import java.lang.instrument.*;
import java.security.ProtectionDomain;
import java.util.*;
import java.util.jar.JarFile;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** Version-pinned native bytecode probe. Reject incompatible methods instead of guessing. */
public final class NativeShadeAgent implements Opcodes {
    private static final String SINK="dev/cim/instrument/NativeShadeCapture";
    private static final String KINETIC="com/simibubi/create/content/kinetics/base/KineticBlockEntityRenderer";
    private static final String VISUAL="com/simibubi/create/content/kinetics/base/SingleAxisRotatingVisual";
    private static final String ORIENTED="com/simibubi/create/content/kinetics/base/OrientedRotatingVisual";
    private static final String BE="com/simibubi/create/content/kinetics/base/KineticBlockEntity";
    private static final String BUFFER="net/createmod/catnip/render/ShadeSeparatingSuperByteBuffer";
    private static final String POS="net/minecraft/core/BlockPos";
    private static final String V3="org/joml/Vector3f";
    private static final String V4="org/joml/Vector4f";
    private static final String DESC_VERTEX="(IIZZFFFFFFFFFFFFFFIFFF)V";
    public static void premain(String sinkJar, Instrumentation inst) throws Exception {
        inst.appendToBootstrapClassLoaderSearch(new JarFile(sinkJar));
        Module sink=Class.forName(SINK.replace('/','.'),true,null).getModule();
        inst.addTransformer(new ClassFileTransformer(){
            @Override public byte[] transform(Module module,ClassLoader loader,String name,Class<?> redef,ProtectionDomain domain,byte[] bytes) {
                if(!KINETIC.equals(name)&&!BUFFER.equals(name)&&!VISUAL.equals(name)&&!ORIENTED.equals(name))return null;
                try {
                    if(module!=null&&module.isNamed())inst.redefineModule(module,Set.of(sink),Map.of(),Map.of(),Set.of(),Map.of());
                    ClassNode c=new ClassNode();new ClassReader(bytes).accept(c,0);
                    if(KINETIC.equals(name))kinetic(c);else if(VISUAL.equals(name)||ORIENTED.equals(name))visual(c);else buffer(c);
                    ClassWriter w=new ClassWriter(ClassWriter.COMPUTE_MAXS);c.accept(w);
                    System.err.println("[native-shade-agent] instrumented "+name);
                    return w.toByteArray();
                }catch(Throwable failure){throw new AssertionError("native shade probe mismatch "+name+": "+failure);}
            }
        });
    }
    private static MethodNode method(ClassNode c,String name,String desc){
        var matches=c.methods.stream().filter(m->m.name.equals(name)&&m.desc.equals(desc)).toList();
        if(matches.size()!=1)throw new IllegalStateException(name+desc);
        return matches.get(0);
    }
    private static MethodInsnNode call(String owner,String name,String desc){return new MethodInsnNode(INVOKESTATIC,owner,name,desc,false);}
    private static void invoke(InsnList a,String owner,String name,String desc){a.add(new MethodInsnNode(INVOKEVIRTUAL,owner,name,desc,false));}
    private static void load(InsnList a,int op,int slot){a.add(new VarInsnNode(op,slot));}
    private static void kinetic(ClassNode c){
        MethodNode m=method(c,"renderRotatingBuffer","(L"+BE+";Lnet/createmod/catnip/render/SuperByteBuffer;Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;I)V");
        InsnList a=new InsnList();
        for(String coordinate:List.of("getX","getY","getZ")){
            load(a,ALOAD,0);invoke(a,BE,"getBlockPos","()L"+POS+";");invoke(a,POS,coordinate,"()I");
        }
        load(a,ALOAD,0);invoke(a,BE,"getSpeed","()F");a.add(call(SINK,"enter","(IIIF)V"));
        m.instructions.insert(a);
        for(AbstractInsnNode i:m.instructions.toArray())if(i.getOpcode()==RETURN)m.instructions.insertBefore(i,call(SINK,"leave","()V"));
        MethodNode angle=method(c,"getAngleForBe","(L"+BE+";L"+POS+";Lnet/minecraft/core/Direction$Axis;)F");
        int hits=0;
        for(AbstractInsnNode i:angle.instructions.toArray())if(i.getOpcode()==FRETURN){
            InsnList note=new InsnList();load(note,FLOAD,3);load(note,FLOAD,5);note.add(call(SINK,"clock","(FF)V"));
            angle.instructions.insertBefore(i,note);hits++;
        }
        if(hits!=1)throw new IllegalStateException("unexpected angle return");
    }
    private static void visual(ClassNode c) {
        boolean oriented=c.name.equals(ORIENTED);
        MethodNode m=method(c,"<init>","(Ldev/engine_room/flywheel/api/visualization/VisualizationContext;L"+BE+";FLnet/minecraft/core/Direction;"+(oriented?"Lnet/minecraft/core/Direction;":"")+"Ldev/engine_room/flywheel/api/model/Model;)V");
        int hits=0;
        for(AbstractInsnNode i:m.instructions.toArray())if(i.getOpcode()==RETURN) {
            InsnList a=new InsnList();
            for(String coordinate:List.of("getX","getY","getZ")) {
                load(a,ALOAD,2);invoke(a,BE,"getBlockPos","()L"+POS+";");invoke(a,POS,coordinate,"()I");
            }
            load(a,ALOAD,2);invoke(a,BE,"getSpeed","()F");
            load(a,ALOAD,oriented?6:5);load(a,ALOAD,0);
            a.add(new FieldInsnNode(GETFIELD,c.name,"rotatingModel","Lcom/simibubi/create/content/kinetics/base/RotatingInstance;"));
            a.add(call(SINK,"flywheel","(IIIFLjava/lang/Object;Ljava/lang/Object;)V"));
            m.instructions.insertBefore(i,a);hits++;
        }
        if(hits!=1)throw new IllegalStateException("unexpected visual return");
    }
    private static void components(InsnList a,int slot,String type){
        for(String k:List.of("x","y","z")){load(a,ALOAD,slot);invoke(a,type,k,"()F");}
    }
    private static void buffer(ClassNode c){
        MethodNode m=method(c,"renderInto","(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;)V");
        int pre=0,post=0;
        for(AbstractInsnNode i:m.instructions.toArray()){
            if(i instanceof VarInsnNode v && v.getOpcode()==FSTORE&&v.var==31){
                InsnList a=new InsnList();
                for(int slot=28;slot<=31;slot++)load(a,FLOAD,slot);
                a.add(call(SINK,"pre","(FFFF)V"));m.instructions.insert(i,a);pre++;
            }
            if(i instanceof MethodInsnNode v && v.owner.equals("com/mojang/blaze3d/vertex/VertexConsumer") && v.name.equals("addVertex")&&v.desc.equals("(FFF)Lcom/mojang/blaze3d/vertex/VertexConsumer;")){
                // Immediately before addVertex: the existing consumer + xyz
                // stay on stack, our independent reads leave them untouched.
                InsnList a=new InsnList();
                for(int slot: new int[]{18,19,13,14})load(a,ILOAD,slot);
                components(a,7,V4);components(a,8,V3);components(a,10,V3);components(a,11,V3);
                load(a,FLOAD,32);load(a,FLOAD,33);load(a,ILOAD,35);
                for(int slot=28;slot<=30;slot++)load(a,FLOAD,slot);
                a.add(call(SINK,"vertex",DESC_VERTEX));m.instructions.insertBefore(i,a);post++;
            }
        }
        if(pre!=1||post!=1)throw new IllegalStateException("unexpected vertex sites "+pre+"/"+post);
    }
}
