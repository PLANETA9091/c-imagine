package dev.cim.compact;
import java.lang.reflect.*;
import java.util.*;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** Exact local 26.3 native packet ABI. Source visual proxy uses native
 * ItemFrame's own packet and metadata, but never adds it to the ServerLevel,
 * so it cannot change gameplay, collisions, redstone or saved entities. */
final class NativeCompactPacketAccess {
    record PacketCarrier(int id,UUID uuid,Object spawn,Object metadata){}
    private final Constructor<?> mapId,patch,packet,bundle,entityDataPacket,removeEntities,blockPos,itemFrame;
    private final Field colors,connection,fixed;
    private final Method dirty,getMapData,send,setInvisible,setItem,getId,getUUID,getAddEntityPacket,getEntityData,getNonDefaultValues,lookupEntity;
    private final Class<?> direction;
    private final int bundleLimit;
    private final Constructor<?> nativeMapStack;private final Method getFreeMapId,mapIdValue,setComponent;private final Object filledMapItem,mapIdComponent;
    NativeCompactPacketAccess()throws ReflectiveOperationException{
        Class<?> mid=Class.forName("net.minecraft.world.level.saveddata.maps.MapId"),md=Class.forName("net.minecraft.world.level.saveddata.maps.MapItemSavedData"),
            mp=Class.forName("net.minecraft.world.level.saveddata.maps.MapItemSavedData$MapPatch"),pp=Class.forName("net.minecraft.network.protocol.game.ClientboundMapItemDataPacket"),
            bp=Class.forName("net.minecraft.network.protocol.game.ClientboundBundlePacket"),level=Class.forName("net.minecraft.server.level.ServerLevel"),
            sp=Class.forName("net.minecraft.server.level.ServerPlayer"),basePacket=Class.forName("net.minecraft.network.protocol.Packet");
        bundleLimit=Class.forName("net.minecraft.network.protocol.BundlerInfo").getField("BUNDLE_SIZE_LIMIT").getInt(null);
        if(bundleLimit<=0)throw new IllegalStateException("Invalid native bundle capacity");
        mapId=mid.getConstructor(int.class);patch=mp.getConstructor(int.class,int.class,int.class,int.class,byte[].class);
        packet=pp.getConstructor(mid,byte.class,boolean.class,Optional.class,Optional.class);bundle=bp.getConstructor(Iterable.class);
        colors=md.getField("colors");dirty=md.getMethod("setDirty");getMapData=level.getMethod("getMapData",mid);
        getFreeMapId=level.getMethod("getFreeMapId");mapIdValue=mid.getMethod("id");
        connection=sp.getField("connection");send=connection.getType().getMethod("send",basePacket);
        Class<?> levelBase=Class.forName("net.minecraft.world.level.Level"),pos=Class.forName("net.minecraft.core.BlockPos"),
            frame=Class.forName("net.minecraft.world.entity.decoration.ItemFrame"),entity=Class.forName("net.minecraft.world.entity.Entity"),
            stack=Class.forName("net.minecraft.world.item.ItemStack"),synch=Class.forName("net.minecraft.network.syncher.SynchedEntityData"),
            serverEntity=Class.forName("net.minecraft.server.level.ServerEntity");
        nativeMapStack=stack.getConstructor(Class.forName("net.minecraft.world.level.ItemLike"));
        filledMapItem=Class.forName("net.minecraft.world.item.Items").getField("FILLED_MAP").get(null);
        mapIdComponent=Class.forName("net.minecraft.core.component.DataComponents").getField("MAP_ID").get(null);
        setComponent=stack.getMethod("set",Class.forName("net.minecraft.core.component.DataComponentType"),Object.class);
        direction=Class.forName("net.minecraft.core.Direction");blockPos=pos.getConstructor(int.class,int.class,int.class);
        itemFrame=frame.getConstructor(levelBase,pos,direction);fixed=frame.getField("fixed");
        setInvisible=entity.getMethod("setInvisible",boolean.class);setItem=frame.getMethod("setItem",stack,boolean.class,boolean.class);
        getId=entity.getMethod("getId");getUUID=entity.getMethod("getUUID");getAddEntityPacket=frame.getMethod("getAddEntityPacket",serverEntity);
        getEntityData=entity.getMethod("getEntityData");getNonDefaultValues=synch.getMethod("getNonDefaultValues");
        lookupEntity=level.getMethod("getEntity",int.class);
        entityDataPacket=Class.forName("net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket").getConstructor(int.class,List.class);
        removeEntities=Class.forName("net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket").getConstructor(int[].class);
    }
    /** Use the real native global map counter to reserve a collision-free ID,
     * without calling MapItem.createNewSavedData or allocating a saved map.
     * Packet-only client data still arrives before the carrier entity. */
    int allocatePacketMapId(World world)throws ReflectiveOperationException{
        Object level=world.getClass().getMethod("getHandle").invoke(world);
        Object nativeId=getFreeMapId.invoke(level);int id=(Integer)mapIdValue.invoke(nativeId);
        if(id<0||getMapData.invoke(level,nativeId)!=null)throw new IllegalStateException("Native packet-only map ID not uniquely reserved");return id;
    }
    PacketCarrier packetFrame(World world,int x,int y,int z,String face,int nativeId)throws ReflectiveOperationException{
        Object nms=nativeMapStack.newInstance(filledMapItem);setComponent.invoke(nms,mapIdComponent,mapId.newInstance(nativeId));
        return packetFrameWithNativeStack(world,x,y,z,face,nms);
    }
    PacketCarrier packetFrame(World world,int x,int y,int z,String face,ItemStack stack)throws ReflectiveOperationException{
        Object nms=Class.forName("org.bukkit.craftbukkit.inventory.CraftItemStack").getMethod("asNMSCopy",ItemStack.class).invoke(null,stack);
        return packetFrameWithNativeStack(world,x,y,z,face,nms);
    }
    @SuppressWarnings({"rawtypes","unchecked"})
    private PacketCarrier packetFrameWithNativeStack(World world,int x,int y,int z,String face,Object nms)throws ReflectiveOperationException{
        Object level=world.getClass().getMethod("getHandle").invoke(world);
        Object f=itemFrame.newInstance(level,blockPos.newInstance(x,y,z),Enum.valueOf((Class<? extends Enum>)direction.asSubclass(Enum.class),face));
        int id=(Integer)getId.invoke(f);UUID uuid=(UUID)getUUID.invoke(f);
        if(lookupEntity.invoke(level,id)!=null)throw new IllegalStateException("Compact packet-only carrier ID already exists in native world");
        fixed.setBoolean(f,true);setInvisible.invoke(f,true);
        // Original 26.3 setItem(stack,false,false) explicitly skips redstone
        // neighbor notifications and playSound. Original native default
        // rotation is zero; no setRotation call with update side effects.
        setItem.invoke(f,nms,false,false);
        // Original ItemFrame#getAddEntityPacket ignores the ServerEntity arg
        // and returns exact native AddEntity with Direction and BlockPos.
        Object spawn=getAddEntityPacket.invoke(f,(Object)null);
        var values=(List<?>)getNonDefaultValues.invoke(getEntityData.invoke(f));
        if(values==null||values.isEmpty())throw new IllegalStateException("Compact packet-only carrier omitted original native state");
        Object metadata=entityDataPacket.newInstance(id,List.copyOf(values));
        if(lookupEntity.invoke(level,id)!=null)throw new IllegalStateException("Compact packet-only carrier entered actual server world");
        return new PacketCarrier(id,uuid,spawn,metadata);
    }
    Object remove(int[] ids)throws ReflectiveOperationException{return removeEntities.newInstance((Object)ids);}
    boolean hasNativeMapData(World world,int id)throws ReflectiveOperationException{
        return getMapData.invoke(world.getClass().getMethod("getHandle").invoke(world),mapId.newInstance(id))!=null;
    }
    Object mapData(World world,int id)throws ReflectiveOperationException{
        Object result=getMapData.invoke(world.getClass().getMethod("getHandle").invoke(world),mapId.newInstance(id));
        if(result==null)throw new IllegalStateException("Native locked map data not allocated");return result;
    }
    byte[] colors(Object saved)throws IllegalAccessException{return (byte[])colors.get(saved);}
    void dirty(Object saved)throws ReflectiveOperationException{dirty.invoke(saved);}
    Object packet(int id,NativeRenderPageSession.Patch p)throws ReflectiveOperationException{
        Object body=patch.newInstance(p.x(),p.y(),p.width(),p.height(),p.colors());
        return packet.newInstance(mapId.newInstance(id),(byte)0,true,Optional.empty(),Optional.of(body));
    }
    int nativeBundleLimit(){return bundleLimit;}
    void requireCoherentPacketCount(long count){
        requireCoherentPacketCount(count,bundleLimit);
    }
    static void requireCoherentPacketCount(long count,int bundleLimit){
        if(bundleLimit<=0||count<0||count>bundleLimit)throw new IllegalArgumentException("Native atomic renderer cohort exceeds actual client packet bundle limit: "+count+" / "+bundleLimit);
    }
    Object bundle(List<Object> packets)throws ReflectiveOperationException{
        requireCoherentPacketCount(packets.size());return bundle.newInstance(List.copyOf(packets));
    }
    void send(Player viewer,Object packet)throws ReflectiveOperationException{
        Object nativePlayer=viewer.getClass().getMethod("getHandle").invoke(viewer);send.invoke(connection.get(nativePlayer),packet);
    }
}
