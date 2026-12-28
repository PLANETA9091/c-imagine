package dev.cim.scenemod;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import dev.cim.scenemod.mixin.GuiTextureIdAccessor;
import dev.cim.scenemod.mixin.GuiTextureManagerAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL33;
import org.lwjgl.opengl.GL45;
import org.lwjgl.system.MemoryUtil;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** Actual native GUI item vertex-buffer draw. Extract only the referenced
 * source resource sprites, never the active framebuffer or an item icon image. */
final class NativeGuiItemBufferReceipt {
    private static final boolean ENABLED=Boolean.getBoolean("cim.nativeGui.captureItemMeshes");
    private static final Map<TextureAtlasSprite,Map<String,Object>> framePages=new IdentityHashMap<>();
    private static final List<Map<String,Object>> batches=new ArrayList<>();
    private static final Map<String,Integer> gaps=new HashMap<>();
    private static Map<String,Object> last=Map.of("enabled",false);
    private static int buffers,vertices;
    private static long writtenBytes;
    private NativeGuiItemBufferReceipt(){}
    static boolean enabled(){return ENABLED;}
    static void begin(){batches.clear();gaps.clear();framePages.clear();buffers=vertices=0;}
    static void end(){last=Map.of("enabled",ENABLED,"buffers",buffers,"vertices",vertices,"batches",List.copyOf(batches),"gaps",Map.copyOf(gaps));}
    static Map<String,Object> snapshot(){return last;}
    private static void gap(String reason){gaps.merge(reason,1,Integer::sum);}
    private static final java.lang.reflect.Field LIGHTS=field();
    private static java.lang.reflect.Field field(){
        if(!ENABLED)return null;
        try{var value=RenderSystem.class.getDeclaredField("shaderLightDirections");return value.trySetAccessible()?value:null;}
        catch(ReflectiveOperationException error){return null;}
    }
    static void draw(MeshData mesh,int order,Map<String,Object> transform,Map<String,Object> drawState){
        if(!ENABLED||!mesh.drawState().format().equals(DefaultVertexFormat.NEW_ENTITY))return;
        buffers++;
        var state=mesh.drawState();var format=state.format();int count=state.vertexCount();
        var shader=RenderSystem.getShader();String shaderName=shader==null?"":shader.getName();
        if(state.mode()!=com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS||count<1||count%4!=0||count>32768-vertices){gap("item_mesh_format_or_limit");return;}
        var textures=((GuiTextureManagerAccessor)Minecraft.getInstance().getTextureManager()).cimscene$registeredTextures();
        int id=RenderSystem.getShaderTexture(0);TextureAtlas atlas=null;
        for(var e:textures.entrySet())if(e.getValue() instanceof TextureAtlas a&&((GuiTextureIdAccessor)a).cimscene$existingId()==id){atlas=a;break;}
        if(atlas==null){gap("item_texture_not_native_atlas");return;}
        try{
            if(LIGHTS==null){gap("native_item_light_directions_unavailable");return;}
            var lights=(Vector3f[])LIGHTS.get(null);if(lights==null||lights.length!=2||lights[0]==null||lights[1]==null){gap("native_item_light_directions_invalid");return;}
            var lightmap=NativeGuiGlyphMeshReceipt.lightmap();if(lightmap==null){gap("native_item_lightmap_unverified");return;}
            var bytes=mesh.vertexBuffer().duplicate().order(ByteOrder.nativeOrder());
            int stride=format.getVertexSize(),p=format.getOffset(VertexFormatElement.POSITION),c=format.getOffset(VertexFormatElement.COLOR),
                    uv=format.getOffset(VertexFormatElement.UV0),overlay=format.getOffset(VertexFormatElement.UV1),l=format.getOffset(VertexFormatElement.UV2),normal=format.getOffset(VertexFormatElement.NORMAL);
            List<Map<String,Object>> quads=new ArrayList<>(count/4);
            for(int q=0;q<count;q+=4){
                float minU=Float.POSITIVE_INFINITY,maxU=Float.NEGATIVE_INFINITY,minV=minU,maxV=maxU;
                for(int j=0;j<4;j++){int o=bytes.position()+(q+j)*stride;float u=bytes.getFloat(o+uv),v=bytes.getFloat(o+uv+4);minU=Math.min(minU,u);maxU=Math.max(maxU,u);minV=Math.min(minV,v);maxV=Math.max(maxV,v);}
                var sample=resolveSample(id,atlas,minU,maxU,minV,maxV);
                if(sample==null){gap("unresolved_item_sprite");return;}
                var page=sample.page();
                List<List<Number>> verts=new ArrayList<>(4);
                for(int j=0;j<4;j++){
                    int o=bytes.position()+(q+j)*stride;float x=bytes.getFloat(o+p),y=bytes.getFloat(o+p+4),z=bytes.getFloat(o+p+8);
                    float u=sample.u(bytes.getFloat(o+uv)),v=sample.v(bytes.getFloat(o+uv+4));
                    int lu=bytes.getShort(o+l)&65535,lv=bytes.getShort(o+l+2)&65535;
                    if(lu/16>15||lv/16>15||!Float.isFinite(x)||!Float.isFinite(y)||!Float.isFinite(z)||!Float.isFinite(u)||!Float.isFinite(v)){gap("invalid_item_vertex");return;}
                    int i=(lv/16*16+lu/16)*4;
                    verts.add(List.of(x,y,z,bytes.get(o+c)&255,bytes.get(o+c+1)&255,bytes.get(o+c+2)&255,bytes.get(o+c+3)&255,u,v,
                            lu,lv,lightmap[i]&255,lightmap[i+1]&255,lightmap[i+2]&255,lightmap[i+3]&255,
                            Math.max(-1f,bytes.get(o+normal)/127f),Math.max(-1f,bytes.get(o+normal+1)/127f),Math.max(-1f,bytes.get(o+normal+2)/127f),
                            bytes.getShort(o+overlay)&65535,bytes.getShort(o+overlay+2)&65535));
                }
                quads.add(Map.of("page",page,"vertices",List.copyOf(verts)));
            }
            vertices+=count;
            var row=new java.util.LinkedHashMap<String,Object>();row.put("order",order);row.put("shader",shaderName);row.put("mode",state.mode().name());row.put("quads",quads);
            row.put("drawTransform",transform);row.put("drawState",drawState);row.put("shaderColor",RenderSystem.getShaderColor().clone());
            row.put("depthTest",GL11.glIsEnabled(GL11.GL_DEPTH_TEST));row.put("blend",GL11.glIsEnabled(GL11.GL_BLEND));
            row.put("cull",GL11.glIsEnabled(GL11.GL_CULL_FACE));row.put("cullMode",GL11.glGetInteger(GL11.GL_CULL_FACE_MODE));row.put("frontFace",GL11.glGetInteger(GL11.GL_FRONT_FACE));
            row.put("lightDirections",List.of(List.of(lights[0].x,lights[0].y,lights[0].z),List.of(lights[1].x,lights[1].y,lights[1].z)));
            row.put("fogStart",Float.toString(RenderSystem.getShaderFogStart()));row.put("fogEnd",Float.toString(RenderSystem.getShaderFogEnd()));row.put("fogShape",RenderSystem.getShaderFogShape().name());
            row.put("fogColor",RenderSystem.getShaderFogColor().clone());batches.add(row);
        }catch(Exception e){gap("item_buffer_"+e.getClass().getSimpleName()+":"+e.getMessage());}
    }
    /** Atlas aliases with identical pixel/UV bounds are the same sampled data.
     * Never choose between distinct overlapping or edge-touching rectangles. */
    static TextureAtlasSprite resolveSprite(TextureAtlas atlas,float minU,float maxU,float minV,float maxV){
        TextureAtlasSprite found=null;
        for(var s:atlas.getTextures().values())if(minU>=s.getU0()-1e-7f&&maxU<=s.getU1()+1e-7f&&minV>=s.getV0()-1e-7f&&maxV<=s.getV1()+1e-7f){
            if(found!=null&&found!=s){
                if(found.getX()!=s.getX()||found.getY()!=s.getY()||found.contents().width()!=s.contents().width()||found.contents().height()!=s.contents().height()
                   ||found.getU0()!=s.getU0()||found.getU1()!=s.getU1()||found.getV0()!=s.getV0()||found.getV1()!=s.getV1())
                    return null;
                if(found.contents().name().toString().compareTo(s.contents().name().toString())<=0)continue;
            }
            found=s;
        }
        return found;
    }
    record TextureSample(Map<String,Object> page,float u0,float v0,float du,float dv){
        float u(float value){return (value-u0)/du;}
        float v(float value){return (value-v0)/dv;}
    }
    static TextureSample resolveSample(int id,TextureAtlas atlas,float minU,float maxU,float minV,float maxV)throws Exception{
        var sprite=resolveSprite(atlas,minU,maxU,minV,maxV);
        if(sprite!=null){var page=spritePage(id,sprite);return page==null?null:new TextureSample(page,sprite.getU0(),sprite.getV0(),sprite.getU1()-sprite.getU0(),sprite.getV1()-sprite.getV0());}
        // A degenerate UV on an atlas seam has no unique logical sprite. Read
        // the actual native resource texels on both sides, preserving the
        // original atlas coordinates. Never assign a neighboring sprite.
        if(!Float.isFinite(minU)||!Float.isFinite(minV)||minU<0||minV<0||maxU>1||maxV>1||minU!=maxU||minV!=maxV)return null;
        int aw=GL45.glGetTextureLevelParameteri(id,0,GL11.GL_TEXTURE_WIDTH),ah=GL45.glGetTextureLevelParameteri(id,0,GL11.GL_TEXTURE_HEIGHT);
        if(aw<2||ah<2||!NativeGuiGlyphMeshReceipt.allowedPack())return null;
        int x=Math.max(0,Math.min(aw-2,(int)Math.floor(minU*aw-.5f))),y=Math.max(0,Math.min(ah-2,(int)Math.floor(minV*ah-.5f)));
        // Keep the original sampler; 2x2 covers base-level nearest/linear footprint.
        // Mipped rendering remains separately unsupported by the target comparator.
        var page=readPage(id,x,y,2,2,"native_atlas_region",atlas.location().toString());
        return page==null?null:new TextureSample(page,x/(float)aw,y/(float)ah,2f/aw,2f/ah);
    }
    static Map<String,Object> spritePage(int id,TextureAtlasSprite s)throws Exception{
        if(framePages.containsKey(s)){
            // Texture bytes are stable within this frame, but RenderType changes
            // atlas sampling (mipped scene vs nonmipped GUI) between draws.
            var cached=new java.util.LinkedHashMap<>(framePages.get(s));
            cached.put("minFilter",GL45.glGetTextureParameteri(id,GL11.GL_TEXTURE_MIN_FILTER));
            cached.put("magFilter",GL45.glGetTextureParameteri(id,GL11.GL_TEXTURE_MAG_FILTER));
            return Map.copyOf(cached);
        }
        if(!NativeGuiGlyphMeshReceipt.allowedPack()){gap("item_sprite_readback_state");return null;}
        int w=s.contents().width(),h=s.contents().height();if(w<1||h<1||w>512||h>512){gap("item_sprite_size_bound");return null;}
        int aw=GL45.glGetTextureLevelParameteri(id,0,GL11.GL_TEXTURE_WIDTH),ah=GL45.glGetTextureLevelParameteri(id,0,GL11.GL_TEXTURE_HEIGHT);
        if(s.getX()<0||s.getY()<0||s.getX()+w>aw||s.getY()+h>ah){gap("item_sprite_outside_native_atlas");return null;}
        var result=readPage(id,s.getX(),s.getY(),w,h,s.contents().name().toString(),s.atlasLocation().toString());
        if(result!=null)framePages.put(s,result);return result;
    }
    private static Map<String,Object> readPage(int id,int x,int y,int w,int h,String resource,String atlas)throws Exception{
        var buf=MemoryUtil.memAlloc(w*h*4);byte[] raw=new byte[w*h*4];
        try{GL45.glGetTextureSubImage(id,0,x,y,0,w,h,1,GL11.GL_RGBA,GL11.GL_UNSIGNED_BYTE,buf);buf.get(raw);}finally{MemoryUtil.memFree(buf);}
        String hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw));
        Path output=Path.of(System.getProperty("cim.nativeGui.proof",System.getProperty("cim.ponder.proof",System.getProperty("cim.nativeParticleCatalog")))).toAbsolutePath().getParent().resolve("native-item-sprites");Files.createDirectories(output);
        Path file=output.resolve(hash+".rgba");if(!Files.exists(file)){if(writtenBytes+raw.length>32L*1024*1024){gap("item_sprite_capture_bound");return null;}Files.write(file,raw);writtenBytes+=raw.length;}
        var row=new java.util.LinkedHashMap<String,Object>();row.put("resource",resource);row.put("atlas",atlas);row.put("sha256",hash);row.put("width",w);row.put("height",h);row.put("atlasOrigin",List.of(x,y));
        row.put("swizzle",List.of(GL45.glGetTextureParameteri(id,GL33.GL_TEXTURE_SWIZZLE_R),GL45.glGetTextureParameteri(id,GL33.GL_TEXTURE_SWIZZLE_G),GL45.glGetTextureParameteri(id,GL33.GL_TEXTURE_SWIZZLE_B),GL45.glGetTextureParameteri(id,GL33.GL_TEXTURE_SWIZZLE_A)));
        row.put("internalFormat",GL45.glGetTextureLevelParameteri(id,0,GL11.GL_TEXTURE_INTERNAL_FORMAT));row.put("minFilter",GL45.glGetTextureParameteri(id,GL11.GL_TEXTURE_MIN_FILTER));row.put("magFilter",GL45.glGetTextureParameteri(id,GL11.GL_TEXTURE_MAG_FILTER));row.put("encoding","GL_RGBA_UNSIGNED_BYTE");
        return Map.copyOf(row);
    }
}
