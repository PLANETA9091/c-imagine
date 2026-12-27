package dev.cim.scenemod;

import com.google.gson.Gson;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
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
    private static final int MAX_TICKS=360,MAX_BLOCKS=8192;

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
            if(ui==null||mc.screen!=ui||ticks++>=MAX_TICKS){done=true;line(file,Map.of("type","end","ticks",ticks));return;}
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
                    e.put("offset",sectionType.getMethod("getAnimatedOffset").invoke(element).toString());
                    e.put("rotation",sectionType.getMethod("getAnimatedRotation").invoke(element).toString());
                    List<Map<String,Object>> blocks=new ArrayList<>();Object selected=selection.get(element);
                    if(selected instanceof Iterable<?> all){
                        for(Object pos:all){
                            if(blocks.size()>=MAX_BLOCKS){gaps.add("section exceeds sample bound");break;}
                            BlockPos block=(BlockPos)pos;
                            blocks.add(Map.of("x",block.getX(),"y",block.getY(),"z",block.getZ(),
                                "state",getBlockState.invoke(world,block).toString()));
                        }
                    }else gaps.add("noniterable native section");
                    e.put("blocks",blocks);
                }else if(visible)gaps.add("untranslated element state: "+element.getClass().getName());
                elements.add(e);
            }
            frame.put("elements",elements);frame.put("gaps",gaps);
            frame.put("complete",gaps.isEmpty());line(file,frame);
        }catch(Throwable failure){
            done=true;
            try{line(file,Map.of("type","failure","error",failure.toString()));}catch(Exception ignored){}
        }
    }
    private static Object invoke(Object o,String name)throws ReflectiveOperationException{return o.getClass().getMethod(name).invoke(o);}
    private static void line(Path p,Map<String,?> entry)throws Exception{
        Files.writeString(p,JSON.toJson(entry)+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);
    }
}
