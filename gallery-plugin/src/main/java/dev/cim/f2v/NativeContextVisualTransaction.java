package dev.cim.f2v;

import java.util.*;

/** Private candidate preflight over the entire authoritative mutation overlay.
 * A same-state neighboring cell can need a new original model: resolve all
 * observed affected centers before the caller changes any Paper block.
 * Unobserved contexts are explicit rejection, never default placeholder art. */
final class NativeContextVisualTransaction {
    record Cell(int x,int y,int z) {
        Cell add(NativeContextLookIndex.Offset o){return new Cell(x+o.x(),y+o.y(),z+o.z());}
        Cell subtract(NativeContextLookIndex.Offset o){return new Cell(x-o.x(),y-o.y(),z-o.z());}
    }
    interface WorldState{String at(Cell p);}
    record Plan(boolean accepted,String reason,Map<Cell,NativeContextLookIndex.Look> desired,Map<Cell,NativeContextLookIndex.Look> retune,Set<Cell> remove){
        boolean servingAllowed(){return false;}
    }
    static Plan preflight(NativeContextLookIndex index,String dimension,WorldState previous,Map<Cell,String> mutations){
        // No Paper writes here. Read the resulting source states through one
        // overlay, rather than evaluating each partial committed mutation.
        WorldState after=p->mutations.containsKey(p)?mutations.get(p):previous.at(p);
        Set<Cell> affected=new HashSet<>();
        for(var p:mutations.keySet())for(var offset:index.observedReadOffsets())affected.add(p.subtract(offset));
        Map<Cell,NativeContextLookIndex.Look> changes=new HashMap<>(),desired=new HashMap<>();
        Set<Cell> removed=new HashSet<>();
        for(Cell cell:affected){
            String old=previous.at(cell),current=after.at(cell);
            boolean oldNative=index.hasFamily(NativeContextLookIndex.family(old));
            boolean newNative=index.hasFamily(NativeContextLookIndex.family(current));
            if(oldNative&&!newNative)removed.add(cell);
            if(!newNative)continue;
            var wanted=index.resolveTrial(current,dimension,o->after.at(cell.add(o)));
            if(wanted.status()!=NativeContextLookIndex.Status.EXACT_OBSERVED_CANDIDATE)
                return new Plan(false,wanted.status()+" at "+cell,Map.of(),Map.of(),Set.of());
            desired.put(cell,wanted.look());
            var before=oldNative?index.resolveTrial(old,dimension,o->previous.at(cell.add(o))):null;
            // Keep the display entity identity on same-state retunes; only
            // request metadata changes when the actual original look changes.
            if(before==null||!wanted.look().equals(before.look()))
                changes.put(cell,wanted.look());
        }
        return new Plan(true,"observed test context only",Map.copyOf(desired),Map.copyOf(changes),Set.copyOf(removed));
    }
}
