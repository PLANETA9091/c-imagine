import java.lang.reflect.*;
import java.util.*;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.renderer.rendertype.*;
import net.minecraft.client.renderer.oit.OitPipelineSet;
import net.minecraft.resources.Identifier;

/** CPU-only actual original native texture identifier/pipeline ownership. */
public class NativeMapTextureOwnershipProof {
    static void need(boolean b,String why){if(!b)throw new AssertionError(why);}
    static Object field(Object o,String n)throws Exception{
        var f=o.getClass().getDeclaredField(n);f.setAccessible(true);return f.get(o);
    }
    public static void main(String[] args)throws Exception{
        // Native MapTextureManager.MapInstance constructor's actual original
        // location expression is "minecraft:map/"+integer MapId. No real GPU
        // DynamicTexture object constructed by this CPU proof.
        var postfix=PostChain.class.getDeclaredMethod("lambda$createPass$0",String.class);
        postfix.setAccessible(true);
        var map=Identifier.withDefaultNamespace("map/27");
        String effect=(String)postfix.invoke(null,map.getPath());
        var effectId=map.withPath(x->effect);
        need(effectId.toString().equals("minecraft:textures/effect/map/27.png"),"actual stock TextureInput path rewrite");
        need(!effectId.equals(map),"post static texture input cannot name dynamic native map");
        need(((String)postfix.invoke(null,"map/27")).equals("textures/effect/map/27.png"),"actual stock prefix/suffix");
        // Construct actual stock RenderType descriptor, no RenderType.prepare(),
        // texture manager, framebuffer, graphics context or owner client.
        RenderType ty=RenderTypes.text(map);
        need(ty.outline().isEmpty()&&!ty.isOutline(),"native map text route no outline texture");
        var state=field(ty,"state");
        var tex=(Map<?,?>)field(state,"textures");
        need(tex.containsKey("Sampler0")&&tex.size()==1,"native dynamic map sampler binding");
        var location=(Identifier)field(tex.get("Sampler0"),"location");
        need(location.equals(map),"actual native text descriptor owns exact dynamic map id");
        need((Boolean)field(state,"useLightmap"),"native text source Sampler2 lightmap");
        var oit=(OitPipelineSet)field(state,"oitPipelineSet");
        need(oit!=null,"native RenderType.text actual OIT pipeline set");
        System.out.println("ACTUAL_NATIVE_MAP_TEXTURE="+location);
        System.out.println("NATIVE_POST_TEXTURE_INPUT_LOCATION="+effectId);
        System.out.println("NATIVE_TEXT_OUTLINE="+ty.outline()+" BLENDING="+ty.hasBlending());
        for(var p:List.of(oit.depthBoundsPipeline(),oit.transmittancePipeline(),oit.accumulatePipeline())){
            System.out.println("NATIVE_OIT_DESCRIPTOR "+p.getLocation()+" shaderDefines="+p.getShaderDefines()+" depth="+p.getDepthStencilState());
        }
        System.out.println("PASS: actual original native CPU RenderType Sampler0 ownership, no outline route, native OIT descriptors and exact PostChain TextureInput remapping. No GPU.");
    }
}
