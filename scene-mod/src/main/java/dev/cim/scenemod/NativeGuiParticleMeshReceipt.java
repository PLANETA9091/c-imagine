package dev.cim.scenemod;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import dev.cim.scenemod.mixin.GuiTextureIdAccessor;
import dev.cim.scenemod.mixin.GuiTextureManagerAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlas;
import org.lwjgl.opengl.GL11;
import java.nio.ByteOrder;
import java.util.*;

/** Actual native particle draw inside a mod screen, with original atlas UV,
 * per-vertex light and draw state. Neither screenshots nor synthetic particles. */
final class NativeGuiParticleMeshReceipt {
    private static final boolean ENABLED=Boolean.getBoolean("cim.nativeGui.captureParticleMeshes");
    private static final List<Map<String,Object>> batches=new ArrayList<>();
    private static final Map<String,Integer> gaps=new HashMap<>();
    private static Map<String,Object> last=Map.of("enabled",false);
    private static int buffers,vertices;
    static boolean enabled(){return ENABLED;}
    static void begin(){batches.clear();gaps.clear();buffers=vertices=0;}
    static void end(){last=Map.of("enabled",ENABLED,"buffers",buffers,"vertices",vertices,"batches",List.copyOf(batches),"gaps",Map.copyOf(gaps));}
    static Map<String,Object> snapshot(){return last;}
    private static void gap(String s){gaps.merge(s,1,Integer::sum);}
    static void draw(MeshData mesh,int order,Map<String,Object> transform,Map<String,Object> state){
        if(!ENABLED||!mesh.drawState().format().equals(DefaultVertexFormat.PARTICLE))return;
        buffers++;
        var ds=mesh.drawState();var f=ds.format();int count=ds.vertexCount();
        var shader=RenderSystem.getShader();String name=shader==null?"":shader.getName();
        if(!name.equals("particle")||!ds.mode().name().equals("QUADS")||count<1||count%4!=0||count>32768-vertices){gap("unsupported_particle_draw:"+name);return;}
        var textures=((GuiTextureManagerAccessor)Minecraft.getInstance().getTextureManager()).cimscene$registeredTextures();
        int id=RenderSystem.getShaderTexture(0);TextureAtlas atlas=null;
        for(var e:textures.entrySet())if(e.getValue() instanceof TextureAtlas a&&((GuiTextureIdAccessor)a).cimscene$existingId()==id){atlas=a;break;}
        if(atlas==null){gap("native_particle_atlas_unverified");return;}
        try{
            var light=NativeGuiGlyphMeshReceipt.lightmap();if(light==null){gap("native_particle_lightmap_unverified");return;}
            var bytes=mesh.vertexBuffer().duplicate().order(ByteOrder.nativeOrder());
            int stride=f.getVertexSize(),p=f.getOffset(VertexFormatElement.POSITION),u=f.getOffset(VertexFormatElement.UV0),c=f.getOffset(VertexFormatElement.COLOR),l=f.getOffset(VertexFormatElement.UV2);
            List<Map<String,Object>> quads=new ArrayList<>();
            for(int q=0;q<count;q+=4){
                float minU=Float.POSITIVE_INFINITY,maxU=Float.NEGATIVE_INFINITY,minV=minU,maxV=maxU;
                for(int j=0;j<4;j++){int o=bytes.position()+(q+j)*stride;float a=bytes.getFloat(o+u),b=bytes.getFloat(o+u+4);minU=Math.min(minU,a);maxU=Math.max(maxU,a);minV=Math.min(minV,b);maxV=Math.max(maxV,b);}
                var sample=NativeGuiItemBufferReceipt.resolveSample(id,atlas,minU,maxU,minV,maxV);
                if(sample==null){gap("unresolved_native_particle_sprite");return;}
                List<List<Number>> v=new ArrayList<>(4);
                for(int j=0;j<4;j++){
                    int o=bytes.position()+(q+j)*stride;float x=bytes.getFloat(o+p),y=bytes.getFloat(o+p+4),z=bytes.getFloat(o+p+8);
                    float a=sample.u(bytes.getFloat(o+u)),b=sample.v(bytes.getFloat(o+u+4));int lu=bytes.getShort(o+l)&65535,lv=bytes.getShort(o+l+2)&65535;
                    if(!Float.isFinite(x)||!Float.isFinite(y)||!Float.isFinite(z)||!Float.isFinite(a)||!Float.isFinite(b)||lu/16>15||lv/16>15){gap("invalid_particle_vertex");return;}
                    int i=(lv/16*16+lu/16)*4;
                    v.add(List.of(x,y,z,bytes.get(o+c)&255,bytes.get(o+c+1)&255,bytes.get(o+c+2)&255,bytes.get(o+c+3)&255,a,b,lu,lv,light[i]&255,light[i+1]&255,light[i+2]&255,light[i+3]&255));
                }
                quads.add(Map.of("page",sample.page(),"vertices",List.copyOf(v)));
            }
            var row=new LinkedHashMap<String,Object>();row.put("order",order);row.put("shader",name);row.put("mode",ds.mode().name());row.put("quads",quads);row.put("drawTransform",transform);row.put("drawState",state);row.put("shaderColor",RenderSystem.getShaderColor().clone());
            row.put("depthTest",GL11.glIsEnabled(GL11.GL_DEPTH_TEST));row.put("blend",GL11.glIsEnabled(GL11.GL_BLEND));row.put("cull",GL11.glIsEnabled(GL11.GL_CULL_FACE));row.put("cullMode",GL11.glGetInteger(GL11.GL_CULL_FACE_MODE));row.put("frontFace",GL11.glGetInteger(GL11.GL_FRONT_FACE));row.put("fogStart",Float.toString(RenderSystem.getShaderFogStart()));row.put("fogEnd",Float.toString(RenderSystem.getShaderFogEnd()));row.put("fogColor",RenderSystem.getShaderFogColor().clone());row.put("fogShape",RenderSystem.getShaderFogShape().name());
            vertices+=count;batches.add(Map.copyOf(row));
        }catch(Exception e){gap("particle_mesh:"+e.getClass().getSimpleName()+":"+e.getMessage());}
    }
}
