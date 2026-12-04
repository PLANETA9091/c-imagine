package dev.cim.rendercapture;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.RandomSource;
import com.simibubi.create.content.kinetics.simpleRelays.ShaftBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Stage 1 probe: bake registered block models headless and count the quads per block state.
 *
 * <p>Usage: {@code run.sh bake <blockId>...} with {@code BAKE_JARS} (colon-separated jar paths, first
 * is the vanilla client resources jar). Prints one line per block with quads per face and the
 * bake timings.
 */
public final class BlockBakeProbe {

    private BlockBakeProbe() {}

    public static void main(String[] args) throws Exception {
        Locale.setDefault(Locale.ROOT);
        long t0 = System.nanoTime();
        HeadlessBoot.boot();
        long tBoot = System.nanoTime();

        List<Path> jars = new ArrayList<>();
        for (String j : System.getenv("BAKE_JARS").split(":")) {
            jars.add(Path.of(j));
        }
        ResourceManager rm = HeadlessResources.fromJars(jars);
        System.out.printf("PROBE resourcesMs=%.1f%n", ms(System.nanoTime() - tBoot));

        // Stand-ins for mod blocks whose DeferredRegister never runs headless (see HeadlessRegistry).
        registerStandIns();
        List<ResourceLocation> partials = List.of(
                ResourceLocation.parse("create:block/shaft"),
                ResourceLocation.parse("create:block/cogwheel_shaftless"));

        BlockBakery.Baked baked = BlockBakery.bake(rm, partials);
        BlockBakery.Timings t = baked.timings();
        System.out.printf("PROBE bootMs=%.1f resourceLoadMs=%.1f blockModelsMs=%.1f stitchMs=%.1f bakeMs=%.1f applyMs=%.1f%n",
                ms(tBoot - t0), ms(t.resourceLoadNs()), ms(t.blockModelsNs()), ms(t.stitchNs()), ms(t.bakeNs()), ms(t.applyNs()));

        System.out.printf("PROBE topLevelModels=%d heapUsedMB=%.1f%n",
                baked.bakery().getBakedTopLevelModels().size(), heapMb());

        for (ResourceLocation partial : partials) {
            BakedModel model = dev.engine_room.flywheel.lib.model.baked.PartialModel.of(partial).get();
            int quads = model == null ? -1 : model.getQuads(null, null, RandomSource.create(42L)).size();
            int faces = 0;
            if (model != null) {
                for (Direction d : Direction.values()) {
                    faces += model.getQuads(null, d, RandomSource.create(42L)).size();
                }
            }
            System.out.printf("PROBE partial %s quadsNull=%d quadsFaces=%d model=%s%n", partial, quads, faces,
                    model == null ? "null" : model.getClass().getSimpleName());
        }

        for (String id : args) {
            ResourceLocation rl = ResourceLocation.parse(id);
            Block block = BuiltInRegistries.BLOCK.get(rl);
            if (block == null || BuiltInRegistries.BLOCK.getKey(block).equals(BuiltInRegistries.BLOCK.getDefaultKey())) {
                System.out.println("PROBE block " + id + " not in BuiltInRegistries.BLOCK");
                continue;
            }
            int states = 0;
            int quadsTotal = 0;
            long lookupNs = 0;
            for (BlockState state : BlockBakery.statesOf(block)) {
                long s = System.nanoTime();
                BakedModel model = baked.modelFor(state);
                int quads = 0;
                for (Direction d : Direction.values()) {
                    quads += model.getQuads(state, d, RandomSource.create(42L)).size();
                }
                quads += model.getQuads(state, null, RandomSource.create(42L)).size();
                lookupNs += System.nanoTime() - s;
                quadsTotal += quads;
                states++;
                if (states <= 3) {
                    System.out.printf("PROBE %s state=%s quads=%d model=%s%n", id, state, quads, model.getClass().getSimpleName());
                }
            }
            System.out.printf("PROBE %s states=%d quadsTotal=%d lookupUs=%.1f%n", id, states, quadsTotal, lookupNs / 1000.0);
        }
    }

    static void registerStandIns() {
        Map<ResourceLocation, Supplier<? extends Block>> blocks = new LinkedHashMap<>();
        blocks.put(ResourceLocation.parse("biomesoplenty:fir_planks"), () -> new Block(BlockBehaviour.Properties.of()));
        blocks.put(ResourceLocation.parse("biomesoplenty:fir_fence"), () -> new FenceBlock(BlockBehaviour.Properties.of()));
        blocks.put(ResourceLocation.parse("biomesoplenty:fir_log"), () -> new RotatedPillarBlock(BlockBehaviour.Properties.of()));
        // Create's own ShaftBlock (it implements IRotate, which the kinetic renderer casts to).
        blocks.put(ResourceLocation.parse("create:shaft"), () -> new ShaftBlock(BlockBehaviour.Properties.of()));
        blocks.put(ResourceLocation.parse("create:cogwheel"), () -> new RotatedPillarBlock(BlockBehaviour.Properties.of()));
        HeadlessRegistry.registerBlocks(blocks);
    }

    static double heapMb() {
        Runtime rt = Runtime.getRuntime();
        System.gc();
        return (rt.totalMemory() - rt.freeMemory()) / (1024.0 * 1024.0);
    }

    static double ms(long ns) {
        return ns / 1e6;
    }
}
