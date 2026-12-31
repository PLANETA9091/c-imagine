import com.google.gson.Gson;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.rendertype.*;
import net.minecraft.client.renderer.oit.*;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.material.MapColor;
import com.mojang.renderpearl.api.pipeline.*;
import java.util.*;
import java.nio.file.*;
public class NativeDepthPipelineProbe{
 static Object field(Object o,Class<?> c,String n)throws Exception{var f=c.getDeclaredField(n);f.setAccessible(true);return f.get(o);}
 static Map<String,Object> d(RenderPipeline p){Map<String,Object> m=new LinkedHashMap<>();m.put("location",p.getLocation().toString());m.put("defines",p.getShaderDefines().values());m.put("flags",p.getShaderDefines().flags());m.put("depth",String.valueOf(p.getDepthStencilState()));m.put("color",p.getColorTargetStates().toString());m.put("layout",p.getBindGroupLayouts().toString());return m;}
 public static void main(String[] args)throws Exception{
  var r=RenderTypes.text(Identifier.withDefaultNamespace("map/27"));Object state=field(r,RenderType.class,"state");var oit=(OitPipelineSet)field(state,state.getClass(),"oitPipelineSet");
  var clear=(org.joml.Vector4fc)field(null,LevelRenderer.class,"DEPTH_BOUNDS_CLEAR_COLOR");
  List<int[]> palette=new ArrayList<>();for(int i=0;i<256;i++){int v=MapColor.getColorFromPackedId(i);if((v>>>24)==255)palette.add(new int[]{i,v&0xffffff});}
  var o=Map.of("actualNativeDepthBoundsClear",List.of(clear.x(),clear.y(),clear.z(),clear.w()),"actualNativeOitStages",Arrays.stream(OitStage.values()).map(Enum::name).toList(),"actualNativeDescriptors",List.of(d(r.pipeline()),d(oit.depthBoundsPipeline()),d(oit.transmittancePipeline()),d(oit.accumulatePipeline()),d(RenderPipelines.OIT_DEPTH_BOUNDS_CULL),d(RenderPipelines.OIT_COMPOSITE)),"nativeMapPaletteRGB",palette);
  Files.writeString(Path.of(args[0]),new Gson().toJson(o));System.out.println("PASS stock native OIT descriptors/clear/palette");
 }
}
