package dev.cim.nativeentity.next;

import com.google.gson.*;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.core.BlockPos;
import java.nio.file.*;
import java.util.UUID;

/** Private source observation only. Raw receiver facts are independent of
 * original shadowVertex outputs, which are kept as forensic oracle only.
 * Never install on live owner. Doesn't issue any extra renderer draw. */
public final class NativeShadowObserver{
 private static final String OUTPUT=System.getProperty("cim.nativeShadowObserver");
 private static final String LIFETIME=UUID.randomUUID().toString();
 private static final Gson JSON=new Gson();
 private static final ThreadLocal<Scope> SCOPE=new ThreadLocal<>();
 private static long seq=0; private static boolean refused=false;
 private static final ThreadLocal<JsonArray> PENDING=ThreadLocal.withInitial(JsonArray::new);
 public static JsonArray takePendingDrawCasters(){
  var a=PENDING.get();PENDING.remove();return a;
 }
 public static String sourceObserverLifetime(){return LIFETIME;}
 public static boolean active(){return OUTPUT!=null&&!refused;}

 private static final int CAP_RECEIVERS=32768, CAP_CASTER_EVENTS=512;
 private record Scope(JsonObject row,JsonArray cells,JsonArray vertices,int casterId){}
 private static String d(double x){return String.format("%016x",Double.doubleToRawLongBits(x));}
 private static int f(float x){return Float.floatToRawIntBits(x);}
 private static JsonArray ds(double...x){var a=new JsonArray();for(double y:x)a.add(d(y));return a;}
 private static JsonArray is(int...x){var a=new JsonArray();for(int y:x)a.add(y);return a;}
 private static JsonArray matrix(PoseStack.Pose p){var a=new JsonArray();for(float x:p.pose().get(new float[16]))a.add(f(x));return a;}
 public static void begin(Entity e,PoseStack pose,float strength,float partial,LevelReader level,float radius){
  if(OUTPUT==null||refused||!e.level().isClientSide()||seq>=CAP_CASTER_EVENTS)return;
  if(SCOPE.get()!=null){refused=true;SCOPE.remove();return;}
  var r=new JsonObject();r.addProperty("captureKind","native-dispatcher-shadow-entry");
  r.addProperty("sourceObserverLifetime",LIFETIME);r.addProperty("sourceSequence",++seq);r.addProperty("sourceEntityUUID",e.getUUID().toString());r.addProperty("sourceNativeEntityClass",e.getClass().getName());r.addProperty("sourceGameTime",e.level().getGameTime());r.addProperty("sourceDimension",e.level().dimension().location().toString());
  var mc=Minecraft.getInstance();var camera=mc.gameRenderer.getMainCamera().getPosition();
  r.add("sourceCameraPositionF64",ds(camera.x,camera.y,camera.z));r.addProperty("sourceLocalPlayerTick",mc.player==null?-1:mc.player.tickCount);
  r.addProperty("sourceEntityInvisible",e.isInvisible());
  try{var renderer=mc.getEntityRenderDispatcher().getRenderer(e);r.addProperty("sourceNativeRendererClass",renderer.getClass().getName());var rad=EntityRenderer.class.getDeclaredField("shadowRadius");var str=EntityRenderer.class.getDeclaredField("shadowStrength");rad.setAccessible(true);str.setAccessible(true);r.addProperty("sourceRawRendererRadiusF32",f(rad.getFloat(renderer)));r.addProperty("sourceRawRendererStrengthF32",f(str.getFloat(renderer)));}
  catch(ReflectiveOperationException ex){refused=true;SCOPE.remove();return;}
  r.add("sourcePreviousPositionF64",ds(e.xOld,e.yOld,e.zOld));r.add("sourceCurrentPositionF64",ds(e.getX(),e.getY(),e.getZ()));r.addProperty("sourcePartialF32",f(partial));r.addProperty("actualDispatcherStrengthF32",f(strength));r.addProperty("actualDispatcherRadiusF32",f(radius));r.addProperty("sourceDimensionAmbientF32",f(level.dimensionType().ambientLight()));r.add("actualDispatcherPoseF32",matrix(pose.last()));
  var cells=new JsonArray();var vertices=new JsonArray();r.add("sourceRawReceiverFacts",cells);r.add("originalShadowVerticesOracleOnly",vertices);
  SCOPE.set(new Scope(r,cells,vertices,e.getId()));
 }
 public static void receiver(ChunkAccess c,LevelReader level,BlockPos above,double x,double y,double z,float radius,float strength){
  var s=SCOPE.get();if(s==null)return;
  if(s.cells.size()>=CAP_RECEIVERS){refused=true;SCOPE.remove();return;}
  var p=above.below();var b=c.getBlockState(p);var q=new JsonObject();
  q.add("cellAbove",is(above.getX(),above.getY(),above.getZ()));
  q.addProperty("rawSourceState",net.minecraft.commands.arguments.blocks.BlockStateParser.serialize(b));
  q.addProperty("sourceRenderVisible",b.getRenderShape()!=RenderShape.INVISIBLE);
  q.addProperty("sourceRawSky",level.getBrightness(LightLayer.SKY,above));q.addProperty("sourceRawBlock",level.getBrightness(LightLayer.BLOCK,above));q.addProperty("sourceSkyDarken",level.getSkyDarken());
  q.addProperty("sourceCollisionFull",b.isCollisionShapeFullBlock(c,p));var sh=b.getShape(c,p);
  q.addProperty("sourceShapeKnown",!sh.isEmpty());if(!sh.isEmpty()){var box=sh.bounds();q.add("sourceShapeBoundsF64",ds(box.minX,box.minY,box.minZ,box.maxX,box.maxY,box.maxZ));}
  q.add("originalInputCasterInterpF64",ds(x,y,z));q.addProperty("originalRadiusF32",f(radius));q.addProperty("actualOriginalReceiverStrengthF32OracleOnly",f(strength));
  s.cells.add(q);
 }
 public static void vertex(PoseStack.Pose pose,int alpha,float x,float y,float z,float u,float v){
  var s=SCOPE.get();if(s==null)return;
  if(s.vertices.size()>=4*CAP_RECEIVERS){refused=true;SCOPE.remove();return;}
  var a=new JsonArray();a.add(s.cells.size()-1);a.add(alpha);for(float w:new float[]{x,y,z,u,v})a.add(f(w));s.vertices.add(a);
 }
 public static void end(){
  var s=SCOPE.get();SCOPE.remove();if(s==null||refused)return;
  if(s.vertices.size()>0){var c=new JsonObject();c.add("sourceSequence",s.row.get("sourceSequence"));c.add("sourceEntityUUID",s.row.get("sourceEntityUUID"));c.addProperty("vertexCount",s.vertices.size());PENDING.get().add(c);}
  s.row.addProperty("actualNativeMethodCompleted",true);s.row.addProperty("receiverCount",s.cells.size());s.row.addProperty("shadowVertexCount",s.vertices.size());
  try{var p=Path.of(OUTPUT).toRealPath();if(!Files.isRegularFile(p.resolve(".cim-private-shadow-observer")))throw new IllegalArgumentException("private marker missing");Files.writeString(p.resolve("native-shadow-original.jsonl"),JSON.toJson(s.row)+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);}catch(Exception failure){refused=true;}
 }
}
