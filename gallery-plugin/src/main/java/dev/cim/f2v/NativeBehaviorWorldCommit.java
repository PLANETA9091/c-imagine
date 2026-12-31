package dev.cim.f2v;

import com.google.gson.*;
import java.util.*;

/** Typed exact final original world commit for the target-world mirror.
 * State/collision/BE are distinct. Contextless native shape is not a claim
 * of rotated or actor-specific Shulker equivalence; existing collision
 * authority must remain until an exact projection is qualified. */
public final class NativeBehaviorWorldCommit {
    public record Position(String dimension,int x,int y,int z){}
    public record Box(double minX,double minY,double minZ,double maxX,double maxY,double maxZ){}
    public record Change(Position position,int oldRawState,int rawState,String oldCanonical,String canonical,
                         NativeRawTileEncoder.Cell optical,boolean collisionKnown,List<Box> originalBoxes,
                         String blockEntityStatus,String blockEntitySNBT) {
        public Change {originalBoxes=List.copyOf(originalBoxes);}
    }
    private NativeBehaviorWorldCommit(){}
    public static List<Change> decode(JsonArray rows,NativeBehaviorSourceRegistry registry,long serverTick){
        var result=new ArrayList<Change>();var unique=new HashSet<Position>();
        for(var value:rows){
            var row=value.getAsJsonObject();if(!"native-block-commit".equals(row.get("event").getAsString()))continue;
            registry.scope().check(row);registry.validate(row);
            long tick=row.get("sourceServerTick").getAsLong();
            if(tick!=serverTick||!row.has("finalSourceStateReadbackExact")||!row.get("finalSourceStateReadbackExact").getAsBoolean())
                throw new IllegalArgumentException("Uncertified final original source world commit");
            JsonArray p=row.getAsJsonArray("position");
            if(p.size()!=3)throw new IllegalArgumentException("Invalid source committed position");
            var at=new Position(row.get("dimension").getAsString(),p.get(0).getAsInt(),p.get(1).getAsInt(),p.get(2).getAsInt());
            if(Math.abs((long)at.x)>30_000_000L||Math.abs((long)at.z)>30_000_000L||at.y< -2048||at.y>2048||!unique.add(at))
                throw new IllegalArgumentException("Duplicate/outside source world commit");
            int raw=row.get("rawStateId").getAsInt(),old=row.get("oldRawStateId").getAsInt();
            String canonical=row.get("state").getAsString(),oldCanonical=row.get("oldState").getAsString();
            var optical=NativeBehaviorOpticalHalo.cell(row.getAsJsonObject("optical"),registry);
            if(optical.statePlusOne()!=0&&optical.statePlusOne()!=raw+1)throw new IllegalArgumentException("Original source optical state differs from commit");
            var collision=row.getAsJsonObject("collisionContextless");boolean known=collision.get("known").getAsBoolean();
            if(collision.get("actorSpecificOrRotatedEquivalence").getAsBoolean())throw new IllegalArgumentException("Unqualified original context-specific collision");
            var boxes=new ArrayList<Box>();var sourceBoxes=collision.getAsJsonArray("boxesLocalF64");
            if(sourceBoxes.size()>256||(!known&&!sourceBoxes.isEmpty()))throw new IllegalArgumentException("Unadmitted source collision shape");
            for(var item:sourceBoxes){
                var b=item.getAsJsonArray();if(b.size()!=6)throw new IllegalArgumentException("Invalid source collision box");
                double x=f64(b.get(0)),y=f64(b.get(1)),z=f64(b.get(2)),X=f64(b.get(3)),Y=f64(b.get(4)),Z=f64(b.get(5));
                if(x>X||y>Y||z>Z)throw new IllegalArgumentException("Invalid original collision bounds");
                boxes.add(new Box(x,y,z,X,Y,Z));
            }
            String status=row.get("blockEntityStatus").getAsString();
            if(!Set.of("present","absent","unknown").contains(status))throw new IllegalArgumentException("Unknown source block-entity authority");
            String snbt=row.has("blockEntitySNBT")?row.get("blockEntitySNBT").getAsString():null;
            if(status.equals("present")!=(snbt!=null)||snbt!=null&&snbt.length()>1_000_000)throw new IllegalArgumentException("Original source block-entity payload mismatch");
            result.add(new Change(at,old,raw,oldCanonical,canonical,optical,known,boxes,status,snbt));
        }
        return List.copyOf(result);
    }
    private static double f64(JsonElement e){String s=e.getAsString();if(!s.matches("[0-9a-f]{16}"))throw new IllegalArgumentException("Invalid original collision binary64");double v=Double.longBitsToDouble(Long.parseUnsignedLong(s,16));if(!Double.isFinite(v))throw new IllegalArgumentException("Nonfinite original collision bounds");return v;}
}
