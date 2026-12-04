package dev.cim.rendercapture;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Bake checks against counts that do not depend on the bake code: a block's quads per state, and the position
 * range of every quad. Needs BAKE_JARS (vanilla and BOP and Create jars) and LWJGL natives. Run with
 * {@code run.sh bake-test}.
 */
public final class BakeTest {

    private static int checks;
    private static int failures;

    public static void main(String[] args) throws Exception {
        Locale.setDefault(Locale.ROOT);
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

        // Counts. A simple block has one state and one unculled set; a multipart fence has 32 states, one per
        // east/north/south/west/waterlogged combination.
        check(stateCount(baked, "minecraft:oak_planks") == 1, "oak_planks has one state");
        check(totalQuads(baked, "minecraft:oak_planks") == 6, "oak_planks: 6 quads");
        check(stateCount(baked, "minecraft:oak_fence") == 32, "oak_fence: 32 states");
        check(totalQuads(baked, "minecraft:oak_fence") == 832, "oak_fence: 832 quads over all states");
        check(totalQuads(baked, "biomesoplenty:fir_planks") == 6, "BOP fir_planks: 6 quads");
        check(stateCount(baked, "biomesoplenty:fir_fence") == 32 && totalQuads(baked, "biomesoplenty:fir_fence") == 832,
                "BOP fir_fence (multipart): 32 states, 832 quads");
        check(stateCount(baked, "biomesoplenty:fir_log") == 3 && totalQuads(baked, "biomesoplenty:fir_log") == 18,
                "BOP fir_log (axis variants): 3 states, 18 quads");
        // Create's ShaftBlock adds waterlogged to the axis property: 3 axes x 2 = 6 states, each with the same 6 quads.
        check(stateCount(baked, "create:shaft") == 6 && totalQuads(baked, "create:shaft") == 36,
                "create:shaft (ShaftBlock): 6 states (axis x waterlogged), 36 quads");

        // Flywheel PartialModel bound from the bake (Create's shaft and cogwheel_shaftless partials).
        BakedModel shaft = dev.engine_room.flywheel.lib.model.baked.PartialModel
                .of(ResourceLocation.parse("create:block/shaft")).get();
        check(shaft != null && quads(shaft).size() == 6, "partial create:block/shaft: 6 quads");
        BakedModel cog = dev.engine_room.flywheel.lib.model.baked.PartialModel
                .of(ResourceLocation.parse("create:block/cogwheel_shaftless")).get();
        check(cog != null && quads(cog).size() == 36, "partial create:block/cogwheel_shaftless: 36 quads");

        // Geometry range: every quad of a block model lies inside its block cell (0..1, with a small tolerance).
        check(allInsideCell(baked, "minecraft:oak_fence"), "oak_fence quads inside the block cell");
        check(allInsideCell(baked, "biomesoplenty:fir_fence"), "BOP fir_fence quads inside the block cell");

        // Negative: an id that is not registered has no block, so it has no states to bake.
        check(!BuiltInRegistries.BLOCK.containsKey(ResourceLocation.parse("biomesoplenty:does_not_exist")),
                "negative: unregistered block id is absent from the registry");

        System.out.println(checks + " checks, " + failures + " failures");
        if (failures > 0) {
            System.exit(1);
        }
    }

    static Block block(String id) {
        return BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id));
    }

    static int stateCount(BlockBakery.Baked baked, String id) {
        return block(id).getStateDefinition().getPossibleStates().size();
    }

    static int totalQuads(BlockBakery.Baked baked, String id) {
        int n = 0;
        for (BlockState st : BlockBakery.statesOf(block(id))) {
            n += BerCaptureProbe.bakedQuads(baked, st).size();
        }
        return n;
    }

    static boolean allInsideCell(BlockBakery.Baked baked, String id) {
        for (BlockState st : BlockBakery.statesOf(block(id))) {
            for (BakedQuad q : BerCaptureProbe.bakedQuads(baked, st)) {
                for (int i = 0; i < 4; i++) {
                    for (int k = 0; k < 3; k++) {
                        float c = Float.intBitsToFloat(q.getVertices()[i * 8 + k]);
                        if (c < -0.001f || c > 1.001f) {
                            return false;
                        }
                    }
                }
            }
        }
        return true;
    }

    static List<BakedQuad> quads(BakedModel m) {
        List<BakedQuad> out = new ArrayList<>(m.getQuads(null, null, RandomSource.create(42L)));
        for (Direction d : Direction.values()) {
            out.addAll(m.getQuads(null, d, RandomSource.create(42L)));
        }
        return out;
    }

    static void check(boolean ok, String msg) {
        checks++;
        if (!ok) {
            failures++;
            System.out.println("FAIL: " + msg);
        } else {
            System.out.println("ok: " + msg);
        }
    }
}
