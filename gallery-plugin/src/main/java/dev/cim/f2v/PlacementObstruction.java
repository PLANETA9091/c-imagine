package dev.cim.f2v;

import org.bukkit.GameMode;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.util.BoundingBox;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;

/** Use actual world entity hulls (not the invisible carrier cube and not
 * session player guesses). Source receives the snapshot before useOn; the
 * Paper plan preflight covers multipart writes before any commit. */
final class PlacementObstruction {
    private static boolean blocksBuilding(Entity e){
        if(!e.isValid()||e.isDead()||e instanceof Player p&&p.getGameMode()==GameMode.SPECTATOR)return false;
        // Internal physical shells and target proxies aren't original world entities.
        if(!(e instanceof Player)&&CarrierCollision.ownerOf(e)!=null)return false;
        try{
            Object nms=e.getClass().getMethod("getHandle").invoke(e);
            return nms.getClass().getField("blocksBuilding").getBoolean(nms)
                    &&!(boolean)nms.getClass().getMethod("isSpectator").invoke(nms)
                    &&!(boolean)nms.getClass().getMethod("isRemoved").invoke(nms);
        }catch(ReflectiveOperationException ex){
            // A real player always participates, except spectators above.
            if(e instanceof Player)return true;
            throw new IllegalStateException("native entity placement obstruction unavailable",ex);
        }
    }
    static void append(StringBuilder out,Player actor,Block hit){
        var world=hit.getWorld();var entities=new LinkedHashMap<UUID,Entity>();
        // Include all real player hulls, even for an original multi-cell placement.
        for(Player p:world.getPlayers())entities.put(p.getUniqueId(),p);
        var nearby=new BoundingBox(hit.getX()-4,hit.getY()-4,hit.getZ()-4,
                hit.getX()+5,hit.getY()+5,hit.getZ()+5);
        for(Entity e:world.getNearbyEntities(nearby))entities.put(e.getUniqueId(),e);
        entities.put(actor.getUniqueId(),actor);
        int n=0;
        for(var e:entities.values()){
            if(!blocksBuilding(e))continue;
            if(++n>256)throw new IllegalStateException("too many real placement obstructions");
            var b=e.getBoundingBox();
            if(b.getVolume()<=0)continue;
            out.append("\nobstruction\t").append(e.getUniqueId()).append('\t')
                .append(b.getMinX()).append('\t').append(b.getMinY()).append('\t').append(b.getMinZ())
                .append('\t').append(b.getMaxX()).append('\t').append(b.getMaxY()).append('\t').append(b.getMaxZ());
        }
    }
    static boolean intersects(BoundingBox entity,List<BoundingBox> local,int x,int y,int z){
        for(var box:local)if(box.getVolume()>0&&entity.overlaps(box.clone().shift(x,y,z)))return true;
        return false;
    }
    static Entity blocker(Block at,List<BoundingBox> local){
        for(var b:local){
            if(b.getVolume()<=0)continue;
            var worldBox=b.clone().shift(at.getX(),at.getY(),at.getZ());
            for(Entity e:at.getWorld().getNearbyEntities(worldBox)){
                if(blocksBuilding(e)&&worldBox.overlaps(e.getBoundingBox()))return e;
            }
        }
        // Exact player AABBs also cover the placing player if a platform
        // spatial query excludes that player from its candidates.
        for(Player p:at.getWorld().getPlayers())if(blocksBuilding(p)
                &&intersects(p.getBoundingBox(),local,at.getX(),at.getY(),at.getZ()))return p;
        return null;
    }
    private PlacementObstruction(){}
}
