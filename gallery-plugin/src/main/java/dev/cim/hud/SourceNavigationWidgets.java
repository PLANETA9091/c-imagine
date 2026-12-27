package dev.cim.hud;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import java.util.*;

/** One declarative source-family widget contract. Proves that an actual
 * registered screen constructor calls a source TabButton helper; the
 * helper's actual lambda leads to a packet factory and sendToServer.
 * No opener/block ID table or synthesized server action. */
final class SourceNavigationWidgets {
    private static final String ICON="appeng/client/gui/Icon";
    private static final String CONTAINER="appeng/client/gui/WidgetContainer";
    private static final String TAB="appeng/client/gui/widgets/TabButton";
    private static final String SUB="appeng/client/gui/implementations/AESubScreen";
    private static final String MENU="Lnet/minecraft/world/inventory/MenuType;";
    private static final String SEND="net/neoforged/neoforge/network/PacketDistributor";
    private final Map<String,byte[]> classes;
    private final Map<String,ClassNode> cache=new HashMap<>();
    private SourceNavigationWidgets(Map<String,byte[]> classes){this.classes=classes;}
    static JsonArray scan(String screen,Map<String,byte[]> classes){
        return new SourceNavigationWidgets(classes).screen(screen);
    }
    private ClassNode node(String owner){
        if(cache.containsKey(owner))return cache.get(owner);
        if(!classes.containsKey(owner))return null;
        try{ClassNode n=new ClassNode();new ClassReader(classes.get(owner)).accept(n,ClassReader.SKIP_DEBUG|ClassReader.SKIP_FRAMES);cache.put(owner,n);return n;}
        catch(RuntimeException invalid){return null;}
    }
    private MethodNode method(String owner,String name,String desc){
        ClassNode n=node(owner);if(n==null)return null;
        for(var m:n.methods)if(m.name.equals(name)&&m.desc.equals(desc))return m;return null;
    }
    private record Ref(String owner,String name,String desc){}
    private record Factory(Ref call,String arg){}
    private JsonArray screen(String owner){
        JsonArray out=new JsonArray();Set<String> seen=new HashSet<>(),keys=new HashSet<>();
        for(String c=owner;c!=null&&seen.add(c);){
            ClassNode n=node(c);if(n==null)break;
            for(var m:n.methods)if(m.name.equals("<init>"))for(var i:m.instructions)if(i instanceof MethodInsnNode call){
                // Source-family API contracts, not concrete menu classes.
                String key=null;
                Ref helper=null;
                if(call.owner.equals(CONTAINER)&&call.name.equals("addOpenPriorityButton")&&call.desc.equals("()V")){
                    helper=new Ref(call.owner,call.name,call.desc);
                }else if(call.owner.equals(SUB)&&call.name.equals("addBackButton")){
                    // The key is the literal directly feeding the actual helper
                    // (menu, key, widgets). Do not infer it from style names.
                    var field=previous(i);var ownerLoad=previous(field);var literal=previous(ownerLoad);
                    if(!(field instanceof FieldInsnNode f)||!f.desc.equals("L"+CONTAINER+";")||
                       !(literal instanceof LdcInsnNode l)||!(l.cst instanceof String text))continue;
                    key=text;
                    helper=new Ref(call.owner,call.name,
                        "(Lappeng/menu/ISubMenu;Ljava/lang/String;L"+CONTAINER+";Lnet/minecraft/network/chat/Component;)V");
                }
                if(helper==null)continue;
                JsonObject widget=helper(helper,key);
                if(widget!=null&&keys.add(widget.get("key").getAsString()))out.add(widget);
            }
            c=n.superName;
        }
        return out;
    }
    private JsonObject helper(Ref ref,String key){
        MethodNode m=method(ref.owner,ref.name,ref.desc);if(m==null)return null;
        String icon=null;Ref callback=null;boolean tab=false,add=false;
        for(var i:m.instructions){
            if(key==null&&i instanceof LdcInsnNode l&&l.cst instanceof String s)key=s;
            if(i instanceof FieldInsnNode f&&f.getOpcode()==Opcodes.GETSTATIC&&f.owner.equals(ICON))
                icon=f.owner+"."+f.name;
            if(i instanceof InvokeDynamicInsnNode d&&d.desc.endsWith("Lnet/minecraft/client/gui/components/Button$OnPress;")){
                for(Object b:d.bsmArgs)if(b instanceof Handle h&&h.getOwner().equals(ref.owner))
                    callback=new Ref(h.getOwner(),h.getName(),h.getDesc());
            }
            if(i instanceof MethodInsnNode c){
                if(c.owner.equals(TAB)&&c.name.equals("<init>")&&c.desc.startsWith("(L"+ICON+";"))tab=true;
                if(c.owner.equals(CONTAINER)&&c.name.equals("add")&&c.desc.equals("(Ljava/lang/String;Lnet/minecraft/client/gui/components/AbstractWidget;)V"))add=true;
            }
        }
        if(key==null||icon==null||callback==null||!tab||!add)return null;
        Factory factory=callback(callback,new HashSet<>(),0);if(factory==null)return null;
        JsonObject o=new JsonObject();o.addProperty("key",key);o.addProperty("icon",icon);
        o.addProperty("widgetClass",TAB);o.addProperty("payloadClass",factory.call.owner);
        o.addProperty("factory",factory.call.name+":"+factory.call.desc);
        JsonArray args=new JsonArray();if(factory.arg!=null)args.add(factory.arg);o.add("args",args);
        o.addProperty("provenCallback",callback.owner+"."+callback.name);
        return o;
    }
    private Factory callback(Ref ref,Set<Ref> seen,int depth){
        if(depth>4||!seen.add(ref))return null;
        MethodNode m=method(ref.owner,ref.name,ref.desc);if(m==null)return null;
        boolean sends=false;Factory made=null;
        for(var i:m.instructions)if(i instanceof MethodInsnNode c){
            if(c.owner.equals(SEND)&&c.name.equals("sendToServer")&&c.desc.contains("CustomPacketPayload;"))sends=true;
            if(c.getOpcode()==Opcodes.INVOKESTATIC&&Type.getReturnType(c.desc).getSort()==Type.OBJECT&&
                    Type.getReturnType(c.desc).getInternalName().equals(c.owner)){
                var args=Type.getArgumentTypes(c.desc);
                String arg=null;
                if(args.length==1&&args[0].getDescriptor().equals(MENU)){
                    var prev=previous(i);if(!(prev instanceof FieldInsnNode f)||f.getOpcode()!=Opcodes.GETSTATIC||!f.desc.equals(MENU))continue;
                    arg="static:"+f.owner+"."+f.name;
                }else if(args.length!=0)continue;
                if(method(c.owner,c.name,c.desc)==null)continue;
                made=new Factory(new Ref(c.owner,c.name,c.desc),arg);
            }
        }
        if(sends&&made!=null)return made;
        // Exact helper in same class, for the lambda -> source method path.
        for(var i:m.instructions)if(i instanceof MethodInsnNode c&&c.owner.equals(ref.owner)&&!c.name.equals("<init>")){
            Factory next=callback(new Ref(c.owner,c.name,c.desc),seen,depth+1);
            if(next!=null)return next;
        }
        return null;
    }
    private static AbstractInsnNode previous(AbstractInsnNode i){
        if(i==null)return null;do{i=i.getPrevious();}while(i!=null&&i.getOpcode()<0);return i;
    }
}
