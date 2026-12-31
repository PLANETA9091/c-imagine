package dev.cim.f2v;
import com.google.gson.*;
import java.nio.file.*;
import java.util.*;
/** Run against authentic prior native source registry and event receipts.
 * Only transport pagination is replayed; all authored source values are original. */
public final class NativeBehaviorObservedRegistryProof{
 public static void main(String[] args)throws Exception{
    JsonObject manifest=JsonParser.parseString(Files.readString(Path.of(args[0]))).getAsJsonObject();
    var lines=Files.readAllLines(Path.of(args[1]));var rows=lines.stream().map(JsonParser::parseString).map(JsonElement::getAsJsonObject).toList();
    JsonObject scope=rows.getFirst();String world=scope.get("worldUUID").getAsString(),life=scope.get("sourceLifetime").getAsString(),reg=scope.get("registrySHA256").getAsString(),res=scope.get("resourceGenerationSHA256").getAsString();
    var registry=NativeBehaviorSourceRegistry.load(world,life,reg,res,request->{
      var parts=request.split("\t");if(!parts[0].equals("registry-page")||!parts[1].equals(reg))throw new AssertionError();
      int off=Integer.parseInt(parts[2]),limit=Integer.parseInt(parts[3]);JsonObject p=new JsonObject();p.addProperty("schema","cim.native-source-registry-page.v1");
      for(String key:List.of("worldUUID","sourceLifetime","registrySHA256","resourceGenerationSHA256"))p.add(key,scope.get(key));
      for(String key:List.of("stateCount","itemCount","entityTypeCount","digestAlgorithm"))p.add(key,manifest.get(key));
      p.addProperty("offset",off);var data=manifest.getAsJsonArray("states");var sub=new JsonArray();for(int i=off;i<Math.min(off+limit,data.size());i++)sub.add(data.get(i));p.add("states",sub);
      if(off==0){p.add("itemKeys",manifest.get("itemKeys"));p.add("entityTypeKeys",manifest.get("entityTypeKeys"));}
      return p.toString();
    });
    if(args.length>=4)NativeBehaviorRenderFieldControls.run(registry,new NativeBehaviorIngress.Scope(UUID.fromString(world),life,reg,res),args[2],args[3]);
    var ingress=new NativeBehaviorIngress(new NativeBehaviorIngress.Scope(UUID.fromString(world),life,reg,res),0);ingress.bindRegistry(registry);
    long seq=0,commits=0,sourceCells=0,sourceBlocks=0,poses=0,opticalCells=0,finalMetadata=0,movingInputs=0,sourceEpoch=0,geometry=0;
    boolean v2=rows.stream().anyMatch(r->r.get("event").getAsString().equals("scene-optical-halo"));
    var scene=rows.stream().filter(r->r.get("event").getAsString().equals("scene-add")).findFirst().orElseThrow();
    var moving=new NativeMovingSceneCohort.Identity(world,scene.get("dimension").getAsString(),life,UUID.fromString(scene.get("sceneUUID").getAsString()),reg,registry.count(),res,res,reg);
    for(var r:rows){
      JsonObject batch=new JsonObject();batch.addProperty("schema","cim.native-behavior-delta.v1");batch.addProperty("status","ok");batch.addProperty("after",seq);
      var row=r.deepCopy();row.addProperty("sequence",++seq);batch.addProperty("highWater",seq);var data=new JsonArray();data.add(row);batch.add("events",data);
      String result=ingress.admit(batch.toString());
      if(result!=null){
        var cohort=JsonParser.parseString(result).getAsJsonObject();for(var v:cohort.getAsJsonArray("events")){
          var event=v.getAsJsonObject();switch(event.get("event").getAsString()){
            case "scene-raw-cells" -> sourceCells+=event.getAsJsonArray("cells").size();
            case "native-block-commit" -> sourceBlocks++;
            case "scene-transform" -> poses++;
          }
        }
        if(v2){
          finalMetadata+=NativeBehaviorWorldCommit.decode(cohort.getAsJsonArray("events"),registry,cohort.getAsJsonObject("commit").get("sourceServerTick").getAsLong()).size();
          for(var value:cohort.getAsJsonArray("rawOpticalTileDeltas"))opticalCells+=value.getAsJsonObject().getAsJsonArray("rawOpticalCellUpdates").size();
          var prepared=NativeBehaviorMovingPageBridge.prepare(result,moving,1,sourceEpoch,geometry);
          if(prepared!=null&&!prepared.sourceRemoved()){movingInputs++;sourceEpoch=prepared.sourceEpoch();geometry=prepared.pose().geometryRevision();}
        }
        ingress.applied(seq);commits++;
      }
    }
    if(registry.count()!=manifest.get("stateCount").getAsInt()||sourceCells!=18||sourceBlocks!=178||poses!=120||commits<100)throw new AssertionError("Observed registry fixture mismatch");
    if(v2&&(opticalCells!=81||finalMetadata!=178||movingInputs!=120))throw new AssertionError("Native subscription/raw moving input receipt mismatch: "+opticalCells+"/"+finalMetadata+"/"+movingInputs);
    if(v2)System.out.printf("PASS actual source v2: %d final native block metadata commits, %d changed source optical tuples, %d moving source page inputs%n",finalMetadata,opticalCells,movingInputs);
    System.out.printf("PASS authentic registry %d mappings; %d native source tick commits, %d block commits, %d snapshot cells, %d original poses%n",registry.count(),commits,sourceBlocks,sourceCells,poses);
 }
}
