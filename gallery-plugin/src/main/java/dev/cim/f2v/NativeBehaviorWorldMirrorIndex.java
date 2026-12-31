package dev.cim.f2v;

import com.google.gson.*;
import java.util.*;

/** Sparse native source section index for worldgen/ordinary gameplay mirror.
 * A target cell must have a certified original previous state before an
 * authoritative source write can apply. Unloaded/unread source is unknown,
 * never air. This index does not mutate Paper or control collision carriers. */
public final class NativeBehaviorWorldMirrorIndex {
    static final int UNKNOWN=-1,SECTION_CELLS=4096,MAX_SECTIONS=4096;
    public record SectionKey(String dimension,int sectionX,int sectionY,int sectionZ){}
    private record Section(int[] ids,long sourceServerTick) {}
    public static final class Plan{
        private final Map<SectionKey,Section> next;
        private final List<NativeBehaviorWorldCommit.Change> changes;
        private Plan(Map<SectionKey,Section> next,List<NativeBehaviorWorldCommit.Change> changes){this.next=Map.copyOf(next);this.changes=List.copyOf(changes);}
        public List<NativeBehaviorWorldCommit.Change> changes(){return changes;}
    }
    private final NativeBehaviorSourceRegistry registry;
    private final Map<SectionKey,Section> sections=new HashMap<>();
    private Plan pending;
    public NativeBehaviorWorldMirrorIndex(NativeBehaviorSourceRegistry registry){this.registry=Objects.requireNonNull(registry);}
    /** Install only authenticated source-issued exact 16³ section snapshots.
     * Raw source numeric IDs are generation-checked; -1 is explicit unknown. */
    public void install(String authenticatedSection){
        if(pending!=null)throw new IllegalStateException("Native source world commit pending");
        if(authenticatedSection==null||authenticatedSection.length()>8*1024*1024)throw new IllegalArgumentException("Invalid native world section extent");
        var row=JsonParser.parseString(authenticatedSection).getAsJsonObject();registry.scope().check(row);
        if(!"cim.native-source-world-section.v1".equals(row.get("schema").getAsString()))throw new IllegalArgumentException("Original source section schema");
        var xyz=row.getAsJsonArray("section");if(xyz.size()!=3)throw new IllegalArgumentException("Native source section position");
        var key=new SectionKey(row.get("dimension").getAsString(),xyz.get(0).getAsInt(),xyz.get(1).getAsInt(),xyz.get(2).getAsInt());
        if(Math.abs((long)key.sectionX)>1_875_000L||Math.abs((long)key.sectionZ)>1_875_000L||key.sectionY< -128||key.sectionY>128)
            throw new IllegalArgumentException("Source world section bounds");
        long tick=row.get("sourceServerTick").getAsLong();var old=sections.get(key);
        if(tick<0||(old!=null&&tick<old.sourceServerTick)||(old==null&&sections.size()>=MAX_SECTIONS))throw new IllegalArgumentException("Stale/capacity native section snapshot");
        var states=row.getAsJsonArray("rawStateIds");if(states.size()!=SECTION_CELLS||!"x-fast-z-y".equals(row.get("order").getAsString()))
            throw new IllegalArgumentException("Original source section completeness/order");
        var data=new int[SECTION_CELLS];int known=0;for(int i=0;i<data.length;i++){int id=states.get(i).getAsInt();if(id!=UNKNOWN){registry.canonical(id);known++;}data[i]=id;}
        if(row.get("knownCount").getAsInt()!=known||row.get("unknownCount").getAsInt()!=SECTION_CELLS-known
            ||(!row.get("loadedNativeChunk").getAsBoolean()&&known!=0))
            throw new IllegalArgumentException("Uncertified source section loaded/known counts");
        sections.put(key,new Section(data,tick));
    }
    public void release(SectionKey key){if(pending!=null)throw new IllegalStateException("Native source world commit pending");sections.remove(key);}
    public int rawState(NativeBehaviorWorldCommit.Position p){var s=sections.get(section(p));return s==null?UNKNOWN:s.ids[index(p)];}
    public Plan prepare(List<NativeBehaviorWorldCommit.Change> writes,long sourceServerTick){
        if(pending!=null)throw new IllegalStateException("Native source world commit pending");
        var next=new HashMap<SectionKey,Section>();var owned=new HashMap<SectionKey,int[]>();
        for(var write:writes){
            var p=write.position();var k=section(p);Section old=sections.get(k);
            if(old==null||old.sourceServerTick>sourceServerTick)throw new IllegalStateException("Native source section needs scoped resnapshot");
            int[] cells=owned.computeIfAbsent(k,ignored->old.ids.clone());int offset=index(p);
            if(cells[offset]==UNKNOWN||cells[offset]!=write.oldRawState())throw new IllegalStateException("Original previous raw state differs; do not apply partial world commit");
            if(!registry.canonical(write.rawState()).equals(write.canonical()))throw new IllegalArgumentException("Wrong original source registry");
            cells[offset]=write.rawState();
        }
        for(var e:owned.entrySet())next.put(e.getKey(),new Section(e.getValue(),sourceServerTick));
        pending=new Plan(next,writes);return pending;
    }
    /** Caller invokes only after its complete target host transaction succeeds. */
    public void applied(Plan p){if(p==null||p!=pending)throw new IllegalArgumentException("Wrong native world plan");sections.putAll(p.next);pending=null;}
    public void abort(Plan p){if(p==null||p!=pending)throw new IllegalArgumentException("Wrong native world plan");pending=null;}
    private static SectionKey section(NativeBehaviorWorldCommit.Position p){return new SectionKey(p.dimension(),Math.floorDiv(p.x(),16),Math.floorDiv(p.y(),16),Math.floorDiv(p.z(),16));}
    private static int index(NativeBehaviorWorldCommit.Position p){return Math.floorMod(p.x(),16)|Math.floorMod(p.z(),16)<<4|Math.floorMod(p.y(),16)<<8;}
}
