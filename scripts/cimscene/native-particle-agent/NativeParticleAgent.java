package dev.cim.instrument;

import java.lang.instrument.*;
import java.security.ProtectionDomain;
import java.util.*;
import java.util.jar.JarFile;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** Read-only, version-pinned Create client particle probe, no renderer mutation. */
public final class NativeParticleAgent implements Opcodes {
    private static final String P="com/simibubi/create/content/kinetics/base/RotationIndicatorParticle";
    private static final String S="dev/cim/instrument/NativeParticleCapture";
    private static final String V="net/minecraft/world/phys/Vec3";
    public static void premain(String sinkJar, Instrumentation inst) throws Exception {
        inst.appendToBootstrapClassLoaderSearch(new JarFile(sinkJar));
        Module sink=Class.forName(S.replace('/','.'),true,null).getModule();
        inst.addTransformer(new ClassFileTransformer(){
            @Override public byte[] transform(Module module,ClassLoader loader,String name,Class<?> redef,ProtectionDomain domain,byte[] bytes) {
                if(!P.equals(name))return null;
                try {
                    if(module!=null&&module.isNamed())inst.redefineModule(module,Set.of(sink),Map.of(),Map.of(),Set.of(),Map.of());
                    ClassNode c=new ClassNode();new ClassReader(bytes).accept(c,0);
                    MethodNode constructor=method(c,"<init>","(Lnet/minecraft/client/multiplayer/ClientLevel;DDDIFFFLnet/minecraft/core/Direction$Axis;IZLnet/minecraft/client/particle/SpriteSet;)V");
                    MethodNode tick=method(c,"tick","()V");
                    MethodNode render=method(c,"render","(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/client/Camera;F)V");
                    hookReturn(constructor,"spawn");hookReturn(tick,"tick");
                    MethodNode move=method(c,"move","(DDD)V");
                    int clockHits=0;
                    for(AbstractInsnNode i:move.instructions.toArray()) if(i instanceof MethodInsnNode m &&
                        m.getOpcode()==INVOKESTATIC && m.name.equals("getTicks") &&
                        m.owner.equals("net/createmod/catnip/animation/AnimationTickHolder") && m.desc.endsWith(")I")){
                        InsnList clock=new InsnList();clock.add(new InsnNode(DUP));clock.add(new VarInsnNode(ALOAD,0));
                        clock.add(new InsnNode(SWAP));clock.add(new MethodInsnNode(INVOKESTATIC,S,"clock","(Ljava/lang/Object;I)V",false));
                        move.instructions.insert(i,clock);clockHits++;
                    }
                    if(clockHits!=1)throw new IllegalStateException("clock site count "+clockHits);
                    int hits=0;
                    for(AbstractInsnNode i:render.instructions.toArray()) if(i instanceof MethodInsnNode m &&
                        m.getOpcode()==INVOKESPECIAL && m.name.equals("render") && m.owner.equals("net/minecraft/client/particle/SimpleAnimatedParticle")) {
                        // Only the existing visible branch reaches this call.
                        render.instructions.insertBefore(i,note("render"));hits++;
                    }
                    if(hits!=1)throw new IllegalStateException("render site count "+hits);
                    ClassWriter w=new ClassWriter(ClassWriter.COMPUTE_MAXS);c.accept(w);
                    System.err.println("[native-particle-agent] instrumented "+P);
                    return w.toByteArray();
                }catch(Throwable failure){throw new AssertionError("native particle probe mismatch "+name+": "+failure);}
            }
        });
    }
    private static MethodNode method(ClassNode c,String name,String desc){
        var m=c.methods.stream().filter(x->x.name.equals(name)&&x.desc.equals(desc)).toList();
        if(m.size()!=1)throw new IllegalStateException(name+desc);
        return m.get(0);
    }
    private static void hookReturn(MethodNode m,String kind){
        int hits=0;for(AbstractInsnNode i:m.instructions.toArray())if(i.getOpcode()==RETURN){m.instructions.insertBefore(i,note(kind));hits++;}
        if(hits!=1)throw new IllegalStateException(kind+" return count "+hits);
    }
    private static void field(InsnList a,String n,String d){a.add(new VarInsnNode(ALOAD,0));a.add(new FieldInsnNode(GETFIELD,P,n,d));}
    private static InsnList note(String kind){
        InsnList a=new InsnList();a.add(new LdcInsnNode(kind));a.add(new VarInsnNode(ALOAD,0));
        for(String n:List.of("x","y","z")){field(a,"origin","L"+V+";");a.add(new FieldInsnNode(GETFIELD,V,n,"D"));}
        for(String n:List.of("x","y","z"))field(a,n,"D");
        field(a,"age","I");field(a,"lifetime","I");field(a,"isVisible","Z");field(a,"removed","Z");
        for(String n:List.of("radius","quadSize","rCol","gCol","bCol","alpha"))field(a,n,"F");
        field(a,"sprite","Lnet/minecraft/client/renderer/texture/TextureAtlasSprite;");
        a.add(new MethodInsnNode(INVOKEVIRTUAL,"net/minecraft/client/renderer/texture/TextureAtlasSprite","contents","()Lnet/minecraft/client/renderer/texture/SpriteContents;",false));
        a.add(new MethodInsnNode(INVOKEVIRTUAL,"net/minecraft/client/renderer/texture/SpriteContents","name","()Lnet/minecraft/resources/ResourceLocation;",false));
        a.add(new MethodInsnNode(INVOKEVIRTUAL,"java/lang/Object","toString","()Ljava/lang/String;",false));
        a.add(new MethodInsnNode(INVOKESTATIC,S,"note","(Ljava/lang/String;Ljava/lang/Object;DDDDDDIIZZFFFFFFLjava/lang/String;)V",false));return a;
    }
}
