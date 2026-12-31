import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
/** Generic typed dependency/escape recording for actual source renderer phases.
 * No source-specific renderer rules. Geometry and lighting phase are explicit;
 * a light/biome read in model-data/quads MUST remain a geometry dependency.
 * A trace is not proof of total function behavior for unobserved inputs.
 */
public final class ContextDependencyTrace {
 public enum Phase {
    MODEL_DATA(true), RENDER_TYPES(true), MODEL_QUADS(true), MODEL_AMBIENT(true), PARTICLE_OR_SPRITE(true),
    WORLD_LIGHT(false), TINT_ONLY(false), FINAL_VERTEX_SUBMISSION(false), UNKNOWN(true);
    public final boolean geometry;Phase(boolean g){geometry=g;}
 }
 public record Cell(int x,int y,int z){}
 public record SourceIdentity(String generation,String sourceBuild,String worldScene,String lifetime,long revision,long sourceTick,String nativeState,String modelType,long seed,Cell origin) {
    public SourceIdentity{Objects.requireNonNull(generation);Objects.requireNonNull(sourceBuild);Objects.requireNonNull(worldScene);Objects.requireNonNull(lifetime);Objects.requireNonNull(nativeState);Objects.requireNonNull(modelType);Objects.requireNonNull(origin);}
 }
 public record Event(long sequence,Phase phase,String operation,Cell relativeCell,String argument,String typedValue,boolean opaque){}
 public record Receipt(SourceIdentity identity,List<Event> orderedEvents,Map<String,String> geometryFacts,boolean certifiedCapture,List<String> refusalReasons,String exactTraceSha256,String exactDependencySha256){}
 private final SourceIdentity identity;
 private final ArrayList<Event> events=new ArrayList<>();
 private final ArrayDeque<Frame> frames=new ArrayDeque<>();
 private final EnumSet<Phase> completed=EnumSet.noneOf(Phase.class);
 private final ArrayList<String> failures=new ArrayList<>();
 private record Frame(Phase phase,long serial){}
 private long seq;
 private boolean ended;
 private final int budget;
 public ContextDependencyTrace(SourceIdentity id,int budget){identity=Objects.requireNonNull(id);if(budget<1||budget>1000000)throw new IllegalArgumentException();this.budget=budget;}
 public final class Scope implements AutoCloseable {
    private final Frame f;private boolean finished;
    private Scope(Frame value){f=value;}
    public void complete(){if(finished||frames.peek()!=f)throw new IllegalStateException("phase scope mismatch");completed.add(f.phase);close();}
    @Override public void close(){if(finished)return;if(frames.peek()!=f)throw new IllegalStateException("phase scope LIFO mismatch");frames.pop();finished=true;}
 }
 public Scope enter(Phase phase){if(ended)throw new IllegalStateException("sealed trace");Frame f=new Frame(phase,++seq);frames.push(f);return new Scope(f);}
 private void emit(String op,Cell pos,String argument,String value,boolean opaque){
    if(ended)throw new IllegalStateException("sealed trace");
    if(events.size()>=budget){if(!failures.contains("query budget exceeded"))failures.add("query budget exceeded");return;}
    Phase phase=frames.isEmpty()?Phase.UNKNOWN:frames.peek().phase;
    Cell rp=pos==null?null:new Cell(Math.subtractExact(pos.x,identity.origin.x),Math.subtractExact(pos.y,identity.origin.y),Math.subtractExact(pos.z,identity.origin.z));
    events.add(new Event(++seq,phase,op,rp,argument,value,opaque));
    if(phase==Phase.UNKNOWN&&!failures.contains("unscoped native read"))failures.add("unscoped native read");
 }
 public void intValue(String op,Cell p,String arg,int v){emit(op,p,arg,"i:"+v,false);}
 public void longValue(String op,Cell p,String arg,long v){emit(op,p,arg,"l:"+v,false);}
 public void boolValue(String op,Cell p,String arg,boolean v){emit(op,p,arg,v?"b:1":"b:0",false);}
 public void floatValue(String op,Cell p,String arg,float v){if(!Float.isFinite(v)){opaque(op,p,arg,"nonfinite float");return;}emit(op,p,arg,"f32:"+Integer.toUnsignedString(Float.floatToRawIntBits(v)),false);}
 public void doubleValue(String op,Cell p,String arg,double v){if(!Double.isFinite(v)){opaque(op,p,arg,"nonfinite double");return;}emit(op,p,arg,"f64:"+Long.toUnsignedString(Double.doubleToRawLongBits(v)),false);}
 public void textValue(String op,Cell p,String arg,String v){if(v==null||v.length()>4096){opaque(op,p,arg,"missing/unbounded source identifier");return;}emit(op,p,arg,"s:"+v,false);}
 public void opaque(String op,Cell p,String arg,String boundary){emit(op,p,arg,"opaque:"+boundary,true);}
 public void refuse(String why){failures.add(why);}
 private static String esc(String s){return s==null?"-":s.length()+":"+s;}
 private static String cell(Cell c){return c==null?"global":c.x+","+c.y+","+c.z;}
 private static String key(Event e){return esc(e.operation)+"/"+cell(e.relativeCell)+"/"+esc(e.argument);}
 private static String sha(String x){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(x.getBytes(StandardCharsets.UTF_8)));}catch(Exception e){throw new IllegalStateException(e);}}
 public Receipt seal(boolean nativePhasesCompleted,Set<Phase> required){
    if(ended)throw new IllegalStateException("sealed trace");ended=true;
    if(!frames.isEmpty())failures.add("unterminated phase");
    if(!nativePhasesCompleted)failures.add("source capture did not complete");
    if(!completed.containsAll(required))failures.add("missing actual native capture phase");
    var facts=new TreeMap<String,String>();var ordered=new StringBuilder();var dep=new StringBuilder();
    // Exact source build/world-scene/epoch and seed bind this *receipt*. A
    // separate proven rule determines what identities can be normalized and
    // whether relative origin-independent inputs may be reused elsewhere.
    String id=esc(identity.generation)+esc(identity.sourceBuild)+esc(identity.worldScene)+esc(identity.lifetime)+identity.revision+"/"+identity.sourceTick+"/"+esc(identity.nativeState)+esc(identity.modelType)+identity.seed+"/"+cell(identity.origin);
    ordered.append(id).append("\n");dep.append(id).append("\n");
    for(Event e:events){
       String k=key(e);ordered.append(e.sequence).append('/').append(e.phase).append('/').append(k).append('/').append(esc(e.typedValue)).append('/').append(e.opaque).append('\n');
       if(!e.phase.geometry)continue;
       if(e.opaque){failures.add("opaque geometry operation "+e.operation+" at "+cell(e.relativeCell));continue;}
       String old=facts.putIfAbsent(k,e.typedValue);if(old!=null&&!old.equals(e.typedValue))failures.add("nonstationary geometry input "+k);
    }
    for(var e:facts.entrySet())dep.append(esc(e.getKey())).append(esc(e.getValue())).append('\n');
    return new Receipt(identity,List.copyOf(events),Collections.unmodifiableMap(facts),failures.isEmpty(),List.copyOf(new LinkedHashSet<>(failures)),sha(ordered.toString()),sha(dep.toString()));
 }
}
