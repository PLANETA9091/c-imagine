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
    private static final List<Map<String,Object>> rows=new ArrayList<>();
    private static List<Map<String,Object>> last=List.of();
    private static final List<Map<String,Object>> primitives=new ArrayList<>();
    private static List<Map<String,Object>> lastPrimitives=List.of();
    private static float partialTick;
    private static int overflow,lastOverflow;
    private static int primitiveVertices,primitiveOverflow,lastPrimitiveOverflow;
    private static long sequence;
    private NativeGuiDrawReceipt(){}
    static void register(){
        if(registered)return;
        registered=true;
        NeoForge.EVENT_BUS.addListener((ScreenEvent.Render.Pre event)->{
            active=event.getScreen();rows.clear();overflow=0;
            primitives.clear();primitiveVertices=0;primitiveOverflow=0;
        });
        NeoForge.EVENT_BUS.addListener((ScreenEvent.Render.Post event)->{
            if(active==event.getScreen()){
                completed=active;last=List.copyOf(rows);lastOverflow=overflow;
                lastPrimitives=List.copyOf(primitives);lastPrimitiveOverflow=primitiveOverflow;
                partialTick=event.getPartialTick();sequence++;
            }
            active=null;
        });
    }
    public static void item(ItemStack stack,ItemDisplayContext context,PoseStack pose,
                            int packedLight,int overlay,BakedModel model){
        if(!registered||active==null||stack.isEmpty()||context!=ItemDisplayContext.GUI)return;
        if(rows.size()>=LIMIT){overflow++;return;}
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
                "blend",org.lwjgl.opengl.GL11.glIsEnabled(org.lwjgl.opengl.GL11.GL_BLEND)));
    }
    static Map<String,Object> snapshot(Screen screen){
        if(completed!=screen)return Map.of("status","no_completed_native_render");
        return Map.of("status","observed","sequence",sequence,"partialTick",partialTick,
                "draws",last,"overflow",lastOverflow,"primitives",lastPrimitives,
                "primitiveOverflow",lastPrimitiveOverflow);
    }
}
