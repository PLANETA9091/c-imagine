import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.*;
import java.util.*;
import java.nio.file.*;
/** Recognize actual source affine integer tile shift method pairs from
 * installed native method bytecode + actual original enum runtime identity.
 * Source source shader operation whitelist is semantic, no mod names.
 */
public class GenericUvTileFacts {
 static String j(String s){return GenericFiniteContextKernel.json(s);}
 static void need(boolean b,String m){if(!b)throw new IllegalArgumentException(m);}
 static List<AbstractInsnNode> code(MethodNode m){return Arrays.stream(m.instructions.toArray()).filter(x->x.getOpcode()>=0).toList();}
 static int[] ops(MethodNode m){return code(m).stream().mapToInt(AbstractInsnNode::getOpcode).toArray();}
 static boolean same(int[] a,int...b){return Arrays.equals(a,b);}
 static int literal(AbstractInsnNode x){int op=x.getOpcode();if(op>=Opcodes.ICONST_M1&&op<=Opcodes.ICONST_5)return op-Opcodes.ICONST_0;if(x instanceof IntInsnNode i&&(op==Opcodes.BIPUSH||op==Opcodes.SIPUSH))return i.operand;if(x instanceof LdcInsnNode l&&l.cst instanceof Integer i)return i;throw new IllegalArgumentException("source constructor arg not literal");}
 static String declaring(String owner,String name,String desc)throws Exception{for(String x=owner;x!=null;x=GenericNativeMethodIndependence.cl(x).superName)for(var m:GenericNativeMethodIndependence.cl(x).methods)if(m.name.equals(name)&&m.desc.equals(desc))return x;throw new IllegalArgumentException("missing source method "+owner+"."+name+desc);}
 static MethodNode method(String owner,String name,String desc)throws Exception{return GenericNativeMethodIndependence.method(new GenericNativeMethodIndependence.M(declaring(owner,name,desc),name,desc));}
 static String sha(String owner)throws Exception{return GenericFiniteContextKernel.sha(GenericNativeMethodIndependence.bytes(owner));}
 record Shift(String axis,String name,MethodInsnNode sheet,MethodInsnNode unpack,MethodInsnNode pack){}
 static Shift classify(MethodNode m)throws Exception{
    if(!m.desc.equals("(FI)F"))return null;
    var c=code(m);int[] a=ops(m);need(a.length==22,"unexpected source UV shift code length");
    need(same(a,Opcodes.ILOAD,Opcodes.ALOAD,Opcodes.GETFIELD,Opcodes.INVOKEINTERFACE,a[4],Opcodes.I2F,Opcodes.FSTORE,Opcodes.ALOAD,Opcodes.INVOKEVIRTUAL,Opcodes.ALOAD,Opcodes.INVOKEVIRTUAL,Opcodes.FLOAD,Opcodes.INVOKESTATIC,Opcodes.FLOAD,Opcodes.FADD,Opcodes.ALOAD,Opcodes.GETFIELD,Opcodes.INVOKEINTERFACE,Opcodes.I2F,Opcodes.FDIV,Opcodes.INVOKEVIRTUAL,Opcodes.FRETURN)&&(a[4]==Opcodes.IREM||a[4]==Opcodes.IDIV),"unexpected source UV shift operations");
    MethodInsnNode sheet=(MethodInsnNode)c.get(3),sheet2=(MethodInsnNode)c.get(17),pack=(MethodInsnNode)c.get(20),unpack=(MethodInsnNode)c.get(12);
    need(sheet.owner.equals(sheet2.owner)&&sheet.name.equals(sheet2.name)&&sheet.desc.equals("()I")&&sheet2.desc.equals("()I"),"source grid getter mismatch");
    need(pack.owner.equals("net/minecraft/client/renderer/texture/TextureAtlasSprite")&&pack.desc.equals("(F)F")&&(pack.name.equals("getU")||pack.name.equals("getV")),"unsupported native sprite axis");
    String axis=pack.name.equals("getU")?"u":"v";need(axis.equals("u")?(a[4]==Opcodes.IREM):(a[4]==Opcodes.IDIV),"source tile axis mismatch");
    need(unpack.desc.equals("(Lnet/minecraft/client/renderer/texture/TextureAtlasSprite;F)F"),"source unpack signature");
    var u=method(unpack.owner,unpack.name,unpack.desc);need(same(ops(u),Opcodes.ALOAD,Opcodes.INVOKEVIRTUAL,Opcodes.ALOAD,Opcodes.INVOKEVIRTUAL,Opcodes.FSUB,Opcodes.FSTORE,Opcodes.FLOAD,Opcodes.ALOAD,Opcodes.INVOKEVIRTUAL,Opcodes.FSUB,Opcodes.FLOAD,Opcodes.FDIV,Opcodes.FRETURN),"source normalize operation mismatch");
    var q=method(pack.owner,pack.name,pack.desc);need(same(ops(q),Opcodes.ALOAD,Opcodes.GETFIELD,Opcodes.ALOAD,Opcodes.GETFIELD,Opcodes.FSUB,Opcodes.FSTORE,Opcodes.ALOAD,Opcodes.GETFIELD,Opcodes.FLOAD,Opcodes.FLOAD,Opcodes.FMUL,Opcodes.FADD,Opcodes.FRETURN),"source target lerp operation mismatch");
    return new Shift(axis,m.name,sheet,unpack,pack);
 }
 public static void main(String[] args)throws Exception{
    if(args.length!=7)throw new IllegalArgumentException("shiftRuntimeClass shiftSHA enumOwner enumConstant enumRuntimeClass enumSHA out.json");
    String shift=args[0],en=args[2],constant=args[3],type=args[4];need(sha(shift).equals(args[1])&&sha(type).equals(args[5]),"actual runtime resource source SHA mismatch");
    Shift u=null,v=null;for(var m:GenericNativeMethodIndependence.cl(shift).methods){Shift x=classify(m);if(x==null)continue;if(x.axis.equals("u"))u=x;else v=x;}
    need(u!=null&&v!=null&&u.sheet.name.equals(v.sheet.name)&&u.sheet.desc.equals(v.sheet.desc),"missing actual paired source shift operations");
    var getter=method(en,u.sheet.name,u.sheet.desc);var g=code(getter);need(same(ops(getter),Opcodes.ALOAD,Opcodes.GETFIELD,Opcodes.IRETURN)&&g.get(1) instanceof FieldInsnNode,"source grid getter not direct immutable field");
    FieldInsnNode field=(FieldInsnNode)g.get(1);need(field.desc.equals("I")&&(GenericNativeMethodIndependence.field(field.owner,field.name,field.desc).access&Opcodes.ACC_FINAL)!=0,"source grid field not final");
    MethodNode ctor=null;int argIndex=-1;
    for(var m:GenericNativeMethodIndependence.cl(en).methods)if(m.name.equals("<init>")){var c=code(m);for(int i=1;i<c.size();i++)if(c.get(i) instanceof FieldInsnNode f&&f.getOpcode()==Opcodes.PUTFIELD&&f.owner.equals(field.owner)&&f.name.equals(field.name)&&c.get(i-1) instanceof VarInsnNode x&&x.getOpcode()==Opcodes.ILOAD){
      if(ctor!=null)throw new IllegalArgumentException("ambiguous enum sheet constructor field");ctor=m;int slot=1;Type[] ts=Type.getArgumentTypes(m.desc);for(int k=0;k<ts.length;k++){if(slot==x.var&&ts[k].getSort()==Type.INT)argIndex=k;slot+=ts[k].getSize();}
    }}
    need(ctor!=null&&argIndex>=0,"unknown source enum sheet constructor argument");
    // Actual runtime enum subtype constructor must forward all exact args to
    // source parent constructor. No hidden arithmetic/mutation.
    MethodNode sub=method(type,"<init>",ctor.desc);var subops=code(sub);need(subops.size()==Type.getArgumentTypes(ctor.desc).length+3,"unexpected enum forwarding");
    int locals=0;for(int i=0;i<subops.size()-2;i++){need(subops.get(i) instanceof VarInsnNode v0&&v0.var==locals,"nonidentity enum ctor forwarding");locals++;}
    need(subops.get(subops.size()-2) instanceof MethodInsnNode f&&f.getOpcode()==Opcodes.INVOKESPECIAL&&f.owner.equals(en)&&f.desc.equals(ctor.desc)&&subops.getLast().getOpcode()==Opcodes.RETURN,"enum ctor forwarding target");
    MethodNode init=method(en,"<clinit>","()V");Frame<SourceValue>[] frames=new Analyzer<SourceValue>(new SourceInterpreter()).analyze(en,init);int size=-1;
    for(var x:init.instructions)if(x instanceof MethodInsnNode c&&c.getOpcode()==Opcodes.INVOKESPECIAL&&c.owner.equals(type)&&c.name.equals("<init>")&&c.desc.equals(ctor.desc)){
       AbstractInsnNode n=x.getNext();while(n!=null&&n.getOpcode()<0)n=n.getNext();
       if(!(n instanceof FieldInsnNode put)||put.getOpcode()!=Opcodes.PUTSTATIC||!put.owner.equals(en)||!put.name.equals(constant))continue;
       Frame<SourceValue> frame=frames[init.instructions.indexOf(x)];SourceValue arg=frame.getStack(frame.getStackSize()-Type.getArgumentTypes(c.desc).length+argIndex);need(arg.insns.size()==1,"ambiguous source enum grid literal");size=literal(arg.insns.iterator().next());
    }
    need(size>0&&size<=64,"unknown actual source enum sheet size");
    String j="{\"schema\":\"cim.native-source-uv-tile-method-proof.v1\",\"sourceShiftClass\":"+j(shift)+",\"sourceShiftClassSha256\":"+j(sha(shift))+",\"sourceTypeRuntimeClass\":"+j(type)+",\"sourceTypeRuntimeClassSha256\":"+j(sha(type))+",\"sourceEnumOwner\":"+j(en)+",\"sourceEnumOwnerSha256\":"+j(sha(en))+",\"sourceEnumConstant\":"+j(constant)+",\"sheetSize\":"+size+",\"sourceNormalizeClassSha256\":"+j(sha(declaring(u.unpack.owner,u.unpack.name,u.unpack.desc)))+",\"sourceNativeAtlasSpriteClassSha256\":"+j(sha(u.pack.owner))+",\"axisU\":\"remainder\",\"axisV\":\"quotient\",\"operation\":\"native-f32-normalize-plus-tile-divide-grid-native-f32-target-lerp\"}";
    Files.writeString(Path.of(args[6]),j+"\n");System.out.println(j);
 }
}
