package dev.cim.f2v;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;

/** Private trial: bind a native full opaque target alias to actual original
 * source profile evidence. No block-name heuristic. Incomplete/old catalogs
 * fail closed, and native context/BE states are not claimed. */
final class NativeOcclusionCatalog {
    private record Profile(boolean canOcclude,boolean solidRender,boolean fullOcclusion,
                           boolean collisionFull,boolean selectionFull,float shade,
                           boolean shapeForLight,boolean viewBlocking,int lightBlock) {
        boolean opaque(){return canOcclude&&solidRender&&fullOcclusion&&collisionFull&&selectionFull&&viewBlocking&&lightBlock==15&&Math.abs(shade-.2f)<1e-6&&!shapeForLight;}
    }
    private final Set<String> certified;
    private final int sourceStates,targetStates;
    private NativeOcclusionCatalog(Set<String> certified,int sourceStates,int targetStates){this.certified=Set.copyOf(certified);this.sourceStates=sourceStates;this.targetStates=targetStates;}
    boolean exactSourceState(String name){return certified.contains(name);}
    int size(){return certified.size();}
    int sourceStates(){return sourceStates;}
    int targetStates(){return targetStates;}
    private static boolean flag(JsonObject j,String k){return j.has(k)&&j.get(k).isJsonPrimitive()&&j.get(k).getAsJsonPrimitive().isBoolean()&&j.get(k).getAsBoolean();}
    private static boolean negativeFlag(JsonObject j,String k){return j.has(k)&&j.get(k).isJsonPrimitive()&&j.get(k).getAsJsonPrimitive().isBoolean()&&!j.get(k).getAsBoolean();}
    private static String text(JsonObject j,String k){return j.has(k)&&j.get(k).isJsonPrimitive()&&j.get(k).getAsJsonPrimitive().isString()?j.get(k).getAsString():"";}
    private static int integer(JsonObject j,String k){return j.has(k)&&j.get(k).isJsonPrimitive()&&j.get(k).getAsJsonPrimitive().isNumber()?j.get(k).getAsInt():-1;}
    private static Profile profile(JsonObject outer,JsonObject p,String lightKey){
        if(!"static-neutral-context".equals(text(p,"status"))||!negativeFlag(p,"dynamicShape")||!negativeFlag(p,"shapeForLight")||!p.has("shade"))return null;
        return new Profile(flag(outer,"canOcclude"),flag(p,"solidRender"),flag(p,"fullOcclusion"),flag(p,"collisionFull"),flag(p,"selectionFull"),p.get("shade").getAsFloat(),flag(p,"shapeForLight"),flag(p,"viewBlocking"),integer(p,lightKey));
    }
    /** Source current native field is a second independent gate, not inferred
     * from the static registry. Caller must prove exact marker/physical block
     * and current revision before passing the observed field sample. */
    boolean certify(String sourceState,boolean originalMarkerMatches,boolean physicalBarrier,boolean sourceFieldOccludes){
        return originalMarkerMatches&&physicalBarrier&&sourceFieldOccludes&&exactSourceState(sourceState);
    }
    static NativeOcclusionCatalog read(Path source,Path target,String alias,String escape)throws IOException{
        var targetResult=scan(target,false,alias,escape,null);
        if(targetResult.alias==null||targetResult.escape==null||!targetResult.alias.opaque()||!targetResult.alias.equals(targetResult.escape))
            throw new IOException("native target alias/escape profile not fully certified");
        var sourceResult=scan(source,true,alias,escape,targetResult.alias);
        return new NativeOcclusionCatalog(sourceResult.certified,sourceResult.states,targetResult.states);
    }
    private record Result(int states,Set<String> certified,Profile alias,Profile escape){}
    private static Result scan(Path path,boolean source,String alias,String escape,Profile target)throws IOException{
        var seen=new HashSet<String>();var accepted=new HashSet<String>();
        Profile aliasProfile=null,escapeProfile=null;int count=0;boolean complete=false;
        try(var in=Files.newBufferedReader(path)){
            for(String line;(line=in.readLine())!=null;){
                if(complete)throw new IOException("trailing native profile data");
                var row=JsonParser.parseString(line).getAsJsonObject();
                if(flag(row,"completeRegistry")){
                    if(integer(row,"states")!=count||integer(row,"gaps")!=0||count<=0)throw new IOException("incomplete native registry");
                    complete=true;continue;
                }
                String state=text(row,"state");if(state.isEmpty()||!seen.add(state))throw new IOException("invalid duplicate native state");
                if(++count>250000)throw new IOException("native registry capacity");
                if(source){
                    if(!negativeFlag(row,"blockEntity")||!negativeFlag(row,"dynamicEmission")||!"static-source-state".equals(text(row,"status"))||!row.has("occlusionProfile"))continue;
                    var p=profile(row,row.getAsJsonObject("occlusionProfile"),"lightBlock");
                    if(p!=null&&p.opaque()&&p.equals(target))accepted.add(state);
                }else if(state.equals(alias)||state.equals(escape)){
                    var p=profile(row,row,"lightDampening");
                    if(integer(row,"emission")!=0)p=null;
                    if(state.equals(alias))aliasProfile=p;else escapeProfile=p;
                }
            }
        }catch(RuntimeException malformed){throw new IOException("invalid native registry profile",malformed);}
        if(!complete)throw new IOException("missing complete native registry receipt");
        return new Result(count,accepted,aliasProfile,escapeProfile);
    }
}
