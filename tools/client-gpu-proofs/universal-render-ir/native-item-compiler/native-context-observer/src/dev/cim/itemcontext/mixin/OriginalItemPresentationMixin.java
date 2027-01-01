package dev.cim.itemcontext.mixin;

import dev.cim.itemcontext.NativeItemPresentationObserver;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.util.List;

@Mixin(ItemRenderer.class)
public abstract class OriginalItemPresentationMixin {
 @Unique private static final String RENDER="render(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IILnet/minecraft/client/resources/model/BakedModel;)V";
 @Inject(method=RENDER,at=@At("HEAD")) private void cim$begin(ItemStack stack,ItemDisplayContext context,boolean left,PoseStack pose,MultiBufferSource buffer,int light,int overlay,BakedModel model,CallbackInfo ci){NativeItemPresentationObserver.begin(stack,context,left,pose,light,overlay,model);}
 @Inject(method=RENDER,at=@At("RETURN")) private void cim$end(ItemStack stack,ItemDisplayContext context,boolean left,PoseStack pose,MultiBufferSource buffer,int light,int overlay,BakedModel model,CallbackInfo ci){NativeItemPresentationObserver.end(stack,context,left,pose);}
 @Redirect(method=RENDER,at=@At(value="INVOKE",target="Lnet/neoforged/neoforge/client/ClientHooks;handleCameraTransforms(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/resources/model/BakedModel;Lnet/minecraft/world/item/ItemDisplayContext;Z)Lnet/minecraft/client/resources/model/BakedModel;")) private BakedModel cim$camera(PoseStack p,BakedModel model,ItemDisplayContext ctx,boolean left){return NativeItemPresentationObserver.camera(p,model,ctx,left);}
 @Redirect(method=RENDER,at=@At(value="INVOKE",target="Lnet/minecraft/client/resources/model/BakedModel;isCustomRenderer()Z")) private boolean cim$custom(BakedModel model){return NativeItemPresentationObserver.custom(model);}
 @Redirect(method=RENDER,at=@At(value="INVOKE",target="Lnet/minecraft/client/resources/model/BakedModel;getRenderPasses(Lnet/minecraft/world/item/ItemStack;Z)Ljava/util/List;")) private List<BakedModel> cim$passes(BakedModel model,ItemStack stack,boolean direct){return NativeItemPresentationObserver.passes(model,stack,direct);}
 @Redirect(method=RENDER,at=@At(value="INVOKE",target="Lnet/minecraft/client/resources/model/BakedModel;getRenderTypes(Lnet/minecraft/world/item/ItemStack;Z)Ljava/util/List;")) private List<RenderType> cim$layers(BakedModel model,ItemStack stack,boolean direct){return NativeItemPresentationObserver.layers(model,stack,direct);}
 @Redirect(method=RENDER,at=@At(value="INVOKE",target="Lnet/minecraft/client/renderer/entity/ItemRenderer;getFoilBufferDirect(Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/client/renderer/RenderType;ZZ)Lcom/mojang/blaze3d/vertex/VertexConsumer;")) private VertexConsumer cim$direct(MultiBufferSource b,RenderType t,boolean item,boolean foil){return NativeItemPresentationObserver.actualLayer(ItemRenderer.getFoilBufferDirect(b,t,item,foil),t,"getFoilBufferDirect",foil);}
 @Redirect(method=RENDER,at=@At(value="INVOKE",target="Lnet/minecraft/client/renderer/entity/ItemRenderer;getFoilBuffer(Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/client/renderer/RenderType;ZZ)Lcom/mojang/blaze3d/vertex/VertexConsumer;")) private VertexConsumer cim$foil(MultiBufferSource b,RenderType t,boolean item,boolean foil){return NativeItemPresentationObserver.actualLayer(ItemRenderer.getFoilBuffer(b,t,item,foil),t,"getFoilBuffer",foil);}
 @Redirect(method=RENDER,at=@At(value="INVOKE",target="Lnet/minecraft/client/renderer/entity/ItemRenderer;getCompassFoilBuffer(Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/client/renderer/RenderType;Lcom/mojang/blaze3d/vertex/PoseStack$Pose;)Lcom/mojang/blaze3d/vertex/VertexConsumer;")) private VertexConsumer cim$compass(MultiBufferSource b,RenderType t,PoseStack.Pose pose){return NativeItemPresentationObserver.actualLayer(ItemRenderer.getCompassFoilBuffer(b,t,pose),t,"getCompassFoilBuffer",true);}
 @Redirect(method=RENDER,at=@At(value="INVOKE",target="Lnet/minecraft/client/renderer/BlockEntityWithoutLevelRenderer;renderByItem(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II)V")) private void cim$customRenderer(BlockEntityWithoutLevelRenderer renderer,ItemStack stack,ItemDisplayContext context,PoseStack pose,MultiBufferSource buffer,int light,int overlay){NativeItemPresentationObserver.customRenderer(renderer,stack,context,pose,buffer,light,overlay);}
 @Redirect(method="renderModelLists",at=@At(value="INVOKE",target="Lnet/minecraft/client/resources/model/BakedModel;getQuads(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/Direction;Lnet/minecraft/util/RandomSource;)Ljava/util/List;"),require=2) private List<BakedQuad> cim$quads(BakedModel model,BlockState state,Direction face,RandomSource random){return NativeItemPresentationObserver.quads(model,state,face,random);}
 @Redirect(method="renderQuadList",at=@At(value="INVOKE",target="Lcom/mojang/blaze3d/vertex/VertexConsumer;putBulkData(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;Lnet/minecraft/client/renderer/block/model/BakedQuad;FFFFIIZ)V")) private void cim$quad(VertexConsumer sink,PoseStack.Pose pose,BakedQuad q,float r,float g,float b,float a,int light,int overlay,boolean baked){NativeItemPresentationObserver.bulk(sink,pose,q,r,g,b,a,light,overlay,baked);}
}
