package dev.cim.f2v;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Event-driven raw source state invalidation, no world/chunk scanning.
 * A null canonical source state is UNKNOWN/needs authoritative re-read,
 * never an assumed air cell. Coalesce repeated writes and bound memory.
 */
final class NativeRenderDirtyJournal {
    private static final int CAPACITY=8192, MAX_DRAIN=256;
    record Pos(int x,int y,int z) { }
    record Change(Pos at,String originalCanonical,long revision) { }
    record Drain(long highWatermark,boolean resyncRequired,List<Change> changes) {
        Drain { changes=List.copyOf(changes); }
    }
    private static final class WorldChanges {
        final Map<Pos,Change> queued=new LinkedHashMap<>();
        long revision, offeredThrough, acknowledgedThrough;
        boolean resync;
    }
    private final Map<UUID,WorldChanges> worlds=new LinkedHashMap<>();

    void mark(UUID world,int x,int y,int z,String sourceState) {
        if(Math.abs((long)x)>30_000_000L||Math.abs((long)z)>30_000_000L||y< -2048||y>2048)
            throw new IllegalArgumentException("Invalid raw source dirty coordinate");
        if(sourceState!=null&&(sourceState.isEmpty()||sourceState.length()>4096||sourceState.indexOf('\t')>=0
                ||sourceState.indexOf('\n')>=0||sourceState.indexOf('\r')>=0))
            throw new IllegalArgumentException("Invalid original source canonical state");
        WorldChanges w=worlds.computeIfAbsent(world,ignored->new WorldChanges());
        long next=Math.addExact(w.revision,1);w.revision=next;
        if(w.resync)return;
        Pos pos=new Pos(x,y,z);
        Change prior=w.queued.get(pos);
        // Keep actual latest original source state unless a later real
        // physical world event invalidates it and requires re-read.
        // Coalesced coordinate retains the latest revision, even if a raw
        // state is unchanged but another source input (light/BE) may change.

        if(prior==null&&w.queued.size()>=CAPACITY){
            w.queued.clear();w.resync=true;return;
        }
        w.queued.remove(pos);
        w.queued.put(pos,new Change(pos,sourceState,next));
    }

    int count(UUID world) {
        var w=worlds.get(world);
        return w==null?0:(w.resync?CAPACITY+1:w.queued.size());
    }

    Drain drain(UUID world,int max) {
        if(max<1||max>MAX_DRAIN)throw new IllegalArgumentException("Native raw dirty drain budget");
        WorldChanges w=worlds.get(world);
        if(w==null)return new Drain(0,false,List.of());
        if(w.resync)return new Drain(w.revision,true,List.of());
        List<Change> out=new ArrayList<>(Math.min(max,w.queued.size()));
        var iterator=w.queued.entrySet().iterator();
        while(iterator.hasNext()&&out.size()<max)out.add(iterator.next().getValue());
        long through=out.isEmpty()?w.revision:out.getLast().revision();
        w.offeredThrough=Math.max(w.offeredThrough,through);
        return new Drain(through,false,out);
    }

    void acknowledge(UUID world,long revision) {
        WorldChanges w=worlds.get(world);
        if(w==null||w.resync||revision<w.acknowledgedThrough||revision>w.offeredThrough)throw new IllegalArgumentException("Invalid raw source dirty acknowledgement");
        w.queued.values().removeIf(row->row.revision()<=revision);
        w.acknowledgedThrough=revision;
    }

    /** Caller must rebuild source tile inputs at the exact acknowledged world revision. */
    void acknowledgeResync(UUID world,long revision) {
        WorldChanges w=worlds.get(world);
        if(w==null||!w.resync||w.revision!=revision)throw new IllegalArgumentException("Stale native source resync acknowledgement");
        w.resync=false;w.queued.clear();w.offeredThrough=revision;w.acknowledgedThrough=revision;
    }
    void close(){worlds.clear();}
}
