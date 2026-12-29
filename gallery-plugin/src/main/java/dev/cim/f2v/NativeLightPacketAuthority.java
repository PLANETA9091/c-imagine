package dev.cim.f2v;

import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;
import org.bukkit.plugin.Plugin;

/** Separate opt-in outgoing light-only interception trial. The actual netty
 * thread reads immutable source fields, never Bukkit/world state. No data is
 * published before the coordinator validates the exact revision. Unknown
 * native sections and stale/unsupported fields do not fabricate lighting. */
final class NativeLightPacketAuthority {
    static final String KEY="cim.native.light.authority";
    private record ViewerChunk(UUID viewer,UUID world,int x,int z){}
    private record Field(long revision,int lo,int hi,List<NativeLightWire.Layer> sky,List<NativeLightWire.Layer> block){}
    private final Map<ViewerChunk,Field> fields=new ConcurrentHashMap<>();
    private final Map<UUID,UUID> worldByViewer=new ConcurrentHashMap<>();
    private final AtomicLong changed=new AtomicLong(),gaps=new AtomicLong();
    private final Plugin plugin;
    private final Function<Object[],Object> callback=this::rewrite;
    private volatile boolean closed;
    NativeLightPacketAuthority(Plugin plugin){this.plugin=plugin;}
    void start(){System.getProperties().put(KEY,callback);}
    void stop(){closed=true;System.getProperties().remove(KEY,callback);fields.clear();worldByViewer.clear();}
    void forgetViewer(UUID viewer){worldByViewer.remove(viewer);fields.keySet().removeIf(k->k.viewer.equals(viewer));}
    void forgetViewerChunk(UUID viewer,UUID world,int x,int z){fields.remove(new ViewerChunk(viewer,world,x,z));}
    void invalidate(UUID world,int x,int z){fields.keySet().removeIf(k->k.world.equals(world)&&k.x==x&&k.z==z);}
    private static List<NativeLightWire.Layer> immutable(List<NativeLightWire.Layer> input){
        return input.stream().map(r->new NativeLightWire.Layer(r.sectionY(),r.mode(),r.bytes().clone())).toList();
    }
    void publish(UUID viewer,UUID world,int x,int z,long revision,int lo,int hi,List<NativeLightWire.Layer> sky,List<NativeLightWire.Layer> block){
        if(closed)return;
        UUID old=worldByViewer.put(viewer,world);
        if(old!=null&&!old.equals(world))fields.keySet().removeIf(k->k.viewer.equals(viewer)&&!k.world.equals(world));
        fields.put(new ViewerChunk(viewer,world,x,z),new Field(revision,lo,hi,immutable(sky),immutable(block)));
    }
    private static Object call(Object o,String name)throws ReflectiveOperationException{return o.getClass().getMethod(name).invoke(o);}
    @SuppressWarnings("unchecked")
    private static boolean same(Object before,Object after)throws ReflectiveOperationException{
        for(String name:List.of("skyYMask","blockYMask","emptySkyYMask","emptyBlockYMask"))if(!call(before,name).equals(call(after,name)))return false;
        for(String name:List.of("skyUpdates","blockUpdates")){
            var a=(List<byte[]>)call(before,name);var b=(List<byte[]>)call(after,name);
            if(a.size()!=b.size())return false;
            for(int i=0;i<a.size();i++)if(!Arrays.equals(a.get(i),b.get(i)))return false;
        }
        return true;
    }
    private Object rewrite(Object[] args){
        if(closed||args.length!=2||!(args[0] instanceof UUID viewer)||args[1]==null)return args.length>1?args[1]:null;
        Object packet=args[1];if(!packet.getClass().getName().equals("net.minecraft.network.protocol.game.ClientboundLightUpdatePacket"))return packet;
        UUID world=worldByViewer.get(viewer);if(world==null)return packet;
        try{
            int x=(int)call(packet,"x"),z=(int)call(packet,"z");var key=new ViewerChunk(viewer,world,x,z);Field f=fields.get(key);if(f==null)return packet;
            Object before=call(packet,"lightData");
            var sky=NativeLightLayerProjection.select(f.lo,f.hi,f.sky,(BitSet)call(before,"skyYMask"),(BitSet)call(before,"emptySkyYMask"));
            var block=NativeLightLayerProjection.select(f.lo,f.hi,f.block,(BitSet)call(before,"blockYMask"),(BitSet)call(before,"emptyBlockYMask"));
            if(sky==null||block==null){long n=gaps.incrementAndGet();if(n<=8)plugin.getLogger().info("[cim-light] authority unknown source layer; native target fallback "+x+","+z);return packet;}
            Object projected=NativeLightPacketRouter.createData(f.lo,f.hi,sky,block);
            if(same(before,projected)||closed||fields.get(key)!=f||!world.equals(worldByViewer.get(viewer)))return packet;
            Object result=packet.getClass().getConstructor(int.class,int.class,before.getClass()).newInstance(x,z,projected);
            long n=changed.incrementAndGet();if(n<=16)plugin.getLogger().info("[cim-light] authoritative light-only rewrite "+x+","+z+" source revision="+f.revision+" sky="+sky.size()+" block="+block.size());
            return result;
        }catch(Exception|LinkageError failure){long n=gaps.incrementAndGet();if(n<=8)plugin.getLogger().warning("[cim-light] source authority refusal: "+failure);return packet;}
    }
}
