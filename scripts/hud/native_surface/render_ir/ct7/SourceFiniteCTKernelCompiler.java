import java.nio.file.*;import java.util.*;import java.util.zip.*;import java.security.*;import java.lang.reflect.Method;import org.objectweb.asm.*;import org.objectweb.asm.tree.*;import org.objectweb.asm.tree.analysis.*;import com.google.gson.*;
/** Executes only verified original finite pure CT texture-index bytecode in
 * isolated synthetic Java method. No actual source class initialization, world
 * logic or rendering. Original instructions not saved in deliverables. */
public final class SourceFiniteCTKernelCompiler {
 static final String BASE="com/simibubi/create/foundation/block/connected/AllCTTypes",CTX="com/simibubi/create/foundation/block/connected/ConnectedTextureBehaviour$CTContext";
 static final String[] F={"up","down","left","right","topLeft","topRight","bottomLeft","bottomRight"};
 public static class Ctx{public boolean up,down,left,right,topLeft,topRight,bottomLeft,bottomRight;}
 static class Loader extends ClassLoader{Class<?> load(String n,byte[] b){return defineClass(n,b,0,b.length);}}
 static String sha(byte[] b)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}
 static int num(AbstractInsnNode x){int op=x.getOpcode();if(op>=Opcodes.ICONST_M1&&op<=Opcodes.ICONST_5)return op-Opcodes.ICONST_0;if(x instanceof IntInsnNode i&&(op==Opcodes.BIPUSH||op==Opcodes.SIPUSH))return i.operand;if(x instanceof LdcInsnNode l&&l.cst instanceof Integer i)return i;throw new IllegalStateException("unknown original literal");}
 static AbstractInsnNode one(SourceValue v){if(v.insns.size()!=1)throw new IllegalStateException("ambiguous original enum arg");return v.insns.iterator().next();}
 static ClassNode node(ZipFile z,String n)throws Exception{var c=new ClassNode();new ClassReader(z.getInputStream(z.getEntry(n+".class")).readAllBytes()).accept(c,ClassReader.SKIP_DEBUG|ClassReader.SKIP_FRAMES);return c;}
 static String cname(ClassNode c){return c.name.replace('/','.');}
 static Map<String,Map<String,Object>> enumTypes(ZipFile z)throws Exception{
 ClassNode c=node(z,BASE);MethodNode m=c.methods.stream().filter(x->x.name.equals("<clinit>")).findFirst().orElseThrow();var f=new Analyzer<SourceValue>(new SourceInterpreter()).analyze(c.name,m);var out=new LinkedHashMap<String,Map<String,Object>>();
 for(var x:m.instructions)if(x instanceof MethodInsnNode t&&t.name.equals("<init>")&&t.owner.startsWith(BASE+"$")&&t.desc.startsWith("(Ljava/lang/String;II")){var fr=f[m.instructions.indexOf(x)];int n=Type.getArgumentTypes(t.desc).length,base=fr.getStackSize()-n;var name=one(fr.getStack(base));if(!(name instanceof LdcInsnNode l&&l.cst instanceof String text))throw new IllegalStateException("source type name");int ord=num(one(fr.getStack(base+1))),size=num(one(fr.getStack(base+2)));if(ord<0||size<=0||size>64)throw new IllegalStateException("source type values");out.put(t.owner,Map.of("sourceEnumConstant",text,"sourceOriginalEnumOrdinal",ord,"sourceOriginalSheetSize",size));}
 return out;}
 static Map<String,Object> compile(ZipFile z,String name,Map<String,Object> info)throws Exception{
 byte[] bytes=z.getInputStream(z.getEntry(name+".class")).readAllBytes();ClassNode c=node(z,name);String n="IsolatedNativeCTKernel"+info.get("sourceOriginalEnumOrdinal");ClassWriter writer=new ClassWriter(ClassWriter.COMPUTE_FRAMES|ClassWriter.COMPUTE_MAXS);writer.visit(Opcodes.V21,Opcodes.ACC_PUBLIC|Opcodes.ACC_SUPER,n,null,"java/lang/Object",null);var fields=new HashSet<String>();
 for(FieldNode f:c.fields){if((f.access&(Opcodes.ACC_STATIC|Opcodes.ACC_FINAL))!=(Opcodes.ACC_STATIC|Opcodes.ACC_FINAL)||!f.desc.equals("[[I"))throw new IllegalStateException("source unknown finite table field "+f.name);fields.add(f.name);writer.visitField(Opcodes.ACC_STATIC|Opcodes.ACC_FINAL,f.name,f.desc,null,null).visitEnd();}
 int methods=0,tableInit=0;var reads=new TreeSet<String>();
 for(MethodNode m:c.methods){boolean init=m.name.equals("<clinit>"),eval=m.name.equals("getTextureIndex");if(!init&&!eval)continue;if(init)tableInit++;else{methods++;if(!m.desc.equals("(L"+CTX+";)I"))throw new IllegalStateException("source CT method signature");}
  MethodVisitor v=writer.visitMethod(Opcodes.ACC_PUBLIC|Opcodes.ACC_STATIC,init?"<clinit>":"eval",init?"()V":"(Ljava/lang/Object;LSourceFiniteCTKernelCompiler$Ctx;)I",null,null);
  m.accept(new MethodVisitor(Opcodes.ASM9,v){
   public void visitFieldInsn(int op,String owner,String field,String desc){
    if(!init&&op==Opcodes.GETFIELD&&owner.equals(CTX)&&desc.equals("Z")&&Arrays.asList(F).contains(field)){reads.add(field);super.visitFieldInsn(op,"SourceFiniteCTKernelCompiler$Ctx",field,desc);}
    else if(owner.equals(name)&&fields.contains(field)&&desc.equals("[[I")&&((init&&op==Opcodes.PUTSTATIC)||(!init&&op==Opcodes.GETSTATIC))){super.visitFieldInsn(op,n,field,desc);}
    else throw new IllegalStateException("source nonfinite field access");
   }
   public void visitMethodInsn(int op,String o,String m,String d,boolean i){throw new IllegalStateException("source nonfinite method call "+o+"."+m);}
   public void visitInvokeDynamicInsn(String n,String d,Handle h,Object...args){throw new IllegalStateException("source nonfinite dynamic call");}
   public void visitTypeInsn(int op,String typ){if(!init||op!=Opcodes.ANEWARRAY||!typ.equals("[I"))throw new IllegalStateException("noninteger original allocation");super.visitTypeInsn(op,typ);}
   public void visitIntInsn(int op,int v){if(op==Opcodes.NEWARRAY&&(!init||v!=Opcodes.T_INT))throw new IllegalStateException("noninteger original allocation");super.visitIntInsn(op,v);}
   public void visitLdcInsn(Object c){if(!(c instanceof Integer))throw new IllegalStateException("noninteger literal");super.visitLdcInsn(c);}
   public void visitInsn(int op){if(init&&!Set.of(Opcodes.ICONST_M1,Opcodes.ICONST_0,Opcodes.ICONST_1,Opcodes.ICONST_2,Opcodes.ICONST_3,Opcodes.ICONST_4,Opcodes.ICONST_5,Opcodes.DUP,Opcodes.IASTORE,Opcodes.AASTORE,Opcodes.RETURN).contains(op))throw new IllegalStateException("nonfinite original initializer "+op);super.visitInsn(op);}
   public void visitJumpInsn(int op,Label l){if(init)throw new IllegalStateException("source table init branch");super.visitJumpInsn(op,l);}
   public void visitLocalVariable(String name,String desc,String s,Label a,Label b,int i){}
  });}
 if(methods!=1||tableInit>1||(!fields.isEmpty()&&tableInit!=1)||reads.isEmpty())throw new IllegalStateException("source operation extent");writer.visitEnd();Method fn=new Loader().load(n,writer.toByteArray()).getMethod("eval",Object.class,Ctx.class);var lut=new ArrayList<Integer>();var valid=new TreeSet<Integer>();int size=(int)info.get("sourceOriginalSheetSize");for(int mask=0;mask<256;mask++){Ctx ctx=new Ctx();for(int bit=0;bit<8;bit++)Ctx.class.getField(F[bit]).setBoolean(ctx,(mask&(1<<bit))!=0);int x=(int)fn.invoke(null,new Object(),ctx);if(x<0||x>=size*size)throw new IllegalStateException("source type out of grid "+x);lut.add(x);valid.add(x);}var r=new LinkedHashMap<String,Object>(info);r.put("sourceClass",cname(c));r.put("sourceClassSHA256",sha(bytes));r.put("sourceOriginalCTContextFields",reads);r.put("sourceOriginalIntegerTableInitValidated",tableInit==1);r.put("sourceExactTextureIndexLUT256",lut);r.put("sourceExactValidTextureIndices",valid);return r;}
 public static void main(String[] args)throws Exception{try(var z=new ZipFile(args[0])){var types=enumTypes(z);var result=new ArrayList<Map<String,Object>>();for(var a:types.entrySet())result.add(compile(z,a.getKey(),a.getValue()));result.sort(Comparator.comparingInt(r->(int)r.get("sourceOriginalEnumOrdinal")));var out=new LinkedHashMap<String,Object>();out.put("sourceOriginalEnumClassSHA256",sha(z.getInputStream(z.getEntry(BASE+".class")).readAllBytes()));out.put("sourceOriginalFiniteTypeCount",result.size());out.put("sourceOriginalContextMaskFields",F);out.put("sourceExactOriginalFiniteKernelCases",result.size()*256);out.put("sourceOriginalTypes",result);out.put("sourceWorldCalls",0);out.put("sourceGraphicsCalls",0);Files.writeString(Path.of(args[1]),new GsonBuilder().setPrettyPrinting().create().toJson(out));System.out.println("original source finite CT types "+result.size()+" ×256 exact source cases");}}
}
