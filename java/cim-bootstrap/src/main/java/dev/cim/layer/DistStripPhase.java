package dev.cim.layer;

import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodNode;

import dev.cim.bootstrap.DistPhase;
import dev.cim.bootstrap.ShadowClassLoader;

/**
 * Post-mixin {@code @OnlyIn(Dist.CLIENT)} member strip (the dedicated-server
 * side of NeoForge's {@code RuntimeDistCleaner}, which runs in
 * {@code Phase.AFTER} — after mixins have applied to the target).
 *
 * <p>{@link #defer} removes the CLIENT {@code OnlyIn} annotation from the
 * class's members (so the relocator leaves them in place) and remembers
 * which members those were; {@link #finish} removes them after the mixin
 * transform, together with the {@code lambda$<host>$n} bodies of removed
 * hosts (the same rule the relocator applied). Member keys are compared
 * after dropping the {@code cim/shadow/<ns>/} relocation prefix, because the
 * descriptor of a removed member is relocated between the two steps.
 */
final class DistStripPhase implements DistPhase {

    private static final byte[] ONLY_IN_UTF8 =
            "Lnet/neoforged/api/distmarker/OnlyIn;".getBytes(StandardCharsets.UTF_8);
    private static final byte[] ONLY_IN_RELOCATED_UTF8 =
            "distmarker/OnlyIn;".getBytes(StandardCharsets.UTF_8);
    private static final String ONLY_IN = "Lnet/neoforged/api/distmarker/OnlyIn;";
    private static final String DIST = "Lnet/neoforged/api/distmarker/Dist;";
    private static final String SHADOW_NS = "cim/shadow/[^/]+/";

    private static final class Token {
        final Set<String> keys;

        Token(Set<String> keys) {
            this.keys = keys;
        }
    }

    @Override
    public Pending defer(String name, byte[] original) {
        if (indexOf(original, ONLY_IN_UTF8) < 0) {
            return new Pending(original, null);
        }
        ClassNode node = new ClassNode();
        new ClassReader(original).accept(node, 0);
        // A mixin class keeps its CLIENT annotations: mixin copies annotated methods
        // into the target, and the target's post-mixin strip must see them. Mixin
        // classes are never defined, so they take the early relocator strip.
        if (hasMixinAnnotation(node)) {
            return new Pending(original, null);
        }
        Set<String> keys = new HashSet<>();
        for (FieldNode f : node.fields) {
            if (stripClientOnly(f.visibleAnnotations)) {
                keys.add(key(f.name, f.desc));
            }
        }
        for (MethodNode m : node.methods) {
            if (stripClientOnly(m.visibleAnnotations)) {
                keys.add(key(m.name, m.desc));
            }
        }
        if (keys.isEmpty()) {
            return new Pending(original, null);
        }
        ClassWriter cw = new ClassWriter(0);
        node.accept(cw);
        return new Pending(cw.toByteArray(), new Token(keys));
    }

    @Override
    public byte[] finish(String name, Object token, byte[] postMixin) {
        Set<String> keys = token instanceof Token t ? t.keys : Set.of();
        // Members a mixin merged into this class carry their own CLIENT
        // annotation (PhysicsStaffItemMixin → PhysicsStaffItem.initializeClient),
        // so the check runs on the post-mixin class, not only the recorded keys.
        if (keys.isEmpty() && indexOf(postMixin, ONLY_IN_UTF8) < 0
                && indexOf(postMixin, ONLY_IN_RELOCATED_UTF8) < 0) {
            return postMixin;
        }
        ClassNode node = new ClassNode();
        new ClassReader(postMixin).accept(node, 0);
        Set<String> removedNames = new HashSet<>();
        int removed = 0;
        var fi = node.fields.iterator();
        while (fi.hasNext()) {
            FieldNode f = fi.next();
            if (keys.contains(norm(key(f.name, f.desc))) || stripClientOnly(f.visibleAnnotations)) {
                fi.remove();
                removedNames.add(f.name);
                removed++;
            }
        }
        var mi = node.methods.iterator();
        while (mi.hasNext()) {
            MethodNode m = mi.next();
            if (keys.contains(norm(key(m.name, m.desc))) || stripClientOnly(m.visibleAnnotations)) {
                mi.remove();
                removedNames.add(m.name);
                removed++;
            }
        }
        // Lambda bodies of removed hosts (javac: lambda$<host>$<n>; a stripped
        // lambda may host further lambdas, hence the fixpoint).
        boolean changed = true;
        while (changed) {
            changed = false;
            var li = node.methods.iterator();
            while (li.hasNext()) {
                MethodNode m = li.next();
                String host = lambdaHost(m.name);
                if (host != null && removedNames.contains(host)) {
                    li.remove();
                    removedNames.add(m.name);
                    removed++;
                    changed = true;
                }
            }
        }
        if (removed == 0) {
            return postMixin;
        }
        ShadowClassLoader.addDeferredStripped(removed);
        String internal = name.replace('.', '/');
        System.out.println("[cim-reloc] dist-strip: " + internal + " removed " + removed
                + " @OnlyIn(CLIENT) member(s) (after mixin)");
        ClassWriter cw = new ClassWriter(0);
        node.accept(cw);
        return cw.toByteArray();
    }

    private static boolean hasMixinAnnotation(ClassNode node) {
        for (java.util.List<AnnotationNode> list : java.util.Arrays.asList(
                node.invisibleAnnotations, node.visibleAnnotations)) {
            if (list != null) {
                for (AnnotationNode a : list) {
                    if ("Lorg/spongepowered/asm/mixin/Mixin;".equals(a.desc)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /**
     * Remove the CLIENT OnlyIn annotation(s) from one member's visible
     * annotations; true when the member was client-only. Only Dist.CLIENT
     * counts (DEDICATED_SERVER-only members are kept, as before).
     */
    private static boolean stripClientOnly(java.util.List<AnnotationNode> annos) {
        if (annos == null) {
            return false;
        }
        boolean client = false;
        var it = annos.iterator();
        while (it.hasNext()) {
            AnnotationNode a = it.next();
            if (ONLY_IN.equals(norm(a.desc)) && isClient(a)) {
                it.remove();
                client = true;
            }
        }
        return client;
    }

    private static boolean isClient(AnnotationNode a) {
        if (a.values == null) {
            return false;
        }
        for (int i = 0; i + 1 < a.values.size(); i += 2) {
            if ("value".equals(a.values.get(i)) && a.values.get(i + 1) instanceof String[] e
                    && e.length == 2 && DIST.equals(norm(e[0])) && "CLIENT".equals(e[1])) {
                return true;
            }
            if ("value".equals(a.values.get(i)) && a.values.get(i + 1) instanceof java.util.List<?> l) {
                for (Object o : l) {
                    if (o instanceof String[] e2 && e2.length == 2 && DIST.equals(norm(e2[0]))
                            && "CLIENT".equals(e2[1])) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static String key(String name, String desc) {
        return norm(name + desc);
    }

    /** Drop relocation namespace segments so pre- and post-relocation keys match. */
    static String norm(String s) {
        return s.replaceAll(SHADOW_NS, "");
    }

    /** javac lambda naming: {@code lambda$<host>$<n>}; the host is between. */
    static String lambdaHost(String name) {
        if (!name.startsWith("lambda$")) {
            return null;
        }
        String rest = name.substring("lambda$".length());
        int idx = rest.lastIndexOf('$');
        if (idx <= 0) {
            return null;
        }
        return rest.substring(0, idx);
    }

    private static int indexOf(byte[] hay, byte[] needle) {
        outer:
        for (int i = 0; i + needle.length <= hay.length; i++) {
            for (int j = 0; j < needle.length; j++) {
                if (hay[i + j] != needle[j]) {
                    continue outer;
                }
            }
            return i;
        }
        return -1;
    }
}
