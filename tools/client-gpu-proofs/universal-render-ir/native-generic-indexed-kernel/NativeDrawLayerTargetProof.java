import java.lang.reflect.*;
import java.util.*;
import net.minecraft.client.renderer.rendertype.*;
import net.minecraft.client.renderer.oit.OitPipelineSet;
import net.minecraft.resources.Identifier;
import com.mojang.renderpearl.api.pipeline.*;
/** Actual stock pipeline capabilities, CPU-only. This is descriptor proof,
 * not a claim that arbitrary source draw contracts can be represented. */
public class NativeDrawLayerTargetProof{
    static Object field(Object o,String n)throws Exception{var f=o.getClass().getDeclaredField(n);f.setAccessible(true);return f.get(o);}
    static void need(boolean b,String why){if(!b)throw new AssertionError(why);}
    static void describe(String name,RenderPipeline p){
        System.out.println(name+" "+p.getLocation()+" depth="+p.getDepthStencilState()+" color="+p.getColorTargetStates()+" cull="+p.isCull()+" shaders="+p.getShaders());
    }
    public static void main(String[] args)throws Exception{
        Identifier map=Identifier.withDefaultNamespace("map/27");
        var text=RenderTypes.text(map);
        // Actual native waterMask() switches these two static descriptors
        // using GameRenderer.useImprovedTransparency(). Reflection avoids
        // creating Minecraft/gameRenderer on the CPU-only witness.
        Field normal=RenderTypes.class.getDeclaredField("WATER_MASK"), improved=RenderTypes.class.getDeclaredField("OIT_WATER_MASK");
        normal.setAccessible(true);improved.setAccessible(true);
        var water=(RenderType)normal.get(null);var oitWater=(RenderType)improved.get(null);
        var cutout=RenderTypes.entityCutout(map);var transparent=RenderTypes.entityTranslucentCull(map);
        Object state=field(text,"state"),maskState=field(water,"state");
        var tex=(Map<?,?>)field(state,"textures");var maskTex=(Map<?,?>)field(maskState,"textures");
        need(tex.containsKey("Sampler0")&&tex.size()==1,"Actual native map texture binding");
        need(maskTex.isEmpty()&&((Map<?,?>)field(field(oitWater,"state"),"textures")).isEmpty(),"Native source water-mask pipeline unexpectedly binds a dynamic map");
        need(water.pipeline().getDepthStencilState().writeDepth(),"Native water mask must write depth");
        // A depth-only pipeline may declare zero color attachments or a
        // target with WRITE_NONE; both prevent changing destination color.
        need(water.pipeline().getColorTargetStates().stream().allMatch(c->c.writeMask()==ColorTargetState.WRITE_NONE),"Native source water mask writes color");
        var oit=(OitPipelineSet)field(state,"oitPipelineSet");
        need(oit!=null,"Actual native text map OIT set");
        need(List.of(oit.depthBoundsPipeline(),oit.transmittancePipeline(),oit.accumulatePipeline()).stream().noneMatch(p->p.getDepthStencilState().writeDepth()),"Native text OIT has depth-writing route");
        describe("MAP_BASE",text.pipeline());describe("ACTUAL_WATER_MASK",water.pipeline());describe("ACTUAL_IMPROVED_TRANSPARENCY_WATER_MASK",oitWater.pipeline());
        for(var p:List.of(oit.depthBoundsPipeline(),oit.transmittancePipeline(),oit.accumulatePipeline()))describe("MAP_OIT",p);
        describe("POTENTIAL_ENTITY_CUTOUT_DESCRIPTOR_NOT_MAP_ROUTE",cutout.pipeline());
        describe("POTENTIAL_ENTITY_TRANSLUCENT_DESCRIPTOR_NOT_MAP_ROUTE",transparent.pipeline());
        System.out.println("MAP_FORCE_SOLID="+text.forceSolidModelPhase()+" MAP_BLEND="+text.hasBlending()+" MAP_OUTLINE="+text.outline());
        System.out.println("WATER_MASK_DYNAMIC_TEXTURE_BINDINGS="+maskTex.size()+"; actual map renderer text route owns dynamic map but OIT writes no depth. Separate native depth-only carrier or target compositor needs proof.");
    }
}
