package dev.cim.f2v;

import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.lang.reflect.*;
import java.util.*;
import java.util.zip.ZipFile;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.*;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;
import org.bukkit.inventory.ItemStack;

/** Native crack material is a transient per-viewer item-display metadata
 * override, not a second fake cube, persistent entity mutation or carrier
 * replacement. The original source-derived mesh/transform and light survive. */
final class NativeCrack {
    private final GalleryPlugin plugin;
    private final Map<String,String> variants;
    private final Set<String> worldProjected=new HashSet<>();
    private final Map<Block,Shown> visible=new HashMap<>();
    private boolean failed;
    private PacketWriter writer;
    private static final class Shown {
        final ItemDisplay display;
        final ItemStack original;
        final String prefix;
        final Map<UUID,Integer> viewers=new HashMap<>();
        Shown(ItemDisplay display,ItemStack original,String prefix){
            this.display=display;this.original=original;this.prefix=prefix;
        }
    }
    NativeCrack(GalleryPlugin p){
        plugin=p;
        variants=load(Path.of(System.getProperty("user.dir"),"c-imagine","f2v","pack.zip"));
    }
    private Map<String,String> load(Path pack){
        Map<String,String> result=new HashMap<>();
        try(var zip=new ZipFile(pack.toFile())){
            var e=zip.getEntry("assets/cimhud/native-crack.json");
            if(e==null)return Map.of();
            var json=JsonParser.parseString(new String(zip.getInputStream(e).readAllBytes(),StandardCharsets.UTF_8)).getAsJsonObject();
            if(json.get("version").getAsInt()!=1)throw new IllegalArgumentException("crack catalog version");
            for(var item:json.getAsJsonObject("items").entrySet()){
                String prefix=item.getValue().getAsString();
                if(!prefix.matches("cim-mining:crack/[a-f0-9]{20}/s"))throw new IllegalArgumentException("invalid crack model id");
                String path=prefix.substring("cim-mining:".length());
                for(int i=0;i<10;i++)if(zip.getEntry("assets/cim-mining/items/"+path+i+".json")==null)
                    throw new IllegalArgumentException("missing crack stage");
                result.put(item.getKey(),prefix);
            }
            if(json.has("worldProjected"))for(var row:json.getAsJsonArray("worldProjected")){
                String id=row.getAsString();if(!result.containsKey(id))throw new IllegalArgumentException("projection without crack model");
                worldProjected.add(id);
            }
            plugin.getLogger().info("[cim-crack] "+result.size()+" candidate item models available; world projection "+worldProjected.size());
            return Map.copyOf(result);
        }catch(Exception e){plugin.getLogger().warning("[cim-crack] catalog refused: "+e);return Map.of();}
    }
    private void send(Player p,ItemDisplay d,ItemStack stack) throws ReflectiveOperationException{
        if(writer==null)writer=new PacketWriter();
        writer.send(p,d.getEntityId(),stack);
    }
    private void restore(Shown s){
        if(!s.display.isValid())return;
        var current=s.display.getItemStack();
        for(Player p:s.display.getTrackedBy()){
            if(!s.viewers.containsKey(p.getUniqueId()))continue;
            try{send(p,s.display,current);}
            catch(ReflectiveOperationException invalid){plugin.getLogger().warning("[cim-crack] restore refused: "+invalid);}
        }
    }
    void clear(){visible.values().forEach(this::restore);visible.clear();}
    void refresh(Map<Block,Integer> stages){
        if(variants.isEmpty()||failed)return;
        try{
            for(var b:List.copyOf(visible.keySet()))if(!stages.containsKey(b))restore(visible.remove(b));
            for(var entry:stages.entrySet()){
                Block b=entry.getKey();int stage=entry.getValue();
                ItemDisplay d=DisplayCarriers.miningDisplay(b);
                var old=visible.get(b);
                // Only exact orientation and certified original source models.
                if(d==null||!d.isValid()||d.getItemDisplayTransform()!=ItemDisplay.ItemDisplayTransform.NONE
                        ||d.getBillboard()!=Display.Billboard.FIXED){
                    if(old!=null)restore(visible.remove(b));continue;
                }
                ItemStack original=d.getItemStack();var meta=original.getItemMeta();
                String itemModelId=meta!=null&&meta.hasItemModel()?meta.getItemModel().toString():null;
                String prefix=(itemModelId==null||!worldProjected.contains(itemModelId)&&Math.abs(d.getTransformation().getRightRotation().w())<.99999f)?null:variants.get(itemModelId);
                if(prefix==null){if(old!=null)restore(visible.remove(b));continue;}
                if(old==null||!old.display.getUniqueId().equals(d.getUniqueId())||!original.equals(old.original)){
                    if(old!=null)restore(old);
                    old=new Shown(d,original.clone(),prefix);visible.put(b,old);
                }
                ItemStack model=old.original.clone();
                model.editMeta(m->m.setItemModel(NamespacedKey.fromString(prefix+stage)));
                Set<UUID> tracking=new HashSet<>();
                for(Player p:d.getTrackedBy()){
                    if(!p.canSee(d)||p.getResourcePackStatus()!=PlayerResourcePackStatusEvent.Status.SUCCESSFULLY_LOADED)continue;
                    UUID id=p.getUniqueId();tracking.add(id);
                    if(Objects.equals(old.viewers.get(id),stage))continue;
                    send(p,d,model);old.viewers.put(id,stage);
                    plugin.getLogger().info("[cim-crack] stage="+stage+" item="+prefix+" display="+d.getEntityId()+" viewer="+p.getName());
                }
                old.viewers.keySet().retainAll(tracking);
            }
        }catch(ReflectiveOperationException|RuntimeException invalid){
            plugin.getLogger().warning("[cim-crack] native metadata refused: "+invalid);clear();failed=true;
        }
    }
    /** Exact 26.3 native item-display metadata serializer; original server
     * DataItem is never written, so save/restart/state mutation cannot retain a crack. */
    private static final class PacketWriter{
        final Object accessor;final Method copy,create;final Constructor<?> packet;final Class<?> packetInterface;
        PacketWriter() throws ReflectiveOperationException{
            Class<?> data=Class.forName("net.minecraft.network.syncher.EntityDataAccessor");
            var f=Class.forName("net.minecraft.world.entity.Display$ItemDisplay").getDeclaredField("DATA_ITEM_STACK_ID");
            f.setAccessible(true);accessor=f.get(null);
            copy=Class.forName("org.bukkit.craftbukkit.inventory.CraftItemStack").getMethod("asNMSCopy",ItemStack.class);
            create=Class.forName("net.minecraft.network.syncher.SynchedEntityData$DataValue").getMethod("create",data,Object.class);
            packet=Class.forName("net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket").getConstructor(int.class,List.class);
            packetInterface=Class.forName("net.minecraft.network.protocol.Packet");
        }
        void send(Player p,int id,ItemStack stack)throws ReflectiveOperationException{
            Object nms=copy.invoke(null,stack);Object value=create.invoke(null,accessor,nms);
            Object outgoing=packet.newInstance(id,List.of(value));
            Object handle=p.getClass().getMethod("getHandle").invoke(p);
            Object connection=handle.getClass().getField("connection").get(handle);
            connection.getClass().getMethod("send",packetInterface).invoke(connection,outgoing);
        }
    }
}
