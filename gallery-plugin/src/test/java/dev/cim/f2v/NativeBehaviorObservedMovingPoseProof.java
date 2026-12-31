package dev.cim.f2v;
import com.google.gson.*;
import java.nio.file.*;
/** Actual source-only pose receipts through production stock wire encoder. */
public final class NativeBehaviorObservedMovingPoseProof{
 public static void main(String[] args)throws Exception{
    JsonObject snapshot=null,previous=null;long revision=0;int poses=0;
    for(String line:Files.readAllLines(Path.of(args[0]))){
      var row=JsonParser.parseString(line).getAsJsonObject();String event=row.get("event").getAsString();
      if(event.equals("scene-raw-cells")){snapshot=row;revision++;}
      if(event.equals("scene-transform")){
        var p=NativeBehaviorMovingPose.root(snapshot,previous,row,1,revision,row.get("registrySHA256").getAsString());
        long[] words=NativeScenePoseWire.lowerRootWords(p);
        if(words.length!=48||words[7]!=row.get("trackingTick").getAsLong()||words[4]!=revision)throw new AssertionError("Raw source pose ABI");
        previous=row;poses++;
      }
    }
    if(poses!=120||revision!=2)throw new AssertionError("Native moving source proof count");
    System.out.println("PASS "+poses+" actual source native tracking poses in stock ABI5, "+revision+" source geometry revisions; no final mesh generation");
 }
}
