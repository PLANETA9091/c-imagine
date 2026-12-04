package dev.cim.rendercapture;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import net.minecraft.client.color.block.BlockColors;
import net.minecraft.client.renderer.block.model.BlockModel;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.resources.model.AtlasSet;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelBakery;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.client.resources.model.UnbakedModel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.profiling.InactiveProfiler;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Runs the vanilla block-model bake headless: the same steps as ModelManager.reload, but the
 * GL upload (TextureAtlas.upload, reached only through StitchResult.upload) is never called.
 *
 * <p>The sprite atlas is stitched by the real AtlasSet.scheduleLoad (CPU only: resource reads,
 * PNG decode through NativeImage, Stitcher), so every sprite has a real atlas UV rect. Nothing
 * reads a GL texture id. ModelManager's private steps are reached by reflection, since the
 * public reload() also runs the texture upload and the render-thread asserts.
 */
public final class BlockBakery {

    /** Timings of one bake, in nanoseconds. */
    public record Timings(long resourceLoadNs, long blockModelsNs, long stitchNs, long bakeNs, long applyNs) {
        public long totalNs() {
            return resourceLoadNs + blockModelsNs + stitchNs + bakeNs + applyNs;
        }
    }

    /** Result of a bake: the ModelManager with its state-to-model cache filled. */
    public record Baked(ModelManager manager, ModelBakery bakery, Map<ResourceLocation, Object> stitched, Timings timings) {
        public BakedModel modelFor(BlockState state) {
            return manager.getBlockModelShaper().getBlockModel(state);
        }
        public BlockModelShaper shaper() {
            return manager.getBlockModelShaper();
        }
    }

    /** Mipmap level passed to atlas stitching; the vanilla client uses the configured max mip level. */
    static final int MIP_LEVEL = 4;

    /** Strong references to bound PartialModels, so the weak map keeps them. */
    private static final List<Object> PINNED_PARTIALS = new ArrayList<>();

    private BlockBakery() {}

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static Baked bake(ResourceManager rm) throws Exception {
        return bake(rm, List.of());
    }

    /**
     * @param extraModels model locations (e.g. create:block/shaft) that are not referenced by any
     *     blockstate, registered as standalone top-level models before the bake, the way Flywheel's
     *     PartialModel.of is consumed after ModelEvent.RegisterAdditional.
     */
    public static Baked bake(ResourceManager rm, List<ResourceLocation> extraModels) throws Exception {
        HeadlessClientStubs.install();
        Executor exec = Runnable::run;
        ProfilerFiller profiler = InactiveProfiler.INSTANCE;

        long t0 = System.nanoTime();
        // Resource reads for block models and blockstates happen inside the loaders below.
        BlockColors colors = BlockColors.createDefault();
        ModelManager mm = new ModelManager(new TextureManager(rm), colors, MIP_LEVEL);
        long t1 = System.nanoTime();

        // ModelManager.reload starts with GeometryLoaderManager.init(); without it, a model with a
        // "loader" key (neoforge:obj, or a mod's custom loader) fails to deserialize.
        HeadlessGeometryLoaders.install(rm);
        Map<ResourceLocation, BlockModel> models = (Map<ResourceLocation, BlockModel>) invokeStatic(
                ModelManager.class, "loadBlockModels", new Class<?>[] {ResourceManager.class, Executor.class}, rm, exec)
                .get();
        Map<ResourceLocation, Object> blockStates = (Map<ResourceLocation, Object>) invokeStatic(
                ModelManager.class, "loadBlockStates", new Class<?>[] {ResourceManager.class, Executor.class}, rm, exec)
                .get();
        long t2 = System.nanoTime();

        AtlasSet atlases = (AtlasSet) field(mm, "atlases");
        Map<ResourceLocation, CompletableFuture<?>> pending = (Map<ResourceLocation, CompletableFuture<?>>)
                (Map<?, ?>) atlases.scheduleLoad(rm, MIP_LEVEL, exec);
        Map<ResourceLocation, Object> stitched = new java.util.LinkedHashMap<>();
        for (Map.Entry<ResourceLocation, CompletableFuture<?>> e : pending.entrySet()) {
            stitched.put(e.getKey(), e.getValue().join());
        }
        long t3 = System.nanoTime();

        ModelBakery bakery = new ModelBakery(colors, profiler, models, (Map) blockStates);
        Method register = ModelBakery.class.getDeclaredMethod("registerModelAndLoadDependencies",
                ModelResourceLocation.class, UnbakedModel.class);
        register.setAccessible(true);
        for (ResourceLocation extra : extraModels) {
            // Model maps are keyed by the file id (models/<path>.json), as in ModelBakery.MODEL_LISTER.
            BlockModel unbaked = models.get(ModelBakery.MODEL_LISTER.idToFile(extra));
            if (unbaked == null) {
                List<ResourceLocation> similar = new ArrayList<>();
                for (ResourceLocation k : models.keySet()) {
                    if (k.getPath().endsWith(extra.getPath().substring(extra.getPath().lastIndexOf('/') + 1))) {
                        similar.add(k);
                    }
                }
                throw new IllegalStateException("no block model JSON for " + extra + "; keys with same name: " + similar
                        + "; total models=" + models.size() + "; namespaces=" + models.keySet().stream()
                        .map(ResourceLocation::getNamespace).distinct().toList()
                        + "; sampleCreate=" + models.keySet().stream().filter(k -> k.getNamespace().equals("create"))
                        .limit(5).toList());
            }
            register.invoke(bakery, ModelResourceLocation.standalone(extra), unbaked);
        }
        Method loadModels = ModelManager.class.getDeclaredMethod("loadModels", ProfilerFiller.class, Map.class, ModelBakery.class);
        loadModels.setAccessible(true);
        Object reloadState = loadModels.invoke(mm, profiler, stitched, bakery);
        long t4 = System.nanoTime();

        applyWithoutUpload(mm, reloadState, profiler);
        long t5 = System.nanoTime();

        Map<?, ?> registry = bakery.getBakedTopLevelModels();
        for (ResourceLocation extra : extraModels) {
            Object baked = registry.get(ModelResourceLocation.standalone(extra));
            if (baked == null) {
                throw new IllegalStateException("extra model not baked: " + extra);
            }
            // PartialModel.ALL holds its values weakly, so the bound instance is pinned here.
            dev.engine_room.flywheel.lib.model.baked.PartialModel partial =
                    dev.engine_room.flywheel.lib.model.baked.PartialModel.of(extra);
            setField(partial, "bakedModel", baked);
            PINNED_PARTIALS.add(partial);
        }
        return new Baked(mm, bakery, stitched, new Timings(t1 - t0, t2 - t1, t3 - t2, t4 - t3, t5 - t4));
    }

    /**
     * ModelManager.apply without the atlas upload. The vanilla method first calls
     * {@code StitchResult.upload()} for every atlas (TextureAtlas.upload, which generates a GL texture id
     * and copies the stitched pixels), then installs the baked registry and the state cache. This copies
     * the second half field for field, and the ClientHooks.onModelBake call. Sprite UV rects are already
     * fixed by the stitch, so nothing on this path needs the upload.
     */
    static void applyWithoutUpload(ModelManager mm, Object state, ProfilerFiller profiler) throws Exception {
        ModelBakery bakery = (ModelBakery) accessor(state, "modelBakery");
        BakedModel missing = (BakedModel) accessor(state, "missingModel");
        Map<?, ?> cache = (Map<?, ?>) accessor(state, "modelCache");

        Map<?, ?> registry = bakery.getBakedTopLevelModels();
        setField(mm, "bakedRegistry", registry);
        setField(mm, "modelGroups", bakery.getModelGroups());
        setField(mm, "missingModel", missing);
        setField(mm, "modelBakery", bakery);

        Method onBake = Class.forName("net.neoforged.neoforge.client.ClientHooks").getDeclaredMethod(
                "onModelBake", ModelManager.class, Map.class, ModelBakery.class);
        onBake.invoke(null, mm, registry, bakery);
        mm.getBlockModelShaper().replaceCache((Map) cache);
    }

    /** Reads a record component of a package-private record (ReloadState). */
    static Object accessor(Object record, String name) throws Exception {
        Method m = record.getClass().getDeclaredMethod(name);
        m.setAccessible(true);
        return m.invoke(record);
    }

    static void setField(Object target, String name, Object value) throws Exception {
        Field f = target.getClass().getDeclaredField(name);
        f.setAccessible(true);
        f.set(target, value);
    }

    /** All block states of a registered block, in StateDefinition order. */
    public static List<BlockState> statesOf(net.minecraft.world.level.block.Block block) {
        return new ArrayList<>(block.getStateDefinition().getPossibleStates());
    }

    static CompletableFuture<?> invokeStatic(Class<?> owner, String name, Class<?>[] types, Object... args) throws Exception {
        Method m = owner.getDeclaredMethod(name, types);
        m.setAccessible(true);
        return (CompletableFuture<?>) m.invoke(null, args);
    }

    static Object field(Object target, String name) throws Exception {
        Field f = target.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(target);
    }
}
