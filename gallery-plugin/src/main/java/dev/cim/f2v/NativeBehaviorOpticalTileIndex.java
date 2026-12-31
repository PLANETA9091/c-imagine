package dev.cim.f2v;

import com.google.gson.*;
import java.util.*;

/** Source subscription optical updates, independent from geometry revision.
 * Read-only native source owns tile membership and all raw optical values.
 * A partial update never replaces a complete tile or assumes missing air. */
public final class NativeBehaviorOpticalTileIndex {
    record Key(String dimension,String sourceScene,String tile) {}
    record Tile(long sequence,long sceneRevision,long serverTick,NativeRawTileEncoder.Extent extent,
                Map<NativeRawTileEncoder.Pos,NativeRawTileEncoder.Cell> cells) {}
    public record Delta(String dimension,String sourceScene,String tile,long priorSequence,long sequence,long sceneRevision,long serverTick,
                        NativeRawTileEncoder.Extent extent,List<NativeRawTileEncoder.CellUpdate> changed,boolean released) {
        public Delta {changed=List.copyOf(changed);}
    }
    public static final class Plan{
        private final Map<Key,Tile> updated;
        private final List<Delta> deltas;
        private Plan(Map<Key,Tile> updated,List<Delta> deltas){this.updated=Map.copyOf(updated);this.deltas=List.copyOf(deltas);}
        public List<Delta> deltas(){return deltas;}
    }
    private Map<Key,Tile> tiles=Map.of();
    private Plan pending;
    public Plan prepare(JsonArray events,JsonObject tickCommit,NativeBehaviorSourceRegistry registry,long sourceServerTick){
        if(pending!=null)throw new IllegalStateException("Native optical tile transaction pending");
        var next=new HashMap<>(tiles);var changes=new ArrayList<Delta>();var removedThisTick=new HashMap<Key,Tile>();
        for(var el:events){
            var row=el.getAsJsonObject();String event=row.get("event").getAsString();
            if("scene-remove".equals(event)){
                String dimension=row.get("dimension").getAsString(),scene=row.get("sceneUUID").getAsString();
                for(var entry:List.copyOf(next.entrySet())){
                    Key k=entry.getKey();Tile t=entry.getValue();
                    if(k.dimension.equals(dimension)&&k.sourceScene.equals(scene)){
                        next.remove(k);removedThisTick.put(k,t);changes.add(new Delta(dimension,scene,k.tile,t.sequence,t.sequence,t.sceneRevision,sourceServerTick,t.extent,List.of(),true));
                    }
                }
            }else if("scene-optical-retire".equals(event)){
                String dimension=row.get("dimension").getAsString(),scene=row.get("sceneUUID").getAsString(),tile=row.get("tileKey").getAsString();
                Key k=new Key(dimension,scene,tile);Tile t=next.remove(k);boolean fromSceneRemoval=false;
                if(t==null){t=removedThisTick.remove(k);fromSceneRemoval=true;}
                if(t==null||!"cim.native-scene-optical-retire.v1".equals(row.get("schema").getAsString())
                    ||row.get("priorTileSequence").getAsLong()!=t.sequence||row.get("tileSequence").getAsLong()!=t.sequence
                    ||row.get("sourceSceneRevision").getAsLong()<t.sceneRevision||row.get("sourceServerTick").getAsLong()!=sourceServerTick)
                    throw new IllegalArgumentException("Invalid original source optical retire");
                if(!fromSceneRemoval)changes.add(new Delta(dimension,scene,tile,t.sequence,t.sequence,t.sceneRevision,sourceServerTick,t.extent,List.of(),true));
            }else if("scene-optical-halo".equals(event)){
                if(registry==null)throw new IllegalArgumentException("Unverified source optical registry");
                String dimension=row.get("dimension").getAsString(),scene=row.get("sceneUUID").getAsString(),tile=row.get("tileKey").getAsString();
                if(tile.isBlank()||tile.length()>256)throw new IllegalArgumentException("Invalid source optical tile key");
                Key key=new Key(dimension,scene,tile);long previous=row.get("priorTileSequence").getAsLong(),sequence=row.get("tileSequence").getAsLong(),revision=row.get("sourceSceneRevision").getAsLong();
                boolean full=row.get("fullSnapshot").getAsBoolean();Tile old=next.get(key);
                if(sequence<=previous||previous<0||revision<0||row.get("sourceServerTick").getAsLong()!=sourceServerTick
                    ||(old==null&&(!full||previous!=0))||(old!=null&&(previous!=old.sequence||revision<old.sceneRevision||sourceServerTick<old.serverTick)))
                    throw new IllegalArgumentException("Discontinuous native optical subscription");
                var halo=NativeBehaviorOpticalHalo.decode(row.toString(),registry,dimension,scene,revision,sourceServerTick,full);
                if(old!=null&&!old.extent.equals(halo.extent()))throw new IllegalArgumentException("Source optical tile moved without explicit release");
                if(old==null&&next.size()>=256)throw new IllegalArgumentException("Native optical tile capacity");
                var cells=new HashMap<NativeRawTileEncoder.Pos,NativeRawTileEncoder.Cell>();if(old!=null)cells.putAll(old.cells);
                List<NativeRawTileEncoder.CellUpdate> changed=new ArrayList<>();
                for(var update:halo.cells()){
                    var prior=cells.put(update.position(),update.cell());
                    if(!update.cell().equals(prior))changed.add(update);
                }
                next.put(key,new Tile(sequence,revision,sourceServerTick,halo.extent(),Map.copyOf(cells)));
                changes.add(new Delta(dimension,scene,tile,previous,sequence,revision,sourceServerTick,halo.extent(),changed,false));
            }
        }
        // The source certifies every active raw tile at this original tick,
        // even when not one cell changed; unchanged certification sends no map delta.
        var watermarks=tickCommit.has("opticalTiles")?tickCommit.getAsJsonArray("opticalTiles"):new JsonArray();
        Map<String,Key> byTile=new HashMap<>();for(Key k:next.keySet())if(byTile.put(k.tile,k)!=null)throw new IllegalArgumentException("Duplicate scoped source optical key");
        Set<Key> certified=new HashSet<>();
        for(var item:watermarks){
            var w=item.getAsJsonObject();Key k=byTile.get(w.get("tileKey").getAsString());
            if(k==null||!certified.add(k))throw new IllegalArgumentException("Unknown/duplicate source optical watermark");
            Tile t=next.get(k);
            if(t.sequence!=w.get("tileSequence").getAsLong()||t.sceneRevision!=w.get("sourceSceneRevision").getAsLong()
                ||w.get("validatedAtSourceServerTick").getAsLong()!=sourceServerTick)
                throw new IllegalArgumentException("Stale original optical watermark");
            if(t.serverTick!=sourceServerTick)next.put(k,new Tile(t.sequence,t.sceneRevision,sourceServerTick,t.extent,t.cells));
        }
        if(certified.size()!=next.size())throw new IllegalArgumentException("Missing original optical tile certification");
        pending=new Plan(next,changes);return pending;
    }
    static JsonArray toJson(Plan p){
        var rows=new JsonArray();for(var v:p.deltas){
            var row=new JsonObject();row.addProperty("dimension",v.dimension);row.addProperty("sceneUUID",v.sourceScene);
            row.addProperty("tileKey",v.tile);row.addProperty("priorTileSequence",v.priorSequence);row.addProperty("tileSequence",v.sequence);
            row.addProperty("sourceSceneRevision",v.sceneRevision);row.addProperty("sourceServerTick",v.serverTick);row.addProperty("released",v.released);
            var extent=v.extent;var o=new JsonArray();o.add(extent.origin().x());o.add(extent.origin().y());o.add(extent.origin().z());row.add("origin",o);
            var size=new JsonArray();size.add(extent.width());size.add(extent.height());size.add(extent.depth());row.add("extent",size);
            var cells=new JsonArray();for(var update:v.changed){
                var r=new JsonArray();r.add(update.position().x());r.add(update.position().y());r.add(update.position().z());var c=update.cell();
                r.add(c.statePlusOne());r.add(c.sky());r.add(c.block());r.add(c.lightBlock());r.add(c.emission());r.add(c.flags());r.add(Integer.toUnsignedLong(c.shadeBrightnessBits()));cells.add(r);
            }
            row.add("rawOpticalCellUpdates",cells);rows.add(row);
        }return rows;
    }
    public void applied(Plan p){if(p!=pending||p==null)throw new IllegalArgumentException("Wrong source optical transaction");tiles=p.updated;pending=null;}
    public void abort(Plan p){if(p!=pending||p==null)throw new IllegalArgumentException("Wrong source optical transaction");pending=null;}
}
