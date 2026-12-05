package dev.cim.layer;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;

import java.util.ArrayList;
import java.util.List;

/**
 * Ordering contract of the dedicated-server dist strip (real NeoForge:
 * RuntimeDistCleaner is Phase.AFTER, so mixins see CLIENT members):
 * <ol>
 *   <li>a class with CLIENT members is deferred; the relocatable bytes keep the
 *       members (so a mixin @Shadow of a CLIENT method still resolves);</li>
 *   <li>after the mixin step the members are removed, with their lambda bodies;</li>
 *   <li>a CLIENT-annotated method a mixin merged in is removed too;</li>
 *   <li>a mixin class keeps its annotations (never deferred, so merged methods
 *       still carry CLIENT and are stripped on the target);</li>
 *   <li>a class without CLIENT members passes through byte-identical.</li>
 * </ol>
 */
public final class DistStripPhaseTest {
    private static final String ONLY_IN = "Lnet/neoforged/api/distmarker/OnlyIn;";
    private static final String DIST = "Lnet/neoforged/api/distmarker/Dist;";

    private DistStripPhaseTest() {
    }

    public static void main(String[] args) {
        DistStripPhase phase = new DistStripPhase();

        // 1) Create-shaped target: playSound(Z)V is CLIENT, plus a lambda host.
        byte[] target = classWithClientMethod("com/example/Sticker", false);
        DistStripPhase.Pending p = phase.defer("com.example.Sticker", target);
        expect(p.token != null, "a class with CLIENT members is deferred");
        expect(hasMethod(p.relocatable, "playSound", "(Z)V"),
                "the relocatable bytes keep the CLIENT member (shadow target resolvable)");
        expect(!hasVisibleOnlyIn(p.relocatable, "playSound"),
                "the CLIENT annotation is withheld from the relocator");
        byte[] stripped = phase.finish("com.example.Sticker", p.token, p.relocatable);
        expect(!hasMethod(stripped, "playSound", "(Z)V"), "after mixin the CLIENT member is removed");
        expect(!hasMethod(stripped, "lambda$playSound$0", "()V"),
                "the lambda body of a removed host is removed with it");
        expect(hasMethod(stripped, "tick", "()V"), "server members survive the strip");

        // 2) A CLIENT method merged into a server class by a mixin (no deferred keys).
        byte[] merged = classWithClientMethod("com/example/Item", true);
        expect(phase.defer("com.example.Item", classWithPlainMethod("com/example/Item")).token == null,
                "a class without CLIENT members is not deferred");
        byte[] afterMerge = phase.finish("com.example.Item", null, merged);
        expect(!hasMethod(afterMerge, "playSound", "(Z)V"),
                "a CLIENT-annotated method present after mixin is removed even without deferral");
        expect(hasMethod(afterMerge, "tick", "()V"), "the server method of the merged class survives");

        // 3) A mixin class is never deferred: its CLIENT annotations stay for the merge.
        byte[] mixin = classWithClientMethodAndMixin("com/example/MixinItem");
        expect(phase.defer("com.example.MixinItem", mixin).token == null,
                "a @Mixin class is not deferred (its CLIENT annotations reach the merge)");

        // 4) Pass-through: nothing to strip, the same bytes come back.
        byte[] plain = classWithPlainMethod("com/example/Plain");
        expect(phase.finish("com.example.Plain", null, plain) == plain,
                "a class with no CLIENT members is returned byte-identical");

        // 5) Key normalization drops relocation namespaces on both sides.
        expect(DistStripPhase.norm("cim/shadow/mc1211/net/minecraft/Foo").equals("net/minecraft/Foo"),
                "relocation namespace prefix is dropped for key matching");

        System.out.println("DistStripPhaseTest: ALL OK");
    }

    private static byte[] classWithClientMethod(String internal, boolean asMerged) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V21, Opcodes.ACC_PUBLIC | Opcodes.ACC_SUPER, internal, null, "java/lang/Object", null);
        method(cw, "tick", "()V", false);
        var m = cw.visitMethod(Opcodes.ACC_PUBLIC, "playSound", "(Z)V", null, null);
        annotateClient(m);
        m.visitCode();
        m.visitInsn(Opcodes.RETURN);
        m.visitMaxs(0, 0);
        m.visitEnd();
        var lam = cw.visitMethod(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC | Opcodes.ACC_SYNTHETIC,
                "lambda$playSound$0", "()V", null, null);
        lam.visitCode();
        lam.visitInsn(Opcodes.RETURN);
        lam.visitMaxs(0, 0);
        lam.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static byte[] classWithClientMethodAndMixin(String internal) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V21, Opcodes.ACC_PUBLIC | Opcodes.ACC_SUPER, internal, null, "java/lang/Object", null);
        var a = cw.visitAnnotation("Lorg/spongepowered/asm/mixin/Mixin;", false);
        a.visitEnd();
        var m = cw.visitMethod(Opcodes.ACC_PUBLIC, "initializeClient", "()V", null, null);
        annotateClient(m);
        m.visitCode();
        m.visitInsn(Opcodes.RETURN);
        m.visitMaxs(0, 0);
        m.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static byte[] classWithPlainMethod(String internal) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V21, Opcodes.ACC_PUBLIC | Opcodes.ACC_SUPER, internal, null, "java/lang/Object", null);
        method(cw, "tick", "()V", false);
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static void method(ClassWriter cw, String name, String desc, boolean client) {
        var m = cw.visitMethod(Opcodes.ACC_PUBLIC, name, desc, null, null);
        m.visitCode();
        m.visitInsn(Opcodes.RETURN);
        m.visitMaxs(0, 0);
        m.visitEnd();
    }

    private static void annotateClient(org.objectweb.asm.MethodVisitor m) {
        var a = m.visitAnnotation(ONLY_IN, true);
        a.visitEnum("value", DIST, "CLIENT");
        a.visitEnd();
    }

    private static boolean hasMethod(byte[] cls, String name, String desc) {
        for (MethodNode m : nodeOf(cls).methods) {
            if (m.name.equals(name) && m.desc.equals(desc)) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasVisibleOnlyIn(byte[] cls, String method) {
        for (MethodNode m : nodeOf(cls).methods) {
            if (m.name.equals(method) && m.visibleAnnotations != null) {
                List<String> descs = new ArrayList<>();
                for (AnnotationNode a : m.visibleAnnotations) {
                    descs.add(a.desc);
                }
                if (descs.contains(ONLY_IN)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static ClassNode nodeOf(byte[] cls) {
        ClassNode node = new ClassNode();
        new ClassReader(cls).accept(node, 0);
        return node;
    }

    private static void expect(boolean condition, String label) {
        if (!condition) {
            throw new AssertionError(label);
        }
    }
}
