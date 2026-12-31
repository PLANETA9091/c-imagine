package dev.cim.f2v;

import com.google.gson.*;
import java.util.*;

/** Raw source primitive field subscriptions across exact complete original
 * ticks. The stock client program consumes these bits; server never computes
 * original model transforms or final render output. */
final class NativeBehaviorRenderFieldIndex {
    record Key(String dimension,String scene,String subscription){}
    record Local(int x,int y,int z){}
    record Value(String alias,String descriptor,String rawBits){}
    record State(String capability,Local local,int rawState,long sequence,long geometry,long tick,Map<String,Value> values){}
    record Delta(Key key,State state,List<Value> changed,boolean retired){}
    record Plan(Map<Key,State> updated,List<Delta> changes){}
    private Map<Key,State> entries=Map.of();
    private Plan pending;
    Plan prepare(JsonArray events,JsonObject commit,NativeBehaviorSourceRegistry registry,NativeBehaviorRenderFieldCatalog catalog,long tick){
        if(pending!=null)throw new IllegalStateException("Native source dynamic field plan pending");
        var next=new HashMap<>(entries);var removed=new HashMap<Key,State>();var changes=new ArrayList<Delta>();
        for(var item:events){
            var row=item.getAsJsonObject();String event=row.get("event").getAsString();
            if("scene-remove".equals(event)){
                String dimension=row.get("dimension").getAsString(),scene=row.get("sceneUUID").getAsString();
                for(var entry:List.copyOf(next.entrySet())){
                    Key k=entry.getKey();if(k.dimension.equals(dimension)&&k.scene.equals(scene)){
                        State s=next.remove(k);removed.put(k,s);changes.add(new Delta(k,s,List.of(),true));
                    }
                }
            }else if("scene-render-fields-retire".equals(event)){
                var key=key(row);State old=next.remove(key);boolean already=old==null;if(already)old=removed.remove(key);
                if(old==null||!"cim.native-scene-render-fields-retire.v1".equals(row.get("schema").getAsString())
                    ||row.get("priorFieldSequence").getAsLong()!=old.sequence||row.get("fieldSequence").getAsLong()!=old.sequence
                    ||row.get("sourceServerTick").getAsLong()!=tick)throw new IllegalArgumentException("Invalid original dynamic field retirement");
                if(!already)changes.add(new Delta(key,old,List.of(),true));
            }else if("scene-render-fields".equals(event)){
                if(catalog==null||registry==null)throw new IllegalArgumentException("Unverified original native render field capability");
                registry.scope().check(row);var key=key(row);var old=next.get(key);
                if(!"cim.native-scene-render-fields.v1".equals(row.get("schema").getAsString())||!catalog.sha256().equals(row.get("renderFieldCatalogSHA256").getAsString())
                    ||row.get("sourceServerTick").getAsLong()!=tick)throw new IllegalArgumentException("Source dynamic field scope/tick mismatch");
                var cap=catalog.capability(row.get("capabilityKey").getAsString());
                if(!cap.nativeBlockEntityType().equals(row.get("nativeBlockEntityType").getAsString())||!cap.runtimeClass().equals(row.get("runtimeClass").getAsString())
                    ||!cap.runtimeClassSHA256().equals(row.get("runtimeClassSHA256").getAsString())||!cap.originalProgramClass().equals(row.get("originalProgramClass").getAsString())
                    ||!cap.originalProgramSHA256().equals(row.get("originalProgramSHA256").getAsString()))
                    throw new IllegalArgumentException("Source original field/program class identity mismatch");
                var p=row.getAsJsonArray("local");if(p.size()!=3)throw new IllegalArgumentException("Original render local coordinate");
                var local=new Local(p.get(0).getAsInt(),p.get(1).getAsInt(),p.get(2).getAsInt());
                long prior=row.get("priorFieldSequence").getAsLong(),seq=row.get("fieldSequence").getAsLong(),geometry=row.get("sourceSceneRevision").getAsLong();
                boolean full=row.get("fullSnapshot").getAsBoolean();int rawState=row.get("rawStateId").getAsInt();
                if(!registry.canonical(rawState).equals(row.get("state").getAsString())||prior<0||seq<=prior||geometry<0
                    ||old==null&&(!full||prior!=0)||old!=null&&(prior!=old.sequence||geometry<old.geometry||!local.equals(old.local)||!cap.key().equals(old.capability))
                    ||old==null&&next.size()>=256)throw new IllegalArgumentException("Unverified source dynamic field lifetime/revision");
                var values=row.getAsJsonArray("values");
                if(row.get("fieldCount").getAsInt()!=cap.fields().size()||values.size()>cap.fields().size()||full&&values.size()!=cap.fields().size())
                    throw new IllegalArgumentException("Incomplete original render field snapshot");
                var raw=new HashMap<String,Value>();if(old!=null)raw.putAll(old.values);
                var seen=new HashSet<String>();var changed=new ArrayList<Value>();
                for(var v:values){
                    var val=v.getAsJsonObject();String alias=val.get("alias").getAsString(),desc=val.get("descriptor").getAsString(),bits=val.get("rawBits").getAsString();
                    var f=cap.fields().get(alias);if(f==null||!desc.equals(f.descriptor())||!seen.add(alias))throw new IllegalArgumentException("Unadmitted original primitive source field");
                    NativeBehaviorRenderFieldCatalog.validateBits(desc,bits);
                    var cell=new Value(alias,desc,bits);if(!cell.equals(raw.put(alias,cell)))changed.add(cell);
                }
                var state=new State(cap.key(),local,rawState,seq,geometry,tick,Map.copyOf(raw));next.put(key,state);changes.add(new Delta(key,state,List.copyOf(changed),false));
            }
        }
        var watermarks=commit.has("renderFields")?commit.getAsJsonArray("renderFields"):new JsonArray();
        Map<String,Key> byId=new HashMap<>();for(Key k:next.keySet())if(byId.put(k.subscription,k)!=null)throw new IllegalArgumentException("Duplicate scoped dynamic subscription");
        Set<Key> certified=new HashSet<>();
        for(var item:watermarks){
            var w=item.getAsJsonObject();Key k=byId.get(w.get("fieldSubscriptionKey").getAsString());
            if(k==null||!certified.add(k))throw new IllegalArgumentException("Unknown source field watermark");
            State s=next.get(k);
            if(w.get("fieldSequence").getAsLong()!=s.sequence||w.get("sourceSceneRevision").getAsLong()!=s.geometry||w.get("validatedAtSourceServerTick").getAsLong()!=tick)
                throw new IllegalArgumentException("Wrong original field watermark tick");
            if(s.tick!=tick)next.put(k,new State(s.capability,s.local,s.rawState,s.sequence,s.geometry,tick,s.values));
        }
        if(certified.size()!=next.size())throw new IllegalArgumentException("Original dynamic field watermark missing");
        pending=new Plan(Map.copyOf(next),List.copyOf(changes));return pending;
    }
    private static Key key(JsonObject row){String sub=row.get("fieldSubscriptionKey").getAsString();UUID.fromString(sub);return new Key(row.get("dimension").getAsString(),row.get("sceneUUID").getAsString(),sub);}
    static JsonArray toJson(Plan plan){
        var out=new JsonArray();for(var d:plan.changes){
            var row=new JsonObject();row.addProperty("dimension",d.key.dimension);row.addProperty("sceneUUID",d.key.scene);row.addProperty("fieldSubscriptionKey",d.key.subscription);
            row.addProperty("capabilityKey",d.state.capability);row.addProperty("rawStateId",d.state.rawState);
            var p=new JsonArray();p.add(d.state.local.x);p.add(d.state.local.y);p.add(d.state.local.z);row.add("local",p);
            row.addProperty("fieldSequence",d.state.sequence);row.addProperty("sourceSceneRevision",d.state.geometry);row.addProperty("sourceServerTick",d.state.tick);row.addProperty("retired",d.retired);
            var cells=new JsonArray();for(var v:d.changed){var q=new JsonObject();q.addProperty("alias",v.alias);q.addProperty("descriptor",v.descriptor);q.addProperty("rawBits",v.rawBits);cells.add(q);}row.add("changedRawFields",cells);
            // Complete tuple is reconstructed locally from previously admitted source bits;
            // it is not additional source network traffic or a computed render output.
            if(!d.retired){var tuple=new JsonArray();for(var v:new TreeMap<>(d.state.values).values()){
                var q=new JsonObject();q.addProperty("alias",v.alias);q.addProperty("descriptor",v.descriptor);q.addProperty("rawBits",v.rawBits);tuple.add(q);
            }row.add("rawFieldTuple",tuple);}out.add(row);
        }return out;
    }
    /** Query reconstructed validated current source tuple by source-issued
     * subscription inside the pending complete tick. No extra source traffic. */
    JsonObject tuple(Plan p,String subscription){
        if(p==null||p!=pending)throw new IllegalArgumentException("No complete native dynamic field plan");
        for(var e:p.updated.entrySet())if(e.getKey().subscription.equals(subscription)){
            var row=toJson(new Plan(Map.of(),List.of(new Delta(e.getKey(),e.getValue(),List.of(),false)))).get(0).getAsJsonObject();
            return row;
        }
        throw new IllegalArgumentException("Unknown source field subscription in current complete tick");
    }
    void applied(Plan p){if(p==null||p!=pending)throw new IllegalArgumentException("Wrong original dynamic field plan");entries=p.updated;pending=null;}
    void abort(Plan p){if(p==null||p!=pending)throw new IllegalArgumentException("Wrong original dynamic field plan");pending=null;}
}
