package dev.cim.rendercapture.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.cim.rendercapture.CaptureBufferSource;
import dev.cim.rendercapture.CaptureVertexConsumer;
import dev.engine_room.flywheel.api.backend.BackendManager;
import dev.engine_room.flywheel.api.visualization.VisualizationManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforgespi.language.IModInfo;

import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Supplier;

/**
 * Walks the loaded registries after the world is ready and writes a geometry catalog per mod:
 * blocks (every state, baked quads), block entity renderers, entity renderers (per ModelPart cube),
 * item custom renderers, particle sprite sets, and the RenderTypes and shaders referenced.
 * Every category classifies its geometry as S (static), R (rigid), P (parametric, affine in time) or
 * D (dynamic) from K samples over game time and partialTick. No per-mod code: the mod set is every loaded mod
 * except the engine ids.
 */
final class CatalogWalker {

    static final String LOG = "[cimcapture]";
    static final double[] TIMES = {0.0, 0.5, 2.25, 7.75};     // game ticks: floor = game time, frac = partialTick
    static final double[] ITEM_TIMES = {0.0, 1.0, 3.0, 7.0};  // items: game time only
    static final float[] WALK = {0f, 0.4f, 0.8f, 0.2f};       // walk animation speed (LivingEntity)
    static final float[] HEAD = {0f, 25f, -40f, 60f};         // head yaw (LivingEntity)
    static final int K = TIMES.length;
    static final int MAX_FAILURES = 3000;
    static final int FULL_BRIGHT = LightTexture.FULL_BRIGHT;
    static final int NO_OVERLAY = OverlayTexture.NO_OVERLAY;
    static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
    static final Set<String> ENGINE_IDS = Set.of("minecraft", "neoforge", "cimcapture");

    private final Minecraft mc;
    private final ClientLevel level;
    private final Path root;
    private final long budgetMs;
    private final long startMs = System.currentTimeMillis();
    private final long gameTime0;
    private final BlockPos base;
    private final List<String> mods;
    private final Map<String, Map<String, Integer>> counts = new TreeMap<>();
    private final Map<String, Map<String, JsonObject>> renderTypes = new TreeMap<>();
    private final JsonArray failures = new JsonArray();
    private int failureTotal;
    private final JsonObject timing = new JsonObject();
    private final List<String> skipped = new ArrayList<>();

    CatalogWalker(Minecraft mc, ClientLevel level, Path root, long budgetMs, BlockPos base) {
        this.mc = mc;
        this.level = level;
        this.root = root;
        this.budgetMs = budgetMs;
        this.base = base;
        this.gameTime0 = level.getGameTime();
        this.mods = ModList.get().getMods().stream().map(IModInfo::getModId)
                .filter(m -> !ENGINE_IDS.contains(m)).sorted().toList();
    }

    /** Quad with its group key, RenderType, texture, shader, and vertices as x,y,z,u,v per vertex. */
    static final class QuadRec {
        final String key, rt, tex, shader;
        final int nv;
        final float[] v;

        QuadRec(String key, String rt, String tex, String shader, int nv, float[] v) {
            this.key = key;
            this.rt = rt;
            this.tex = tex;
            this.shader = shader;
            this.nv = nv;
            this.v = v;
        }
    }

    /** Classification result: per-quad class letters and counts; name is the type-level class. */
    static final class Cls {
        final String[] perQuad;
        final int[] counts = new int[4]; // S, R, P, D
        String name = "N";

        Cls(int n) {
            perQuad = new String[n];
        }

        void bump(String c) {
            counts[idx(c)]++;
        }

        JsonObject countsJson() {
            JsonObject o = new JsonObject();
            o.addProperty("S", counts[0]);
            o.addProperty("R", counts[1]);
            o.addProperty("P", counts[2]);
            o.addProperty("D", counts[3]);
            return o;
        }

        static int idx(String c) {
            return switch (c) {
                case "S" -> 0;
                case "R" -> 1;
                case "P" -> 2;
                default -> 3;
            };
        }
    }

    void run() {
        try {
            timed("blocks", this::captureBlocks);
            timed("block_entities", this::captureBlockEntities);
            timed("entities", this::captureEntities);
            timed("items", this::captureItems);
            timed("particles", this::captureParticles);
            timed("shaders", this::captureShaders);
        } finally {
            try {
                level.getLevelData().setGameTime(gameTime0);
            } catch (Throwable ignored) {
                // restore is best effort
            }
        }
        writeSummary();
        System.out.println(LOG + " catalog done in " + elapsed() + " ms, failures=" + failureTotal
                + ", skipped=" + skipped.size() + " -> " + root);
    }

    // ---------------------------------------------------------------- bookkeeping

    private interface Step {
        void run() throws Exception;
    }

    private void timed(String name, Step step) {
        long t0 = System.currentTimeMillis();
        try {
            step.run();
        } catch (Throwable t) {
            fail(name, "", "", "category", t);
        }
        timing.addProperty(name, System.currentTimeMillis() - t0);
        System.out.println(LOG + " catalog " + name + " " + (System.currentTimeMillis() - t0) + " ms");
    }

    private boolean overBudget() {
        return System.currentTimeMillis() - startMs > budgetMs;
    }

    private long elapsed() {
        return System.currentTimeMillis() - startMs;
    }

    private void count(String mod, String key, int n) {
        counts.computeIfAbsent(mod, m -> new TreeMap<>()).merge(key, n, Integer::sum);
    }

    private void fail(String category, String mod, String id, String stage, Throwable t) {
        failureTotal++;
        count(mod.isEmpty() ? "_" : mod, "fail." + category, 1);
        String msg = t.toString();
        System.out.println(LOG + " catalog FAIL " + category + " " + id + " [" + stage + "] " + clip(msg, 300));
        if (failures.size() < MAX_FAILURES) {
            JsonObject f = new JsonObject();
            f.addProperty("category", category);
            f.addProperty("mod", mod);
            f.addProperty("id", id);
            f.addProperty("stage", stage);
            f.addProperty("error", clip(msg, 300));
            failures.add(f);
        }
    }

    private static String clip(String s, int n) {
        return s == null ? "null" : s.length() <= n ? s : s.substring(0, n) + "...";
    }

    private void write(String mod, String file, JsonElement json) throws Exception {
        Path dir = root.resolve(mod);
        Files.createDirectories(dir);
        Files.writeString(dir.resolve(file), GSON.toJson(json));
    }

    private void noteRenderType(String mod, RenderType rt) {
        if (rt == null) {
            return;
        }
        String tex = rtTexture(rt);
        String shader = rtShader(rt);
        String key = String.valueOf(rt) + "|" + tex;
        Map<String, JsonObject> m = renderTypes.computeIfAbsent(mod, k -> new TreeMap<>());
        if (!m.containsKey(key)) {
            JsonObject o = new JsonObject();
            o.addProperty("render_type", String.valueOf(rt));
            o.addProperty("texture", tex);
            o.addProperty("shader", shader);
            m.put(key, o);
        }
    }

    // ---------------------------------------------------------------- category 1: block states

    private void captureBlocks() throws Exception {
        for (String mod : mods) {
            if (overBudget()) {
                skipped.add("blocks:" + mod);
                continue;
            }
            JsonObject out = new JsonObject();
            int nBlocks = 0, nStates = 0, nQuads = 0;
            for (Block block : BuiltInRegistries.BLOCK) {
                ResourceLocation id = BuiltInRegistries.BLOCK.getKey(block);
                if (!mod.equals(id.getNamespace())) {
                    continue;
                }
                if (overBudget()) {
                    skipped.add("blocks:" + mod + ":" + id);
                    break;
                }
                JsonObject bj = new JsonObject();
                JsonArray states = new JsonArray();
                try {
                    for (BlockState st : block.getStateDefinition().getPossibleStates()) {
                        try {
                            JsonObject sj = blockStateJson(mod, st);
                            nQuads += sj.getAsJsonArray("quads").size();
                            states.add(sj);
                            nStates++;
                        } catch (Throwable t) {
                            fail("blocks", mod, id.toString(), st.toString(), t);
                        }
                    }
                } catch (Throwable t) {
                    fail("blocks", mod, id.toString(), "states", t);
                }
                bj.add("states", states);
                out.add(id.toString(), bj);
                nBlocks++;
            }
            write(mod, "blocks.json", out);
            count(mod, "blocks.entries", nBlocks);
            count(mod, "blocks.states", nStates);
            count(mod, "blocks.quads", nQuads);
            System.out.println(LOG + " catalog blocks " + mod + ": " + nBlocks + " blocks, " + nStates + " states, "
                    + nQuads + " quads");
        }
    }

    private JsonObject blockStateJson(String mod, BlockState st) {
        BakedModel model = mc.getBlockRenderer().getBlockModel(st);
        RandomSource rnd = RandomSource.create(42L);
        List<BakedQuad> qs = new ArrayList<>(model.getQuads(st, null, rnd));
        for (Direction d : Direction.values()) {
            qs.addAll(model.getQuads(st, d, rnd));
        }
        RenderType rt = ItemBlockRenderTypes.getChunkRenderType(st);
        noteRenderType(mod, rt);
        JsonObject sj = new JsonObject();
        sj.addProperty("state", st.toString());
        sj.addProperty("render_type", String.valueOf(rt));
        sj.addProperty("render_shape", st.getRenderShape().name());
        sj.addProperty("custom_renderer", model.isCustomRenderer());
        sj.addProperty("ao", model.useAmbientOcclusion());
        JsonArray quads = new JsonArray();
        for (BakedQuad q : qs) {
            quads.add(bakedQuadJson(q));
        }
        sj.add("quads", quads);
        return sj;
    }

    static JsonObject bakedQuadJson(BakedQuad q) {
        int[] vs = q.getVertices();
        int stride = vs.length / 4;
        TextureAtlasSprite sp = q.getSprite();
        float su0 = sp.getU0(), su1 = sp.getU1(), sv0 = sp.getV0(), sv1 = sp.getV1();
        JsonArray pos = new JsonArray();
        float umin = Float.MAX_VALUE, vmin = Float.MAX_VALUE, umax = -Float.MAX_VALUE, vmax = -Float.MAX_VALUE;
        boolean emissive = true;
        for (int i = 0; i < 4; i++) {
            int b = i * stride;
            JsonArray p = new JsonArray();
            p.add(Float.intBitsToFloat(vs[b]));
            p.add(Float.intBitsToFloat(vs[b + 1]));
            p.add(Float.intBitsToFloat(vs[b + 2]));
            pos.add(p);
            float u = Float.intBitsToFloat(vs[b + 4]);
            float v = Float.intBitsToFloat(vs[b + 5]);
            umin = Math.min(umin, u);
            umax = Math.max(umax, u);
            vmin = Math.min(vmin, v);
            vmax = Math.max(vmax, v);
            if (stride > 6) {
                emissive &= (vs[b + 6] & 0xFFFF) >= 0xF0; // block light component at full (heuristic)
            } else {
                emissive = false;
            }
        }
        JsonObject j = new JsonObject();
        j.addProperty("face", q.getDirection() == null ? "null" : q.getDirection().getName());
        j.addProperty("sprite", sp.contents().name().toString());
        j.addProperty("atlas", sp.atlasLocation().toString());
        j.add("uv", rect(umin, vmin, umax, vmax));
        float du = su1 - su0, dv = sv1 - sv0;
        j.add("uv_sprite", rect((umin - su0) / du, (vmin - sv0) / dv, (umax - su0) / du, (vmax - sv0) / dv));
        j.addProperty("tint", q.getTintIndex());
        j.addProperty("shade", q.isShade());
        j.addProperty("emissive", emissive);
        j.add("v", pos);
        return j;
    }

    private static JsonArray rect(float a, float b, float c, float d) {
        JsonArray r = new JsonArray();
        r.add(a);
        r.add(b);
        r.add(c);
        r.add(d);
        return r;
    }

    // ---------------------------------------------------------------- category 2: block entity renderers

    private void captureBlockEntities() throws Exception {
        List<Block> allBlocks = new ArrayList<>();
        for (Block b : BuiltInRegistries.BLOCK) {
            allBlocks.add(b);
        }
        for (String mod : mods) {
            JsonObject out = new JsonObject();
            JsonObject links = new JsonObject();
            int withRenderer = 0;
            Cls agg = null;
            for (BlockEntityType<?> type : BuiltInRegistries.BLOCK_ENTITY_TYPE) {
                ResourceLocation id = BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(type);
                if (!mod.equals(id.getNamespace())) {
                    continue;
                }
                if (overBudget()) {
                    skipped.add("block_entities:" + mod + ":" + id);
                    break;
                }
                try {
                    Object[] res = captureBlockEntity(mod, id, type, allBlocks);
                    if (res != null) {
                        out.add(id.toString(), (JsonObject) res[0]);
                        if (((JsonObject) res[0]).has("flywheel_visual")) {
                            links.add(id.toString(), ((JsonObject) res[0]).get("flywheel_visual"));
                        }
                        withRenderer++;
                        count(mod, "block_entities.class." + ((Cls) res[1]).name, 1);
                    }
                } catch (Throwable t) {
                    fail("block_entities", mod, id.toString(), "capture", t);
                } finally {
                    level.setBlock(base, Blocks.AIR.defaultBlockState(), 3);
                }
            }
            write(mod, "block_entities.json", out);
            write(mod, "flywheel_links.json", links);
            count(mod, "block_entities.with_renderer", withRenderer);
            System.out.println(LOG + " catalog block_entities " + mod + ": " + withRenderer + " with renderer");
        }
    }

    /** Returns {json, cls} or null when the type has no renderer (not a failure). */
    private Object[] captureBlockEntity(String mod, ResourceLocation id, BlockEntityType<?> type, List<Block> allBlocks) throws Exception {
        Block host = null;
        for (Block b : allBlocks) {
            if (type.isValid(b.defaultBlockState())) {
                host = b;
                break;
            }
        }
        if (host == null) {
            fail("block_entities", mod, id.toString(), "host", new IllegalStateException("no block state is valid for this type"));
            return null;
        }
        BlockState st = host.defaultBlockState();
        BlockEntity probe = type.create(base, st);
        if (probe == null) {
            fail("block_entities", mod, id.toString(), "create", new IllegalStateException("create returned null"));
            return null;
        }
        BlockEntityRenderer<BlockEntity> ber = mc.getBlockEntityRenderDispatcher().getRenderer(probe);
        if (ber == null) {
            count(mod, "block_entities.no_renderer", 1);
            return null;
        }
        level.setBlock(base, st, 3);
        BlockEntity be = level.getBlockEntity(base);
        if (be == null) {
            level.setBlockEntity(probe);
            be = probe;
        }
        boolean fwLevel = false;
        try {
            fwLevel = VisualizationManager.supportsVisualization(level);
        } catch (Throwable t) {
            fail("block_entities", mod, id.toString(), "flywheel_query", t);
        }
        boolean fwBackend = BackendManager.isBackendOn();
        List<List<QuadRec>> samples = new ArrayList<>();
        List<List<DrawRecorder.Draw>> drawSamples = new ArrayList<>();
        for (int s = 0; s < K; s++) {
            setTime(TIMES[s]);
            CaptureBufferSource bs = new CaptureBufferSource();
            PoseStack ms = new PoseStack();
            DrawRecorder rec = new DrawRecorder(ms);
            ber.render(be, frac(TIMES[s]), ms, rec.wrap(bs), FULL_BRIGHT, NO_OVERLAY);
            rec.finish();
            samples.add(quadsOf(mod, bs));
            drawSamples.add(rec.draws);
        }
        Cls cls = classify(samples, TIMES);
        JsonObject bj = new JsonObject();
        if (fwLevel) {
            // Flywheel takes this block entity's visual: record the instancers it draws (FlywheelLinks)
            JsonObject link = FlywheelLinks.record(be, st);
            if (link != null) {
                bj.add("flywheel_visual", link);
            }
        }
        bj.addProperty("renderer", ber.getClass().getName());
        bj.addProperty("host_block", BuiltInRegistries.BLOCK.getKey(host).toString());
        bj.addProperty("class", cls.name);
        bj.add("quad_classes", cls.countsJson());
        // structure: the baked-quad draws (model-space quad + pose), recorded in call order
        bj.add("draws", DrawRecorder.json(drawSamples.get(0)));
        bj.addProperty("draws_n", drawSamples.get(0).size());
        bj.addProperty("quads_raw", samples.get(0).size() - drawSamples.get(0).size());
        bj.addProperty("draws_static", DrawRecorder.sameDraws(drawSamples));
        bj.addProperty("samples", K);
        bj.addProperty("quads_sample0", samples.get(0).size());
        bj.addProperty("flywheel_level_supports", fwLevel);
        bj.addProperty("flywheel_backend_on", fwBackend);
        bj.addProperty("flywheel_takeover_guess", fwLevel && samples.get(0).isEmpty());
        bj.add("groups", groupsJson(samples.get(0), cls.perQuad));
        return new Object[] {bj, cls};
    }

    // ---------------------------------------------------------------- category 3: entity renderers

    private void captureEntities() throws Exception {
        for (String mod : mods) {
            JsonObject out = new JsonObject();
            int rendered = 0;
            for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
                ResourceLocation id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
                if (!mod.equals(id.getNamespace())) {
                    continue;
                }
                if (overBudget()) {
                    skipped.add("entities:" + mod + ":" + id);
                    break;
                }
                try {
                    JsonObject ej = captureEntity(mod, id, type);
                    if (ej != null) {
                        out.add(id.toString(), ej);
                        rendered++;
                    }
                } catch (Throwable t) {
                    fail("entities", mod, id.toString(), "capture", t);
                }
            }
            write(mod, "entities.json", out);
            count(mod, "entities.rendered", rendered);
            System.out.println(LOG + " catalog entities " + mod + ": " + rendered + " rendered");
        }
    }

    private JsonObject captureEntity(String mod, ResourceLocation id, EntityType<?> type) throws Exception {
        Entity e;
        try {
            e = type.create(level);
        } catch (Throwable t) {
            fail("entities", mod, id.toString(), "create", t);
            return null;
        }
        if (e == null) {
            fail("entities", mod, id.toString(), "create", new IllegalStateException("create returned null"));
            return null;
        }
        EntityRenderer<?> r = mc.getEntityRenderDispatcher().getRenderer(e);
        if (r == null) {
            count(mod, "entities.no_renderer", 1);
            return null;
        }
        e.setPos(base.getX() + 0.5, base.getY(), base.getZ() + 0.5);
        boolean added = false;
        try {
            level.addEntity(e);
            added = true;
        } catch (Throwable t) {
            fail("entities", mod, id.toString(), "spawn", t);
        }
        try {
            List<List<QuadRec>> samples = new ArrayList<>();
            List<Map<String, List<QuadRec>>> partSamples = new ArrayList<>();
            JsonArray hierarchy = null;
            for (int s = 0; s < K; s++) {
                applyKnobs(e, s);
                CaptureBufferSource bs = new CaptureBufferSource();
                ((EntityRenderer) r).render(e, 0f, frac(TIMES[s]), new PoseStack(), bs, FULL_BRIGHT);
                samples.add(quadsOf(mod, bs));
                Map<String, ModelPart> roots = modelRoots(r);
                partSamples.add(partsOf(mod, roots));
                if (s == 0) {
                    hierarchy = new JsonArray();
                    for (Map.Entry<String, ModelPart> en : roots.entrySet()) {
                        walkHierarchy(en.getValue(), en.getKey(), hierarchy);
                    }
                }
            }
            // per part classification over the union of part keys
            Set<String> keys = new java.util.LinkedHashSet<>();
            for (Map<String, List<QuadRec>> m : partSamples) {
                keys.addAll(m.keySet());
            }
            JsonObject parts = new JsonObject();
            int[] total = new int[4];
            int totalQuads = 0;
            for (String key : keys) {
                List<List<QuadRec>> ps = new ArrayList<>();
                for (Map<String, List<QuadRec>> m : partSamples) {
                    ps.add(m.getOrDefault(key, List.of()));
                }
                Cls pc = classify(ps, TIMES);
                for (int i = 0; i < 4; i++) {
                    total[i] += pc.counts[i];
                }
                totalQuads += ps.get(0).size();
                JsonObject pj = new JsonObject();
                pj.addProperty("class", pc.name);
                pj.add("quad_classes", pc.countsJson());
                pj.add("quads", groupsJson(ps.get(0), pc.perQuad));
                parts.add(key, pj);
            }
            Cls whole = classify(samples, TIMES);
            Cls typeCls = keys.isEmpty() ? whole : fromCounts(total, totalQuads);
            JsonObject ej = new JsonObject();
            ej.addProperty("renderer", r.getClass().getName());
            ej.addProperty("entity_class", e.getClass().getName());
            ej.addProperty("living", e instanceof LivingEntity);
            ej.addProperty("added_to_level", added);
            ej.addProperty("samples", K);
            ej.add("times", doubles(TIMES));
            ej.addProperty("class", typeCls.name);
            ej.add("quad_classes", typeCls.countsJson());
            ej.addProperty("total_class_from_render_output", whole.name);
            ej.add("render_groups", groupsSummary(samples.get(0), whole.perQuad));
            ej.add("parts", parts);
            ej.add("hierarchy", hierarchy == null ? new JsonArray() : hierarchy);
            count(mod, "entities.class." + typeCls.name, 1);
            return ej;
        } finally {
            if (added) {
                try {
                    level.removeEntity(e.getId(), Entity.RemovalReason.DISCARDED);
                } catch (Throwable ignored) {
                    // removal is best effort
                }
            }
        }
    }

    private void applyKnobs(Entity e, int s) {
        setTime(TIMES[s]);
        e.tickCount = (int) Math.floor(TIMES[s]);
        if (e instanceof LivingEntity le) {
            le.walkAnimation.update(WALK[s], 1f);
            le.setYHeadRot(HEAD[s]);
            le.setYBodyRot(0f);
        }
    }

    /** Model roots of a renderer: ModelPart fields, and ModelPart fields of Model fields. */
    static Map<String, ModelPart> modelRoots(Object renderer) {
        Map<String, ModelPart> roots = new LinkedHashMap<>();
        for (Class<?> c = renderer.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) {
                    continue;
                }
                try {
                    f.setAccessible(true);
                    Object v = f.get(renderer);
                    if (v instanceof ModelPart mp) {
                        roots.putIfAbsent(f.getName(), mp);
                    } else if (v instanceof Model m) {
                        for (Class<?> mc2 = m.getClass(); mc2 != null && mc2 != Object.class; mc2 = mc2.getSuperclass()) {
                            for (Field g : mc2.getDeclaredFields()) {
                                if (Modifier.isStatic(g.getModifiers()) || !ModelPart.class.isAssignableFrom(g.getType())) {
                                    continue;
                                }
                                g.setAccessible(true);
                                Object pv = g.get(m);
                                if (pv instanceof ModelPart mp2) {
                                    roots.putIfAbsent(f.getName() + "." + g.getName(), mp2);
                                }
                            }
                        }
                    }
                } catch (Throwable ignored) {
                    // inaccessible field: skipped
                }
            }
        }
        return roots;
    }

    private static Map<String, List<QuadRec>> partsOf(String mod, Map<String, ModelPart> roots) {
        Map<String, List<QuadRec>> out = new LinkedHashMap<>();
        for (Map.Entry<String, ModelPart> en : roots.entrySet()) {
            String rootName = en.getKey();
            en.getValue().visit(new PoseStack(), (pose, path, index, cube) -> {
                CaptureVertexConsumer cvc = new CaptureVertexConsumer();
                cube.compile(pose, cvc, FULL_BRIGHT, NO_OVERLAY, -1);
                String key = rootName + ":" + path;
                List<QuadRec> list = out.computeIfAbsent(key, k -> new ArrayList<>());
                for (List<CaptureVertexConsumer.Vertex> q : cvc.quads()) {
                    list.add(toRec(key, "", "", "", q));
                }
            });
        }
        return out;
    }

    private static void walkHierarchy(ModelPart p, String path, JsonArray out) {
        JsonObject o = new JsonObject();
        o.addProperty("path", path);
        o.addProperty("visible", p.visible);
        if (p.getInitialPose() != null) {
            var rest = p.getInitialPose();
            o.add("rest", pose6(rest.x, rest.y, rest.z, rest.xRot, rest.yRot, rest.zRot));
        }
        o.add("pose", pose6(p.x, p.y, p.z, p.xRot, p.yRot, p.zRot));
        out.add(o);
        try {
            Object kids = field(p, "children");
            if (kids instanceof Map<?, ?> m) {
                for (Map.Entry<?, ?> en : m.entrySet()) {
                    if (en.getValue() instanceof ModelPart c) {
                        walkHierarchy(c, path + "/" + en.getKey(), out);
                    }
                }
            }
        } catch (Throwable ignored) {
            // children not reachable: hierarchy stops here
        }
    }

    private static JsonArray pose6(float x, float y, float z, float xr, float yr, float zr) {
        JsonArray a = new JsonArray();
        a.add(x);
        a.add(y);
        a.add(z);
        a.add(xr);
        a.add(yr);
        a.add(zr);
        return a;
    }

    // ---------------------------------------------------------------- category 4: item custom renderers

    private void captureItems() throws Exception {
        for (String mod : mods) {
            JsonObject out = new JsonObject();
            int rendered = 0;
            for (Item item : BuiltInRegistries.ITEM) {
                ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
                if (!mod.equals(id.getNamespace())) {
                    continue;
                }
                if (overBudget()) {
                    skipped.add("items:" + mod + ":" + id);
                    break;
                }
                try {
                    IClientItemExtensions ext = IClientItemExtensions.of(item);
                    BlockEntityWithoutLevelRenderer r = ext == null ? null : ext.getCustomRenderer();
                    if (r == null) {
                        count(mod, "items.no_custom_renderer", 1);
                        continue;
                    }
                    if (r.getClass() == BlockEntityWithoutLevelRenderer.class) {
                        // the vanilla default returned by IClientItemExtensions.DEFAULT: not a custom renderer
                        count(mod, "items.default_renderer", 1);
                        continue;
                    }
                    List<List<QuadRec>> samples = new ArrayList<>();
                    for (int s = 0; s < K; s++) {
                        setTime(ITEM_TIMES[s]);
                        CaptureBufferSource bs = new CaptureBufferSource();
                        r.renderByItem(new ItemStack(item), ItemDisplayContext.FIXED, new PoseStack(), bs, FULL_BRIGHT, NO_OVERLAY);
                        samples.add(quadsOf(mod, bs));
                    }
                    Cls cls = classify(samples, ITEM_TIMES);
                    JsonObject ij = new JsonObject();
                    ij.addProperty("renderer", r.getClass().getName());
                    ij.addProperty("class", cls.name);
                    ij.add("quad_classes", cls.countsJson());
                    ij.add("groups", groupsJson(samples.get(0), cls.perQuad));
                    out.add(id.toString(), ij);
                    count(mod, "items.class." + cls.name, 1);
                    rendered++;
                } catch (Throwable t) {
                    fail("items", mod, id.toString(), "capture", t);
                }
            }
            write(mod, "items.json", out);
            count(mod, "items.rendered", rendered);
            System.out.println(LOG + " catalog items " + mod + ": " + rendered + " with custom renderer");
        }
    }

    // ---------------------------------------------------------------- category 5: particle sprite sets

    @SuppressWarnings("unchecked")
    private void captureParticles() throws Exception {
        ParticleEngine pe = mc.particleEngine;
        Map<Object, Object> spriteSets = (Map<Object, Object>) field(pe, "spriteSets");
        Map<Object, Object> providers = (Map<Object, Object>) field(pe, "providers");
        for (String mod : mods) {
            JsonObject out = new JsonObject();
            int n = 0;
            for (ParticleType<?> pt : BuiltInRegistries.PARTICLE_TYPE) {
                ResourceLocation id = BuiltInRegistries.PARTICLE_TYPE.getKey(pt);
                if (!mod.equals(id.getNamespace())) {
                    continue;
                }
                try {
                    JsonObject pj = new JsonObject();
                    pj.addProperty("type", pt.getClass().getName());
                    pj.addProperty("has_provider", providers.containsKey(BuiltInRegistries.PARTICLE_TYPE.getId(pt)));
                    Object set = spriteSets.get(id);
                    if (set == null) {
                        pj.add("sprite_set", null);
                        count(mod, "particles.no_sprite_set", 1);
                    } else {
                        JsonArray names = new JsonArray();
                        for (Object o : (List<?>) field(set, "sprites")) {
                            names.add(((TextureAtlasSprite) o).contents().name().toString());
                        }
                        pj.add("sprite_set", names);
                        count(mod, "particles.sprites", names.size());
                    }
                    out.add(id.toString(), pj);
                    n++;
                } catch (Throwable t) {
                    fail("particles", mod, id.toString(), "capture", t);
                }
            }
            write(mod, "particles.json", out);
            count(mod, "particles.types", n);
        }
    }

    // ---------------------------------------------------------------- category 6: RenderTypes and shaders

    private void captureShaders() throws Exception {
        for (String mod : mods) {
            Map<String, JsonObject> rts = renderTypes.getOrDefault(mod, Map.of());
            JsonArray arr = new JsonArray();
            JsonObject shaders = new JsonObject();
            for (JsonObject rt : rts.values()) {
                arr.add(rt);
                String name = rt.has("shader") && !rt.get("shader").isJsonNull() ? rt.get("shader").getAsString() : null;
                if (name != null && !shaders.has(name)) {
                    shaders.add(name, shaderJson(name));
                }
            }
            JsonObject out = new JsonObject();
            out.add("render_types", arr);
            out.add("shaders", shaders);
            write(mod, "shaders.json", out);
            count(mod, "render_types", arr.size());
            count(mod, "shaders", shaders.size());
        }
    }

    /**
     * The program JSON for a RenderType shader name, with the resource-pack stack it came from (lowest to
     * highest priority; overrides by any pack show up here) and the vertex and fragment sources it names.
     * The name is a full resource id ("create:glowing_shader" or "rendertype_solid"); the old code treated
     * the whole string as a path under minecraft, which failed for every mod namespace.
     */
    private JsonObject shaderJson(String name) {
        JsonObject o = new JsonObject();
        try {
            ResourceLocation base = ResourceLocation.parse(name);
            ResourceLocation loc = ResourceLocation.fromNamespaceAndPath(base.getNamespace(), "shaders/core/" + base.getPath() + ".json");
            o.addProperty("json", loc.toString());
            o.add("json_stack", stackOf(loc));
            Optional<Resource> res = mc.getResourceManager().getResource(loc);
            if (res.isPresent()) {
                try (var in = res.get().open()) {
                    JsonObject def = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
                    o.add("definition", def);
                    for (String key : new String[] {"vertex", "fragment"}) {
                        if (def.has(key) && def.get(key).isJsonPrimitive()) {
                            o.add(key + "_program", programFile(def.get(key).getAsString(), key.equals("vertex") ? ".vsh" : ".fsh"));
                        }
                    }
                }
            } else {
                o.addProperty("missing", true);
            }
        } catch (Throwable t) {
            o.addProperty("error", clip(t.toString(), 200));
        }
        return o;
    }

    private JsonObject programFile(String ref, String ext) {
        JsonObject p = new JsonObject();
        try {
            ResourceLocation r = ResourceLocation.parse(ref);
            ResourceLocation f = ResourceLocation.fromNamespaceAndPath(r.getNamespace(), "shaders/core/" + r.getPath() + ext);
            p.addProperty("path", f.toString());
            p.add("stack", stackOf(f));
            Optional<Resource> res = mc.getResourceManager().getResource(f);
            if (res.isPresent()) {
                try (var in = res.get().open()) {
                    p.addProperty("text", new String(in.readAllBytes(), StandardCharsets.UTF_8));
                }
            } else {
                p.addProperty("missing", true);
            }
        } catch (Throwable t) {
            p.addProperty("error", clip(t.toString(), 200));
        }
        return p;
    }

    /** Pack ids that provide this location, lowest to highest priority. */
    private JsonArray stackOf(ResourceLocation loc) {
        JsonArray a = new JsonArray();
        try {
            for (Resource r : mc.getResourceManager().getResourceStack(loc)) {
                a.add(r.source().packId());
            }
        } catch (Throwable t) {
            a.add("error: " + clip(t.toString(), 120));
        }
        return a;
    }

    // ---------------------------------------------------------------- summary

    private void writeSummary() {
        try {
            JsonObject s = new JsonObject();
            s.addProperty("budget_ms", budgetMs);
            s.addProperty("elapsed_ms", elapsed());
            s.addProperty("start_epoch_ms", startMs);
            s.addProperty("backend", String.valueOf(BackendManager.currentBackend()));
            s.addProperty("backend_on", BackendManager.isBackendOn());
            s.add("mods", toArray(mods));
            s.add("timing_ms", timing);
            JsonArray sk = new JsonArray();
            for (String x : skipped) {
                sk.add(x);
            }
            s.add("skipped", sk);
            JsonObject cj = new JsonObject();
            for (Map.Entry<String, Map<String, Integer>> en : counts.entrySet()) {
                JsonObject m = new JsonObject();
                for (Map.Entry<String, Integer> c : en.getValue().entrySet()) {
                    m.addProperty(c.getKey(), c.getValue());
                }
                cj.add(en.getKey(), m);
            }
            s.add("counts", cj);
            s.addProperty("failures_total", failureTotal);
            s.add("failures", failures);
            Files.createDirectories(root);
            Files.writeString(root.resolve("summary.json"), GSON.toJson(s));
        } catch (Exception ex) {
            System.out.println(LOG + " could not write catalog summary: " + ex);
        }
    }

    // ---------------------------------------------------------------- capture helpers

    private void setTime(double t) {
        level.getLevelData().setGameTime(gameTime0 + (long) Math.floor(t));
    }

    static float frac(double t) {
        return (float) (t - Math.floor(t));
    }

    private List<QuadRec> quadsOf(String mod, CaptureBufferSource bs) {
        List<Map.Entry<RenderType, CaptureVertexConsumer>> es = new ArrayList<>(bs.buffers().entrySet());
        es.sort(Comparator.comparing(x -> String.valueOf(x.getKey())));
        List<QuadRec> out = new ArrayList<>();
        for (Map.Entry<RenderType, CaptureVertexConsumer> en : es) {
            RenderType rt = en.getKey();
            noteRenderType(mod, rt);
            String rs = String.valueOf(rt);
            String tex = rtTexture(rt);
            String shader = rtShader(rt);
            String key = rs + "|" + tex;
            for (List<CaptureVertexConsumer.Vertex> q : en.getValue().quads()) {
                out.add(toRec(key, rs, tex, shader, q));
            }
        }
        return out;
    }

    private static QuadRec toRec(String key, String rt, String tex, String shader, List<CaptureVertexConsumer.Vertex> q) {
        int n = q.size();
        float[] v = new float[5 * n];
        for (int i = 0; i < n; i++) {
            CaptureVertexConsumer.Vertex vx = q.get(i);
            v[5 * i] = vx.x();
            v[5 * i + 1] = vx.y();
            v[5 * i + 2] = vx.z();
            v[5 * i + 3] = vx.u();
            v[5 * i + 4] = vx.v();
        }
        return new QuadRec(key, rt, tex, shader, n, v);
    }

    static String rtTexture(RenderType rt) {
        try {
            Object state = field(rt, "state");
            Object ts = field(state, "textureState");
            Object tex = field(ts, "texture");
            if (tex instanceof Optional<?> o && o.isPresent()) {
                return String.valueOf(o.get());
            }
        } catch (Throwable ignored) {
            // not a composite RenderType, or inaccessible
        }
        return null;
    }

    static String rtShader(RenderType rt) {
        try {
            Object state = field(rt, "state");
            Object ss = field(state, "shaderState");
            Object opt = field(ss, "shader");
            if (opt instanceof Optional<?> o && o.isPresent()) {
                Object si = ((Supplier<?>) o.get()).get();
                if (si instanceof ShaderInstance s) {
                    return s.getName();
                }
            }
        } catch (Throwable ignored) {
            // no shader state
        }
        return null;
    }

    static Object field(Object o, String name) throws ReflectiveOperationException {
        if (o == null) {
            throw new NoSuchFieldException(name + " on null");
        }
        for (Class<?> c = o.getClass(); c != null; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(o);
            } catch (NoSuchFieldException ignored) {
                // search superclass
            }
        }
        throw new NoSuchFieldException(name);
    }

    // ---------------------------------------------------------------- classification

    /** Per-quad class over K samples; type-level class from the per-quad counts. */
    static Cls classify(List<List<QuadRec>> samples, double[] times) {
        int n = 0;
        boolean any = false;
        for (List<QuadRec> l : samples) {
            n = Math.max(n, l.size());
            any |= !l.isEmpty();
        }
        Cls c = new Cls(n);
        if (!any) {
            c.name = "N";
            return c;
        }
        int k = samples.size();
        for (int i = 0; i < n; i++) {
            QuadRec[] q = new QuadRec[k];
            boolean ok = true;
            for (int s = 0; s < k && ok; s++) {
                List<QuadRec> ls = samples.get(s);
                if (i >= ls.size()) {
                    ok = false;
                    break;
                }
                q[s] = ls.get(i);
                ok = q[s].key.equals(q[0].key) && q[s].nv == q[0].nv;
            }
            String cls = ok ? classifyQuad(q, times) : "D";
            c.perQuad[i] = cls;
            c.bump(cls);
        }
        c.name = nameFor(c.counts, n);
        return c;
    }

    static Cls fromCounts(int[] counts, int n) {
        Cls c = new Cls(0);
        System.arraycopy(counts, 0, c.counts, 0, 4);
        c.name = nameFor(counts, n);
        return c;
    }

    static String nameFor(int[] counts, int n) {
        if (n == 0) {
            return "N";
        }
        if (counts[0] == n) {
            return "S";
        }
        if (counts[3] == 0 && counts[2] == 0) {
            return "R";
        }
        if (counts[3] == 0) {
            return "P";
        }
        return "D";
    }

    static String classifyQuad(QuadRec[] q, double[] times) {
        int k = q.length;
        int ne = q[0].nv * 5;
        boolean same = true;
        for (int s = 1; s < k && same; s++) {
            for (int e = 0; e < ne; e++) {
                if (Math.abs(q[s].v[e] - q[0].v[e]) > 1e-5f) {
                    same = false;
                    break;
                }
            }
        }
        if (same) {
            return "S";
        }
        boolean rigid = true;
        int nv = q[0].nv;
        for (int a = 0; a < nv && rigid; a++) {
            for (int b = a + 1; b < nv && rigid; b++) {
                double d0 = dist(q[0], a, b);
                for (int s = 1; s < k; s++) {
                    if (Math.abs(dist(q[s], a, b) - d0) > 1e-3 * Math.max(1.0, d0)) {
                        rigid = false;
                        break;
                    }
                }
            }
        }
        if (rigid) {
            return "R";
        }
        boolean affine = true;
        double t0 = times[0], tl = times[k - 1];
        for (int e = 0; e < ne && affine; e++) {
            double y0 = q[0].v[e], yl = q[k - 1].v[e];
            double slope = (yl - y0) / (tl - t0);
            for (int s = 1; s < k - 1; s++) {
                double pred = y0 + slope * (times[s] - t0);
                if (Math.abs(pred - q[s].v[e]) > 1e-3 * Math.max(1.0, Math.abs(q[s].v[e]))) {
                    affine = false;
                    break;
                }
            }
        }
        return affine ? "P" : "D";
    }

    private static double dist(QuadRec r, int a, int b) {
        double dx = r.v[5 * a] - r.v[5 * b];
        double dy = r.v[5 * a + 1] - r.v[5 * b + 1];
        double dz = r.v[5 * a + 2] - r.v[5 * b + 2];
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    static JsonArray groupsJson(List<QuadRec> qs, String[] cls) {
        Map<String, JsonObject> groups = new LinkedHashMap<>();
        Map<String, JsonArray> quads = new LinkedHashMap<>();
        for (int i = 0; i < qs.size(); i++) {
            QuadRec q = qs.get(i);
            if (!groups.containsKey(q.key)) {
                JsonObject g = new JsonObject();
                g.addProperty("render_type", q.rt);
                g.addProperty("texture", q.tex);
                g.addProperty("shader", q.shader);
                groups.put(q.key, g);
                quads.put(q.key, new JsonArray());
            }
            JsonObject qj = new JsonObject();
            qj.addProperty("c", cls != null && i < cls.length && cls[i] != null ? cls[i] : "?");
            JsonArray vs = new JsonArray();
            for (int j = 0; j < q.nv; j++) {
                JsonArray va = new JsonArray();
                for (int c = 0; c < 5; c++) {
                    va.add(q.v[5 * j + c]);
                }
                vs.add(va);
            }
            qj.add("v", vs);
            quads.get(q.key).add(qj);
        }
        JsonArray out = new JsonArray();
        for (Map.Entry<String, JsonObject> en : groups.entrySet()) {
            en.getValue().add("quads", quads.get(en.getKey()));
            out.add(en.getValue());
        }
        return out;
    }

    static JsonArray groupsSummary(List<QuadRec> qs, String[] cls) {
        JsonArray arr = new JsonArray();
        Map<String, Integer> n = new LinkedHashMap<>();
        Map<String, QuadRec> first = new LinkedHashMap<>();
        for (QuadRec q : qs) {
            n.merge(q.key, 1, Integer::sum);
            first.putIfAbsent(q.key, q);
        }
        for (Map.Entry<String, Integer> en : n.entrySet()) {
            QuadRec q = first.get(en.getKey());
            JsonObject g = new JsonObject();
            g.addProperty("render_type", q.rt);
            g.addProperty("texture", q.tex);
            g.addProperty("shader", q.shader);
            g.addProperty("quads", en.getValue());
            arr.add(g);
        }
        return arr;
    }

    private static JsonArray doubles(double[] xs) {
        JsonArray a = new JsonArray();
        for (double x : xs) {
            a.add(x);
        }
        return a;
    }

    private static JsonArray toArray(List<String> xs) {
        JsonArray a = new JsonArray();
        for (String x : xs) {
            a.add(x);
        }
        return a;
    }
}
