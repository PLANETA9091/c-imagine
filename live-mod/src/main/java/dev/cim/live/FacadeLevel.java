package dev.cim.live;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.profiling.InactiveProfiler;
import net.minecraft.world.Difficulty;
import net.minecraft.world.TickRateManager;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.item.alchemy.PotionBrewing;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkSource;
import net.minecraft.world.level.dimension.BuiltinDimensionTypes;
import net.minecraft.world.level.entity.LevelEntityGetter;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.level.storage.WritableLevelData;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.ticks.BlackholeTickAccess;
import net.minecraft.world.ticks.LevelTickAccess;

import java.util.List;

/**
 * A server-side 1.21.1 level with no chunks, no entities and no tick loop of its own: the
 * ground a session player stands on while the mod's menu code runs. Paper owns the world;
 * block and block-entity reads go through the bridge once a menu needs them (roadmap
 * M6.3 step 4). Built once and shared by every session, so a menu costs a player and a
 * menu object, not a world.
 */
public final class FacadeLevel extends Level {

    private final Scoreboard scoreboard = new Scoreboard();
    private final TickRateManager ticks = new TickRateManager();
    private final RecipeManager recipes;

    FacadeLevel(RegistryAccess.Frozen access) {
        super(new Data(), Level.OVERWORLD, access,
                access.registryOrThrow(Registries.DIMENSION_TYPE).getHolderOrThrow(BuiltinDimensionTypes.OVERWORLD),
                () -> InactiveProfiler.INSTANCE, false, false, 0L, 1_000_000);
        this.recipes = new RecipeManager(access);
    }

    // --- what a menu may ask a level for

    @Override
    public RecipeManager getRecipeManager() {
        // The layer's real server loaded every mod's recipes; the facade's own manager is empty
        // (measured: Mekanism's crusher input refused a diamond the real server accepts, as
        // its slot only takes what a recipe uses).
        net.minecraft.server.MinecraftServer real = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        if (real != null && !(real instanceof FacadeServer)) {
            return real.getRecipeManager();
        }
        return recipes;
    }

    @Override
    public Scoreboard getScoreboard() {
        return scoreboard;
    }

    @Override
    public TickRateManager tickRateManager() {
        return ticks;
    }

    @Override
    public FeatureFlagSet enabledFeatures() {
        return FeatureFlags.DEFAULT_FLAGS;
    }

    @Override
    public PotionBrewing potionBrewing() {
        return PotionBrewing.EMPTY;
    }

    @Override
    public List<? extends Player> players() {
        return List.of();
    }

    // --- the blocks a session touches, and nothing else

    /*
     * Sparse: only the blocks a menu needs exist here (in the server, the bridge binds them
     * to their Paper block; the self-test places them). No chunk, no section, no palette.
     */
    private final java.util.Map<Long, BlockState> states = new java.util.HashMap<>();
    private final java.util.Map<Long, net.minecraft.world.level.block.entity.BlockEntity> blockEntities =
            new java.util.HashMap<>();

    private java.util.Map<BlockPos, BlockState> placementWrites;

    void beginPlacement() {
        placementWrites = new java.util.LinkedHashMap<>();
    }

    /**
     * S5: the neighbour shape pass of the action just run (vanilla {@code updateShape} around every cell it
     * changed). A fence, wall or pane next to a changed cell recomputes its connections, as a neighbour update
     * does on NeoForge, and the new state is a placement write (so Paper gets it). Only the cells the facade
     * holds (the neighbourhood Paper sent) are updated; one pass, no cascade.
     */
    void updateNeighbourShapes() {
        if (placementWrites == null) {
            return;
        }
        for (BlockPos changed : new java.util.ArrayList<>(placementWrites.keySet())) {
            for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values()) {
                BlockPos at = changed.relative(d); // the neighbour; the changed cell is at d from it
                BlockState held = heldStateAt(at);
                if (held == null) {
                    continue;
                }
                BlockState now = held.updateShape(d.getOpposite(), getBlockState(changed), this, at, changed);
                if (now != held) {
                    setBlock(at, now, 3);
                }
            }
        }
    }

    /** S3c: the cells a layer tick changed (first old state each), reused across ticks: no allocation when none changes. */
    private final java.util.HashMap<BlockPos, BlockState> tickWrites = new java.util.HashMap<>();
    private boolean tickRecording;

    /** Starts recording the writes of one tick (see LiveProtocol.tick). */
    void beginTickRecording() {
        tickWrites.clear();
        tickRecording = true;
    }

    /** Stops recording; the recorded cells stay readable through {@link #tickWrites()} until the next begin. */
    void endTickRecording() {
        tickRecording = false;
    }

    /** The cells the last recorded tick wrote, with the state each held before its first write. */
    java.util.Map<BlockPos, BlockState> tickWrites() {
        return tickWrites;
    }

    java.util.Map<BlockPos, BlockState> endPlacement() {
        var writes = placementWrites;
        placementWrites = null;
        return writes;
    }

    // Read-only surroundings, installed only during a water wheel's own tick. Sampling a
    // Paper fluid must never create facade block entities or be echoed as a world edit.
    java.util.Map<Long, BlockState> wheelEnvironment;

    @Override
    public BlockState getBlockState(BlockPos pos) {
        var stored = states.get(pos.asLong());
        if (stored != null) return stored;
        if (wheelEnvironment != null) {
            var sampled = wheelEnvironment.get(pos.asLong());
            if (sampled != null) return sampled;
        }
        return net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
    }

    /** The state the facade holds at {@code pos}, or null when it holds none there (no air default). */
    BlockState heldStateAt(BlockPos pos) {
        return states.get(pos.asLong());
    }

    @Override
    public net.minecraft.world.level.material.FluidState getFluidState(BlockPos pos) {
        return getBlockState(pos).getFluidState();
    }

    @Override
    public boolean setBlock(BlockPos pos, BlockState state, int flags, int recursionLeft) {
        long key = pos.asLong();
        BlockState old = getBlockState(pos);
        if (old == state) {
            return false;
        }
        if (placementWrites != null) {
            placementWrites.putIfAbsent(pos.immutable(), old);
        }
        if (tickRecording) {
            tickWrites.putIfAbsent(pos.immutable(), old);
        }
        if (state.isAir()) {
            states.remove(key);
        } else {
            states.put(key, state);
        }
        if (old.getBlock() != state.getBlock()) {
            net.minecraft.world.level.block.entity.BlockEntity gone = blockEntities.remove(key);
            if (gone != null) {
                gone.setRemoved();
            }
            if (state.getBlock() instanceof net.minecraft.world.level.block.EntityBlock maker) {
                net.minecraft.world.level.block.entity.BlockEntity made = maker.newBlockEntity(pos.immutable(), state);
                if (made != null) {
                    made.setLevel(face());
                    blockEntities.put(key, made);
                    // A world calls this when the chunk's block entities load; there is no tick here.
                    made.onLoad();
                }
            }
        } else {
            net.minecraft.world.level.block.entity.BlockEntity same = blockEntities.get(key);
            if (same != null) {
                same.setBlockState(state);
            }
        }
        return true;
    }

    @Override
    public net.minecraft.world.level.block.entity.BlockEntity getBlockEntity(BlockPos pos) {
        return blockEntities.get(pos.asLong());
    }

    @Override
    public void setBlockEntity(net.minecraft.world.level.block.entity.BlockEntity blockEntity) {
        blockEntity.setLevel(face());
        blockEntities.put(blockEntity.getBlockPos().asLong(), blockEntity);
    }

    @Override
    public void removeBlockEntity(BlockPos pos) {
        net.minecraft.world.level.block.entity.BlockEntity gone = blockEntities.remove(pos.asLong());
        if (gone != null) {
            gone.setRemoved();
        }
    }

    @Override
    public boolean isLoaded(BlockPos pos) {
        return true;
    }

    private final java.util.Map<Long, net.minecraft.world.level.chunk.LevelChunk> chunks = new java.util.HashMap<>();

    /**
     * An empty chunk, made when a mod asks for one (to mark it dirty, to read a biome). The
     * blocks stay in the sparse store above; the chunk only answers what a chunk is asked.
     */
    @Override
    public net.minecraft.world.level.chunk.ChunkAccess getChunk(int x, int z,
            net.minecraft.world.level.chunk.status.ChunkStatus status, boolean create) {
        return chunks.computeIfAbsent(net.minecraft.world.level.ChunkPos.asLong(x, z),
                k -> new net.minecraft.world.level.chunk.LevelChunk(face(), new net.minecraft.world.level.ChunkPos(x, z)));
    }

    /** Every spot a session looks at is loaded: the block is there or it is air. */
    @Override
    public boolean hasChunk(int chunkX, int chunkZ) {
        return true;
    }

    @Override
    public net.neoforged.neoforge.common.world.AuxiliaryLightManager getAuxLightManager(net.minecraft.world.level.ChunkPos pos) {
        return null;
    }

    /** The ServerLevel front that mods see; block entities and chunks belong to it. */
    private Level front;

    void front(Level level) {
        front = level;
    }

    private Level face() {
        return front != null ? front : this;
    }

    /**
     * Entities a session's own placement made (a robit set down on its chargepad), so the
     * click that follows and the menu's own lookups find them; the world's others are Paper's.
     */
    private final java.util.Map<Integer, Entity> placed = new java.util.LinkedHashMap<>();

    void addPlaced(Entity entity) {
        placed.put(entity.getId(), entity);
    }

    java.util.Collection<Entity> placedEntities() {
        return placed.values();
    }

    LevelEntityGetter<Entity> entities() {
        return PLACED;
    }

    /** Drops every block a session placed. */
    void clearBlocks() {
        // A copy: on the server front, a removed block entity reaches back into this store.
        java.util.List<net.minecraft.world.level.block.entity.BlockEntity> all = new java.util.ArrayList<>(blockEntities.values());
        blockEntities.clear();
        all.forEach(net.minecraft.world.level.block.entity.BlockEntity::setRemoved);
        states.clear();
        chunks.clear();
        placed.values().forEach(e -> e.setRemoved(Entity.RemovalReason.DISCARDED));
        placed.clear();
    }

    // --- no chunks: what is not a block above is Paper's

    @Override
    public ChunkSource getChunkSource() {
        throw new UnsupportedOperationException("the facade level has no chunks yet (M6.3 step 4: blocks through the bridge)");
    }

    @Override
    protected LevelEntityGetter<Entity> getEntities() {
        return PLACED;
    }

    /** The placed entities as a world's entity lookup sees them. */
    private final LevelEntityGetter<Entity> PLACED = new LevelEntityGetter<>() {
        @Override
        public Entity get(int id) {
            return placed.get(id);
        }

        @Override
        public Entity get(java.util.UUID id) {
            for (Entity e : placed.values()) {
                if (e.getUUID().equals(id)) {
                    return e;
                }
            }
            return null;
        }

        @Override
        public Iterable<Entity> getAll() {
            return List.copyOf(placed.values());
        }

        @Override
        public <U extends Entity> void get(net.minecraft.world.level.entity.EntityTypeTest<Entity, U> test,
                                           net.minecraft.util.AbortableIterationConsumer<U> consumer) {
            for (Entity e : List.copyOf(placed.values())) {
                U u = test.tryCast(e);
                if (u != null && consumer.accept(u).shouldAbort()) {
                    return;
                }
            }
        }

        @Override
        public void get(net.minecraft.world.phys.AABB box, java.util.function.Consumer<Entity> consumer) {
            for (Entity e : List.copyOf(placed.values())) {
                if (e.getBoundingBox().intersects(box)) {
                    consumer.accept(e);
                }
            }
        }

        @Override
        public <U extends Entity> void get(net.minecraft.world.level.entity.EntityTypeTest<Entity, U> test,
                                           net.minecraft.world.phys.AABB box,
                                           net.minecraft.util.AbortableIterationConsumer<U> consumer) {
            for (Entity e : List.copyOf(placed.values())) {
                U u = test.tryCast(e);
                if (u != null && e.getBoundingBox().intersects(box) && consumer.accept(u).shouldAbort()) {
                    return;
                }
            }
        }
    };


    @Override
    public Entity getEntity(int id) {
        return placed.get(id);
    }

    @Override
    public LevelTickAccess<net.minecraft.world.level.block.Block> getBlockTicks() {
        return BlackholeTickAccess.emptyLevelList();
    }

    @Override
    public LevelTickAccess<Fluid> getFluidTicks() {
        return BlackholeTickAccess.emptyLevelList();
    }

    @Override
    public Holder<Biome> getUncachedNoiseBiome(int x, int y, int z) {
        throw new UnsupportedOperationException("the facade level has no biomes");
    }

    @Override
    public float getShade(net.minecraft.core.Direction direction, boolean shade) {
        return 1.0f;
    }

    @Override
    public String gatherChunkSourceStats() {
        return "facade";
    }

    @Override
    public MapItemSavedData getMapData(MapId id) {
        return null;
    }

    @Override
    public void setMapData(MapId id, MapItemSavedData data) {
    }

    @Override
    public MapId getFreeMapId() {
        return new MapId(0);
    }

    // --- effects a vanilla client gets from Paper, not from here

    @Override
    public void sendBlockUpdated(BlockPos pos, BlockState oldState, BlockState newState, int flags) {
    }

    @Override
    public void playSeededSound(Player except, double x, double y, double z, Holder<SoundEvent> sound,
                                SoundSource source, float volume, float pitch, long seed) {
    }

    @Override
    public void playSeededSound(Player except, Entity entity, Holder<SoundEvent> sound, SoundSource source,
                                float volume, float pitch, long seed) {
    }

    @Override
    public void destroyBlockProgress(int id, BlockPos pos, int progress) {
    }

    @Override
    public void levelEvent(Player except, int type, BlockPos pos, int data) {
    }

    @Override
    public void gameEvent(Holder<GameEvent> event, Vec3 pos, GameEvent.Context context) {
    }

    @Override
    public void setDayTimeFraction(float fraction) {
    }

    @Override
    public float getDayTimeFraction() {
        return 0f;
    }

    @Override
    public float getDayTimePerTick() {
        return 1f;
    }

    @Override
    public void setDayTimePerTick(float perTick) {
    }

    /** Level data with nothing to say: noon, clear, normal difficulty, default rules. */
    private static final class Data implements WritableLevelData {
        private final GameRules rules = new GameRules();

        @Override
        public void setSpawn(BlockPos pos, float angle) {
        }

        @Override
        public BlockPos getSpawnPos() {
            return BlockPos.ZERO;
        }

        @Override
        public float getSpawnAngle() {
            return 0f;
        }

        @Override
        public long getGameTime() {
            // The layer's tick count: scheduled ticks (LevelTicks) are due against it.
            return LiveProtocol.ticks();
        }

        @Override
        public long getDayTime() {
            return 6000L;
        }

        @Override
        public boolean isThundering() {
            return false;
        }

        @Override
        public boolean isRaining() {
            return false;
        }

        @Override
        public void setRaining(boolean raining) {
        }

        @Override
        public boolean isHardcore() {
            return false;
        }

        @Override
        public GameRules getGameRules() {
            return rules;
        }

        @Override
        public Difficulty getDifficulty() {
            return Difficulty.NORMAL;
        }

        @Override
        public boolean isDifficultyLocked() {
            return false;
        }
    }
}
