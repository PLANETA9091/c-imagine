package dev.cim.particles;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.AnalyzerException;
import org.objectweb.asm.tree.analysis.Frame;
import org.objectweb.asm.tree.analysis.SourceInterpreter;
import org.objectweb.asm.tree.analysis.SourceValue;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * The client-only particles of a mod's blocks, read from the bytecode of {@code Block#animateTick}.
 *
 * <p>The vanilla client calls {@code animateTick} once per rendered frame on random blocks near the camera
 * (ClientLevel.animateTick: 667 iterations at two ranges, each picking a block and calling its animateTick). A
 * mod's animateTick calls {@code level.addParticle(type, x, y, z, dx, dy, dz)}, which only the client runs. This
 * scanner finds those calls and bounds their arguments, so the plugin can emulate them on Paper:
 * <ul>
 *   <li>the type: a {@code GETSTATIC} of a particle type field, resolved to its id through the owner's
 *       {@code <clinit>} (the last string constant stored into the field; a vanilla {@code ParticleTypes} field
 *       is {@code minecraft:} + its lowercase name);</li>
 *   <li>each coordinate and velocity: a {@link Span}, the interval of the value, with a flag when it is the
 *       block's own coordinate plus the interval. Sources are constants, {@code RandomSource.nextFloat/nextDouble}
 *       (interval [0,1]), {@code nextInt(n)} ([0,n]), {@code BlockPos.getX/Y/Z}, and the arithmetic between them;
 *       anything else is unknown;</li>
 *   <li>the gate: the innermost conditional jump that skips the call. {@code nextInt(n)} compared with zero gives
 *       the chance; any other condition is {@code other} with an unknown chance.</li>
 * </ul>
 * The analysis is an ASM {@link Analyzer} over each method, so branches are handled by merging producers. It is
 * approximate by design: an interval hides the distribution inside it, and a gate on block state is not modelled.
 *
 * <p>Pure (ASM only). {@link #selftest()} builds fixture classes with ASM and checks the spans, the type resolution
 * and the gate.
 */
public final class AnimateTickScanner {

    /** The index the pack build writes: one row per client-only emission of a mod block class. */
    public static final String INDEX = "visual-animatetick.tsv";
    /** The method name and descriptor of the block hook the client calls (BlockState, Level, BlockPos, RandomSource). */
    public static final String ANIMATE_NAME = "animateTick";
    public static final String ANIMATE_DESC = "(Lnet/minecraft/world/level/block/state/BlockState;"
            + "Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/util/RandomSource;)V";
    private static final String ADD_DESC = "(Lnet/minecraft/core/particles/ParticleOptions;DDDDDD)V";
    private static final String ADD_DESC_FLAG = "(Lnet/minecraft/core/particles/ParticleOptions;ZDDDDDD)V";
    private static final String VANILLA_TYPES = "net/minecraft/core/particles/ParticleTypes";
    private static final String PARTICLE_OPTIONS_DESC = "Lnet/minecraft/core/particles/ParticleOptions;";
    private static final String RANDOM = "net/minecraft/util/RandomSource";
    private static final String BLOCK_POS = "net/minecraft/core/BlockPos";
    /** Producer chains longer than this are unknown (loops, long expressions). */
    private static final int MAX_DEPTH = 16;

    /**
     * An interval: the value lies in [lo, hi], plus the block's own coordinate when {@code block}. Known is false
     * when the analysis could not bound the value.
     */
    public record Span(double lo, double hi, boolean block, boolean known) {

        public static final Span UNKNOWN = new Span(0, 0, false, false);

        public static Span constant(double v) {
            return new Span(v, v, false, true);
        }

        /** True for a known constant (no interval, no block coordinate). */
        public boolean isConstant() {
            return known && !block && lo == hi;
        }

        Span plus(Span o) {
            if (!known || !o.known || (block && o.block)) {
                return UNKNOWN;
            }
            return new Span(lo + o.lo, hi + o.hi, block || o.block, true);
        }

        Span negate() {
            if (!known || block) {
                return UNKNOWN;
            }
            return new Span(-hi, -lo, false, true);
        }

        Span times(Span o) {
            if (!known || !o.known) {
                return UNKNOWN;
            }
            if (o.isConstant()) {
                return scale(this, o.lo);
            }
            if (isConstant()) {
                return scale(o, lo);
            }
            return UNKNOWN;
        }

        Span dividedBy(Span o) {
            if (!known || !o.isConstant() || o.lo == 0) {
                return UNKNOWN;
            }
            return scale(this, 1.0 / o.lo);
        }

        static Span scale(Span s, double k) {
            if (!s.known || (s.block && k != 1.0)) {
                return UNKNOWN;
            }
            double a = s.lo * k;
            double b = s.hi * k;
            return new Span(Math.min(a, b), Math.max(a, b), s.block, true);
        }

        static Span hull(Span a, Span b) {
            if (!a.known || !b.known || a.block != b.block) {
                return UNKNOWN;
            }
            return new Span(Math.min(a.lo, b.lo), Math.max(a.hi, b.hi), a.block, true);
        }
    }

    /** A gate on an emission: {@code none}, {@code random} with the chance the call runs (1/n for nextInt(n)), or {@code other}. */
    public record Gate(String kind, double chance) {
        public static final Gate NONE = new Gate("none", 1.0);
    }

    /** One client-only emission: the particle id, its gate, and the spans of the position and the velocity. */
    public record Emission(String particleId, Gate gate, Span x, Span y, Span z, Span dx, Span dy, Span dz) {
    }

    private AnimateTickScanner() {
    }

    /**
     * Scans the animateTick methods of the classes in {@code classes} (internal name -> class bytes, e.g.
     * {@code com/example/Block}). {@code support} holds classes only resolved against (the vanilla jar: its
     * {@code ParticleUtils} helpers, the mods' registries); it is not scanned. {@code namespace} is the mod id a bare
     * particle registration names. The result maps each declaring class's binary name ({@code com.example.Block}) to
     * its emissions, in code order.
     */
    public static Map<String, List<Emission>> scan(Map<String, byte[]> classes, Map<String, byte[]> support,
                                                   String namespace) {
        Map<String, byte[]> all = new HashMap<>(support);
        all.putAll(classes);
        Resolver resolver = new Resolver(all, namespace);
        Map<String, List<Emission>> out = new TreeMap<>();
        for (Map.Entry<String, byte[]> e : classes.entrySet()) {
            if (!new String(e.getValue(), StandardCharsets.ISO_8859_1).contains(ANIMATE_NAME)) {
                continue;
            }
            ClassNode node = resolver.node(e.getKey());
            if (node == null) {
                continue;
            }
            for (MethodNode m : node.methods) {
                if (!m.name.equals(ANIMATE_NAME) || !m.desc.equals(ANIMATE_DESC) || m.instructions.size() == 0) {
                    continue;
                }
                List<Emission> emissions = analyse(node.name, m, resolver);
                if (!emissions.isEmpty()) {
                    out.computeIfAbsent(node.name.replace('/', '.'), k -> new ArrayList<>()).addAll(emissions);
                }
            }
        }
        return out;
    }

    static List<Emission> analyse(String owner, MethodNode m, Resolver resolver) {
        List<Emission> out = new ArrayList<>();
        Frame<SourceValue>[] frames;
        try {
            frames = new Analyzer<>(new SourceInterpreter()).analyze(owner, m);
        } catch (AnalyzerException bad) {
            return out;
        }
        Method method = new Method(m, frames, resolver);
        for (int i = 0; i < m.instructions.size(); i++) {
            AbstractInsnNode insn = m.instructions.get(i);
            if (!(insn instanceof MethodInsnNode call) || !call.name.equals("addParticle")) {
                continue;
            }
            boolean flag = call.desc.equals(ADD_DESC_FLAG);
            if (!flag && !call.desc.equals(ADD_DESC)) {
                continue;
            }
            Frame<SourceValue> f = frames[i];
            if (f == null) {
                continue;
            }
            int base = f.getStackSize() - (flag ? 8 : 7);
            String id = method.particleOf(f, base);
            if (id == null) {
                continue;
            }
            int at = base + (flag ? 2 : 1);
            out.add(new Emission(id, method.gate(i),
                    method.span(f, at, 0), method.span(f, at + 1, 0), method.span(f, at + 2, 0),
                    method.span(f, at + 3, 0), method.span(f, at + 4, 0), method.span(f, at + 5, 0)));
        }
        // one level of helpers: a call that takes a ParticleOptions from a GETSTATIC (ParticleUtils.spawnParticleBelow)
        // emits what the callee's own addParticle emits for that parameter
        for (int i = 0; i < m.instructions.size(); i++) {
            if (!(m.instructions.get(i) instanceof MethodInsnNode call) || call.desc.equals(ADD_DESC)
                    || call.desc.equals(ADD_DESC_FLAG) || frames[i] == null) {
                continue;
            }
            Type[] args = Type.getArgumentTypes(call.desc);
            int base = frames[i].getStackSize() - args.length;
            for (int p = 0; p < args.length; p++) {
                if (!args[p].getDescriptor().equals(PARTICLE_OPTIONS_DESC)) {
                    continue;
                }
                String id = method.particleOf(frames[i], base + p);
                if (id == null) {
                    continue;
                }
                out.addAll(helperEmissions(call, args, p, id, method.gate(i), resolver));
            }
        }
        return out;
    }

    /** The emissions of a callee's addParticle whose type is its parameter {@code p}, under the caller's id and gate. */
    private static List<Emission> helperEmissions(MethodInsnNode call, Type[] args, int p, String id, Gate gate,
                                                  Resolver resolver) {
        List<Emission> out = new ArrayList<>();
        ClassNode owner = resolver.node(call.owner);
        if (owner == null) {
            return out;
        }
        boolean isStatic = call.getOpcode() == Opcodes.INVOKESTATIC;
        int slot = isStatic ? 0 : 1;
        for (int q = 0; q < p; q++) {
            slot += args[q].getSize();
        }
        for (MethodNode callee : owner.methods) {
            if (!callee.name.equals(call.name) || !callee.desc.equals(call.desc) || callee.instructions.size() == 0) {
                continue;
            }
            Frame<SourceValue>[] frames;
            try {
                frames = new Analyzer<>(new SourceInterpreter()).analyze(owner.name, callee);
            } catch (AnalyzerException bad) {
                return out;
            }
            Method method = new Method(callee, frames, resolver);
            for (int j = 0; j < callee.instructions.size(); j++) {
                if (!(callee.instructions.get(j) instanceof MethodInsnNode add) || !add.name.equals("addParticle")
                        || frames[j] == null || !(add.desc.equals(ADD_DESC) || add.desc.equals(ADD_DESC_FLAG))) {
                    continue;
                }
                boolean flag = add.desc.equals(ADD_DESC_FLAG);
                Frame<SourceValue> f = frames[j];
                int base = f.getStackSize() - (flag ? 8 : 7);
                Set<AbstractInsnNode> type = f.getStack(base).insns;
                if (type.size() != 1 || !(type.iterator().next() instanceof VarInsnNode v)
                        || v.getOpcode() != Opcodes.ALOAD || v.var != slot) {
                    continue;
                }
                int at = base + (flag ? 2 : 1);
                out.add(new Emission(id, gate, method.span(f, at, 0), method.span(f, at + 1, 0),
                        method.span(f, at + 2, 0), method.span(f, at + 3, 0), method.span(f, at + 4, 0),
                        method.span(f, at + 5, 0)));
            }
        }
        return out;
    }

    /** The analysis of one method: producers, spans and gates over the Analyzer's frames. */
    private static final class Method {
        private final MethodNode m;
        private final Frame<SourceValue>[] frames;
        private final Resolver resolver;

        Method(MethodNode m, Frame<SourceValue>[] frames, Resolver resolver) {
            this.m = m;
            this.frames = frames;
            this.resolver = resolver;
        }

        /** The particle id of the type argument at stack index {@code at}, or null (not a GETSTATIC of a known field). */
        String particleOf(Frame<SourceValue> f, int at) {
            Set<AbstractInsnNode> producers = f.getStack(at).insns;
            if (producers.size() != 1) {
                return null;
            }
            AbstractInsnNode p = producers.iterator().next();
            if (p instanceof FieldInsnNode fi && fi.getOpcode() == Opcodes.GETSTATIC) {
                return resolver.particleOf(fi.owner, fi.name);
            }
            return null;
        }

        /** The span of the stack value at {@code at} of frame {@code f}: the merge of its producers. */
        Span span(Frame<SourceValue> f, int at, int depth) {
            return merge(f.getStack(at).insns, depth);
        }

        private Span merge(Set<AbstractInsnNode> producers, int depth) {
            if (producers.isEmpty() || depth > MAX_DEPTH) {
                return Span.UNKNOWN;
            }
            Span acc = null;
            for (AbstractInsnNode p : producers) {
                Span s = eval(p, depth + 1);
                acc = acc == null ? s : Span.hull(acc, s);
                if (!acc.known) {
                    return Span.UNKNOWN;
                }
            }
            return acc;
        }

        /** The span a producing instruction pushes, from its own frame (the state before it). */
        private Span eval(AbstractInsnNode insn, int depth) {
            if (depth > MAX_DEPTH) {
                return Span.UNKNOWN;
            }
            int idx = m.instructions.indexOf(insn);
            Frame<SourceValue> f = frames[idx];
            int op = insn.getOpcode();
            if (insn instanceof LdcInsnNode ldc) {
                return ldc.cst instanceof Number n ? Span.constant(n.doubleValue()) : Span.UNKNOWN;
            }
            if (insn instanceof IntInsnNode ii && (op == Opcodes.BIPUSH || op == Opcodes.SIPUSH)) {
                return Span.constant(ii.operand);
            }
            if (op >= Opcodes.ICONST_M1 && op <= Opcodes.ICONST_5) {
                return Span.constant(op - Opcodes.ICONST_0);
            }
            if (op == Opcodes.LCONST_0 || op == Opcodes.LCONST_1) {
                return Span.constant(op - Opcodes.LCONST_0);
            }
            if (op >= Opcodes.FCONST_0 && op <= Opcodes.FCONST_2) {
                return Span.constant(op - Opcodes.FCONST_0);
            }
            if (op == Opcodes.DCONST_0 || op == Opcodes.DCONST_1) {
                return Span.constant(op - Opcodes.DCONST_0);
            }
            if (f == null) {
                return Span.UNKNOWN;
            }
            if (insn instanceof MethodInsnNode mi) {
                return call(mi, f, depth);
            }
            if (insn instanceof VarInsnNode v && op >= Opcodes.ILOAD && op <= Opcodes.ALOAD) {
                return load(v.var, f, depth);
            }
            switch (op) {
                case Opcodes.IADD, Opcodes.LADD, Opcodes.FADD, Opcodes.DADD:
                    return binary(f, depth, 0);
                case Opcodes.ISUB, Opcodes.LSUB, Opcodes.FSUB, Opcodes.DSUB:
                    return binary(f, depth, 1);
                case Opcodes.IMUL, Opcodes.LMUL, Opcodes.FMUL, Opcodes.DMUL:
                    return binary(f, depth, 2);
                case Opcodes.IDIV, Opcodes.LDIV, Opcodes.FDIV, Opcodes.DDIV:
                    return binary(f, depth, 3);
                case Opcodes.INEG, Opcodes.LNEG, Opcodes.FNEG, Opcodes.DNEG:
                    return merge(f.getStack(f.getStackSize() - 1).insns, depth).negate();
                default:
                    break;
            }
            // widening and narrowing conversions keep the span (an approximation for the int casts)
            if (op >= Opcodes.I2L && op <= Opcodes.I2S) {
                return merge(f.getStack(f.getStackSize() - 1).insns, depth);
            }
            return Span.UNKNOWN;
        }

        /** A binary operation: kind 0 add, 1 sub, 2 mul, 3 div; the operands are the two stack values below the result. */
        private Span binary(Frame<SourceValue> f, int depth, int kind) {
            int n = f.getStackSize();
            Span a = merge(f.getStack(n - 2).insns, depth);
            Span b = merge(f.getStack(n - 1).insns, depth);
            return switch (kind) {
                case 0 -> a.plus(b);
                case 1 -> a.plus(b.negate());
                case 2 -> a.times(b);
                default -> a.dividedBy(b);
            };
        }

        /** A local: the merge of the values stored into it (the stores' operands). A parameter is unknown. */
        private Span load(int var, Frame<SourceValue> f, int depth) {
            Set<AbstractInsnNode> stores = f.getLocal(var).insns;
            if (stores.isEmpty()) {
                return Span.UNKNOWN;
            }
            Span acc = null;
            for (AbstractInsnNode st : stores) {
                int op = st.getOpcode();
                if (!(st instanceof VarInsnNode) || op < Opcodes.ISTORE || op > Opcodes.ASTORE) {
                    return Span.UNKNOWN;
                }
                Frame<SourceValue> sf = frames[m.instructions.indexOf(st)];
                if (sf == null) {
                    return Span.UNKNOWN;
                }
                Span s = merge(sf.getStack(sf.getStackSize() - 1).insns, depth + 1);
                acc = acc == null ? s : Span.hull(acc, s);
                if (!acc.known) {
                    return Span.UNKNOWN;
                }
            }
            return acc;
        }

        private Span call(MethodInsnNode mi, Frame<SourceValue> f, int depth) {
            if (mi.owner.equals(RANDOM)) {
                switch (mi.name) {
                    case "nextFloat", "nextDouble":
                        return new Span(0, 1, false, true);
                    case "nextInt":
                        Span n = merge(f.getStack(f.getStackSize() - 1).insns, depth);
                        return n.isConstant() ? new Span(0, n.lo, false, true) : Span.UNKNOWN;
                    default:
                        return Span.UNKNOWN;
                }
            }
            if (mi.owner.equals(BLOCK_POS) && (mi.name.equals("getX") || mi.name.equals("getY") || mi.name.equals("getZ"))) {
                return new Span(0, 0, true, true);
            }
            return Span.UNKNOWN;
        }

        /** The gate of the call at index {@code i}: the innermost conditional jump before it that skips it. */
        Gate gate(int i) {
            JumpInsnNode gating = null;
            int gatingAt = -1;
            for (int j = 0; j < i; j++) {
                AbstractInsnNode insn = m.instructions.get(j);
                if (insn instanceof JumpInsnNode jump && isConditional(jump.getOpcode())) {
                    int target = m.instructions.indexOf(jump.label);
                    if (target > i && j > gatingAt) {
                        gating = jump;
                        gatingAt = j;
                    }
                }
            }
            if (gating == null) {
                return Gate.NONE;
            }
            Frame<SourceValue> f = frames[gatingAt];
            if (f == null || (gating.getOpcode() != Opcodes.IFEQ && gating.getOpcode() != Opcodes.IFNE)) {
                return new Gate("other", -1);
            }
            // IFEQ / IFNE on nextInt(n): the body runs when the value is zero (IFNE skips it) or non-zero (IFEQ)
            Set<AbstractInsnNode> producers = f.getStack(f.getStackSize() - 1).insns;
            if (producers.size() == 1 && producers.iterator().next() instanceof MethodInsnNode mi
                    && mi.owner.equals(RANDOM) && mi.name.equals("nextInt")) {
                Span n = merge(frames[m.instructions.indexOf(mi)].getStack(
                        frames[m.instructions.indexOf(mi)].getStackSize() - 1).insns, 0);
                if (n.isConstant() && n.lo > 0) {
                    double chance = gating.getOpcode() == Opcodes.IFNE ? 1.0 / n.lo : 1.0 - 1.0 / n.lo;
                    return new Gate("random", chance);
                }
            }
            return new Gate("other", -1);
        }

        private static boolean isConditional(int op) {
            return (op >= Opcodes.IFEQ && op <= Opcodes.IF_ACMPNE) || op == Opcodes.IFNULL || op == Opcodes.IFNONNULL;
        }
    }

    /** Parses the classes lazily and resolves a particle type field to its id through the owner's {@code <clinit>}. */
    static final class Resolver {
        private final Map<String, byte[]> bytes;
        private final String namespace;
        private final Map<String, ClassNode> cache = new HashMap<>();

        Resolver(Map<String, byte[]> bytes, String namespace) {
            this.bytes = bytes;
            this.namespace = namespace;
        }

        ClassNode node(String internalName) {
            if (cache.containsKey(internalName)) {
                return cache.get(internalName);
            }
            byte[] b = bytes.get(internalName);
            ClassNode cn = null;
            if (b != null) {
                cn = new ClassNode();
                new ClassReader(b).accept(cn, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            }
            cache.put(internalName, cn);
            return cn;
        }

        /**
         * The id of a particle type field: vanilla by name, else the last string constant before the field's
         * PUTSTATIC in the owner's methods ({@code <clinit>} or a registration method, as BOP's registerParticles).
         */
        String particleOf(String owner, String field) {
            if (owner.equals(VANILLA_TYPES)) {
                return "minecraft:" + field.toLowerCase(Locale.ROOT);
            }
            ClassNode cn = node(owner);
            if (cn == null) {
                return null;
            }
            for (MethodNode method : cn.methods) {
                String lastString = null;
                for (AbstractInsnNode insn : method.instructions) {
                    if (insn instanceof LdcInsnNode ldc && ldc.cst instanceof String s) {
                        lastString = s;
                    } else if (insn instanceof FieldInsnNode fi && fi.getOpcode() == Opcodes.PUTSTATIC
                            && fi.name.equals(field) && fi.owner.equals(owner) && lastString != null) {
                        return lastString.indexOf(':') >= 0 ? lastString : namespace + ":" + lastString;
                    }
                }
            }
            return null;
        }
    }

    /**
     * Scans the mod jars: each jar's classes with its own namespace (the one its {@code assets/<ns>/particles/}
     * names), resolved against the support jars (the 1.21.1 game classes, for the helpers). A jar with no particles
     * is skipped.
     */
    public static Map<String, List<Emission>> scanJars(List<java.nio.file.Path> jars, List<java.nio.file.Path> support)
            throws java.io.IOException {
        Map<String, byte[]> supportClasses = readClasses(support);
        Map<String, List<Emission>> out = new TreeMap<>();
        for (java.nio.file.Path jar : jars) {
            String ns = particleNamespace(jar);
            if (ns == null) {
                continue;
            }
            out.putAll(scan(readClasses(List.of(jar)), supportClasses, ns));
        }
        return out;
    }

    /** The support jars of the scan: the {@code cim.particles.supportJars} property (colon-separated), empty when unset. */
    public static List<java.nio.file.Path> supportJarsFromProperty() {
        List<java.nio.file.Path> out = new ArrayList<>();
        for (String s : System.getProperty("cim.particles.supportJars", "").split(":")) {
            if (!s.isBlank()) {
                out.add(java.nio.file.Path.of(s));
            }
        }
        return out;
    }

    /** The namespace of the first {@code assets/<ns>/particles/} entry of a jar, or null. */
    static String particleNamespace(java.nio.file.Path jar) throws java.io.IOException {
        if (!java.nio.file.Files.isRegularFile(jar)) {
            return null;
        }
        try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(jar.toFile())) {
            for (java.util.zip.ZipEntry e : java.util.Collections.list(zip.entries())) {
                String n = e.getName();
                int at = n.indexOf("/particles/");
                if (n.startsWith("assets/") && at > "assets/".length() && n.endsWith(".json")) {
                    return n.substring("assets/".length(), at);
                }
            }
        }
        return null;
    }

    /** Every {@code .class} entry of the jars, by internal name. */
    static Map<String, byte[]> readClasses(List<java.nio.file.Path> jars) throws java.io.IOException {
        Map<String, byte[]> out = new HashMap<>();
        for (java.nio.file.Path jar : jars) {
            if (!java.nio.file.Files.isRegularFile(jar)) {
                continue;
            }
            try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(jar.toFile())) {
                for (java.util.zip.ZipEntry e : java.util.Collections.list(zip.entries())) {
                    String n = e.getName();
                    if (n.endsWith(".class")) {
                        try (var in = zip.getInputStream(e)) {
                            out.putIfAbsent(n.substring(0, n.length() - ".class".length()), in.readAllBytes());
                        }
                    }
                }
            }
        }
        return out;
    }

    /** One line of the index: the declaring class, the particle id, the gate and the four spans. */
    static final String INDEX_HEADER = "# c-imagine F2V client-only particles (addParticle in animateTick, bounded)\n"
            + "# class <TAB> particleId <TAB> gate(kind:chance) <TAB> x <TAB> y <TAB> z <TAB> dx <TAB> dy <TAB> dz\n"
            + "# span = lo,hi,block(0|1) or ?\n";

    static String encode(Span s) {
        return s.known() ? s.lo() + "," + s.hi() + "," + (s.block() ? 1 : 0) : "?";
    }

    static Span decode(String s) {
        if (s.equals("?")) {
            return Span.UNKNOWN;
        }
        String[] c = s.split(",", -1);
        if (c.length != 3) {
            return Span.UNKNOWN;
        }
        return new Span(Double.parseDouble(c[0]), Double.parseDouble(c[1]), c[2].equals("1"), true);
    }

    /** The index text for the scan result (rows in class then code order). */
    public static String indexText(Map<String, List<Emission>> scan) {
        StringBuilder sb = new StringBuilder(INDEX_HEADER);
        for (Map.Entry<String, List<Emission>> e : scan.entrySet()) {
            for (Emission em : e.getValue()) {
                sb.append(e.getKey()).append('\t').append(em.particleId()).append('\t')
                        .append(em.gate().kind()).append(':').append(em.gate().chance()).append('\t')
                        .append(encode(em.x())).append('\t').append(encode(em.y())).append('\t')
                        .append(encode(em.z())).append('\t').append(encode(em.dx())).append('\t')
                        .append(encode(em.dy())).append('\t').append(encode(em.dz())).append('\n');
            }
        }
        return sb.toString();
    }

    /** The scan result read back from {@link #indexText}; malformed rows are skipped. */
    public static Map<String, List<Emission>> parseIndex(String text) {
        Map<String, List<Emission>> out = new TreeMap<>();
        for (String line : text.split("\n")) {
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            String[] c = line.split("\t", -1);
            if (c.length != 9) {
                continue;
            }
            try {
                int colon = c[2].indexOf(':');
                Gate gate = new Gate(c[2].substring(0, colon), Double.parseDouble(c[2].substring(colon + 1)));
                out.computeIfAbsent(c[0], k -> new ArrayList<>()).add(new Emission(c[1], gate,
                        decode(c[3]), decode(c[4]), decode(c[5]), decode(c[6]), decode(c[7]), decode(c[8])));
            } catch (RuntimeException bad) {
                // a malformed row is skipped
            }
        }
        return out;
    }

    /** Builds a class file in memory with ASM (fixtures for the self-test). */
    private static byte[] fixture(String name, String superName, FixtureMethods methods) {
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, name, null, superName, null);
        methods.write(cw);
        cw.visitEnd();
        return cw.toByteArray();
    }

    private interface FixtureMethods {
        void write(ClassWriter cw);
    }

    /** Self-test. Returns true when all pass. */
    public static boolean selftest() {
        List<String> fails = new ArrayList<>();
        Map<String, byte[]> classes = new HashMap<>();
        Map<String, byte[]> none = Map.of();
        // a registry class: STEAM = register("steam_jet") in <clinit>
        classes.put("fakemod/Particles", fixture("fakemod/Particles", "java/lang/Object", cw -> {
            MethodVisitor clinit = cw.visitMethod(Opcodes.ACC_STATIC, "<clinit>", "()V", null, null);
            clinit.visitCode();
            clinit.visitLdcInsn("steam_jet");
            clinit.visitFieldInsn(Opcodes.PUTSTATIC, "fakemod/Particles", "STEAM",
                    "Lnet/minecraft/core/particles/SimpleParticleType;");
            clinit.visitInsn(Opcodes.RETURN);
            clinit.visitMaxs(0, 0);
            clinit.visitEnd();
            cw.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "STEAM",
                    "Lnet/minecraft/core/particles/SimpleParticleType;", null, null).visitEnd();
        }));
        // a block: animateTick adds STEAM at (x+0.5, y, z) with a random velocity, and a gated FLAME (nextInt(4) == 0)
        classes.put("fakemod/Leaves", fixture("fakemod/Leaves", "java/lang/Object", cw -> {
            MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, ANIMATE_NAME, ANIMATE_DESC, null, null);
            mv.visitCode();
            mv.visitVarInsn(Opcodes.ALOAD, 2);
            mv.visitFieldInsn(Opcodes.GETSTATIC, "fakemod/Particles", "STEAM",
                    "Lnet/minecraft/core/particles/SimpleParticleType;");
            mv.visitVarInsn(Opcodes.ALOAD, 3);
            mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, BLOCK_POS, "getX", "()I", false);
            mv.visitInsn(Opcodes.I2D);
            mv.visitLdcInsn(0.5);
            mv.visitInsn(Opcodes.DADD);
            mv.visitVarInsn(Opcodes.ALOAD, 3);
            mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, BLOCK_POS, "getY", "()I", false);
            mv.visitInsn(Opcodes.I2D);
            mv.visitVarInsn(Opcodes.ALOAD, 3);
            mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, BLOCK_POS, "getZ", "()I", false);
            mv.visitInsn(Opcodes.I2D);
            mv.visitInsn(Opcodes.DCONST_0);
            mv.visitVarInsn(Opcodes.ALOAD, 4);
            mv.visitMethodInsn(Opcodes.INVOKEINTERFACE, RANDOM, "nextFloat", "()F", true);
            mv.visitInsn(Opcodes.F2D);
            mv.visitLdcInsn(0.1);
            mv.visitInsn(Opcodes.DMUL);
            mv.visitInsn(Opcodes.DCONST_0);
            mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "net/minecraft/world/level/Level", "addParticle",
                    ADD_DESC, false);
            // gated: if (random.nextInt(4) != 0) skip; the flame is added only when the draw is 0
            Label skip = new Label();
            mv.visitVarInsn(Opcodes.ALOAD, 4);
            mv.visitIntInsn(Opcodes.BIPUSH, 4);
            mv.visitMethodInsn(Opcodes.INVOKEINTERFACE, RANDOM, "nextInt", "(I)I", true);
            mv.visitJumpInsn(Opcodes.IFNE, skip);
            mv.visitVarInsn(Opcodes.ALOAD, 2);
            mv.visitFieldInsn(Opcodes.GETSTATIC, VANILLA_TYPES, "FLAME",
                    "Lnet/minecraft/core/particles/SimpleParticleType;");
            mv.visitInsn(Opcodes.DCONST_0);
            mv.visitInsn(Opcodes.DCONST_0);
            mv.visitInsn(Opcodes.DCONST_0);
            mv.visitInsn(Opcodes.DCONST_0);
            mv.visitInsn(Opcodes.DCONST_0);
            mv.visitInsn(Opcodes.DCONST_0);
            mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "net/minecraft/world/level/Level", "addParticle",
                    ADD_DESC, false);
            mv.visitLabel(skip);
            mv.visitInsn(Opcodes.RETURN);
            mv.visitMaxs(0, 0);
            mv.visitEnd();
        }));
        Map<String, List<Emission>> scan = scan(classes, none, "fakemod");
        List<Emission> leaves = scan.getOrDefault("fakemod.Leaves", List.of());
        check(fails, leaves.size() == 2, "two emissions in the fixture block");
        if (leaves.size() == 2) {
            Emission steam = leaves.get(0);
            check(fails, steam.particleId().equals("fakemod:steam_jet"), "a field resolves through <clinit>");
            check(fails, steam.gate().equals(Gate.NONE), "an ungated call has no gate");
            check(fails, steam.x().equals(new Span(0.5, 0.5, true, true)), "x is the block coordinate plus 0.5");
            check(fails, steam.y().equals(new Span(0, 0, true, true)), "y is the block coordinate");
            check(fails, steam.dx().equals(Span.constant(0)), "a constant velocity");
            check(fails, steam.dz().equals(Span.constant(0)), "a constant velocity");
            check(fails, steam.dy().equals(new Span(0, 0.1, false, true)), "a random velocity is [0, 0.1]");
            Emission flame = leaves.get(1);
            check(fails, flame.particleId().equals("minecraft:flame"), "a vanilla field is minecraft: + its name");
            check(fails, flame.gate().kind().equals("random") && Math.abs(flame.gate().chance() - 0.25) < 1e-9,
                    "IFNE on nextInt(4) gates the call at chance 1/4");
        }
        // the index round trips
        check(fails, parseIndex(indexText(scan)).equals(scan), "the index round trips the scan");
        // a non-particle addParticle target and an unknown value are not emitted as known spans
        check(fails, Span.UNKNOWN.plus(Span.constant(1)).known() == false, "unknown stays unknown");
        check(fails, new Span(0, 1, false, true).times(Span.constant(2)).equals(new Span(0, 2, false, true)),
                "a span scales by a constant");
        for (String f : fails) {
            System.err.println("AnimateTickScanner selftest FAIL: " + f);
        }
        if (fails.isEmpty()) {
            System.out.println("AnimateTickScanner selftest OK");
        }
        return fails.isEmpty();
    }

    private static void check(List<String> fails, boolean ok, String what) {
        if (!ok) {
            fails.add(what);
        }
    }

    /** CLI: {@code --selftest} runs {@link #selftest()}. */
    public static void main(String[] args) {
        if (args.length == 1 && args[0].equals("--selftest")) {
            System.exit(selftest() ? 0 : 1);
        }
        System.err.println("usage: AnimateTickScanner --selftest");
        System.exit(2);
    }
}
