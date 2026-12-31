package dev.cim.nativeentity.next;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.render.ContraptionMatrices;
import net.minecraft.world.phys.Vec3;
import net.minecraft.client.Minecraft;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializer;
import net.createmod.catnip.animation.AnimationTickHolder;
import java.lang.reflect.Modifier;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.nio.file.*;
import java.util.UUID;

/** Exact source native renderer matrix setup receipt. This does NOT claim native
 * mesh submission/presentation. Contraption matrices can differ from physics
 * samples; local pose and model-world light transform are separately observed. */
@Mixin(ContraptionMatrices.class)
public abstract class NativeContraptionPoseObserverMixin{
 private static final String cimOutput=System.getProperty("cim.nativeContraptionPoseObserver");
 private static final String cimLifetime=UUID.randomUUID().toString();
 private static long cimSequence;
 private static boolean cimRefused;
 private static JsonArray cimF32(Matrix4f m){var a=new JsonArray();for(float x:m.get(new float[16]))a.add(Float.floatToRawIntBits(x));return a;}
 private static JsonArray cimV(Vec3 v){var a=new JsonArray();for(double n:new double[]{v.x,v.y,v.z})a.add(String.format("%016x",Double.doubleToRawLongBits(n)));return a;}
 private static JsonObject cimEndpoints(AbstractContraptionEntity a,float p){var o=new JsonObject();o.add("originF64",cimV(a.toGlobalVector(Vec3.ZERO,p)));o.add("unitXF64",cimV(a.toGlobalVector(new Vec3(1,0,0),p)));o.add("unitYF64",cimV(a.toGlobalVector(new Vec3(0,1,0),p)));o.add("unitZF64",cimV(a.toGlobalVector(new Vec3(0,0,1),p)));return o;}
 private static JsonArray cimRawFields(Object object)throws ReflectiveOperationException{
  var rows=new JsonArray();
  for(Class<?> c=object.getClass();c!=null&&c!=Object.class;c=c.getSuperclass()){
   for(var f:c.getDeclaredFields()){
    if(Modifier.isStatic(f.getModifiers())||(!f.getType().isPrimitive()&&!f.getType().isEnum()))continue;
    if(rows.size()>=256)throw new IllegalStateException("raw source field capacity");
    f.setAccessible(true);var q=new JsonObject();q.addProperty("owner",c.getName());q.addProperty("field",f.getName());q.addProperty("type",f.getType().getName());Object v=f.get(object);
    if(v instanceof Float n)q.addProperty("rawF32",Float.floatToRawIntBits(n));
    else if(v instanceof Double n)q.addProperty("rawF64",String.format("%016x",Double.doubleToRawLongBits(n)));
    else if(v instanceof Enum<?> n)q.addProperty("nativeEnumName",n.name());
    else if(v==null)q.addProperty("nativeNull",true);
    else if(v instanceof Number n)q.addProperty("nativeValue",n);
    else if(v instanceof Boolean n)q.addProperty("nativeValue",n);
    else if(v instanceof Character n)q.addProperty("nativeValue",(int)n);
    else throw new IllegalStateException("unadmitted raw field");
    rows.add(q);
   }
  }
  return rows;
 }
 private static JsonArray cimRawSynchedFields(AbstractContraptionEntity entity)throws ReflectiveOperationException{
  var rows=new JsonArray();
  for(Class<?> c=entity.getClass();c!=null&&c!=Object.class;c=c.getSuperclass()){
   for(var f:c.getDeclaredFields()){
    if(!Modifier.isStatic(f.getModifiers())||!EntityDataAccessor.class.isAssignableFrom(f.getType()))continue;
    if(rows.size()>=256)throw new IllegalStateException("raw source synched field capacity");
    f.setAccessible(true);var ac=(EntityDataAccessor<?>)f.get(null);
    if(ac==null)continue;Object v=entity.getEntityData().get(ac);
    var q=new JsonObject();q.addProperty("owner",c.getName());q.addProperty("field",f.getName());q.addProperty("nativeDataAccessorId",ac.id());
    q.addProperty("nativeSerializerClass",ac.serializer().getClass().getName());
    if(v instanceof Enum<?> n){q.addProperty("nativeEnumType",n.getDeclaringClass().getName());q.addProperty("nativeEnumName",n.name());}
    else if(v instanceof Float n)q.addProperty("rawF32",Float.floatToRawIntBits(n));
    else if(v instanceof Double n)q.addProperty("rawF64",String.format("%016x",Double.doubleToRawLongBits(n)));
    else if(v instanceof Number n)q.addProperty("nativeValue",n);
    else if(v instanceof Boolean n)q.addProperty("nativeValue",n);
    else if(v==null)q.addProperty("nativeNull",true);
    else q.addProperty("sourceObjectFieldUnlowered",v.getClass().getName());
    rows.add(q);
   }
  }
  return rows;
 }
 @Inject(method="setup(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/simibubi/create/content/contraptions/AbstractContraptionEntity;)V",at=@At("RETURN"),require=1,remap=false)
 private void cimOriginalNativePose(PoseStack nativeInput,AbstractContraptionEntity e,CallbackInfo ci){
  if(cimOutput==null||cimRefused||cimSequence>=512||!e.level().isClientSide())return;
  try{
   var dir=Path.of(cimOutput).toRealPath();if(!Files.isRegularFile(dir.resolve(".cim-private-contraption-pose-observer")))throw new IllegalArgumentException("private marker missing");
   ContraptionMatrices m=(ContraptionMatrices)(Object)this;
   var r=new JsonObject();r.addProperty("captureKind","actual-native-contraption-matrix-setup-not-draw");r.addProperty("sourceObserverLifetime",cimLifetime);r.addProperty("sourceSequence",++cimSequence);r.addProperty("sceneUUID",e.getUUID().toString());r.addProperty("sourceNativeEntityClass",e.getClass().getName());r.addProperty("sourceGameTime",e.level().getGameTime());r.addProperty("dimension",e.level().dimension().location().toString());
   var mc=Minecraft.getInstance();var camera=mc.gameRenderer.getMainCamera().getPosition();
   r.addProperty("sourceNativeRuntimeId",e.getId());r.addProperty("sourceActualRendererClass",mc.getEntityRenderDispatcher().getRenderer(e).getClass().getName());
   r.addProperty("sourceActualAnimationPartialF32",Float.floatToRawIntBits(AnimationTickHolder.getPartialTicks()));r.addProperty("sourceLocalPlayerTick",mc.player==null?-1:mc.player.tickCount);
   r.add("sourceCameraPositionF64",cimV(camera));r.add("sourceNativeRawPrimitiveEnumFields",cimRawFields(e));
   r.add("sourceNativeRawSynchedAccessors",cimRawSynchedFields(e));var vehicle=e.getVehicle();r.addProperty("sourceVehiclePresent",vehicle!=null);if(vehicle!=null){r.addProperty("sourceVehicleUUID",vehicle.getUUID().toString());r.addProperty("sourceVehicleClass",vehicle.getClass().getName());var parent=vehicle.getVehicle();if(parent!=null){r.addProperty("sourceVehicleParentUUID",parent.getUUID().toString());r.addProperty("sourceVehicleParentClass",parent.getClass().getName());}}
   r.add("sourceCurrentPositionF64",cimV(e.position()));r.add("sourcePreviousPositionF64",cimV(new Vec3(e.xOld,e.yOld,e.zOld)));
   r.add("sourcePhysicsPrevious",cimEndpoints(e,0));r.add("sourcePhysicsCurrent",cimEndpoints(e,1));
   r.add("actualNativeInputPoseF32",cimF32(nativeInput.last().pose()));r.add("actualNativeLocalModelF32",cimF32(m.getModel().last().pose()));r.add("actualNativeModelViewF32",cimF32(m.getModelViewProjection().last().pose()));r.add("actualNativeEntityWorldF32",cimF32(m.getWorld()));r.add("actualNativeModelWorldLightF32",cimF32(m.getLight()));r.addProperty("nativeDrawCompleted",false);
   Files.writeString(dir.resolve("native-contraption-setup.jsonl"),new Gson().toJson(r)+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);
  }catch(Exception failure){cimRefused=true;}
 }
}
