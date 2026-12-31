import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import java.util.*;
import java.util.zip.*;
import java.nio.file.*;
/** Certify all stateless original-source LambdaMetafactory sites for a host
 * class + functional interface only when every compatible implementation is
 * the same constant Boolean and same typed parameter signature. Runtime
 * hidden lambda nest-host/no-instance-fields/interface witness still needed.
 * No arbitrary source class initialization, source method execution or
 * world-dependent lookup. */
public class GenericStatelessLambdaFacts {
 record Key(String host,String iface,String method,String erased){}
 record Site(String owner,String name,String desc,Integer value,String typed){}
 static String j(String s){return GenericFiniteContextKernel.json(s);}
 static Site inspect(ZipFile jar,InvokeDynamicInsnNode x){
    if(!x.bsm.getOwner().equals("java/lang/invoke/LambdaMetafactory")||!x.bsm.getName().equals("metafactory")||x.bsmArgs.length!=3||!(x.bsmArgs[1] instanceof Handle h)||!(x.bsmArgs[2] instanceof Type t))return new Site("?","?","?",null,"?");
    try{
       if(h.getTag()!=Opcodes.H_INVOKESTATIC||Type.getReturnType(h.getDesc()).getSort()!=Type.BOOLEAN)return new Site(h.getOwner(),h.getName(),h.getDesc(),null,t.getDescriptor());
       byte[] bytes=GenericContextProducer.read(jar,h.getOwner());MethodNode m=GenericContextProducer.method(GenericContextProducer.node(bytes),h.getName(),h.getDesc());var a=Arrays.stream(m.instructions.toArray()).filter(i->i.getOpcode()>=0).toArray(AbstractInsnNode[]::new);
       Integer val=null;if((m.access&Opcodes.ACC_STATIC)!=0&&m.tryCatchBlocks.isEmpty()&&a.length==2&&(a[0].getOpcode()==Opcodes.ICONST_0||a[0].getOpcode()==Opcodes.ICONST_1)&&a[1].getOpcode()==Opcodes.IRETURN)val=a[0].getOpcode()-Opcodes.ICONST_0;
       return new Site(h.getOwner(),h.getName(),h.getDesc(),val,t.getDescriptor());
    }catch(Exception e){return new Site(h.getOwner(),h.getName(),h.getDesc(),null,t.getDescriptor());}
 }
 public static void main(String[] args)throws Exception{
    if(args.length!=3)throw new IllegalArgumentException("source.jar external-query-boundaries.txt out.json");
    var interfaces=new HashSet<String>();for(String l:Files.readAllLines(Path.of(args[1])))if(l.startsWith("CALL:")){int p=l.indexOf('(');if(p<0)continue;int i=l.lastIndexOf('.',p);if(i<0)continue;interfaces.add(l.substring(5,i));}
    var groups=new TreeMap<String,List<Site>>();var keys=new HashMap<String,Key>();var hashes=new HashMap<String,String>();int hosts=0;
    try(ZipFile jar=new ZipFile(args[0])){
      for(var en=jar.entries();en.hasMoreElements();){ZipEntry e=en.nextElement();if(!e.getName().endsWith(".class")||e.getName().startsWith("META-INF/"))continue;byte[] b;try(var in=jar.getInputStream(e)){b=in.readAllBytes();}ClassNode c=GenericContextProducer.node(b);boolean hit=false;
       for(MethodNode m:c.methods)for(var ins:m.instructions)if(ins instanceof InvokeDynamicInsnNode x){var rt=Type.getReturnType(x.desc);if(rt.getSort()!=Type.OBJECT||!interfaces.contains(rt.getInternalName())||Type.getArgumentTypes(x.desc).length!=0)continue;
         String erased=x.bsmArgs.length>0&&x.bsmArgs[0] instanceof Type t?t.getDescriptor():"?";Key k=new Key(c.name,rt.getInternalName(),x.name,erased);String id=k.toString();keys.put(id,k);groups.computeIfAbsent(id,q->new ArrayList<>()).add(inspect(jar,x));hit=true;
       }
       if(hit){hosts++;hashes.put(c.name,GenericFiniteContextKernel.sha(b));}
      }
    }
    StringJoiner out=new StringJoiner(",\n","[\n","\n]\n"),refused=new StringJoiner(",\n","[\n","\n]\n");int ok=0,bad=0;
    for(var en:groups.entrySet()){Key k=keys.get(en.getKey());var v=en.getValue();Site first=v.getFirst();boolean good=first.value!=null&&v.stream().allMatch(s->Objects.equals(s.value,first.value)&&s.typed.equals(first.typed));
      String prefix="{\"sourceHost\":"+j(k.host)+",\"sourceHostClassSha256\":"+j(hashes.get(k.host))+",\"functionalInterface\":"+j(k.iface)+",\"method\":"+j(k.method)+",\"erasedDescriptor\":"+j(k.erased)+",\"candidateSiteCount\":"+v.size();
      if(good){ok++;out.add(prefix+",\"typedDescriptor\":"+j(first.typed)+",\"constantBoolean\":"+first.value+",\"requiresActualHiddenNestHostAndNoCaptureWitness\":true}");}
      else{bad++;refused.add(prefix+",\"reason\":\"not all candidate sites are the same constant Boolean with same type\"}");}
    }
    Files.writeString(Path.of(args[2]),out.toString());Files.writeString(Path.of(args[2]+".refused.json"),refused.toString());
    System.out.println("Source stateless lambda host groups: "+ok+" exact constants, "+bad+" refused, "+hosts+" source hosts.");
 }
}
