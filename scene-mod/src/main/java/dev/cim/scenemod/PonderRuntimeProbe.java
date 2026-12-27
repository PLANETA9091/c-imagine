package dev.cim.scenemod;

import com.google.gson.Gson;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.BuiltInRegistries;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Opt-in actual source-client truth instrument for the Ponder provider family.
 * Records native registry entries and visible virtual-scene state, not pixels.
 * Never participates in vanilla presentation or ordinary client operation. */
final class PonderRuntimeProbe {
    private static final Gson JSON=new Gson();
    private static boolean initialized,done;
    private static Object ui;
    private static int ticks;
    private static final IdentityHashMap<Object,Integer> identities=new IdentityHashMap<>();
    private static final String PONDER="net.createmod.ponder.";
    private static final int MAX_TICKS=2400,MAX_BLOCKS=8192;

    static void tick(Minecraft mc){
        String output=System.getProperty("cim.ponder.proof");
        if(output==null||done||mc.level==null)return;
        Path file=Path.of(output).toAbsolutePath();
        try{
            if(!initialized){
                var index=Class.forName(PONDER+"foundation.PonderIndex");
                Object access=index.getMethod("getSceneAccess").invoke(null);
                Class<?> registry=Class.forName(PONDER+"api.registration.SceneRegistryAccess");
                Collection<?> entries=(Collection<?>)registry.getMethod("getRegisteredEntries").invoke(access);
                if(entries.isEmpty())return;
                Files.createDirectories(file.getParent());Files.deleteIfExists(file);
                Class<?> entryApi=Class.forName(PONDER+"api.registration.StoryBoardEntry");
                List<Map<String,Object>> registered=new ArrayList<>();
                for(Object object:entries){
                    var e=(Map.Entry<?,?>)object;Object board=e.getValue();
                    Map<String,Object> row=new LinkedHashMap<>();
                    row.put("subject",e.getKey().toString());
                    for(String method:List.of("getNamespace","getSchematicLocation","getComponent","getTags","getOrderingEntries"))
                        row.put(method,entryApi.getMethod(method).invoke(board).toString());
                    registered.add(row);
                }
                line(file,Map.of("type","registry","entries",registered));
                initialized=true;
                String subject=System.getProperty("cim.ponder.subject");
                if(subject==null||subject.isBlank()){done=true;return;}
                // Source library creates its real UI and executes registered stories.
                Class<?> ponderUI=Class.forName(PONDER+"foundation.ui.PonderUI");
                ui=ponderUI.getMethod("of",ResourceLocation.class).invoke(null,ResourceLocation.parse(subject));
                if(!(ui instanceof Screen screen))throw new IllegalStateException("source did not create a screen");
                mc.setScreen(screen);
                line(file,Map.of("type","open","subject",subject));
                return;
            }
            if(ui==null||mc.screen!=ui||ticks>=MAX_TICKS){
                done=true;line(file,Map.of("type","end","ticks",ticks,"reason",ticks>=MAX_TICKS?"bounded":"screen_closed"));return;
            }
            ticks++;
            Object scene=invoke(ui,"getActiveScene");
            if(scene==null)return;
            int current=(Integer)invoke(scene,"getCurrentTime");
            Map<String,Object> frame=new LinkedHashMap<>();
            frame.put("type","frame");frame.put("sample",ticks);frame.put("scene",invoke(scene,"getId").toString());
            frame.put("title",invoke(scene,"getTitle"));frame.put("tick",current);frame.put("duration",invoke(scene,"getTotalTime"));
            frame.put("bounds",invoke(scene,"getBounds").toString());frame.put("size",invoke(scene,"getBasePlateSize"));
            frame.put("scale",invoke(scene,"getScaleFactor"));frame.put("yOffset",invoke(scene,"getYOffset"));
            int keys=(Integer)invoke(scene,"getKeyframeCount");List<Object> keyframes=new ArrayList<>();
            for(int i=0;i<keys;i++)keyframes.add(scene.getClass().getMethod("getKeyframeTime",int.class).invoke(scene,i));
            frame.put("keyframes",keyframes);
            frame.put("guiWidth",mc.getWindow().getGuiScaledWidth());
            frame.put("guiHeight",mc.getWindow().getGuiScaledHeight());
            Object transform=invoke(scene,"getTransform");
            Method project=transform.getClass().getMethod("sceneToScreen",Vec3.class,float.class);
            List<List<Float>> basis=new ArrayList<>();
            for(Vec3 v:List.of(Vec3.ZERO,new Vec3(1,0,0),new Vec3(0,1,0),new Vec3(0,0,1))){
                Vec2 q=(Vec2)project.invoke(transform,v,1f);
                basis.add(List.of(q.x,q.y));
            }
            frame.put("nativeProjectionBasis",basis);
            Object world=invoke(scene,"getWorld");Method getBlockState=world.getClass().getMethod("getBlockState",BlockPos.class);
            Class<?> sectionType=Class.forName(PONDER+"api.element.WorldSectionElement");
            Class<?> sectionImpl=Class.forName(PONDER+"foundation.element.WorldSectionElementImpl");
            Class<?> elementApi=Class.forName(PONDER+"api.element.PonderElement");
            Method isVisible=elementApi.getMethod("isVisible");
            Field selection=sectionImpl.getDeclaredField("section");
            if(!selection.trySetAccessible())throw new IllegalStateException("source section field not accessible");
            List<Map<String,Object>> elements=new ArrayList<>();
            List<String> gaps=new ArrayList<>();
            for(Object element:(Collection<?>)invoke(scene,"getElements")){
                Map<String,Object> e=new LinkedHashMap<>();
                e.put("id",identities.computeIfAbsent(element,k->identities.size()+1));e.put("class",element.getClass().getName());
                boolean visible=(Boolean)isVisible.invoke(element);e.put("visible",visible);
                if(visible&&sectionType.isInstance(element)&&sectionImpl.isInstance(element)){
                    e.put("offset",vec(sectionType.getMethod("getAnimatedOffset").invoke(element)));
                    e.put("rotation",vec(sectionType.getMethod("getAnimatedRotation").invoke(element)));
                    e.put("centerOfRotation",vec(field(element,"centerOfRotation")));
                    e.put("previousOffset",vec(field(element,"prevAnimatedOffset")));
                    e.put("previousRotation",vec(field(element,"prevAnimatedRotation")));
                    e.put("fadeVec",vec(field(element,"fadeVec")));
                    Object fade=field(element,"fade");
                    e.put("fade",invoke(fade,"getValue"));
                    List<Map<String,Object>> blocks=new ArrayList<>();Object selected=selection.get(element);
                    if(selected instanceof Iterable<?> all){
                        for(Object pos:all){
                            if(blocks.size()>=MAX_BLOCKS){gaps.add("section exceeds sample bound");break;}
                            BlockPos block=(BlockPos)pos;
                            Map<String,Object> b=new LinkedHashMap<>();
                            b.put("x",block.getX());b.put("y",block.getY());b.put("z",block.getZ());
                            b.put("state",getBlockState.invoke(world,block).toString());
                            if(world instanceof Level level){
                                BlockEntity be=level.getBlockEntity(block);
                                if(be!=null)b.put("nativeBlockEntity",be.saveWithFullMetadata(level.registryAccess()).toString());
                            }else gaps.add("native world is not a Level");
                            blocks.add(b);
                        }
                    }else gaps.add("noniterable native section");
                    e.put("blocks",blocks);
                }else if(visible&&element.getClass().getName().equals(PONDER+"foundation.element.TextWindowElement")){
                    e.put("kind","text");
                    Object text=field(element,"bakedText");
                    // During the initial display tick the real native text getter
                    // is present but rendering may not have populated its cache.
                    if(text==null&&field(element,"textGetter") instanceof java.util.function.Supplier<?> getter)text=getter.get();
                    e.put("text",text);
                    e.put("sceneSpace",vec(field(element,"vec")));
                    e.put("nearScene",field(element,"nearScene"));e.put("y",field(element,"y"));
                    Object palette=invoke(element,"getPalette");
                    e.put("palette",palette.toString());e.put("color",invoke(palette,"getColor"));
                    e.put("fade",element.getClass().getMethod("getFade",float.class).invoke(element,1f));
                }else if(visible&&element.getClass().getName().equals(PONDER+"foundation.element.InputWindowElement")){
                    e.put("kind","input");e.put("sceneSpace",vec(field(element,"sceneSpace")));
                    e.put("direction",String.valueOf(field(element,"direction")));
                    e.put("key",String.valueOf(field(element,"key")));
                    Object icon=field(element,"icon");
                    if(icon!=null){
                        e.put("iconClass",icon.getClass().getName());
                        if(icon instanceof Enum<?> x)e.put("icon",x.name());
                        else gaps.add("unresolved native input icon: "+icon.getClass().getName());
                    }
                    if(field(element,"item") instanceof ItemStack stack&&!stack.isEmpty()){
                        e.put("item",BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
                        e.put("itemCount",stack.getCount());
                    }
                    e.put("fade",element.getClass().getMethod("getFade",float.class).invoke(element,1f));
                }else if(visible)gaps.add("untranslated element state: "+element.getClass().getName());
                elements.add(e);
            }
            frame.put("elements",elements);frame.put("gaps",gaps);
            frame.put("complete",gaps.isEmpty());line(file,frame);
            if(Boolean.TRUE.equals(invoke(scene,"isFinished"))){
                done=true;line(file,Map.of("type","end","ticks",ticks,"reason","source_finished","sceneTick",current));
            }
        }catch(Throwable failure){
            done=true;
            try{line(file,Map.of("type","failure","error",failure.toString()));}catch(Exception ignored){}
        }
    }
    private static Object invoke(Object o,String name)throws ReflectiveOperationException{return o.getClass().getMethod(name).invoke(o);}
    private static Object field(Object o,String name)throws ReflectiveOperationException{
        for(Class<?> c=o.getClass();c!=null;c=c.getSuperclass()){
            try{
                Field f=c.getDeclaredField(name);
                if(!f.trySetAccessible())throw new IllegalAccessException(c.getName()+"."+name);
                return f.get(o);
            }catch(NoSuchFieldException ignored){}
        }
        throw new NoSuchFieldException(o.getClass().getName()+"."+name);
    }
    private static List<Double> vec(Object o){return o instanceof Vec3 v?List.of(v.x,v.y,v.z):null;}
    private static void line(Path p,Map<String,?> entry)throws Exception{
        Files.writeString(p,JSON.toJson(entry)+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);
    }
}
