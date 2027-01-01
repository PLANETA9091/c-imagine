package dev.cim.f2v;
import com.google.gson.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;

/** Actual original source-client raw optical frames and independently verified
 * native source LightTexture recipe receipts; no live owner deployment. */
public final class NativeObservedOpticalContextIngressProof {
 static String sha(byte[] b)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}
 static NativeRawNeighborOperation.Position pos(JsonArray x){return new NativeRawNeighborOperation.Position(x.get(0).getAsInt(),x.get(1).getAsInt(),x.get(2).getAsInt());}
 static void refuse(Runnable work){try{work.run();throw new AssertionError("Accepted mixed source frame");}catch(IllegalArgumentException expected){}}
 public static void main(String[] args)throws Exception{
  Path run=Path.of(args[0]);var recipes=JsonParser.parseString(Files.readString(Path.of(args[1]))).getAsJsonObject();Map<String,JsonObject> independent=new HashMap<>();for(var v:recipes.getAsJsonArray("rawRecipeRows")){var row=v.getAsJsonObject();independent.put(row.get("sourceFrame").getAsString(),row);}
  int frames=0,union=0,overlap=0,recipeRows=0;Set<NativeRawNeighborOperation.Position> expectedRoots=Set.of(new NativeRawNeighborOperation.Position(2,100,1),new NativeRawNeighborOperation.Position(2,100,2),new NativeRawNeighborOperation.Position(2,100,4),new NativeRawNeighborOperation.Position(2,100,5),new NativeRawNeighborOperation.Position(2,101,2),new NativeRawNeighborOperation.Position(2,101,3),new NativeRawNeighborOperation.Position(2,101,4),new NativeRawNeighborOperation.Position(3,100,2),new NativeRawNeighborOperation.Position(3,101,3));
  for(String phase:List.of("baseline","first-material","second-material","neighbor-remove","diagonal-remove","restore")){
    String filename=phase+"-native-context.json";byte[] raw=Files.readAllBytes(run.resolve(filename));var j=JsonParser.parseString(new String(raw,StandardCharsets.UTF_8)).getAsJsonObject();String shot=sha(Files.readAllBytes(run.resolve(j.get("sourceScreenshotFile").getAsString())));UUID lifetime=UUID.fromString(j.get("sourceFixtureLifetime").getAsString());String registry=j.get("sourceRegistrySha256").getAsString();long revision=j.get("sourceCaptureRevision").getAsLong(),tick=j.get("tick").getAsLong();
    var facts=new HashMap<NativeRawNeighborOperation.Position,NativeRawNeighborOperation.Fact>();for(var e:j.getAsJsonArray("cells")){var c=e.getAsJsonObject();var p=pos(c.getAsJsonArray("pos"));if(facts.putIfAbsent(p,new NativeRawNeighborOperation.Fact(c.get("wireNativeId").getAsInt()+1,null))!=null)throw new AssertionError("Duplicate independent source cells");}
    var state=new NativeRawNeighborOperation.SourceTick(lifetime,registry,revision,tick,sha(raw),facts);var expected=new NativeObservedOpticalContextIngress.Expected(lifetime,registry,revision,tick,expectedRoots,shot);var optics=NativeObservedOpticalContextIngress.admit(expected,state,raw);if(optics.facts().size()!=294||optics.directionShadeBits().size()!=7)throw new AssertionError("Incomplete native optical facts");union+=optics.facts().size();overlap+=9*125-optics.facts().size();frames++;
    var rec=NativeObservedOpticalContextIngress.recipe(expected,state,raw,independent.get(filename));if(rec.rawRecipeWords().size()!=16)throw new AssertionError("Incomplete source raw recipe");recipeRows++;
    if(frames==1){
      var wrongTick=new NativeObservedOpticalContextIngress.Expected(lifetime,registry,revision,tick+1,expectedRoots,shot);refuse(()->NativeObservedOpticalContextIngress.admit(wrongTick,state,raw));var wrongShot=new NativeObservedOpticalContextIngress.Expected(lifetime,registry,revision,tick,expectedRoots,"0".repeat(64));refuse(()->NativeObservedOpticalContextIngress.admit(wrongShot,state,raw));
      var mutant=j.deepCopy();var f=mutant.getAsJsonArray("samples").get(1).getAsJsonObject().getAsJsonArray("sourceOpticalContext").get(0).getAsJsonObject().getAsJsonObject("facts");f.addProperty("sky",(f.get("sky").getAsInt()+1)%16);byte[] wrong=mutant.toString().getBytes(StandardCharsets.UTF_8);var mixed=new NativeRawNeighborOperation.SourceTick(lifetime,registry,revision,tick,sha(wrong),facts);refuse(()->NativeObservedOpticalContextIngress.admit(expected,mixed,wrong));
      var recipe=independent.get(filename).deepCopy();recipe.getAsJsonArray("rawRecipeWords").set(0,new JsonPrimitive(0));refuse(()->NativeObservedOpticalContextIngress.recipe(expected,state,raw,recipe));
    }
  }if(frames!=6||union!=1764||overlap!=4986||recipeRows!=6)throw new AssertionError("Actual original source frame coverage");System.out.printf("PASS %d actual broad original source frames, %d unique raw optical cells, %d exact overlap controls, %d independently qualified native source recipes, 4 corruption refusals, no target activation%n",frames,union,overlap,recipeRows);
 }
}
