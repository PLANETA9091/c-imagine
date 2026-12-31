package dev.cim.f2v;

import org.bukkit.util.BoundingBox;
import java.util.*;

/** Preflight only real original contextless native shape bounds. Axis-aligned
 * native proxy support is conditional: no rotated or actor-specific claim,
 * no invisible full cube fallback for unrepresentable source shapes. */
final class NativeSourceCollisionPlan {
    enum Mode { EMPTY, FULL_NATIVE_CELL, SHULKER_PROXIES }
    record Plan(Mode mode,List<BoundingBox> boxes,List<BoundingBox> cubes){
        Plan {boxes=List.copyOf(boxes);cubes=List.copyOf(cubes);}
    }
    private static final int MAX_PROXIES_PER_CELL=256;
    private NativeSourceCollisionPlan(){}
    static Plan prepare(NativeBehaviorWorldCommit.Change original){
        if(!original.collisionKnown())throw new IllegalArgumentException("Uncertified original source collision shape");
        List<BoundingBox> boxes=new ArrayList<>();
        for(var b:original.originalBoxes()){
            if(!finite(b.minX(),b.minY(),b.minZ(),b.maxX(),b.maxY(),b.maxZ())||b.minX()>=b.maxX()||b.minY()>=b.maxY()||b.minZ()>=b.maxZ())
                throw new IllegalArgumentException("Unadmitted source collision bounds");
            boxes.add(new BoundingBox(b.minX(),b.minY(),b.minZ(),b.maxX(),b.maxY(),b.maxZ()));
        }
        if(boxes.isEmpty())return new Plan(Mode.EMPTY,boxes,List.of());
        // A genuine complete cube plus only enclosed shapes is exactly the native barrier.
        // Old tolerance-based fullCell must not discard a 0.99-wide or overhanging source shape.
        boolean full=boxes.stream().anyMatch(b->b.getMinX()==0&&b.getMinY()==0&&b.getMinZ()==0&&b.getMaxX()==1&&b.getMaxY()==1&&b.getMaxZ()==1);
        boolean inside=boxes.stream().allMatch(b->b.getMinX()>=0&&b.getMinY()>=0&&b.getMinZ()>=0&&b.getMaxX()<=1&&b.getMaxY()<=1&&b.getMaxZ()<=1);
        if(full&&inside)return new Plan(Mode.FULL_NATIVE_CELL,boxes,List.of());
        List<BoundingBox> cubes=new ArrayList<>();
        for(var b:boxes){
            List<BoundingBox> next=DoorCollision.cubes(b);
            if(cubes.size()+next.size()>MAX_PROXIES_PER_CELL)throw new IllegalArgumentException("Original source collision exceeds native proxy budget");
            for(var c:next){
                if(c.getMinX()<b.getMinX()-1e-12||c.getMinY()<b.getMinY()-1e-12||c.getMinZ()<b.getMinZ()-1e-12
                        ||c.getMaxX()>b.getMaxX()+1e-12||c.getMaxY()>b.getMaxY()+1e-12||c.getMaxZ()>b.getMaxZ()+1e-12)
                    throw new IllegalArgumentException("Native cube exceeds original source shape");
                cubes.add(c);
            }
        }
        return new Plan(Mode.SHULKER_PROXIES,boxes,cubes);
    }
    private static boolean finite(double... numbers){for(double x:numbers)if(!Double.isFinite(x))return false;return true;}
    static boolean sameBounds(BoundingBox actual,BoundingBox source,double epsilon){
        return Math.abs(actual.getMinX()-source.getMinX())<=epsilon&&Math.abs(actual.getMinY()-source.getMinY())<=epsilon
            &&Math.abs(actual.getMinZ()-source.getMinZ())<=epsilon&&Math.abs(actual.getMaxX()-source.getMaxX())<=epsilon
            &&Math.abs(actual.getMaxY()-source.getMaxY())<=epsilon&&Math.abs(actual.getMaxZ()-source.getMaxZ())<=epsilon;
    }
}
