package dev.cim.particles;

import dev.cim.f2v.ParticleSprites;
import dev.cim.particles.AnimateTickScanner;
import dev.cim.particles.ClientOnlyEmitter;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.key.Key;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Registry;
import org.bukkit.World;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Paper side of the server-side particle path. The layer relays each {@code sendParticles} as a
 * {@code particle} line ({@link ParticleRelay}); here it is spawned by its route ({@link ParticleSprites.Route},
 * from the pack's index):
 * <ul>
 *   <li>ITEM: an item particle whose stack names the particle's carrier item model (the mod's frame 0, or
 *       the vanilla sprite it aliases);</li>
 *   <li>VANILLA: the vanilla particle type that draws the same sprite, with the tint the relay line carries
 *       (the mod's dust options) or else the route's own tint;</li>
 *   <li>no route, a {@code minecraft:} id: the vanilla type the mod named, with the relay's tint.</li>
 * </ul>
 * Anything else is counted as dropped. Lifetime, motion and gravity are the spawned type's (see the design doc).
 */
public final class ModParticles {

    /** particle id -> route, installed from the pack's index by the HUD at boot. */
    private static volatile Map<String, ParticleSprites.Route> routes = Map.of();
    /** One template stack per item model key: Paper copies it into the packet, so it is never mutated. */
    private static final Map<String, ItemStack> STACKS = new HashMap<>();
    private static final AtomicLong SPAWNED = new AtomicLong();
    private static final AtomicLong DROPPED = new AtomicLong();

    private ModParticles() {
    }

    /** Install the route index the pack build wrote. */
    public static void install(Map<String, ParticleSprites.Route> index) {
        routes = Map.copyOf(index);
        synchronized (STACKS) {
            STACKS.clear();
        }
    }

    /**
     * Forward one relay line: parse, clamp the count, and spawn it in the layer's world (the first world, the
     * same world the layer's gamerule is read from). Returns the number of particles spawned (0 or 1).
     */
    public static int forward(String line) {
        ParticleRelay.Event parsed = ParticleRelay.parse(line);
        World world = Bukkit.getWorlds().isEmpty() ? null : Bukkit.getWorlds().get(0);
        if (parsed == null || world == null) {
            DROPPED.incrementAndGet();
            return 0;
        }
        ParticleRelay.Event e = ParticleRelay.clamp(parsed);
        ParticleSprites.Route route = routes.get(e.id());
        boolean spawned;
        if (route != null && route.type() == ParticleSprites.Type.ITEM) {
            world.spawnParticle(Particle.ITEM, e.x(), e.y(), e.z(), e.count(), e.dx(), e.dy(), e.dz(), e.speed(),
                    stackFor(route.target()));
            spawned = true;
        } else {
            String vanilla = route != null ? route.target() : (e.id().startsWith("minecraft:") ? e.id() : null);
            String data = !ParticleRelay.NO_DATA.equals(e.data()) ? e.data() : (route != null ? route.data() : null);
            spawned = vanilla != null && spawnVanilla(world, vanilla, data, e);
        }
        if (spawned) {
            SPAWNED.incrementAndGet();
            return 1;
        }
        DROPPED.incrementAndGet();
        return 0;
    }

    /** Spawn a vanilla particle type by its id; false when Paper has no such type or cannot give it its data. */
    static boolean spawnVanilla(World world, String key, String data, ParticleRelay.Event e) {
        Particle particle = vanillaParticle(key);
        if (particle == null) {
            return false;
        }
        Class<?> need = particle.getDataType();
        if (need == Void.class) {
            world.spawnParticle(particle, e.x(), e.y(), e.z(), e.count(), e.dx(), e.dy(), e.dz(), e.speed());
            return true;
        }
        Object value = dataFor(need, ParticleRelay.parseTint(data));
        if (value == null) {
            return false;
        }
        world.spawnParticle(particle, e.x(), e.y(), e.z(), e.count(), e.dx(), e.dy(), e.dz(), e.speed(), value);
        return true;
    }

    /** The vanilla particle type of a {@code minecraft:} id, or null. */
    static Particle vanillaParticle(String key) {
        NamespacedKey k = NamespacedKey.fromString(key);
        return k == null ? null : Registry.PARTICLE_TYPE.get(k);
    }

    /**
     * The data a vanilla particle type takes, from the tint (or the white defaults when there is none). Null for a
     * data type this relay does not supply (an item, a block): the caller drops the particle.
     */
    static Object dataFor(Class<?> need, ParticleRelay.Tint tint) {
        int from = tint == null ? 0xFFFFFF : tint.from();
        int to = tint == null ? 0xFFFFFF : tint.to();
        float scale = tint == null ? 1f : tint.scale();
        if (need == Particle.DustOptions.class) {
            return new Particle.DustOptions(Color.fromRGB(from), scale);
        }
        if (need == Particle.DustTransition.class) {
            return new Particle.DustTransition(Color.fromRGB(from), Color.fromRGB(to), scale);
        }
        if (need == Color.class) {
            return Color.fromRGB(from);
        }
        if (need == Integer.class) {
            return 0;
        }
        if (need == Float.class) {
            return 0f;
        }
        return null;
    }

    private static ItemStack stackFor(String model) {
        synchronized (STACKS) {
            return STACKS.computeIfAbsent(model, k -> {
                ItemStack stack = new ItemStack(Material.PAPER);
                stack.setData(DataComponentTypes.ITEM_MODEL, Key.key(k));
                return stack;
            });
        }
    }

    private static final java.util.Random CLIENT_RANDOM = new java.util.Random();

    /**
     * One client-only tick for a player: the planned particles around them, each sent to that player only. The
     * velocity is the spawn's offsets with count 0 (the vanilla velocity form). Returns the number sent.
     */
    public static int emitAround(org.bukkit.entity.Player player, ClientOnlyEmitter.BlockIds blocks) {
        Map<String, List<AnimateTickScanner.Emission>> byBlock = ClientOnlyEmitter.byBlockId();
        if (byBlock.isEmpty()) {
            return 0;
        }
        org.bukkit.Location at = player.getLocation();
        int sent = 0;
        for (ClientOnlyEmitter.Spawn s : ClientOnlyEmitter.plan(CLIENT_RANDOM, at.getBlockX(), at.getBlockY(),
                at.getBlockZ(), blocks, byBlock, ClientOnlyEmitter.MAX_PARTICLES_PER_PLAYER_TICK)) {
            if (spawnFor(player, s)) {
                sent++;
            }
        }
        return sent;
    }

    /** Send one planned particle to one player through its route; false when it has no drawable route. */
    static boolean spawnFor(org.bukkit.entity.Player player, ClientOnlyEmitter.Spawn s) {
        ParticleSprites.Route route = routes.get(s.particleId());
        if (route == null) {
            return false;
        }
        if (route.type() == ParticleSprites.Type.ITEM) {
            player.spawnParticle(Particle.ITEM, s.x(), s.y(), s.z(), 0, s.dx(), s.dy(), s.dz(), 1.0,
                    stackFor(route.target()));
            return true;
        }
        Particle particle = vanillaParticle(route.target());
        if (particle == null) {
            return false;
        }
        Class<?> need = particle.getDataType();
        if (need == Void.class) {
            player.spawnParticle(particle, s.x(), s.y(), s.z(), 0, s.dx(), s.dy(), s.dz(), 1.0);
            return true;
        }
        Object value = dataFor(need, ParticleRelay.parseTint(route.data()));
        if (value == null) {
            return false;
        }
        player.spawnParticle(particle, s.x(), s.y(), s.z(), 0, s.dx(), s.dy(), s.dz(), 1.0, value);
        return true;
    }

    /** Lifetime counters: relay rows spawned, and rows dropped (malformed, no route, or no data for the type). */
    public static String stats() {
        return "particles spawned=" + SPAWNED.get() + " dropped=" + DROPPED.get();
    }
}
