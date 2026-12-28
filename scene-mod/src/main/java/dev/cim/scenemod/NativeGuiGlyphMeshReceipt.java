package dev.cim.scenemod;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import net.minecraft.client.gui.font.FontTexture;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL21;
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

/** Opt-in observer of the native text vertex buffer and actual FontTexture
 * resources, never a world/screen framebuffer or a replacement renderer. */
public final class NativeGuiGlyphMeshReceipt {
    private static final boolean ENABLED=Boolean.getBoolean("cim.ponder.nativeTextMeshes")||Boolean.getBoolean("cim.nativeGui.captureTextMeshes");
    private static final Map<FontTexture,Page> fonts=new IdentityHashMap<>();
    private static final Map<Integer,Page> byId=new HashMap<>();
    private static final List<Map<String,Object>> batches=new ArrayList<>();
    private static final Map<String,Integer> gaps=new HashMap<>();
    private static Map<String,Object> last=Map.of("enabled",false);
    private static int next,vertices;
    private static byte[] lightmap;
    private NativeGuiGlyphMeshReceipt(){}
    private static final class Page {
        final int index,id;
        int version,capturedVersion=-1;
        Map<String,Object> capture;
        Page(int index,int id){this.index=index;this.id=id;}
    }
    public static void glyphAdded(FontTexture texture){
        if(!ENABLED||!RenderSystem.isOnRenderThread())return;
        Page page=fonts.computeIfAbsent(texture,t->{var p=new Page(++next,t.getId());byId.put(p.id,p);return p;});
        page.version++;
    }
    public static void pageClosed(FontTexture texture){
        if(!ENABLED)return;
        var page=fonts.remove(texture);if(page!=null)byId.remove(page.id,page);
    }
    static boolean enabled(){return ENABLED;}
    static void begin(){batches.clear();gaps.clear();vertices=0;lightmap=null;}
    static void end(){last=Map.of("enabled",ENABLED,"batches",List.copyOf(batches),"gaps",Map.copyOf(gaps),"vertices",vertices);}
    static Map<String,Object> snapshot(){return last;}
    private static void gap(String reason){gaps.merge(reason,1,Integer::sum);}
    static void draw(MeshData mesh,int order,Map<String,Object> transform,Map<String,Object> state){
        if(!ENABLED||!mesh.drawState().format().equals(DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP))return;
        var shader=RenderSystem.getShader();String name=shader==null?"":shader.getName();
        if(!name.contains("rendertype_text"))return;
        int id=RenderSystem.getShaderTexture(0);Page page=byId.get(id);
        if(page==null){gap("text_shader_unregistered_font_texture");return;}
        var draw=mesh.drawState();int count=draw.vertexCount();
        if(count<1||count>32768-vertices||batches.size()>=256){gap("text_mesh_limit");return;}
        try{
            var capture=page(page);
            if(capture==null)return;
            var light=lightmap();if(light==null)return;
            var f=draw.format();int stride=f.getVertexSize(),p=f.getOffset(VertexFormatElement.POSITION),
                    c=f.getOffset(VertexFormatElement.COLOR),u=f.getOffset(VertexFormatElement.UV0),l=f.getOffset(VertexFormatElement.UV2);
            var bytes=mesh.vertexBuffer().duplicate().order(ByteOrder.nativeOrder());
            List<List<Number>> data=new ArrayList<>(count);
            for(int i=0;i<count;i++){
                int o=bytes.position()+i*stride;
                float x=bytes.getFloat(o+p),y=bytes.getFloat(o+p+4),z=bytes.getFloat(o+p+8),
                        s=bytes.getFloat(o+u),t=bytes.getFloat(o+u+4);
                if(!Float.isFinite(x)||!Float.isFinite(y)||!Float.isFinite(z)||!Float.isFinite(s)||!Float.isFinite(t)){
                    gap("invalid_text_vertex");return;
                }
                int lu=bytes.getShort(o+l)&65535,lv=bytes.getShort(o+l+2)&65535;
                if(lu/16>15||lv/16>15){gap("invalid_text_lightmap_uv");return;}
                int li=(lv/16*16+lu/16)*4;
                data.add(List.of(x,y,z,bytes.get(o+c)&255,bytes.get(o+c+1)&255,bytes.get(o+c+2)&255,
                        bytes.get(o+c+3)&255,s,t,lu,lv,light[li]&255,light[li+1]&255,light[li+2]&255,light[li+3]&255));
            }
            vertices+=count;
            batches.add(Map.of("order",order,"shader",name,"mode",draw.mode().name(),"page",capture,
                    "vertices",List.copyOf(data),"drawTransform",transform,"drawState",state,
                    "shaderColor",RenderSystem.getShaderColor().clone(),"blend",GL11.glIsEnabled(GL11.GL_BLEND),
                    "depthTest",GL11.glIsEnabled(GL11.GL_DEPTH_TEST)));
        }catch(Exception e){gap("font_capture_"+e.getClass().getSimpleName());}
    }
    private static boolean allowedPack(){
        if(!GL.getCapabilities().OpenGL45){gap("font_capture_requires_dsa");return false;}
        if(GL11.glGetInteger(GL21.GL_PIXEL_PACK_BUFFER_BINDING)!=0||GL11.glGetInteger(GL11.GL_PACK_ROW_LENGTH)!=0
                ||GL11.glGetInteger(GL11.GL_PACK_SKIP_ROWS)!=0||GL11.glGetInteger(GL11.GL_PACK_SKIP_PIXELS)!=0
                ||GL11.glGetInteger(GL12.GL_PACK_IMAGE_HEIGHT)!=0||GL11.glGetInteger(GL12.GL_PACK_SKIP_IMAGES)!=0
                ||GL11.glGetInteger(GL11.GL_PACK_ALIGNMENT)>4){gap("font_capture_nondefault_pack_state");return false;}
        return true;
    }
    private static byte[] lightmap(){
        if(lightmap!=null)return lightmap;
        if(!allowedPack())return null;
        var nativeTexture=((dev.cim.scenemod.mixin.GuiLightTextureAccessor)
                (Object)net.minecraft.client.Minecraft.getInstance().gameRenderer.lightTexture()).cimscene$lightTexture();
        int id=RenderSystem.getShaderTexture(2);
        if(id!=nativeTexture.getId()||GL45.glGetTextureLevelParameteri(id,0,GL11.GL_TEXTURE_WIDTH)!=16
                ||GL45.glGetTextureLevelParameteri(id,0,GL11.GL_TEXTURE_HEIGHT)!=16){gap("native_lightmap_sampler_unverified");return null;}
        var buf=MemoryUtil.memAlloc(16*16*4);byte[] raw=new byte[16*16*4];
        try{GL45.glGetTextureImage(id,0,GL11.GL_RGBA,GL11.GL_UNSIGNED_BYTE,buf);buf.get(raw);}finally{MemoryUtil.memFree(buf);}
        lightmap=raw;return raw;
    }
    private static Map<String,Object> page(Page p)throws Exception{
        if(p.version==p.capturedVersion)return p.capture;
        String proof=System.getProperty("cim.nativeGui.proof",System.getProperty("cim.ponder.proof",""));
        if(proof.isEmpty()){gap("font_capture_output_missing");return null;}
        // Read a verified font resource via DSA, never bind/change an active GL texture.
        // Do not change pixel pack state or risk a partial read with non-default packing.
        if(!allowedPack())return null;
        int w=GL45.glGetTextureLevelParameteri(p.id,0,GL11.GL_TEXTURE_WIDTH),h=GL45.glGetTextureLevelParameteri(p.id,0,GL11.GL_TEXTURE_HEIGHT);
        if(w!=256||h!=256){gap("font_page_size_unhandled");return null;}
        int fmt=GL45.glGetTextureLevelParameteri(p.id,0,GL11.GL_TEXTURE_INTERNAL_FORMAT);
        int min=GL45.glGetTextureParameteri(p.id,GL11.GL_TEXTURE_MIN_FILTER),mag=GL45.glGetTextureParameteri(p.id,GL11.GL_TEXTURE_MAG_FILTER);
        List<Integer> swizzle=List.of(GL45.glGetTextureParameteri(p.id,GL33.GL_TEXTURE_SWIZZLE_R),GL45.glGetTextureParameteri(p.id,GL33.GL_TEXTURE_SWIZZLE_G),
                GL45.glGetTextureParameteri(p.id,GL33.GL_TEXTURE_SWIZZLE_B),GL45.glGetTextureParameteri(p.id,GL33.GL_TEXTURE_SWIZZLE_A));
        var buf=MemoryUtil.memAlloc(w*h*4);byte[] raw=new byte[w*h*4];
        try{GL45.glGetTextureImage(p.id,0,GL11.GL_RGBA,GL11.GL_UNSIGNED_BYTE,buf);buf.get(raw);}finally{MemoryUtil.memFree(buf);}
        String hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw));
        Path output=Path.of(proof).toAbsolutePath().getParent().resolve("native-font-pages");Files.createDirectories(output);
        Path image=output.resolve(hash+".rgba");if(!Files.exists(image))Files.write(image,raw);
        p.capture=Map.of("index",p.index,"revision",p.version,"sha256",hash,"width",w,"height",h,
                "internalFormat",fmt,"swizzle",swizzle,"minFilter",min,"magFilter",mag,"encoding","GL_RGBA_UNSIGNED_BYTE");
        p.capturedVersion=p.version;return p.capture;
    }
}
