import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import java.util.*;
import java.nio.file.*;
/** Exact original source full-face visibility lane certificates. Resolve
 * native external-face hiding on actual observed block runtime classes,
 * source occlusion delegation, and original caller's hidden-face branch.
 * Unmatched custom behavior is refused; no per-mod condition.
 */
public final class GenericNativeVisibilityFacts {
 static String j(String s){return GenericFiniteContextKernel.json(s);}
 static final String HIDE_DESC="(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/Direction;)Z";
 static MethodNode find(ClassNode c,String name,String desc){for(var m:c.methods)if(m.name.equals(name)&&m.desc.equals(desc))return m;return null;}
 record Resolved(String owner,MethodNode method){}
 static Resolved resolve(String owner,String name,String desc)throws Exception{
    var chain=new ArrayList<ClassNode>();for(String c=owner;c!=null;c=GenericNativeMethodIndependence.cl(c).superName)chain.add(GenericNativeMethodIndependence.cl(c));
    for(var c:chain){var m=find(c,name,desc);if(m!=null&&(m.access&Opcodes.ACC_ABSTRACT)==0)return new Resolved(c.name,m);}
    // Exact interface default ambiguity refuses, no guessing extension.
    var q=new ArrayDeque<String>();for(var c:chain)q.addAll(c.interfaces);var seen=new HashSet<String>();var defaults=new ArrayList<Resolved>();
    while(!q.isEmpty()){String s=q.remove();if(!seen.add(s))continue;ClassNode c=GenericNativeMethodIndependence.cl(s);q.addAll(c.interfaces);var m=find(c,name,desc);if(m!=null&&(m.access&Opcodes.ACC_ABSTRACT)==0)defaults.add(new Resolved(c.name,m));}
    if(defaults.size()!=1)throw new IllegalArgumentException("unresolved/multiple native interface defaults");
    return defaults.getFirst();
 }
 static boolean exactFalse(MethodNode x){
    var a=Arrays.stream(x.instructions.toArray()).filter(i->i.getOpcode()>=0).toArray(AbstractInsnNode[]::new);
    return a.length==2&&a[0].getOpcode()==Opcodes.ICONST_0&&a[1].getOpcode()==Opcodes.IRETURN;
 }
 static boolean forwardingShape(MethodNode x){
    var a=Arrays.stream(x.instructions.toArray()).filter(i->i.getOpcode()>=0).toArray(AbstractInsnNode[]::new);
    if(a.length!=5||a[4].getOpcode()!=Opcodes.ARETURN)return false;
    for(int i=0;i<3;i++)if(!(a[i] instanceof VarInsnNode v)||v.getOpcode()!=Opcodes.ALOAD||v.var!=i+1)return false;
    return a[3] instanceof MethodInsnNode m&&m.getOpcode()==Opcodes.INVOKEVIRTUAL&&m.owner.equals("net/minecraft/world/level/block/state/BlockState")&&m.name.equals("getShape")&&m.desc.equals("(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/phys/shapes/VoxelShape;");
 }
 static AbstractInsnNode next(AbstractInsnNode a){for(var x=a.getNext();x!=null;x=x.getNext())if(x.getOpcode()>=0)return x;return null;}
 static String callerGate(String owner,String name,String desc,String producerOwner,String producerName,String producerDesc)throws Exception{
    var m=GenericNativeMethodIndependence.method(new GenericNativeMethodIndependence.M(owner,name,desc));MethodInsnNode visibility=null,resourceOverride=null,producer=null;TypeInsnNode typeGate=null;
    for(var a:m.instructions)if(a instanceof MethodInsnNode c){
      if(c.owner.equals(producerOwner)&&c.name.equals(producerName)&&c.desc.equals(producerDesc))producer=c;
      if(c.owner.equals("net/minecraft/world/level/block/Block")&&c.name.equals("shouldRenderFace")&&c.desc.equals("(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;Lnet/minecraft/core/BlockPos;)Z")){if(visibility!=null)throw new IllegalArgumentException("ambiguous native visibility call");visibility=c;}
    }
    if(visibility==null||producer==null||!(next(visibility) instanceof JumpInsnNode vg)||vg.getOpcode()!=Opcodes.IFNE)throw new IllegalArgumentException("source native visibility gate shape differs");
    for(var a:m.instructions){
       if(m.instructions.indexOf(a)>=m.instructions.indexOf(visibility))break;
       if(a instanceof MethodInsnNode c&&Type.getReturnType(c.desc).getSort()==Type.BOOLEAN&&next(c) instanceof JumpInsnNode b&&b.getOpcode()==Opcodes.IFNE&&b.label==vg.label){if(resourceOverride!=null)throw new IllegalArgumentException("ambiguous source visibility override");resourceOverride=c;}
    }
    if(resourceOverride==null)throw new IllegalArgumentException("source visibility override not found");
    for(var a=visibility.getNext();a!=vg.label&&a!=null;a=a.getNext())if(a instanceof TypeInsnNode t&&t.getOpcode()==Opcodes.INSTANCEOF){if(typeGate!=null)throw new IllegalArgumentException("multiple hidden branch type gates");typeGate=t;}
    if(typeGate==null||!(next(typeGate) instanceof JumpInsnNode skip)||skip.getOpcode()!=Opcodes.IFEQ||m.instructions.indexOf(skip.label)<=m.instructions.indexOf(producer)||m.instructions.indexOf(vg.label)>=m.instructions.indexOf(producer))throw new IllegalArgumentException("unqualified source hidden branch type gate");
    return "{\"sourceCaller\":"+j(owner+"."+name+desc)+",\"sourceCallerClassSha256\":"+j(GenericFiniteContextKernel.sha(GenericNativeMethodIndependence.bytes(owner)))+",\"resourceVisibilityOverrideCall\":"+j(resourceOverride.owner+"."+resourceOverride.name+resourceOverride.desc)+",\"resourceVisibilityOverrideOpcode\":"+resourceOverride.getOpcode()+",\"sourceHiddenRecoveryType\":"+j(typeGate.desc)+",\"nonSubtypeGateControlProven\":true,\"exactNativeVisibilityCall\":true,\"sourceTypeSelectionNonNullStillRequired\":true}";
 }
 public static void main(String[] args)throws Exception{
    if(args.length!=3)throw new IllegalArgumentException("actual-state-callbacks.tsv caller-gate.tsv output.json");var r=new StringJoiner(",\n","[\n","\n]\n");
    for(String line:Files.readAllLines(Path.of(args[0]))){if(line.isBlank())continue;String[] a=line.split("\t");int id=Integer.parseInt(a[0]);String runtime=a[1],sha=a[2],occlOwner=a[3],occSha=a[4],occDesc=a[5];
      boolean rootMatch=sha.equals(GenericFiniteContextKernel.sha(GenericNativeMethodIndependence.bytes(runtime)));
      boolean hide=false,occ=false;String hideOwner="",hideSha="",why="";
      try{if(!rootMatch)throw new IllegalArgumentException("actual runtime block class resource SHA discrepancy");var h=resolve(runtime,"hidesNeighborFace",HIDE_DESC);hide=exactFalse(h.method);hideOwner=h.owner;hideSha=GenericFiniteContextKernel.sha(GenericNativeMethodIndependence.bytes(h.owner));if(!hide)why="native external face hiding override";
         if(!occSha.equals(GenericFiniteContextKernel.sha(GenericNativeMethodIndependence.bytes(occlOwner))))throw new IllegalArgumentException("actual source occlusion declaring class SHA mismatch");
         occ=forwardingShape(GenericNativeMethodIndependence.method(new GenericNativeMethodIndependence.M(occlOwner,"getOcclusionShape",occDesc)));
      }catch(Exception e){why=e.getMessage();}
      r.add("{\"nativeStateId\":"+id+",\"runtimeBlockClass\":"+j(runtime)+",\"runtimeBlockClassSha256\":"+j(sha)+",\"nativeExternalFaceHideExactFalse\":"+hide+",\"externalHideOwner\":"+j(hideOwner)+",\"externalHideOwnerSha256\":"+j(hideSha)+",\"nativeOcclusionDelegatesShapeExact\":"+occ+",\"refusal\":"+j(why)+"}");
    }
    String[] c=Files.readString(Path.of(args[1])).strip().split("\t");String gate=callerGate(c[0],c[1],c[2],c[3],c[4],c[5]);
    Files.writeString(Path.of(args[2]),"{\"sourceVisibilityGate\":"+gate+",\"actualStateCallbackFacts\":"+r+"}\n");System.out.println(gate);
 }
}
