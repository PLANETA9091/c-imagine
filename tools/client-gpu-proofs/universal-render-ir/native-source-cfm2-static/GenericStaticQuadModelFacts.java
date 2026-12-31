import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import java.util.*;
import java.nio.file.*;
/** Recognize actual source model classes with a native static bucket list
 * getter, no world/state/random-dependent geometry path. Original native
 * extension delegation and runtime class hashes are verified. Final lists
 * remain mutable resources; source generation lifetime must be bound. */
public final class GenericStaticQuadModelFacts{
 static String B="net/minecraft/client/resources/model/BakedModel";
 static String E="net/neoforged/neoforge/client/extensions/IBakedModelExtension";
 static String A="(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/Direction;Lnet/minecraft/util/RandomSource;)Ljava/util/List;";
 static String X="(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/Direction;Lnet/minecraft/util/RandomSource;Lnet/neoforged/neoforge/client/model/data/ModelData;Lnet/minecraft/client/renderer/RenderType;)Ljava/util/List;";
 static String j(String s){return GenericFiniteContextKernel.json(s);}
 static void need(boolean b,String m){if(!b)throw new IllegalArgumentException(m);}
 static byte[] bytes(String c)throws Exception{return GenericNativeMethodIndependence.bytes(c);}
 static ClassNode cl(String c)throws Exception{return GenericContextProducer.node(bytes(c));}
 static String sha(String c)throws Exception{return GenericFiniteContextKernel.sha(bytes(c));}
 static MethodNode method(ClassNode c,String n,String d)throws Exception{return GenericContextProducer.method(c,n,d);}
 static AbstractInsnNode[] ins(MethodNode m){return Arrays.stream(m.instructions.toArray()).filter(i->i.getOpcode()>=0).toArray(AbstractInsnNode[]::new);}
 static boolean ops(AbstractInsnNode[] a,int... x){if(a.length!=x.length)return false;for(int i=0;i<x.length;i++)if(a[i].getOpcode()!=x[i])return false;return true;}
 static boolean v(AbstractInsnNode a,int i){return a instanceof VarInsnNode x&&x.var==i;}
 static boolean has(ClassNode c,String n,String d){return c.methods.stream().anyMatch(x->x.name.equals(n)&&x.desc.equals(d));}
 static AbstractInsnNode firstCode(LabelNode l){AbstractInsnNode n=l;while(n!=null&&n.getOpcode()<0)n=n.getNext();return n;}
 static String compile(String o,String actualHash)throws Exception{
    need(sha(o).equals(actualHash),"actual source runtime model class hash mismatch");
    var c=cl(o);need(c.superName.equals("java/lang/Object")&&c.interfaces.equals(List.of(B))&&!has(c,"getQuads",X),"unqualified original model override/hierarchy");
    var m=method(c,"getQuads",A);var a=ins(m);
    need(ops(a,Opcodes.ALOAD,Opcodes.IFNONNULL,Opcodes.ALOAD,Opcodes.GETFIELD,Opcodes.GOTO,Opcodes.ALOAD,Opcodes.GETFIELD,Opcodes.ALOAD,Opcodes.INVOKEINTERFACE,Opcodes.CHECKCAST,Opcodes.ARETURN)&&v(a[0],2)&&v(a[2],0)&&v(a[5],0)&&v(a[7],2),"source model not static bucket lookup");
    need(firstCode(((JumpInsnNode)a[1]).label)==a[5]&&firstCode(((JumpInsnNode)a[4]).label)==a[10],"original model bucket branch target");
    var all=(FieldInsnNode)a[3];var map=(FieldInsnNode)a[6];var get=(MethodInsnNode)a[8];
    need(all.owner.equals(o)&&map.owner.equals(o)&&all.desc.equals("Ljava/util/List;")&&map.desc.equals("Ljava/util/Map;")&&get.owner.equals("java/util/Map")&&get.name.equals("get")&&get.desc.equals("(Ljava/lang/Object;)Ljava/lang/Object;")&&((TypeInsnNode)a[9]).desc.equals("java/util/List"),"unknown original native list/map getter");
    need((GenericNativeMethodIndependence.field(o,all.name,all.desc).access&Opcodes.ACC_FINAL)!=0&&(GenericNativeMethodIndependence.field(o,map.name,map.desc).access&Opcodes.ACC_FINAL)!=0,"nonfinal native bucket references");
    var bc=cl(B);need(bc.interfaces.contains(E)&&!has(bc,"getQuads",X),"unknown original native BakedModel override");
    var ext=cl(E);var x=ins(method(ext,"getQuads",X));need(ops(x,Opcodes.ALOAD,Opcodes.INVOKEINTERFACE,Opcodes.ALOAD,Opcodes.ALOAD,Opcodes.ALOAD,Opcodes.INVOKEINTERFACE,Opcodes.ARETURN)&&v(x[0],0)&&v(x[2],1)&&v(x[3],2)&&v(x[4],3),"native extended model may compute contextual geometry");
    var self=(MethodInsnNode)x[1];var call=(MethodInsnNode)x[5];
    need(self.owner.equals(E)&&self.desc.equals("()L"+B+";")&&call.owner.equals(B)&&call.name.equals("getQuads")&&call.desc.equals(A),"native extension delegates different operation");
    var si=ins(method(ext,self.name,self.desc));need(ops(si,Opcodes.ALOAD,Opcodes.CHECKCAST,Opcodes.ARETURN)&&v(si[0],0)&&((TypeInsnNode)si[1]).desc.equals(B),"native extension receiver mismatch");
    var md=ins(method(ext,"getModelData","(Lnet/minecraft/world/level/BlockAndTintGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/neoforged/neoforge/client/model/data/ModelData;)Lnet/neoforged/neoforge/client/model/data/ModelData;"));
    need(ops(md,Opcodes.ALOAD,Opcodes.ARETURN)&&v(md[0],4),"original default source model data context changed");
    return "{\"schema\":\"cim.native-static-quad-bucket-proof.v1\",\"sourceRuntimeModelClass\":"+j(o.replace('/','.'))+",\"sourceModelClassSha256\":"+j(actualHash)+",\"sourceBakedModelInterfaceSha256\":"+j(sha(B))+",\"sourceNativeExtensionSha256\":"+j(sha(E))+",\"unculledField\":"+j(o.replace('/','.')+"#"+all.name)+",\"culledField\":"+j(o.replace('/','.')+"#"+map.name)+",\"neutralGeometryDependsOnlyOnBucketAndResource\":true,\"originalSourceWorldAndRandomIgnored\":true,\"originalNativeModelDataIdentity\":true,\"mutableSourceListGenerationBindingRequired\":true,\"perQuadAOSeparateRequired\":true}";
 }
 public static void main(String[] args)throws Exception{
    if(args.length!=2)throw new IllegalArgumentException("source-runtime-models.tsv out.json");
    var p=new StringJoiner(",\n","[\n","\n]\n");var r=new StringJoiner(",\n","[\n","\n]\n");
    for(String line:Files.readAllLines(Path.of(args[0]))){if(line.isBlank())continue;String[] s=line.split("\t");try{p.add(compile(s[0],s[1]));}catch(Throwable x){r.add("{\"sourceModel\":"+j(s[0])+",\"refusal\":"+j(String.valueOf(x.getMessage()))+"}");}}
    Files.writeString(Path.of(args[1]),p.toString());Files.writeString(Path.of(args[1]+".refused.json"),r.toString());System.out.println(p);System.out.println(r);
 }
}
