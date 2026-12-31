import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import java.util.*;
import java.util.zip.*;
import java.nio.file.*;
/** Candidate callback closure from actual discovered producer queries, using
 * source-class hierarchy dispatch. Unbound external engine ops, unresolved
 * source methods and unknown object access remain refusal boundaries. */
public final class GenericContextCallbackClosure {
 static String j(String s){return GenericFiniteContextKernel.json(s);}
 static void add(ArrayDeque<GenericFiniteContextKernel.M> queue,GenericContextProducer.Query q,Set<String> external)throws Exception{
    if(!q.kind().startsWith("call:")){external.add((q.kind().equals("checked-cast")?"CAST:":"FIELD:")+q.owner()+"."+q.name()+q.desc());return;}
    var sig=new GenericFiniteContextKernel.M(q.owner(),q.name(),q.desc());
    int op=Integer.parseInt(q.kind().substring(5));var exact=GenericFiniteContextKernel.resolve(sig);
    if(exact==null){external.add("CALL:"+sig);return;}
    var impl=GenericFiniteContextKernel.method(exact);
    if(op==Opcodes.INVOKESTATIC||op==Opcodes.INVOKESPECIAL||(impl.access&(Opcodes.ACC_PRIVATE|Opcodes.ACC_FINAL))!=0)queue.add(exact);
    else queue.addAll(GenericFiniteContextKernel.dispatch(sig));
 }
 public static void main(String[] args)throws Exception{
    if(args.length!=4)throw new IllegalArgumentException("source.jar reached.txt context.txt output.json");
    Set<String> ctx=new HashSet<>(Files.readAllLines(Path.of(args[2])));StringJoiner result=new StringJoiner(",\n","[\n","\n]\n"),reject=new StringJoiner(",\n","[\n","\n]\n");
    var external=new TreeSet<String>();var queue=new ArrayDeque<GenericFiniteContextKernel.M>();var seen=new LinkedHashSet<GenericFiniteContextKernel.M>();int seed=0,accepted=0,refused=0;
    try(ZipFile jar=new ZipFile(args[0])){
      for(var en=jar.entries();en.hasMoreElements();){ZipEntry e=en.nextElement();if(!e.getName().endsWith(".class")||e.getName().startsWith("META-INF/"))continue;try(var in=jar.getInputStream(e)){ClassReader cr=new ClassReader(in.readAllBytes());GenericFiniteContextKernel.classes.putIfAbsent(cr.getClassName(),new GenericFiniteContextKernel.C(cr.getClassName(),cr.getSuperName(),List.of(cr.getInterfaces()),cr.getAccess(),jar,e));}}
      for(var c:GenericFiniteContextKernel.classes.values()){if(c.sup()!=null)GenericFiniteContextKernel.children.computeIfAbsent(c.sup(),x->new ArrayList<>()).add(c.name());for(String i:c.itf())GenericFiniteContextKernel.children.computeIfAbsent(i,x->new ArrayList<>()).add(c.name());}
      for(String line:Files.readAllLines(Path.of(args[1]))){int par=line.indexOf('(');if(par<0)continue;int sep=line.lastIndexOf('.',par);if(sep<0)continue;String owner=line.substring(0,sep),name=line.substring(sep+1,par),desc=line.substring(par);Type r=Type.getReturnType(desc);if(r.getSort()!=Type.OBJECT||!ctx.contains(r.getInternalName()))continue;
        try{byte[] b=GenericContextProducer.read(jar,owner),c=GenericContextProducer.read(jar,r.getInternalName());MethodNode m=GenericContextProducer.method(GenericContextProducer.node(b),name,desc);var p=GenericContextProducer.compile(jar,owner,m,r.getInternalName(),b,c);for(var q:p.queries())add(queue,q,external);seed++;}catch(Exception e){/* producer separate refusal ledger */}
      }
      // Discover context-constructor callers from original renderer graph.
      // Seed their scalar/object queries generically (type, requirements, visibility).
      for(String line:Files.readAllLines(Path.of(args[1]))){int par=line.indexOf('(');if(par<0)continue;int sep=line.lastIndexOf('.',par);if(sep<0)continue;
        String owner=line.substring(0,sep),name=line.substring(sep+1,par),desc=line.substring(par);
        try{MethodNode m=GenericContextProducer.method(GenericContextProducer.node(GenericContextProducer.read(jar,owner)),name,desc);boolean invokesContext=false;for(var ins:m.instructions)if(ins instanceof MethodInsnNode c){Type rt=Type.getReturnType(c.desc);if(rt.getSort()==Type.OBJECT&&ctx.contains(rt.getInternalName()))invokesContext=true;}
          if(!invokesContext)continue;
          for(var ins:m.instructions)if(ins instanceof MethodInsnNode c){var rt=Type.getReturnType(c.desc);if(!GenericContextProducer.one(rt)||c.name.startsWith("<")||rt.getSort()==Type.OBJECT&&ctx.contains(rt.getInternalName()))continue;int opcode=c.getOpcode(),n=Type.getArgumentTypes(c.desc).length+(opcode==Opcodes.INVOKESTATIC?0:1);add(queue,new GenericContextProducer.Query("call:"+opcode,c.owner,c.name,c.desc,n,rt.getDescriptor(),-1),external);}
        }catch(Exception ignored){}
      }
      while(!queue.isEmpty()&&seen.size()<512){var m=queue.remove();if(!seen.add(m))continue;try{byte[] b=GenericContextProducer.read(jar,m.owner());MethodNode method=GenericContextProducer.method(GenericContextProducer.node(b),m.name(),m.desc());var p=GenericContextProducer.compile(jar,m.owner(),method,"",b,null);result.add(GenericContextProducer.encode(p,method));accepted++;for(var q:p.queries())add(queue,q,external);}catch(Throwable e){refused++;reject.add("{\"method\":"+j(m.toString())+",\"reason\":"+j(String.valueOf(e.getMessage()))+"}");}}
    }
    Files.writeString(Path.of(args[3]),result.toString());Files.writeString(Path.of(args[3]+".refused.json"),reject.toString());Files.writeString(Path.of(args[3]+".external.txt"),String.join("\n",external)+"\n");
    Files.writeString(Path.of(args[3]+".scope.json"),"{\"producerSeeds\":"+seed+",\"sourceMethodsReached\":"+seen.size()+",\"sourceProgramsAdmitted\":"+accepted+",\"sourceMethodsRefused\":"+refused+",\"externalTypedBoundaries\":"+external.size()+",\"truncated\":"+!queue.isEmpty()+",\"runtimeDispatchWitnessRequired\":true}\n");
    System.out.println("Source callback closure: "+accepted+" admitted, "+refused+" refused, "+external.size()+" unbound external signatures, "+seen.size()+" methods reached, truncated="+!queue.isEmpty());
 }
}
