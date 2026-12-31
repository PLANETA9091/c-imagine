import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import java.util.*;
import java.util.zip.*;
import java.nio.file.*;
import java.io.*;
/**
 * Compile source-discovered context constructors to a bounded typed program.
 * Only finite forward control, int/bool arithmetic, opaque typed queries and
 * one source-verified zero-initialized owned boolean record are permitted.
 * Query calls are NOT considered implemented: a source-runtime dispatch and
 * raw client facts adapter must certify them before production evaluation.
 * Source bytecode is used privately for independent JVM control-flow oracle.
 */
public final class GenericContextProducer {
  static final int CAP=512,OWN=0x7ffffff0;
  record Query(String kind,String owner,String name,String desc,int argc,String result,int site){}
  record Op(String kind,int data,int target,int query){}
  record Program(String owner,String name,String desc,String sourceClassSha,String contextSha,String context,List<String> fields,int args,int locals,List<Op> ops,List<Query> queries){}
  static final String SELF="GenericContextProducer";
  static String j(String s){return GenericFiniteContextKernel.json(s);}
  static String list(Collection<String> a){return GenericFiniteContextKernel.jstrings(a);}
  static final Set<Integer> SIMPLE=Set.of(Opcodes.NOP,Opcodes.ACONST_NULL,Opcodes.ICONST_M1,Opcodes.ICONST_0,Opcodes.ICONST_1,Opcodes.ICONST_2,Opcodes.ICONST_3,Opcodes.ICONST_4,Opcodes.ICONST_5,Opcodes.INEG,Opcodes.IADD,Opcodes.ISUB,Opcodes.IMUL,Opcodes.IAND,Opcodes.IOR,Opcodes.IXOR,Opcodes.POP,Opcodes.DUP,Opcodes.SWAP,Opcodes.ARETURN,Opcodes.IRETURN);
  static final Set<Integer> BRANCH=Set.of(Opcodes.IFEQ,Opcodes.IFNE,Opcodes.IFLT,Opcodes.IFGE,Opcodes.IFGT,Opcodes.IFLE,Opcodes.IF_ICMPEQ,Opcodes.IF_ICMPNE,Opcodes.IF_ICMPLT,Opcodes.IF_ICMPGE,Opcodes.IF_ICMPGT,Opcodes.IF_ICMPLE,Opcodes.IF_ACMPEQ,Opcodes.IF_ACMPNE,Opcodes.IFNULL,Opcodes.IFNONNULL,Opcodes.GOTO);
  static boolean one(Type t){return Set.of(Type.BOOLEAN,Type.BYTE,Type.CHAR,Type.SHORT,Type.INT,Type.OBJECT).contains(t.getSort());}
  static boolean object(Type t){return t.getSort()==Type.OBJECT;}
  static String ret(Type t){return t.getDescriptor();}
  static MethodNode method(ClassNode n,String name,String desc){return n.methods.stream().filter(m->m.name.equals(name)&&m.desc.equals(desc)).findFirst().orElseThrow();}
  static byte[] read(ZipFile jar,String cl)throws Exception{var e=jar.getEntry(cl+".class");if(e==null)throw new IllegalArgumentException("missing source class");try(var in=jar.getInputStream(e)){return in.readAllBytes();}}
  static ClassNode node(byte[] b){var n=new ClassNode();new ClassReader(b).accept(n,ClassReader.SKIP_DEBUG|ClassReader.SKIP_FRAMES);return n;}
  static void need(boolean b,String why){if(!b)throw new IllegalArgumentException(why);}
  static List<String> contextFields(ClassNode n){
    need(n.superName.equals("java/lang/Object"),"nontrivial record superclass");
    var cs=new ArrayList<String>();var statics=new HashSet<String>();for(var f:n.fields){if((f.access&Opcodes.ACC_STATIC)!=0){need((f.access&Opcodes.ACC_FINAL)!=0&&f.desc.equals("L"+n.name+";"),"nontrivial static field");statics.add(f.name);continue;}need(f.desc.equals("Z"),"nonboolean owned field");cs.add(f.name);}
    // The source class may expose an unused singleton of its own record. Its
    // initializer must consist solely of verified zero record allocations.
    if(!statics.isEmpty()){var cl=method(n,"<clinit>","()V");var is=Arrays.stream(cl.instructions.toArray()).filter(i->i.getOpcode()>=0).toArray(AbstractInsnNode[]::new);need(is.length==statics.size()*4+1&&is[is.length-1].getOpcode()==Opcodes.RETURN,"nontrivial static initialization");for(int k=0;k<is.length-1;k+=4){need(is[k] instanceof TypeInsnNode t&&t.getOpcode()==Opcodes.NEW&&t.desc.equals(n.name)&&is[k+1].getOpcode()==Opcodes.DUP&&is[k+2] instanceof MethodInsnNode c&&c.getOpcode()==Opcodes.INVOKESPECIAL&&c.owner.equals(n.name)&&c.name.equals("<init>")&&c.desc.equals("()V")&&is[k+3] instanceof FieldInsnNode f&&f.getOpcode()==Opcodes.PUTSTATIC&&f.owner.equals(n.name)&&f.desc.equals("L"+n.name+";")&&statics.remove(f.name),"nontrivial static initialization");}need(statics.isEmpty(),"missing static init");}else need(n.methods.stream().noneMatch(x->x.name.equals("<clinit>")),"unknown static initialization");
    Collections.sort(cs);need(cs.size()>0&&cs.size()<=12,"record field budget");
    var m=method(n,"<init>","()V");var a=Arrays.stream(m.instructions.toArray()).filter(i->i.getOpcode()>=0).toArray(AbstractInsnNode[]::new);
    need(a.length==3&&a[0] instanceof VarInsnNode v&&v.getOpcode()==Opcodes.ALOAD&&v.var==0&&a[1] instanceof MethodInsnNode c&&c.getOpcode()==Opcodes.INVOKESPECIAL&&c.owner.equals("java/lang/Object")&&c.name.equals("<init>")&&c.desc.equals("()V")&&a[2].getOpcode()==Opcodes.RETURN,"nontrivial constructor");
    return cs;
  }
  static Program compile(ZipFile jar,String owner,MethodNode m,String cn,byte[] classBytes,byte[] contextBytes)throws Exception{
    need((m.access&(Opcodes.ACC_NATIVE|Opcodes.ACC_ABSTRACT|Opcodes.ACC_SYNCHRONIZED))==0&&m.tryCatchBlocks.isEmpty(),"unbounded/native/exception handler");
    var mt=Type.getMethodType(m.desc);boolean owned=contextBytes!=null;need(owned?mt.getReturnType().getInternalName().equals(cn):one(mt.getReturnType()),"unsupported return");
    for(Type t:mt.getArgumentTypes())need(one(t),"non-atomic input");
    List<String> fs=owned?contextFields(node(contextBytes)):List.of();var ins=m.instructions.toArray();need(ins.length<=CAP,"instruction cap");
    Map<LabelNode,Integer> labels=new HashMap<>();int n=0;for(var a:ins){if(a instanceof LabelNode l)labels.put(l,n);if(a.getOpcode()>=0)n++;}
    var ops=new ArrayList<Op>();var qs=new ArrayList<Query>();int alloc=0,ctor=0,returns=0;
    for(var a:ins){int op=a.getOpcode();if(op<0)continue;int i=ops.size(),data=op,target=-1,q=-1;String k="SIMPLE";
      if(a instanceof VarInsnNode v){need(Set.of(Opcodes.ILOAD,Opcodes.ALOAD,Opcodes.ISTORE,Opcodes.ASTORE).contains(op)&&v.var<m.maxLocals,"unsupported local");k=(op==Opcodes.ILOAD||op==Opcodes.ALOAD)?"LOAD":"STORE";data=v.var;}
      else if(a instanceof JumpInsnNode b){need(BRANCH.contains(op),"unsupported branch");target=labels.get(b.label);need(target>i&&target<n,"backward/invalid branch");k="BRANCH";}
      else if(a instanceof LdcInsnNode x){need(x.cst instanceof Integer,"unsupported literal");k="CONST";data=(Integer)x.cst;}
      else if(a instanceof IntInsnNode x){need(op==Opcodes.BIPUSH||op==Opcodes.SIPUSH,"unsupported integer opcode");k="CONST";data=x.operand;}
      else if(a instanceof TypeInsnNode x){if(op==Opcodes.CHECKCAST){k="QUERY";q=qs.size();qs.add(new Query("checked-cast",x.desc,"<cast>","(Ljava/lang/Object;)L"+x.desc+";",1,"L"+x.desc+";",i));}else{need(owned&&op==Opcodes.NEW&&x.desc.equals(cn)&&++alloc==1,"unsupported allocation");k="NEW";}}
      else if(a instanceof FieldInsnNode f){
        need(one(Type.getType(f.desc)),"non-atomic field");
        if(owned&&f.owner.equals(cn)&&f.desc.equals("Z")&&fs.contains(f.name)){need(op==Opcodes.GETFIELD||op==Opcodes.PUTFIELD,"owned field escape");k=op==Opcodes.GETFIELD?"READ_OWN":"WRITE_OWN";data=fs.indexOf(f.name);}
        else {need(op==Opcodes.GETFIELD||op==Opcodes.GETSTATIC,"foreign mutation");k="QUERY";q=qs.size();qs.add(new Query(op==Opcodes.GETFIELD?"instance-field":"static-field",f.owner,f.name,f.desc,op==Opcodes.GETFIELD?1:0,f.desc,i));}
      }
      else if(a instanceof MethodInsnNode f){
        if(op==Opcodes.INVOKESPECIAL&&f.name.equals("<init>")){need(owned&&f.owner.equals(cn)&&f.desc.equals("()V")&&++ctor==1,"foreign constructor");k="CTOR";}
        else {var ft=Type.getMethodType(f.desc);need(one(ft.getReturnType())&&ft.getReturnType().getDescriptor().equals("L"+cn+";")==false,"unsupported callback return/context escape");for(Type t:ft.getArgumentTypes())need(one(t),"non-atomic callback arg");
          need(Set.of(Opcodes.INVOKESTATIC,Opcodes.INVOKEVIRTUAL,Opcodes.INVOKEINTERFACE,Opcodes.INVOKESPECIAL).contains(op),"unsupported dispatch");
          int argc=ft.getArgumentTypes().length+(op==Opcodes.INVOKESTATIC?0:1);need(argc<=12,"callback arity cap");k="QUERY";q=qs.size();qs.add(new Query("call:"+op,f.owner,f.name,f.desc,argc,ret(ft.getReturnType()),i));}
      }
      else {need(SIMPLE.contains(op),"unsupported op "+op);if(op==Opcodes.ARETURN||op==Opcodes.IRETURN)returns++;}
      ops.add(new Op(k,data,target,q));
    }
    need(owned?(alloc==1&&ctor==1&&returns==1):(alloc==0&&ctor==0&&returns>=1),"requires bounded return and exact owned allocation");
    return new Program(owner,m.name,m.desc,GenericFiniteContextKernel.sha(classBytes),owned?GenericFiniteContextKernel.sha(contextBytes):"",cn,fs,mt.getArgumentTypes().length+((m.access&Opcodes.ACC_STATIC)==0?1:0),m.maxLocals,List.copyOf(ops),List.copyOf(qs));
  }
  public static final class Oracle {
    Program p;long seed;int[] owned;boolean allocated,constructed;List<String> calls=new ArrayList<>();
    Oracle(Program p,long seed){this.p=p;this.seed=seed;owned=new int[p.fields.size()];}
    int alloc(){need(!allocated,"duplicate alloc");allocated=true;return OWN;}
    void ctor(int h){need(h==OWN&&allocated&&!constructed,"invalid owned ctor");constructed=true;}
    int read(int h,int f){need(h==OWN&&constructed,"invalid owned read");return owned[f];}
    void write(int h,int val,int f){need(h==OWN&&constructed&&(val==0||val==1),"invalid owned write");owned[f]=val;}
    int query(int id,int[] args){
      Query q=p.queries.get(id);need(args.length==q.argc,"query arity");
      for(int x:args)need(x!=OWN,"owned object escaped to foreign callback");
      long h=seed^(q.owner+"#"+q.name+q.desc).hashCode();for(int x:args){h^=x;h*=0x9e3779b97f4a7c15L;h^=h>>>29;}h^=h>>>33;h*=0xff51afd7ed558ccdL;h^=h>>>33;
      int r=q.kind.equals("checked-cast")?args[0]:q.result.equals("Z")?(int)(h&1):q.result.charAt(0)=='L'?(q.kind.equals("static-field")?1+(int)(h&7):(int)((h>>>1)&7)):(int)h;
      // Static source reference identity is stable within a trial. Typed
      // callback handle deliberately arbitrary; no actual world assumption.
      calls.add(id+":"+Arrays.toString(args)+"="+r);return r;
    }
  }
  // VM stub bridge (source method instructions privately rehosted only).
  static Oracle active;
  public static int alloc(){return active.alloc();}
  public static void ctor(int h){active.ctor(h);}
  public static int ownedRead(int h,int f){return active.read(h,f);}
  public static void ownedWrite(int h,int v,int f){active.write(h,v,f);}
  public static int query(int[] a,int i){return active.query(i,a);}
  static int pop(ArrayDeque<Integer> s){return s.pop();}
  static boolean branch(int op,int v,int u){
     return switch(op){case Opcodes.GOTO->true;case Opcodes.IFEQ,Opcodes.IFNULL->v==0;case Opcodes.IFNE,Opcodes.IFNONNULL->v!=0;case Opcodes.IFLT->v<0;case Opcodes.IFGE->v>=0;case Opcodes.IFGT->v>0;case Opcodes.IFLE->v<=0;case Opcodes.IF_ICMPEQ,Opcodes.IF_ACMPEQ->u==v;case Opcodes.IF_ICMPNE,Opcodes.IF_ACMPNE->u!=v;case Opcodes.IF_ICMPLT->u<v;case Opcodes.IF_ICMPGE->u>=v;case Opcodes.IF_ICMPGT->u>v;case Opcodes.IF_ICMPLE->u<=v;default->throw new IllegalStateException();};
  }
  static int evaluate(Program p,int[] args,Oracle o,Set<String> coverage){
    int[] l=new int[p.locals];System.arraycopy(args,0,l,0,args.length);var s=new ArrayDeque<Integer>();
    for(int pc=0;pc<p.ops.size();){Op x=p.ops.get(pc);coverage.add("pc:"+pc);int next=pc+1;int op=x.data;
      switch(x.kind){
        case "LOAD"->s.push(l[op]);case "STORE"->l[op]=pop(s);case "CONST"->s.push(op);case "NEW"->s.push(o.alloc());case "CTOR"->o.ctor(pop(s));case "READ_OWN"->s.push(o.read(pop(s),op));
        case "WRITE_OWN"->{int v=pop(s);o.write(pop(s),v,op);}
        case "QUERY"->{var q=p.queries.get(x.query);int[] a=new int[q.argc];for(int i=a.length-1;i>=0;i--)a[i]=pop(s);s.push(o.query(x.query,a));}
        case "BRANCH"->{int v=op==Opcodes.GOTO?0:pop(s),u=(op>=Opcodes.IF_ICMPEQ&&op<=Opcodes.IF_ACMPNE)?pop(s):0;boolean b=branch(op,v,u);coverage.add("branch:"+pc+":"+b);if(b)next=x.target;}
        default->{
          if(op>=Opcodes.ICONST_M1&&op<=Opcodes.ICONST_5)s.push(op-Opcodes.ICONST_0);
          else switch(op){case Opcodes.NOP->{}case Opcodes.ACONST_NULL->s.push(0);case Opcodes.DUP->s.push(s.peek());case Opcodes.POP->s.pop();case Opcodes.SWAP->{int v=pop(s),u=pop(s);s.push(v);s.push(u);}case Opcodes.INEG->s.push(-pop(s));case Opcodes.ARETURN,Opcodes.IRETURN->{int h=pop(s);need((p.fields.isEmpty()||h==OWN&&o.constructed)&&s.isEmpty(),"foreign return");return h;}default->{int v=pop(s),u=pop(s);s.push(switch(op){case Opcodes.IADD->u+v;case Opcodes.ISUB->u-v;case Opcodes.IMUL->u*v;case Opcodes.IAND->u&v;case Opcodes.IOR->u|v;case Opcodes.IXOR->u^v;default->throw new IllegalStateException();});}}
        }
      }pc=next;
    }throw new IllegalStateException("unterminated program");
  }
  static void bridge(MethodVisitor v,String n,String d){v.visitMethodInsn(Opcodes.INVOKESTATIC,SELF,n,d,false);}
  static void queryStub(MethodVisitor v,Query q,int id,int base){
    for(int i=q.argc-1;i>=0;i--)v.visitVarInsn(Opcodes.ISTORE,base+i);
    v.visitLdcInsn(q.argc);v.visitIntInsn(Opcodes.NEWARRAY,Opcodes.T_INT);
    for(int i=0;i<q.argc;i++){v.visitInsn(Opcodes.DUP);v.visitLdcInsn(i);v.visitVarInsn(Opcodes.ILOAD,base+i);v.visitInsn(Opcodes.IASTORE);}
    v.visitLdcInsn(id);bridge(v,"query","([II)I");
  }
  static java.lang.reflect.Method rehost(MethodNode source,Program p)throws Exception{
    String cl="CimContextProducerOracle";
    var w=new ClassWriter(ClassWriter.COMPUTE_FRAMES|ClassWriter.COMPUTE_MAXS);w.visit(Opcodes.V21,Opcodes.ACC_PUBLIC|Opcodes.ACC_SUPER,cl,null,"java/lang/Object",null);
    var v=w.visitMethod(Opcodes.ACC_PUBLIC|Opcodes.ACC_STATIC,"eval","("+"I".repeat(p.args)+")I",null,null);v.visitCode();
    var labels=new HashMap<LabelNode,Label>();int pc=0;for(var i:source.instructions){if(i instanceof LabelNode l){v.visitLabel(labels.computeIfAbsent(l,x->new Label()));continue;}int op=i.getOpcode();if(op<0)continue;Op lowered=p.ops.get(pc++);switch(lowered.kind){
      case "QUERY"->queryStub(v,p.queries.get(lowered.query),lowered.query,p.locals);
      case "NEW"->bridge(v,"alloc","()I");
      case "CTOR"->bridge(v,"ctor","(I)V");
      case "READ_OWN"->{v.visitLdcInsn(lowered.data);bridge(v,"ownedRead","(II)I");}
      case "WRITE_OWN"->{v.visitLdcInsn(lowered.data);bridge(v,"ownedWrite","(III)V");}
      default->{
        if(i instanceof VarInsnNode a)v.visitVarInsn(op==Opcodes.ALOAD?Opcodes.ILOAD:op==Opcodes.ASTORE?Opcodes.ISTORE:op,a.var);
        else if(i instanceof JumpInsnNode a)v.visitJumpInsn(switch(op){case Opcodes.IF_ACMPEQ->Opcodes.IF_ICMPEQ;case Opcodes.IF_ACMPNE->Opcodes.IF_ICMPNE;case Opcodes.IFNULL->Opcodes.IFEQ;case Opcodes.IFNONNULL->Opcodes.IFNE;default->op;},labels.computeIfAbsent(a.label,x->new Label()));
        else if(i instanceof LdcInsnNode a)v.visitLdcInsn(a.cst);
        else if(i instanceof IntInsnNode a)v.visitIntInsn(op,a.operand);
        else v.visitInsn(op==Opcodes.ARETURN?Opcodes.IRETURN:op==Opcodes.ACONST_NULL?Opcodes.ICONST_0:op);
      }
    }}
    v.visitMaxs(0,0);v.visitEnd();w.visitEnd();Class<?> c=new GenericFiniteContextKernel.Loader().add(cl,w.toByteArray());Class<?>[] types=new Class<?>[p.args];Arrays.fill(types,int.class);return c.getMethod("eval",types);
  }
  static String encode(Program p,MethodNode source)throws Exception{
    var vm=rehost(source,p);Set<String> coverage=new TreeSet<>();Set<Integer> masks=new TreeSet<>();int queries=0;Random rnd=new Random(0x43f52d893L);
    int trials=p.fields.isEmpty()?2048:16384;var mt=Type.getArgumentTypes(p.desc);int receiver=p.args-mt.length;for(int trial=0;trial<trials;trial++){int[] a=new int[p.args];Object[] boxed=new Object[p.args];for(int i=0;i<a.length;i++){Type ty=i<receiver?Type.getObjectType(p.owner):mt[i-receiver];a[i]=ty.getSort()==Type.OBJECT?(i<receiver?1+rnd.nextInt(8):rnd.nextInt(9)):ty.getSort()==Type.BOOLEAN?rnd.nextInt(2):rnd.nextInt(7)-3;boxed[i]=a[i];}long seed=rnd.nextLong();Oracle q=new Oracle(p,seed),reference=new Oracle(p,seed);active=reference;int expected=(Integer)vm.invoke(null,boxed);int actual=evaluate(p,a,q,coverage);
      need(actual==expected&&Arrays.equals(q.owned,reference.owned)&&q.calls.equals(reference.calls),"VM/interpreter mismatch");int mask=0;for(int f=0;f<q.owned.length;f++)mask|=q.owned[f]<<f;masks.add(mask);queries+=q.calls.size();
    }
    int covered=(int)coverage.stream().filter(s->s.startsWith("pc:")).count();
    var out=new StringJoiner(",","[","]");for(Op o:p.ops)out.add("{\"op\":"+j(o.kind)+",\"data\":"+o.data+",\"target\":"+o.target+",\"query\":"+o.query+"}");
    var qo=new StringJoiner(",","[","]");for(Query q:p.queries)qo.add("{\"kind\":"+j(q.kind)+",\"owner\":"+j(q.owner)+",\"name\":"+j(q.name)+",\"descriptor\":"+j(q.desc)+",\"arity\":"+q.argc+",\"result\":"+j(q.result)+",\"site\":"+q.site+",\"clientBinding\":\"REQUIRED_UNBOUND\"}");
    return "{\"owner\":"+j(p.owner)+",\"method\":"+j(p.name)+",\"descriptor\":"+j(p.desc)+",\"sourceClassSha256\":"+j(p.sourceClassSha)+",\"contextClassSha256\":"+j(p.contextSha)+",\"contextClass\":"+j(p.context)+",\"fields\":"+list(p.fields)+",\"argumentCount\":"+p.args+",\"localCount\":"+p.locals+",\"program\":"+out+",\"queries\":"+qo+",\"isolatedSourceVmCases\":"+trials+",\"callbackCallsExact\":"+queries+",\"coveredInstructions\":"+covered+",\"outputMasksObserved\":"+masks.size()+",\"branchCoverage\":"+list(coverage.stream().filter(s->s.startsWith("branch:")).toList())+",\"sourceRuntimeCallbacksBound\":false}";
  }
  public static void main(String[] args)throws Exception{
    need(args.length==4,"usage source.jar reached-methods.txt context-classes.txt output.json");
    Set<String> ctx=new HashSet<>(Files.readAllLines(Path.of(args[2])));StringJoiner result=new StringJoiner(",\n","[\n","\n]\n"),reject=new StringJoiner(",\n","[\n","\n]\n");
    try(ZipFile z=new ZipFile(args[0])){for(String line:Files.readAllLines(Path.of(args[1]))){int par=line.indexOf('(');if(par<0)continue;int sep=line.lastIndexOf('.',par);if(sep<0)continue;String owner=line.substring(0,sep),name=line.substring(sep+1,par),desc=line.substring(par);Type r=Type.getReturnType(desc);if(r.getSort()!=Type.OBJECT||!ctx.contains(r.getInternalName()))continue;
      try{byte[] b=read(z,owner),c=read(z,r.getInternalName());MethodNode m=method(node(b),name,desc);Program p=compile(z,owner,m,r.getInternalName(),b,c);String js=encode(p,m);result.add(js);System.out.println("admitted producer "+line+" ops="+p.ops.size()+" querySites="+p.queries.size());}
      catch(Exception e){reject.add("{\"method\":"+j(line)+",\"reason\":"+j(String.valueOf(e.getMessage()))+"}");System.out.println("refused "+line+": "+e);}
    }}
    Files.writeString(Path.of(args[3]),result.toString());Files.writeString(Path.of(args[3]+".refused.json"),reject.toString());
  }
}
