import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import java.util.*;
import java.io.*;
import java.nio.file.*;
/** Conservative source-native shape/profile dependency classifier. Shape
 * methods must not even LOAD contextual world, position or collision-context
 * parameters. Only source state/property/math operations, exact recursive
 * private/static source functions and final resource fields are admitted.
 * Source resource fields still require generation-stability authority.
 */
public final class GenericNativeMethodIndependence {
 record M(String owner,String name,String desc){}
 record Verdict(boolean admitted,String reason,Set<String> fields,Set<String> functions){}
 static final Map<String,ClassNode> cache=new LinkedHashMap<>();
 static String j(String s){return GenericFiniteContextKernel.json(s);}
 static byte[] bytes(String owner)throws Exception{try(var in=ClassLoader.getSystemResourceAsStream(owner+".class")){if(in==null)throw new IOException("missing source class "+owner);return in.readAllBytes();}}
 static ClassNode cl(String owner)throws Exception{
    if(cache.containsKey(owner))return cache.get(owner);var n=GenericContextProducer.node(bytes(owner));if(cache.size()>256)cache.clear();cache.put(owner,n);return n;
 }
 static MethodNode method(M m)throws Exception{return GenericContextProducer.method(cl(m.owner),m.name,m.desc);}
 static FieldNode field(String owner,String name,String desc)throws Exception{
    for(String c=owner;c!=null;c=cl(c).superName)for(var f:cl(c).fields)if(f.name.equals(name)&&f.desc.equals(desc))return f;
    throw new IllegalArgumentException("no source field "+owner+"."+name);
 }
 static boolean pureEngineCall(MethodInsnNode c)throws Exception{
    String k=c.owner+"."+c.name+c.desc;
    if(Set.of("net/minecraft/world/level/block/state/BlockState.getValue(Lnet/minecraft/world/level/block/state/properties/Property;)Ljava/lang/Comparable;",
        "net/minecraft/world/phys/shapes/Shapes.block()Lnet/minecraft/world/phys/shapes/VoxelShape;",
        "net/minecraft/world/phys/shapes/Shapes.empty()Lnet/minecraft/world/phys/shapes/VoxelShape;").contains(k))return true;
    if(c.name.equals("ordinal")&&c.desc.equals("()I")){for(String x=c.owner;x!=null;){if(x.equals("java/lang/Enum"))return true;x=cl(x).superName;}}
    // Native source enum/property primitive methods are checked from exact
    // source methods, not name heuristics on arbitrary mod functions.
    return false;
 }
 static boolean forbiddenType(Type t){String d=t.getDescriptor();return d.contains("BlockGetter;")||d.contains("/Level;")||d.contains("/BlockAndTintGetter;")||d.contains("/BlockPos;")||d.contains("/CollisionContext;");}
 static void verify(M m,Set<Integer> forbidden,Set<String> fields,Set<String> calls,Set<M> stack)throws Exception{
    if(!stack.add(m)||stack.size()>12)throw new IllegalArgumentException("recursive/deep source method");
    MethodNode x=method(m);if((x.access&(Opcodes.ACC_NATIVE|Opcodes.ACC_ABSTRACT|Opcodes.ACC_SYNCHRONIZED))!=0||x.instructions.size()>512||!x.tryCatchBlocks.isEmpty())throw new IllegalArgumentException("unknown method body");
    for(var a:x.instructions){
       int op=a.getOpcode();if(op<0)continue;
       if(a instanceof VarInsnNode v){if(!Set.of(Opcodes.ILOAD,Opcodes.ALOAD,Opcodes.ISTORE,Opcodes.ASTORE).contains(op))throw new IllegalArgumentException("unknown local opcode");if(forbidden.contains(v.var))throw new IllegalArgumentException("context parameter read");continue;}
       if(a instanceof IincInsnNode v){if(forbidden.contains(v.var))throw new IllegalArgumentException("context parameter mutation");continue;}
       if(a instanceof FieldInsnNode f){if(op!=Opcodes.GETFIELD&&op!=Opcodes.GETSTATIC)throw new IllegalArgumentException("resource write");
          if((field(f.owner,f.name,f.desc).access&Opcodes.ACC_FINAL)==0)throw new IllegalArgumentException("nonfinal resource field "+f.owner+"."+f.name);fields.add(f.owner+"."+f.name+f.desc);continue;}
       if(a instanceof MethodInsnNode c){calls.add(c.owner+"."+c.name+c.desc);
          if(pureEngineCall(c))continue;
          for(Type t:Type.getArgumentTypes(c.desc))if(forbiddenType(t))throw new IllegalArgumentException("context-dependent source callback");
          M next=new M(c.owner,c.name,c.desc);MethodNode target=method(next);
          if(c.getOpcode()!=Opcodes.INVOKESTATIC&&c.getOpcode()!=Opcodes.INVOKESPECIAL&&(target.access&(Opcodes.ACC_PRIVATE|Opcodes.ACC_FINAL))==0&&(cl(c.owner).access&Opcodes.ACC_FINAL)==0)throw new IllegalArgumentException("unbound source virtual callback "+c.owner+"."+c.name);
          verify(next,Set.of(),fields,calls,stack);continue;}
       if(a instanceof TypeInsnNode){if(op!=Opcodes.CHECKCAST&&op!=Opcodes.INSTANCEOF)throw new IllegalArgumentException("allocation/unknown type op");continue;}
       if(a instanceof InvokeDynamicInsnNode||op==Opcodes.NEWARRAY||op==Opcodes.MULTIANEWARRAY||op==Opcodes.MONITORENTER||op==Opcodes.MONITOREXIT||op==Opcodes.ATHROW||op>=Opcodes.IASTORE&&op<=Opcodes.SASTORE)throw new IllegalArgumentException("mutation/opaque bytecode "+op);
       if(a instanceof JumpInsnNode j){if(x.instructions.indexOf(j.label)<=x.instructions.indexOf(a)||op==Opcodes.JSR)throw new IllegalArgumentException("unbounded/legacy source loop");continue;}
       if(a instanceof TableSwitchInsnNode j){if(x.instructions.indexOf(j.dflt)<=x.instructions.indexOf(a))throw new IllegalArgumentException("unbounded switch");for(var l:j.labels)if(x.instructions.indexOf(l)<=x.instructions.indexOf(a))throw new IllegalArgumentException("unbounded switch");continue;}
       if(a instanceof LookupSwitchInsnNode j){if(x.instructions.indexOf(j.dflt)<=x.instructions.indexOf(a))throw new IllegalArgumentException("unbounded switch");for(var l:j.labels)if(x.instructions.indexOf(l)<=x.instructions.indexOf(a))throw new IllegalArgumentException("unbounded switch");continue;}
       if(a instanceof LdcInsnNode q){if(!(q.cst instanceof Integer||q.cst instanceof Long||q.cst instanceof Float||q.cst instanceof Double||q.cst instanceof String))throw new IllegalArgumentException("unknown literal");continue;}
       if(a instanceof IntInsnNode q){if(op!=Opcodes.BIPUSH&&op!=Opcodes.SIPUSH)throw new IllegalArgumentException("unknown int instruction");continue;}
       if(a instanceof InsnNode&&Set.of(Opcodes.NOP,Opcodes.ACONST_NULL,Opcodes.ICONST_M1,Opcodes.ICONST_0,Opcodes.ICONST_1,Opcodes.ICONST_2,Opcodes.ICONST_3,Opcodes.ICONST_4,Opcodes.ICONST_5,Opcodes.IALOAD,Opcodes.AALOAD,Opcodes.BALOAD,Opcodes.CALOAD,Opcodes.SALOAD,Opcodes.POP,Opcodes.DUP,Opcodes.SWAP,Opcodes.IADD,Opcodes.ISUB,Opcodes.IMUL,Opcodes.IDIV,Opcodes.IREM,Opcodes.INEG,Opcodes.ISHL,Opcodes.ISHR,Opcodes.IUSHR,Opcodes.IAND,Opcodes.IOR,Opcodes.IXOR,Opcodes.IRETURN,Opcodes.ARETURN,Opcodes.ARRAYLENGTH).contains(op))continue;
       throw new IllegalArgumentException("unclassified source opcode "+op);
    }
    stack.remove(m);
 }
 static Set<Integer> forbiddenSlots(MethodNode m){
    int i=(m.access&Opcodes.ACC_STATIC)==0?1:0;var set=new HashSet<Integer>();for(Type t:Type.getArgumentTypes(m.desc)){if(forbiddenType(t))set.add(i);i+=t.getSize();}return set;
 }
 static String classify(M m)throws Exception{
    MethodNode x=method(m);var a=Arrays.stream(x.instructions.toArray()).filter(i->i.getOpcode()>=0).toArray(AbstractInsnNode[]::new);
    String shortcut="";if(a.length==2&&a[0] instanceof VarInsnNode v&&v.getOpcode()==Opcodes.ALOAD&&v.var==1&&a[1].getOpcode()==Opcodes.ARETURN)shortcut="exactFirstArgumentIdentity";
    else if(a.length==2&&(a[0].getOpcode()==Opcodes.ICONST_0||a[0].getOpcode()==Opcodes.ICONST_1)&&a[1].getOpcode()==Opcodes.IRETURN)shortcut="exactConstantBoolean:"+ (a[0].getOpcode()-Opcodes.ICONST_0);
    var fields=new TreeSet<String>();var calls=new TreeSet<String>();String why="";boolean admitted=false;
    try{verify(m,forbiddenSlots(x),fields,calls,new HashSet<>());admitted=true;}catch(Exception e){why=e.getMessage();}
    return "{\"owner\":"+j(m.owner)+",\"method\":"+j(m.name)+",\"descriptor\":"+j(m.desc)+",\"sourceClassSha256\":"+j(GenericFiniteContextKernel.sha(bytes(m.owner)))+",\"exactShortcut\":"+j(shortcut)+",\"stateResourceOnlyCandidate\":"+admitted+",\"refusal\":"+j(why)+",\"sourceResourceFields\":"+GenericFiniteContextKernel.jstrings(fields)+",\"sourceFunctions\":"+GenericFiniteContextKernel.jstrings(calls)+",\"resourceGenerationStabilityRequired\":"+(!fields.isEmpty())+"}";
 }
 public static void main(String[] args)throws Exception{
    if(args.length!=2)throw new IllegalArgumentException("method-witnesses.tsv out.json");var r=new StringJoiner(",\n","[\n","\n]\n");
    for(String ln:Files.readAllLines(Path.of(args[0]))){if(ln.isBlank())continue;String[] a=ln.split("\t");M m=new M(a[0],a[1],a[2]);try{r.add(classify(m));}catch(Exception e){r.add("{\"owner\":"+j(m.owner)+",\"method\":"+j(m.name)+",\"descriptor\":"+j(m.desc)+",\"stateResourceOnlyCandidate\":false,\"refusal\":"+j(e.getMessage())+"}");}}
    Files.writeString(Path.of(args[1]),r.toString());System.out.println(r);
 }
}
