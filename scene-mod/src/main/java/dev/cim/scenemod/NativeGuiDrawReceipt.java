package dev.cim.scenemod;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Observe real native item draws during the actual screen render, not
 * re-created screen coordinates or screenshot pixels. Opt-in proof only. */
public final class NativeGuiDrawReceipt {
    private static final int LIMIT=512;
    private static boolean registered;
    private static Screen active,completed;
    private static final boolean DEFERRED=Boolean.getBoolean("cim.nativeGui.captureDeferred");
    private static ScreenEvent.Render.Post pendingPost;
    private static final List<Map<String,Object>> rows=new ArrayList<>();
    private record DrawnItem(ItemStack stack,BakedModel model){}
    private static final List<DrawnItem> drawnItems=new ArrayList<>();
    private static List<DrawnItem> lastDrawnItems=List.of();
    private record CapturedItem(ItemStack stack,BakedModel model,QuadDump.SourceGuiItem receipt){}
    private static final List<CapturedItem> capturedItems=new ArrayList<>();
    private static final boolean ITEM_MESHES=Boolean.getBoolean("cim.nativeGui.captureItemMeshes");
    private static List<Map<String,Object>> last=List.of();
    private static final List<Map<String,Object>> primitives=new ArrayList<>();
    private static List<Map<String,Object>> lastPrimitives=List.of();
    private static final List<Map<String,Object>> textDraws=new ArrayList<>();
    private static List<Map<String,Object>> lastTextDraws=List.of();
    private static int textOverflow,lastTextOverflow,textCharacters;
    private static float partialTick;
    private static int overflow,lastOverflow;
    private static int primitiveVertices,primitiveOverflow,lastPrimitiveOverflow;
    private static long sequence;
    private static int lastMouseX,lastMouseY;
    private static int drawOrder;
    private NativeGuiDrawReceipt(){}
    static void register(){
        if(registered)return;
        registered=true;
        NeoForge.EVENT_BUS.addListener((ScreenEvent.Render.Pre event)->{
            pendingPost=null;active=event.getScreen();rows.clear();drawnItems.clear();overflow=0;
            primitives.clear();primitiveVertices=0;primitiveOverflow=0;
            textDraws.clear();textCharacters=0;textOverflow=0;drawOrder=0;NativeGuiGlyphMeshReceipt.begin();NativeGuiTextureMeshReceipt.begin();NativeGuiItemBufferReceipt.begin();NativeGuiParticleMeshReceipt.begin();NativeCachedGuiMeshReceipt.begin();
        });
        NeoForge.EVENT_BUS.addListener((ScreenEvent.Render.Post event)->{
            if(DEFERRED&&active==event.getScreen()){
                pendingPost=event;
            }else complete(event);
        });
    }
    /** The actual final GameRenderer GuiGraphics.flush drains deferred native
     * font buffers, notably tooltip text. No extra flush or source draw is issued. */
    public static void afterNativeGuiFlush(){
        if(DEFERRED&&pendingPost!=null){var event=pendingPost;pendingPost=null;complete(event);}
    }
    private static void complete(ScreenEvent.Render.Post event){
        if(active==event.getScreen()){
            completed=active;last=List.copyOf(rows);lastDrawnItems=List.copyOf(drawnItems);lastOverflow=overflow;
            lastPrimitives=List.copyOf(primitives);lastPrimitiveOverflow=primitiveOverflow;
            lastTextDraws=List.copyOf(textDraws);lastTextOverflow=textOverflow;NativeGuiGlyphMeshReceipt.end();NativeGuiTextureMeshReceipt.end();NativeGuiItemBufferReceipt.end();NativeGuiParticleMeshReceipt.end();NativeCachedGuiMeshReceipt.end();
            partialTick=event.getPartialTick();lastMouseX=event.getMouseX();lastMouseY=event.getMouseY();sequence++;
        }
        active=null;
    }
    public static void item(ItemStack stack,ItemDisplayContext context,PoseStack pose,
                            int packedLight,int overlay,BakedModel model){
        if(!registered||active==null||stack.isEmpty()||context!=ItemDisplayContext.GUI)return;
        if(rows.size()>=LIMIT){overflow++;return;}
        if(ITEM_MESHES)drawnItems.add(new DrawnItem(stack.copy(),model));
        rows.add(Map.of("item",BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(),
                "count",stack.getCount(),"sourceModel",model.getClass().getName(),
                "matrix",pose.last().pose().get(new float[16]),"usesBlockLight",model.usesBlockLight(),
                "gui3d",model.isGui3d(),"packedLight",packedLight,"overlay",overlay));
    }
    /** Record actual native untextured GUI draw geometry before upload.
     * The position/color stream already includes the real GUI transform;
     * no screen readback or drawing-site-specific reconstruction. */
    public static void primitive(MeshData mesh){
        if(!registered||active==null||!com.mojang.blaze3d.systems.RenderSystem.isOnRenderThread())return;
        var state=mesh.drawState();
        if(NativeCachedGuiMeshReceipt.enabled()&&state.format().equals(DefaultVertexFormat.BLOCK))return;
        int order=drawOrder++;
        NativeGuiTextureMeshReceipt.observeFormat(mesh);
        if(NativeGuiParticleMeshReceipt.enabled()&&state.format().equals(DefaultVertexFormat.PARTICLE)){
            NativeGuiParticleMeshReceipt.draw(mesh,order,drawTransform(),drawState());return;
        }
        if(NativeGuiItemBufferReceipt.enabled()&&state.format().equals(DefaultVertexFormat.NEW_ENTITY)){
            NativeGuiItemBufferReceipt.draw(mesh,order,drawTransform(),drawState());return;
        }
        if(NativeGuiTextureMeshReceipt.enabled()&&(state.format().equals(DefaultVertexFormat.POSITION_TEX)||state.format().equals(DefaultVertexFormat.POSITION_TEX_COLOR))){
            NativeGuiTextureMeshReceipt.draw(mesh,order,drawTransform(),drawState());return;
        }
        if(state.format().equals(DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP)){
            if(NativeGuiGlyphMeshReceipt.enabled())NativeGuiGlyphMeshReceipt.draw(mesh,order,drawTransform(),drawState());return;
        }
        if(!state.format().equals(DefaultVertexFormat.POSITION_COLOR))return;
        int count=state.vertexCount();
        if(count<1||count>8192-primitiveVertices||primitives.size()>=256){primitiveOverflow++;return;}
        var format=state.format();
        int stride=format.getVertexSize(),p=format.getOffset(VertexFormatElement.POSITION),c=format.getOffset(VertexFormatElement.COLOR);
        var bytes=mesh.vertexBuffer().duplicate().order(java.nio.ByteOrder.nativeOrder());
        List<List<Number>> vertices=new ArrayList<>(count);
        for(int i=0;i<count;i++){
            int o=bytes.position()+i*stride;
            float x=bytes.getFloat(o+p),y=bytes.getFloat(o+p+4),z=bytes.getFloat(o+p+8);
            if(!Float.isFinite(x)||!Float.isFinite(y)||!Float.isFinite(z)){primitiveOverflow++;return;}
            vertices.add(List.of(x,y,z,bytes.get(o+c)&255,bytes.get(o+c+1)&255,
                    bytes.get(o+c+2)&255,bytes.get(o+c+3)&255));
        }
        primitiveVertices+=count;
        primitives.add(Map.of("mode",state.mode().name(),"vertices",List.copyOf(vertices),
                "shaderColor",com.mojang.blaze3d.systems.RenderSystem.getShaderColor().clone(),
                "depthTest",org.lwjgl.opengl.GL11.glIsEnabled(org.lwjgl.opengl.GL11.GL_DEPTH_TEST),
                "blend",org.lwjgl.opengl.GL11.glIsEnabled(org.lwjgl.opengl.GL11.GL_BLEND),
                "order",order,"drawTransform",drawTransform(),"drawState",drawState()));
    }
    public static void cachedDraw(int vbo,int count,com.mojang.blaze3d.vertex.VertexFormat format,com.mojang.blaze3d.vertex.VertexFormat.IndexType index,net.minecraft.client.renderer.ShaderInstance shader,org.joml.Matrix4f mv,org.joml.Matrix4f p){
        if(active==null||!NativeCachedGuiMeshReceipt.enabled()||!DefaultVertexFormat.BLOCK.equals(format))return;
        var w=net.minecraft.client.Minecraft.getInstance().getWindow();
        NativeCachedGuiMeshReceipt.draw(drawOrder++,vbo,count,format,index,shader,Map.of("modelView",mv.get(new float[16]),"projection",p.get(new float[16]),"viewport",viewport(),"framebuffer",List.of(w.getWidth(),w.getHeight())),drawState());
    }
    public static void cachedClear(int mask){if(active!=null&&NativeCachedGuiMeshReceipt.enabled()&&(mask&256)!=0)NativeCachedGuiMeshReceipt.depthClear(drawOrder++,mask);}
    private static Map<String,Object> drawTransform(){
        return Map.of("projection",com.mojang.blaze3d.systems.RenderSystem.getProjectionMatrix().get(new float[16]),
                "modelView",com.mojang.blaze3d.systems.RenderSystem.getModelViewMatrix().get(new float[16]),"viewport",viewport(),"framebuffer",List.of(net.minecraft.client.Minecraft.getInstance().getWindow().getWidth(),net.minecraft.client.Minecraft.getInstance().getWindow().getHeight()));
    }
    private static Map<String,Object> drawState(){
        return Map.of("depthFunc",org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL11.GL_DEPTH_FUNC),
                "depthMask",org.lwjgl.opengl.GL11.glGetBoolean(org.lwjgl.opengl.GL11.GL_DEPTH_WRITEMASK),
                "blendSrcRGB",org.lwjgl.opengl.GL14.glGetInteger(org.lwjgl.opengl.GL14.GL_BLEND_SRC_RGB),
                "blendDstRGB",org.lwjgl.opengl.GL14.glGetInteger(org.lwjgl.opengl.GL14.GL_BLEND_DST_RGB),
                "blendSrcAlpha",org.lwjgl.opengl.GL14.glGetInteger(org.lwjgl.opengl.GL14.GL_BLEND_SRC_ALPHA),
                "blendDstAlpha",org.lwjgl.opengl.GL14.glGetInteger(org.lwjgl.opengl.GL14.GL_BLEND_DST_ALPHA),
                "scissor",org.lwjgl.opengl.GL11.glIsEnabled(org.lwjgl.opengl.GL11.GL_SCISSOR_TEST),
                "scissorBox",box(org.lwjgl.opengl.GL11.GL_SCISSOR_BOX));
    }
    /** Actual native Font.renderText pass, retaining position, pose, color and
     * resolved visual order. Only active opt-in screen capture records text. */
    public static void text(net.minecraft.util.FormattedCharSequence sequence,float x,float y,
                            int color,boolean shadow,org.joml.Matrix4f matrix,
                            net.minecraft.client.gui.Font.DisplayMode mode,int background,int light){
        if(!registered||active==null||!com.mojang.blaze3d.systems.RenderSystem.isOnRenderThread())return;
        if(textDraws.size()>=256){textOverflow++;return;}
        var glyphs=new ArrayList<Map<String,Object>>();
        boolean complete=sequence.accept((index,style,codepoint)->{
            if(textCharacters>=8192)return false;
            textCharacters++;
            var glyph=new java.util.LinkedHashMap<String,Object>();
            glyph.put("index",index);glyph.put("codepoint",codepoint);glyph.put("font",style.getFont().toString());
            if(style.getColor()!=null)glyph.put("color",style.getColor().getValue());
            glyph.put("bold",style.isBold());glyph.put("italic",style.isItalic());
            glyph.put("underlined",style.isUnderlined());glyph.put("strike",style.isStrikethrough());
            glyph.put("obfuscated",style.isObfuscated());glyphs.add(Map.copyOf(glyph));return true;
        });
        if(!complete){textOverflow++;return;}
        textDraws.add(Map.of("glyphs",List.copyOf(glyphs),"x",x,"y",y,"color",color,"shadow",shadow,
                "matrix",matrix.get(new float[16]),"displayMode",mode.name(),"background",background,"light",light));
    }
    private static int[] viewport(){return box(org.lwjgl.opengl.GL11.GL_VIEWPORT);}
    private static int[] box(int key){
        int[] values=new int[4];org.lwjgl.opengl.GL11.glGetIntegerv(key,values);return values;
    }
    /** Capture only the actual GUI stacks/model instances previously observed
     * in the completed native render, outside that render. Model divergence
     * or custom-renderer gaps are explicit; no substitute item/icon. */
    static List<Map<String,Object>> itemMeshes(Screen screen,java.nio.file.Path directory){
        if(!ITEM_MESHES||completed!=screen)return List.of();
        if(lastDrawnItems.size()!=last.size())throw new IllegalStateException("native item draw association lost");
        var out=new ArrayList<Map<String,Object>>();
        for(int ordinal=0;ordinal<lastDrawnItems.size();ordinal++){
            var actual=lastDrawnItems.get(ordinal);
            try{
                var prior=capturedItems.stream().filter(x->x.model()==actual.model()&&ItemStack.matches(x.stack(),actual.stack())).findFirst().orElse(null);
                if(prior==null){
                    if(capturedItems.size()>=256)throw new IllegalStateException("item appearance capture bound");
                    var receipt=QuadDump.captureGuiItem(actual.stack(),actual.model(),directory);
                    prior=new CapturedItem(actual.stack().copy(),actual.model(),receipt);capturedItems.add(prior);
                }
                out.add(Map.of("ordinal",ordinal,"actual",prior.receipt()));
            }catch(Exception failure){out.add(Map.of("ordinal",ordinal,"gap",failure.toString()));}
        }
        return List.copyOf(out);
    }
    static Map<String,Object> snapshot(Screen screen){
        if(completed!=screen)return Map.of("status","no_completed_native_render");
        var row=new java.util.LinkedHashMap<String,Object>();
        row.put("captureBoundary",DEFERRED?"native_game_renderer_final_flush":"screen_render_post");row.put("status","observed");row.put("sequence",sequence);row.put("partialTick",partialTick);row.put("mouse",List.of(lastMouseX,lastMouseY));
        row.put("draws",last);row.put("overflow",lastOverflow);row.put("primitives",lastPrimitives);row.put("primitiveOverflow",lastPrimitiveOverflow);
        row.put("textDraws",lastTextDraws);row.put("textOverflow",lastTextOverflow);row.put("textMeshReceipt",NativeGuiGlyphMeshReceipt.snapshot());
        row.put("textureMeshReceipt",NativeGuiTextureMeshReceipt.snapshot());row.put("itemBufferReceipt",NativeGuiItemBufferReceipt.snapshot());row.put("cachedMeshReceipt",NativeCachedGuiMeshReceipt.snapshot());row.put("particleMeshReceipt",NativeGuiParticleMeshReceipt.snapshot());return row;
    }
}
