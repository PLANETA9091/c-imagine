package dev.cim.f2v;
import com.google.gson.*;
import java.nio.file.*;
import java.util.*;
/** Actual original contextless native shape receipts only. This does not
 * spawn or qualify stock Shulker collision without actual host readback. */
public final class NativeSourceCollisionObservedProof {
 public static void main(String[] args)throws Exception{
    int full=0,empty=0,cubed=0,rejected=0;long cubes=0;
    for(String line:Files.readAllLines(Path.of(args[0]))){
      var r=JsonParser.parseString(line).getAsJsonObject();if(!r.get("event").getAsString().equals("native-block-commit"))continue;
      if(!r.get("finalSourceStateReadbackExact").getAsBoolean())throw new AssertionError("Original source final state mismatch");
      var pos=r.getAsJsonArray("position");var shape=r.getAsJsonObject("collisionContextless");
      var boxes=new ArrayList<NativeBehaviorWorldCommit.Box>();
      for(var value:shape.getAsJsonArray("boxesLocalF64")){
        var b=value.getAsJsonArray();double[] v=new double[6];for(int i=0;i<6;i++)v[i]=Double.longBitsToDouble(Long.parseUnsignedLong(b.get(i).getAsString(),16));
        boxes.add(new NativeBehaviorWorldCommit.Box(v[0],v[1],v[2],v[3],v[4],v[5]));
      }
      var c=new NativeBehaviorWorldCommit.Change(new NativeBehaviorWorldCommit.Position(r.get("dimension").getAsString(),pos.get(0).getAsInt(),pos.get(1).getAsInt(),pos.get(2).getAsInt()),r.get("oldRawStateId").getAsInt(),r.get("rawStateId").getAsInt(),r.get("oldState").getAsString(),r.get("state").getAsString(),NativeRawTileEncoder.Cell.unknown(),shape.get("known").getAsBoolean(),boxes,r.get("blockEntityStatus").getAsString(),null);
      try{var plan=NativeSourceCollisionPlan.prepare(c);switch(plan.mode()){case FULL_NATIVE_CELL -> full++;case EMPTY -> empty++;case SHULKER_PROXIES -> {cubed++;cubes+=plan.cubes().size();}}}
      catch(IllegalArgumentException notRepresentable){rejected++;}
    }
    if(full+empty+cubed+rejected!=178)throw new AssertionError("Native original fixture shape count");
    int localPartial=0,localFull=0,localEmpty=0,localRefused=0;long localCubes=0;
    for(String line:Files.readAllLines(Path.of(args[0]))){
      var r=JsonParser.parseString(line).getAsJsonObject();if(!r.get("event").getAsString().equals("scene-raw-cells"))continue;
      for(var value:r.getAsJsonArray("cells")){
        var c=value.getAsJsonObject();var boxes=new ArrayList<NativeBehaviorWorldCommit.Box>();
        for(var item:c.getAsJsonArray("collisionContextlessLocalF64")){
          var b=item.getAsJsonArray();double[] v=new double[6];for(int i=0;i<6;i++)v[i]=Double.longBitsToDouble(Long.parseUnsignedLong(b.get(i).getAsString(),16));
          boxes.add(new NativeBehaviorWorldCommit.Box(v[0],v[1],v[2],v[3],v[4],v[5]));
        }
        var xyz=c.getAsJsonArray("local");int id=c.get("rawStateId").getAsInt();String canonical=c.get("state").getAsString();
        var change=new NativeBehaviorWorldCommit.Change(new NativeBehaviorWorldCommit.Position(r.get("dimension").getAsString(),xyz.get(0).getAsInt(),xyz.get(1).getAsInt(),xyz.get(2).getAsInt()),id,id,canonical,canonical,NativeRawTileEncoder.Cell.unknown(),true,boxes,"unknown",null);
        try{var plan=NativeSourceCollisionPlan.prepare(change);switch(plan.mode()){case FULL_NATIVE_CELL -> localFull++;case EMPTY -> localEmpty++;case SHULKER_PROXIES -> {localPartial++;localCubes+=plan.cubes().size();}}}catch(IllegalArgumentException notRepresentable){localRefused++;}
      }
    }
    if(localPartial+localFull+localEmpty+localRefused!=18)throw new AssertionError("Original source scene shape count");
    System.out.printf("PASS actual source LOCAL axis-aligned shape preflight %d full, %d empty, %d partial (%d shulker cubes), %d unadmitted; rotated moving collision NOT qualified%n",localFull,localEmpty,localPartial,localCubes,localRefused);
    System.out.printf("PASS actual source contextless collision preflight %d full exact native cubes, %d known empty, %d partial candidates (%d shulker cubes), %d unadmitted; actual host proxy readback pending%n",full,empty,cubed,cubes,rejected);
 }
}
