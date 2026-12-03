package dev.cim.particles;

import dev.cim.f2v.ParticleSprites;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.key.Key;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Paper side of the server-side particle path. The layer relays each {@code sendParticles} as a
 * {@code particle} line ({@link ParticleRelay}); here a line whose particle has a pack sprite
 * ({@link ParticleSprites#readIndex}) becomes a vanilla item particle whose stack names that sprite's
 * item model. The vanilla client draws the mod's frame 0 with the vanilla particle physics; lifetime,
 * motion and gravity are the vanilla item particle's, not the mod's (see the design doc, section 4).
 *
 * <p>Particles without a sprite are counted and dropped: vanilla-alias types (the vanilla sprite exists) and
 * no-sprite types are not handled in this slice.
 */
public final class ModParticles {

    /** moddedId -> item_model key, installed from the pack's index by the HUD at boot. */
    private static volatile Map<String, String> carriers = Map.of();
    /** One template stack per item model key: Paper copies it into the packet, so it is never mutated. */
    private static final Map<String, ItemStack> STACKS = new HashMap<>();
    private static final AtomicLong SPAWNED = new AtomicLong();
    private static final AtomicLong DROPPED = new AtomicLong();

    private ModParticles() {
    }

    /** Install the carrier index (moddedId -> item_model key) the pack build wrote. */
    public static void install(Map<String, String> index) {
        carriers = Map.copyOf(index);
        synchronized (STACKS) {
            STACKS.clear();
        }
    }

    /**
     * Forward one relay line: parse, clamp the count, and spawn the carrier in the layer's world (the first
     * world, the same world the layer's gamerule is read from). Returns the number of particles spawned (0 or 1).
     */
    public static int forward(String line) {
        ParticleRelay.Event event = ParticleRelay.parse(line);
        if (event == null) {
            DROPPED.incrementAndGet();
            return 0;
        }
        String model = carriers.get(event.id());
        if (model == null) {
            DROPPED.incrementAndGet();
            return 0;
        }
        World world = Bukkit.getWorlds().isEmpty() ? null : Bukkit.getWorlds().get(0);
        if (world == null) {
            DROPPED.incrementAndGet();
            return 0;
        }
        ParticleRelay.Event e = ParticleRelay.clamp(event);
        world.spawnParticle(Particle.ITEM, e.x(), e.y(), e.z(), e.count(), e.dx(), e.dy(), e.dz(), e.speed(),
                stackFor(model));
        SPAWNED.incrementAndGet();
        return 1;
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

    /** Lifetime counters: relay rows spawned as carriers, and rows dropped (malformed, or no sprite carrier). */
    public static String stats() {
        return "particles spawned=" + SPAWNED.get() + " dropped=" + DROPPED.get();
    }
}
