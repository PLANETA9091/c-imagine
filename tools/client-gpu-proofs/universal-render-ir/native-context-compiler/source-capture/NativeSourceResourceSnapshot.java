package dev.cim.nativelightingfixture;
import com.google.gson.*;
import java.util.*;
import java.lang.reflect.*;
import java.lang.invoke.MethodType;
import java.nio.file.*;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.registries.BuiltInRegistries;
/**
 * Source-generation resource graph capture driven only by admitted contextual
 * program query signatures. No mod names and no arbitrary foreign callback
 * invocation. IdentityMap membership/content is raw original resource data;
 * source callback predicates remain opaque until separately source-certified.
 * It does not declare any field immutable merely from one observation.
 */
public final class NativeSourceResourceSnapshot {
 static final int CAP=2048,MAX_MAP=16384;
 record Query(String kind,String owner,String name,String descriptor){}
 record Program(String owner,String method,String descriptor,String sourceClassSha256,List<Query> queries){}
 final List<Program> programs=new ArrayList<>();final Set<String> programOwners=new HashSet<>();
 final IdentityHashMap<Object,String> identity=new IdentityHashMap<>();final ArrayDeque<Object> queue=new ArrayDeque<>();
 final Map<String,Object> objects=new TreeMap<>(),statics=new TreeMap<>(),dispatch=new TreeMap<>();
 final Set<String> attemptedStatic=new HashSet<>(),attemptedDispatch=new HashSet<>();final List<String> refusals=new ArrayList<>();
 final String generation;final ClassLoader sourceLoader;
 NativeSourceResourceSnapshot(Path plan,String generation,ClassLoader sourceLoader)throws Exception{
    this.generation=generation;this.sourceLoader=sourceLoader;
    var a=JsonParser.parseString(Files.readString(plan)).getAsJsonArray();
    for(var el:a){var o=el.getAsJsonObject();var qs=new ArrayList<Query>();for(var v:o.getAsJsonArray("queries")){var q=v.getAsJsonObject();qs.add(new Query(q.get("kind").getAsString(),q.get("owner").getAsString(),q.get("name").getAsString(),q.get("descriptor").getAsString()));}String owner=o.get("owner").getAsString();programs.add(new Program(owner,o.get("method").getAsString(),o.get("descriptor").getAsString(),o.get("sourceClassSha256").getAsString(),List.copyOf(qs)));programOwners.add(owner.replace('/','.'));}
 }
 static List<Class<?>> hierarchy(Class<?> root){
    var seen=new LinkedHashSet<Class<?>>();var q=new ArrayDeque<Class<?>>();q.add(root);
    while(!q.isEmpty()){Class<?> c=q.remove();if(!seen.add(c))continue;if(c.getSuperclass()!=null)q.add(c.getSuperclass());q.addAll(Arrays.asList(c.getInterfaces()));}
    return new ArrayList<>(seen);
 }
 static Class<?> ownerOn(Class<?> root,String owner){for(Class<?> c:hierarchy(root))if(c.getName().equals(owner.replace('/','.')))return c;return null;}
 static String descriptor(Class<?> c){return c.descriptorString();}
 static Map<String,Object> type(Class<?> c){var r=new LinkedHashMap<String,Object>();r.put("runtimeClass",c.getName());r.put("sourceClassResourceSha256",RuntimeModelIdentity.hash(c));r.put("hierarchy",hierarchy(c).stream().map(Class::getName).toList());r.put("hidden",c.isHidden());
    if(c.isHidden()){Class<?> nest=c.getNestHost();r.put("nestHost",nest.getName());r.put("nestHostSourceClassResourceSha256",RuntimeModelIdentity.hash(nest));r.put("instanceFieldCount",Arrays.stream(c.getDeclaredFields()).filter(f->!Modifier.isStatic(f.getModifiers())).count());}
    return r;
 }
 Object value(Object v){
    if(v==null)return Map.of("kind","null");
    if(v instanceof Boolean b)return Map.of("kind","bool","value",b);
    if(v instanceof Byte||v instanceof Short||v instanceof Integer||v instanceof Long)return Map.of("kind","int","value",v.toString());
    if(v instanceof Float f)return Map.of("kind","f32","bits",Integer.toUnsignedString(Float.floatToRawIntBits(f)));
    if(v instanceof Double f)return Map.of("kind","f64","bits",Long.toUnsignedString(Double.doubleToRawLongBits(f)));
    if(v instanceof String s&&s.length()<=4096)return Map.of("kind","string","value",s);
    if(v instanceof Block b){String id="registry-block:"+BuiltInRegistries.BLOCK.getKey(b);objects.putIfAbsent(id,type(v.getClass()));return Map.of("kind","ref","id",id);}
    if(v instanceof BlockState b){int ix=Block.BLOCK_STATE_REGISTRY.getId(b);if(ix<0)return Map.of("kind","unknown","reason","unregistered source state");String id="registry-state:"+ix;objects.putIfAbsent(id,type(v.getClass()));return Map.of("kind","ref","id",id);}
    // Enum subclasses can contain relevant source resource fields: preserve the
    // canonical enum identity and still traverse only discovered query fields.
    String id=identity.get(v);
    if(id==null){if(identity.size()>=CAP){refusals.add("source resource object cap exceeded");return Map.of("kind","unknown","reason","object cap");}
      id=v instanceof Enum<?> e?"enum:"+e.getDeclaringClass().getName()+"#"+e.name():"object:"+identity.size();identity.put(v,id);queue.add(v);}
    return Map.of("kind","ref","id",id);
 }
 Object exactField(Object receiver,Class<?> owner,Query q)throws Exception{
    Field f=owner.getDeclaredField(q.name);if(!descriptor(f.getType()).equals(q.descriptor)||!f.trySetAccessible())throw new IllegalAccessException("field signature/access");
    if(Modifier.isStatic(f.getModifiers())!=(receiver==null))throw new IllegalStateException("field storage mismatch");
    return f.get(receiver);
 }
 void staticField(Query q){
    if(q.owner.startsWith("net/minecraft/")||q.owner.startsWith("java/"))return; // exact source engine primitives separate
    String k=q.owner+"#"+q.name+q.descriptor;if(!attemptedStatic.add(k))return;
    try{Class<?> c=Class.forName(q.owner.replace('/','.'),false,sourceLoader);Object v=exactField(null,c,q);statics.put(k,Map.of("sourceDeclaringClassSha256",RuntimeModelIdentity.hash(c),"value",value(v)));}
    catch(Throwable e){refusals.add("static "+k+": "+e.getClass().getName());}
 }
 void witnessDispatch(Class<?> receiver,Query q){
    if(!q.kind.startsWith("call:")||q.kind.equals("call:184"))return;
    Class<?> declared=ownerOn(receiver,q.owner);if(declared==null)return;String id=receiver.getName()+"|"+q.owner+"#"+q.name+q.descriptor+"|"+q.kind;
    if(!attemptedDispatch.add(id))return;
    try{
       var t=MethodType.fromMethodDescriptorString(q.descriptor,sourceLoader);Method found=null;
       // Exact special/private invocations resolve against original declared
       // owner; ordinary virtual/interface follows actual receiver hierarchy.
       try{Method m=declared.getDeclaredMethod(q.name,t.parameterArray());if(q.kind.equals("call:183")||Modifier.isPrivate(m.getModifiers()))found=m;}catch(NoSuchMethodException ignored){}
       if(found==null)try{Method m=receiver.getMethod(q.name,t.parameterArray());if(!Modifier.isAbstract(m.getModifiers())&&m.getReturnType()==t.returnType())found=m;}catch(NoSuchMethodException ignored){}
       if(found==null)for(Class<?> c=receiver;c!=null;c=c.getSuperclass()){for(Method m:c.getDeclaredMethods()){if(m.getName().equals(q.name)&&Arrays.equals(m.getParameterTypes(),t.parameterArray())&&m.getReturnType()==t.returnType()&&!Modifier.isAbstract(m.getModifiers())){found=m;break;}}if(found!=null)break;}
       if(found==null)throw new NoSuchMethodException("not resolved");
       dispatch.put(id,Map.of("actualRuntimeClass",receiver.getName(),"actualDeclaringClass",found.getDeclaringClass().getName(),"actualSourceClassResourceSha256",RuntimeModelIdentity.hash(found.getDeclaringClass()),"methodName",found.getName(),"descriptor",q.descriptor,"declaringClassHidden",found.getDeclaringClass().isHidden()));
    }catch(Throwable e){refusals.add("dispatch "+id+": "+e.getClass().getName());}
 }
 void walk(Object obj){
    String id=identity.get(obj);var row=new LinkedHashMap<String,Object>(type(obj.getClass()));objects.put(id,row);
    if(obj instanceof Enum<?> e){row.put("enumOwner",e.getDeclaringClass().getName());row.put("enumConstant",e.name());}
    if(obj instanceof Map<?,?> m){
       // Only original identity semantics are admitted. Other comparison or
       // mutable resource maps are unknown unless independently certified.
       if(obj.getClass()!=IdentityHashMap.class||m.size()>MAX_MAP){row.put("mapComplete",false);refusals.add("unknown map semantics or size "+id);return;}
       var entries=new ArrayList<Map<String,Object>>();for(var e:m.entrySet())entries.add(Map.of("key",value(e.getKey()),"value",value(e.getValue())));
       row.put("mapComplete",true);row.put("identitySemantics",true);row.put("mapEntries",entries);return;
    }
    if(obj.getClass().isArray()){
       if(Array.getLength(obj)>64){row.put("arrayComplete",false);return;}
       var ar=new ArrayList<Object>();for(int i=0;i<Array.getLength(obj);i++)ar.add(value(Array.get(obj,i)));row.put("array",ar);return;
    }
    var fs=new TreeMap<String,Object>();var hs=hierarchy(obj.getClass());
    for(Program p:programs){
       boolean relevant=hs.stream().anyMatch(c->c.getName().equals(p.owner.replace('/','.')));
       if(relevant){witnessDispatch(obj.getClass(),new Query("call:182",p.owner,p.method,p.descriptor));for(Query q:p.queries)if(q.kind.equals("static-field"))staticField(q);}
       for(Query q:p.queries){
         if(q.kind.equals("instance-field")){
            Class<?> decl=ownerOn(obj.getClass(),q.owner);if(decl==null)continue;String k=q.owner+"#"+q.name+q.descriptor;
            if(fs.containsKey(k))continue;
            try{fs.put(k,value(exactField(obj,decl,q)));}catch(Throwable e){refusals.add("instance field "+k+": "+e.getClass().getName());}
         }else if(q.kind.startsWith("call:"))witnessDispatch(obj.getClass(),q);
       }
    }
    row.put("queryFields",fs);
 }
 public Map<String,Object> capture(BakedModel model){
    var roots=new TreeMap<String,Object>();
    // Actual baked model's direct runtime resource fields. Traverse only
    // objects with class ancestry matching admitted source program owners.
    for(Field f:RuntimeModelIdentity.fields(model.getClass())){if(Modifier.isStatic(f.getModifiers())||f.isSynthetic())continue;try{if(!f.trySetAccessible())continue;Object v=f.get(model);if(v==null)continue;if(hierarchy(v.getClass()).stream().noneMatch(c->programOwners.contains(c.getName())))continue;roots.put(f.getDeclaringClass().getName()+"#"+f.getName(),value(v));}catch(Throwable e){refusals.add("model root field "+f.getName()+": "+e.getClass().getName());}}
    while(!queue.isEmpty()&&objects.size()<CAP)walk(queue.remove());
    if(!queue.isEmpty())refusals.add("source resource snapshot truncated");
    var out=new LinkedHashMap<String,Object>();out.put("schema","cim.source-resource-query-snapshot.v1");out.put("sourceGeneration",generation);out.put("roots",roots);out.put("objects",objects);out.put("staticFields",statics);out.put("runtimeDispatch",dispatch);out.put("refusals",refusals);out.put("generationInvarianceProven",false);out.put("sourceObjectIdentityPreserved",true);out.put("worldRenderingInvokedBySnapshot",false);return out;
 }
}
