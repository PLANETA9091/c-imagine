import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.*;
import java.util.*;
import java.util.zip.*;
import java.nio.file.*;
/** Actual source dataflow links resource-type selection, requirement,
 * context producer and finite scalar selector in the real renderer caller.
 * No class/method names hardcoded. Caller control/visibility guards remain
 * explicitly not lowered by this linkage proof. */
public final class GenericContextCallerPlan {
 static String j(String s){return GenericFiniteContextKernel.json(s);}
 static String signature(MethodInsnNode m){return m.owner+"."+m.name+m.desc;}
 static Set<AbstractInsnNode> origins(MethodNode m,Frame<SourceValue>[] f,SourceValue v,Set<AbstractInsnNode> visited){
    var r=new LinkedHashSet<AbstractInsnNode>();if(v==null)return r;
    for(var x:v.insns){if(!visited.add(x))continue;int i=m.instructions.indexOf(x);int op=x.getOpcode();Frame<SourceValue> frame=f[i];
      if(frame!=null&&x instanceof VarInsnNode a&&(op==Opcodes.ALOAD||op==Opcodes.ILOAD)){
          var p=origins(m,f,frame.getLocal(a.var),visited);if(p.isEmpty())r.add(x);else r.addAll(p);}
      else if(frame!=null&&x instanceof VarInsnNode a&&(op==Opcodes.ASTORE||op==Opcodes.ISTORE)){r.addAll(origins(m,f,frame.getStack(frame.getStackSize()-1),visited));}
      else r.add(x);
    }return r;
 }
 static AbstractInsnNode unique(MethodNode m,Frame<SourceValue>[] f,SourceValue v){var x=origins(m,f,v,new HashSet<>());return x.size()==1?x.iterator().next():null;}
 static SourceValue receiver(MethodNode m,Frame<SourceValue>[] frames,MethodInsnNode call){
    if(call.getOpcode()==Opcodes.INVOKESTATIC)return null;var f=frames[m.instructions.indexOf(call)];return f.getStack(f.getStackSize()-Type.getArgumentTypes(call.desc).length-1);
 }
 static SourceValue arg(MethodNode m,Frame<SourceValue>[] frames,MethodInsnNode call,int a){
    var f=frames[m.instructions.indexOf(call)];return f.getStack(f.getStackSize()-Type.getArgumentTypes(call.desc).length+a);
 }
 static String fieldIdentity(AbstractInsnNode x){return x instanceof FieldInsnNode f&&f.getOpcode()==Opcodes.GETFIELD?f.owner+"#"+f.name+f.desc:null;}
 static List<String> analyze(String owner,MethodNode m,Set<String> ctx,Set<String> selectorSigs)throws Exception{
    Frame<SourceValue>[] frames=new Analyzer<SourceValue>(new SourceInterpreter()).analyze(owner,m);var result=new ArrayList<String>();var all=m.instructions.toArray();
    for(var p0:all){if(!(p0 instanceof MethodInsnNode p))continue;var rt=Type.getReturnType(p.desc);if(rt.getSort()!=Type.OBJECT||!ctx.contains(rt.getInternalName()))continue;
      for(var s0:all){if(!(s0 instanceof MethodInsnNode s)||m.instructions.indexOf(s)<=m.instructions.indexOf(p))continue;
        Type[] sa=Type.getArgumentTypes(s.desc);int ctxIdx=-1;for(int a=0;a<sa.length;a++)if(sa[a].equals(rt)){if(ctxIdx>=0){ctxIdx=-2;break;}ctxIdx=a;}
        if(ctxIdx<0||!Set.of(Type.INT,Type.BOOLEAN,Type.BYTE,Type.SHORT,Type.CHAR).contains(Type.getReturnType(s.desc).getSort()))continue;
        // Exact interface signature must match an already source-verified
        // scalar rule descriptor/name, regardless of concrete implementation.
        if(!selectorSigs.contains(s.name+s.desc)||unique(m,frames,arg(m,frames,s,ctxIdx))!=p)continue;
        var type0=unique(m,frames,receiver(m,frames,s));if(!(type0 instanceof MethodInsnNode typeCall))continue;
        MethodInsnNode req=null;int reqIdx=-1;Type[] pa=Type.getArgumentTypes(p.desc);
        for(int i=0;i<pa.length;i++){var o=unique(m,frames,arg(m,frames,p,i));if(o instanceof MethodInsnNode c&&Type.getReturnType(c.desc).equals(pa[i])&&unique(m,frames,receiver(m,frames,c))==typeCall){if(req!=null){req=null;break;}req=c;reqIdx=i;}}
        if(req==null)continue;
        String pfield=fieldIdentity(unique(m,frames,receiver(m,frames,p))),tfield=fieldIdentity(unique(m,frames,receiver(m,frames,typeCall)));
        if(pfield==null||!pfield.equals(tfield))continue;
        result.add("{\"caller\":"+j(owner+"."+m.name+m.desc)+",\"resourceReceiverField\":"+j(pfield)+",\"typeSelectorCall\":"+j(signature(typeCall))+",\"requirementCall\":"+j(signature(req))+",\"producerCall\":"+j(signature(p))+",\"producerRequirementArgumentIndex\":"+reqIdx+",\"scalarSelectorCall\":"+j(signature(s))+",\"scalarSelectorContextArgumentIndex\":"+ctxIdx+",\"typeSelectorOpcode\":"+typeCall.getOpcode()+",\"requirementOpcode\":"+req.getOpcode()+",\"producerOpcode\":"+p.getOpcode()+",\"scalarSelectorOpcode\":"+s.getOpcode()+",\"producerSourceDataflowExact\":true,\"sameResourceSelectorReceiverExact\":true,\"outerCallerControlAndVisibilityGuardLowered\":false}");
      }
    }return result;
 }
 public static void main(String[] args)throws Exception{
    if(args.length!=5)throw new IllegalArgumentException("source.jar reached.txt context.txt selectors.txt output.json");
    Set<String> ctx=new HashSet<>(Files.readAllLines(Path.of(args[2]))),sel=new HashSet<>(Files.readAllLines(Path.of(args[3])));var r=new StringJoiner(",\n","[\n","\n]\n");int matched=0;
    try(ZipFile jar=new ZipFile(args[0])){for(String ln:Files.readAllLines(Path.of(args[1]))){int p=ln.indexOf('(');if(p<0)continue;int i=ln.lastIndexOf('.',p);if(i<0)continue;String owner=ln.substring(0,i),name=ln.substring(i+1,p),desc=ln.substring(p);
      try{byte[] b=GenericContextProducer.read(jar,owner);MethodNode m=GenericContextProducer.method(GenericContextProducer.node(b),name,desc);if((m.access&(Opcodes.ACC_ABSTRACT|Opcodes.ACC_NATIVE))!=0)continue;
         boolean candidate=false;for(var ins:m.instructions)if(ins instanceof MethodInsnNode c){Type t=Type.getReturnType(c.desc);if(t.getSort()==Type.OBJECT&&ctx.contains(t.getInternalName()))candidate=true;}if(!candidate)continue;
         for(String x:analyze(owner,m,ctx,sel)){r.add(x.substring(0,x.length()-1)+",\"sourceCallerClassSha256\":"+j(GenericFiniteContextKernel.sha(b))+"}");matched++;}
      }catch(Exception e){System.out.println("caller candidate refused "+ln+": "+e.getMessage());}
    }}
    Files.writeString(Path.of(args[4]),r.toString());System.out.println("Original source context caller dataflow links: "+matched);
 }
}
