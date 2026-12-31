package dev.cim.compact;
import java.lang.reflect.*;
import java.util.*;
import org.bukkit.World;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
    final class NativeCompactPacketAccess {
        private final Constructor<?> mapId, patch, packet, bundle;
        private final Field colors;
        private final Method dirty, getMapData, send;
        private final Field connection, fixed;
        private final Constructor<?> blockPos, itemFrame;
        private final Class<?> direction;
        private final Method setInvisible, setItem, setRotation, addFreshEntity, getBukkitEntity, asNmsCopy;

        NativeCompactPacketAccess() throws ReflectiveOperationException {
            Class<?> mid = Class.forName("net.minecraft.world.level.saveddata.maps.MapId");
            Class<?> md = Class.forName("net.minecraft.world.level.saveddata.maps.MapItemSavedData");
            Class<?> mp = Class.forName("net.minecraft.world.level.saveddata.maps.MapItemSavedData$MapPatch");
            Class<?> pp = Class.forName("net.minecraft.network.protocol.game.ClientboundMapItemDataPacket");
            Class<?> bp = Class.forName("net.minecraft.network.protocol.game.ClientboundBundlePacket");
            Class<?> level = Class.forName("net.minecraft.server.level.ServerLevel");
            Class<?> sp = Class.forName("net.minecraft.server.level.ServerPlayer");
            Class<?> basePacket = Class.forName("net.minecraft.network.protocol.Packet");
            mapId = mid.getConstructor(int.class);
            patch = mp.getConstructor(int.class, int.class, int.class, int.class, byte[].class);
            packet = pp.getConstructor(mid, byte.class, boolean.class, Optional.class, Optional.class);
            bundle = bp.getConstructor(Iterable.class);
            colors = md.getField("colors");
            dirty = md.getMethod("setDirty");
            getMapData = level.getMethod("getMapData", mid);
            connection = sp.getField("connection");
            send = connection.getType().getMethod("send", basePacket);
            Class<?> levelBase = Class.forName("net.minecraft.world.level.Level");
            Class<?> pos = Class.forName("net.minecraft.core.BlockPos");
            direction = Class.forName("net.minecraft.core.Direction");
            Class<?> frame = Class.forName("net.minecraft.world.entity.decoration.ItemFrame");
            Class<?> entity = Class.forName("net.minecraft.world.entity.Entity");
            Class<?> stack = Class.forName("net.minecraft.world.item.ItemStack");
            Class<?> craftStack = Class.forName("org.bukkit.craftbukkit.inventory.CraftItemStack");
            blockPos = pos.getConstructor(int.class, int.class, int.class);
            itemFrame = frame.getConstructor(levelBase, pos, direction);
            fixed = frame.getField("fixed");
            setInvisible = frame.getMethod("setInvisible", boolean.class);
            setItem = frame.getMethod("setItem", stack, boolean.class);
            setRotation = frame.getMethod("setRotation", int.class);
            addFreshEntity = level.getMethod("addFreshEntity", entity);
            getBukkitEntity = frame.getMethod("getBukkitEntity");
            asNmsCopy = craftStack.getMethod("asNMSCopy", ItemStack.class);
        }

        @SuppressWarnings({"rawtypes", "unchecked"})
        ItemFrame frame(World world, int x, int y, int z, String face, ItemStack stack)
                throws ReflectiveOperationException {
            Object level = world.getClass().getMethod("getHandle").invoke(world);
            Object nativeFrame = itemFrame.newInstance(level, blockPos.newInstance(x, y, z),
                    Enum.valueOf((Class<? extends Enum>) direction.asSubclass(Enum.class), face));
            fixed.setBoolean(nativeFrame, true);
            setInvisible.invoke(nativeFrame, true);
            setItem.invoke(nativeFrame, asNmsCopy.invoke(null, stack), false);
            setRotation.invoke(nativeFrame, 0);
            if (!Boolean.TRUE.equals(addFreshEntity.invoke(level, nativeFrame))) {
                throw new IllegalStateException("Native renderer frame spawn rejected");
            }
            return (ItemFrame) getBukkitEntity.invoke(nativeFrame);
        }

        Object mapData(World world, int id) throws ReflectiveOperationException {
            Object handle = world.getClass().getMethod("getHandle").invoke(world);
            Object result = getMapData.invoke(handle, mapId.newInstance(id));
            if (result == null) throw new IllegalStateException("Native locked map data not allocated");
            return result;
        }
        byte[] colors(Object saved) throws IllegalAccessException { return (byte[]) colors.get(saved); }
        void dirty(Object saved) throws ReflectiveOperationException { dirty.invoke(saved); }
        Object packet(int id, NativeRenderPageSession.Patch p) throws ReflectiveOperationException {
            Object body = patch.newInstance(p.x(), p.y(), p.width(), p.height(), p.colors());
            return packet.newInstance(mapId.newInstance(id), (byte) 0, true, Optional.empty(), Optional.of(body));
        }
        Object bundle(List<Object> packets) throws ReflectiveOperationException { return bundle.newInstance(packets); }
        void send(Player viewer, Object packet) throws ReflectiveOperationException {
            Object p = viewer.getClass().getMethod("getHandle").invoke(viewer);
            send.invoke(connection.get(p), packet);
        }
    }
