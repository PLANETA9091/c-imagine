package dev.cim.compact;
import java.util.*;
import org.bukkit.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.MapMeta;
import org.bukkit.map.MapView;
import org.bukkit.plugin.java.JavaPlugin;

/** Private real native Paper witness. No actual player or resource pack offer.
 * Instantiates vanilla packet-only frame and metadata without entering a
 * ServerLevel, checks exact vanilla entity UUID/id/direction and native map
 * metadata, with no server entity/block/shulker changes. */
public final class PacketOnlyNativeCarrierWitness extends JavaPlugin{
    static void need(boolean b,String why){if(!b)throw new AssertionError(why);}
    @Override public void onEnable(){Bukkit.getScheduler().runTask(this,()->{
        try{
            if(!Boolean.getBoolean("cim.compact.packetOnlyWitness"))throw new IllegalStateException("Private witness not enabled");
            World world=Bukkit.getWorlds().getFirst();var n=new NativeCompactPacketAccess();MapView map=Bukkit.createMap(world);
            map.setLocked(true);map.setTrackingPosition(false);map.setUnlimitedTracking(false);
            ItemStack stack=new ItemStack(Material.FILLED_MAP);MapMeta meta=(MapMeta)stack.getItemMeta();meta.setMapView(map);stack.setItemMeta(meta);
            var pos=world.getSpawnLocation();int x=pos.getBlockX(),y=Math.min(world.getMaxHeight()-2,Math.max(world.getMinHeight()+2,pos.getBlockY()+4)),z=pos.getBlockZ();
            int before=world.getEntities().size();var block=world.getBlockAt(x,y,z).getBlockData().getAsString();
            var shulkers=world.getEntities().stream().filter(e->e.getType()==org.bukkit.entity.EntityType.SHULKER).map(e->e.getUniqueId()).sorted().toList();
            Set<Integer> ids=new HashSet<>();Set<UUID> uuids=new HashSet<>();int checks=0;
            for(String face:List.of("DOWN","UP","NORTH","SOUTH","WEST","EAST")){
                var f=n.packetFrame(world,x,y,z,face,stack);need(ids.add(f.id())&&uuids.add(f.uuid()),"Native packet-only unique identity");checks++;
                var spawn=f.spawn();var data=f.metadata();
                need(((Integer)spawn.getClass().getMethod("getId").invoke(spawn))==f.id()&&spawn.getClass().getMethod("getUUID").invoke(spawn).equals(f.uuid()),"Exact native original add packet");checks++;
                Object direction=Enum.valueOf((Class<? extends Enum>)Class.forName("net.minecraft.core.Direction").asSubclass(Enum.class),face);
                int expected=(Integer)direction.getClass().getMethod("get3DDataValue").invoke(direction);
                need(((Integer)spawn.getClass().getMethod("getData").invoke(spawn))==expected,"Original native direction bits");checks++;
                need(((Integer)data.getClass().getMethod("id").invoke(data))==f.id(),"Original native metadata packet binding");checks++;
                boolean mapFound=false;for(Object v:(List<?>)data.getClass().getMethod("packedItems").invoke(data)){
                    Object item=v.getClass().getMethod("value").invoke(v);
                    if(item!=null&&item.getClass().getName().equals("net.minecraft.world.item.ItemStack")){
                        Object components=item.getClass().getMethod("getComponents").invoke(item);
                        Class<?> type=Class.forName("net.minecraft.core.component.DataComponentType");
                        Object mapType=Class.forName("net.minecraft.core.component.DataComponents").getField("MAP_ID").get(null);
                        Object mapId=Class.forName("net.minecraft.core.component.DataComponentGetter").getMethod("get",type).invoke(components,mapType);
                        if(mapId!=null&&((Integer)mapId.getClass().getMethod("id").invoke(mapId))==map.getId())mapFound=true;
                    }
                }
                need(mapFound,"Original native filled map metadata exact id");checks++;
                need(world.getEntity(f.uuid())==null,"Packet-only source carrier entered Bukkit world");checks++;
            }
            // Reserve IDs through actual native MapIndex, not guessed high map numbers.
            // No MapItemSavedData allocated for any packet-only renderer page.
            int transientId=n.allocatePacketMapId(world),nextId=n.allocatePacketMapId(world);
            need(transientId>map.getId()&&nextId==transientId+1&&!n.hasNativeMapData(world,transientId)&&!n.hasNativeMapData(world,nextId),"Native map counter reservation/no saved maps");checks++;
            var packetMap=n.packetFrame(world,x,y,z,"SOUTH",transientId);
            need(ids.add(packetMap.id())&&uuids.add(packetMap.uuid())&&world.getEntity(packetMap.uuid())==null,"Transient native frame identity not inserted");checks++;
            boolean mapFound=false;for(Object v:(List<?>)packetMap.metadata().getClass().getMethod("packedItems").invoke(packetMap.metadata())){
                Object item=v.getClass().getMethod("value").invoke(v);
                if(item!=null&&item.getClass().getName().equals("net.minecraft.world.item.ItemStack")){
                    Object components=item.getClass().getMethod("getComponents").invoke(item);
                    Class<?> type=Class.forName("net.minecraft.core.component.DataComponentType");
                    Object mapType=Class.forName("net.minecraft.core.component.DataComponents").getField("MAP_ID").get(null);
                    Object mapId=Class.forName("net.minecraft.core.component.DataComponentGetter").getMethod("get",type).invoke(components,mapType);
                    if(mapId!=null&&((Integer)mapId.getClass().getMethod("id").invoke(mapId))==transientId)mapFound=true;
                }
            }
            need(mapFound&&!n.hasNativeMapData(world,transientId),"Exact transient map metadata without native saved map");checks++;
            byte[] raw=new byte[16384];Arrays.fill(raw,(byte)23);
            Object wire=n.packet(transientId,new NativeRenderPageSession.Patch(0,0,128,128,raw));
            Object wireId=wire.getClass().getMethod("mapId").invoke(wire);
            need((Integer)wireId.getClass().getMethod("id").invoke(wireId)==transientId&&!n.hasNativeMapData(world,transientId),"Native transient map patch packet without map saved data");checks++;
            need(world.getEntities().size()==before&&world.getBlockAt(x,y,z).getBlockData().getAsString().equals(block),"Packet-only carrier altered native world");checks++;
            need(world.getEntities().stream().filter(e->e.getType()==org.bukkit.entity.EntityType.SHULKER).map(e->e.getUniqueId()).sorted().toList().equals(shulkers),"Packet-only carrier altered Shulkers");checks++;
            var remove=n.remove(ids.stream().mapToInt(Integer::intValue).toArray());need(remove!=null,"Missing actual native removal packet");checks++;
            getLogger().info("CIM_COMPACT_PACKET_ONLY_WITNESS_PASS checks="+checks+" frames="+ids.size()+" existingWorldEntities="+before+" after="+world.getEntities().size()+" shulkers="+shulkers.size()+" map="+map.getId()+" no real inserted entity");
        }catch(Throwable failure){getLogger().severe("CIM_COMPACT_PACKET_ONLY_WITNESS_FAIL "+failure);failure.printStackTrace();}
        finally{Bukkit.shutdown();}
    });}
}
