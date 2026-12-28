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
    private static Object ui,indexUi;
    private static int ticks,indexTicks;
    private static final IdentityHashMap<Object,Integer> identities=new IdentityHashMap<>();
    private static final String PONDER="net.createmod.ponder.";
    private static final int MAX_TICKS=Math.max(1,Math.min(2400,Integer.getInteger("cim.ponder.maxSamples",2400))),MAX_BLOCKS=8192;

    static void tick(Minecraft mc){
        String output=System.getProperty("cim.ponder.proof");
        if(output==null||done||mc.level==null)return;
        Path file=Path.of(output).toAbsolutePath();
        try{
            if(!initialized){
                if(Boolean.getBoolean("cim.ponder.nativeGuiItems"))NativeGuiDrawReceipt.register();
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
                if(Boolean.getBoolean("cim.ponder.index")){
                    indexUi=Class.forName(PONDER+"foundation.ui.PonderIndexScreen").getConstructor().newInstance();
                    mc.setScreen((Screen)indexUi);
                    return;
                }
                openNativeTutorial(mc,file);
                return;
            }
            if(indexUi!=null){
                if(mc.screen!=indexUi){done=true;line(file,Map.of("type","end","reason","index_closed"));return;}
                indexTicks++;
                if(indexTicks==110){
                    List<Map<String,Object>> subjects=new ArrayList<>();
                    for(Object item:(Collection<?>)field(indexUi,"items")){
                        var row=new LinkedHashMap<String,Object>();
                        row.put("subject",String.valueOf(invoke(item,"key")));
                        Object itemLike=invoke(item,"item");
                        if(itemLike instanceof net.minecraft.world.level.ItemLike actual){
                            var stack=new ItemStack(actual);
                            row.put("nativeItem",BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
                            row.put("localizedTitle",stack.getHoverName().getString());
                            if(Boolean.getBoolean("cim.ponder.nativeGuiItems")){
                                try{row.put("nativeGuiItem",QuadDump.captureGuiItem(stack,file.getParent().resolve("native-entity-meshes")));}
                                catch(Exception failure){row.put("nativeGuiItemError",failure.toString());}
                            }
                        }
                        subjects.add(row);
                    }
                    List<Map<String,Object>> widgets=new ArrayList<>();
                    for(Object widget:(Collection<?>)field(indexUi,"paginatedWidgets")){
                        var row=new LinkedHashMap<String,Object>();
                        for(String key:List.of("getX","getY","getWidth","getHeight"))row.put(key,invoke(widget,key));
                        Object stack=invoke(widget,"getItem");
                        if(stack instanceof ItemStack actual)row.put("nativeItem",BuiltInRegistries.ITEM.getKey(actual.getItem()).toString());
                        widgets.add(row);
                    }
                    var result=new LinkedHashMap<String,Object>();
                    result.put("type","index");result.put("orderedNativeSubjects",subjects);result.put("visibleWidgets",widgets);
                    result.put("guiWidth",mc.getWindow().getGuiScaledWidth());result.put("guiHeight",mc.getWindow().getGuiScaledHeight());
                    for(String key:List.of("maxItemRows","maxItemsPerRow","maxItemsPerPage"))result.put(key,field(indexUi,key));
                    if(Boolean.getBoolean("cim.ponder.nativeChrome"))result.put("nativeChrome",NativeScreenChrome.observe((Screen)indexUi,
                            Boolean.getBoolean("cim.ponder.nativeGuiItems")?file.getParent().resolve("native-entity-meshes"):null));
                    if(Boolean.getBoolean("cim.ponder.nativeGuiItems"))
                        result.put("nativeGuiDraws",NativeGuiDrawReceipt.snapshot((Screen)indexUi));
                    line(file,result);
                }
                // Long enough to inspect the actual source index independently.
                if(indexTicks>=145){indexUi=null;openNativeTutorial(mc,file);}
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
            if(Boolean.getBoolean("cim.ponder.nativeChrome"))frame.put("nativeChrome",NativeScreenChrome.observe((Screen)ui,
                    Boolean.getBoolean("cim.ponder.nativeGuiItems")?file.getParent().resolve("native-entity-meshes"):null));
            if(Boolean.getBoolean("cim.ponder.nativeGuiItems")){
                frame.put("nativeGuiDraws",NativeGuiDrawReceipt.snapshot((Screen)ui));
                if(Boolean.getBoolean("cim.nativeGui.captureItemMeshes"))
                    frame.put("nativeGuiItemMeshes",NativeGuiDrawReceipt.itemMeshes((Screen)ui,file.getParent().resolve("native-item-meshes")));
                try{
                    if(!(invoke(ui,"getSubject") instanceof ItemStack item)||item.isEmpty())
                        throw new IllegalStateException("native screen subject missing");
                    frame.put("nativeSubjectItem",QuadDump.captureGuiItem(item,file.getParent().resolve("native-entity-meshes")));
                }catch(Exception failure){frame.put("nativeSubjectItemError",failure.toString());}
            }
            Object transform=invoke(scene,"getTransform");
            Method project=transform.getClass().getMethod("sceneToScreen",Vec3.class,float.class);
            List<List<Float>> basis=new ArrayList<>();
            for(Vec3 v:List.of(Vec3.ZERO,new Vec3(1,0,0),new Vec3(0,1,0),new Vec3(0,0,1))){
                Vec2 q=(Vec2)project.invoke(transform,v,1f);
                basis.add(List.of(q.x,q.y));
            }
            frame.put("nativeProjectionBasis",basis);
            // The real source transform contains depth as well as the four
            // projected basis points. Store the exact column-major float
            // matrix rather than reconstructing orientation from screenshots.
            if(field(transform,"cachedMat") instanceof org.joml.Matrix4f matrix)
                frame.put("nativeGuiTransform",matrix.get(new float[16]));
            frame.put("basePlateOffsetX",invoke(scene,"getBasePlateOffsetX"));
            frame.put("basePlateOffsetZ",invoke(scene,"getBasePlateOffsetZ"));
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
                    e.put("stabilizationAnchor",vec(field(element,"stabilizationAnchor")));
                    // Capture the original source section's actual affine
                    // transform incl. pivot/stabilization, evaluated on a fresh
                    // stack with no modification to the live render stack.
                    var pose=new com.mojang.blaze3d.vertex.PoseStack();
                    sectionImpl.getMethod("transformMS",com.mojang.blaze3d.vertex.PoseStack.class,float.class)
                        .invoke(element,pose,1f);
                    e.put("nativeSectionMatrix",pose.last().pose().get(new float[16]));
                    // Read the original native fade translation and light
                    // via the source class itself on a fresh matrix. These
                    // are distinct from the original rigid section transform.
                    if(Boolean.getBoolean("cim.ponder.nativeFade")){
                        try{
                            Class<?> animated=Class.forName(PONDER+"foundation.element.AnimatedSceneElementBase");
                            var apply=animated.getDeclaredMethod("applyFade",com.mojang.blaze3d.vertex.PoseStack.class,float.class);
                            var light=animated.getDeclaredMethod("lightCoordsFromFade",float.class);
                            if(!apply.trySetAccessible()||!light.trySetAccessible())throw new IllegalStateException("native fade unavailable");
                            var faded=new com.mojang.blaze3d.vertex.PoseStack();
                            float sourceFade=((Number)apply.invoke(element,faded,1f)).floatValue();
                            sectionImpl.getMethod("transformMS",com.mojang.blaze3d.vertex.PoseStack.class,float.class)
                                    .invoke(element,faded,1f);
                            int packed=((Number)light.invoke(element,sourceFade)).intValue();
                            e.put("nativeFadedSectionMatrix",faded.last().pose().get(new float[16]));
                            e.put("nativeFadeSample",sourceFade);
                            e.put("nativeSectionLight",List.of((packed>>4)&15,(packed>>20)&15));
                        }catch(Exception failure){
                            e.put("nativeFadeError",failure.toString());gaps.add("native fade/light unavailable");
                        }
                    }
                    e.put("previousOffset",vec(field(element,"prevAnimatedOffset")));
                    e.put("previousRotation",vec(field(element,"prevAnimatedRotation")));
                    e.put("fadeVec",vec(field(element,"fadeVec")));
                    Object fade=field(element,"fade");
                    e.put("fade",invoke(fade,"getValue"));
                    List<Map<String,Object>> blocks=new ArrayList<>();Object selected=selection.get(element);
                    if(selected instanceof Iterable<?> all){
                        if(Boolean.getBoolean("cim.ponder.nativeSections")&&world instanceof Level level){
                            try {
                                List<BlockPos> positions=new ArrayList<>();
                                for(Object object:all){
                                    if(positions.size()>=MAX_BLOCKS)throw new IllegalStateException("native section position bound");
                                    positions.add(((BlockPos)object).immutable());
                                }
                                if(!positions.isEmpty()){
                                    int minX=positions.stream().mapToInt(BlockPos::getX).min().orElseThrow();
                                    int minY=positions.stream().mapToInt(BlockPos::getY).min().orElseThrow();
                                    int minZ=positions.stream().mapToInt(BlockPos::getZ).min().orElseThrow();
                                    BlockPos origin=new BlockPos(minX,minY,minZ);
                                    var captured=QuadDump.capturePonderSection(level,selected,positions,origin,
                                            file.getParent().resolve("native-entity-meshes"));
                                    e.put("nativeSectionMesh",captured);
                                    e.put("nativeMeshOrigin",List.of(minX,minY,minZ));
                                    if(!captured.status().equals("captured")&&!captured.status().equals("empty"))
                                        gaps.add("native section geometry "+captured.status());
                                    if(Boolean.getBoolean("cim.ponder.nativePostShade")){
                                        try{
                                            if(!(e.get("nativeSectionLight") instanceof List<?> light)||light.size()!=2)
                                                throw new IllegalStateException("native actual fade light required");
                                            int packed=net.minecraft.client.renderer.LightTexture.pack(
                                                    ((Number)light.get(0)).intValue(),((Number)light.get(1)).intValue());
                                            var shaded=QuadDump.capturePonderShadedSection(level,element,transform,origin,packed,
                                                    file.getParent().resolve("native-entity-meshes"));
                                            e.put("nativeShadedSectionMesh",shaded);
                                            if(shaded.unresolved()!=0||shaded.quads()!=captured.quads())
                                                gaps.add("native post-shade face coverage differs");
                                        }catch(Exception failure){
                                            e.put("nativeShadedSectionMeshError",failure.toString());
                                            gaps.add("native post-shade source exception");
                                        }
                                    }
                                }else gaps.add("native section empty selection");
                            }catch(Exception failure){
                                e.put("nativeSectionMeshError",failure.toString());
                                gaps.add("native source section geometry exception");
                            }
                        }
                        for(Object pos:all){
                            if(blocks.size()>=MAX_BLOCKS){gaps.add("section exceeds sample bound");break;}
                            BlockPos block=(BlockPos)pos;
                            Map<String,Object> b=new LinkedHashMap<>();
                            b.put("x",block.getX());b.put("y",block.getY());b.put("z",block.getZ());
                            b.put("state",getBlockState.invoke(world,block).toString());
                            if(world instanceof Level level){
                                // First measurable slice: actual non-vanilla
                                // cell geometry, independent of registry ID.
                                if(Boolean.getBoolean("cim.ponder.nativeBaked")
                                        &&!BuiltInRegistries.BLOCK.getKey(level.getBlockState(block).getBlock()).getNamespace().equals("minecraft")){
                                    try{
                                        var captured=QuadDump.capturePonderBaked(level,selected,block,
                                                file.getParent().resolve("native-entity-meshes"));
                                        b.put("nativeBakedMesh",captured);
                                        if(!captured.status().equals("captured")&&!captured.status().equals("empty"))
                                            gaps.add("native baked geometry "+captured.status()+": "+level.getBlockState(block));
                                    }catch(Exception failure){
                                        b.put("nativeBakedMeshError",failure.toString());
                                        gaps.add("native baked geometry exception: "+level.getBlockState(block));
                                    }
                                }
                                BlockEntity be=level.getBlockEntity(block);
                                if(be!=null){
                                    String nbt=be.saveWithFullMetadata(level.registryAccess()).toString();
                                    b.put("nativeBlockEntity",nbt);
                                    if(Boolean.getBoolean("cim.ponder.entityMeshes")){
                                        try {
                                            var captured=QuadDump.captureSourceEntity(be,level,
                                                    file.getParent().resolve("native-entity-meshes"),1f);
                                            b.put("nativeEntityMesh",captured);
                                            if(!captured.status().equals("captured")&&!captured.status().equals("no_renderer"))
                                                gaps.add("native entity geometry "+captured.status()+": "+be.getType());
                                            if(!nbt.equals(be.saveWithFullMetadata(level.registryAccess()).toString()))
                                                gaps.add("native renderer mutated entity state");
                                        } catch(Exception failure) {
                                            b.put("nativeEntityMeshError",failure.toString());
                                            gaps.add("native entity geometry exception: "+be.getType());
                                        }
                                    }
                                }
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
    private static void openNativeTutorial(Minecraft mc,Path file)throws Exception{
        String subject=System.getProperty("cim.ponder.subject");
        if(subject==null||subject.isBlank()){done=true;return;}
        Class<?> ponderUI=Class.forName(PONDER+"foundation.ui.PonderUI");
        ui=ponderUI.getMethod("of",ResourceLocation.class).invoke(null,ResourceLocation.parse(subject));
        if(!(ui instanceof Screen screen))throw new IllegalStateException("source did not create a screen");
        mc.setScreen(screen);
        line(file,Map.of("type","open","subject",subject));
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
