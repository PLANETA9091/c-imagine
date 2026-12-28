package dev.cim.f2v;

import com.google.gson.*;
import java.util.*;
import java.nio.file.*;

/** Candidate-only native model read-signature index. Exact original observed
 * source states and visible mesh identities, not a generic state-only fallback.
 * No production access until seed/dynamic data/placement coverage is proven. */
final class NativeContextLookIndex {
    record Offset(int x,int y,int z) {}
    record Look(String model, String sourceClass, int faces) {}
    record Candidate(String state,String dimension,Map<Offset,String> reads,Look look) {}
    interface SourceStateReader { String at(Offset offset); }
    enum Status { EXACT_OBSERVED_CANDIDATE, UNSUPPORTED_CONTEXT, AMBIGUOUS_CONTEXT }
    record Resolution(Status status,Look look) {
        // This artifact is deliberately not yet a production placement certificate.
        boolean servingAllowed(){return false;}
    }
    private final Map<String,List<Candidate>> states;
    private NativeContextLookIndex(Map<String,List<Candidate>> rows){states=Map.copyOf(rows);}
    static String normalize(String text){
        if(text==null||text.isBlank())return null;
        int bracket=text.indexOf('[');
        if(bracket<0)return text;
        var props=BlockLooks.stateProps(text);
        if(props.isEmpty())return text.substring(0,bracket);
        StringJoiner joined=new StringJoiner(",",text.substring(0,bracket)+"[","]");
        new TreeMap<>(props).forEach((k,v)->joined.add(k+"="+v));
        return joined.toString();
    }
    static NativeContextLookIndex load(Path contextReport,Path packReport)throws Exception{
        var contexts=JsonParser.parseString(Files.readString(contextReport)).getAsJsonObject().getAsJsonArray("contexts");
        var models=JsonParser.parseString(Files.readString(packReport)).getAsJsonObject().getAsJsonObject("models");
        Map<String,List<Candidate>> rows=new HashMap<>();
        for(var element:contexts){
            JsonObject row=element.getAsJsonObject();
            // The original source probe explicitly distinguishes BE, fluid,
            // tint, empty geometry and missing native cull evidence as gaps.
            if(!row.getAsJsonArray("gaps").isEmpty()||row.get("opaqueReads").getAsLong()!=0||
                row.get("visibleMesh").isJsonNull()||row.get("sourceModelClass").isJsonNull())continue;
            JsonArray trials=row.getAsJsonArray("alternativeSeedTrials");
            if(trials==null||trials.size()<3)continue;
            Set<Long> seeds=new HashSet<>();boolean stable=true;
            seeds.add(row.get("seed").getAsLong());
            for(var trial:trials){
                var t=trial.getAsJsonObject();
                stable&=t.get("matchesObserved").getAsBoolean()&&seeds.add(t.get("seed").getAsLong());
            }
            if(!stable)continue;
            // Alternative seeds are observed samples, not universal proof.
            String mesh=row.get("visibleMesh").getAsString();
            if(!mesh.matches("[0-9a-f]{64}"))throw new IllegalArgumentException("bad original mesh hash");
            JsonObject model=models.getAsJsonObject(mesh);
            if(model==null||model.get("elements").getAsInt()!=row.get("visibleFaces").getAsInt()||
                    model.get("modelScale").getAsDouble()!=1.0)throw new IllegalArgumentException("missing exact candidate model");
            Map<Offset,String> reads=new HashMap<>();
            for(var read:row.getAsJsonArray("directBlockReads")){
                JsonArray pair=read.getAsJsonArray(),xyz=pair.get(0).getAsJsonArray();
                Offset offset=new Offset(xyz.get(0).getAsInt(),xyz.get(1).getAsInt(),xyz.get(2).getAsInt());
                if(Math.abs(offset.x)>1||Math.abs(offset.y)>1||Math.abs(offset.z)>1)
                    throw new IllegalArgumentException("unrecorded context range");
                String value=normalize(pair.get(1).getAsString());
                String previous=reads.putIfAbsent(offset,value);
                if(previous!=null&&!previous.equals(value))throw new IllegalArgumentException("inconsistent source state");
            }
            String state=normalize(row.get("state").getAsString());
            if(!state.equals(reads.get(new Offset(0,0,0))))continue;
            String dimension=row.get("dimension").getAsString();
            var candidate=new Candidate(state,dimension,Map.copyOf(reads),new Look(model.get("itemModel").getAsString(),
                    row.get("sourceModelClass").getAsString(),row.get("visibleFaces").getAsInt()));
            var candidates=rows.computeIfAbsent(state,k->new ArrayList<>());
            if(!candidates.contains(candidate))candidates.add(candidate);
        }
        rows.replaceAll((k,v)->List.copyOf(v));
        return new NativeContextLookIndex(rows);
    }
    static String family(String state){
        String normalized=normalize(state);
        if(normalized==null)return null;
        int bracket=normalized.indexOf('[');
        return bracket<0?normalized:normalized.substring(0,bracket);
    }
    boolean hasFamily(String family){
        return family!=null&&states.keySet().stream().anyMatch(s->family.equals(family(s)));
    }
    Set<Offset> observedReadOffsets(){
        Set<Offset> result=new HashSet<>();
        for(var candidates:states.values())for(var c:candidates)result.addAll(c.reads.keySet());
        result.add(new Offset(0,0,0));
        return Set.copyOf(result);
    }

    /** For isolated testing only. Match all actual state reads, refuse unknown
     * neighbors and ambiguity; never silently use a generic model. */
    Resolution resolveTrial(String state,String dimension,SourceStateReader reader){
        Look chosen=null;
        String normalized=normalize(state);
        if(normalized==null)return new Resolution(Status.UNSUPPORTED_CONTEXT,null);
        for(var c:states.getOrDefault(normalized,List.of())){
            if(!c.dimension.equals(dimension))continue;
            boolean found=true;
            for(var read:c.reads.entrySet()){
                if(!Objects.equals(read.getValue(),normalize(reader.at(read.getKey())))){
                    found=false;break;
                }
            }
            if(!found)continue;
            if(chosen!=null&&!chosen.equals(c.look))return new Resolution(Status.AMBIGUOUS_CONTEXT,null);
            chosen=c.look;
        }
        return chosen==null?new Resolution(Status.UNSUPPORTED_CONTEXT,null):
                new Resolution(Status.EXACT_OBSERVED_CANDIDATE,chosen);
    }
}
