package dev.cim.hud;

import com.google.gson.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import java.util.*;

/** Source NumberEntryWidget family, with proven integer accessor and
 * registered integer client action. No block/menu ID whitelist. */
final class SourceNumericWidgets {
    private static final String NUMBER="appeng/client/gui/widgets/NumberEntryWidget",CONTAINER="appeng/client/gui/WidgetContainer";
    private static final String AEBASE="appeng/menu/AEBaseMenu";
    private SourceNumericWidgets(){}
    private static ClassNode read(Map<String,byte[]> classes,String c){
        if(!classes.containsKey(c))return null;
        try{ClassNode n=new ClassNode();new ClassReader(classes.get(c)).accept(n,ClassReader.SKIP_DEBUG|ClassReader.SKIP_FRAMES);return n;}
        catch(RuntimeException e){return null;}
    }
    private static MethodNode method(ClassNode n,String name,String desc){
        if(n==null)return null;return n.methods.stream().filter(m->m.name.equals(name)&&m.desc.equals(desc)).findFirst().orElse(null);
    }
    private static AbstractInsnNode prev(AbstractInsnNode i){if(i==null)return null;do{i=i.getPrevious();}while(i!=null&&i.getOpcode()<0);return i;}
    private static Integer constant(AbstractInsnNode i){
        if(i==null)return null;
        if(i instanceof IntInsnNode n)return n.operand;
        if(i instanceof LdcInsnNode l&&l.cst instanceof Integer n)return n;
        if(i.getOpcode()>=Opcodes.ICONST_M1&&i.getOpcode()<=Opcodes.ICONST_5)return i.getOpcode()-Opcodes.ICONST_0;
        return null;
    }
    static JsonArray scan(String screen,String menu,Map<String,byte[]> classes){
        JsonArray out=new JsonArray();ClassNode n=read(classes,screen),mn=read(classes,menu),number=read(classes,NUMBER);
        if(n==null||mn==null||number==null)return out;
        // Exact provider shape, source defaults, real button geometry and callbacks.
        MethodNode populate=number.methods.stream().filter(m->m.name.equals("populateScreen")).findFirst().orElse(null);
        MethodNode cl=method(number,"<clinit>","()V");
        if(populate==null||cl==null)return out;
        List<Integer> widths=new ArrayList<>();List<Integer> dx=new ArrayList<>(),dy=new ArrayList<>(),signs=new ArrayList<>(),indexes=new ArrayList<>();
        for(var i:populate.instructions)if(i instanceof MethodInsnNode c&&c.owner.equals("appeng/client/gui/widgets/AE2Button")&&c.name.equals("<init>")){
            // Constructor arguments immediately before label retrieval are x,y,width,height.
            var callback=prev(i);
            if(!(callback instanceof InvokeDynamicInsnNode indy))return out;
            Handle lambda=null;for(Object arg:indy.bsmArgs)if(arg instanceof Handle h&&h.getOwner().equals(NUMBER))lambda=h;
            if(lambda==null)return out;
            MethodNode press=method(number,lambda.getName(),lambda.getDesc());
            if(press==null)return out;
            int sign=1,index1000=-1,index64=-1;boolean adds=false;
            for(var actionInsn:press.instructions){
                if(actionInsn.getOpcode()==Opcodes.LNEG)sign=-1;
                if(actionInsn instanceof FieldInsnNode ff&&ff.owner.equals(NUMBER)&&ff.desc.equals("[J")){
                    var next=ff.getNext();while(next!=null&&next.getOpcode()<0)next=next.getNext();
                    Integer aindex=constant(next);if(aindex==null||aindex<0||aindex>3)return out;
                    if(ff.name.equals("STEPS_1000"))index1000=aindex;if(ff.name.equals("STEPS_64"))index64=aindex;
                }
                if(actionInsn instanceof MethodInsnNode mm&&mm.owner.equals(NUMBER)&&mm.name.equals("addQty")&&mm.desc.equals("(J)V"))adds=true;
            }
            if(!adds||index1000!=index64||index1000<0)return out;
            signs.add(sign);indexes.add(index1000);
            var owner=prev(callback);var index=prev(owner); // aaload
            var ai=prev(index);var field=prev(ai);var fieldOwner=prev(field);
            var height=prev(fieldOwner);var width=prev(height);
            Integer w=constant(width),h=constant(height);
            if(w==null||h==null||h!=20)return out;
            widths.add(w);
            // x/y offsets: ILOAD or ILOAD CONST IADD.
            var y=prev(width);int yy=0;
            if(y.getOpcode()==Opcodes.IADD){Integer v=constant(prev(y)); if(v==null)return out;yy=v;y=prev(prev(y));}
            if(!(y instanceof VarInsnNode vy)||vy.getOpcode()!=Opcodes.ILOAD)return out;
            var x=prev(y);int xx=0;
            if(x.getOpcode()==Opcodes.IADD){Integer v=constant(prev(x));if(v==null)return out;xx=v;x=prev(prev(x));}
            if(!(x instanceof VarInsnNode vx)||vx.getOpcode()!=Opcodes.ILOAD)return out;
            dx.add(xx);dy.add(yy);
        }
        if(!widths.equals(List.of(22,28,32,38,22,28,32,38))||!dx.equals(List.of(0,28,62,100,0,28,62,100))||!dy.equals(List.of(0,0,0,0,42,42,42,42)))return out;
        Map<String,List<Long>> steps=new HashMap<>();
        List<Long> a=new ArrayList<>();
        for(var i:cl.instructions){
            if(i.getOpcode()==Opcodes.NEWARRAY)a=new ArrayList<>();
            if(i.getOpcode()==Opcodes.LASTORE){
                var value=prev(i);
                if(value.getOpcode()==Opcodes.LCONST_1)a.add(1L);
                else if(value instanceof LdcInsnNode l&&l.cst instanceof Long v)a.add(v);
            }
            if(i instanceof FieldInsnNode f&&f.getOpcode()==Opcodes.PUTSTATIC&&f.desc.equals("[J"))steps.put(f.name,List.copyOf(a));
        }
        List<Long> normal=steps.get("STEPS_1000"),alternate=steps.get("STEPS_64");
        if(normal==null||alternate==null||normal.size()!=4||alternate.size()!=4)return out;
        String key=null,input=null,getter=null,setter=null,action=null;Handle onChange=null;boolean unitless=false;
        for(var m:n.methods)if(m.name.equals("<init>"))for(var i:m.instructions)if(i instanceof MethodInsnNode c){
            if(c.owner.equals(CONTAINER)&&c.name.equals("addNumberEntryWidget")){
                var type=prev(i);var literal=prev(type);
                if(type instanceof FieldInsnNode f&&f.name.equals("UNITLESS")&&literal instanceof LdcInsnNode l&&l.cst instanceof String t){key=t;unitless=true;}
            }
            if(c.name.equals("getWidget")&&c.desc.contains("WidgetStyle")&&prev(i) instanceof LdcInsnNode l&&l.cst instanceof String t)input=t;
            if(c.owner.equals(menu)&&c.desc.equals("()I"))getter=c.name;
            if(c.owner.equals(NUMBER)&&c.name.equals("setOnChange")&&prev(i) instanceof InvokeDynamicInsnNode d)
                for(Object b:d.bsmArgs)if(b instanceof Handle h&&h.getOwner().equals(screen))onChange=h;
        }
        if(!unitless||key==null||input==null||getter==null||onChange==null)return out;
        MethodNode change=method(n,onChange.getName(),onChange.getDesc());if(change==null)return out;
        boolean actualRead=false;
        for(var i:change.instructions)if(i instanceof MethodInsnNode c){
            if(c.owner.equals(NUMBER)&&c.name.equals("getIntValue"))actualRead=true;
            if(c.owner.equals(menu)&&c.desc.equals("(I)V"))setter=c.name;
        }
        if(!actualRead||setter==null)return out;
        MethodNode set=method(mn,setter,"(I)V");if(set==null)return out;
        // Setter really emits client action with literal action name.
        for(var i:set.instructions)if(i instanceof MethodInsnNode c&&c.name.equals("sendClientAction")&&c.desc.equals("(Ljava/lang/String;Ljava/lang/Object;)V")){
            var box=prev(i);var value=prev(box);var literal=prev(value);
            if(box instanceof MethodInsnNode b&&b.owner.equals("java/lang/Integer")&&literal instanceof LdcInsnNode l&&l.cst instanceof String t)action=t;
        }
        if(action==null)return out;
        boolean registered=false;
        for(var m:mn.methods)if(m.name.equals("<init>"))for(var i:m.instructions)if(i instanceof MethodInsnNode c&&c.name.equals("registerClientAction")){
            var lambda=prev(i);var receiver=prev(lambda);var type=prev(receiver);var literal=prev(type);
            if(type instanceof LdcInsnNode l&&l.cst instanceof Type t&&t.getInternalName().equals("java/lang/Integer")&&literal instanceof LdcInsnNode k&&action.equals(k.cst))
                registered=true;
        }
        if(!registered)return out;
        // Client's actual sendClientAction serializer constructs this payload.
        ClassNode base=read(classes,AEBASE);MethodNode send=method(base,"sendClientAction","(Ljava/lang/String;Ljava/lang/Object;)V");
        String payload=null;
        if(send!=null)for(var i:send.instructions)if(i instanceof MethodInsnNode c&&c.name.equals("<init>")&&c.desc.equals("(ILjava/lang/String;Ljava/lang/String;)V")&&c.owner.endsWith("/GuiActionPacket"))payload=c.owner;
        if(payload==null)return out;
        JsonObject spec=new JsonObject();spec.addProperty("key",key);spec.addProperty("input",input);spec.addProperty("getter",getter);
        spec.addProperty("action",action);spec.addProperty("payloadClass",payload);spec.addProperty("type","integer");
        JsonArray buttons=new JsonArray();
        for(int i=0;i<8;i++){
            JsonObject b=new JsonObject();b.addProperty("dx",dx.get(i));b.addProperty("dy",dy.get(i));b.addProperty("w",widths.get(i));b.addProperty("h",20);
            int sign=signs.get(i),index=indexes.get(i);b.addProperty("delta",sign*normal.get(index));b.addProperty("alternate",sign*alternate.get(index));buttons.add(b);
        }
        ClassNode buttonClass=read(classes,"appeng/client/gui/widgets/AE2Button");
        MethodNode render=buttonClass==null?null:buttonClass.methods.stream().filter(m->m.name.equals("renderWidget")).findFirst().orElse(null);
        List<Integer> colors=new ArrayList<>();
        if(render!=null)for(var i:render.instructions)if(i instanceof LdcInsnNode l&&l.cst instanceof Integer c&&c>0x10000&&c<=0xffffff)colors.add(c);
        if(colors.size()!=3)return out;
        spec.addProperty("hoverColor",colors.get(1));spec.addProperty("normalColor",colors.get(2));
        spec.add("buttons",buttons);out.add(spec);return out;
    }

    /** Actual AE2 source button image: authored 200x20 3px nine-slice
     * has an identical centre column across the interior (verify), so
     * shrinking to source-specified widths preserves exact pixels. */
    static boolean bakeArt(String ns,JsonObject spec,JsonObject style,Map<String,byte[]> assets,WidgetAtlas.Baker baker)throws java.io.IOException{
        String base="assets/"+ns+"/textures/gui/sprites/";
        String id="source-number/"+ns+"/";
        for(String kind:List.of("button","button_highlighted")){
            byte[] png=assets.get(base+kind+".png"),meta=assets.get(base+kind+".png.mcmeta");
            if(png==null||meta==null)return false;
            JsonObject m=JsonParser.parseString(new String(meta,java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonObject("gui").getAsJsonObject("scaling");
            if(!m.get("type").getAsString().equals("nine_slice")||m.get("width").getAsInt()!=200||m.get("height").getAsInt()!=20||m.get("border").getAsInt()!=3)return false;
            var src=javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(png));
            if(src.getWidth()!=200||src.getHeight()!=20)return false;
            for(int y=0;y<20;y++)for(int x=3;x<197;x++)if(src.getRGB(x,y)!=src.getRGB(3,y))return false;
            for(var b:spec.getAsJsonArray("buttons")){
                int w=b.getAsJsonObject().get("w").getAsInt();
                var out=new java.awt.image.BufferedImage(w,20,java.awt.image.BufferedImage.TYPE_INT_ARGB);
                for(int y=0;y<20;y++)for(int x=0;x<w;x++){
                    int sx=x<3?x:x>=w-3?200-(w-x):3;
                    out.setRGB(x,y,src.getRGB(sx,y));
                }
                baker.putSourceVariant(id+kind+"/"+w,out);
            }
        }
        JsonObject widgets=style.getAsJsonObject("widgets");
        if(widgets==null||!widgets.has(spec.get("input").getAsString()))return false;
        int w=widgets.getAsJsonObject(spec.get("input").getAsString()).get("width").getAsInt();
        byte[] field=assets.get("assets/"+ns+"/textures/guis/text_field.png");if(field==null||w<3||w>128)return false;
        var src=javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(field));
        if(src.getWidth()!=128||src.getHeight()<36)return false;
        for(int state:new int[]{0,24}){
            var out=new java.awt.image.BufferedImage(w,12,java.awt.image.BufferedImage.TYPE_INT_ARGB);
            for(int y=0;y<12;y++)for(int x=0;x<w;x++){
                int sx=x==w-1?127:x;out.setRGB(x,y,src.getRGB(sx,state+y));
            }
            baker.putSourceVariant(id+"field/"+state+"/"+w,out);
        }
        spec.addProperty("artPrefix",id);return true;
    }
}
