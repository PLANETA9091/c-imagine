package dev.cim.f2v;
import com.google.gson.*;
import java.nio.file.*;
/** Read actual original source observer log; no generated source states. */
public final class NativeBehaviorObservedSceneProof {
 public static void main(String[] args)throws Exception{
    var index=new NativeBehaviorSceneIndex();int snapshots=0,poses=0,initial=0,changed=0,removed=0,creates=0,retired=0;
    for(String line:Files.readAllLines(Path.of(args[0]))){
      var row=JsonParser.parseString(line).getAsJsonObject();var arr=new JsonArray();arr.add(row);var p=index.prepare(arr);
      for(var d:p.changes()){
        switch(d.event()){
          case "scene-add" -> creates++;
          case "scene-raw-cells" -> {snapshots++;if(snapshots==1)initial+=d.changed().size();else changed+=d.changed().size();removed+=d.removed().size();}
          case "scene-transform" -> {poses++;if(!row.equals(d.originalTransform()))throw new AssertionError("Raw original transform changed");}
          case "scene-remove" -> retired++;
        }
      }
      index.commit(p);
    }
    if(creates!=1||retired!=1||snapshots!=2||initial!=9||poses!=120||index.size()!=0||changed<1||changed>9)throw new AssertionError("Original source fixture mismatch");
    System.out.printf("PASS actual source: %d add, %d initial cells, %d changed raw cell records, %d removed local cells, %d exact original transforms, %d remove%n",creates,initial,changed,removed,poses,retired);
 }
}
