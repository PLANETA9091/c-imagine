package dev.cim.scenemod;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Read the actual native widget tree and known declarative render elements.
 * Shared vanilla widget observations don't require a mod name; optional
 * provider families read their runtime data rather than synthesizing art.
 * No screenshot pixels, callbacks, or mutations. Unsupported content is named.
 */
final class NativeScreenChrome {
    private static final int MAX_WIDGETS=512,MAX_DEPTH=8;
    private static final String CATNIP="net.createmod.catnip.gui.";
    private NativeScreenChrome(){}
    static Map<String,Object> observe(Screen screen){
        return observe(screen,null);
    }
    static Map<String,Object> observe(Screen screen,Path meshDirectory){
        List<Map<String,Object>> widgets=new ArrayList<>();
        List<String> unresolved=new ArrayList<>();
        IdentityHashMap<Object,List<String>> roles=new IdentityHashMap<>();
        // Bind actual screen fields by instance identity, not by guessed widget positions.
        for(Class<?> type=screen.getClass();type!=null&&type!=Screen.class;type=type.getSuperclass()){
            for(Field f:type.getDeclaredFields()){
                if(Modifier.isStatic(f.getModifiers())||!GuiEventListener.class.isAssignableFrom(f.getType()))continue;
                try{
                    if(f.trySetAccessible()&&f.get(screen) instanceof GuiEventListener actual)
                        roles.computeIfAbsent(actual,k->new ArrayList<>()).add(f.getName());
                }catch(ReflectiveOperationException e){unresolved.add("screen role "+f.getName());}
            }
        }
        observeChildren(screen.children(),0,roles,new IdentityHashMap<>(),widgets,unresolved,meshDirectory);
        return Map.of("screen",screen.getClass().getName(),"widgets",widgets,"unresolved",unresolved);
    }
    private static void observeChildren(List<? extends GuiEventListener> children,int depth,
            IdentityHashMap<Object,List<String>> roles,IdentityHashMap<Object,Boolean> seen,
            List<Map<String,Object>> out,List<String> unresolved,Path meshDirectory){
        if(depth>MAX_DEPTH){unresolved.add("nested widget tree bound");return;}
        for(GuiEventListener child:children){
            if(seen.put(child,true)!=null)continue;
            if(out.size()>=MAX_WIDGETS){unresolved.add("widget count bound");return;}
            Map<String,Object> w=new LinkedHashMap<>();
            w.put("ordinal",out.size());w.put("class",child.getClass().getName());
            w.put("roles",roles.getOrDefault(child,List.of()));w.put("depth",depth);
            var bounds=child.getRectangle();
            w.put("bounds",List.of(bounds.left(),bounds.top(),bounds.width(),bounds.height()));
            if(child instanceof AbstractWidget button){
                w.put("visible",button.visible);w.put("active",button.active);
                w.put("focused",button.isFocused());w.put("hovered",button.isHovered());
                w.put("message",button.getMessage().getString());
                if(isFamily(button,CATNIP+"widget.AbstractSimiWidget")){
                    try{catnip(button,w,unresolved,meshDirectory);}catch(ReflectiveOperationException|RuntimeException e){
                        unresolved.add(button.getClass().getName()+": "+e.getClass().getSimpleName());
                    }
                }else unresolved.add("native visual provider required: "+child.getClass().getName());
            }else unresolved.add("custom event listener: "+child.getClass().getName());
            out.add(w);
            if(child instanceof ContainerEventHandler inner)
                observeChildren(inner.children(),depth+1,roles,seen,out,unresolved,meshDirectory);
        }
    }
    private static boolean isFamily(Object value,String base){
        for(Class<?> c=value.getClass();c!=null;c=c.getSuperclass())if(c.getName().equals(base))return true;
        return false;
    }
    private static void catnip(AbstractWidget widget,Map<String,Object> out,List<String> unresolved,Path meshDirectory)
            throws ReflectiveOperationException{
        Object tip=call(widget,"getToolTip");
        if(tip instanceof List<?> list)out.put("tooltip",list.stream().filter(Component.class::isInstance)
                .map(Component.class::cast).map(Component::getString).toList());
        if(isFamily(widget,CATNIP+"widget.BoxWidget")){
            Object box=call(widget,"getBox");
            Map<String,Object> paint=new LinkedHashMap<>();
            for(String key:List.of("background","borderTop","borderBot")){
                Object color=field(box,key);
                if(color!=null)paint.put(key,List.of(call(color,"getRed"),call(color,"getGreen"),
                        call(color,"getBlue"),call(color,"getAlpha")));
            }
            paint.put("borderOffset",field(box,"borderOffset"));out.put("box",paint);
        }
        if(isFamily(widget,CATNIP+"widget.ElementWidget")){
            Object renderable=call(widget,"getRenderElement");
            if(renderable!=null&&isFamily(renderable,CATNIP+"element.AbstractRenderElement")){
                Map<String,Object> art=new LinkedHashMap<>();
                art.put("class",renderable.getClass().getName());
                for(String f:List.of("x","y","z","width","height","alpha"))art.put(f,field(renderable,f));
                if(renderable.getClass().getName().equals(CATNIP+"element.AbstractRenderElement$SimpleRenderElement")){
                    Object original=field(renderable,"renderable");
                    if(original instanceof Enum<?> source){
                        art.put("nativeEnumClass",source.getDeclaringClass().getName());art.put("nativeEnum",source.name());
                        try{
                            art.put("resource",call(source,"getLocation").toString());
                            art.put("rect",List.of(call(source,"getStartX"),call(source,"getStartY"),
                                    call(source,"getWidth"),call(source,"getHeight")));
                        }catch(NoSuchMethodException unavailable){unresolved.add("source texture segment "+source.name());}
                    }else if(meshDirectory!=null&&original!=null&&original.getClass().getName().equals("net.createmod.ponder.foundation.PonderTag")){
                        try{
                            art.put("nativeTag",call(original,"getId").toString());
                            Object resource=field(original,"textureIconLocation");
                            if(resource!=null)art.put("nativeTagTexture",resource.toString());
                            else if(field(original,"itemIcon") instanceof ItemStack stack&&!stack.isEmpty())
                                art.put("nativeGuiItem",QuadDump.captureGuiItem(stack,meshDirectory));
                            else unresolved.add("native tag has no art: "+art.get("nativeTag"));
                        }catch(Exception failure){unresolved.add("native tag capture "+failure);}
                    }else unresolved.add("custom source renderable "+(original==null?"null":original.getClass().getName()));
                }else if(meshDirectory!=null&&isFamily(renderable,CATNIP+"element.GuiGameElement$GuiItemRenderBuilder")){
                    try{
                        if(!(field(renderable,"stack") instanceof ItemStack stack)||stack.isEmpty())
                            throw new IllegalStateException("native element has no stack");
                        art.put("nativeGuiItem",QuadDump.captureGuiItem(stack,meshDirectory));
                        Class<?> builder=Class.forName(CATNIP+"element.GuiGameElement$GuiRenderBuilder");
                        var transform=builder.getDeclaredMethod("transformMatrix",com.mojang.blaze3d.vertex.PoseStack.class);
                        if(!transform.trySetAccessible())throw new IllegalStateException("native GUI transform unavailable");
                        var pose=new com.mojang.blaze3d.vertex.PoseStack();
                        // Only the native pure pose transform: do not invoke
                        // prepareMatrix(), which would mutate GL state.
                        transform.invoke(renderable,pose);
                        art.put("nativeGuiMatrix",pose.last().pose().get(new float[16]));
                        art.put("nativeCustomLighting",field(renderable,"customLighting")!=null);
                    }catch(Exception failure){unresolved.add("native GUI item capture "+failure);}
                }else if(!renderable.getClass().getName().equals(CATNIP+"element.AbstractRenderElement$1"))
                    unresolved.add("source element adapter required: "+renderable.getClass().getName());
                out.put("element",art);
            }
        }
        // Actual native item and shortcut are optional public widget semantics.
        try{
            if(call(widget,"getItem") instanceof ItemStack item&&!item.isEmpty()){
                out.put("item",BuiltInRegistries.ITEM.getKey(item.getItem()).toString());
                out.put("itemCount",item.getCount());
            }
        }catch(NoSuchMethodException ignored){}
        try{
            if(field(widget,"shortcut") instanceof KeyMapping key)
                out.put("shortcut",key.getTranslatedKeyMessage().getString());
        }catch(NoSuchFieldException ignored){}
        try{
            Object progress=field(widget,"progress");
            if(progress!=null)out.put("progress",call(progress,"getValue"));
        }catch(NoSuchFieldException ignored){}
    }
    private static Object call(Object o,String method)throws ReflectiveOperationException{
        return o.getClass().getMethod(method).invoke(o);
    }
    private static Object field(Object o,String name)throws ReflectiveOperationException{
        for(Class<?> c=o.getClass();c!=null;c=c.getSuperclass()){
            try{
                Field f=c.getDeclaredField(name);
                if(!f.trySetAccessible())throw new IllegalAccessException(name);
                return f.get(o);
            }catch(NoSuchFieldException ignored){}
        }
        throw new NoSuchFieldException(name);
    }
}
