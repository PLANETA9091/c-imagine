package dev.cim.f2v;

import com.google.gson.*;
import java.util.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.function.Function;

/** Full independently verified canonical/raw native source registry, built on
 * a background worker from authenticated, bounded pages before runtime binding.
 * Never reinterpret a new modded state with an old registry generation. */
public final class NativeBehaviorSourceRegistry {
    private static final int MAX_STATES=2_000_000, MAX_KEYS=200_000,PAGE=2048;
    private static final String SCHEMA="cim.native-source-registry-page.v1";
    private final NativeBehaviorIngress.Scope scope;
    private final Map<String,Integer> ids;
    private final Map<Integer,String> canonical;
    private NativeBehaviorSourceRegistry(NativeBehaviorIngress.Scope scope,Map<String,Integer> ids,Map<Integer,String> canonical){
        this.scope=scope;this.ids=Map.copyOf(ids);this.canonical=Map.copyOf(canonical);
    }
    public int count(){return ids.size();}
    public int id(String state){Integer id=ids.get(state);if(id==null)throw new IllegalArgumentException("Unregistered original state");return id;}
    public String canonical(int id){String state=canonical.get(id);if(state==null)throw new IllegalArgumentException("Unregistered original raw state ID");return state;}
    NativeBehaviorIngress.Scope scope(){return scope;}
    public static NativeBehaviorSourceRegistry load(String world,String lifetime,String registry,String resource,Function<String,String> source){
        var scope=new NativeBehaviorIngress.Scope(UUID.fromString(world),lifetime,registry,resource);
        Map<String,Integer> byName=new HashMap<>();Map<Integer,String> byId=new HashMap<>();
        List<String> keys=new ArrayList<>();int offset=0,total=-1,itemCount=-1,entityCount=-1;
        String previous=null;
        do{
            String raw=source.apply("registry-page\t"+registry+"\t"+offset+"\t"+PAGE);
            if(raw==null||raw.length()>8*1024*1024)throw new IllegalArgumentException("Native registry page extent");
            JsonObject p=JsonParser.parseString(raw).getAsJsonObject();scope.check(p);
            if(!SCHEMA.equals(p.get("schema").getAsString())||p.get("offset").getAsInt()!=offset)throw new IllegalArgumentException("Unexpected source registry page");
            int n=p.get("stateCount").getAsInt(),i=p.get("itemCount").getAsInt(),e=p.get("entityTypeCount").getAsInt();
            if(n<1||n>MAX_STATES||i<1||i>MAX_KEYS||e<1||e>MAX_KEYS)throw new IllegalArgumentException("Native registry extent");
            if(offset==0){total=n;itemCount=i;entityCount=e;appendKeys(keys,p.getAsJsonArray("itemKeys"),"item",i);appendKeys(keys,p.getAsJsonArray("entityTypeKeys"),"entity",e);}
            if(total!=n||itemCount!=i||entityCount!=e)throw new IllegalArgumentException("Source registry changed while paging");
            JsonArray rows=p.getAsJsonArray("states");if(rows.size()!=Math.min(PAGE,total-offset))throw new IllegalArgumentException("Incomplete native registry page");
            for(var item:rows){
                JsonObject row=item.getAsJsonObject();String state=row.get("canonical").getAsString();int id=row.get("rawStateId").getAsInt();
                if(id<0||state.isBlank()||state.length()>4096||state.indexOf('\t')>=0||state.indexOf('\n')>=0||state.indexOf('\r')>=0
                    ||(previous!=null&&previous.compareTo(state)>=0)||byName.put(state,id)!=null||byId.put(id,state)!=null)
                    throw new IllegalArgumentException("Duplicate/malformed native registry state");
                previous=state;
            }
            offset+=rows.size();
        }while(offset<total);
        var lines=new ArrayList<String>(byName.size());for(var row:byName.entrySet())lines.add(row.getValue()+"\t"+row.getKey());
        Collections.sort(lines);Collections.sort(keys);
        try{
            MessageDigest d=MessageDigest.getInstance("SHA-256");
            for(var line:lines)d.update(("state\t"+line+"\n").getBytes(StandardCharsets.UTF_8));
            for(var line:keys)d.update((line+"\n").getBytes(StandardCharsets.UTF_8));
            if(!registry.equals(HexFormat.of().formatHex(d.digest())))throw new IllegalArgumentException("Original source registry independent digest mismatch");
        }catch(NoSuchAlgorithmException impossible){throw new IllegalStateException(impossible);}
        return new NativeBehaviorSourceRegistry(scope,byName,byId);
    }
    private static void appendKeys(List<String> into,JsonArray rows,String kind,int count){
        if(rows.size()!=count)throw new IllegalArgumentException("Native registry key count");
        String prev=null;for(var item:rows){String key=item.getAsString();if(!key.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")||(prev!=null&&prev.compareTo(key)>=0))throw new IllegalArgumentException("Invalid or duplicate registered original key");into.add(kind+"\t"+key);prev=key;}
    }
    void validate(JsonObject row){
        String event=row.get("event").getAsString();
        if(event.equals("native-block-commit")){check(row,"state","rawStateId");check(row,"oldState","oldRawStateId");}
        if(event.equals("scene-raw-cells"))for(var c:row.getAsJsonArray("cells"))check(c.getAsJsonObject(),"state","rawStateId");
    }
    private void check(JsonObject row,String stateKey,String idKey){
        if(!row.has(stateKey)||!row.has(idKey)||id(row.get(stateKey).getAsString())!=row.get(idKey).getAsInt())
            throw new IllegalArgumentException("Original raw state does not match certified source registry");
    }
}
