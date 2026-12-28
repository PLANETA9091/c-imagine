package dev.cim.f2v;

import java.lang.reflect.*;
import java.util.*;
import java.util.function.Consumer;
import java.nio.file.Path;
import java.util.zip.ZipFile;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;

/**
 * Experimental input transport for original partial shapes. The persistent
 * holder remains level-zero LIGHT. The client-only, invisible, zero-face
 * multiface state has no collision; it provides a genuine vanilla block
 * START/ABORT input instead of trying to infer a hold from entity attacks.
 * The native source shape remains the authoritative ray test.
 */
final class PartialMiningTarget {
    private final GalleryPlugin plugin;
    private final LiveLane lane;
    private final Map<UUID,Block> shown=new HashMap<>();
    private BlockData selection;
    private AttributeWriter writer;
    private boolean failed;
    private final boolean enabled;
    PartialMiningTarget(GalleryPlugin p,LiveLane l){
        plugin=p;lane=l;enabled=Boolean.getBoolean("cim.f2v.partialMining")&&certifiedPack();
    }
    private boolean certifiedPack(){
        var pack=Path.of(System.getProperty("user.dir"),"c-imagine","f2v","pack.zip");
        try(var z=new ZipFile(pack.toFile())){
            for(String required:List.of("assets/cimhud/native-partial-input.json",
                    "assets/cim-mining/models/block/partial_input.json",
                    "assets/cim-mining/textures/block/partial_input.png",
                    "assets/minecraft/blockstates/sculk_vein.json"))
                if(z.getEntry(required)==null)throw new IllegalStateException("pack lacks reserved input model");
            plugin.getLogger().info("[cim-partial-mining] certified input pack present");
            return true;
        }catch(Exception e){fail(e);return false;}
    }
    boolean matches(Player p,Block b){return b.equals(shown.get(p.getUniqueId()))&&lane.sourceShapeHit(p,b)!=null;}
    void clear(Player p){
        Block b=shown.remove(p.getUniqueId());if(b==null)return;
        if(!p.isOnline())return;
        try{
            try{
                if(b.getWorld().equals(p.getWorld())&&b.getWorld().isChunkLoaded(b.getX()>>4,b.getZ()>>4))
                    p.sendBlockChange(b.getLocation(),b.getBlockData());
            }finally{writer.send(p,false);}
        }catch(Exception e){fail(e);}
    }
    void clearAll(){for(UUID id:List.copyOf(shown.keySet())){Player p=Bukkit.getPlayer(id);if(p!=null)clear(p);else shown.remove(id);}}
    private void fail(Exception e){if(!failed)plugin.getLogger().warning("[cim-partial-mining] refused: "+e);failed=true;}
    void refresh(Player p,boolean context){
        if(!enabled||failed||!context||p.getResourcePackStatus()!=PlayerResourcePackStatusEvent.Status.SUCCESSFULLY_LOADED){clear(p);return;}
        Block b=NativeSelectionOutline.selected(p);
        if(b==null||b.getType()!=Material.LIGHT||lane.carried(b)==null||lane.sourceShapeHit(p,b)==null){clear(p);return;}
        try{
            if(writer==null){
                selection=Bukkit.createBlockData("minecraft:sculk_vein[down=false,east=false,north=false,south=false,up=false,west=false,waterlogged=false]");
                if(selection.getMaterial().isCollidable())throw new IllegalStateException("input transport must have zero vanilla collision");
                writer=new AttributeWriter();
            }
            if(!b.equals(shown.get(p.getUniqueId()))){
                clear(p);if(failed)return;
                // Suppress *local prediction only*, never modify actual server attributes.
                writer.send(p,true);
                shown.put(p.getUniqueId(),b);
                plugin.getLogger().info("[cim-partial-mining] target "+lane.stateAt(b)+" "+b.getX()+","+b.getY()+","+b.getZ());
            }
            // Native correction/chunk updates can replace this ephemeral view.
            // Reassert only the one currently confirmed source target.
            p.sendBlockChange(b.getLocation(),selection);
        }catch(Exception e){clear(p);fail(e);}
    }
    private static final class AttributeWriter {
        final Object attr;final Class<?> holder,packetInterface;
        final Constructor<?> instance,packet;final Method setBase;
        AttributeWriter() throws ReflectiveOperationException{
            holder=Class.forName("net.minecraft.core.Holder");
            attr=Class.forName("net.minecraft.world.entity.ai.attributes.Attributes").getField("BLOCK_BREAK_SPEED").get(null);
            var cls=Class.forName("net.minecraft.world.entity.ai.attributes.AttributeInstance");
            instance=cls.getConstructor(holder,Consumer.class);
            setBase=cls.getMethod("setBaseValue",double.class);
            packet=Class.forName("net.minecraft.network.protocol.game.ClientboundUpdateAttributesPacket").getConstructor(int.class,Collection.class);
            packetInterface=Class.forName("net.minecraft.network.protocol.Packet");
        }
        void send(Player p,boolean suspend)throws ReflectiveOperationException{
            Object handle=p.getClass().getMethod("getHandle").invoke(p);
            Object value;
            if(suspend){
                value=instance.newInstance(attr,(Consumer<Object>)i->{});
                setBase.invoke(value,0d);
            }else value=handle.getClass().getMethod("getAttribute",holder).invoke(handle,attr);
            if(value==null)throw new IllegalStateException("missing real block break attribute");
            Object outgoing=packet.newInstance(p.getEntityId(),List.of(value));
            Object connection=handle.getClass().getField("connection").get(handle);
            connection.getClass().getMethod("send",packetInterface).invoke(connection,outgoing);
        }
    }
}
