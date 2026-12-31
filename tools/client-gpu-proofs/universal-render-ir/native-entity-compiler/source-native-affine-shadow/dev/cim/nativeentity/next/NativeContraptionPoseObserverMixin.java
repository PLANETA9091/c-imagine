package dev.cim.nativeentity.next;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.render.ContraptionMatrices;
import net.minecraft.world.phys.Vec3;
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
 @Inject(method="setup(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/simibubi/create/content/contraptions/AbstractContraptionEntity;)V",at=@At("RETURN"),require=1,remap=false)
 private void cimOriginalNativePose(PoseStack nativeInput,AbstractContraptionEntity e,CallbackInfo ci){
  if(cimOutput==null||cimRefused||cimSequence>=512||!e.level().isClientSide())return;
  try{
   var dir=Path.of(cimOutput).toRealPath();if(!Files.isRegularFile(dir.resolve(".cim-private-contraption-pose-observer")))throw new IllegalArgumentException("private marker missing");
   ContraptionMatrices m=(ContraptionMatrices)(Object)this;
   var r=new JsonObject();r.addProperty("captureKind","actual-native-contraption-matrix-setup-not-draw");r.addProperty("sourceObserverLifetime",cimLifetime);r.addProperty("sourceSequence",++cimSequence);r.addProperty("sceneUUID",e.getUUID().toString());r.addProperty("sourceNativeEntityClass",e.getClass().getName());r.addProperty("sourceGameTime",e.level().getGameTime());r.addProperty("dimension",e.level().dimension().location().toString());
   r.add("sourceCurrentPositionF64",cimV(e.position()));r.add("sourcePreviousPositionF64",cimV(new Vec3(e.xOld,e.yOld,e.zOld)));
   r.add("sourcePhysicsPrevious",cimEndpoints(e,0));r.add("sourcePhysicsCurrent",cimEndpoints(e,1));
   r.add("actualNativeInputPoseF32",cimF32(nativeInput.last().pose()));r.add("actualNativeLocalModelF32",cimF32(m.getModel().last().pose()));r.add("actualNativeModelViewF32",cimF32(m.getModelViewProjection().last().pose()));r.add("actualNativeEntityWorldF32",cimF32(m.getWorld()));r.add("actualNativeModelWorldLightF32",cimF32(m.getLight()));r.addProperty("nativeDrawCompleted",false);
   Files.writeString(dir.resolve("native-contraption-setup.jsonl"),new Gson().toJson(r)+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);
  }catch(Exception failure){cimRefused=true;}
 }
}
