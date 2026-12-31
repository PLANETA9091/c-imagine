import com.google.gson.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import java.util.*;
import java.util.zip.*;
import java.io.*;
import java.nio.file.*;
import java.security.*;

/** Source-only renderer program graph from actual registered renderer owners
 * and exact local original native mod class resources. No per-entity authored
 * visual methods, no runtime invocation, no dynamic receiver claims.
 */
public final class DiscoverNativeEntityRendererGraph {
 record Resource(byte[] code,String provenance,String hash,boolean actualLoaded){}
 record MethodKey(String owner,String name,String desc){}
 static String sha(byte[] b)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}
 static final Map<String,Resource> classes=new HashMap<>();
 static final Map<String,ClassNode> nodes=new HashMap<>();
 static final Map<String,List<String>> registeredOwners=new TreeMap<>();
 static String dot(String n){return n.replace('/','.');}static String slash(String n){return n.replace('.','/');}
 static void add(byte[] b,String provenance,boolean loaded)throws Exception{
  var r=new ClassReader(b);String n=r.getClassName();String h=sha(b);Resource old=classes.get(n);
  if(old==null||loaded&&!old.actualLoaded)classes.put(n,new Resource(b,provenance,h,loaded));
  else if(old.actualLoaded&&loaded&&!old.hash.equals(h))throw new IOException("actual source loaded class identity conflict "+n);
 }
 static void loadSourceCensus(Path source,JsonObject census)throws Exception{
  for(var entry:census.getAsJsonObject("registered").entrySet()){
   JsonObject v=entry.getValue().getAsJsonObject();List<String> own=new ArrayList<>();
   for(var e:v.getAsJsonArray("sourceOriginalRendererClassResources")){var c=e.getAsJsonObject();String h=c.get("sourceClassResourceSha256").getAsString();byte[] b=Files.readAllBytes(source.resolve("classes").resolve(h+".class"));if(!sha(b).equals(h)||!dot(new ClassReader(b).getClassName()).equals(c.get("sourceClass").getAsString()))throw new IOException("actual original renderer class resource mismatch");add(b,"actual original loaded source class resource",true);own.add(slash(c.get("sourceClass").getAsString()));}
   registeredOwners.put(entry.getKey(),own);
  }
  try(var stream=Files.list(source.resolve("classes"))){for(Path f:stream.filter(x->x.getFileName().toString().endsWith(".class")).toList()){byte[] b=Files.readAllBytes(f);String h=f.getFileName().toString().replace(".class","");if(!sha(b).equals(h))throw new IOException("source original class corpus mismatch");add(b,"actual original loaded source class corpus",true);}}
 }
 static void loadArchive(InputStream in,String provenance,int depth)throws Exception{
  try(ZipInputStream z=new ZipInputStream(in)){for(ZipEntry e;(e=z.getNextEntry())!=null;){String n=e.getName();if(n.endsWith(".class")&&!n.startsWith("META-INF/versions/")){
    byte[] b=z.readNBytes(1024*1024+1);if(b.length<=1024*1024)try{add(b,provenance+"!"+n,false);}catch(IllegalArgumentException ex){}
   }else if(depth==0&&n.endsWith(".jar")&&n.startsWith("META-INF/jarjar/")){
    byte[] nested=z.readNBytes(64*1024*1024+1);if(nested.length<64*1024*1024)loadArchive(new ByteArrayInputStream(nested),provenance+"!"+n+"@"+sha(nested),1);
   }
  }}
 }
 static ClassNode node(String n){var r=classes.get(n);if(r==null)return null;return nodes.computeIfAbsent(n,k->{ClassNode c=new ClassNode();new ClassReader(r.code).accept(c,ClassReader.SKIP_DEBUG|ClassReader.SKIP_FRAMES);return c;});}
 static MethodKey resolve(String owner,String name,String desc){Set<String> seen=new HashSet<>();String cl=owner;while(cl!=null&&seen.add(cl)){ClassNode c=node(cl);if(c==null)return null;for(MethodNode m:c.methods)if(m.name.equals(name)&&m.desc.equals(desc))return new MethodKey(cl,name,desc);cl=c.superName;}return null;}
 static MethodNode method(MethodKey k){return node(k.owner).methods.stream().filter(m->m.name.equals(k.name)&&m.desc.equals(k.desc)).findFirst().orElseThrow();}
 static boolean custom(String n){Resource r=classes.get(n);return r!=null&&!n.startsWith("net/minecraft/")&&!n.startsWith("com/mojang/")&&!n.startsWith("org/joml/");}
 static String lane(String n,String name,String desc){
  if(n.contains("PoseStack")||n.startsWith("org/joml/"))return "native-pose-transform";
  if(n.contains("VertexConsumer")||n.contains("MultiBufferSource")||n.contains("BufferBuilder")||n.contains("Tesselator"))return "native-draw-buffer";
  if(n.contains("BlockRenderDispatcher")||n.contains("BakedModel")||n.contains("ModelBlockRenderer"))return "native-block-model";
  if(n.contains("ItemRenderer")||n.contains("ItemInHandRenderer"))return "native-item-render";
  if(n.contains("BlockEntityRenderDispatcher")||n.contains("BlockEntityRenderer"))return "native-block-entity-render";
  if(n.contains("RenderType")||n.contains("RenderSystem"))return "native-material-state";
  if(n.contains("flywheel")||n.contains("Visualization")||n.contains("Instance"))return "instance-backend-or-custom-resource";
  if(n.contains("Level")||n.contains("BlockState")||n.contains("Entity"))return "source-world-or-entity-state";
  return "source-other-call";
 }
 static JsonObject call(MethodInsnNode m){
  JsonObject j=new JsonObject();j.addProperty("owner",dot(m.owner));j.addProperty("name",m.name);j.addProperty("descriptor",m.desc);j.addProperty("opcode",m.getOpcode());j.addProperty("lane",lane(m.owner,m.name,m.desc));j.addProperty("dynamicReceiver",m.getOpcode()==Opcodes.INVOKEVIRTUAL||m.getOpcode()==Opcodes.INVOKEINTERFACE);return j;
 }
 static JsonObject discover(String registered,List<String> owners)throws Exception{return discover(registered,owners,Set.of("render","shouldRender","getRenderOffset","getTextureLocation","getShadowRadius"));}
 static JsonObject discover(String registered,List<String> owners,Set<String> names)throws Exception{
  LinkedHashSet<MethodKey> roots=new LinkedHashSet<>();
  for(String owner:owners){ClassNode c=node(owner);if(c==null)continue;for(var m:c.methods)if(names.contains(m.name))roots.add(resolve(owners.getFirst(),m.name,m.desc)==null?new MethodKey(owner,m.name,m.desc):resolve(owners.getFirst(),m.name,m.desc));}
  ArrayDeque<Map.Entry<MethodKey,Integer>> queue=new ArrayDeque<>();roots.forEach(x->queue.add(Map.entry(x,0)));HashSet<MethodKey> visited=new HashSet<>();JsonArray graph=new JsonArray();Map<String,Integer> lanes=new TreeMap<>();int dynamic=0,unresolved=0,depthBound=0;
  while(!queue.isEmpty()&&visited.size()<256){
   var work=queue.remove();MethodKey k=work.getKey();int depth=work.getValue();if(!visited.add(k))continue;Resource r=classes.get(k.owner);MethodNode m=method(k);JsonObject row=new JsonObject();row.addProperty("owner",dot(k.owner));row.addProperty("name",k.name);row.addProperty("desc",k.desc);row.addProperty("originalSourceClassSHA256",r.hash);row.addProperty("actualLoadedSourceResource",r.actualLoaded);row.addProperty("resourceProvenance",r.provenance);row.addProperty("depth",depth);JsonArray calls=new JsonArray();JsonArray fields=new JsonArray();
   for(AbstractInsnNode ins=m.instructions.getFirst();ins!=null;ins=ins.getNext()){
    if(ins instanceof MethodInsnNode x){
     JsonObject j=call(x);String lane=j.get("lane").getAsString();lanes.merge(lane,1,Integer::sum);
     boolean dyn=j.get("dynamicReceiver").getAsBoolean();if(dyn)dynamic++;
     MethodKey target=resolve(x.owner,x.name,x.desc);if(target!=null){
      JsonObject t=new JsonObject();t.addProperty("symbolicClassOwner",dot(target.owner));t.addProperty("method",target.name);t.addProperty("desc",target.desc);t.addProperty("sourceClassSHA256",classes.get(target.owner).hash);t.addProperty("actualLoadedResource",classes.get(target.owner).actualLoaded);j.add("symbolicSourceTarget",t);
      if(custom(target.owner)&&depth<6)queue.add(Map.entry(target,depth+1));else if(custom(target.owner)&&depth>=6)depthBound++;
     }else unresolved++;
     calls.add(j);
    }else if(ins instanceof FieldInsnNode x){JsonObject f=new JsonObject();f.addProperty("owner",dot(x.owner));f.addProperty("field",x.name);f.addProperty("descriptor",x.desc);f.addProperty("opcode",x.getOpcode());f.addProperty("primitiveRawField",x.desc.length()==1);f.addProperty("nativeStructuredOrResourceField",x.desc.length()>1);fields.add(f);
    }else if(ins instanceof InvokeDynamicInsnNode x){JsonObject j=new JsonObject();j.addProperty("name",x.name);j.addProperty("descriptor",x.desc);j.addProperty("bootstrapOwner",dot(x.bsm.getOwner()));j.addProperty("bootstrapName",x.bsm.getName());j.addProperty("lane","source-invokedynamic-unlowered");calls.add(j);lanes.merge("source-invokedynamic-unlowered",1,Integer::sum);unresolved++;}
   }
   row.add("calls",calls);row.add("originalFieldDependencies",fields);graph.add(row);
  }
  JsonObject out=new JsonObject();out.addProperty("entityId",registered);out.addProperty("actualRegisteredRenderer",dot(owners.getFirst()));out.addProperty("methodGraphNodes",graph.size());out.addProperty("unresolvedSymbolicCalls",unresolved);out.addProperty("dynamicDispatchCalls",dynamic);out.addProperty("depthBoundEdges",depthBound);out.addProperty("nodeBoundPending",queue.size());out.add("nativeApiLaneCalls",new Gson().toJsonTree(lanes));out.add("sourceSymbolicGraph",graph);out.addProperty("scope","Actual source registered renderer owner and exact original source class resources. Symbolic source code graph only; dynamic receivers and native draw events must be independently captured; no runtime feature support claim.");return out;
 }
 public static void main(String[] args)throws Exception{
  Path source=Path.of(args[0]),profile=Path.of(args[1]),mods=Path.of(args[2]),out=Path.of(args[3]);Files.createDirectories(out);
  JsonObject census=JsonParser.parseString(Files.readString(source.resolve("actual-source-entity-renderer-census.json"))).getAsJsonObject();loadSourceCensus(source,census);
  JsonObject bank=JsonParser.parseString(Files.readString(profile)).getAsJsonObject().getAsJsonObject("sourceModJarSha256");
  for(var e:bank.entrySet()){Path f=mods.resolve(e.getKey()).toRealPath();String h=sha(Files.readAllBytes(f));if(!h.equals(e.getValue().getAsString()))throw new IOException("actual source mod bank mismatch "+e.getKey());try(InputStream in=Files.newInputStream(f)){loadArchive(in,e.getKey()+"@"+h,0);}}
  JsonArray summary=new JsonArray();int total=0;Set<String> unique=new HashSet<>();
  for(var e:registeredOwners.entrySet()){JsonObject g=discover(e.getKey(),e.getValue());String name=e.getKey().replace(':','_')+".json";Files.writeString(out.resolve(name),new GsonBuilder().setPrettyPrinting().create().toJson(g));g.remove("sourceSymbolicGraph");g.addProperty("file",name);summary.add(g);total+=g.get("methodGraphNodes").getAsInt();unique.add(g.get("actualRegisteredRenderer").getAsString());}
  JsonObject result=new JsonObject();result.addProperty("actualRegisteredEntityRendererCount",summary.size());result.addProperty("distinctActualRendererOwners",unique.size());result.addProperty("actualSourceRegisteredRendererGraphNodes",total);result.addProperty("localOriginalClassResourcesAvailable",classes.size());result.addProperty("scope","Actual original source registered renderer catalogue and bounded exact symbolic graph. No native renderer output or runtime feature claim.");result.add("renderers",summary);Files.writeString(out.resolve("renderer-source-graph-catalog.json"),new GsonBuilder().setPrettyPrinting().create().toJson(result));System.out.println("source renderer graphs "+summary.size()+" method nodes "+total);
 }
}
