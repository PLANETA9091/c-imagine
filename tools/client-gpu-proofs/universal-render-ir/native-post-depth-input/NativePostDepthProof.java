import java.nio.file.*;
import java.util.*;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.resource.ResourceHandle;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.*;
import com.mojang.renderpearl.api.textures.*;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.renderer.PostChainConfig;
import net.minecraft.client.renderer.PostPass;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.LevelTargetBundle;
import net.minecraft.resources.Identifier;

/** Native codec, actual TargetInput Java dispatch and actual pipeline metadata.
 * CPU-only sentinel GpuTextureView identities; no physical GPU or game. */
public class NativePostDepthProof {
    static void need(boolean b,String why){if(!b)throw new AssertionError(why);}
    static Identifier id(String s){return Identifier.parse(s);}
    record SentinelView(String name) implements GpuTextureView {
        public boolean isClosed(){return false;}
        public GpuTexture texture(){throw new UnsupportedOperationException("GPU forbidden in CPU identity test");}
        public int baseMipLevel(){return 0;}
        public int mipLevels(){return 1;}
        public int getWidth(int mip){return 720;}
        public int getHeight(int mip){return 405;}
        public void close(){}
    }
    static class SentinelTarget extends RenderTarget {
        SentinelTarget(String name,boolean hasDepth){
            super(name,GpuFormat.RGBA8_UNORM,hasDepth?GpuFormat.D32_FLOAT:null);
            colorTextureView=new SentinelView(name+":color");
            depthTextureView=hasDepth?new SentinelView(name+":depth"):null;
        }
    }
    public static void main(String[] args)throws Exception{
        var c=PostChainConfig.CODEC.parse(JsonOps.INSTANCE,JsonParser.parseString(Files.readString(Path.of(args[0])))).getOrThrow();
        var round=PostChainConfig.CODEC.parse(JsonOps.INSTANCE,PostChainConfig.CODEC.encodeStart(JsonOps.INSTANCE,c).getOrThrow()).getOrThrow();
        need(round.equals(c),"native post codec roundtrip");
        var MAIN=id("minecraft:main");
        var BITS=id("cim:depth_bits");var SWAP=id("cim:depth_probe_swap");
        need(c.passes().size()==3&&c.internalTargets().keySet().equals(Set.of(BITS,SWAP)),"pass and target counts");
        need(PostChain.getReferencedExternalTargets(c).equals(Set.of(MAIN)),"stock external target resolution");
        need(LevelTargetBundle.MAIN_TARGETS.equals(Set.of(MAIN)),"game's requested chain main target authority");
        for(var t:c.internalTargets().values())need(!t.persistent()&&t.width().isEmpty()&&t.height().isEmpty(),"native default framebuffer extent, no history");
        var main=new SentinelTarget("main",true);
        var bits=new SentinelTarget("bits",true);var swap=new SentinelTarget("swap",true);
        Map<Identifier,ResourceHandle<RenderTarget>> targets=Map.of(MAIN,()->main,BITS,()->bits,SWAP,()->swap);
        Identifier[] out={BITS,SWAP,MAIN};
        String[][] names={{"MainDepth"},{"Main","MainDepth","PackedDepth"},{"In"}};
        Identifier[][] refs={{MAIN},{MAIN,MAIN,BITS},{SWAP}};
        boolean[][] depth={{true},{false,true,false},{false}};
        int reads=0,depthReads=0,pipelines=0;
        for(int p=0;p<c.passes().size();p++){
            var pass=c.passes().get(p);
            need(pass.outputTarget().equals(out[p])&&pass.inputs().size()==names[p].length,"exact output/input count");
            need(pass.vertexShaderId().toString().equals("minecraft:core/screenquad"),"native stock screenquad");
            for(int i=0;i<pass.inputs().size();i++){
                var input=(PostChainConfig.TargetInput)pass.inputs().get(i);
                need(input.samplerName().equals(names[p][i])&&input.targetId().equals(refs[p][i])&&
                    input.useDepthBuffer()==depth[p][i]&&!input.bilinear()&&!input.targetId().equals(out[p]),"native target edge");
                var runtime=new PostPass.TargetInput(input.samplerName(),input.targetId(),input.useDepthBuffer(),input.bilinear());
                var target=targets.get(input.targetId()).get();
                var expected=input.useDepthBuffer()?target.getDepthTextureView():target.getColorTextureView();
                need(runtime.texture(targets)==expected,"actual Native TargetInput.texture identity dispatch");
                reads++;if(input.useDepthBuffer())depthReads++;
            }
            // PostChain.createPass starts with this exact native snippet and DEFAULT
            // color target. Shader/sampler layouts do not add a depth stencil state.
            var pipeline=RenderPipeline.builder(RenderPipelines.POST_PROCESSING_SNIPPET)
                .withLocation(id("cim:private_depth_pipeline_"+p))
                .withVertexShader(pass.vertexShaderId()).withFragmentShader(pass.fragmentShaderId())
                .withColorTargetState(ColorTargetState.DEFAULT).build();
            need(pipeline.getDepthStencilState()==null,"native post pipeline must have no depth-test/write state");
            var ts=pipeline.getColorTargetStates();need(ts.size()==1,"only one color output");
            var col=ts.getFirst();
            need(col.blendFunction().isEmpty()&&col.format()==GpuFormat.RGBA8_UNORM&&col.writeMask()==ColorTargetState.WRITE_ALL,"exact RGBA8 unblended full color write");
            pipelines++;
        }
        // Actual native missing-depth behavior: refuse rather than bind color.
        var request=new PostPass.TargetInput("MainDepth",MAIN,true,false);
        boolean missingRejected=false,absentRejected=false;
        try{request.texture(Map.of(MAIN,()->new SentinelTarget("noDepth",false)));}catch(IllegalStateException ok){missingRejected=true;}
        try{request.texture(Map.of());}catch(IllegalStateException ok){absentRejected=true;}
        need(missingRejected&&absentRejected,"native missing depth/target refusals");
        var defaultColor=PostChainConfig.TargetInput.CODEC.parse(JsonOps.INSTANCE,JsonParser.parseString("{\"sampler_name\":\"Default\",\"target\":\"minecraft:main\"}")).getOrThrow();
        need(!defaultColor.useDepthBuffer()&&!defaultColor.bilinear(),"explicit depth is required");
        System.out.println("PASS: native PostChainConfig exact roundtrip; actual PostChain external targets; actual "+reads+" TargetInput texture dispatches including "+depthReads+" explicit depth views; "+pipelines+" native snippet pipeline descriptors no depth state and exact unblended RGBA8; missing depth and target reject. CPU sentinel identity only; no GPU.");
    }
}
