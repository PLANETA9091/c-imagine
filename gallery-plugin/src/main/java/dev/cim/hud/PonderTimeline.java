package dev.cim.hud;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Lossless state/geometry timeline for the Ponder provider, not a rendered image.
 * The native client is the authority for source scene state. Preserve every
 * section identity, block property, native serialized BE and overlay metadata,
 * including unsupported fields. Store changes by section/cell, then checkpoint
 * periodically for real forward/backward seeking without replaying the whole scene.
 */
public final class PonderTimeline {
    public record Position(int x,int y,int z){}
    public record Element(JsonObject data,Map<Position,JsonObject> blocks){
        public Element{data=data.deepCopy();blocks=freeze(blocks);}
        @Override public JsonObject data(){return data.deepCopy();}
        @Override public Map<Position,JsonObject> blocks(){return freeze(blocks);}
    }
    public record Frame(JsonObject metadata,Map<Integer,Element> elements){
        public Frame{metadata=metadata.deepCopy();elements=Map.copyOf(elements);}
        @Override public JsonObject metadata(){return metadata.deepCopy();}
        public int tick(){return metadata.get("tick").getAsInt();}
        public boolean complete(){return metadata.get("complete").getAsBoolean();}
    }
    private record ElementPatch(JsonObject data,Map<Position,JsonObject> changed,Set<Position> removed,boolean added){}
    private record Delta(JsonObject metadata,Map<Integer,ElementPatch> changed,Set<Integer> removed){}
    private static final int CHECKPOINT_INTERVAL=32;
    private static final int MAX_FRAMES=2400;
    private final List<Delta> deltas;
    private final TreeMap<Integer,Frame> checkpoints;
    private final int blockEdits;
    private final int naiveBlocks;

    private PonderTimeline(List<Frame> frames){
        if(frames.isEmpty()||frames.size()>MAX_FRAMES)throw new IllegalArgumentException("empty/out-of-range scene");
        List<Delta> d=new ArrayList<>(frames.size());TreeMap<Integer,Frame> c=new TreeMap<>();
        Frame prev=null;int edits=0,all=0;
        for(int i=0;i<frames.size();i++){
            Frame current=frames.get(i);
            if(i%CHECKPOINT_INTERVAL==0)c.put(i,current);
            Delta change=diff(prev,current);
            d.add(change);
            for(ElementPatch ep:change.changed.values())edits+=ep.changed.size()+ep.removed.size();
            for(Element e:current.elements.values())all+=e.blocks.size();
            prev=current;
        }
        deltas=List.copyOf(d);checkpoints=c;blockEdits=edits;naiveBlocks=all;
    }
    private static Map<Position,JsonObject> freeze(Map<Position,JsonObject> source){
        Map<Position,JsonObject> out=new LinkedHashMap<>();
        source.forEach((k,v)->out.put(k,v.deepCopy()));
        return Map.copyOf(out);
    }
    private static Frame parseFrame(JsonObject json){
        JsonObject meta=json.deepCopy();
        JsonArray elements=meta.remove("elements").getAsJsonArray();
        Map<Integer,Element> decoded=new LinkedHashMap<>();
        for(var value:elements){
            JsonObject data=value.getAsJsonObject().deepCopy();
            int id=data.get("id").getAsInt();
            Map<Position,JsonObject> blocks=new LinkedHashMap<>();
            if(data.has("blocks")){
                for(var b:data.remove("blocks").getAsJsonArray()){
                    JsonObject block=b.getAsJsonObject();
                    Position p=new Position(block.get("x").getAsInt(),block.get("y").getAsInt(),block.get("z").getAsInt());
                    if(blocks.putIfAbsent(p,block)!=null)throw new IllegalArgumentException("duplicate native cell");
                }
            }
            if(decoded.putIfAbsent(id,new Element(data,blocks))!=null)throw new IllegalArgumentException("duplicate section");
        }
        return new Frame(meta,decoded);
    }
    static List<Frame> sourceFrames(Path p)throws IOException{
        List<Frame> frames=new ArrayList<>();
        try(var stream=Files.lines(p)){
            for(String line:(Iterable<String>)stream::iterator){
                JsonObject json=JsonParser.parseString(line).getAsJsonObject();
                String type=json.get("type").getAsString();
                if(type.equals("failure"))throw new IOException("native capture contains failure: "+json);
                if(type.equals("frame")){
                    if(frames.size()>=MAX_FRAMES)throw new IOException("native capture exceeds frame bound");
                    frames.add(parseFrame(json));
                }
            }
        }
        return List.copyOf(frames);
    }
    public static PonderTimeline load(Path p)throws IOException{return new PonderTimeline(sourceFrames(p));}
    private static Delta diff(Frame before,Frame after){
        Map<Integer,Element> previous=before==null?Map.of():before.elements;
        Set<Integer> removed=new LinkedHashSet<>(previous.keySet());removed.removeAll(after.elements.keySet());
        Map<Integer,ElementPatch> changed=new LinkedHashMap<>();
        for(var entry:after.elements.entrySet()){
            int id=entry.getKey();Element next=entry.getValue();Element prior=previous.get(id);
            if(prior==null){
                changed.put(id,new ElementPatch(next.data,next.blocks,Set.of(),true));continue;
            }
            JsonObject header=prior.data.equals(next.data)?null:next.data;
            Map<Position,JsonObject> edits=new LinkedHashMap<>();
            next.blocks.forEach((pos,b)->{if(!b.equals(prior.blocks.get(pos)))edits.put(pos,b);});
            Set<Position> gone=new LinkedHashSet<>(prior.blocks.keySet());gone.removeAll(next.blocks.keySet());
            if(header!=null||!edits.isEmpty()||!gone.isEmpty())
                changed.put(id,new ElementPatch(header,Map.copyOf(edits),Set.copyOf(gone),false));
        }
        return new Delta(after.metadata,Map.copyOf(changed),Set.copyOf(removed));
    }
    private static Frame apply(Frame previous,Delta delta){
        Map<Integer,Element> elements=new LinkedHashMap<>(previous.elements);
        for(int id:delta.removed)if(elements.remove(id)==null)throw new IllegalStateException("unknown removed section");
        for(var edit:delta.changed.entrySet()){
            int id=edit.getKey();ElementPatch patch=edit.getValue();
            if(patch.added){
                if(elements.putIfAbsent(id,new Element(patch.data,patch.changed))!=null)
                    throw new IllegalStateException("duplicate added section");
            }else{
                Element before=elements.get(id);
                if(before==null)throw new IllegalStateException("unknown changed section");
                Map<Position,JsonObject> blocks=new LinkedHashMap<>(before.blocks);
                for(var pos:patch.removed)if(blocks.remove(pos)==null)throw new IllegalStateException("unknown removed cell");
                blocks.putAll(patch.changed);
                elements.put(id,new Element(patch.data==null?before.data:patch.data,blocks));
            }
        }
        return new Frame(delta.metadata,elements);
    }
    /** Source sample index, not assumed equal to elapsed story tick. */
    public Frame seek(int index){
        if(index<0||index>=deltas.size())throw new IndexOutOfBoundsException(index);
        var checkpoint=checkpoints.floorEntry(index);
        Frame current=checkpoint.getValue();
        for(int i=checkpoint.getKey()+1;i<=index;i++)current=apply(current,deltas.get(i));
        return current;
    }
    public int size(){return deltas.size();}
    /** Strict original data round-trip check, with both forward and reverse seeks. */
    public static void main(String[] args)throws Exception{
        List<Frame> source=sourceFrames(Path.of(args[0]));
        PonderTimeline timeline=new PonderTimeline(source);
        long validated=0;
        int complete=0;
        for(int i=0;i<source.size();i++){
            if(!source.get(i).equals(timeline.seek(i)))throw new AssertionError("forward mismatch "+i);
            if(!source.get(source.size()-1-i).equals(timeline.seek(source.size()-1-i)))throw new AssertionError("reverse mismatch "+i);
            if(source.get(i).complete())complete++;
            validated+=2;
        }
        System.out.printf("source snapshots=%d seek equality=%d native completeness flags=%d/%d cell observations=%d delta changed/removed cells=%d checkpoints=%d%n",
                source.size(),validated,complete,source.size(),timeline.naiveBlocks,timeline.blockEdits,timeline.checkpoints.size());
    }
}
