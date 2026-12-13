package dev.cim.paper;

import io.papermc.paper.datacomponent.DataComponentTypes;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.key.Key;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.entity.Pose;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import org.joml.Matrix4f;

/** A non-persistent passenger renders Create's assembled tank mesh over the chest layer. */
final class WornBacktanks implements Listener, AutoCloseable {
    private record Tank(ItemDisplay entity, Key model, Matrix4f transform) {}
    private final Map<UUID, Tank> active = new HashMap<>();
    private final JavaPlugin plugin;
    private final BukkitTask task;

    WornBacktanks(JavaPlugin plugin) {
        this.plugin = plugin;
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        task = plugin.getServer().getScheduler().runTaskTimer(plugin,
                () -> plugin.getServer().getOnlinePlayers().forEach(this::sync), 1, 1);
    }

    private void sync(Player p) {
        var chest = p.getInventory().getChestplate();
        Key model = chest == null ? null : chest.getData(DataComponentTypes.ITEM_MODEL);
        Pose pose = p.getPose();
        if (model == null || !model.namespace().equals("c-imagine") ||
                !(model.value().equals("create/copper_backtank") || model.value().equals("create/netherite_backtank")) ||
                p.isDead() || p.isInvisible() || p.getGameMode() == GameMode.SPECTATOR ||
                pose == Pose.SLEEPING || pose == Pose.DYING) {
            remove(p); return;
        }
        float scale = (float)p.getAttribute(Attribute.SCALE).getValue();
        float yaw = p.getBodyYaw();
        float lean = pose == Pose.SNEAKING ? 30f : pose == Pose.SWIMMING || pose == Pose.FALL_FLYING ? 90f + p.getPitch() : 0f;
        double tilt = Math.toRadians(lean);
        double behind = (0.41 * Math.cos(tilt) - 0.30 * Math.sin(tilt)) * scale;
        double y = ((pose == Pose.SWIMMING || pose == Pose.FALL_FLYING ? .3 : pose == Pose.SNEAKING ? .73 : .90)
                + .30 * Math.cos(tilt) + .41 * Math.sin(tilt)) * scale;
        Location at = p.getLocation();
        at.setYaw(0); at.setPitch(0);
        Tank tank = active.get(p.getUniqueId());
        if (tank == null || !tank.entity.isValid() || tank.entity.getWorld() != at.getWorld() ||
                !model.equals(tank.model) || !p.equals(tank.entity.getVehicle())) {
            remove(p);
            ItemDisplay entity = at.getWorld().spawn(at, ItemDisplay.class, e -> {
                e.setPersistent(false); e.setGravity(false); e.setInvulnerable(true); e.setSilent(true);
                e.addScoreboardTag("cim_worn_backtank"); e.setVisibleByDefault(false);
                e.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
                var visual = new ItemStack(Material.PAPER); visual.setData(DataComponentTypes.ITEM_MODEL, model);
                // This pack item includes the block shell, the shaft and the valve/cogs.
                e.setItemStack(visual);
            });
            if (!p.addPassenger(entity)) { entity.remove(); return; }
            active.put(p.getUniqueId(), tank = new Tank(entity, model, new Matrix4f()));
        }
        // The mount handles travel. Rotate the offset about the torso, independent of head yaw.
        Matrix4f transform = new Matrix4f().rotateY((float)Math.toRadians(-yaw))
                .translate(0, (float)(y - p.getHeight()), (float)-behind)
                .rotateX((float)tilt).scale(scale);
        if (!transform.equals(tank.transform)) {
            tank.entity.setTransformationMatrix(transform);
            tank.transform.set(transform);
        }
        for (Player viewer : at.getWorld().getPlayers()) {
            boolean visible = viewer.equals(p) || viewer.canSee(p);
            if (visible && !viewer.canSee(tank.entity)) viewer.showEntity(plugin, tank.entity);
            else if (!visible && viewer.canSee(tank.entity)) viewer.hideEntity(plugin, tank.entity);
        }
    }

    private void remove(Player p) {
        Tank old = active.remove(p.getUniqueId());
        if (old != null) old.entity.remove();
    }
    @EventHandler public void quit(PlayerQuitEvent e) { remove(e.getPlayer()); }
    @EventHandler public void death(PlayerDeathEvent e) { remove(e.getEntity()); }
    @EventHandler public void world(PlayerChangedWorldEvent e) { remove(e.getPlayer()); }
    @EventHandler(ignoreCancelled = true) public void teleport(PlayerTeleportEvent e) {
        if (e.getFrom().getWorld() != e.getTo().getWorld()) remove(e.getPlayer());
    }
    @Override public void close() {
        task.cancel(); active.values().forEach(t -> t.entity.remove()); active.clear();
    }
}
