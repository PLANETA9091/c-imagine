package dev.cim.scenemod;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.ResourceLocation;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Read native screen state independently of the visible draw buffers.
 * Common screen identity is always available. Optional public mod-provider
 * state is used exactly as exposed, never inferred from screenshot text. */
final class NativeScreenState {
    private NativeScreenState(){}
    static Map<String,Object> observe(Screen screen){
        var state=new LinkedHashMap<String,Object>();if(screen==null)return state;
        state.put("screen",screen.getClass().getName());state.put("title",screen.getTitle().getString());
        if(screen.getClass().getName().equals("guideme.internal.screen.GuideScreen"))try{
            var page=screen.getClass().getMethod("getCurrentPageId").invoke(screen);
            if(!(page instanceof ResourceLocation id))throw new IllegalStateException("missing native page");
            state.put("page",id.toString());
            for(String getter:List.of("getDocumentRect","getDocumentViewport")){
                Object rect=screen.getClass().getMethod(getter).invoke(screen);var type=rect.getClass();
                state.put(getter,List.of(type.getMethod("x").invoke(rect),type.getMethod("y").invoke(rect),type.getMethod("width").invoke(rect),type.getMethod("height").invoke(rect)));
            }
        }catch(ReflectiveOperationException|RuntimeException gap){state.put("providerGap",gap.toString());}
        return state;
    }
}
