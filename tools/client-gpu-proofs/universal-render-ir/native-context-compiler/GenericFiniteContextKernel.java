import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import java.util.*;
import java.util.zip.*;
import java.nio.file.*;
import java.io.*;
import java.security.*;
import java.lang.reflect.Method;
import java.lang.reflect.Field;
/**
 * Actual installed source renderer call graph -> finite boolean-context scalar
 * kernel discovery. No mod/block-specific method names except standardized
 * BakedModel root entry points. Unknown bytecode/calls/escape are not lowered.
 * Strict acyclic pure integer subset only; original source invocation is
 * rehosted privately in memory solely as an independent VM oracle. Output
 * carries numeric tables and source provenance, never original class bytes.
 */
public class GenericFiniteContextKernel {
 static final int MAX_GRAPH=3500,MAX_DEPTH=20,MAX_CODE=512,MAX_BITS=12;
 static final Set<String> ROOT_METHODS=Set.of("getQuads","getModelData","getRenderTypes","useAmbientOcclusion","getParticleIcon");
 record C(String name,String sup,List<String> itf,int access,ZipFile jar,ZipEntry entry){}
 record M(String owner,String name,String desc){public String toString(){return owner+"."+name+desc;}}
 record Reach(M m,int depth,String origin){}
 static Map<String,C> classes=new HashMap<>();
 static Map<String,List<String>> children=new HashMap<>();
 static Map<String,ClassNode> cache=new LinkedHashMap<>(128,.75f,true){protected boolean removeEldestEntry(Map.Entry<String,ClassNode> e){return size()>96;}};
 static Map<String,byte[]> hashCache=new HashMap<>();
 static String sha(byte[] b)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}
 static byte[] read(C c)throws Exception{try(var s=c.jar.getInputStream(c.entry)){return s.readAllBytes();}}
 static ClassNode node(String owner)throws Exception{
    if(cache.containsKey(owner))return cache.get(owner);
    C c=classes.get(owner);if(c==null)return null;ClassNode n=new ClassNode();new ClassReader(read(c)).accept(n,ClassReader.SKIP_FRAMES|ClassReader.SKIP_DEBUG);cache.put(owner,n);return n;
 }
 static MethodNode method(M m)throws Exception{var n=node(m.owner);if(n==null)return null;for(var x:n.methods)if(x.name.equals(m.name)&&x.desc.equals(m.desc))return x;return null;}
 static M resolve(M m)throws Exception{
    var seen=new HashSet<String>();ArrayDeque<String> q=new ArrayDeque<>();q.add(m.owner);
    while(!q.isEmpty()){String n=q.remove();if(!seen.add(n))continue;M mm=new M(n,m.name,m.desc);if(method(mm)!=null)return mm;C c=classes.get(n);if(c!=null){if(c.sup!=null)q.add(c.sup);q.addAll(c.itf);}}
    return null;
 }
 static List<M> dispatch(M m)throws Exception{
    var result=new LinkedHashSet<M>();M exact=resolve(m);if(exact!=null)result.add(exact);
    // Enumerate only installed overrides of an actually reached native call
    // signature on its class/interface hierarchy. Does NOT assume chosen runtime
    // subtype: that must be witnessed by source provider instance/context.
    var seen=new HashSet<String>();var q=new ArrayDeque<String>();q.add(m.owner);
    while(!q.isEmpty()){String n=q.remove();if(!seen.add(n))continue;
        if(!n.equals(m.owner)){M k=new M(n,m.name,m.desc);if(method(k)!=null)result.add(k);}
        q.addAll(children.getOrDefault(n,List.of()));
        if(seen.size()>3000||result.size()>128)break;
    }return new ArrayList<>(result);
 }
 static String json(String x){if(x==null)return"null";return "\""+x.replace("\\","\\\\").replace("\"","\\\"").replace("\n","\\n").replace("\r","\\r")+"\"";}
 static String jstrings(Collection<String> a){var s=new StringJoiner(",","[","]");for(String x:a)s.add(json(x));return s.toString();}
 static String ints(int[]x){return Arrays.toString(x);}
 static final Set<Integer> SIMPLE=Set.of(Opcodes.NOP,Opcodes.ICONST_M1,Opcodes.ICONST_0,Opcodes.ICONST_1,Opcodes.ICONST_2,Opcodes.ICONST_3,Opcodes.ICONST_4,Opcodes.ICONST_5,
    Opcodes.IADD,Opcodes.ISUB,Opcodes.IMUL,Opcodes.IDIV,Opcodes.IREM,Opcodes.INEG,Opcodes.ISHL,Opcodes.ISHR,Opcodes.IUSHR,Opcodes.IAND,Opcodes.IOR,Opcodes.IXOR,Opcodes.I2B,Opcodes.I2C,Opcodes.I2S,Opcodes.IRETURN,Opcodes.DUP,Opcodes.POP,Opcodes.SWAP,Opcodes.AALOAD,Opcodes.IALOAD);
 static final Set<Integer> JUMPS=Set.of(Opcodes.IFEQ,Opcodes.IFNE,Opcodes.IFLT,Opcodes.IFGE,Opcodes.IFGT,Opcodes.IFLE,Opcodes.IF_ICMPEQ,Opcodes.IF_ICMPNE,Opcodes.IF_ICMPLT,Opcodes.IF_ICMPGE,Opcodes.IF_ICMPGT,Opcodes.IF_ICMPLE,Opcodes.GOTO);
 record ConstantTables(Map<String,Object> values,Map<String,String> descriptors,MethodNode init){}
 record Pure(String context,List<String> fields,boolean isStatic,AbstractInsnNode[] insn,Map<LabelNode,Integer> labels,ConstantTables tables){}
 static ConstantTables constantTables(M m,Set<String> required)throws Exception{
    if(required.isEmpty())return new ConstantTables(Map.of(),Map.of(),null);
    var cn=node(m.owner);var descriptors=new LinkedHashMap<String,String>();
    for(FieldNode f:cn.fields){if(required.contains(f.name)){if((f.access&(Opcodes.ACC_STATIC|Opcodes.ACC_FINAL))!=(Opcodes.ACC_STATIC|Opcodes.ACC_FINAL)||!(f.desc.equals("[I")||f.desc.equals("[[I")))return null;descriptors.put(f.name,f.desc);}}
    if(descriptors.size()!=required.size())return null;
    MethodNode cl=method(new M(m.owner,"<clinit>","()V"));if(cl==null||!cl.tryCatchBlocks.isEmpty()||cl.instructions.size()>1024)return null;
    // Entire static initializer must be a bounded, straight-line primitive
    // literal array constructor. No real class initialization, external calls,
    // fields, branches or allocation beyond these small primitive data arrays.
    var stack=new ArrayDeque<Object>();var values=new LinkedHashMap<String,Object>();int cells=0;
    for(var a:cl.instructions){
       int op=a.getOpcode();if(op<0)continue;
       if(op>=Opcodes.ICONST_M1&&op<=Opcodes.ICONST_5){stack.push(op-Opcodes.ICONST_0);continue;}
       if(a instanceof IntInsnNode v&&(op==Opcodes.BIPUSH||op==Opcodes.SIPUSH)){stack.push(v.operand);continue;}
       if(a instanceof LdcInsnNode v&&v.cst instanceof Integer){stack.push(v.cst);continue;}
       if(a instanceof IntInsnNode v&&op==Opcodes.NEWARRAY&&v.operand==Opcodes.T_INT){int n=pop(stack);if(n<0||n>256||(cells+=n)>4096)return null;stack.push(new int[n]);continue;}
       if(a instanceof TypeInsnNode v&&op==Opcodes.ANEWARRAY&&v.desc.equals("[I")){int n=pop(stack);if(n<0||n>256||(cells+=n)>4096)return null;stack.push(new int[n][]);continue;}
       if(op==Opcodes.DUP){stack.push(stack.peek());continue;}
       if(op==Opcodes.IASTORE){int value=pop(stack),ix=pop(stack);Object a0=stack.pop();if(!(a0 instanceof int[] ar)||ix<0||ix>=ar.length)return null;ar[ix]=value;continue;}
       if(op==Opcodes.AASTORE){Object data=stack.pop();int ix=pop(stack);Object a0=stack.pop();if(!(a0 instanceof int[][] ar)||!(data instanceof int[] dr)||ix<0||ix>=ar.length)return null;ar[ix]=dr;continue;}
       if(a instanceof FieldInsnNode fld&&op==Opcodes.PUTSTATIC){if(!fld.owner.equals(m.owner)||!descriptors.containsKey(fld.name)||!descriptors.get(fld.name).equals(fld.desc)||values.containsKey(fld.name))return null;Object data=stack.pop();if(fld.desc.equals("[I")&&!(data instanceof int[])||fld.desc.equals("[[I")&&!(data instanceof int[][]))return null;values.put(fld.name,data);continue;}
       if(op==Opcodes.RETURN){if(!stack.isEmpty()||values.size()!=required.size())return null;continue;}
       return null;
    }
    if(values.size()!=required.size())return null;
    return new ConstantTables(values,descriptors,cl);
 }
 static Pure classify(M m,MethodNode x)throws Exception{
    if(x.name.startsWith("<")||(x.access&(Opcodes.ACC_ABSTRACT|Opcodes.ACC_NATIVE|Opcodes.ACC_SYNCHRONIZED))!=0||x.instructions.size()>MAX_CODE||!x.tryCatchBlocks.isEmpty())return null;
    Type mt=Type.getMethodType(x.desc),ret=mt.getReturnType();if(!Set.of(Type.BOOLEAN,Type.BYTE,Type.CHAR,Type.SHORT,Type.INT).contains(ret.getSort()))return null;
    Type[] args=mt.getArgumentTypes();if(args.length!=1||args[0].getSort()!=Type.OBJECT)return null;
    String context=args[0].getInternalName();var fields=new TreeSet<String>();var constants=new TreeSet<String>();var insn=x.instructions.toArray();Map<LabelNode,Integer> labels=new IdentityHashMap<>();
    for(int i=0;i<insn.length;i++)if(insn[i]instanceof LabelNode l)labels.put(l,i);
    for(int i=0;i<insn.length;i++){
        var a=insn[i];int op=a.getOpcode();if(op<0)continue;
        if(a instanceof InsnNode){if(!SIMPLE.contains(op))return null;}
        else if(a instanceof FieldInsnNode field){if(op==Opcodes.GETFIELD&&field.owner.equals(context)&&field.desc.equals("Z"))fields.add(field.name);
            else if(op==Opcodes.GETSTATIC&&field.owner.equals(m.owner)&&(field.desc.equals("[I")||field.desc.equals("[[I")))constants.add(field.name);
            else return null;}
        else if(a instanceof VarInsnNode v){if(op!=Opcodes.ILOAD&&op!=Opcodes.ISTORE&&op!=Opcodes.ALOAD&&op!=Opcodes.ASTORE)return null;if(v.var<0||v.var>64)return null;}
        else if(a instanceof IntInsnNode v){if(op!=Opcodes.BIPUSH&&op!=Opcodes.SIPUSH)return null;}
        else if(a instanceof LdcInsnNode v){if(!(v.cst instanceof Integer))return null;}
        else if(a instanceof JumpInsnNode j){if(!JUMPS.contains(op)||labels.get(j.label)<=i)return null;}
        else if(a instanceof IincInsnNode v){if(v.var<0||v.var>64)return null;}
        else if(a instanceof TableSwitchInsnNode v){if(labels.get(v.dflt)<=i)return null;for(var l:v.labels)if(labels.get(l)<=i)return null;}
        else if(a instanceof LookupSwitchInsnNode v){if(labels.get(v.dflt)<=i)return null;for(var l:v.labels)if(labels.get(l)<=i)return null;}
        else return null;
    }
    if(fields.isEmpty()||fields.size()>MAX_BITS)return null;
    ConstantTables tables=constantTables(m,constants);if(tables==null)return null;
    return new Pure(context,new ArrayList<>(fields),(x.access&Opcodes.ACC_STATIC)!=0,insn,labels,tables);
 }
 static final Object CTX=new Object(),RECEIVER=new Object();
 static int asInt(Object o){if(!(o instanceof Integer i))throw new IllegalStateException("non-int operand");return (Integer)o;}
 static int pop(ArrayDeque<Object>s){return asInt(s.pop());}
 static int interp(Pure p,int mask){
    Object[] locals=new Object[66];locals[0]=p.isStatic?CTX:RECEIVER;if(!p.isStatic)locals[1]=CTX;var stack=new ArrayDeque<Object>();int steps=0;
    for(int pc=0;pc<p.insn.length;pc++){
      if(++steps>p.insn.length+4)throw new IllegalStateException("step cap");var a=p.insn[pc];int op=a.getOpcode();if(op<0)continue;
      if(a instanceof FieldInsnNode fld){if(op==Opcodes.GETSTATIC)stack.push(p.tables.values.get(fld.name));
        else {if(stack.pop()!=CTX)throw new IllegalStateException("unknown context receiver");stack.push((mask>>p.fields.indexOf(fld.name))&1);}}
      else if(a instanceof VarInsnNode v){if(op==Opcodes.ISTORE)locals[v.var]=pop(stack);else if(op==Opcodes.ASTORE){Object v0=stack.pop();if(v0!=CTX&&v0!=RECEIVER&&!(v0 instanceof int[])&&!(v0 instanceof int[][]))throw new IllegalStateException("unknown object alias");locals[v.var]=v0;}else stack.push(locals[v.var]);}
      else if(a instanceof IntInsnNode v)stack.push(v.operand);
      else if(a instanceof LdcInsnNode v)stack.push(v.cst);
      else if(a instanceof IincInsnNode v)locals[v.var]=asInt(locals[v.var])+v.incr;
      else if(a instanceof TableSwitchInsnNode v){int x=pop(stack);pc=p.labels.get(x>=v.min&&x<=v.max?v.labels.get(x-v.min):v.dflt)-1;}
      else if(a instanceof LookupSwitchInsnNode v){int x=pop(stack),k=v.keys.indexOf(x);pc=p.labels.get(k>=0?v.labels.get(k):v.dflt)-1;}
      else if(a instanceof JumpInsnNode j){
        boolean take;int v,u;
        if(op==Opcodes.GOTO)take=true;
        else if(op>=Opcodes.IFEQ&&op<=Opcodes.IFLE){v=pop(stack);take=switch(op){case Opcodes.IFEQ->v==0;case Opcodes.IFNE->v!=0;case Opcodes.IFLT->v<0;case Opcodes.IFGE->v>=0;case Opcodes.IFGT->v>0;case Opcodes.IFLE->v<=0;default->throw new IllegalStateException();};}
        else {v=pop(stack);u=pop(stack);take=switch(op){case Opcodes.IF_ICMPEQ->u==v;case Opcodes.IF_ICMPNE->u!=v;case Opcodes.IF_ICMPLT->u<v;case Opcodes.IF_ICMPGE->u>=v;case Opcodes.IF_ICMPGT->u>v;case Opcodes.IF_ICMPLE->u<=v;default->throw new IllegalStateException();};}
        if(take)pc=p.labels.get(j.label)-1;
      }else if(op>=Opcodes.ICONST_M1&&op<=Opcodes.ICONST_5)stack.push(op-Opcodes.ICONST_0);
      else switch(op){
        case Opcodes.NOP:break;
        case Opcodes.POP:stack.pop();break;
        case Opcodes.DUP:stack.push(stack.peek());break;
        case Opcodes.SWAP:{Object v=stack.pop(),u=stack.pop();stack.push(v);stack.push(u);break;}
        case Opcodes.IRETURN:{int v=pop(stack);if(!stack.isEmpty())throw new IllegalStateException("unexpected return stack");return v;}
        case Opcodes.IALOAD:{int i=pop(stack);Object a0=stack.pop();if(!(a0 instanceof int[] ar))throw new IllegalStateException("not primitive constant array");stack.push(ar[i]);break;}
        case Opcodes.AALOAD:{int i=pop(stack);Object a0=stack.pop();if(!(a0 instanceof int[][] ar))throw new IllegalStateException("not primitive constant array-of-array");stack.push(ar[i]);break;}
        case Opcodes.INEG:stack.push(-pop(stack));break;
        case Opcodes.I2B:stack.push((int)(byte)pop(stack));break;
        case Opcodes.I2C:stack.push((int)(char)pop(stack));break;
        case Opcodes.I2S:stack.push((int)(short)pop(stack));break;
        default:{int v=pop(stack),u=pop(stack);stack.push(switch(op){case Opcodes.IADD->u+v;case Opcodes.ISUB->u-v;case Opcodes.IMUL->u*v;case Opcodes.IDIV->u/v;case Opcodes.IREM->u%v;case Opcodes.ISHL->u<<v;case Opcodes.ISHR->u>>v;case Opcodes.IUSHR->u>>>v;case Opcodes.IAND->u&v;case Opcodes.IOR->u|v;case Opcodes.IXOR->u^v;default->throw new IllegalStateException("unknown opcode");});break;}
      }
    }throw new IllegalStateException("no return");
 }
 static final class Loader extends ClassLoader{Class<?> add(String n,byte[] b){return defineClass(n,b,0,b.length);}}
 static int[] vmOracle(M m,Pure p)throws Exception{
    // Proved pure finite subset first; receiver type intentionally Object and
    // source contextual fields replaced by an equivalent primitive-bool struct.
    // No original source classes initialized or side-effecting calls admitted.
    String cname="CimFiniteBoolContext",fname="CimIsolatedFiniteKernel";
    var cx=new ClassWriter(0);cx.visit(Opcodes.V21,Opcodes.ACC_PUBLIC|Opcodes.ACC_SUPER,cname,null,"java/lang/Object",null);
    for(String f:p.fields)cx.visitField(Opcodes.ACC_PUBLIC,f,"Z",null,null).visitEnd();
    var ctor=cx.visitMethod(Opcodes.ACC_PUBLIC,"<init>","()V",null,null);ctor.visitCode();ctor.visitVarInsn(Opcodes.ALOAD,0);ctor.visitMethodInsn(Opcodes.INVOKESPECIAL,"java/lang/Object","<init>","()V",false);ctor.visitInsn(Opcodes.RETURN);ctor.visitMaxs(1,1);ctor.visitEnd();cx.visitEnd();
    var out=new ClassWriter(ClassWriter.COMPUTE_FRAMES|ClassWriter.COMPUTE_MAXS);out.visit(Opcodes.V21,Opcodes.ACC_PUBLIC|Opcodes.ACC_SUPER,fname,null,"java/lang/Object",null);
    for(var entry:p.tables.descriptors.entrySet())out.visitField(Opcodes.ACC_PRIVATE|Opcodes.ACC_STATIC|Opcodes.ACC_FINAL,entry.getKey(),entry.getValue(),null,null).visitEnd();
    if(p.tables.init!=null){
        var targetInit=out.visitMethod(Opcodes.ACC_STATIC,"<clinit>","()V",null,null);
        p.tables.init.accept(new MethodVisitor(Opcodes.ASM9,targetInit){
            @Override public void visitFieldInsn(int op,String ow,String name,String d){if(op!=Opcodes.PUTSTATIC||!ow.equals(m.owner)||!d.equals(p.tables.descriptors.get(name)))throw new IllegalStateException("unexpected initializer field");super.visitFieldInsn(op,fname,name,d);}
            @Override public void visitMethodInsn(int op,String ow,String name,String d,boolean iface){throw new IllegalStateException("unexpected initializer call");}
            @Override public void visitInvokeDynamicInsn(String n,String d,Handle h,Object...argv){throw new IllegalStateException("unexpected initializer indy");}
        });
    }
    String desc="("+(p.isStatic?"":"Ljava/lang/Object;")+"L"+cname+";)I";
    var target=out.visitMethod(Opcodes.ACC_PUBLIC|Opcodes.ACC_STATIC,"eval",desc,null,null);
    MethodNode source=method(m);var visitor=new MethodVisitor(Opcodes.ASM9,target){
        @Override public void visitFieldInsn(int op,String ow,String name,String d){
            if(op==Opcodes.GETFIELD&&ow.equals(p.context)&&d.equals("Z"))super.visitFieldInsn(op,cname,name,d);
            else if(op==Opcodes.GETSTATIC&&ow.equals(m.owner)&&d.equals(p.tables.descriptors.get(name)))super.visitFieldInsn(op,fname,name,d);
            else throw new IllegalStateException("changed classification");
        }
        @Override public void visitMethodInsn(int op,String ow,String name,String d,boolean iface){throw new IllegalStateException("unexpected call");}
        @Override public void visitInvokeDynamicInsn(String n,String d,Handle h,Object...argv){throw new IllegalStateException("unexpected indy");}
        @Override public void visitTypeInsn(int op,String type){throw new IllegalStateException("unexpected type");}
    };source.accept(visitor);out.visitEnd();
    Loader loader=new Loader();Class<?> Ctx=loader.add(cname,cx.toByteArray());Class<?> Rule=loader.add(fname,out.toByteArray());
    Method f=p.isStatic?Rule.getMethod("eval",Ctx):Rule.getMethod("eval",Object.class,Ctx);Object ctx=Ctx.getConstructor().newInstance();Field[] fs=new Field[p.fields.size()];for(int i=0;i<fs.length;i++)fs[i]=Ctx.getField(p.fields.get(i));
    int[] vals=new int[1<<fs.length];
    for(int mask=0;mask<vals.length;mask++){for(int k=0;k<fs.length;k++)fs[k].setBoolean(ctx,(mask&(1<<k))!=0);int n=(Integer)(p.isStatic?f.invoke(null,ctx):f.invoke(null,new Object(),ctx));int v=interp(p,mask);if(n!=v)throw new IllegalStateException("native isolated VM and independent interpreter mismatch "+mask);vals[mask]=v;}
    return vals;
 }
 record Node(int bit,int lo,int hi,int value){}
 static class Bdd{
   List<Node> nodes=new ArrayList<>();Map<Node,Integer> map=new HashMap<>();
   int intern(Node n){return map.computeIfAbsent(n,x->{nodes.add(x);return nodes.size()-1;});}
   int build(int[] vals,int bits,int bit,int mask){
      if(bit==bits)return intern(new Node(-1,-1,-1,vals[mask]));
      int lo=build(vals,bits,bit+1,mask),hi=build(vals,bits,bit+1,mask|(1<<bit));return lo==hi?lo:intern(new Node(bit,lo,hi,0));
   }
   int eval(int root,int mask){for(int i=0;i<=MAX_BITS;i++){Node n=nodes.get(root);if(n.bit<0)return n.value;root=(mask&(1<<n.bit))==0?n.lo:n.hi;}throw new IllegalStateException("bdd loop");}
   String encode(){var s=new StringJoiner(",","[","]");for(Node n:nodes)s.add(n.bit<0?"{\"value\":"+n.value+"}":"{\"bit\":"+n.bit+",\"lo\":"+n.lo+",\"hi\":"+n.hi+"}");return s.toString();}
 }
 public static void main(String[] args)throws Exception{
    if(args.length<3)throw new IllegalArgumentException("usage roots.txt output-dir jars...");
    Path roots=Path.of(args[0]),dir=Path.of(args[1]);Files.createDirectories(dir);List<ZipFile> jars=new ArrayList<>();
    try{
       for(int i=2;i<args.length;i++){ZipFile z=new ZipFile(args[i]);jars.add(z);for(var en=z.entries();en.hasMoreElements();){ZipEntry e=en.nextElement();if(!e.getName().endsWith(".class")||e.getName().startsWith("META-INF/"))continue;
          try(var in=z.getInputStream(e)){ClassReader cr=new ClassReader(in.readAllBytes());classes.putIfAbsent(cr.getClassName(),new C(cr.getClassName(),cr.getSuperName(),List.of(cr.getInterfaces()),cr.getAccess(),z,e));}
       }}
       for(C c:classes.values()){if(c.sup!=null)children.computeIfAbsent(c.sup,x->new ArrayList<>()).add(c.name);for(String i:c.itf)children.computeIfAbsent(i,x->new ArrayList<>()).add(c.name);}
       ArrayDeque<Reach> queue=new ArrayDeque<>();for(String r:Files.readAllLines(roots)){var seen=new HashSet<String>();var parents=new ArrayDeque<String>();parents.add(r);
        while(!parents.isEmpty()){String n=parents.remove();if(!seen.add(n))continue;var cn=node(n);if(cn==null)continue;for(var m:cn.methods)if(ROOT_METHODS.contains(m.name))queue.add(new Reach(new M(n,m.name,m.desc),0,r));if(cn.superName!=null)parents.add(cn.superName);parents.addAll(cn.interfaces);}
       }
       Map<M,Reach> reached=new LinkedHashMap<>();Map<String,Integer> outside=new TreeMap<>();List<String> rules=new ArrayList<>();List<String> refused=new ArrayList<>();int masks=0;int eligible=0;
       while(!queue.isEmpty()&&reached.size()<MAX_GRAPH){Reach r=queue.remove();if(r.depth>MAX_DEPTH||reached.containsKey(r.m))continue;MethodNode n=method(r.m);if(n==null)continue;reached.put(r.m,r);
          Pure p=classify(r.m,n);
          if(p!=null){eligible++;try{
             int[] vals=vmOracle(r.m,p);Bdd b=new Bdd();int root=b.build(vals,p.fields.size(),0,0);for(int i=0;i<vals.length;i++)if(vals[i]!=b.eval(root,i))throw new IllegalStateException("BDD mismatch");
             masks+=vals.length;C c=classes.get(r.m.owner);String clazz=sha(read(c));rules.add("{\"owner\":"+json(r.m.owner)+",\"method\":"+json(r.m.name)+",\"descriptor\":"+json(r.m.desc)+",\"sourceClassSha256\":"+json(clazz)+",\"contextClass\":"+json(p.context)+",\"fields\":"+jstrings(p.fields)+",\"constantLiteralFields\":"+jstrings(p.tables.descriptors.keySet())+",\"originRendererRoot\":"+json(r.origin)+",\"allInputMasks\":"+vals.length+",\"numericTable\":"+ints(vals)+",\"bddRoot\":"+root+",\"bddNodes\":"+b.encode()+",\"vmOracleMatchesInterpreterAndBdd\":true}");
          }catch(Throwable ex){refused.add(r.m+" -> "+ex.getClass().getName()+": "+ex.getMessage());}}
          // Follow actual standardized source geometry root's bytecode calls.
          for(var ins:n.instructions){
             List<M> cs=new ArrayList<>();
             if(ins instanceof MethodInsnNode call){M ref=new M(call.owner,call.name,call.desc);if(!classes.containsKey(call.owner)){outside.merge(ref.toString(),1,Integer::sum);continue;}
                if(call.getOpcode()==Opcodes.INVOKEVIRTUAL||call.getOpcode()==Opcodes.INVOKEINTERFACE)cs.addAll(dispatch(ref));else {M exact=resolve(ref);if(exact!=null)cs.add(exact);}
             }else if(ins instanceof InvokeDynamicInsnNode indy){for(Object a:indy.bsmArgs)if(a instanceof Handle h&&classes.containsKey(h.getOwner())&&h.getDesc().startsWith("(")){M ref=resolve(new M(h.getOwner(),h.getName(),h.getDesc()));if(ref!=null)cs.add(ref);}}
             for(M m:cs)if(!reached.containsKey(m))queue.add(new Reach(m,r.depth+1,r.origin));
          }
       }
       boolean truncated=!queue.isEmpty();StringJoiner out=new StringJoiner(",\n","[\n","\n]\n");rules.forEach(out::add);Files.writeString(dir.resolve("finite-rules.json"),out.toString());
       Files.writeString(dir.resolve("graph-methods.txt"),reached.keySet().stream().map(M::toString).reduce("",(a,b)->a+b+"\n"));
       Files.writeString(dir.resolve("refused-kernels.txt"),String.join("\n",refused)+"\n");
       Files.writeString(dir.resolve("scope.json"),"{\"indexedClasses\":"+classes.size()+",\"visitedSourceGraphMethods\":"+reached.size()+",\"graphBoundedTruncated\":"+truncated+",\"eligiblePureBooleanMethods\":"+eligible+",\"acceptedFiniteRules\":"+rules.size()+",\"exhaustiveOriginalVmInterpreterBddMasks\":"+masks+",\"unknownExternalCallSignatures\":"+outside.size()+",\"scope\":\"private original source static call graph; no actual runtime dispatch identity or context producer proof from discovery alone; no unsupported code executed\"}\n");
       System.out.printf(Locale.ROOT,"Indexed %d installed classes; reached %d source methods truncated=%b; pure finite %d, accepted %d, exhaustive native isolated VM/interpreter/BDD %d masks, outside %d.%n",classes.size(),reached.size(),truncated,eligible,rules.size(),masks,outside.size());
    }finally{for(ZipFile z:jars)z.close();}
 }
}
