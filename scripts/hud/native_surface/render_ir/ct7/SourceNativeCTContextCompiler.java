import java.nio.file.*;import java.util.*;import java.util.zip.*;import java.security.*;import java.lang.reflect.Method;import org.objectweb.asm.*;import org.objectweb.asm.tree.*;import com.google.gson.*;
/** Lower common original CTContext neighbor traversal independently of source
 * behavior-specific raw world predicate. Execute original method against an
 * isolated synthetic callback; original code never persisted in deliverable. */
public class SourceNativeCTContextCompiler {
 static final String C="com/simibubi/create/foundation/block/connected/ConnectedTextureBehaviour",DIR="net/minecraft/core/Direction",SIGN=DIR+"$AxisDirection",CTX=C+"$CTContext",REQ=C+"$ContextRequirement",WORLD="net/minecraft/world/level/BlockAndTintGetter",POS="net/minecraft/core/BlockPos",STATE="net/minecraft/world/level/block/state/BlockState";
 static final String PREFIX="SourceNativeCTContextCompiler$";
 static final List<String> F=List.of("up","down","left","right","topLeft","topRight","bottomLeft","bottomRight");
 public static enum Sign {POSITIVE,NEGATIVE}
 public static enum Dir {DOWN(0,-1,0),UP(0,1,0),NORTH(0,0,-1),SOUTH(0,0,1),WEST(-1,0,0),EAST(1,0,0);final int x,y,z;Dir(int a,int b,int c){x=a;y=b;z=c;}public Sign getAxisDirection(){return x+y+z>0?Sign.POSITIVE:Sign.NEGATIVE;}public Dir getOpposite(){return values()[ordinal()^1];}int dot(Dir other){return x*other.x+y*other.y+z*other.z;}}
 public static class Ctx{public boolean up,down,left,right,topLeft,topRight,bottomLeft,bottomRight;}
 public static class Req{public boolean up,down,left,right,topLeft,topRight,bottomLeft,bottomRight;}
 static int index(int x,int y){return x==0?(y==1?0:1):y==0?(x==-1?2:3):y==1?(x==-1?4:5):(x==-1?6:7);}
 static final int[] DX={0,0,-1,1,-1,1,-1,1},DY={1,-1,0,0,1,1,-1,-1};static final int[] GATE={0,0,0,0,5,9,6,10};
 public static class Probe{Dir inputR,inputU,face;boolean mirrorH,mirrorV;int raw;long coordinateChecks=0,calls=0;boolean verifyOffsets;
  public Dir getRightDirection(Object w,Object p,Object s,Dir d){return inputR;}public Dir getUpDirection(Object w,Object p,Object s,Dir d){return inputU;}
  public boolean reverseUVsHorizontally(Object s,Dir d){return mirrorH;}public boolean reverseUVsVertically(Object s,Dir d){return mirrorV;}
  public boolean testConnection(Object w,Object p,Object s,Dir f,Dir r,Dir u,int x,int y){
   int i=index(x*(mirrorH?-1:1),y*(mirrorV?-1:1));calls++;
   if(verifyOffsets){Dir er=face.getAxisDirection()==Sign.POSITIVE?inputR.getOpposite():inputR,eu=inputU;if(face==Dir.DOWN){er=er.getOpposite();eu=eu.getOpposite();}
    if(f!=face||r!=er||u!=eu||x!=DX[i]*(mirrorH?-1:1)||y!=DY[i]*(mirrorV?-1:1))throw new AssertionError("source direction/orientation position");coordinateChecks++;}
   return (raw&(1<<i))!=0;}
 }
 static String map(String n){return switch(n){case C->PREFIX+"Probe";case DIR->PREFIX+"Dir";case SIGN->PREFIX+"Sign";case CTX->PREFIX+"Ctx";case REQ->PREFIX+"Req";case WORLD,POS,STATE->"java/lang/Object";default->n;};}
 static String desc(String s){for(String n:List.of(SIGN,DIR,CTX,REQ,C,WORLD,POS,STATE))s=s.replace("L"+n+";","L"+map(n)+";");return s;}
 static boolean field(String owner,String name,String d){if((owner.equals(CTX)||owner.equals(REQ))&&d.equals("Z")&&F.contains(name))return true;if(owner.equals(DIR)&&name.equals("DOWN")&&d.equals("L"+DIR+";"))return true;return owner.equals(SIGN)&&name.equals("POSITIVE")&&d.equals("L"+SIGN+";");}
 static boolean call(String owner,String n){if(owner.equals(DIR))return n.equals("getOpposite")||n.equals("getAxisDirection");if(owner.equals(CTX))return n.equals("<init>");return owner.equals(C)&&Set.of("getRightDirection","getUpDirection","reverseUVsHorizontally","reverseUVsVertically","testConnection").contains(n);}
 static int expected(int req,int raw){int o=req&raw&15;for(int i=4;i<8;i++)if((req&(1<<i))!=0&&(o&GATE[i])==GATE[i]&&(raw&(1<<i))!=0)o|=1<<i;return o;}
 static int mask(Ctx c){return (c.up?1:0)|(c.down?2:0)|(c.left?4:0)|(c.right?8:0)|(c.topLeft?16:0)|(c.topRight?32:0)|(c.bottomLeft?64:0)|(c.bottomRight?128:0);}
 static Req req(int m){Req r=new Req();r.up=(m&1)!=0;r.down=(m&2)!=0;r.left=(m&4)!=0;r.right=(m&8)!=0;r.topLeft=(m&16)!=0;r.topRight=(m&32)!=0;r.bottomLeft=(m&64)!=0;r.bottomRight=(m&128)!=0;return r;}
 static class Loader extends ClassLoader{Class<?> load(byte[] b){return defineClass("IsolatedNativeCTContext",b,0,b.length);}}
 public static void main(String[] args)throws Exception{byte[] bytes;try(var z=new ZipFile(args[0])){bytes=z.getInputStream(z.getEntry(C+".class")).readAllBytes();}ClassReader in=new ClassReader(bytes);var out=new ClassWriter(ClassWriter.COMPUTE_FRAMES|ClassWriter.COMPUTE_MAXS);out.visit(Opcodes.V21,Opcodes.ACC_PUBLIC|Opcodes.ACC_SUPER,"IsolatedNativeCTContext",null,"java/lang/Object",null);int[] n={0};var operations=new TreeSet<String>();
 in.accept(new ClassVisitor(Opcodes.ASM9){@Override public MethodVisitor visitMethod(int a,String name,String d,String sig,String[] exc){if(!name.equals("buildContext"))return null;n[0]++;String target="(L"+PREFIX+"Probe;"+desc(d).substring(1);MethodVisitor targetV=out.visitMethod(Opcodes.ACC_PUBLIC|Opcodes.ACC_STATIC,"eval",target,null,null);return new MethodVisitor(Opcodes.ASM9,targetV){
  public void visitFieldInsn(int op,String owner,String name,String d){if(!field(owner,name,d))throw new AssertionError("unknown source field "+owner+"."+name);operations.add(owner+"."+name);super.visitFieldInsn(op,map(owner),name,desc(d));}
  public void visitMethodInsn(int op,String owner,String name,String d,boolean iface){if(!call(owner,name))throw new AssertionError("unknown source call "+owner+"."+name);operations.add(owner+"."+name);super.visitMethodInsn(op,map(owner),name,desc(d),false);}
  public void visitTypeInsn(int op,String type){if(op!=Opcodes.NEW||!type.equals(CTX))throw new AssertionError("source allocation");super.visitTypeInsn(op,map(type));}
  public void visitInvokeDynamicInsn(String n,String d,Handle h,Object...o){throw new AssertionError("source dynamic call");}
  public void visitLocalVariable(String n,String d,String sig,Label s,Label e,int i){}
 };}},ClassReader.SKIP_DEBUG|ClassReader.SKIP_FRAMES);
 out.visitEnd();if(n[0]!=1)throw new AssertionError("source context overload");Method m=new Loader().load(out.toByteArray()).getMethod("eval",Probe.class,Object.class,Object.class,Object.class,Dir.class,Req.class);
 Probe p=new Probe();p.inputR=Dir.EAST;p.inputU=Dir.NORTH;p.face=Dir.UP;long exact=0;for(int req=0;req<256;req++)for(int raw=0;raw<256;raw++){p.raw=raw;var x=(Ctx)m.invoke(null,p,null,null,null,p.face,req(req));if(mask(x)!=expected(req,raw))throw new AssertionError("source gate mismatch");exact++;}
 p.verifyOffsets=true;p.raw=255;long transforms=0;for(Dir f:Dir.values())for(Dir r:Dir.values())for(Dir u:Dir.values())if(f.dot(r)==0&&f.dot(u)==0&&r.dot(u)==0)for(int mirrors=0;mirrors<4;mirrors++){p.face=f;p.inputR=r;p.inputU=u;p.mirrorH=(mirrors&1)!=0;p.mirrorV=(mirrors&2)!=0;var x=(Ctx)m.invoke(null,p,null,null,null,p.face,req(255));if(mask(x)!=255)throw new AssertionError("source orientation");transforms++;}
 var proof=new LinkedHashMap<String,Object>();proof.put("sourceOriginalContextBehaviorClassSHA256",HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)));proof.put("sourceOriginalExactFiniteRequirementConnectionControls",exact);proof.put("sourceOriginalExactOrientationMirrorControls",transforms);proof.put("sourceOriginalExactNativeCallbackCoordinateControls",p.coordinateChecks);proof.put("sourceOriginalSyntheticCallbackInvocations",p.calls);proof.put("sourceOriginalContextFields",F);proof.put("sourceOriginalMethodsAndFieldBoundaries",operations);proof.put("sourceCurrentWorldCalls",0);proof.put("sourceGraphicsCalls",0);Files.writeString(Path.of(args[1]),new GsonBuilder().setPrettyPrinting().create().toJson(proof));System.out.println(exact+" exact source gate cases, "+transforms+" source orientation cases, "+p.coordinateChecks+" original callback offsets");}
}
