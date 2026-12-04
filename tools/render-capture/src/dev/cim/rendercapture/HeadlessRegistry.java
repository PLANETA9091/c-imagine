package dev.cim.rendercapture;

import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.core.Registry;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;

/**
 * Adds blocks to BuiltInRegistries.BLOCK in a plain JVM, where no mod loads.
 *
 * <p>A mod's blocks are created and registered by its DeferredRegister when FML fires the register
 * event. Headless, that event never fires, so a mod block such as BOP's fir_planks is absent from the
 * registry, and the blockstate loader then never sees its states. This class registers a Block through
 * the same {@code Registry.register} call the event uses, after unfreezing the registry (the registry is
 * frozen at bootstrap), and freezes it again. The Block class decides the StateDefinition, so the
 * caller passes the vanilla class with the same properties as the mod's class (for example FenceBlock
 * for a fence). The model path is the same either way.
 */
public final class HeadlessRegistry {

    private HeadlessRegistry() {}

    /**
     * Registers the blocks in one unfrozen window. A Block constructor creates its holder in the
     * registry (createIntrusiveHolder), so the suppliers run while the registry is unfrozen too.
     * Ids already present are skipped.
     */
    public static synchronized void registerBlocks(Map<ResourceLocation, Supplier<? extends Block>> blocks) {
        MappedRegistry<Block> registry = (MappedRegistry<Block>) BuiltInRegistries.BLOCK;
        registry.unfreeze();
        try {
            for (Map.Entry<ResourceLocation, Supplier<? extends Block>> e : blocks.entrySet()) {
                if (!registry.containsKey(e.getKey())) {
                    Registry.register(BuiltInRegistries.BLOCK, e.getKey(), e.getValue().get());
                }
            }
        } finally {
            registry.freeze();
        }
    }

    /**
     * Runs an action in an unfrozen window of any built-in registry, then freezes it again. Needed for
     * anything that creates a holder in a registry (a BlockEntityType, like a Block, does).
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static synchronized <T> T unfrozen(net.minecraft.core.Registry<?> registry, Supplier<T> action) {
        MappedRegistry mapped = (MappedRegistry) registry;
        mapped.unfreeze();
        try {
            return action.get();
        } finally {
            mapped.freeze();
        }
    }
}
