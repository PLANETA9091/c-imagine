package dev.cim.live;

import com.mojang.authlib.GameProfile;
import net.minecraft.SystemReport;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.debugchart.SampleLogger;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;

import java.lang.reflect.Field;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The server a mod reaches from the facade level ({@code level.getServer()}, NeoForge's
 * {@code ServerLifecycleHooks.getCurrentServer()}): allocated, never started. It answers the
 * level, the registries, the tick count and "run this now"; the world, its players and its
 * network are Paper's.
 */
public final class FacadeServer extends MinecraftServer {

    private FacadeServerLevel level;
    private RegistryAccess.Frozen access;
    // Lazy: the instance is allocated, so no initialiser runs.
    private GameRules rules;

    private FacadeServer() {
        super(null, null, null, null, null, null, null, null);
        throw new AssertionError();
    }

    @SuppressWarnings("unchecked")
    static FacadeServer create(FacadeServerLevel level, RegistryAccess.Frozen access) {
        FacadeServer self = SessionServerPlayer.allocate(FacadeServer.class);
        self.level = level;
        self.access = access;
        try {
            // overworld() is final and reads this map.
            Field levels = MinecraftServer.class.getDeclaredField("levels");
            levels.setAccessible(true);
            Map<ResourceKey<Level>, ServerLevel> map = new LinkedHashMap<>();
            map.put(Level.OVERWORLD, level);
            levels.set(self, map);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("cannot bind the facade server's level", e);
        }
        // Mods that ask NeoForge for the running server (Mekanism's saved data) get this one,
        // where no real one runs: in the layer. On a real server the real one stays.
        try {
            Field current = net.neoforged.neoforge.server.ServerLifecycleHooks.class.getDeclaredField("currentServer");
            current.setAccessible(true);
            if (current.get(null) == null) {
                current.set(null, self);
            }
        } catch (ReflectiveOperationException e) {
            // no hook: mods that need the server keep failing as before
        }
        return self;
    }

    /**
     * The real server's loaded data (recipes, advancements, loot, functions) once it runs: a
     * mod's code reaches it through the server's own fields (an item used on a block triggers an
     * advancement criterion, which reads the advancement manager). Without a real server the
     * facade has none, as before.
     */
    void adoptRealResources() {
        try {
            Field resources = MinecraftServer.class.getDeclaredField("resources");
            resources.setAccessible(true);
            if (resources.get(this) != null) {
                return;
            }
            MinecraftServer real = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
            if (real != null && real != this) {
                resources.set(this, resources.get(real));
            }
        } catch (ReflectiveOperationException e) {
            // the facade keeps no data; a mod reaching for it fails as before
        }
    }

    /**
     * The real server running in this process, or null. The facade is allocated without its
     * constructor, so its own fields (worldData, fixerUpper) are null: a fake player's
     * constructor reads them (ServerPlayer.adjustSpawnLocation reads the game type from
     * getWorldData(); the advancement store reads getFixerUpper()). They are the real server's.
     */
    private MinecraftServer realServer() {
        MinecraftServer real = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        return real != null && real != this ? real : null;
    }

    /** The real server's world data (game type, difficulty, spawn). Null only with no real server. */
    @Override
    public net.minecraft.world.level.storage.WorldData getWorldData() {
        MinecraftServer real = realServer();
        return real != null ? real.getWorldData() : super.getWorldData();
    }

    /** The real server's data fixer (advancement and player-data upgrades). */
    @Override
    public com.mojang.datafixers.DataFixer getFixerUpper() {
        MinecraftServer real = realServer();
        return real != null ? real.getFixerUpper() : super.getFixerUpper();
    }

    @Override
    public ServerLevel getLevel(ResourceKey<Level> key) {
        return level;
    }

    @Override
    public Iterable<ServerLevel> getAllLevels() {
        return List.of(level);
    }

    @Override
    public Set<ResourceKey<Level>> levelKeys() {
        return Set.of(Level.OVERWORLD);
    }

    @Override
    public RegistryAccess.Frozen registryAccess() {
        return access;
    }

    @Override
    public RecipeManager getRecipeManager() {
        return level.getRecipeManager();
    }

    @Override
    public GameRules getGameRules() {
        if (rules == null) {
            rules = new GameRules();
        }
        return rules;
    }

    // Lazy: the instance is allocated, so no initialiser runs.
    private java.nio.file.Path worldDir;

    /**
     * The per-world directories (player stats, advancements, data). A real server reads them
     * from its storage source, which the facade does not have: a fake player (Create's
     * deployer) built on the facade asks for them in its constructor and got null. They go to
     * a temp directory that is never read back, as the facade's data storage does.
     */
    @Override
    public java.nio.file.Path getWorldPath(net.minecraft.world.level.storage.LevelResource resource) {
        if (worldDir == null) {
            try {
                // Never the system temp dir (project rule): under cim.layer.tmp, default
                // ./cache/layer-tmp relative to the server directory.
                java.nio.file.Path root = java.nio.file.Paths
                        .get(System.getProperty("cim.layer.tmp", "cache/layer-tmp"))
                        .toAbsolutePath();
                java.nio.file.Files.createDirectories(root);
                worldDir = java.nio.file.Files.createTempDirectory(root, "cimlive-world");
                worldDir.toFile().deleteOnExit();
            } catch (java.io.IOException e) {
                throw new IllegalStateException("no world directory for the facade", e);
            }
        }
        return worldDir.resolve(resource.getId());
    }

    // Lazy: the instance is allocated, so no initialiser runs.
    private net.minecraft.server.players.PlayerList players;

    /**
     * The facade's player list: empty, the world's players are Paper's. Mods broadcast to it
     * (Sophisticated Backpacks on a placement) and reach no one, as the real effects reach
     * Paper's players through Paper.
     */
    @Override
    public net.minecraft.server.players.PlayerList getPlayerList() {
        if (players == null) {
            net.minecraft.server.players.PlayerList list =
                    SessionServerPlayer.allocate(FacadePlayerList.class);
            try {
                for (String name : new String[]{"players", "playersView"}) {
                    Field f = net.minecraft.server.players.PlayerList.class.getDeclaredField(name);
                    f.setAccessible(true);
                    f.set(list, new java.util.ArrayList<>());
                }
                for (String name : new String[]{"playersByUUID", "stats", "advancements"}) {
                    Field f = net.minecraft.server.players.PlayerList.class.getDeclaredField(name);
                    f.setAccessible(true);
                    f.set(list, new java.util.HashMap<>());
                }
                Field server = net.minecraft.server.players.PlayerList.class.getDeclaredField("server");
                server.setAccessible(true);
                server.set(list, this);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("cannot build the facade's player list", e);
            }
            players = list;
        }
        return players;
    }

    /**
     * Loot tables and the other data-pack registries: the layer's real server loaded them
     * (a broken block's drops are its loot table).
     */
    @Override
    public net.minecraft.server.ReloadableServerRegistries.Holder reloadableRegistries() {
        MinecraftServer real = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        if (real != null && real != this) {
            return real.reloadableRegistries();
        }
        return super.reloadableRegistries();
    }

    // Plain field getters the facade's allocation left null. Each one answers from the real
    // server when one runs (the same object a fake player or a block entity would reach); with
    // none, super answers as before. The set is pinned by FacadeServerDelegationTest.
    @Override
    public net.minecraft.server.ServerAdvancementManager getAdvancements() {
        MinecraftServer real = realServer();
        return real != null ? real.getAdvancements() : super.getAdvancements();
    }

    @Override
    public net.minecraft.server.ServerFunctionManager getFunctions() {
        MinecraftServer real = realServer();
        return real != null ? real.getFunctions() : super.getFunctions();
    }

    @Override
    public net.minecraft.server.ServerScoreboard getScoreboard() {
        MinecraftServer real = realServer();
        return real != null ? real.getScoreboard() : super.getScoreboard();
    }

    @Override
    public net.minecraft.commands.Commands getCommands() {
        MinecraftServer real = realServer();
        return real != null ? real.getCommands() : super.getCommands();
    }

    @Override
    public net.minecraft.world.level.storage.CommandStorage getCommandStorage() {
        MinecraftServer real = realServer();
        return real != null ? real.getCommandStorage() : super.getCommandStorage();
    }

    @Override
    public net.minecraft.server.bossevents.CustomBossEvents getCustomBossEvents() {
        MinecraftServer real = realServer();
        return real != null ? real.getCustomBossEvents() : super.getCustomBossEvents();
    }

    @Override
    public net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager getStructureManager() {
        MinecraftServer real = realServer();
        return real != null ? real.getStructureManager() : super.getStructureManager();
    }

    @Override
    public net.minecraft.server.players.GameProfileCache getProfileCache() {
        MinecraftServer real = realServer();
        return real != null ? real.getProfileCache() : super.getProfileCache();
    }

    @Override
    public com.mojang.authlib.minecraft.MinecraftSessionService getSessionService() {
        MinecraftServer real = realServer();
        return real != null ? real.getSessionService() : super.getSessionService();
    }

    @Override
    public com.mojang.authlib.GameProfileRepository getProfileRepository() {
        MinecraftServer real = realServer();
        return real != null ? real.getProfileRepository() : super.getProfileRepository();
    }

    @Override
    public net.minecraft.util.SignatureValidator getProfileKeySignatureValidator() {
        MinecraftServer real = realServer();
        return real != null ? real.getProfileKeySignatureValidator() : super.getProfileKeySignatureValidator();
    }

    @Override
    public net.minecraft.server.packs.repository.PackRepository getPackRepository() {
        MinecraftServer real = realServer();
        return real != null ? real.getPackRepository() : super.getPackRepository();
    }

    @Override
    public net.minecraft.server.MinecraftServer.ReloadableResources getServerResources() {
        MinecraftServer real = realServer();
        return real != null ? real.getServerResources() : super.getServerResources();
    }

    @Override
    public net.minecraft.server.packs.resources.ResourceManager getResourceManager() {
        MinecraftServer real = realServer();
        return real != null ? real.getResourceManager() : super.getResourceManager();
    }

    @Override
    public net.minecraft.world.item.alchemy.PotionBrewing potionBrewing() {
        MinecraftServer real = realServer();
        return real != null ? real.potionBrewing() : super.potionBrewing();
    }

    @Override
    public net.minecraft.network.chat.ChatDecorator getChatDecorator() {
        MinecraftServer real = realServer();
        return real != null ? real.getChatDecorator() : super.getChatDecorator();
    }

    @Override
    public int getTickCount() {
        return LiveProtocol.ticks();
    }

    /** Paper enforces its own spawn protection before a click reaches the layer. */
    @Override
    public boolean isUnderSpawnProtection(ServerLevel level, net.minecraft.core.BlockPos pos,
                                          net.minecraft.world.entity.player.Player player) {
        return false;
    }

    @Override
    public int getSpawnProtectionRadius() {
        return 0;
    }

    /** Permissions are Paper's; in the facade a session player may do what its click asks. */
    @Override
    public int getProfilePermissions(GameProfile profile) {
        return 0;
    }

    @Override
    public boolean isSameThread() {
        return true;
    }

    @Override
    public void executeIfPossible(Runnable task) {
        task.run();
    }

    @Override
    public void execute(Runnable task) {
        task.run();
    }

    @Override
    protected boolean initServer() {
        return false;
    }

    @Override
    public int getOperatorUserPermissionLevel() {
        return 4;
    }

    @Override
    public int getFunctionCompilationLevel() {
        return 2;
    }

    @Override
    public boolean shouldRconBroadcast() {
        return false;
    }

    @Override
    protected SampleLogger getTickTimeLogger() {
        return null;
    }

    @Override
    public boolean isTickTimeLoggingEnabled() {
        return false;
    }

    @Override
    public SystemReport fillServerSystemReport(SystemReport report) {
        return report;
    }

    @Override
    public boolean isDedicatedServer() {
        return true;
    }

    @Override
    public int getRateLimitPacketsPerSecond() {
        return 0;
    }

    @Override
    public boolean isEpollEnabled() {
        return false;
    }

    @Override
    public boolean isCommandBlockEnabled() {
        return false;
    }

    @Override
    public boolean isPublished() {
        return false;
    }

    @Override
    public boolean shouldInformAdmins() {
        return false;
    }

    @Override
    public boolean isSingleplayerOwner(GameProfile profile) {
        return false;
    }
}
