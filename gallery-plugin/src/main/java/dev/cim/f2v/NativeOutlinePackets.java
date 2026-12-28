package dev.cim.f2v;

import java.lang.reflect.*;
import java.util.*;
import org.bukkit.Location;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;

/**
 * Private, untracked item-display edges. A whole selection snapshot is sent in
 * one vanilla bundle. Within an anchor, center and scale are one metadata
 * update (no asynchronous teleport/resize); all edges arrive together.
 * The native entity allocator supplies unique ids, but no entity joins the world.
 */
final class NativeOutlinePackets {
    private final Class<?> entity,packet;
    private final Method getData,nonDefaults,dirty,getType,getId,getUuid;
    private final Constructor<?> add,metadata,remove,bundle;
    private final Object zero;
    NativeOutlinePackets() throws ReflectiveOperationException{
        entity=Class.forName("net.minecraft.world.entity.Entity");
        packet=Class.forName("net.minecraft.network.protocol.Packet");
        Class<?> type=Class.forName("net.minecraft.world.entity.EntityType");
        Class<?> vec=Class.forName("net.minecraft.world.phys.Vec3");
        Class<?> data=Class.forName("net.minecraft.network.syncher.SynchedEntityData");
        getData=entity.getMethod("getEntityData");
        nonDefaults=data.getMethod("getNonDefaultValues");
        dirty=data.getMethod("packDirty");
        getType=entity.getMethod("getType");
        getId=entity.getMethod("getId");
        getUuid=entity.getMethod("getUUID");
        zero=vec.getField("ZERO").get(null);
        add=Class.forName("net.minecraft.network.protocol.game.ClientboundAddEntityPacket")
                .getConstructor(int.class,UUID.class,double.class,double.class,double.class,float.class,float.class,type,int.class,vec,double.class);
        metadata=Class.forName("net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket")
                .getConstructor(int.class,List.class);
        remove=Class.forName("net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket")
                .getConstructor(int[].class);
        bundle=Class.forName("net.minecraft.network.protocol.game.ClientboundBundlePacket").getConstructor(Iterable.class);
    }
    private Object handle(ItemDisplay line)throws ReflectiveOperationException{
        return line.getClass().getMethod("getHandle").invoke(line);
    }
    void spawn(List<Object> out,ItemDisplay line,Location at)throws ReflectiveOperationException{
        Object e=handle(line),data=getData.invoke(e);
        int id=(int)getId.invoke(e);
        out.add(add.newInstance(id,getUuid.invoke(e),at.getX(),at.getY(),at.getZ(),0f,0f,getType.invoke(e),0,zero,0d));
        Object initial=nonDefaults.invoke(data);
        if(initial instanceof List<?> list&&!list.isEmpty())out.add(metadata.newInstance(id,list));
        dirty.invoke(data); // only future modifications belong to the next snapshot
    }
    void change(List<Object> out,ItemDisplay line)throws ReflectiveOperationException{
        Object e=handle(line);
        Object values=dirty.invoke(getData.invoke(e));
        if(values instanceof List<?> list&&!list.isEmpty())
            out.add(metadata.newInstance((int)getId.invoke(e),list));
    }
    void remove(List<Object> out,List<ItemDisplay> lines)throws ReflectiveOperationException{
        if(!lines.isEmpty())out.add(remove.newInstance((Object)lines.stream().mapToInt(ItemDisplay::getEntityId).toArray()));
    }
    void send(Player p,List<Object> packets)throws ReflectiveOperationException{
        if(packets.isEmpty()||!p.isOnline())return;
        Object h=p.getClass().getMethod("getHandle").invoke(p);
        Object connection=h.getClass().getField("connection").get(h);
        connection.getClass().getMethod("send",packet).invoke(connection,bundle.newInstance(List.copyOf(packets)));
    }
}
