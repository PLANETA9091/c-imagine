package dev.cim.f2v;

import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.entity.Player;
import java.lang.reflect.*;
import java.util.*;

/** Native 26.3 actual source light-only packet. No chunk resends or
 * substitute emitters. Send on the Paper thread only to actual viewers.
 * Source field revisions are validated by the coordinator before dispatch.
 */
final class NativeLightPacketRouter {
    private static volatile Constructor<?> dataCtor,packetCtor;
    private static volatile Class<?> packetInterface;
    private NativeLightPacketRouter(){}
    private record PacketLayer(BitSet present,BitSet empty,List<byte[]> bytes){}
    private static PacketLayer bits(int lo,int hi,List<NativeLightWire.Layer> rows){
        var present=new BitSet();var empty=new BitSet();var data=new ArrayList<byte[]>();
        for(var l:rows.stream().sorted(Comparator.comparingInt(NativeLightWire.Layer::sectionY)).toList()){
            int i=l.sectionY()-lo;if(i<0||i>=hi-lo||present.get(i)||empty.get(i))throw new IllegalArgumentException("source light section identity");
            if(l.mode()==1){empty.set(i);}else if(l.mode()==2&&l.bytes().length==2048){present.set(i);data.add(l.bytes().clone());}else throw new IllegalArgumentException("source light layer format");
        }
        return new PacketLayer(present,empty,List.copyOf(data));
    }
    private static synchronized void resolve()throws ReflectiveOperationException{
        if(dataCtor!=null)return;
        dataCtor=Class.forName("net.minecraft.network.protocol.game.ClientboundLightUpdatePacketData")
            .getConstructor(BitSet.class,BitSet.class,BitSet.class,BitSet.class,List.class,List.class);
        packetCtor=Class.forName("net.minecraft.network.protocol.game.ClientboundLightUpdatePacket").getConstructor(int.class,int.class,dataCtor.getDeclaringClass());
        packetInterface=Class.forName("net.minecraft.network.protocol.Packet");
    }
    private static Object field(Object o,String name)throws ReflectiveOperationException{
        for(Class<?> c=o.getClass();c!=null;c=c.getSuperclass())try{var f=c.getDeclaredField(name);f.setAccessible(true);return f.get(o);}catch(NoSuchFieldException ignored){}
        throw new NoSuchFieldException(name);
    }
    static Object createData(int lo,int hi,List<NativeLightWire.Layer> sky,List<NativeLightWire.Layer> block)throws ReflectiveOperationException{
        resolve();var s=bits(lo,hi,sky);var b=bits(lo,hi,block);
        return dataCtor.newInstance(s.present,b.present,s.empty,b.empty,s.bytes,b.bytes);
    }
    /** Private atomic-ordering proof: create exact source field packet without writing it yet. */
    static Object prepare(Chunk chunk,Player player,int lo,int hi,List<NativeLightWire.Layer> sky,List<NativeLightWire.Layer> block)throws ReflectiveOperationException{
        if(!Bukkit.isPrimaryThread())throw new IllegalStateException("light packet must prepare from Paper thread");
        if(!chunk.isLoaded()||!player.isOnline()||!player.getWorld().equals(chunk.getWorld())||!player.isChunkSent(chunk)||sky.isEmpty()&&block.isEmpty())return null;
        resolve();var handle=player.getClass().getMethod("getHandle").invoke(player);
        var level=handle.getClass().getMethod("level").invoke(handle);Object engine=level.getClass().getMethod("getLightEngine").invoke(level);
        int targetLo=(int)engine.getClass().getMethod("getMinLightSection").invoke(engine),targetHi=(int)engine.getClass().getMethod("getMaxLightSection").invoke(engine);
        if(lo!=targetLo||hi!=targetHi)throw new IllegalStateException("source/target height mismatch");
        return packetCtor.newInstance(chunk.getX(),chunk.getZ(),createData(lo,hi,sky,block));
    }
    static Object opaqueAlias(int x,int y,int z)throws ReflectiveOperationException{
        var data=Bukkit.createBlockData("minecraft:note_block[instrument=harp,note=24,powered=false]");
        var state=data.getClass().getMethod("getState").invoke(data);
        var pos=Class.forName("net.minecraft.core.BlockPos");
        var type=Class.forName("net.minecraft.world.level.block.state.BlockState");
        return Class.forName("net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket")
            .getConstructor(pos,type).newInstance(pos.getConstructor(int.class,int.class,int.class).newInstance(x,y,z),state);
    }
    static boolean sendBundle(Player player,List<Object> ordered)throws ReflectiveOperationException{
        if(!Bukkit.isPrimaryThread()||!player.isOnline()||ordered.isEmpty()||ordered.size()>256)return false;
        resolve();for(Object p:ordered)if(!packetInterface.isInstance(p))throw new IllegalArgumentException("non-packet in bundle");
        Object bundle=Class.forName("net.minecraft.network.protocol.game.ClientboundBundlePacket").getConstructor(Iterable.class).newInstance(List.copyOf(ordered));
        var handle=player.getClass().getMethod("getHandle").invoke(player);Object connection=field(handle,"connection");
        connection.getClass().getMethod("send",packetInterface).invoke(connection,bundle);return true;
    }
    static boolean send(Chunk chunk,Player player,int lo,int hi,List<NativeLightWire.Layer> sky,List<NativeLightWire.Layer> block)throws ReflectiveOperationException{
        if(!Bukkit.isPrimaryThread())throw new IllegalStateException("light packet must send from Paper thread");
        if(!chunk.isLoaded()||!player.isOnline()||!player.getWorld().equals(chunk.getWorld())||!player.isChunkSent(chunk))return false;
        if(sky.isEmpty()&&block.isEmpty())return true;
        resolve();var handle=player.getClass().getMethod("getHandle").invoke(player);
        var level=handle.getClass().getMethod("level").invoke(handle);
        Object engine=level.getClass().getMethod("getLightEngine").invoke(level);
        int targetLo=(int)engine.getClass().getMethod("getMinLightSection").invoke(engine),targetHi=(int)engine.getClass().getMethod("getMaxLightSection").invoke(engine);
        if(lo!=targetLo||hi!=targetHi)throw new IllegalStateException("source/target height mismatch");
        Object data=createData(lo,hi,sky,block);
        Object packet=packetCtor.newInstance(chunk.getX(),chunk.getZ(),data);
        Object connection=field(handle,"connection");
        connection.getClass().getMethod("send",packetInterface).invoke(connection,packet);
        return true;
    }
}
