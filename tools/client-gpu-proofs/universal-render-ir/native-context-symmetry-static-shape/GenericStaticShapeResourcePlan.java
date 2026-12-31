import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import java.util.*;
import java.nio.file.*;
/** Discover a strict, source-defined constant geometric resource chain from
 * an actual original occlusion callback. No mod names and no game launch.
 * This only verifies a construction expression, never freezes a mutable
 * generation resource table without a separate live identity witness. */
public final class GenericStaticShapeResourcePlan {
 static final String V="Lnet/minecraft/world/phys/shapes/VoxelShape;";
 static String j(String s){return GenericFiniteContextKernel.json(s);}
 static void need(boolean b,String why){if(!b)throw new IllegalArgumentException(why);}
 static byte[] bytes(String o)throws Exception{return GenericNativeMethodIndependence.bytes(o);}
 static ClassNode cl(String o)throws Exception{return GenericContextProducer.node(bytes(o));}
 static MethodNode method(String o,String n,String d)throws Exception{return GenericContextProducer.method(cl(o),n,d);}
 static AbstractInsnNode[] ins(MethodNode m){return Arrays.stream(m.instructions.toArray()).filter(i->i.getOpcode()>=0).toArray(AbstractInsnNode[]::new);}
 static boolean ops(AbstractInsnNode[] a,int... x){if(a.length!=x.length)return false;for(int i=0;i<x.length;i++)if(a[i].getOpcode()!=x[i])return false;return true;}
 static boolean fieldFinal(FieldInsnNode f)throws Exception{var fn=GenericNativeMethodIndependence.field(f.owner,f.name,f.desc);return (fn.access&(Opcodes.ACC_FINAL|Opcodes.ACC_STATIC))==(Opcodes.ACC_FINAL|Opcodes.ACC_STATIC);}
 static boolean fldEq(FieldInsnNode a,FieldInsnNode b){return a.owner.equals(b.owner)&&a.name.equals(b.name)&&a.desc.equals(b.desc);}
 static boolean var(AbstractInsnNode a,int i){return a instanceof VarInsnNode v&&v.var==i;}
 static boolean enumConstant(FieldInsnNode f)throws Exception{return fieldFinal(f)&&(cl(f.owner).access&Opcodes.ACC_ENUM)!=0&&f.desc.equals("L"+f.owner+";");}
 static String sha(String o)throws Exception{return GenericFiniteContextKernel.sha(bytes(o));}
 static String field(FieldInsnNode f)throws Exception{return "{\"owner\":"+j(f.owner)+",\"name\":"+j(f.name)+",\"descriptor\":"+j(f.desc)+",\"sourceClassSha256\":"+j(sha(f.owner))+"}";}
 static String methodInfo(String o,String n,String d)throws Exception{return "{\"owner\":"+j(o)+",\"name\":"+j(n)+",\"descriptor\":"+j(d)+",\"sourceClassSha256\":"+j(sha(o))+"}";}
 static String methodInfo(MethodInsnNode m)throws Exception{return methodInfo(m.owner,m.name,m.desc);}
 static String handle(Handle h)throws Exception{return methodInfo(h.getOwner(),h.getName(),h.getDesc());}
 static boolean dLoad6(AbstractInsnNode[] a){for(int i=0;i<6;i++)if(a[i].getOpcode()!=Opcodes.DLOAD||!var(a[i],i*2))return false;return true;}
 static double dconst(AbstractInsnNode a){if(a.getOpcode()==Opcodes.DCONST_0)return 0;if(a.getOpcode()==Opcodes.DCONST_1)return 1;if(a instanceof LdcInsnNode d&&d.cst instanceof Double value&&Double.isFinite(value))return value;throw new IllegalArgumentException("nonconstant original resource shape input");}
 static String compile(String owner,String name,String desc,String hash)throws Exception{
    need(sha(owner).equals(hash),"actual source callback class SHA mismatch");
    var a=ins(method(owner,name,desc));
    need(Type.getReturnType(desc).getDescriptor().equals(V)&&ops(a,Opcodes.GETSTATIC,Opcodes.GETSTATIC,Opcodes.INVOKEVIRTUAL,Opcodes.ARETURN),"not constant source shape resource lookup");
    var root=(FieldInsnNode)a[0];var arg=(FieldInsnNode)a[1];var lookup=(MethodInsnNode)a[2];
    need(fieldFinal(root)&&enumConstant(arg)&&root.desc.equals("L"+lookup.owner+";")&&lookup.desc.equals("("+arg.desc+")"+V),"unqualified static resource or getter signature");
    var get=ins(method(lookup.owner,lookup.name,lookup.desc));
    need(ops(get,Opcodes.ALOAD,Opcodes.GETFIELD,Opcodes.ALOAD,Opcodes.INVOKESTATIC,Opcodes.INVOKEINTERFACE,Opcodes.CHECKCAST,Opcodes.ARETURN)&&var(get[0],0)&&var(get[2],1),"unknown original shape map getter path");
    var map=(FieldInsnNode)get[1];var conversion=(MethodInsnNode)get[3];var mg=(MethodInsnNode)get[4];
    var mp=GenericNativeMethodIndependence.field(map.owner,map.name,map.desc);
    need((mp.access&Opcodes.ACC_FINAL)!=0&&map.desc.equals("Ljava/util/Map;")&&mg.owner.equals("java/util/Map")&&mg.name.equals("get")&&mg.desc.equals("(Ljava/lang/Object;)Ljava/lang/Object;")&&((TypeInsnNode)get[5]).desc.equals(Type.getType(V).getInternalName()),"unknown map operation");
    var cv=ins(method(conversion.owner,conversion.name,conversion.desc));
    need(ops(cv,Opcodes.GETSTATIC,Opcodes.ALOAD,Opcodes.INVOKESTATIC,Opcodes.ARETURN)&&var(cv[1],0)&&enumConstant((FieldInsnNode)cv[0]),"unknown original enum conversion");
    var cv0=(FieldInsnNode)cv[0];var cvm=(MethodInsnNode)cv[2];
    need(cvm.owner.equals("net/minecraft/core/Direction")&&cvm.desc.equals("("+cv0.desc+arg.desc+")Lnet/minecraft/core/Direction;"),"unknown native enum primitive");
    // Unique original static initializer write; locate exact six doubles
    // and builder chain immediately defining THIS field, no guessed mod name.
    var init=ins(method(root.owner,"<clinit>","()V"));int found=-1;
    for(int i=0;i<init.length;i++)if(init[i].getOpcode()==Opcodes.PUTSTATIC&&fldEq(root,(FieldInsnNode)init[i])){need(found<0,"multiple static source writes");found=i;}
    need(found>=8,"missing static source initializer expression");double[] literal=new double[6];for(int i=0;i<6;i++)literal[i]=dconst(init[found-8+i]);
    need(init[found-2] instanceof MethodInsnNode&&init[found-1] instanceof MethodInsnNode,"unknown builder source initializer");
    var boxBuilder=(MethodInsnNode)init[found-2];var build=(MethodInsnNode)init[found-1];
    String B="L"+build.owner+";";
    need(boxBuilder.getOpcode()==Opcodes.INVOKESTATIC&&boxBuilder.desc.equals("(DDDDDD)"+B)&&build.getOpcode()==Opcodes.INVOKEVIRTUAL&&build.desc.equals("()"+root.desc),"unknown builder initializer signature");
    var bb=ins(method(boxBuilder.owner,boxBuilder.name,boxBuilder.desc));
    need(bb.length==9&&dLoad6(bb)&&bb[6].getOpcode()==Opcodes.INVOKESTATIC&&bb[7].getOpcode()==Opcodes.INVOKESTATIC&&bb[8].getOpcode()==Opcodes.ARETURN,"unknown source box builder");
    var cuboid=(MethodInsnNode)bb[6];var construct=(MethodInsnNode)bb[7];
    need(cuboid.desc.equals("(DDDDDD)"+V)&&construct.desc.equals("("+V+")"+B),"builder box operation descriptors");
    var cub=ins(method(cuboid.owner,cuboid.name,cuboid.desc));
    need(cub.length==8&&dLoad6(cub)&&cub[6].getOpcode()==Opcodes.INVOKESTATIC&&cub[7].getOpcode()==Opcodes.ARETURN,"unknown native box source");
    var blockBox=(MethodInsnNode)cub[6];
    need(blockBox.owner.equals("net/minecraft/world/level/block/Block")&&blockBox.desc.equals("(DDDDDD)"+V),"unknown original native block box helper");
    var box=ins(method(blockBox.owner,blockBox.name,blockBox.desc));
    need(box.length==20&&box[18] instanceof MethodInsnNode&&box[19].getOpcode()==Opcodes.ARETURN,"unknown native box normalization");
    double den=dconst(box[1]);need(den>0,"invalid source box denominator");
    for(int i=0;i<6;i++)need(box[i*3].getOpcode()==Opcodes.DLOAD&&var(box[i*3],2*i)&&Double.doubleToRawLongBits(dconst(box[i*3+1]))==Double.doubleToRawLongBits(den)&&box[i*3+2].getOpcode()==Opcodes.DDIV,"unknown source box denominator arithmetic");
    var nativeBox=(MethodInsnNode)box[18];need(nativeBox.owner.equals("net/minecraft/world/phys/shapes/Shapes")&&nativeBox.desc.equals("(DDDDDD)"+V),"unknown native box factory");
    var co=ins(method(construct.owner,construct.name,construct.desc));
    need(ops(co,Opcodes.NEW,Opcodes.DUP,Opcodes.ALOAD,Opcodes.INVOKESPECIAL,Opcodes.ARETURN)&&((TypeInsnNode)co[0]).desc.equals(build.owner)&&var(co[2],0),"unknown builder construction");
    var ctor=(MethodInsnNode)co[3];need(ctor.owner.equals(build.owner)&&ctor.name.equals("<init>")&&ctor.desc.equals("("+V+")V"),"unknown source ctor");
    var ci=ins(method(ctor.owner,ctor.name,ctor.desc));
    need(ops(ci,Opcodes.ALOAD,Opcodes.INVOKESPECIAL,Opcodes.ALOAD,Opcodes.ALOAD,Opcodes.PUTFIELD,Opcodes.RETURN)&&var(ci[0],0)&&var(ci[2],0)&&var(ci[3],1),"unknown source builder shape state");
    var superCtor=(MethodInsnNode)ci[1];var stored=(FieldInsnNode)ci[4];need(superCtor.owner.equals("java/lang/Object")&&superCtor.name.equals("<init>")&&superCtor.desc.equals("()V")&&stored.desc.equals(V),"unknown source builder state");
    var bu=ins(method(build.owner,build.name,build.desc));
    need(ops(bu,Opcodes.ALOAD,Opcodes.INVOKEDYNAMIC,Opcodes.GETSTATIC,Opcodes.INVOKEVIRTUAL,Opcodes.ARETURN)&&var(bu[0],0),"unknown source builder dispatch");
    var ld=(InvokeDynamicInsnNode)bu[1];var base=(FieldInsnNode)bu[2];var apply=(MethodInsnNode)bu[3];
    need(ld.bsm.getOwner().equals("java/lang/invoke/LambdaMetafactory")&&ld.bsm.getName().equals("metafactory")&&ld.desc.equals("()Ljava/util/function/BiFunction;")&&ld.bsmArgs.length==3&&ld.bsmArgs[1] instanceof Handle&&enumConstant(base),"unknown source factory lambda");
    var factory=(Handle)ld.bsmArgs[1];need(factory.getTag()==Opcodes.H_INVOKESTATIC&&factory.getDesc().equals("("+V+base.desc+")"+root.desc),"unknown original shape factory handle");
    var ap=ins(method(apply.owner,apply.name,apply.desc));
    need(ops(ap,Opcodes.ALOAD,Opcodes.ALOAD,Opcodes.GETFIELD,Opcodes.ALOAD,Opcodes.INVOKEINTERFACE,Opcodes.CHECKCAST,Opcodes.ARETURN)&&var(ap[0],1)&&var(ap[1],0)&&var(ap[3],2)&&fldEq(stored,(FieldInsnNode)ap[2]),"unknown source function application");
    var apm=(MethodInsnNode)ap[4];
    need(apm.owner.equals("java/util/function/BiFunction")&&apm.name.equals("apply")&&apm.desc.equals("(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;")&&((TypeInsnNode)ap[5]).desc.equals(Type.getType(root.desc).getInternalName()),"unknown source shape lambda result");
    int reads=0;for(int i=found+1;i<init.length;i++)if(init[i].getOpcode()==Opcodes.GETSTATIC&&fldEq(root,(FieldInsnNode)init[i]))reads++;
    boolean writable=false;for(var m:cl(map.owner).methods)if(!m.name.equals("<init>"))for(var op:ins(m))if(op instanceof MethodInsnNode c&&c.owner.equals("java/util/Map")&&Set.of("put","remove","clear","compute","replace","putAll","merge").contains(c.name))writable=true;
    return "{\"schema\":\"cim.native-constant-shape-resource-plan.v1\",\"sourceCallback\":"+methodInfo(owner,name,desc)+",\"sourceStaticResource\":"+field(root)+",\"sourceLookupArgument\":"+field(arg)+",\"sourceLookup\":"+methodInfo(lookup)+",\"sourceBackingMap\":"+field(map)+",\"sourceKeyConversion\":"+methodInfo(conversion)+",\"sourceKeyNativePrimitive\":"+methodInfo(cvm)+",\"sourceKeySign\":"+field(cv0)+",\"sourceInitializer\":"+methodInfo(root.owner,"<clinit>","()V")+",\"initializerUniqueStaticWrite\":true,\"initializerLaterReferences\":"+reads+",\"sourceBoxBuilder\":"+methodInfo(boxBuilder)+",\"sourceCuboid\":"+methodInfo(cuboid)+",\"sourceBlockBox\":"+methodInfo(blockBox)+",\"sourceNativeBoxFactory\":"+methodInfo(nativeBox)+",\"sourceBuilderCtor\":"+methodInfo(ctor)+",\"sourceBuilderDispatch\":"+methodInfo(build)+",\"sourceBuilderApply\":"+methodInfo(apply)+",\"sourceResourceFactory\":"+handle(factory)+",\"sourceFactoryArgument\":"+field(base)+",\"boxRawDoubleBits\":"+Arrays.toString(Arrays.stream(literal).mapToLong(Double::doubleToRawLongBits).toArray())+",\"boxDivisorRawDoubleBits\":"+Double.doubleToRawLongBits(den)+",\"sourceResourceMapWritable\":"+writable+",\"sourceGenerationRuntimeSnapshotRequired\":true,\"sourceResourceSessionInvarianceProven\":false}";
 }
 public static void main(String[] args)throws Exception{
    if(args.length!=2)throw new IllegalArgumentException("actual-methods.tsv out.json");
    var a=new StringJoiner(",\n","[\n","\n]\n");var b=new StringJoiner(",\n","[\n","\n]\n");
    for(String line:Files.readAllLines(Path.of(args[0]))){if(line.isBlank())continue;String[] s=line.split("\t");try{a.add(compile(s[0],s[1],s[2],s[3]));}catch(Throwable ex){b.add("{\"method\":"+j(line)+",\"reason\":"+j(String.valueOf(ex.getMessage()))+"}");}}
    Files.writeString(Path.of(args[1]),a.toString());Files.writeString(Path.of(args[1]+".refused.json"),b.toString());System.out.println(a);System.out.println(b);
 }
}
