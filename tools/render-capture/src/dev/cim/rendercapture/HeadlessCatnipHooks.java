package dev.cim.rendercapture;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.Iterator;
import java.util.Locale;
import net.createmod.catnip.client.render.model.ShadeSeparatedBufferSource;
import net.createmod.catnip.client.render.model.ShadeSeparatedResultConsumer;
import net.createmod.catnip.platform.services.ModClientHooksHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;

/**
 * Headless provider for Catnip's ModClientHooksHelper. Registered through
 * {@code headless-services/META-INF/services/net.createmod.catnip.platform.services.ModClientHooksHelper},
 * which the run script puts ahead of the NeoForge provider on the classpath.
 *
 * <p>The NeoForge provider reads Ponder's ParticleEngine accessor, which exists only after Mixin has
 * transformed the class, and Mixin does not run in this JVM. This provider answers only the locale.
 * Every geometry method throws, so a run that reaches the client hooks fails instead of emitting
 * nothing. The throws are what show where the bake or capture needs the real hook.
 */
public final class HeadlessCatnipHooks implements ModClientHooksHelper {

    private static UnsupportedOperationException headless(String what) {
        return new UnsupportedOperationException("headless Catnip client hook not implemented: " + what);
    }

    @Override
    public Locale getCurrentLocale() {
        return Locale.ROOT;
    }

    @Override
    public <T extends ParticleOptions> Particle createParticleFromData(T options, ClientLevel level, double x, double y,
            double z, double vx, double vy, double vz) {
        throw headless("createParticleFromData");
    }

    @Override
    public Minecraft getMinecraftFromScreen(Screen screen) {
        throw headless("getMinecraftFromScreen");
    }

    @Override
    public boolean isKeyPressed(KeyMapping mapping) {
        return false;
    }

    @Override
    public void enableStencilBuffer(RenderTarget target) {
        throw headless("enableStencilBuffer");
    }

    @Override
    public void renderFullFluidState(PoseStack ps, MultiBufferSource.BufferSource buffer, FluidState state) {
        throw headless("renderFullFluidState");
    }

    @Override
    public void bufferModel(BakedModel model, BlockPos pos, BlockAndTintGetter level, BlockState state, PoseStack ps,
            ShadeSeparatedBufferSource buffer) {
        throw headless("bufferModel(ShadeSeparatedBufferSource)");
    }

    @Override
    public void bufferModel(BakedModel model, BlockPos pos, BlockAndTintGetter level, BlockState state, PoseStack ps,
            ShadeSeparatedResultConsumer buffer) {
        // The same bufferer NeoForge's provider calls. It reads the world only through the level argument.
        net.createmod.catnip.impl.client.render.model.BakedModelBuffererImpl.bufferModel(model, pos, level, state, ps, buffer);
    }

    @Override
    public void bufferBlocks(Iterator<BlockPos> positions, BlockAndTintGetter level, PoseStack ps, boolean shade,
            ShadeSeparatedBufferSource buffer) {
        throw headless("bufferBlocks(ShadeSeparatedBufferSource)");
    }

    @Override
    public void bufferBlocks(Iterator<BlockPos> positions, BlockAndTintGetter level, PoseStack ps, boolean shade,
            ShadeSeparatedResultConsumer buffer) {
        throw headless("bufferBlocks(ShadeSeparatedResultConsumer)");
    }

    @Override
    public Iterable<RenderType> getRenderTypesForBlockModel(BlockState state, RandomSource random, BlockEntity be) {
        throw headless("getRenderTypesForBlockModel");
    }

    @Override
    public boolean doesBlockModelContainRenderType(RenderType type, BlockState state, RandomSource random, BlockEntity be) {
        throw headless("doesBlockModelContainRenderType");
    }

    @Override
    public void tesselateBlockVirtual(BlockRenderDispatcher dispatcher, BakedModel model, BlockState state, BlockPos pos,
            PoseStack ps, VertexConsumer consumer, boolean checkSides, RandomSource random, long seed, int packedOverlay,
            RenderType renderType) {
        throw headless("tesselateBlockVirtual");
    }

    @Override
    public void renderGuiGameElementModel(BlockRenderDispatcher dispatcher, MultiBufferSource.BufferSource buffer,
            PoseStack ps, BlockState state, BakedModel model, int light, BlockEntity be) {
        throw headless("renderGuiGameElementModel");
    }

    @Override
    public void renderVirtualBlockStateModel(BlockRenderDispatcher dispatcher, PoseStack ps, VertexConsumer consumer,
            BlockState state, BakedModel model, float r, float g, float b, RenderType renderType) {
        throw headless("renderVirtualBlockStateModel");
    }

    @Override
    public void vertexConsumerPutBulkDataWithAlpha(VertexConsumer consumer, PoseStack.Pose pose, BakedQuad quad,
            float r, float g, float b, float alpha, int light, int overlay) {
        throw headless("vertexConsumerPutBulkDataWithAlpha");
    }
}
