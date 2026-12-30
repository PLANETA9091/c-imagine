package dev.cim.f2v;

import java.util.*;
import org.bukkit.Bukkit;
import org.bukkit.block.Block;

/** Observer for the existing authoritative max-stage NativeMining tick.
 * Off unless a certified raw-tile receiver explicitly attaches. It neither
 * schedules work nor performs source queries, client packet sends or block edits. */
final class NativeCrackStageTap {
    record Position(UUID world,int x,int y,int z) {}
    record Stage(Position position,String canonicalSourceState,UUID physicalCarrier,int stage) {
        Stage {Objects.requireNonNull(position);Objects.requireNonNull(canonicalSourceState);Objects.requireNonNull(physicalCarrier);
            if(canonicalSourceState.isBlank()||stage<0||stage>9)throw new IllegalArgumentException("source mining stage");}
    }
    record Snapshot(long nativeMiningTick,List<Stage> stages) {
        Snapshot {if(nativeMiningTick<0)throw new IllegalArgumentException("tick");stages=List.copyOf(stages);}
    }
    interface Receiver { void accept(Snapshot snapshot); void invalidate(); }
    private static volatile Receiver receiver;
    static void attach(Receiver next) {
        if(!Bukkit.isPrimaryThread()||receiver!=null)throw new IllegalStateException("raw crack receiver lifecycle");
        receiver=Objects.requireNonNull(next);
    }
    static void detach(Receiver expected){
        if(!Bukkit.isPrimaryThread()||receiver!=expected)throw new IllegalStateException("raw crack receiver lifecycle");
        receiver=null;expected.invalidate();
    }
    static void disable(){
        Receiver r=receiver;if(r==null)return;receiver=null;
        try{r.invalidate();}catch(RuntimeException refused){Bukkit.getLogger().warning("[cim-crack] raw receiver invalidation refused: "+refused);}
    }
    static void publish(Map<Block,Integer> stages,LiveLane lane,long nativeMiningTick){
        Receiver r=receiver;if(r==null)return;
        try{
            if(!Bukkit.isPrimaryThread())throw new IllegalStateException("non-authoritative tick");
            var out=new ArrayList<Stage>();
            for(var e:stages.entrySet()){
                Block b=e.getKey();if(!b.getWorld().isChunkLoaded(b.getX()>>4,b.getZ()>>4))continue;
                UUID id=DisplayCarriers.miningIdentity(b);String state=lane.stateAt(b);
                if(id==null||state==null)continue;int stage=e.getValue();if(stage<0||stage>9)continue;
                out.add(new Stage(new Position(b.getWorld().getUID(),b.getX(),b.getY(),b.getZ()),state,id,stage));
            }
            out.sort(Comparator.comparing((Stage s)->s.position.world).thenComparingInt(s->s.position.x).thenComparingInt(s->s.position.y).thenComparingInt(s->s.position.z));
            r.accept(new Snapshot(nativeMiningTick,out));
        }catch(RuntimeException refused){
            receiver=null;try{r.invalidate();}catch(RuntimeException failure){refused.addSuppressed(failure);}
            Bukkit.getLogger().warning("[cim-crack] raw receiver disabled, original native mining preserved: "+refused);
        }
    }
}
