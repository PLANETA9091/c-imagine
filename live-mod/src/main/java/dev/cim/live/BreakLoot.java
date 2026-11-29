package dev.cim.live;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;

/**
 * What a break in the layer drops, by the block's loot table. A block whose table the layer does
 * not have (a mod's data the layer's registries miss) drops its own item when it is modded, as
 * Paper's carrier used to show it; the probe logs the key, whether the table is loaded and what it
 * yields, so a missing table shows in the layer's log. A miss also warns once per key (LootMiss).
 */
final class BreakLoot {

    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("cimlive");

    private BreakLoot() {
    }

    /** The loot key, whether the table is loaded, and how many stacks it yields before the break. */
    record Probe(String key, boolean tableFound, int yield) {
    }

    /** Probes the block's table before its drop runs; the roll is the probe's own, the break rolls its own. */
    static Probe probe(ServerLevel level, Player player, BlockPos pos, BlockState state, BlockEntity be, ItemStack tool) {
        ResourceKey<LootTable> key = state.getBlock().getLootTable();
        LootTable table = level.getServer().reloadableRegistries().getLootTable(key);
        boolean found = table != null && table != LootTable.EMPTY;
        int yield = 0;
        if (found) {
            try {
                LootParams params = new LootParams.Builder(level)
                        .withParameter(LootContextParams.ORIGIN, pos.getCenter())
                        .withParameter(LootContextParams.TOOL, tool)
                        .withParameter(LootContextParams.BLOCK_STATE, state)
                        .withOptionalParameter(LootContextParams.BLOCK_ENTITY, be)
                        .withOptionalParameter(LootContextParams.THIS_ENTITY, player)
                        .create(LootContextParamSets.BLOCK);
                yield = table.getRandomItems(params).size();
            } catch (RuntimeException e) {
                LOG.warn("[cimlive] break loot {} could not roll: {}", key.location(), e.toString());
            }
        }
        if (!found && LootMiss.firstMiss(key.location().toString())) {
            LOG.warn(LootMiss.message(key.location().toString()));
        }
        return new Probe(key.location().toString(), found, yield);
    }

    static boolean fallback(boolean tableFound, boolean modded, int spilled) {
        return BreakFallback.fallback(tableFound, modded, spilled);
    }

    /**
     * A break the layer did not finish as a harvest: the block was not removed, or the player cannot
     * harvest it (no correct tool). Logged so a break that yields nothing says why (the casing case).
     */
    static void logSkipped(String key, boolean removed, boolean canHarvest) {
        LOG.info("[cimlive] break skipped key={} removed={} canHarvest={}", key, removed, canHarvest);
    }

    static void log(Probe probe, int spilled, boolean fallback) {
        LOG.info("[cimlive] break loot key={} table={} yield={} spilled={} fallback={}", probe.key(),
                probe.tableFound() ? "found" : "missing", probe.yield(), spilled, fallback);
    }
}
