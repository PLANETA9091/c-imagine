package net.cim.probe;

import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.security.ProtectionDomain;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

/**
 * 14-e332 THE CLIENT BAKE PROBE AGENT: weaves
 * {@code net.minecraft.client.resources.model.cuboid.UnbakedCuboidGeometry}
 * 's static {@code bake(List, TextureSlots, ModelBaker, ModelState,
 * ModelDebugName)} so every return calls {@link BakeProbe#hit} with the
 * result, the element list and the model debug name (the 26.3 client is
 * unobfuscated — the class names are stable; any drift degrades to a no-op
 * pass-through, the agent NEVER breaks the boot). Launched with
 * {@code -javaagent:...bake-probe.jar} on the ours client's launch line.
 */
public final class BakeProbeAgent {
    private BakeProbeAgent() {
    }

    /** The loader the transform runs under (kept for the future probes that
     *  may need to resolve client types). */
    private static volatile ClassLoader weaveLoader;

    public static void premain(String args, Instrumentation inst) {
        System.out.println("[cim-bake] agent armed (args=" + args + ")");
        inst.addTransformer(new ClassFileTransformer() {
            @Override
            public byte[] transform(ClassLoader loader, String className,
                                    Class<?> classBeingRedefined,
                                    ProtectionDomain protectionDomain,
                                    byte[] classfileBuffer) {
                try {
                    if (!"net/minecraft/client/resources/model/cuboid/UnbakedCuboidGeometry"
                            .equals(className)) {
                        return null;
                    }
                    return weave(classfileBuffer, loader);
                } catch (Throwable t) {
                    System.out.println("[cim-bake] weave failed (pass-through): " + t);
                    return null;
                }
            }
        }, true);
        Runtime.getRuntime().addShutdownHook(new Thread(BakeProbe::dump));
    }

    /** Duplicates every return of the STATIC
     *  {@code bake(List,TextureSlots,ModelBaker,ModelState,ModelDebugName)}
     *  with {@code BakeProbe.hit(result, elements, name)} — the stack at
     *  ARETURN carries [result]; {@code aload 0} (the elements list) then
     *  {@code aload 4} (the debug name) give the push order the probe
     *  expects. The instance overload delegates to the static one, so the
     *  static choke point sees every cuboid bake.
     *
     *  <p>14-e333 THE FRAME-PASS-THROUGH LAW (the #682 run's VerifyError
     *  receipt): COMPUTE_FRAMES recomputes EVERY frame and its simulation
     *  diverges from the JVM's verifier on this method's merge shapes (the
     *  chop-vs-full encoding at the early-return branch target measured
     *  Operand stack underflow at the woven areturn). The insertions are
     *  stack-neutral at every frame point (the probe consumes what the
     *  aload pair pushes, right before the return — no frame ever sits
     *  inside the insertion), so the ORIGINAL frames pass through with only
     *  the maxs recomputed — the frames' own semantics stay exactly the
     *  client compiler's.
     *  The instance overload delegates to the static one, so the static
     *  choke point sees every cuboid bake. */
    private static byte[] weave(byte[] bytes, ClassLoader loader) {
        ClassReader reader = new ClassReader(bytes);
        ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
        ClassVisitor visitor = new ClassVisitor(Opcodes.ASM9, writer) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor,
                                             String signature, String[] exceptions) {
                MethodVisitor mv = super.visitMethod(access, name, descriptor, signature,
                        exceptions);
                boolean isStaticBake = (access & Opcodes.ACC_STATIC) != 0
                        && "bake".equals(name)
                        && "(Ljava/util/List;Lnet/minecraft/client/resources/model/sprite/TextureSlots;Lnet/minecraft/client/resources/model/ModelBaker;Lnet/minecraft/client/renderer/block/dispatch/ModelState;Lnet/minecraft/client/resources/model/ModelDebugName;)Lnet/minecraft/client/resources/model/geometry/QuadCollection;".equals(descriptor);
                if (!isStaticBake) {
                    return mv;
                }
                System.out.println("[cim-bake] weaving static bake " + descriptor);
                return new MethodVisitor(Opcodes.ASM9, mv) {
                    @Override
                    public void visitInsn(int opcode) {
                        if (opcode == Opcodes.ARETURN) {
                            // 14-e333 THE DUP LAW (the #682 run's second receipt,
                            // the local forced-verification repro): the stack at
                            // ARETURN carries [result] — the hit call's args must
                            // ride a DUPLICATE, the call pops (name, elements,
                            // copy) and the ORIGINAL result stays for the return.
                            // Without the dup the invokestatic consumed the
                            // result and the areturn popped an empty stack.
                            super.visitInsn(Opcodes.DUP);
                            super.visitVarInsn(Opcodes.ALOAD, 0);
                            super.visitVarInsn(Opcodes.ALOAD, 4);
                            super.visitMethodInsn(Opcodes.INVOKESTATIC,
                                    "net/cim/probe/BakeProbe", "hit",
                                    "(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;)V",
                                    false);
                        }
                        super.visitInsn(opcode);
                    }
                };
            }
        };
        reader.accept(visitor, 0);
        return writer.toByteArray();
    }
}
