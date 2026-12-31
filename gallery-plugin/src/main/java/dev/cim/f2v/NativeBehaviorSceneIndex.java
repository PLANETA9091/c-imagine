package dev.cim.f2v;

import com.google.gson.*;
import java.util.*;

/** Original source scene state and sparse raw-cell changes. No server mesh,
 * connected-texture choice, interpolation or physics. Prepare is reversible;
 * the old source state remains until the entire source tick is applied. */
final class NativeBehaviorSceneIndex {
    record SceneKey(String dimension,UUID sourceScene) {}
    record Pos(int x,int y,int z) {}
    record Scene(String kind,Map<Pos,JsonObject> cells,JsonObject snapshotHeader,JsonObject transform,boolean hasSnapshot) {}
    record Delta(SceneKey scene,String event,List<JsonObject> changed,List<Pos> removed,JsonObject sourceSnapshotHeader,JsonObject previousTransform,JsonObject originalTransform) {}
    record Plan(Map<SceneKey,Scene> updated,List<Delta> changes) {}
    private Map<SceneKey,Scene> scenes=Map.of();
    private Plan pending;
    private static SceneKey scene(JsonObject row){
        return new SceneKey(row.get("dimension").getAsString(),UUID.fromString(row.get("sceneUUID").getAsString()));
    }
    private static Pos pos(JsonObject row){
        JsonArray a=row.getAsJsonArray("local");if(a.size()!=3)throw new IllegalArgumentException("Invalid original scene cell");
        return new Pos(a.get(0).getAsInt(),a.get(1).getAsInt(),a.get(2).getAsInt());
    }
    private static Scene require(Map<SceneKey,Scene> map,SceneKey key,JsonObject row) {
        Scene s=map.get(key);if(s==null||!s.kind.equals(row.get("kind").getAsString()))throw new IllegalArgumentException("Unknown original source scene");
        return s;
    }
    Plan prepare(JsonArray rows){
        if(pending!=null)throw new IllegalStateException("Native scene index commit pending");
        var next=new HashMap<>(scenes);var deltas=new ArrayList<Delta>();
        for(var e:rows){
            var row=e.getAsJsonObject();String event=row.get("event").getAsString();
            if(!event.equals("scene-add")&&!event.equals("scene-remove")&&!event.equals("scene-raw-cells")&&!event.equals("scene-transform"))continue;
            SceneKey key=scene(row);
            switch(event){
                case "scene-add" -> {
                    if(next.size()>=512||next.containsKey(key))throw new IllegalArgumentException("Duplicate/overflow source scene");
                    next.put(key,new Scene(row.get("kind").getAsString(),Map.of(),null,null,false));
                    deltas.add(new Delta(key,event,List.of(),List.of(),null,null,null));
                }
                case "scene-remove" -> {
                    require(next,key,row);next.remove(key);
                    deltas.add(new Delta(key,event,List.of(),List.of(),null,null,null));
                }
                case "scene-raw-cells" -> {
                    Scene old=require(next,key,row);var raw=row.getAsJsonArray("cells");
                    if(raw.size()>16384)throw new IllegalArgumentException("Unadmitted source scene extent");
                    Map<Pos,JsonObject> cells=new HashMap<>();var changed=new ArrayList<JsonObject>();var removed=new ArrayList<Pos>();
                    for(var item:raw){
                        var c=item.getAsJsonObject();var at=pos(c);var state=c.get("state").getAsString();
                        if(state.isBlank()||state.length()>4096||cells.put(at,c.deepCopy())!=null)throw new IllegalArgumentException("Invalid/duplicate raw original cell");
                        var before=old.cells.get(at);if(!c.equals(before))changed.add(c.deepCopy());
                    }
                    for(var at:old.cells.keySet())if(!cells.containsKey(at))removed.add(at);
                    var header=row.deepCopy();header.remove("cells");
                    next.put(key,new Scene(old.kind,Map.copyOf(cells),header,old.transform,true));
                    deltas.add(new Delta(key,event,List.copyOf(changed),List.copyOf(removed),header,null,null));
                }
                case "scene-transform" -> {
                    Scene old=require(next,key,row);if(!old.hasSnapshot||!row.has("previous")||!row.has("current"))throw new IllegalArgumentException("Original source scene pose before raw cells");
                    next.put(key,new Scene(old.kind,old.cells,old.snapshotHeader,row.deepCopy(),true));
                    // Original previous/current bits and scene hierarchy are transported verbatim.
                    deltas.add(new Delta(key,event,List.of(),List.of(),old.snapshotHeader,old.transform,row.deepCopy()));
                }
            }
        }
        pending=new Plan(Map.copyOf(next),List.copyOf(deltas));return pending;
    }
    void commit(Plan p){if(p==null||p!=pending)throw new IllegalArgumentException("Wrong source scene plan");scenes=p.updated;pending=null;}
    void abort(Plan p){if(p==null||p!=pending)throw new IllegalArgumentException("Wrong source scene plan");pending=null;}
    int size(){return scenes.size();}
    /** Compiler consumes only the original sparse inputs, including exact raw pose and unknown fields. */
    static JsonArray toJson(Plan plan){
        var result=new JsonArray();for(var d:plan.changes){
            var j=new JsonObject();j.addProperty("dimension",d.scene.dimension);j.addProperty("sceneUUID",d.scene.sourceScene.toString());j.addProperty("event",d.event);
            var cells=new JsonArray();for(var c:d.changed)cells.add(c.deepCopy());j.add("changedRawCells",cells);
            var removed=new JsonArray();for(var at:d.removed){var a=new JsonArray();a.add(at.x);a.add(at.y);a.add(at.z);removed.add(a);}j.add("removedLocalCells",removed);
            if(d.sourceSnapshotHeader!=null)j.add("originalSnapshotHeader",d.sourceSnapshotHeader.deepCopy());
            if(d.previousTransform!=null)j.add("previousOriginalTransform",d.previousTransform.deepCopy());
            if(d.originalTransform!=null)j.add("originalTransform",d.originalTransform.deepCopy());result.add(j);
        }return result;
    }
}
