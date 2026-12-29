package dev.cim.f2v;

import java.io.IOException;
import java.util.*;

/** Main-thread action receipt ledger for exact committed original source cells.
 * Does not convert per-cell auxiliary observations into a complete column.
 * A caller must supply the actual committed marker identity and mutation
 * generation, and invalidate before every original BE/state/marker mutation.
 * Missing, retired, or mismatched context is never replaced with a guess.
 */
final class NativeDynamicContextLedger {
    record Cell(UUID world,NativeDynamicActionReceipt.Cell pos){}
    record Marker(String sourceState,String carrierIdentity,String entityIdentity,long generation){
        Marker{
            Objects.requireNonNull(sourceState);Objects.requireNonNull(carrierIdentity);Objects.requireNonNull(entityIdentity);
            if(sourceState.isBlank()||carrierIdentity.isBlank()||entityIdentity.isBlank()||generation<1)
                throw new IllegalArgumentException("exact committed source identity required");
        }
    }
    record Committed(UUID nonce,Marker marker,NativeDynamicActionReceipt.Observation observation){}
    private final Map<Cell,Committed> known=new HashMap<>();
    private final int capacity;
    NativeDynamicContextLedger(int capacity){if(capacity<1||capacity>65536)throw new IllegalArgumentException("source context capacity");this.capacity=capacity;}
    /** Main-thread actual committed action registers the exact current
     * marker and expected nonce. A delayed response cannot register itself.
     * Registering new context retires the previous source observation.
     */
    boolean expect(Cell cell,UUID acceptedNonce,Marker committed){
        Objects.requireNonNull(cell);Objects.requireNonNull(acceptedNonce);Objects.requireNonNull(committed);
        var previous=known.get(cell);
        if(previous!=null&&committed.generation()<=previous.marker.generation())return false;
        if(previous==null&&known.size()>=capacity)return false;
        known.put(cell,new Committed(acceptedNonce,committed,null));return true;
    }
    /** Take only the one response already bound to the committed action.
     * Invalidation/forget removes the pending slot, so a late callback cannot
     * resurrect even the same coordinates, state, marker and entity data.
     */
    boolean accept(Cell cell,UUID acceptedNonce,long generation,NativeDynamicActionReceipt.Observation receipt){
        var current=known.get(cell);
        if(current==null||current.observation!=null||!current.nonce.equals(acceptedNonce)||current.marker.generation()!=generation)return false;
        if(receipt==null||!receipt.world().equals(cell.world)||!receipt.cell().equals(cell.pos)||
                !receipt.nonce().equals(acceptedNonce)||!receipt.state().equals(current.marker.sourceState)){
            known.remove(cell);return false;
        }
        known.put(cell,new Committed(acceptedNonce,current.marker,receipt));return true;
    }
    void invalidate(Cell cell){known.remove(cell);}
    void forgetWorld(UUID world){known.keySet().removeIf(k->k.world.equals(world));}
    void forgetColumn(UUID world,int cx,int cz){known.keySet().removeIf(k->k.world.equals(world)&&k.pos.x()>>4==cx&&k.pos.z()>>4==cz);}
    /** Exact current reads only. A complete immutable copy requires all
     * independently classified required dynamic cells in the column. Never
     * infer completeness from how many receipt rows happened to arrive.
     */
    List<NativeDynamicActionReceipt.Observation> snapshot(UUID world,int cx,int cz,
                Map<NativeDynamicActionReceipt.Cell,Marker> actualRequired)throws IOException{
        if(actualRequired.size()>capacity)throw new IOException("source dynamic context capacity");
        var result=new ArrayList<NativeDynamicActionReceipt.Observation>();
        for(var e:actualRequired.entrySet()){
            var p=e.getKey();
            if(p.x()>>4!=cx||p.z()>>4!=cz)throw new IOException("source dynamic position outside column");
            var v=known.get(new Cell(world,p));
            if(v==null||v.observation==null||!v.marker.equals(e.getValue()))throw new IOException("missing/stale original committed dynamic context at "+p);
            result.add(v.observation);
        }
        // Deterministic native list input order, no reserialization on target.
        result.sort(Comparator.comparingInt((NativeDynamicActionReceipt.Observation o)->o.cell().y())
                .thenComparingInt(o->o.cell().z()).thenComparingInt(o->o.cell().x()));
        return List.copyOf(result);
    }
}
