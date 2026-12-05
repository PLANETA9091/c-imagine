package dev.cim.rendercapture.client;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer;
import dev.cim.rendercapture.CaptureBufferSource;
import dev.cim.rendercapture.CaptureVertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.WorldDimensions;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import samebutdifferent.ecologics.client.model.SquirrelModel;
import samebutdifferent.ecologics.client.renderer.entity.SquirrelRenderer;
import samebutdifferent.ecologics.entity.Squirrel;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * Client probe. Runs on the real client (FML, Mixin, all mods' client setup, real resource reload). Creates a
 * superflat singleplayer world, then captures into {@code cim.capture.out}/capture.json:
 * block-model quads (fir_planks, fir_fence, shaft), one Create kinetic BER at a given speed, and the Ecologics
 * squirrel model after setupAnim with given inputs. Halts the JVM when done. Output only; no framebuffer.
 */
@Mod(value = "cimcapture", dist = Dist.CLIENT)
public final class CaptureClientMod {

    private static final String LOG = "[cimcapture]";
    /** Whole-run limit from JVM start; -Dcim.capture.limit_ms overrides (the title phase needs client ticks, which are slow under host load). */
    private static final long LIMIT_MS = Long.getLong("cim.capture.limit_ms", 1_800_000L);
    private static final float SHAFT_SPEED = 32f;
    private static final float LIMB_SWING = 1.3f;
    private static final float LIMB_AMOUNT = 0.6f;
    private static final float AGE = 17.5f;
    private static final float HEAD_YAW = -20f;
    private static final float HEAD_PITCH = 15f;
    private static final int TIMING_WARMUP = 50;
    private static final int TIMING_RUNS = 200;

    private enum Phase { TITLE, CREATE, WAIT_WORLD, CAPTURE, DONE }

    private final long jvmStartMs;
    private final Path outDir;
    private final JsonObject out = new JsonObject();
    private Phase phase = Phase.TITLE;
    private int ticks;
    private long titleMs, createMs, worldMs;

    public CaptureClientMod() {
        this.jvmStartMs = ProcessHandle.current().info().startInstant().map(Instant::toEpochMilli).orElse(-1L);
        this.outDir = Path.of(System.getProperty("cim.capture.out", "capture-out"));
        NeoForge.EVENT_BUS.addListener(this::onTick);
        System.out.println(LOG + " constructed, jvmStartMs=" + jvmStartMs);
    }

    private void onTick(ClientTickEvent.Post event) {
        if (phase == Phase.DONE) {
            return;
        }
        long now = System.currentTimeMillis();
        try {
            if (jvmStartMs > 0 && now - jvmStartMs > LIMIT_MS) {
                Minecraft st = Minecraft.getInstance();
                fail("timeout waiting for phase " + phase + " screen=" + (st == null ? null : st.screen)
                        + " overlay=" + (st == null ? null : st.getOverlay()));
                return;
            }
            Minecraft mc = Minecraft.getInstance();
            switch (phase) {
                case TITLE -> {
                    if (mc.getOverlay() == null && mc.screen instanceof TitleScreen) {
                        if (++ticks >= 40) {
                            titleMs = now;
                            ticks = 0;
                            phase = Phase.CREATE;
                            System.out.println(LOG + " title screen reached");
                        }
                    } else {
                        ticks = 0;
                    }
                }
                case CREATE -> {
                    createWorld(mc);
                    createMs = now;
                    phase = Phase.WAIT_WORLD;
                    System.out.println(LOG + " world creation requested");
                }
                case WAIT_WORLD -> {
                    if (mc.level != null && mc.player != null && mc.screen == null) {
                        if (++ticks >= 100) {
                            worldMs = now;
                            phase = Phase.CAPTURE;
                            System.out.println(LOG + " world ready, capturing");
                        }
                    }
                }
                case CAPTURE -> {
                    capture(mc);
                    runCatalog(mc);
                    finish();
                }
                default -> { }
            }
        } catch (Throwable t) {
            fail(t.toString());
        }
    }

    private void createWorld(Minecraft mc) {
        String name = "cimcap" + Long.toString(System.currentTimeMillis(), 36);
        LevelSettings settings = new LevelSettings(name, GameType.CREATIVE, false, Difficulty.PEACEFUL, true,
                new GameRules(), WorldDataConfiguration.DEFAULT);
        WorldOptions options = new WorldOptions(0L, false, false);
        Function<RegistryAccess, WorldDimensions> dims = reg -> reg.lookupOrThrow(Registries.WORLD_PRESET)
                .getOrThrow(WorldPresets.FLAT).value().createWorldDimensions();
        mc.createWorldOpenFlows().createFreshLevel(name, settings, options, dims, mc.screen);
        out.addProperty("world", name);
    }

    private void capture(Minecraft mc) throws Exception {
        long t0 = System.nanoTime();
        JsonObject timing = new JsonObject();
        timing.addProperty("jvm_start_ms", jvmStartMs);
        timing.addProperty("title_ms", titleMs);
        timing.addProperty("world_requested_ms", createMs);
        timing.addProperty("world_ready_ms", worldMs);
        out.add("timing", timing);
        JsonObject env = new JsonObject();
        env.addProperty("gl", "see client-stdout (EARLYDISPLAY GL info)");
        out.add("env", env);

        // 1. block models, all states, quads as the vanilla getQuads (null face + each face, fixed seed)
        JsonObject blocks = new JsonObject();
        for (String id : List.of("biomesoplenty:fir_planks", "biomesoplenty:fir_fence", "create:shaft")) {
            Block block = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id));
            JsonArray states = new JsonArray();
            if (block == null) {
                blocks.addProperty(id, "missing");
                continue;
            }
            long b0 = System.nanoTime();
            for (BlockState st : block.getStateDefinition().getPossibleStates()) {
                BakedModel model = mc.getBlockRenderer().getBlockModel(st);
                RandomSource rnd = RandomSource.create(42L);
                List<BakedQuad> qs = new ArrayList<>(model.getQuads(st, null, rnd));
                for (Direction d : Direction.values()) {
                    qs.addAll(model.getQuads(st, d, rnd));
                }
                JsonObject s = new JsonObject();
                s.addProperty("state", st.toString());
                JsonArray quads = new JsonArray();
                for (BakedQuad q : qs) {
                    quads.add(quadJson(q));
                }
                s.add("quads", quads);
                states.add(s);
            }
            JsonObject b = new JsonObject();
            b.addProperty("bake_capture_us", (System.nanoTime() - b0) / 1000);
            b.add("states", states);
            blocks.add(id, b);
        }
        out.add("block_models", blocks);

        // 2. Create kinetic BER: a real shaft block entity at SHAFT_SPEED, rendered by the registered renderer
        ClientLevel level = mc.level;
        BlockPos pos = mc.player.blockPosition().offset(3, 2, 0);
        BlockState shaft = AllBlocks.SHAFT.get().defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.Y);
        level.setBlock(pos, shaft, 3);
        BlockEntity be = level.getBlockEntity(pos);
        if (be == null) {
            be = ((EntityBlock) shaft.getBlock()).newBlockEntity(pos, shaft);
            level.setBlockEntity(be);
        }
        KineticBlockEntity kbe = (KineticBlockEntity) be;
        kbe.setSpeed(SHAFT_SPEED);
        float angleBefore = KineticBlockEntityRenderer.getAngleForBe(kbe, pos, Direction.Axis.Y);
        BlockEntityRenderer<BlockEntity> ber = mc.getBlockEntityRenderDispatcher().getRenderer(be);
        CaptureBufferSource bs = new CaptureBufferSource();
        ber.render(be, 0f, new PoseStack(), bs, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        float angleAfter = KineticBlockEntityRenderer.getAngleForBe(kbe, pos, Direction.Axis.Y);
        JsonObject berJ = new JsonObject();
        berJ.addProperty("speed", SHAFT_SPEED);
        berJ.addProperty("angle_before_deg", angleBefore);
        berJ.addProperty("angle_after_deg", angleAfter);
        berJ.addProperty("state", shaft.toString());
        berJ.addProperty("flywheel_backend_on", dev.engine_room.flywheel.api.backend.BackendManager.isBackendOn());
        berJ.addProperty("flywheel_current_backend", String.valueOf(dev.engine_room.flywheel.api.backend.BackendManager.currentBackend()));
        berJ.addProperty("flywheel_supports_visualization", dev.engine_room.flywheel.api.visualization.VisualizationManager.supportsVisualization(level));
        berJ.add("buffers", buffersJson(bs));
        long[] berNs = new long[TIMING_RUNS];
        for (int i = 0; i < TIMING_WARMUP + TIMING_RUNS; i++) {
            CaptureBufferSource b2 = new CaptureBufferSource();
            long s0 = System.nanoTime();
            ber.render(be, 0f, new PoseStack(), b2, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
            long s1 = System.nanoTime();
            if (i >= TIMING_WARMUP) {
                berNs[i - TIMING_WARMUP] = s1 - s0;
            }
        }
        berJ.addProperty("steady_median_ns", median(berNs));
        berJ.addProperty("steady_p95_ns", percentile(berNs, 95));
        level.removeBlockEntity(pos);
        level.setBlock(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
        out.add("ber_shaft", berJ);

        // 3. Ecologics squirrel: real entity, real renderer and model, setupAnim with fixed inputs
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.fromNamespaceAndPath("ecologics", "squirrel"));
        Entity e = type.create(level);
        Squirrel squirrel = (Squirrel) e;
        SquirrelRenderer sr = (SquirrelRenderer) (Object) mc.getEntityRenderDispatcher().getRenderer(squirrel);
        SquirrelModel model = sr.getModel();
        model.setupAnim(squirrel, LIMB_SWING, LIMB_AMOUNT, AGE, HEAD_YAW, HEAD_PITCH);
        ResourceLocation tex = sr.getTextureLocation(squirrel);
        CaptureBufferSource sb = new CaptureBufferSource();
        model.renderToBuffer(new PoseStack(), sb.getBuffer(model.renderType(tex)), LightTexture.FULL_BRIGHT,
                OverlayTexture.NO_OVERLAY, -1);
        JsonObject sq = new JsonObject();
        sq.addProperty("entity", "ecologics:squirrel");
        sq.addProperty("texture", tex.toString());
        sq.addProperty("limb_swing", LIMB_SWING);
        sq.addProperty("limb_amount", LIMB_AMOUNT);
        sq.addProperty("age_in_ticks", AGE);
        sq.addProperty("head_yaw", HEAD_YAW);
        sq.addProperty("head_pitch", HEAD_PITCH);
        sq.add("buffers", buffersJson(sb));
        long[] sqNs = new long[TIMING_RUNS];
        for (int i = 0; i < TIMING_WARMUP + TIMING_RUNS; i++) {
            CaptureBufferSource b2 = new CaptureBufferSource();
            long s0 = System.nanoTime();
            model.renderToBuffer(new PoseStack(), b2.getBuffer(model.renderType(tex)), LightTexture.FULL_BRIGHT,
                    OverlayTexture.NO_OVERLAY, -1);
            long s1 = System.nanoTime();
            if (i >= TIMING_WARMUP) {
                sqNs[i - TIMING_WARMUP] = s1 - s0;
            }
        }
        sq.addProperty("steady_median_ns", median(sqNs));
        sq.addProperty("steady_p95_ns", percentile(sqNs, 95));
        out.add("squirrel", sq);

        out.addProperty("capture_ms", (System.nanoTime() - t0) / 1_000_000L);
        out.addProperty("capture_end_ms", System.currentTimeMillis());
        out.addProperty("vm_hwm_kb", procStatusKb("VmHWM"));
        out.addProperty("vm_rss_kb", procStatusKb("VmRSS"));
        Runtime rt = Runtime.getRuntime();
        out.addProperty("heap_used_mb", (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024));
        phase = Phase.DONE;
    }

    /** Registry walk after the probe: per-mod geometry catalog (see CatalogWalker). Failures never lose the probe. */
    private void runCatalog(Minecraft mc) {
        if (!Boolean.parseBoolean(System.getProperty("cim.catalog", "true"))) {
            return;
        }
        Path dir = Path.of(System.getProperty("cim.catalog.out", outDir.resolve("catalog").toString()));
        long budget = Long.parseLong(System.getProperty("cim.catalog.budget_ms", "480000"));
        try {
            BlockPos base = mc.player.blockPosition().offset(6, 0, 6);
            new CatalogWalker(mc, mc.level, dir, budget, base).run();
            out.addProperty("catalog_dir", dir.toString());
        } catch (Throwable t) {
            out.addProperty("catalog_error", t.toString());
            System.out.println(LOG + " catalog failed: " + t);
        }
    }

    private static JsonObject quadJson(BakedQuad q) {
        int[] vs = q.getVertices();
        int stride = vs.length / 4;
        JsonObject j = new JsonObject();
        j.addProperty("face", q.getDirection() == null ? "null" : q.getDirection().getName());
        j.addProperty("sprite", q.getSprite().contents().name().toString());
        j.addProperty("tint", q.getTintIndex());
        j.addProperty("shade", q.isShade());
        JsonArray v = new JsonArray();
        for (int i = 0; i < 4; i++) {
            int b = i * stride;
            JsonArray a = new JsonArray();
            a.add(Float.intBitsToFloat(vs[b]));
            a.add(Float.intBitsToFloat(vs[b + 1]));
            a.add(Float.intBitsToFloat(vs[b + 2]));
            a.add(Float.intBitsToFloat(vs[b + 4]));
            a.add(Float.intBitsToFloat(vs[b + 5]));
            v.add(a);
        }
        j.add("v", v);
        j.addProperty("vertex_stride", stride);
        return j;
    }

    private static JsonArray buffersJson(CaptureBufferSource bs) {
        JsonArray arr = new JsonArray();
        for (var entry : bs.buffers().entrySet()) {
            RenderType rt = entry.getKey();
            CaptureVertexConsumer cvc = entry.getValue();
            JsonObject bj = new JsonObject();
            bj.addProperty("render_type", rt.toString());
            bj.addProperty("vertices", cvc.vertexCount());
            JsonArray quads = new JsonArray();
            for (List<CaptureVertexConsumer.Vertex> quad : cvc.quads()) {
                JsonArray qa = new JsonArray();
                for (CaptureVertexConsumer.Vertex vx : quad) {
                    JsonArray va = new JsonArray();
                    va.add(vx.x()); va.add(vx.y()); va.add(vx.z());
                    va.add(vx.u()); va.add(vx.v());
                    va.add(vx.nx()); va.add(vx.ny()); va.add(vx.nz());
                    va.add(vx.argb());
                    qa.add(va);
                }
                quads.add(qa);
            }
            bj.add("quads", quads);
            arr.add(bj);
        }
        return arr;
    }

    private static long median(long[] xs) {
        long[] s = xs.clone();
        java.util.Arrays.sort(s);
        return s[s.length / 2];
    }

    private static long percentile(long[] xs, int p) {
        long[] s = xs.clone();
        java.util.Arrays.sort(s);
        return s[Math.min(s.length - 1, (int) Math.ceil(p / 100.0 * s.length) - 1)];
    }

    private static long procStatusKb(String key) {
        try {
            for (String line : Files.readAllLines(Path.of("/proc/self/status"))) {
                if (line.startsWith(key + ":")) {
                    return Long.parseLong(line.replaceAll("[^0-9]", ""));
                }
            }
        } catch (Exception ignored) {
            // not Linux or unreadable
        }
        return -1L;
    }

    private void finish() {
        write();
        System.out.println(LOG + " capture done, wrote " + outDir.resolve("capture.json"));
        System.out.flush();
        Runtime.getRuntime().halt(0);
    }

    private void fail(String why) {
        out.addProperty("error", why);
        phase = Phase.DONE;
        write();
        System.out.println(LOG + " FAILED: " + why);
        System.out.flush();
        Runtime.getRuntime().halt(2);
    }

    private void write() {
        try {
            Files.createDirectories(outDir);
            Files.writeString(outDir.resolve("capture.json"), new GsonBuilder().disableHtmlEscaping().create().toJson(out));
        } catch (Exception ex) {
            System.out.println(LOG + " could not write output: " + ex);
        }
    }
}
