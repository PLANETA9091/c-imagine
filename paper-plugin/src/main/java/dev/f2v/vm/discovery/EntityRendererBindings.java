package dev.f2v.vm.discovery;

import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.AnalyzerException;
import org.objectweb.asm.tree.analysis.Frame;
import org.objectweb.asm.tree.analysis.SourceInterpreter;
import org.objectweb.asm.tree.analysis.SourceValue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * Entity renderer bindings read from client bytecode, with no naming guesses.
 *
 * <p>Each argument is traced with ASM's {@link SourceInterpreter}, so a link is the instruction that actually
 * produces the value, not the nearest literal:
 * <ol>
 * <li>a call {@code registerEntityRenderer(EntityType, EntityRendererProvider)}: argument 0 must be a
 *     {@code GETSTATIC} of an {@code EntityType} field, argument 1 an {@code invokedynamic} whose implementation
 *     is a renderer constructor (or a synthetic lambda that constructs one);</li>
 * <li>the field's registry path: the value its {@code PUTSTATIC} stores is the result of a helper call
 *     {@code (String, ...) -> EntityType}; the path is that call's argument 0 (a literal); the namespace is the
 *     argument 0 literal of the {@code ResourceLocation.fromNamespaceAndPath} call inside the helper;</li>
 * <li>the renderer's model: the first {@code NEW} (or {@code ModelLayerLocation} {@code GETSTATIC}) in the
 *     renderer whose class declares a static {@code LayerDefinition} factory;</li>
 * <li>the texture: the last {@code fromNamespaceAndPath(ns, *.png)} pair in {@code getTextureLocation}
 *     (anywhere in the renderer when there is none), the adult branch in the renderers checked.</li>
 * </ol>
 * A link that does not match its shape leaves the binding unresolved, with the reason. Pure: no class of the
 * jar is loaded or run.
 */
public final class EntityRendererBindings {

    /** One resolved entity renderer: the registry key, the renderer, its model and the texture. */
    public record Binding(String key, String rendererClass, String modelClass, String textureNamespace,
                          String texturePath) {
    }

    /** The bindings found, and the registration sites that did not resolve, with the reason. */
    public record Result(List<Binding> bindings, List<String> unresolved) {
    }

    private static final String ENTITY_TYPE = "Lnet/minecraft/world/entity/EntityType;";
    private static final String FROM_NAMESPACE_PATH = "fromNamespaceAndPath";
    private static final String FROM_NAMESPACE_PATH_DESC =
            "(Ljava/lang/String;Ljava/lang/String;)Lnet/minecraft/resources/ResourceLocation;";
    private static final String MODEL_LAYER_LOCATION = "Lnet/minecraft/client/model/geom/ModelLayerLocation;";
    private static final Pattern PATH = Pattern.compile("[a-z0-9_./-]+");
    private static final Pattern NAMESPACE = Pattern.compile("[a-z0-9_.-]+");

    private EntityRendererBindings() {
    }

    public static Result scan(Map<String, ClassNode> nodes) {
        Map<String, ClassNode> sorted = new TreeMap<>(nodes);
        List<Binding> bindings = new ArrayList<>();
        List<String> unresolved = new ArrayList<>();
        for (ClassNode node : sorted.values()) {
            if (node.methods == null) {
                continue;
            }
            for (MethodNode method : node.methods) {
                if (method.instructions == null || method.instructions.size() == 0) {
                    continue;
                }
                AbstractInsnNode[] insns = method.instructions.toArray();
                Frame<SourceValue>[] frames = null;
                for (int i = 0; i < insns.length; i++) {
                    if (!(insns[i] instanceof MethodInsnNode call) || !call.name.equals("registerEntityRenderer")
                            || !call.desc.startsWith("(" + ENTITY_TYPE)) {
                        continue;
                    }
                    String site = node.name + '.' + method.name + " @" + i;
                    try {
                        if (frames == null) {
                            frames = frames(node.name, method);
                        }
                        Binding binding = bind(sorted, node, method, frames, call, site, unresolved);
                        if (binding != null) {
                            bindings.add(binding);
                        }
                    } catch (AnalyzerException ex) {
                        unresolved.add(site + ": " + ex.getMessage());
                    }
                }
            }
        }
        return new Result(List.copyOf(bindings), List.copyOf(unresolved));
    }

    private static Binding bind(Map<String, ClassNode> nodes, ClassNode owner, MethodNode method,
                                Frame<SourceValue>[] frames, MethodInsnNode call, String site,
                                List<String> unresolved) {
        // The entity type: a static EntityType field, or a holder field read through get() and checkcast.
        AbstractInsnNode typeProducer = producer(frames, method, call, 0);
        if (typeProducer instanceof TypeInsnNode cast && cast.getOpcode() == Opcodes.CHECKCAST) {
            typeProducer = single(frames[method.instructions.indexOf(cast)], frames[method.instructions.indexOf(cast)]
                    .getStackSize() - 1);
            if (typeProducer instanceof MethodInsnNode get && get.desc.startsWith("()") && get.name.equals("get")) {
                typeProducer = receiverOf(frames, method, get);
            }
        }
        String typeKey = null;
        if (typeProducer instanceof FieldInsnNode f && f.getOpcode() == Opcodes.GETSTATIC) {
            typeKey = registryKey(f.owner, f.name, nodes);
        }
        if (typeKey == null) {
            unresolved.add(site + ": entity type is not a static field with a registration");
            return null;
        }
        FieldInsnNode typeField = (FieldInsnNode) typeProducer;
        AbstractInsnNode provider = producer(frames, method, call, 1);
        if (!(provider instanceof InvokeDynamicInsnNode indy)) {
            unresolved.add(site + ": provider is not an invokedynamic");
            return null;
        }
        String rendererClass = rendererOf(indy, owner, nodes);
        if (rendererClass == null) {
            unresolved.add(site + ": provider is not a renderer constructor");
            return null;
        }
        String key = typeKey;
        ClassNode renderer = nodes.get(rendererClass);
        String modelClass = modelOf(renderer, nodes);
        if (modelClass == null) {
            unresolved.add(site + ": " + rendererClass + " builds no model with a layer factory");
            return null;
        }
        String[] texture = textureOf(renderer, nodes);
        return new Binding(key, rendererClass, modelClass, texture == null ? null : texture[0],
                texture == null ? null : texture[1]);
    }

    /** The renderer class of a provider: the constructor reference, or the class a synthetic lambda constructs. */
    private static String rendererOf(InvokeDynamicInsnNode provider, ClassNode owner, Map<String, ClassNode> nodes) {
        if (provider.bsmArgs == null || provider.bsmArgs.length < 2 || !(provider.bsmArgs[1] instanceof Handle h)) {
            return null;
        }
        if (h.getTag() == Opcodes.H_NEWINVOKESPECIAL) {
            return h.getOwner();
        }
        ClassNode holder = nodes.containsKey(h.getOwner()) ? nodes.get(h.getOwner()) : owner;
        MethodNode lambda = method(holder, h.getName(), h.getDesc());
        if (lambda == null || lambda.instructions == null) {
            return null;
        }
        for (AbstractInsnNode insn : lambda.instructions.toArray()) {
            if (insn.getOpcode() == Opcodes.NEW && insn instanceof TypeInsnNode t) {
                return t.desc;
            }
        }
        return null;
    }

    /**
     * The registry key of a registered field, {@code ns:path}. Two registration shapes, both read from the
     * instruction that stores the field:
     * <ul>
     * <li>a helper {@code (String, ...) -> EntityType}: the path is its argument 0, the namespace is the
     *     argument 0 of the {@code fromNamespaceAndPath} call inside the helper;</li>
     * <li>{@code DeferredRegister.register(String, Supplier)}: the path is its argument 0; the namespace is
     *     the literal argument of the {@code create(..., modid)} call that stores the register's receiver.</li>
     * </ul>
     * Null when the field has neither shape.
     */
    static String registryKey(String fieldOwner, String fieldName, Map<String, ClassNode> nodes) {
        ClassNode holder = nodes.get(fieldOwner);
        if (holder == null || holder.methods == null) {
            return null;
        }
        for (MethodNode method : holder.methods) {
            if (method.instructions == null || method.instructions.size() == 0) {
                continue;
            }
            for (AbstractInsnNode insn : method.instructions.toArray()) {
                if (!(insn instanceof FieldInsnNode f) || f.getOpcode() != Opcodes.PUTSTATIC
                        || !f.owner.equals(fieldOwner) || !f.name.equals(fieldName)) {
                    continue;
                }
                try {
                    Frame<SourceValue>[] frames = frames(holder.name, method);
                    int at = method.instructions.indexOf(insn);
                    AbstractInsnNode stored = single(frames[at], frames[at].getStackSize() - 1);
                    if (!(stored instanceof MethodInsnNode call)) {
                        return null;
                    }
                    if (call.desc.startsWith("(Ljava/lang/String;") && call.desc.endsWith(")" + ENTITY_TYPE)) {
                        String path = literalOf(producer(frames, method, call, 0));
                        String ns = helperNamespace(nodes.get(call.owner), call.name, call.desc, nodes);
                        return key(ns, path);
                    }
                    if (call.name.equals("register") && call.desc.startsWith("(Ljava/lang/String;")) {
                        String path = literalOf(producer(frames, method, call, 0));
                        AbstractInsnNode registry = receiverOf(frames, method, call);
                        String ns = registry instanceof FieldInsnNode r ? namespaceOfRegister(r, nodes) : null;
                        return key(ns, path);
                    }
                    return null;
                } catch (AnalyzerException ex) {
                    return null;
                }
            }
        }
        return null;
    }

    /** The namespace of a DeferredRegister: the last literal argument of the call that stores it. */
    private static String namespaceOfRegister(FieldInsnNode register, Map<String, ClassNode> nodes) {
        ClassNode owner = nodes.get(register.owner);
        if (owner == null || owner.methods == null) {
            return null;
        }
        for (MethodNode method : owner.methods) {
            if (method.instructions == null || method.instructions.size() == 0) {
                continue;
            }
            for (AbstractInsnNode insn : method.instructions.toArray()) {
                if (!(insn instanceof FieldInsnNode f) || f.getOpcode() != Opcodes.PUTSTATIC
                        || !f.owner.equals(register.owner) || !f.name.equals(register.name)) {
                    continue;
                }
                try {
                    Frame<SourceValue>[] frames = frames(owner.name, method);
                    int at = method.instructions.indexOf(insn);
                    AbstractInsnNode created = single(frames[at], frames[at].getStackSize() - 1);
                    if (!(created instanceof MethodInsnNode create)) {
                        return null;
                    }
                    String ns = null;
                    for (int k = 0; k < Type.getArgumentTypes(create.desc).length; k++) {
                        String literal = literalOf(producer(frames, method, create, k));
                        if (literal != null && NAMESPACE.matcher(literal).matches()) {
                            ns = literal;
                        }
                    }
                    return ns;
                } catch (AnalyzerException ex) {
                    return null;
                }
            }
        }
        return null;
    }

    private static String key(String ns, String path) {
        if (ns == null || path == null || !NAMESPACE.matcher(ns).matches() || !PATH.matcher(path).matches()) {
            return null;
        }
        return ns + ':' + path;
    }

    /** The receiver of an instance call: the stack slot below its arguments. */
    private static AbstractInsnNode receiverOf(Frame<SourceValue>[] frames, MethodNode method, MethodInsnNode call) {
        int at = method.instructions.indexOf(call);
        Frame<SourceValue> frame = frames[at];
        if (frame == null) {
            return null;
        }
        return single(frame, frame.getStackSize() - Type.getArgumentTypes(call.desc).length - 1);
    }

    /** The namespace of a helper: argument 0 of its fromNamespaceAndPath call (a literal or a constant field). */
    private static String helperNamespace(ClassNode helperClass, String name, String desc, Map<String, ClassNode> nodes) {
        MethodNode helper = method(helperClass, name, desc);
        if (helper == null || helper.instructions == null) {
            return null;
        }
        for (AbstractInsnNode insn : helper.instructions.toArray()) {
            if (insn instanceof MethodInsnNode m && m.name.equals(FROM_NAMESPACE_PATH)
                    && m.desc.equals(FROM_NAMESPACE_PATH_DESC)) {
                try {
                    Frame<SourceValue>[] frames = frames(helperClass.name, helper);
                    return stringOf(producer(frames, helper, m, 0), nodes);
                } catch (AnalyzerException ex) {
                    return null;
                }
            }
        }
        return null;
    }

    /** The model class of a renderer: a NEW of a class with a static LayerDefinition factory, else a layer location owner. */
    static String modelOf(ClassNode renderer, Map<String, ClassNode> nodes) {
        if (renderer == null || renderer.methods == null) {
            return null;
        }
        List<MethodNode> ordered = new ArrayList<>();
        for (MethodNode m : renderer.methods) {
            if (m.name.equals("<init>")) {
                ordered.add(0, m);
            } else {
                ordered.add(m);
            }
        }
        for (MethodNode method : ordered) {
            if (method.instructions == null) {
                continue;
            }
            for (AbstractInsnNode insn : method.instructions.toArray()) {
                String candidate = null;
                if (insn instanceof TypeInsnNode t && insn.getOpcode() == Opcodes.NEW) {
                    candidate = t.desc;
                } else if (insn instanceof FieldInsnNode f && f.getOpcode() == Opcodes.GETSTATIC
                        && f.desc.equals(MODEL_LAYER_LOCATION)) {
                    candidate = f.owner;
                }
                if (candidate != null && nodes.containsKey(candidate)
                        && EntityRigGeometry.declaresLayerFactory(nodes.get(candidate))) {
                    return candidate;
                }
            }
        }
        return null;
    }

    /**
     * The texture of a renderer: {namespace, path} of a png literal reaching a ResourceLocation, either as a
     * fromNamespaceAndPath pair or as the argument of a path-only helper (its namespace read from the helper). The
     * last candidate of getTextureLocation wins (the adult branch), else the last one in the class.
     */
    static String[] textureOf(ClassNode renderer, Map<String, ClassNode> nodes) {
        if (renderer == null || renderer.methods == null) {
            return null;
        }
        List<String[]> getter = new ArrayList<>();
        List<String[]> all = new ArrayList<>();
        for (MethodNode method : renderer.methods) {
            if (method.instructions == null || method.instructions.size() == 0) {
                continue;
            }
            Frame<SourceValue>[] frames;
            try {
                frames = frames(renderer.name, method);
            } catch (AnalyzerException ex) {
                continue;
            }
            AbstractInsnNode[] insns = method.instructions.toArray();
            for (int i = 0; i < insns.length; i++) {
                if (!(insns[i] instanceof MethodInsnNode m) || frames[i] == null) {
                    continue;
                }
                String[] pair = null;
                if (m.name.equals(FROM_NAMESPACE_PATH) && m.desc.equals(FROM_NAMESPACE_PATH_DESC)) {
                    String ns = stringOf(producer(frames, method, m, 0), nodes);
                    String path = stringOf(producer(frames, method, m, 1), nodes);
                    if (ns != null && path != null && path.endsWith(".png")) {
                        pair = new String[] {ns, path};
                    }
                } else if (m.desc.equals("(Ljava/lang/String;)Lnet/minecraft/resources/ResourceLocation;")) {
                    String path = stringOf(producer(frames, method, m, 0), nodes);
                    String ns = path == null || !path.endsWith(".png") ? null
                            : helperNamespace(nodes.get(m.owner), m.name, m.desc, nodes);
                    if (ns != null) {
                        pair = new String[] {ns, path};
                    }
                }
                if (pair != null) {
                    all.add(pair);
                    if (method.name.equals("getTextureLocation")) {
                        getter.add(pair);
                    }
                }
            }
        }
        if (!getter.isEmpty()) {
            return getter.get(getter.size() - 1);
        }
        return all.isEmpty() ? null : all.get(all.size() - 1);
    }

    // ---- data flow -------------------------------------------------------------------------

    @SuppressWarnings("unchecked")
    static Frame<SourceValue>[] frames(String owner, MethodNode method) throws AnalyzerException {
        return new Analyzer<>(new SourceInterpreter()).analyze(owner, method);
    }

    /** The instruction producing argument {@code arg} (0-based) of the call. */
    private static AbstractInsnNode producer(Frame<SourceValue>[] frames, MethodNode method, MethodInsnNode call,
                                             int arg) {
        int at = method.instructions.indexOf(call);
        Frame<SourceValue> frame = frames[at];
        if (frame == null) {
            return null;
        }
        int argCount = Type.getArgumentTypes(call.desc).length;
        return single(frame, frame.getStackSize() - argCount + arg);
    }

    /** The one instruction that produced stack slot {@code slot} of a frame, or null when it has several sources. */
    private static AbstractInsnNode single(Frame<SourceValue> frame, int slot) {
        if (frame == null || slot < 0 || slot >= frame.getStackSize()) {
            return null;
        }
        SourceValue value = frame.getStack(slot);
        return value.insns.size() == 1 ? value.insns.iterator().next() : null;
    }

    private static String literalOf(AbstractInsnNode insn) {
        return insn instanceof LdcInsnNode ldc && ldc.cst instanceof String s ? s : null;
    }

    /** A string argument: a literal, or a static final String field with a constant value. */
    private static String stringOf(AbstractInsnNode insn, Map<String, ClassNode> nodes) {
        String literal = literalOf(insn);
        if (literal != null || !(insn instanceof FieldInsnNode f) || f.getOpcode() != Opcodes.GETSTATIC) {
            return literal;
        }
        ClassNode owner = nodes.get(f.owner);
        if (owner == null || owner.fields == null) {
            return null;
        }
        for (org.objectweb.asm.tree.FieldNode field : owner.fields) {
            if (field.name.equals(f.name) && field.value instanceof String value) {
                return value;
            }
        }
        return null;
    }

    private static MethodNode method(ClassNode node, String name, String desc) {
        if (node == null || node.methods == null) {
            return null;
        }
        for (MethodNode m : node.methods) {
            if (m.name.equals(name) && m.desc.equals(desc)) {
                return m;
            }
        }
        return null;
    }
}
