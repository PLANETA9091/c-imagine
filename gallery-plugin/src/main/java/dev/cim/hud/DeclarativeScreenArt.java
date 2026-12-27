package dev.cim.hud;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.cim.f2v.discovery.GuiSpriteBytecodeScanner.Sprite;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** Source-declared screen layouts, not fabricated runtime menus.
 * Supports a discovered JSON screen schema with relative includes, native
 * background texture/source rect, named slots, text, palette, images and
 * widget positions. Its include/merge semantics are validated against the
 * source StyleManager. Actual native screen/menu mapping remains separate.
 */
final class DeclarativeScreenArt {
    static final String MANIFEST="assets/cimhud/declarative-screen-styles.json";
    private static final Set<String> MERGED_KEYS=Set.of("slots","text","palette","images","terminalStyle","widgets");
    private DeclarativeScreenArt(){}

    static JsonArray bake(Map<String,byte[]> docs,Map<String,byte[]> guiTextures,Map<String,byte[]> classes,
                          Set<String> directOwners,List<String> modIds,WidgetAtlas.Baker baker)throws IOException{
        JsonArray manifest=new JsonArray();
        Map<String,JsonArray> registrations=registrations(classes,directOwners,modIds,docs);
        for(String path:new java.util.TreeSet<>(docs.keySet())){
            if(path.endsWith("/schema.json"))continue;
            String namespace=path.split("/")[1];
            JsonObject entry=new JsonObject();entry.addProperty("source",path);
            // Do not infer this layout contract for a different source schema.
            String root="assets/"+namespace+"/screens/";
            byte[] schema=docs.get(root+"schema.json");
            if(schema==null)continue;
            JsonObject definition;
            try{
                definition=JsonParser.parseString(new String(schema,StandardCharsets.UTF_8)).getAsJsonObject();
                JsonObject properties=definition.getAsJsonObject("properties");
                if(properties==null||!properties.has("background")||!properties.has("includes")
                        ||!properties.has("slots")||!properties.has("widgets"))continue;
                JsonObject style=resolve(path,root,docs,new HashSet<>());
                entry.add("style",style);
                entry.addProperty("runtimeMapping","unverified");
                if(registrations.containsKey(path)){
                    JsonArray regs=registrations.get(path);
                    for(var raw:regs){
                        JsonObject reg=raw.getAsJsonObject();
                        if(!reg.has("numericWidgets"))continue;
                        for(var num:reg.getAsJsonArray("numericWidgets")){
                            JsonObject spec=num.getAsJsonObject();
                            if(!SourceNumericWidgets.bakeArt(namespace,spec,style,guiTextures,baker))
                                spec.addProperty("artGap","unverified source nine-slice or input art");
                        }
                    }
                    entry.add("sourceRegistrations",regs);
                }
                if(style.has("background")&&style.get("background").isJsonObject()){
                    String sprite=sourceSprite(path,"background",style.getAsJsonObject("background"),
                            namespace,guiTextures,baker);
                    if(sprite!=null)entry.addProperty("backgroundSprite",sprite);
                    else entry.addProperty("backgroundGap","no exact authored rectangle");
                }else entry.addProperty("backgroundGap","no authored background rectangle");
                if(style.has("images")&&style.get("images").isJsonObject()){
                    JsonObject images=new JsonObject();
                    for(var image:style.getAsJsonObject("images").entrySet()){
                        if(!image.getValue().isJsonObject())continue;
                        String sprite=sourceSprite(path,"images/"+image.getKey(),image.getValue().getAsJsonObject(),
                                namespace,guiTextures,baker);
                        if(sprite!=null)images.addProperty(image.getKey(),sprite);
                    }
                    entry.add("imageSprites",images);
                }
            }catch(RuntimeException malformed){entry.addProperty("gap",malformed.toString());}
            manifest.add(entry);
        }
        return manifest;
    }

    /** A real MenuType field, constructor factory handle and literal source
     * style path flow to a registrar that itself calls the native screen
     * registration API. No class-name matching and no fabricated menu IDs. */
    private static Map<String,JsonArray> registrations(Map<String,byte[]> classes,Set<String> owners,
                                                        List<String> mods,Map<String,byte[]> docs){
        Map<String,JsonArray> out=new TreeMap<>();
        if(mods.size()!=1||docs.isEmpty())return out;
        String root="assets/"+mods.getFirst();
        for(String owner:owners){
            byte[] cls=classes.get(owner);if(cls==null)continue;
            // Literal style path must be in the actual class constant pool.
            if(!new String(cls,StandardCharsets.ISO_8859_1).contains("/screens/"))continue;
            ClassNode n=new ClassNode();
            try{new ClassReader(cls).accept(n,ClassReader.SKIP_DEBUG|ClassReader.SKIP_FRAMES);}
            catch(RuntimeException ignored){continue;}
            for(MethodNode m:n.methods)for(AbstractInsnNode ins:m.instructions){
                if(!(ins instanceof MethodInsnNode call)||call.getOpcode()!=Opcodes.INVOKESTATIC||!call.owner.equals(n.name))continue;
                Type[] args=Type.getArgumentTypes(call.desc);
                if(args.length!=4||!args[0].getDescriptor().equals("Lnet/neoforged/neoforge/client/event/RegisterMenuScreensEvent;")||
                        !args[1].getDescriptor().equals("Lnet/minecraft/world/inventory/MenuType;")||
                        !args[3].getDescriptor().equals("Ljava/lang/String;"))continue;
                if(!nativeRegistrar(n,call))continue;
                AbstractInsnNode literal=prev(ins),factory=prev(literal),menu=prev(factory);
                if(!(literal instanceof LdcInsnNode l)||!(l.cst instanceof String path)||!path.startsWith("/screens/")||
                   !docs.containsKey(root+path)||!(factory instanceof InvokeDynamicInsnNode indy)||
                   !(menu instanceof FieldInsnNode field)||field.getOpcode()!=Opcodes.GETSTATIC||
                   !field.desc.equals("Lnet/minecraft/world/inventory/MenuType;"))continue;
                Handle ctor=null;
                for(Object b:indy.bsmArgs)if(b instanceof Handle h&&h.getTag()==Opcodes.H_NEWINVOKESPECIAL&&h.getName().equals("<init>"))ctor=h;
                if(ctor==null)continue;
                Type[] ct=Type.getArgumentTypes(ctor.getDesc());
                if(ct.length!=4||ct[0].getSort()!=Type.OBJECT||
                   !ct[1].getDescriptor().equals("Lnet/minecraft/world/entity/player/Inventory;")||
                   !ct[2].getDescriptor().equals("Lnet/minecraft/network/chat/Component;"))continue;
                JsonObject reg=new JsonObject();reg.addProperty("menuField",field.owner+"."+field.name);
                reg.addProperty("menuClass",ct[0].getInternalName());
                reg.addProperty("screenClass",ctor.getOwner());reg.addProperty("registrar",n.name+"."+m.name);
                JsonArray numbers=SourceNumericWidgets.scan(ctor.getOwner(),ct[0].getInternalName(),classes);
                if(!numbers.isEmpty())reg.add("numericWidgets",numbers);
                JsonArray nav=SourceNavigationWidgets.scan(ctor.getOwner(),classes);
                if(!nav.isEmpty())reg.add("navigationWidgets",nav);
                if (upgradePanelRegistration(ctor.getOwner(),classes))
                    reg.addProperty("upgradePanel","source:appeng/client/gui/widgets/UpgradesPanel");

                out.computeIfAbsent(root+path,k->new JsonArray()).add(reg);
            }
        }
        return out;
    }
    /** Source-family adapter opt-in: the screen's actual constructor chain
     * registers the native UPGRADE semantic list with the real composite
     * widget. The declarative style's optional upgrades entry alone is NOT
     * evidence of a panel (the Drive includes it but never creates one). */
    private static boolean upgradePanelRegistration(String screen,Map<String,byte[]> classes) {
        Set<String> seen=new HashSet<>();
        for(String owner=screen;owner!=null&&seen.add(owner);){
            byte[] cls=classes.get(owner);if(cls==null)return false;
            ClassNode n=new ClassNode();
            try{new ClassReader(cls).accept(n,ClassReader.SKIP_DEBUG|ClassReader.SKIP_FRAMES);}
            catch(RuntimeException invalid){return false;}
            for(MethodNode m:n.methods)if(m.name.equals("<init>")){
                boolean key=false,semantic=false,group=false,panel=false,add=false;
                for(AbstractInsnNode ins:m.instructions){
                    if(ins instanceof LdcInsnNode l&&"upgrades".equals(l.cst))key=true;
                    if(ins instanceof FieldInsnNode f&&f.getOpcode()==Opcodes.GETSTATIC&&
                            f.owner.equals("appeng/menu/SlotSemantics")&&f.name.equals("UPGRADE"))semantic=true;
                    if(ins instanceof MethodInsnNode c){
                        if(c.name.equals("getSlots")&&c.desc.equals("(Lappeng/menu/SlotSemantic;)Ljava/util/List;"))group=true;
                        if(c.owner.equals("appeng/client/gui/widgets/UpgradesPanel")&&c.name.equals("<init>")&&c.desc.startsWith("(Ljava/util/List;"))panel=true;
                        if(c.owner.equals("appeng/client/gui/WidgetContainer")&&c.name.equals("add")&&c.desc.equals("(Ljava/lang/String;Lappeng/client/gui/ICompositeWidget;)V"))add=true;
                    }
                }
                if(key&&semantic&&group&&panel&&add)return true;
            }
            owner=n.superName;
        }
        return false;
    }
    private static boolean nativeRegistrar(ClassNode n,MethodInsnNode registrar){
        for(MethodNode m:n.methods)if(m.name.equals(registrar.name)&&m.desc.equals(registrar.desc))
            for(AbstractInsnNode i:m.instructions)if(i instanceof MethodInsnNode c&&
                    c.owner.equals("net/neoforged/neoforge/client/event/RegisterMenuScreensEvent")&&
                    c.name.equals("register")&&c.desc.contains("Lnet/minecraft/world/inventory/MenuType;"))return true;
        return false;
    }
    private static AbstractInsnNode prev(AbstractInsnNode i){if(i==null)return null;do{i=i.getPrevious();}while(i!=null&&i.getOpcode()<0);return i;}

    private static JsonObject resolve(String path,String root,Map<String,byte[]> docs,Set<String> stack){
        if(!path.startsWith(root)||!stack.add(path)||!docs.containsKey(path))throw new IllegalArgumentException("missing/cyclic source include "+path);
        try{
            JsonObject self=JsonParser.parseString(new String(docs.get(path),StandardCharsets.UTF_8)).getAsJsonObject();
            List<JsonObject> layers=new ArrayList<>();
            if(self.has("includes")){
                for(JsonElement include:self.getAsJsonArray("includes")){
                    String relative=include.getAsString();
                    String candidate=Path.of(path).getParent().resolve(relative).normalize().toString();
                    layers.add(resolve(candidate,root,docs,stack));
                }
            }
            layers.add(self);
            JsonObject result=new JsonObject();
            for(JsonObject layer:layers)for(var field:layer.entrySet()){
                if(MERGED_KEYS.contains(field.getKey())){
                    if(!field.getValue().isJsonObject())throw new IllegalArgumentException("invalid style map");
                    JsonObject merged=result.has(field.getKey())?result.getAsJsonObject(field.getKey()):new JsonObject();
                    for(var v:field.getValue().getAsJsonObject().entrySet())merged.add(v.getKey(),v.getValue().deepCopy());
                    result.add(field.getKey(),merged);
                }else result.add(field.getKey(),field.getValue().deepCopy());
            }
            return result;
        }finally{stack.remove(path);}
    }
    private static String sourceSprite(String source,String field,JsonObject image,String namespace,
                                       Map<String,byte[]> textures,WidgetAtlas.Baker baker)throws IOException{
        if(!image.has("texture")||!image.has("srcRect")||!image.get("srcRect").isJsonArray())return null;
        JsonArray r=image.getAsJsonArray("srcRect");if(r.size()!=4)return null;
        String t=image.get("texture").getAsString();
        int split=t.indexOf(':');
        String resource=split>=0?t:namespace+":textures/"+t;
        String path="assets/"+resource.substring(0,resource.indexOf(':'))+"/"+resource.substring(resource.indexOf(':')+1);
        byte[] sourcePixels=textures.get(path);if(sourcePixels==null)return null;
        Sprite s=new Sprite();s.owner="source-style/"+source;s.field=field;s.texture=resource;
        s.u=r.get(0).getAsInt();s.v=r.get(1).getAsInt();s.width=r.get(2).getAsInt();s.height=r.get(3).getAsInt();
        return baker.add(s,sourcePixels)?s.owner+"."+s.field:null;
    }
}
