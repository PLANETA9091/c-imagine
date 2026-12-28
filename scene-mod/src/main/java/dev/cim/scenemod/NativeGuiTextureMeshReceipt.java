package dev.cim.scenemod;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import dev.cim.scenemod.mixin.GuiAtlasAnimationAccessor;
import dev.cim.scenemod.mixin.GuiTextureIdAccessor;
import dev.cim.scenemod.mixin.GuiTextureManagerAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.SimpleTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL33;
import org.lwjgl.opengl.GL45;
import org.lwjgl.opengl.GL;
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

/** Capture source original registered GUI resource-texture triangles, not
 * framebuffer images. Dynamic/unverified and custom shader resources are
 * explicitly unhandled instead of being silently replaced with screenshots. */
final class NativeGuiTextureMeshReceipt {
    private static final boolean ENABLED=Boolean.getBoolean("cim.nativeGui.captureTextures");
    private static final Map<AbstractTexture,Map<String,Object>> staticPages=new IdentityHashMap<>();
    private static final Map<AbstractTexture,Map<String,Object>> framePages=new IdentityHashMap<>();
    private static final List<Map<String,Object>> draws=new ArrayList<>();
    private static final Map<String,Integer> gaps=new HashMap<>(),formats=new HashMap<>();
    private static Map<String,Object> last=Map.of("enabled",false);
    private static int vertices;
    private static long writtenBytes;
    private NativeGuiTextureMeshReceipt(){}
    static boolean enabled(){return ENABLED;}
    static void begin(){draws.clear();gaps.clear();formats.clear();framePages.clear();vertices=0;}
    static void end(){last=Map.of("enabled",ENABLED,"batches",List.copyOf(draws),"gaps",Map.copyOf(gaps),"formats",Map.copyOf(formats),"vertices",vertices);}
    static Map<String,Object> snapshot(){return last;}
    private static void gap(String reason){gaps.merge(reason,1,Integer::sum);}
    static void observeFormat(MeshData mesh){
        if(ENABLED)formats.merge(mesh.drawState().format().toString(),1,Integer::sum);
    }
    static void draw(MeshData mesh,int order,Map<String,Object> transform,Map<String,Object> drawState){
        if(!ENABLED)return;
        var state=mesh.drawState();var f=state.format();
        boolean colored=f.equals(DefaultVertexFormat.POSITION_TEX_COLOR);
        if(!colored&&!f.equals(DefaultVertexFormat.POSITION_TEX))return;
        var shader=RenderSystem.getShader();String name=shader==null?"":shader.getName();
        if(!name.equals("position_tex")&&!name.equals("position_tex_color")&&!name.equals("rendertype_glint")){gap("unsupported_textured_shader:"+name);return;}
        int id=RenderSystem.getShaderTexture(0),count=state.vertexCount();
        if(count<1||count>32768-vertices||draws.size()>=256){gap("texture_mesh_limit");return;}
        var textures=((GuiTextureManagerAccessor)Minecraft.getInstance().getTextureManager()).cimscene$registeredTextures();
        AbstractTexture texture=null;ResourceLocation resource=null;
        for(var e:textures.entrySet())if(((GuiTextureIdAccessor)e.getValue()).cimscene$existingId()==id){texture=e.getValue();resource=e.getKey();break;}
        if(texture==null){gap("unregistered_texture");return;}
        // A resource texture or actual stitched resource atlas only. Never accept
        // arbitrary DynamicTexture or a texture attached to a render/framebuffer target.
        var mc=Minecraft.getInstance();boolean animated=false;
        if(texture instanceof TextureAtlas atlas)animated=!((GuiAtlasAnimationAccessor)atlas).cimscene$animatedTextures().isEmpty();
        else if(texture.getClass()!=SimpleTexture.class||mc.getResourceManager().getResource(resource).isEmpty()){
            gap("unverified_texture_type:"+texture.getClass().getName());return;
        }
        try{
            Map<String,Object> page=page(texture,resource,id,animated);if(page==null)return;
            int stride=f.getVertexSize(),p=f.getOffset(VertexFormatElement.POSITION),u=f.getOffset(VertexFormatElement.UV0),
                    c=colored?f.getOffset(VertexFormatElement.COLOR):0;
            var bytes=mesh.vertexBuffer().duplicate().order(ByteOrder.nativeOrder());
            List<List<Number>> data=new ArrayList<>(count);
            for(int i=0;i<count;i++){
                int o=bytes.position()+i*stride;
                float x=bytes.getFloat(o+p),y=bytes.getFloat(o+p+4),z=bytes.getFloat(o+p+8),s=bytes.getFloat(o+u),t=bytes.getFloat(o+u+4);
                if(!Float.isFinite(x)||!Float.isFinite(y)||!Float.isFinite(z)||!Float.isFinite(s)||!Float.isFinite(t)){gap("nonfinite_texture_vertex");return;}
                data.add(List.of(x,y,z,colored?bytes.get(o+c)&255:255,colored?bytes.get(o+c+1)&255:255,
                        colored?bytes.get(o+c+2)&255:255,colored?bytes.get(o+c+3)&255:255,s,t));
            }
            vertices+=count;
            var row=new java.util.LinkedHashMap<String,Object>();row.put("order",order);row.put("shader",name);row.put("mode",state.mode().name());row.put("page",page);row.put("vertices",List.copyOf(data));
            row.put("drawTransform",transform);row.put("drawState",drawState);row.put("shaderColor",RenderSystem.getShaderColor().clone());
            row.put("blend",GL11.glIsEnabled(GL11.GL_BLEND));row.put("depthTest",GL11.glIsEnabled(GL11.GL_DEPTH_TEST));
            if(name.equals("rendertype_glint")){
                row.put("textureMatrix",RenderSystem.getTextureMatrix().get(new float[16]));row.put("glintAlpha",RenderSystem.getShaderGlintAlpha());
                row.put("fogStart",Float.toString(RenderSystem.getShaderFogStart()));row.put("fogEnd",Float.toString(RenderSystem.getShaderFogEnd()));row.put("fogShape",RenderSystem.getShaderFogShape().name());
                row.put("cull",GL11.glIsEnabled(GL11.GL_CULL_FACE));row.put("cullMode",GL11.glGetInteger(GL11.GL_CULL_FACE_MODE));row.put("frontFace",GL11.glGetInteger(GL11.GL_FRONT_FACE));
            }
            draws.add(Map.copyOf(row));
        }catch(Exception e){gap("texture_resource_capture_"+e.getClass().getSimpleName());}
    }
    private static Map<String,Object> page(AbstractTexture texture,ResourceLocation resource,int id,boolean animated)throws Exception{
        var cache=animated?framePages:staticPages;
        if(cache.containsKey(texture))return cache.get(texture);
        if(!GL.getCapabilities().OpenGL45||GL11.glGetInteger(GL21.GL_PIXEL_PACK_BUFFER_BINDING)!=0
                ||GL11.glGetInteger(GL11.GL_PACK_ROW_LENGTH)!=0||GL11.glGetInteger(GL11.GL_PACK_SKIP_ROWS)!=0
                ||GL11.glGetInteger(GL11.GL_PACK_SKIP_PIXELS)!=0||GL11.glGetInteger(GL12.GL_PACK_IMAGE_HEIGHT)!=0
                ||GL11.glGetInteger(GL12.GL_PACK_SKIP_IMAGES)!=0||GL11.glGetInteger(GL11.GL_PACK_ALIGNMENT)>4){gap("texture_readback_state_unsupported");return null;}
        int width=GL45.glGetTextureLevelParameteri(id,0,GL11.GL_TEXTURE_WIDTH),height=GL45.glGetTextureLevelParameteri(id,0,GL11.GL_TEXTURE_HEIGHT);
        if(width<1||height<1||width>2048||height>2048){gap("texture_size_bound:"+resource);return null;}
        var buf=MemoryUtil.memAlloc(width*height*4);byte[] raw=new byte[width*height*4];
        try{GL45.glGetTextureImage(id,0,GL11.GL_RGBA,GL11.GL_UNSIGNED_BYTE,buf);buf.get(raw);}finally{MemoryUtil.memFree(buf);}
        String hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw));
        Path output=Path.of(System.getProperty("cim.nativeGui.proof",System.getProperty("cim.ponder.proof"))).toAbsolutePath().getParent().resolve("native-gui-textures");Files.createDirectories(output);
        Path file=output.resolve(hash+".rgba");
        if(!Files.exists(file)){if(writtenBytes+raw.length>128L*1024*1024){gap("texture_capture_disk_bound");return null;}Files.write(file,raw);writtenBytes+=raw.length;}
        var metadata=new java.util.LinkedHashMap<String,Object>();metadata.put("resource",resource.toString());metadata.put("class",texture.getClass().getName());
        metadata.put("sha256",hash);metadata.put("width",width);metadata.put("height",height);metadata.put("animated",animated);
        metadata.put("internalFormat",GL45.glGetTextureLevelParameteri(id,0,GL11.GL_TEXTURE_INTERNAL_FORMAT));
        metadata.put("minFilter",GL45.glGetTextureParameteri(id,GL11.GL_TEXTURE_MIN_FILTER));metadata.put("magFilter",GL45.glGetTextureParameteri(id,GL11.GL_TEXTURE_MAG_FILTER));
        metadata.put("wrapS",GL45.glGetTextureParameteri(id,GL11.GL_TEXTURE_WRAP_S));metadata.put("wrapT",GL45.glGetTextureParameteri(id,GL11.GL_TEXTURE_WRAP_T));
        metadata.put("swizzle",List.of(GL45.glGetTextureParameteri(id,GL33.GL_TEXTURE_SWIZZLE_R),GL45.glGetTextureParameteri(id,GL33.GL_TEXTURE_SWIZZLE_G),GL45.glGetTextureParameteri(id,GL33.GL_TEXTURE_SWIZZLE_B),GL45.glGetTextureParameteri(id,GL33.GL_TEXTURE_SWIZZLE_A)));
        metadata.put("encoding","GL_RGBA_UNSIGNED_BYTE");var result=Map.copyOf(metadata);cache.put(texture,result);return result;
    }
}
