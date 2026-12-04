package dev.cim.rendercapture;

import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer;
import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.createmod.catnip.render.SuperByteBufferCache;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockColors;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.Direction.Axis;

/**
 * Stage 2 probe: a real Create block entity renderer, KineticBlockEntityRenderer (the base of the shaft,
 * cogwheel and gearbox renderers), called through its public render(), into the capturing MultiBufferSource.
 *
 * <p>The block entity is a Create KineticBlockEntity at a shaft state (axis y), with speed 0, so the angle is 0.
 * The stubs this needs are listed in README.md. Run with {@code run.sh ber}.
 */
public final class BerCaptureProbe {

    static final int FULL_BRIGHT = 0x00F000F0;

    /** The objects of one render setup: the renderer, the block entity, and the bake. */
    public record Setup(KineticBlockEntityRenderer<KineticBlockEntity> renderer, KineticBlockEntity be,
            BlockBakery.Baked baked, BlockState state) {}

    private BerCaptureProbe() {}

    /** Boots, bakes and wires the minimal client state; the steps are listed in README.md. */
    public static Setup setup() throws Exception {
        HeadlessBoot.boot();
        List<Path> jars = new ArrayList<>();
        for (String j : System.getenv("BAKE_JARS").split(":")) {
            jars.add(Path.of(j));
        }
        ResourceManager rm = HeadlessResources.fromJars(jars);
        BlockBakeProbe.registerStandIns();
        BlockBakery.Baked baked = BlockBakery.bake(rm, List.of(
                ResourceLocation.parse("create:block/shaft"),
                ResourceLocation.parse("create:block/cogwheel_shaftless")));

        // The kinetic path reaches the block renderer, options, particles, the HUD and the render clock through
        // Minecraft.getInstance(). Give the shell the same objects the game would hold.
        Minecraft mc = HeadlessMinecraftShell.minecraft();
        Field f = Minecraft.class.getDeclaredField("blockRenderer");
        f.setAccessible(true);
        f.set(mc, new BlockRenderDispatcher(baked.shaper(), null, BlockColors.createDefault()));
        HeadlessMinecraftShell.options(false);
        HeadlessNeoForgeConfig.loadDefaults();
        HeadlessMinecraftShell.fixedClock();
        HeadlessMinecraftShell.hud();
        ParticleEngine particles = HeadlessMinecraftShell.allocate(ParticleEngine.class);
        HeadlessMinecraftShell.setField(particles, "providers", new HashMap<>());
        HeadlessMinecraftShell.setField(mc, "particleEngine", particles);
        // Lighting directions are set by the level renderer once per frame; use the vanilla level setup (CPU only).
        com.mojang.blaze3d.platform.Lighting.setupLevel();

        // Create registers its buffer-cache compartment in its client setup, which does not run headless.
        SuperByteBufferCache.getInstance().registerCompartment(KineticBlockEntityRenderer.KINETIC_BLOCK);

        Block shaft = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("create:shaft"));
        BlockState state = shaft.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Axis.Y);
        // A real BlockEntityType for the shaft (a BlockEntity validates its state against the type), registered
        // inside an unfrozen window.
        BlockEntityType<KineticBlockEntity> type = HeadlessRegistry.unfrozen(BuiltInRegistries.BLOCK_ENTITY_TYPE,
                () -> Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, ResourceLocation.parse("create:shaft"),
                        BlockEntityType.Builder.<KineticBlockEntity>of((pos, st) -> null, shaft).build(null)));
        KineticBlockEntity be = new KineticBlockEntity(type, BlockPos.ZERO, state);
        // render() skips a block entity that has no level (SafeBlockEntityRenderer.isInvalid), so attach the level shell.
        be.setLevel(HeadlessMinecraftShell.levelShell());
        KineticBlockEntityRenderer<KineticBlockEntity> renderer = new KineticBlockEntityRenderer<>(null);
        return new Setup(renderer, be, baked, state);
    }

    /** One render() into a fresh capture source. */
    public static CaptureBufferSource render(Setup s) {
        CaptureBufferSource buffers = new CaptureBufferSource();
        s.renderer().render(s.be(), 0f, new PoseStack(), buffers, FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        return buffers;
    }

    public static void main(String[] args) throws Exception {
        Locale.setDefault(Locale.ROOT);
        Setup s = setup();
        CaptureBufferSource first = render(s);
        long cold = 0;
        long t0 = System.nanoTime();
        render(s);
        cold = System.nanoTime() - t0;
        int total = 0;
        for (Map.Entry<RenderType, CaptureVertexConsumer> e : first.buffers().entrySet()) {
            total += e.getValue().quads().size();
            System.out.printf("BER renderType=%s vertices=%d quads=%d%n", e.getKey().name, e.getValue().vertexCount(),
                    e.getValue().quads().size());
        }
        System.out.println("BER totalQuads=" + total + " bakedQuads=" + bakedQuads(s.baked(), s.state()).size());

        int runs = 1000;
        for (int i = 0; i < 200; i++) {
            render(s);
        }
        long[] ns = new long[runs];
        for (int i = 0; i < runs; i++) {
            long t = System.nanoTime();
            render(s);
            ns[i] = System.nanoTime() - t;
        }
        Arrays.sort(ns);
        System.out.printf("BER capture first_call_us=%.1f steady_median_us=%.1f steady_p95_us=%.1f (200 warmup, %d runs)%n",
                cold / 1000.0, ns[runs / 2] / 1000.0, ns[(int) (runs * 0.95) - 1] / 1000.0, runs);
        System.out.printf("BER heapUsedMB=%.1f%n", BlockBakeProbe.heapMb());
    }

    /** All quads of a baked state: the null face and every direction, as the renderer sees them. */
    static List<net.minecraft.client.renderer.block.model.BakedQuad> bakedQuads(BlockBakery.Baked baked, BlockState state) {
        List<net.minecraft.client.renderer.block.model.BakedQuad> out = new ArrayList<>();
        var model = baked.modelFor(state);
        out.addAll(model.getQuads(state, null, RandomSource.create(42L)));
        for (Direction d : Direction.values()) {
            out.addAll(model.getQuads(state, d, RandomSource.create(42L)));
        }
        return out;
    }
}
