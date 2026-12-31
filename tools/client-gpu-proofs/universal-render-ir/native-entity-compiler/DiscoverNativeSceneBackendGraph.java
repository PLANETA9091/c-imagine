import com.google.gson.*;
import org.objectweb.asm.tree.*;
import java.util.*;
import java.nio.file.*;
import java.io.*;

/** Actual source native scene/backend hook owners + exact original source local
 * mod resources. Distinct from registered entity renderer roots; source scene
 * callbacks may be sublevel/physics/instance APIs, not ordinary EntityTypes.
 */
public final class DiscoverNativeSceneBackendGraph {
 public static void main(String[] args)throws Exception{
  Path fixture=Path.of(args[0]),out=Path.of(args[1]);Files.createDirectories(out);
  JsonObject prepared=JsonParser.parseString(Files.readString(fixture.resolve("prepared.json"))).getAsJsonObject();
  JsonObject bank=prepared.getAsJsonObject("clientMods");
  for(var e:bank.entrySet()){String name=e.getKey();if(name.equals("cim-sable-source-fixture.jar"))continue;Path f=fixture.resolve("source-private-game/mods").resolve(name).toRealPath();String h=DiscoverNativeEntityRendererGraph.sha(Files.readAllBytes(f));if(!h.equals(e.getValue().getAsString()))throw new IOException("actual original scene source mod bank mismatch");try(InputStream in=Files.newInputStream(f)){DiscoverNativeEntityRendererGraph.loadArchive(in,name+"@"+h,0);}}
  JsonArray observed=new JsonArray();
  int nativeDraws=0,nativeFrames=0;Set<String> visualClasses=new TreeSet<>(),physicsClasses=new TreeSet<>();
  Path evidence=fixture.resolve("evidence-client");
  try(var stream=Files.lines(evidence.resolve("native-visual-source.jsonl"))){for(String line:(Iterable<String>)stream::iterator){JsonObject r=JsonParser.parseString(line).getAsJsonObject();if("actual-source-rendered-frame".equals(r.get("visualEvent").getAsString())){nativeFrames++;nativeDraws+=r.get("actualNativeSceneDraws").getAsInt();}}}
  try(var stream=Files.lines(evidence.resolve("native-flywheel-source.jsonl"))){for(String line:(Iterable<String>)stream::iterator){JsonObject r=JsonParser.parseString(line).getAsJsonObject();if(r.has("visualClass"))visualClasses.add(r.get("visualClass").getAsString());}}
  try(var stream=Files.lines(evidence.resolve("native-source.jsonl"))){for(String line:(Iterable<String>)stream::iterator){JsonObject r=JsonParser.parseString(line).getAsJsonObject();if(r.has("physicsClass"))physicsClasses.add(r.get("physicsClass").getAsString());}}
  // Exact original native source owner/method from actual compiled instrumentation
  // hook; actual source evidence has completed VertexBuffer.draw receipts.
  String backend="dev.ryanhcode.sable.sublevel.render.vanilla.VanillaChunkedSubLevelRenderData";
  Map<String,Set<String>> roots=new TreeMap<>();roots.put(backend,Set.of("renderChunkedSubLevel"));
  for(String c:visualClasses)roots.put(c,Set.of("beginFrame","update","collectCrumblingInstances","init","delete","setPosition"));
  for(String c:physicsClasses)roots.put(c,Set.of("step","tick","add","remove","setPose","getPose","update"));
  for(var e:roots.entrySet()){
   String own=DiscoverNativeEntityRendererGraph.slash(e.getKey());ClassNode c=DiscoverNativeEntityRendererGraph.node(own);if(c==null)continue;List<String> owners=new ArrayList<>();String cl=own;while(cl!=null&&DiscoverNativeEntityRendererGraph.node(cl)!=null){owners.add(cl);cl=DiscoverNativeEntityRendererGraph.node(cl).superName;}
   JsonObject g=DiscoverNativeEntityRendererGraph.discover(e.getKey(),owners,e.getValue());g.addProperty("sourceActualEvidence",e.getKey().equals(backend)?"actual completed original native scene VertexBuffer.draw receipt":visualClasses.contains(e.getKey())?"actual original native visual instance owner; completed direct GPU draw unqualified":"actual native original source physics class/lifecycle");
   String file=e.getKey().replace('.','_')+".json";Files.writeString(out.resolve(file),new GsonBuilder().setPrettyPrinting().create().toJson(g));g.remove("sourceSymbolicGraph");g.addProperty("file",file);observed.add(g);
  }
  // Original local Aero/Sable jar renderer-shaped class candidates discovered
  // by native renderer API names and inheritance. NOT actual registry census.
  JsonArray candidates=new JsonArray();
  for(String n:new TreeSet<>(DiscoverNativeEntityRendererGraph.classes.keySet())){
   var r=DiscoverNativeEntityRendererGraph.classes.get(n);
   if(!r.provenance().contains("create-aeronautics")&&!r.provenance().contains("sable-neoforge"))continue;
   ClassNode c=DiscoverNativeEntityRendererGraph.node(n);if(c==null)continue;List<String> methods=new ArrayList<>();
   for(var m:c.methods)if(m.name.equals("render")||m.name.equals("renderChunkedSubLevel")||m.name.equals("beginFrame")||m.name.equals("getRenderType")||m.name.equals("renderPose"))methods.add(m.name+m.desc);
   if(!methods.isEmpty()){JsonObject q=new JsonObject();q.addProperty("sourceLocalOriginalClass",DiscoverNativeEntityRendererGraph.dot(n));q.addProperty("sourceResourceSHA256",r.hash());q.addProperty("sourceOriginalArchiveResource",r.provenance());q.add("candidateMethods",new Gson().toJsonTree(methods));q.addProperty("actualRuntimeRegistrationOrDrawVerified",false);candidates.add(q);}
  }
  JsonObject result=new JsonObject();result.addProperty("scope","Actual source observed scene/backend hook owners, exact source original symbolic graphs, and local original Aero/Sable renderer-shaped class candidates. No arbitrary native runtime capability or target rendering claim.");result.addProperty("actualSourceRenderedFrames",nativeFrames);result.addProperty("actualSourceCompletedNativeSceneDraws",nativeDraws);result.add("actualSourceObservedBackendGraphs",observed);result.addProperty("localOriginalAeroSableRendererShapedCandidates",candidates.size());result.add("unverifiedLocalSourceCandidates",candidates);Files.writeString(out.resolve("native-scene-backend-graph-catalog.json"),new GsonBuilder().setPrettyPrinting().create().toJson(result));System.out.println("observed backend graphs "+observed.size()+", actual source frames "+nativeFrames+", draws "+nativeDraws+", local renderer candidates "+candidates.size());
 }
}
