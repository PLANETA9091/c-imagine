package dev.cim.hud;

import dev.cim.f2v.discovery.GuiSpriteBytecodeScanner.Sprite;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Recover real shared texture-sheet enum sprites from their actual constructor
 * fields and render method. This pattern deliberately rejects arbitrary
 * settings enums: there must be a static ResourceLocation used in a real
 * texture call and exactly four instance fields wired into its rectangle.
 * No class/mod or texture filename whitelist.
 */
final class SharedSheetSprites {
    private static final String RESOURCE="Lnet/minecraft/resources/ResourceLocation;";
    private SharedSheetSprites(){}
    static Map<String,Sprite> scan(Map<String,byte[]> classes,Set<String> directOwners,List<String> modIds){
        Map<String,Sprite> result=new HashMap<>();
        if(modIds.size()!=1)return result;
        String namespace=modIds.getFirst();
        for(String owner:directOwners){
            byte[] data=classes.get(owner);if(data==null)continue;
            try{
                ClassReader reader=new ClassReader(data);
                if((reader.getAccess()&Opcodes.ACC_ENUM)==0)continue;
                ClassNode cn=new ClassNode();reader.accept(cn,ClassReader.SKIP_DEBUG|ClassReader.SKIP_FRAMES);
                scanClass(cn,namespace,result);
            }catch(RuntimeException malformed){/* no sprite proof; prior diagnostics remain */}
        }
        return result;
    }
    private record Render(String textureField,List<String> rectFields) {}
    private record Constructor(String desc,int[] fieldSlots) {}
    private static void scanClass(ClassNode c,String namespace,Map<String,Sprite> out){
        Render render=render(c);
        if(render==null)return;
        MethodNode clinit=method(c,"<clinit>","()V");
        if(clinit==null)return;
        String texture=texture(c,clinit,render.textureField,namespace);
        if(texture==null)return;
        Constructor full=constructor(c,render.rectFields);
        if(full==null)return;
        for(AbstractInsnNode ins:clinit.instructions){
            if(!(ins instanceof MethodInsnNode call)||call.getOpcode()!=Opcodes.INVOKESPECIAL||
                    !call.owner.equals(c.name)||!call.name.equals("<init>"))continue;
            AbstractInsnNode next=next(call);
            if(!(next instanceof FieldInsnNode store)||store.getOpcode()!=Opcodes.PUTSTATIC||
                    !store.owner.equals(c.name)||!store.desc.equals("L"+c.name+";"))continue;
            Type[] args=Type.getArgumentTypes(call.desc);
            if(args.length<2||!args[0].getDescriptor().equals("Ljava/lang/String;")||args[1].getSort()!=Type.INT)continue;
            Map<Integer,Integer> locals=enumInts(call,args);
            if(locals==null)continue;
            int[] rect=resolve(c,call.desc,locals,full);
            if(rect==null||rect[0]<0||rect[1]<0||rect[2]<1||rect[3]<1||rect[2]>2048||rect[3]>2048)continue;
            Sprite s=new Sprite();s.owner=c.name;s.field=store.name;s.texture=texture;
            s.u=rect[0];s.v=rect[1];s.width=rect[2];s.height=rect[3];
            out.put(s.owner+"."+s.field,s);
        }
    }
    private static Render render(ClassNode c){
        for(MethodNode m:c.methods){
            if(m.name.startsWith("<"))continue;
            for(AbstractInsnNode i:m.instructions){
                if(!(i instanceof MethodInsnNode rectangle)||!rectangle.desc.matches("\\(IIII\\)L[^;]+;"))continue;
                List<String> ordered=new ArrayList<>(4);
                AbstractInsnNode at=prev(i);
                boolean good=true;
                for(int n=0;n<4;n++){
                    if(!(at instanceof FieldInsnNode f)||f.getOpcode()!=Opcodes.GETFIELD||
                            !f.owner.equals(c.name)||!f.desc.equals("I")){good=false;break;}
                    ordered.addFirst(f.name);
                    at=prev(at);
                    if(!(at instanceof VarInsnNode v)||v.getOpcode()!=Opcodes.ALOAD||v.var!=0){good=false;break;}
                    at=prev(at);
                }
                if(!good||Set.copyOf(ordered).size()!=4||!(at instanceof MethodInsnNode tex)||
                        !Type.getReturnType(tex.desc).getDescriptor().equals("L"+rectangle.owner+";"))continue;
                Type[] a=Type.getArgumentTypes(tex.desc);
                if(a.length!=3||!a[0].getDescriptor().equals(RESOURCE)||a[1].getSort()!=Type.INT||a[2].getSort()!=Type.INT)continue;
                AbstractInsnNode h=prev(tex),w=prev(h),f=prev(w);
                if(integer(h)==null||integer(w)==null||!(f instanceof FieldInsnNode sheet)||
                        sheet.getOpcode()!=Opcodes.GETSTATIC||!sheet.owner.equals(c.name)||!sheet.desc.equals(RESOURCE))continue;
                return new Render(sheet.name,ordered);
            }
        }
        return null;
    }
    private static String texture(ClassNode c,MethodNode clinit,String name,String namespace){
        for(AbstractInsnNode i:clinit.instructions){
            if(!(i instanceof FieldInsnNode field)||field.getOpcode()!=Opcodes.PUTSTATIC||!field.owner.equals(c.name)||
                    !field.name.equals(name)||!field.desc.equals(RESOURCE))continue;
            AbstractInsnNode p=prev(i);
            if(!(p instanceof MethodInsnNode call)||!Type.getReturnType(call.desc).getDescriptor().equals(RESOURCE))continue;
            Type[] args=Type.getArgumentTypes(call.desc);
            if(args.length!=1||!args[0].getDescriptor().equals("Ljava/lang/String;"))continue;
            if(prev(p) instanceof LdcInsnNode ldc&&ldc.cst instanceof String path&&path.endsWith(".png")&&
                    (path.startsWith("textures/")||path.startsWith("gui/"))){
                return namespace+":"+path;
            }
        }
        return null;
    }
    private static Constructor constructor(ClassNode c,List<String> fields){
        for(MethodNode m:c.methods){
            if(!m.name.equals("<init>"))continue;
            Map<String,Integer> slots=new HashMap<>();
            for(AbstractInsnNode i:m.instructions){
                if(i instanceof FieldInsnNode f&&f.getOpcode()==Opcodes.PUTFIELD&&f.owner.equals(c.name)&&f.desc.equals("I")&&
                        fields.contains(f.name)&&prev(i) instanceof VarInsnNode v&&v.getOpcode()==Opcodes.ILOAD&&
                        prev(v) instanceof VarInsnNode self&&self.getOpcode()==Opcodes.ALOAD&&self.var==0)
                    slots.put(f.name,v.var);
            }
            if(slots.size()==4){
                int[] ordered=fields.stream().mapToInt(slots::get).toArray();
                return new Constructor(m.desc,ordered);
            }
        }
        return null;
    }
    private static Map<Integer,Integer> enumInts(MethodInsnNode call,Type[] args){
        Map<Integer,Integer> out=new HashMap<>();
        AbstractInsnNode at=prev(call);
        for(int i=args.length-1;i>=1;i--){
            if(args[i].getSort()!=Type.INT)return null;
            Integer value=integer(at);if(value==null)return null;
            out.put(i+1,value);at=prev(at);
        }
        if(!(at instanceof LdcInsnNode ldc)||!(ldc.cst instanceof String))return null;
        return out;
    }
    private static int[] resolve(ClassNode c,String desc,Map<Integer,Integer> values,Constructor full){
        if(!desc.equals(full.desc)){
            MethodNode delegation=method(c,"<init>",desc);
            if(delegation==null)return null;
            Map<Integer,Integer> mapped=null;
            for(AbstractInsnNode i:delegation.instructions){
                if(!(i instanceof MethodInsnNode call)||call.getOpcode()!=Opcodes.INVOKESPECIAL||
                        !call.owner.equals(c.name)||!call.name.equals("<init>")||!call.desc.equals(full.desc))continue;
                Type[] args=Type.getArgumentTypes(call.desc);
                mapped=new HashMap<>();AbstractInsnNode at=prev(i);
                for(int j=args.length-1;j>=1;j--){
                    if(args[j].getSort()!=Type.INT)return null;
                    Integer value=at instanceof VarInsnNode v&&v.getOpcode()==Opcodes.ILOAD?values.get(v.var):integer(at);
                    if(value==null)return null;
                    mapped.put(j+1,value);at=prev(at);
                }
                break;
            }
            if(mapped==null)return null;
            values=mapped;
        }
        int[] out=new int[4];
        for(int i=0;i<4;i++){Integer v=values.get(full.fieldSlots[i]);if(v==null)return null;out[i]=v;}
        return out;
    }
    private static MethodNode method(ClassNode n,String name,String desc){
        for(MethodNode m:n.methods)if(m.name.equals(name)&&m.desc.equals(desc))return m;return null;
    }
    private static AbstractInsnNode prev(AbstractInsnNode n){
        if(n==null)return null;do{n=n.getPrevious();}while(n!=null&&n.getOpcode()<0);return n;
    }
    private static AbstractInsnNode next(AbstractInsnNode n){
        if(n==null)return null;do{n=n.getNext();}while(n!=null&&n.getOpcode()<0);return n;
    }
    private static Integer integer(AbstractInsnNode n){
        if(n==null)return null;int op=n.getOpcode();
        if(op>=Opcodes.ICONST_M1&&op<=Opcodes.ICONST_5)return op-Opcodes.ICONST_0;
        if(n instanceof IntInsnNode i&&(op==Opcodes.BIPUSH||op==Opcodes.SIPUSH))return i.operand;
        if(n instanceof LdcInsnNode l&&l.cst instanceof Integer v)return v;
        return null;
    }
}
