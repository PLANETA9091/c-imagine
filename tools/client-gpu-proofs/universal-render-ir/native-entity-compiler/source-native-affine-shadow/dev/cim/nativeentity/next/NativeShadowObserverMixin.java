package dev.cim.nativeentity.next;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityRenderDispatcher.class)
public abstract class NativeShadowObserverMixin{
 @Inject(method="renderShadow(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/world/entity/Entity;FFLnet/minecraft/world/level/LevelReader;F)V",at=@At("HEAD"),require=1,remap=false)
 private static void cimBegin(PoseStack p,MultiBufferSource b,Entity e,float strength,float partial,LevelReader level,float radius,CallbackInfo ci){NativeShadowObserver.begin(e,p,strength,partial,level,radius);}
 @Inject(method="renderBlockShadow(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/world/level/chunk/ChunkAccess;Lnet/minecraft/world/level/LevelReader;Lnet/minecraft/core/BlockPos;DDDFF)V",at=@At("HEAD"),require=1,remap=false)
 private static void cimReceiver(PoseStack.Pose p,VertexConsumer v,ChunkAccess c,LevelReader level,BlockPos above,double x,double y,double z,float radius,float strength,CallbackInfo ci){NativeShadowObserver.receiver(c,level,above,x,y,z,radius,strength);}
 @Inject(method="shadowVertex(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;Lcom/mojang/blaze3d/vertex/VertexConsumer;IFFFFF)V",at=@At("HEAD"),require=1,remap=false)
 private static void cimVertex(PoseStack.Pose p,VertexConsumer v,int alpha,float x,float y,float z,float u,float t,CallbackInfo ci){NativeShadowObserver.vertex(p,alpha,x,y,z,u,t);}
 @Inject(method="renderShadow(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/world/entity/Entity;FFLnet/minecraft/world/level/LevelReader;F)V",at=@At("RETURN"),require=1,remap=false)
 private static void cimEnd(PoseStack p,MultiBufferSource b,Entity e,float strength,float partial,LevelReader level,float radius,CallbackInfo ci){NativeShadowObserver.end();}
}
