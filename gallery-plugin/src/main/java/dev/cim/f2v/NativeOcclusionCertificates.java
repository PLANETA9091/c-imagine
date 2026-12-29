package dev.cim.f2v;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Immutable, versioned per-viewer source-occlusion certificates. This is a
 * detached trial building block, not yet registered with a live server.
 * A caller may publish only after validating the exact original native
 * state, complete source shape profile, physical carrier and source revision.
 * Genuine reserved-state escape is independent of source certificate presence.
 */
final class NativeOcclusionCertificates {
    record Cell(int x,int y,int z) {}
    record ChunkKey(int x,int z) {}
    record Certificate(long revision, Set<Cell> opaqueCells) {
        Certificate {
            if(revision<0)throw new IllegalArgumentException("negative source revision");
            opaqueCells=Set.copyOf(opaqueCells);
            if(opaqueCells.size()>65536)throw new IllegalArgumentException("certificate capacity");
        }
    }
    record Context(UUID world,long packEpoch,int minY,int maxY) {
        Context {
            Objects.requireNonNull(world);
            if(packEpoch<0||minY>=maxY||maxY-minY>1024)throw new IllegalArgumentException("invalid viewer context");
        }
    }
    record View(Context context,Map<ChunkKey,Long> tracked,Map<ChunkKey,Certificate> certificates) {
        View { tracked=Map.copyOf(tracked);certificates=Map.copyOf(certificates); }
    }
    enum Decision { UNCHANGED, SOURCE_OPAQUE_ALIAS, GENUINE_RESERVED_ESCAPE }
    private final Map<UUID,View> views=new ConcurrentHashMap<>();
    // Main-thread revision ownership; netty consumers only read immutable View.
    private record WorldChunk(UUID world,ChunkKey chunk) {}
    private final Map<WorldChunk,Long> revisions=new HashMap<>();
    private static final int MAX_CERTIFICATES=64,MAX_TRACKED=1024;
    private long trackingEpoch;

    synchronized void activate(UUID viewer,Context context){
        Objects.requireNonNull(viewer);Objects.requireNonNull(context);
        View prior=views.get(viewer);
        if(prior!=null&&prior.context.equals(context))return;
        views.put(viewer,new View(context,Map.of(),Map.of()));
    }
    synchronized void deactivate(UUID viewer){views.remove(viewer);}
    synchronized void invalidate(UUID world,ChunkKey chunk,long revision){
        var key=new WorldChunk(world,chunk);
        Long previous=revisions.get(key);
        if(previous!=null&&revision<previous)return;
        revisions.put(key,revision);
        views.replaceAll((id,old)->{
            if(!old.context.world.equals(world)||!old.certificates.containsKey(chunk))return old;
            var next=new HashMap<>(old.certificates);next.remove(chunk);
            return new View(old.context,old.tracked,next);
        });
    }
    synchronized void forgetChunk(UUID world,ChunkKey chunk){
        revisions.remove(new WorldChunk(world,chunk));
        views.replaceAll((id,old)->{
            if(!old.context.world.equals(world)||!old.tracked.containsKey(chunk))return old;
            var next=new HashMap<>(old.certificates);next.remove(chunk);
            var tracking=new HashMap<>(old.tracked);tracking.remove(chunk);return new View(old.context,tracking,next);
        });
    }
    synchronized long track(UUID viewer,Context expected,ChunkKey chunk){
        View old=views.get(viewer);if(old==null||!old.context.equals(expected))return -1;
        var tracking=new HashMap<>(old.tracked);
        if(!tracking.containsKey(chunk)&&tracking.size()>=MAX_TRACKED)return -1;
        long token=++trackingEpoch;tracking.put(chunk,token);
        var next=new HashMap<>(old.certificates);next.remove(chunk);
        views.put(viewer,new View(old.context,tracking,next));return token;
    }
    synchronized void untrack(UUID viewer,ChunkKey chunk){
        View old=views.get(viewer);if(old==null||!old.tracked.containsKey(chunk))return;
        var tracking=new HashMap<>(old.tracked);tracking.remove(chunk);
        var next=new HashMap<>(old.certificates);next.remove(chunk);views.put(viewer,new View(old.context,tracking,next));
    }
    synchronized boolean publish(UUID viewer,Context expected,ChunkKey chunk,long trackingToken,Certificate certificate){
        View old=views.get(viewer);
        if(old==null||!old.context.equals(expected)||!Objects.equals(old.tracked.get(chunk),trackingToken))return false;
        Long current=revisions.get(new WorldChunk(expected.world,chunk));
        if(current==null||current!=certificate.revision)return false;
        for(Cell cell:certificate.opaqueCells){
            if(cell.x>>4!=chunk.x||cell.z>>4!=chunk.z||cell.y<expected.minY||cell.y>=expected.maxY)return false;
        }
        var next=new HashMap<>(old.certificates);
        if(!next.containsKey(chunk)&&next.size()>=MAX_CERTIFICATES)return false;
        next.put(chunk,certificate);views.put(viewer,new View(old.context,old.tracked,next));return true;
    }
    View snapshot(UUID viewer){return views.get(viewer);}
    boolean current(UUID viewer,View snapshot){return snapshot!=null&&views.get(viewer)==snapshot;}
    static Decision decide(View viewer,Cell cell,boolean isPhysicalBarrier,boolean isGenuineReserved){
        if(viewer==null)return Decision.UNCHANGED;
        // Test pack owns this one wire state, so preserve genuine note rendering
        // even in a wholly vanilla chunk, if the active pack is confirmed.
        if(isGenuineReserved)return Decision.GENUINE_RESERVED_ESCAPE;
        if(!isPhysicalBarrier||cell.y<viewer.context.minY||cell.y>=viewer.context.maxY)return Decision.UNCHANGED;
        var cert=viewer.certificates.get(new ChunkKey(cell.x>>4,cell.z>>4));
        return cert!=null&&cert.opaqueCells.contains(cell)?Decision.SOURCE_OPAQUE_ALIAS:Decision.UNCHANGED;
    }
}
