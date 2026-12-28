package dev.cim.scenemod;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import dev.cim.scenemod.mixin.GuiTextureManagerAccessor;
import dev.cim.scenemod.mixin.GuiTextureIdAccessor;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL45;
import org.lwjgl.system.MemoryUtil;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Read actual cached native geometry used by screen-embedded scenes. DSA reads
 * original VBO/index buffers and original atlas sprite samples, never a screen
 * framebuffer. The exact native draw order, projection, viewport and lightmap
 * are retained; unsupported shader or source geometry is a named gap. */
public final class NativeCachedGuiMeshReceipt {
    private static final boolean ENABLED=Boolean.getBoolean("cim.nativeGui.captureCachedMeshes");
    private static final List<Map<String,Object>> batches=new ArrayList<>(),clears=new ArrayList<>();
    private static final Map<String,Integer> gaps=new HashMap<>();
    private static int draws,triangles;
    private static Map<String,Object> last=Map.of("enabled",false);
    private NativeCachedGuiMeshReceipt(){}
    static boolean enabled(){return ENABLED;}
    static void begin(){batches.clear();clears.clear();gaps.clear();draws=triangles=0;}
    static void end(){last=Map.of("enabled",ENABLED,"draws",draws,"triangles",triangles,"batches",List.copyOf(batches),"clears",List.copyOf(clears),"gaps",Map.copyOf(gaps));}
    static Map<String,Object> snapshot(){return last;}
    private static void gap(String reason){gaps.merge(reason,1,Integer::sum);}
    private static int[] box(int key){int[] v=new int[4];GL11.glGetIntegerv(key,v);return v;}
    private static byte[] readLightmap(int id){
        if(id<=0||!NativeGuiGlyphMeshReceipt.allowedPack()||GL45.glGetTextureLevelParameteri(id,0,GL11.GL_TEXTURE_WIDTH)!=16||GL45.glGetTextureLevelParameteri(id,0,GL11.GL_TEXTURE_HEIGHT)!=16)throw new IllegalStateException("native scene lightmap is not a 16x16 texture");
        var b=MemoryUtil.memAlloc(1024);try{GL45.glGetTextureImage(id,0,GL11.GL_RGBA,GL11.GL_UNSIGNED_BYTE,b);byte[] a=new byte[1024];b.get(a);return a;}finally{MemoryUtil.memFree(b);}
    }
    private static float[] light(byte[] page,int u,int v,int filter){
        float x=Math.max(.5f,Math.min(15.5f,u/16f))-.5f,y=Math.max(.5f,Math.min(15.5f,v/16f))-.5f;
        int a=(int)Math.floor(x),b=(int)Math.floor(y);float fx=x-a,fy=y-b;float[] result=new float[4];
        for(int c=0;c<4;c++){
            if(filter==GL11.GL_NEAREST){int i=Math.min(15,Math.round(y))*16+Math.min(15,Math.round(x));result[c]=(page[i*4+c]&255)/255f;}
            else {int x1=Math.min(a+1,15),y1=Math.min(b+1,15);float p00=(page[(b*16+a)*4+c]&255)/255f,p10=(page[(b*16+x1)*4+c]&255)/255f,p01=(page[(y1*16+a)*4+c]&255)/255f,p11=(page[(y1*16+x1)*4+c]&255)/255f;result[c]=(p00+(p10-p00)*fx)*(1-fy)+(p01+(p11-p01)*fx)*fy;}
        }
        return result;
    }
    static void depthClear(int order,int mask){
        if(!ENABLED||(mask&GL11.GL_DEPTH_BUFFER_BIT)==0)return;
        var w=Minecraft.getInstance().getWindow();int[] vp=box(GL11.GL_VIEWPORT);
        // Observe guide scene-local clears, not generic world/post-processing
        // offscreen clears. A real depth clear respects the current scissor.
        if(vp[2]==w.getWidth()&&vp[3]==w.getHeight())return;
        if(mask!=GL11.GL_DEPTH_BUFFER_BIT||!GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK)){gap("unsupported_scene_clear");return;}
        boolean scissor=GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);int[] box=scissor?box(GL11.GL_SCISSOR_BOX):new int[]{0,0,w.getWidth(),w.getHeight()};
        clears.add(Map.of("order",order,"box",box,"framebuffer",List.of(w.getWidth(),w.getHeight()),"depth",GL11.glGetFloat(GL11.GL_DEPTH_CLEAR_VALUE)));
    }
    static void draw(int order,int vbo,int elements,VertexFormat format,VertexFormat.IndexType indexType,ShaderInstance shader,Map<String,Object> transform,Map<String,Object> state){
        if(!ENABLED||!format.equals(DefaultVertexFormat.BLOCK))return;
        draws++;String name=shader.getName();
        if(!List.of("rendertype_solid","rendertype_cutout","rendertype_cutout_mipped","rendertype_translucent").contains(name)){gap("unsupported_cached_shader:"+name);return;}
        if(elements<1||elements%3!=0||elements>65536||triangles+elements/3>32768){gap("cached_index_bound");return;}
        ByteBuffer vb=null,ib=null;
        try{
            int ebo=GL11.glGetInteger(GL15.GL_ELEMENT_ARRAY_BUFFER_BINDING),stride=format.getVertexSize();
            if(vbo<=0||ebo<=0||indexType==null)throw new IllegalStateException("unbound cached vertex/index buffer");
            int size=GL45.glGetNamedBufferParameteri(vbo,GL15.GL_BUFFER_SIZE),indexSize=elements*indexType.bytes;
            if(size<stride||size>8*1024*1024||size%stride!=0||GL45.glGetNamedBufferParameteri(ebo,GL15.GL_BUFFER_SIZE)<indexSize)throw new IllegalStateException("cached buffer size");
            vb=MemoryUtil.memAlloc(size).order(ByteOrder.nativeOrder());ib=MemoryUtil.memAlloc(indexSize).order(ByteOrder.nativeOrder());
            GL45.glGetNamedBufferSubData(vbo,0,vb);GL45.glGetNamedBufferSubData(ebo,0,ib);
            int id=RenderSystem.getShaderTexture(0);TextureAtlas atlas=null;
            var textures=((GuiTextureManagerAccessor)Minecraft.getInstance().getTextureManager()).cimscene$registeredTextures();
            for(var e:textures.entrySet())if(e.getValue() instanceof TextureAtlas a&&((GuiTextureIdAccessor)a).cimscene$existingId()==id){atlas=a;break;}
            if(atlas==null)throw new IllegalStateException("cached mesh atlas not verified");
            int lightId=RenderSystem.getShaderTexture(2);byte[] light=readLightmap(lightId);
            int filter=GL45.glGetTextureParameteri(lightId,GL11.GL_TEXTURE_MAG_FILTER),minLight=GL45.glGetTextureParameteri(lightId,GL11.GL_TEXTURE_MIN_FILTER);
            if(filter!=minLight||(filter!=GL11.GL_LINEAR&&filter!=GL11.GL_NEAREST))throw new IllegalStateException("native scene light filter unsupported");
            float[] chunk={0,0,0};if(shader.CHUNK_OFFSET!=null){var f=shader.CHUNK_OFFSET.getFloatBuffer();for(int i=0;i<3;i++)chunk[i]=f.get(i);}
            int p=format.getOffset(VertexFormatElement.POSITION),c=format.getOffset(VertexFormatElement.COLOR),uv=format.getOffset(VertexFormatElement.UV0),l=format.getOffset(VertexFormatElement.UV2);
            List<Map<String,Object>> nativeTriangles=new ArrayList<>(elements/3);
            for(int i=0;i<elements;i+=3){
                int[] offsets=new int[3];float minU=Float.POSITIVE_INFINITY,maxU=Float.NEGATIVE_INFINITY,minV=minU,maxV=maxU;
                for(int j=0;j<3;j++){int idx=indexType==VertexFormat.IndexType.SHORT?ib.getShort((i+j)*2)&65535:ib.getInt((i+j)*4);if(idx<0||idx>=size/stride)throw new IllegalStateException("cached index outside vertex buffer");int o=idx*stride;offsets[j]=o;float u=vb.getFloat(o+uv),v=vb.getFloat(o+uv+4);minU=Math.min(minU,u);maxU=Math.max(maxU,u);minV=Math.min(minV,v);maxV=Math.max(maxV,v);}
                TextureAtlasSprite sprite=null;for(var s:atlas.getTextures().values())if(minU>=s.getU0()-1e-7f&&maxU<=s.getU1()+1e-7f&&minV>=s.getV0()-1e-7f&&maxV<=s.getV1()+1e-7f){if(sprite!=null&&sprite!=s)throw new IllegalStateException("ambiguous cached sprite");sprite=s;}
                if(sprite==null)throw new IllegalStateException("unresolved cached sprite");var page=NativeGuiItemBufferReceipt.spritePage(id,sprite);if(page==null)throw new IllegalStateException("cached sprite missing");
                var vs=new ArrayList<List<Number>>(3);for(int o:offsets){float x=vb.getFloat(o+p)+chunk[0],y=vb.getFloat(o+p+4)+chunk[1],z=vb.getFloat(o+p+8)+chunk[2];float u=(vb.getFloat(o+uv)-sprite.getU0())/(sprite.getU1()-sprite.getU0()),v=(vb.getFloat(o+uv+4)-sprite.getV0())/(sprite.getV1()-sprite.getV0());int lu=vb.getShort(o+l)&65535,lv=vb.getShort(o+l+2)&65535;float[] lf=light(light,lu,lv,filter);
                    if(!Float.isFinite(x)||!Float.isFinite(y)||!Float.isFinite(z)||!Float.isFinite(u)||!Float.isFinite(v))throw new IllegalStateException("nonfinite cached vertex");
                    vs.add(List.of(x,y,z,vb.get(o+c)&255,vb.get(o+c+1)&255,vb.get(o+c+2)&255,vb.get(o+c+3)&255,u,v,lu,lv,lf[0],lf[1],lf[2],lf[3]));}
                nativeTriangles.add(Map.of("page",page,"vertices",List.copyOf(vs)));
            }
            var b=new LinkedHashMap<String,Object>();b.put("order",order);b.put("shader",name);b.put("mode","TRIANGLES");b.put("triangles",nativeTriangles);b.put("drawTransform",transform);b.put("drawState",state);b.put("shaderColor",RenderSystem.getShaderColor().clone());b.put("blend",GL11.glIsEnabled(GL11.GL_BLEND));b.put("depthTest",GL11.glIsEnabled(GL11.GL_DEPTH_TEST));b.put("cull",GL11.glIsEnabled(GL11.GL_CULL_FACE));b.put("cullMode",GL11.glGetInteger(GL11.GL_CULL_FACE_MODE));b.put("frontFace",GL11.glGetInteger(GL11.GL_FRONT_FACE));b.put("samplerMin",GL45.glGetTextureParameteri(id,GL11.GL_TEXTURE_MIN_FILTER));b.put("samplerMag",GL45.glGetTextureParameteri(id,GL11.GL_TEXTURE_MAG_FILTER));b.put("fogStart",Float.toString(RenderSystem.getShaderFogStart()));b.put("fogColor",RenderSystem.getShaderFogColor().clone());b.put("chunkOffset",chunk);b.put("lightmapFilter",filter);b.put("lightmapRGBA",java.util.HexFormat.of().formatHex(light));triangles+=nativeTriangles.size();batches.add(Map.copyOf(b));
        }catch(Exception e){gap("cached_native_mesh:"+e.getMessage());}finally{if(vb!=null)MemoryUtil.memFree(vb);if(ib!=null)MemoryUtil.memFree(ib);}
    }
}
