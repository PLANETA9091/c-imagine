import java.nio.file.*;
import java.util.*;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.*;
import net.minecraft.client.renderer.*;
import net.minecraft.resources.Identifier;

/** Actual original stock codec/pipeline metadata, no graphics construction. */
public class NativeReversibleRelayProof {
    static void need(boolean b,String why){if(!b)throw new AssertionError(why);}
    static Identifier id(String s){return Identifier.parse(s);}
    public static void main(String[] args)throws Exception{
        var c=PostChainConfig.CODEC.parse(JsonOps.INSTANCE,JsonParser.parseString(Files.readString(Path.of(args[0])))).getOrThrow();
        var round=PostChainConfig.CODEC.parse(JsonOps.INSTANCE,PostChainConfig.CODEC.encodeStart(JsonOps.INSTANCE,c).getOrThrow()).getOrThrow();
        need(round.equals(c),"original native codec roundtrip");
        var MAIN=id("minecraft:main");
        need(PostChain.getReferencedExternalTargets(c).equals(Set.of(MAIN)),"actual requested main-only target set");
        need(c.passes().size()==7&&c.internalTargets().size()==5,"exact post graph");
        String[] sequence={"cim:original_color","cim:original_depth_bits","cim:marked","minecraft:main","cim:readback","cim:restored","minecraft:main"};
        var prefix=PostChain.class.getDeclaredMethod("lambda$createPass$0",String.class);prefix.setAccessible(true);
        var available=new HashSet<Identifier>();available.add(MAIN);
        int targetEdges=0,depths=0,staticInputs=0;
        for(int p=0;p<c.passes().size();p++){
            var pass=c.passes().get(p);need(pass.outputTarget().equals(id(sequence[p])),"exact same-frame sequence");
            for(var i:pass.inputs()){
                if(i instanceof PostChainConfig.TargetInput in){
                    need(available.contains(in.targetId())&&!pass.outputTarget().equals(in.targetId())&&!in.bilinear(),"exact native dependency/no output sampler feedback");
                    targetEdges++;
                    if(in.useDepthBuffer()){need(in.targetId().equals(MAIN),"main raw depth only");depths++;}
                }else if(i instanceof PostChainConfig.TextureInput in){
                    need(in.samplerName().equals("Source")&&in.location().equals(id("cim:raw-native-marker"))&&in.width()==128&&in.height()==128&&!in.bilinear(),"actual native static marker texture descriptor");
                    need(prefix.invoke(null,in.location().getPath()).equals("textures/effect/raw-native-marker.png"),"actual native static texture resolver");
                    staticInputs++;
                }else throw new AssertionError("unknown source input");
            }
            available.add(pass.outputTarget());
            var pipeline=RenderPipeline.builder(RenderPipelines.POST_PROCESSING_SNIPPET).withLocation(id("cim:private_relay_"+p))
               .withVertexShader(pass.vertexShaderId()).withFragmentShader(pass.fragmentShaderId())
               .withColorTargetState(ColorTargetState.DEFAULT).build();
            need(pipeline.getDepthStencilState()==null,"native pass no depth state");
            var color=pipeline.getColorTargetStates().getFirst();
            need(color.blendFunction().isEmpty()&&color.format()==GpuFormat.RGBA8_UNORM&&color.writeMask()==ColorTargetState.WRITE_ALL,"native color copy exact format/state");
        }
        var rb=c.internalTargets().get(id("cim:readback"));
        need(rb.width().orElseThrow()==128&&rb.height().orElseThrow()==128&&!rb.persistent(),"actual readback target size, same-frame not history");
        need(targetEdges==11&&depths==2&&staticInputs==2,"exact target/depth/source edges");
        System.out.println("PASS: actual original stock PostChainCodec roundtrip, seven native pass descriptors no depth-stencil and exact RGBA8 no-blend color; "+targetEdges+" no-alias available target edges; "+depths+" main depth inputs; "+staticInputs+" exact immutable static source TextureInput; 128x128 same-frame readback. CPU metadata only, no dynamic map or GPU.");
    }
}
