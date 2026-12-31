import com.google.gson.*;
import com.mojang.serialization.JsonOps;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Transformation;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.resources.Identifier;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.client.renderer.entity.state.*;
import net.minecraft.client.renderer.feature.ItemFeatureRenderer;
import net.minecraft.client.renderer.feature.phase.*;
import net.minecraft.client.renderer.item.*;
import net.minecraft.client.renderer.rendertype.*;
import net.minecraft.client.renderer.texture.*;
import net.minecraft.client.resources.metadata.animation.FrameSize;
import net.minecraft.client.resources.model.*;
import net.minecraft.client.resources.model.cuboid.*;
import net.minecraft.client.resources.model.geometry.*;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.client.renderer.block.dispatch.ModelState;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.entity.*;
import org.joml.Matrix4f;import org.joml.Matrix4fc;import org.joml.Vector3f;import org.joml.Vector3fc;
import java.util.*;
import java.util.zip.*;
import java.nio.file.*;
import java.io.*;
import java.lang.reflect.*;

public final class NativeOpaqueItemPhaseProof{
 static void need(boolean b,String m){if(!b)throw new AssertionError(m);}
 static Object field(Object o,Class<?> c,String name)throws Exception{var f=c.getDeclaredField(name);f.setAccessible(true);return f.get(o);}
 static final ModelBaker.Interner INTERN=new ModelBaker.Interner(){public Vector3fc vector(Vector3fc v){return v;}public BakedQuad.MaterialInfo materialInfo(BakedQuad.MaterialInfo v){return v;}};
 static final ModelState MODEL_STATE=new ModelState(){};
 static TextureAtlasSprite sprite(SpriteContents contents,int w,int h)throws Exception{
    var c=TextureAtlasSprite.class.getDeclaredConstructor(Identifier.class,SpriteContents.class,int.class,int.class,int.class,int.class,int.class);c.setAccessible(true);return c.newInstance(TextureAtlas.LOCATION_BLOCKS,contents,w,h,0,0,0);
 }
 public static void main(String[] args)throws Exception{
  SharedConstants.tryDetectVersion();Bootstrap.bootStrap();
  ItemModels.bootstrap();net.minecraft.client.color.item.ItemTintSources.bootstrap();
  var rec=JsonParser.parseString(Files.readString(Path.of(args[0]))).getAsJsonObject();
  List<Object> out=new ArrayList<>();int total=0;
  var ctx=new EntityRendererProvider.Context(null,null,null,null,null,EntityModelSet.EMPTY,null,null,null,null,null);
  Map<?,?> providers=(Map<?,?>)field(null,EntityRenderers.class,"PROVIDERS");
  var p=(EntityRendererProvider<?>)providers.get(EntityTypes.ITEM_DISPLAY);
  var renderer=(EntityRenderer<Display.ItemDisplay,ItemDisplayEntityRenderState>)p.create(ctx);
  need(renderer.getClass().getName().endsWith("$ItemDisplayRenderer"),"actual registered item display renderer");
  try(var z=new ZipFile(args[1])){
   for(var av:rec.getAsJsonArray("assets")){
    var a=av.getAsJsonObject();String ref=a.get("itemModelRef").getAsString();String name=ref.substring(ref.indexOf(':')+1);
    var size=a.getAsJsonArray("atlasSize");int w=size.get(0).getAsInt(),h=size.get(1).getAsInt();
    String modelPath="assets/c-imagine/models/"+name+".json",itemPath="assets/c-imagine/items/"+name+".json",texPath="assets/c-imagine/textures/block/"+name+".png";
    try(var contents=new SpriteContents(Identifier.parse("c-imagine:block/"+name),new FrameSize(w,h),NativeImage.read(z.getInputStream(z.getEntry(texPath))))){
      need(!contents.transparency().hasTranslucent(),"binary source+metadata atlas target route");
      var sp=sprite(contents,w,h);var material=new Material.Baked(sp,false);
      CuboidModel model;try(var reader=new InputStreamReader(z.getInputStream(z.getEntry(modelPath)))){model=CuboidModel.fromStream(reader);}
      var geom=(UnbakedCuboidGeometry)model.geometry();List<BakedQuad> quads=new ArrayList<>();
      var meta=a.getAsJsonArray("nativeProxyVertexRecords");int records=0;
      for(int q=0;q<geom.elements().size();q++){
       var e=geom.elements().get(q);var face=e.faces().get(Direction.SOUTH);need(face!=null&&e.faces().size()==1,"physical proxy SOUTH");
       var uv=face.uvs();
       var tr=contents.computeTransparency(uv.minU()/16f,uv.minV()/16f,uv.maxU()/16f,uv.maxV()/16f);
       var mi=BakedQuad.MaterialInfo.of(material,tr,face.tintIndex(),e.shadeDirectionOverride(),e.lightEmission());
       var rp=mi.itemRenderType().pipeline();
       need(rp.getLocation().getPath().contains("item_cutout")&&rp.getDepthStencilState().writeDepth()&&rp.isCull()&&!mi.itemRenderType().hasBlending(),"actual native opaque physical render type");
       var b=FaceBakery.bakeQuad(INTERN,e.from(),e.to(),face.uvs(),face.rotation(),mi,Direction.SOUTH,MODEL_STATE,e.rotation());quads.add(b);
       for(int k=0;k<4;k++){
        int x=(int)Math.floor(UVPair.unpackU(b.packedUV(k))*w),y=(int)Math.floor(UVPair.unpackV(b.packedUV(k))*h);
        var rr=meta.get(q*4+k).getAsJsonObject();var xy=rr.getAsJsonArray("metadataXY");
        need(x==xy.get(0).getAsInt()&&y==xy.get(1).getAsInt(),"actual native atlas corner metadata address");
        float cx=k>=2?.5f:-.5f,cy=(k==0||k==3)?.5f:-.5f;
        var pos=b.position(k);
        // Native FaceBakery emits [0,1] cuboid coordinates; actual ItemTransform.NONE centers them.
        need(Math.abs(pos.x()-(cx+.5f))<1e-6&&Math.abs(pos.y()-(cy+.5f))<1e-6&&Math.abs(pos.z()-1f)<1e-6,"native baked exact centered proxy vertex "+pos);
        records++;
       }
      }
      var itemQuads=ItemQuads.split(quads);need(itemQuads.solid().size()==quads.size()&&itemQuads.translucent().isEmpty(),"actual native stock ItemQuads split solid");
      var ip=JsonParser.parseReader(new InputStreamReader(z.getInputStream(z.getEntry(itemPath))));
      var client=ClientItem.CODEC.parse(JsonOps.INSTANCE,ip).getOrThrow();
      var unbaked=(CuboidItemModelWrapper.Unbaked)client.model();
      var qb=new QuadCollection.Builder();quads.forEach(qb::addUnculledFace);
      var modelProps=new ModelRenderProperties(true,material,ItemTransforms.NO_TRANSFORMS);
      var ctor=CuboidItemModelWrapper.class.getDeclaredConstructor(List.class,QuadCollection.class,ModelRenderProperties.class,Matrix4fc.class);ctor.setAccessible(true);
      var itemModel=ctor.newInstance(unbaked.tints(),qb.build(),modelProps,(Matrix4fc)field(null,ModelBakery.class,"IDENTITY"));
      int token=0xB18000;if(!Items.PAPER.builtInRegistryHolder().areComponentsBound())Items.PAPER.builtInRegistryHolder().bindComponents(net.minecraft.core.component.DataComponentMap.EMPTY);var stack=new ItemStack(Items.PAPER);
      var cmd=new CustomModelData(List.of(),List.of(),List.of(),List.of(token));stack.set(DataComponents.CUSTOM_MODEL_DATA,cmd);
      var buf=io.netty.buffer.Unpooled.buffer();CustomModelData.STREAM_CODEC.encode(buf,cmd);var cmd2=CustomModelData.STREAM_CODEC.decode(buf);need(cmd2.equals(cmd)&&buf.readableBytes()==0,"actual native custom data wire roundtrip");buf.release();
      var nativeRows=new ArrayList<Object>();
      for(boolean improved:new boolean[]{false,true}){
        var state=renderer.createRenderState();var displayState=(ItemDisplayEntityRenderState)state;
        displayState.renderState=new Display.RenderState(Display.GenericInterpolator.constant(new Transformation(new Matrix4f())),Display.BillboardConstraints.FIXED,-1,Display.FloatInterpolator.constant(0),Display.FloatInterpolator.constant(0),-1);
        displayState.entityYRot=180;displayState.entityXRot=0;displayState.lightCoords=15728640;displayState.outlineColor=EntityRenderState.NO_OUTLINE;
        itemModel.update(displayState.item,stack,null,ItemDisplayContext.NONE,null,null,0);
        // Native item resolver normally sets state display context before model update.
        var contextField=ItemStackRenderState.class.getDeclaredField("displayContext");contextField.setAccessible(true);contextField.set(displayState.item,ItemDisplayContext.NONE);
        var storage=new SubmitNodeStorage();storage.setUseImprovedTransparency(improved);
        PoseStack input=new PoseStack();input.translate(2f,-3.6f,-5.6f);renderer.submit(displayState,input,storage,null);
        var col=storage.order(0);need(!col.solid.isEmpty()&&col.translucentBlocksAndItems.isEmpty()&&col.oitTranslucent.isEmpty(),"native item goes into SOLID phase in both modes");
        List<ItemFeatureRenderer.Submit> ss=new ArrayList<>();
        col.solid.sortInto((node,batched)->{if(node instanceof ItemFeatureRenderer.Submit s)ss.add(s);});
        need(ss.size()==1,"native item display one solid submit");var submit=ss.get(0);
        need(submit.quads().size()==quads.size()&&submit.foilType()==ItemStackRenderState.FoilType.NONE&&submit.tintLayers().length==1&&(submit.tintLayers()[0]&0xffffff)==token,"exact actual native tint and original quad collection");
        var m=submit.pose().pose();float max=0;
        for(var quad:quads)for(int k=0;k<4;k++){
           var v=new Vector3f(quad.position(k));var got=m.transformPosition(v,new Vector3f());
           var expected=new Vector3f(v).add(1.5f,-4.1f,-6.1f);max=Math.max(max,got.distance(expected));
        }
        need(max<1e-6,"native display fixed orientation compensation");
        // Generic CIMZ raw data carrier remains ordinary native map-text custom geometry;
        // native phase routing selects OIT in improved mode, translucent otherwise.
        storage.submitCustomGeometry(new PoseStack(),RenderTypes.text(Identifier.withDefaultNamespace("map/27")),(pose,consumer)->{});
        need(improved?!col.oitTranslucent.isEmpty():!col.translucentCustomGeometry.isEmpty(),"actual native map mask phase routing");
        nativeRows.add(Map.of("improvedTransparency",improved,"solidBodyQuads",submit.quads().size(),"rawNativeTint24",submit.tintLayers()[0]&0xffffff,"nativeMapMaskPhase",improved?"oitTranslucent":"translucentCustomGeometry","nativeBodyDisplayAnchorError",max));
      }
      total+=records;out.add(Map.of("immutableAssetKey",a.get("immutableAssetKey").getAsString(),"actualNativeBakedProxyRecords",records,"actualNativeSolidQuads",quads.size(),"nativePhysicalPipeline",quads.get(0).materialInfo().itemRenderType().pipeline().getLocation().toString(),"nativePhaseControls",nativeRows));
    }
   }
  }
  need(out.size()==2&&total==1008,"actual source native opaque proxy extent");
  Files.writeString(Path.of(args[2]),new Gson().toJson(Map.of("actualNativeOriginalOpaqueAssets",out,"actualNativeBakedRecords",total,"actualNativeSolidBodyThenMapMaskPhase",true,"actualNativeGpu",false)));
  System.out.println("PASS "+total+" actual native baked proxy metadata vertices, two physical item bodies in classic and improved native SOLID phase, native map in later phase");
 }
}
