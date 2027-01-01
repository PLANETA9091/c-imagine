package dev.cim.guiqa;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.resources.metadata.gui.GuiSpriteScaling;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.renderer.RenderType;
import net.neoforged.neoforge.client.model.data.ModelData;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.*;
/** General original engine-boundary GUI provider observations. Never inspect a
 * framebuffer or use screen-name dispatch; source raw 3D/resource bindings
 * only. Actual original output vertices continue as independent oracle.
 * No inferred arbitrary model/provider program. */
public final class GuiSourceProviderCapture {
 private GuiSourceProviderCapture(){}
 private static final Set<String> seenBinding=new HashSet<>();
 private static void binding(String type,Map<String,Object> facts){if(seenBinding.add(type+GuiApiCapture.JSON.toJson(facts)))GuiApiCapture.op(type,"facts",facts);}
 private static Map<String,Object> sprite(TextureAtlasSprite s){
  var c=s.contents();return GuiApiCapture.map("sprite",c.name().toString(),"atlas",s.atlasLocation().toString(),"sourceAtlasXY",List.of(s.getX(),s.getY()),"sourceSpriteWH",List.of(c.width(),c.height()),"sourceAtlasUVBoundsF32",GuiApiCapture.bits(s.getU0(),s.getV0(),s.getU1(),s.getV1()));
 }
 public static void spriteLookup(ResourceLocation requested,TextureAtlasSprite s){
  if(!GuiApiCapture.wants()||s==null)return;
  var m=sprite(s);m.put("requested",requested.toString());
  var id=s.contents().name();GuiApiCapture.sourceResource(id.withPath("textures/gui/sprites/"+id.getPath()+".png"));
  binding("GUI_SOURCE_SPRITE_BINDING",m);
 }
 public static void spriteScaling(TextureAtlasSprite s,GuiSpriteScaling scale){
  if(!GuiApiCapture.wants()||s==null||scale==null)return;
  var m=sprite(s);m.put("sourceScaling",scale.type().name());
  if(scale instanceof GuiSpriteScaling.Tile t)m.put("sourceTileWH",List.of(t.width(),t.height()));
  if(scale instanceof GuiSpriteScaling.NineSlice n){var b=n.border();m.put("sourceNineSliceWH",List.of(n.width(),n.height()));m.put("sourceBorderLTRB",List.of(b.left(),b.top(),b.right(),b.bottom()));}
  binding("GUI_SOURCE_SPRITE_SCALING",m);
 }
 public static void entity(EntityRenderDispatcher dispatcher,Entity e,double x,double y,double z,float yaw,float partial,PoseStack pose,int packedLight){
  if(!GuiApiCapture.wants())return;
  try{
   var q=dispatcher.cameraOrientation();
   // This is the actual dispatcher input entity and raw engine pose, not a
   // derived screen mesh. Model/animation/source light still need their own
   // common source compiler binding. No custom model Java is invoked here.
   var m=GuiApiCapture.map("sourceUUID",e.getUUID().toString(),"sourceType",BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString(),"sourceClass",e.getClass().getName(),"sourceEntityTick",e.tickCount,
     "sourceCurrentPosition",List.of(e.getX(),e.getY(),e.getZ()),"sourceRenderTranslation",List.of(x,y,z),"sourceYawPartialF32",GuiApiCapture.bits(yaw,partial),"sourceRotationF32",GuiApiCapture.bits(e.getYRot(),e.getXRot()),
     "sourcePoseF32",GuiApiCapture.matrix(pose.last().pose()),"sourceCameraQuaternionF32",q==null?List.of():GuiApiCapture.bits(q.x(),q.y(),q.z(),q.w()),"sourceShadow",GuiApiCapture.reflect(dispatcher,"shouldRenderShadow"),"sourcePackedLight",packedLight);
   if(e instanceof LivingEntity living){m.put("sourceLivingYawF32",GuiApiCapture.bits(living.yBodyRot,living.yHeadRot,living.yBodyRotO,living.yHeadRotO));m.put("sourceLivingPose",living.getPose().name());m.put("sourceMainHand",GuiApiCapture.stack(living.getMainHandItem()));m.put("sourceOffHand",GuiApiCapture.stack(living.getOffhandItem()));m.put("sourceWalkF32",GuiApiCapture.bits(living.walkAnimation.speed(),living.walkAnimation.position()));}
   GuiApiCapture.op("GUI_SOURCE_SCENE_ENTITY","facts",m);
  }catch(Exception ex){GuiApiCapture.op("GUI_SOURCE_SCENE_REFUSAL","reason",ex.toString());}
 }
 public static void block(BlockState state,PoseStack pose,int light,int overlay,ModelData data,RenderType layer){
  if(!GuiApiCapture.wants())return;
  var m=GuiApiCapture.map("sourceNativeStatePlusOne",Block.BLOCK_STATE_REGISTRY.getId(state)+1,"sourceState",BlockStateParser.serialize(state),"sourcePoseF32",GuiApiCapture.matrix(pose.last().pose()),"sourcePackedLight",light,"sourcePackedOverlay",overlay,"sourceModelDataPropertyCount",data==null?0:data.getProperties().size(),"sourceLayer",layer==null?"":layer.toString());
  GuiApiCapture.op("GUI_SOURCE_SCENE_BLOCK","facts",m);
 }
 public static void item(ItemStack stack,ItemDisplayContext context,boolean left,PoseStack pose,int light,int overlay,BakedModel model){
  if(!GuiApiCapture.wants())return;
  GuiApiCapture.op("GUI_SOURCE_SCENE_ITEM","facts",GuiApiCapture.map("sourceStack",GuiApiCapture.stack(stack),"sourceDisplayContext",context.name(),"sourceLeftHand",left,"sourceModelClass",model.getClass().getName(),"sourcePoseF32",GuiApiCapture.matrix(pose.last().pose()),"sourcePackedLight",light,"sourcePackedOverlay",overlay));
 }
 public static void fontInfo(net.minecraft.client.gui.font.FontSet set,int cp,boolean filter,com.mojang.blaze3d.font.GlyphInfo info){
  if(!GuiApiCapture.wants()||info==null)return;
  // Source original provider metrics, independent of any positioned text draw.
  try{binding("GUI_SOURCE_FONT_INFO",GuiApiCapture.map("sourceFont",set.name().toString(),"sourceCodepoint",cp,"sourceFilter",filter,"sourceGlyphProvider",info.getClass().getName(),"sourceMetricsF32",GuiApiCapture.bits(info.getAdvance(),info.getAdvance(true),info.getBoldOffset(),info.getShadowOffset())));}
  catch(Throwable ex){GuiApiCapture.op("GUI_SOURCE_FONT_REFUSAL","reason",ex.toString());}
 }
 public static void fontGlyph(net.minecraft.client.gui.font.FontSet set,int cp,net.minecraft.client.gui.font.glyphs.BakedGlyph glyph){
  if(!GuiApiCapture.wants()||glyph==null)return;
  try{
   float[] v=new float[8];String[] a={"u0","v0","u1","v1","left","right","up","down"};
   for(int i=0;i<a.length;i++)v[i]=((Number)GuiApiCapture.reflect(glyph,a[i])).floatValue();
   binding("GUI_SOURCE_FONT_GLYPH_BINDING",GuiApiCapture.map("sourceFont",set.name().toString(),"sourceCodepoint",cp,"sourceNativeGlyphClass",glyph.getClass().getName(),"sourceGlyphAtlasAndLocalBoundsF32",GuiApiCapture.bits(v),"sourceRenderTypes",String.valueOf(GuiApiCapture.reflect(glyph,"renderTypes"))));
  }catch(Exception ex){GuiApiCapture.op("GUI_SOURCE_FONT_REFUSAL","reason",ex.toString());}
 }
 /** Native common draw boundary closure, not derived geometry. This exposes
  * actual wrapper draw counts/order even if a custom renderer uses a cached
  * buffer or applies its own shader rather than GuiGraphics. */
 public static void indexedDraw(int mode,int count,int type,long offset){
  if(!GuiApiCapture.wants())return;
  try{
   GuiApiCapture.op("GUI_NATIVE_INDEXED_DRAW_BOUNDARY","mode",mode,"count",count,"indexType",type,"offset",offset,
   "sourceProgram",org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL20.GL_CURRENT_PROGRAM),"sourceVao",org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL30.GL_VERTEX_ARRAY_BINDING),
   "sourceElementBuffer",org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL15.GL_ELEMENT_ARRAY_BUFFER_BINDING),"sourceDrawFramebuffer",org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL30.GL_DRAW_FRAMEBUFFER_BINDING));
  }catch(Exception ex){GuiApiCapture.op("GUI_SOURCE_DRAW_BOUNDARY_REFUSAL","reason",ex.toString());}
 }
}
