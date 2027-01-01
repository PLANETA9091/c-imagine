package dev.cim.f2v;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Stable raw native-map transport shared by renderer lanes. The caller owns
 * the renderer's immutable resource program and raw inputs; this class does
 * not select models, compute lighting, build geometry or update a resource
 * pack. All pages in a cohort are validated before sending; no map IDs change.
 */
public final class NativeRenderPageSession {
    public static final int WIDTH = 128, PAGE_BYTES = WIDTH * WIDTH;
    private static final int PATCH_OVERHEAD_ESTIMATE = 12;

    public record Patch(int x, int y, int width, int height, byte[] colors) {
        public Patch {
            if (x < 0 || y < 0 || width < 1 || height < 1 || x + width > WIDTH
                    || y + height > WIDTH || colors.length != width * height) {
                throw new IllegalArgumentException("Invalid native map rectangle");
            }
            colors = colors.clone();
        }
        @Override public byte[] colors() { return colors.clone(); }
    }

    public record Delta(String key, int mapId, long priorRevision, long nextRevision, List<Patch> patches) {
        public Delta { patches = List.copyOf(patches); }
    }

    public record Update(String key, long expectedRevision, byte[] raw) {
        public Update { raw = raw.clone(); }
        @Override public byte[] raw() { return raw.clone(); }
    }

    public record SparseUpdate(String key, long expectedRevision, List<Patch> patches) {
        public SparseUpdate { patches = List.copyOf(patches); }
    }

    @FunctionalInterface public interface Sink {
        /** Send one coherent native packet cohort, or throw before committing the session. */
        void send(List<Delta> deltas) throws Exception;
    }

    private record Rect(int x0, int y0, int x1, int y1) {
        int area() { return (x1 - x0) * (y1 - y0); }
        int cost() { return area() + PATCH_OVERHEAD_ESTIMATE; }
        Rect union(Rect b) {
            return new Rect(Math.min(x0, b.x0), Math.min(y0, b.y0),
                    Math.max(x1, b.x1), Math.max(y1, b.y1));
        }
    }

    private static final class Page {
        final int mapId;
        BitSet mutable;
        byte[] raw;
        long revision;
        Page(int mapId, byte[] raw, BitSet mutable) {
            this.mapId = mapId; this.raw = raw.clone(); this.mutable = mutable;
        }
    }
    private final String packSha1;
    private final Map<String, Page> pages = new LinkedHashMap<>();
    private final Set<Integer> ids = new HashSet<>();

    public NativeRenderPageSession(String packSha1) {
        if (packSha1 == null || !packSha1.matches("[0-9a-f]{40}")) {
            throw new IllegalArgumentException("Exact immutable renderer pack SHA-1 required");
        }
        this.packSha1 = packSha1;
    }

    public String packSha1() { return packSha1; }

    /** Ranges are half-open offsets in the raw native page, not model IDs. */
    public synchronized void register(String key, int mapId, byte[] raw, int[] mutableRanges) {
        Objects.requireNonNull(key); Objects.requireNonNull(raw); Objects.requireNonNull(mutableRanges);
        if (key.isEmpty() || mapId < 0 || raw.length != PAGE_BYTES || mutableRanges.length % 2 != 0
                || pages.containsKey(key) || ids.contains(mapId)) {
            throw new IllegalArgumentException("Invalid or duplicate native renderer page");
        }
        BitSet mutable = mutableBits(mutableRanges);
        pages.put(key, new Page(mapId, raw, mutable));
        ids.add(mapId);
    }

    private static BitSet mutableBits(int[] ranges) {
        if(ranges.length%2!=0)throw new IllegalArgumentException("Invalid mutable range pairs");
        BitSet mutable=new BitSet(PAGE_BYTES);int prior=0;
        for(int i=0;i<ranges.length;i+=2){
            int from=ranges[i],to=ranges[i+1];
            if(from<prior||to<=from||to>PAGE_BYTES)throw new IllegalArgumentException("Invalid mutable raw-input ranges");
            mutable.set(from,to);prior=to;
        }
        return mutable;
    }

    /**
     * Explicit program-bank generation transition. Package-local only: the
     * production caller must independently verify a new source-authoritative
     * immutable program bank, not use this as a normal raw update bypass.
     * One FULL native map packet, existing map ID/frame/served pack unchanged.
     */
    synchronized long replaceVerifiedProgram(String expectedPackSha1,String key,long expectedRevision,
                                             byte[] newPage,int[] newMutableRanges,Sink sink)throws Exception {
        if(!packSha1.equals(expectedPackSha1))throw new IllegalArgumentException("Renderer pack identity mismatch");
        Page p=require(key);
        if(newPage.length!=PAGE_BYTES||expectedRevision!=p.revision||p.revision==Long.MAX_VALUE)
            throw new IllegalArgumentException("Native program rebind revision/extent mismatch");
        BitSet mutable=mutableBits(newMutableRanges);
        byte[] raw=newPage.clone();
        if(Arrays.equals(raw,p.raw)&&mutable.equals(p.mutable))
            throw new IllegalArgumentException("Native program rebind is a no-op");
        Delta d=new Delta(key,p.mapId,p.revision,p.revision+1,List.of(new Patch(0,0,WIDTH,WIDTH,raw)));
        sink.send(List.of(d));
        p.raw=raw;p.mutable=mutable;p.revision++;
        return p.revision;
    }

    /** All affected source program banks rebind together at their original map IDs.
     * Only the source-authority cohort in this package may call this entry. */
    record ProgramRebind(String key,long expectedRevision,byte[] raw,int[] mutableRanges) {
        ProgramRebind { raw=raw.clone(); mutableRanges=mutableRanges.clone(); }
    }
    synchronized List<Delta> replaceVerifiedPrograms(String pack,List<ProgramRebind> replacements,Sink sink)throws Exception {
        if(!packSha1.equals(pack)||replacements.isEmpty())throw new IllegalArgumentException("Unqualified native program cohort");
        Map<String,ProgramRebind> pending=new LinkedHashMap<>();
        Map<String,BitSet> masks=new LinkedHashMap<>();
        List<Delta> deltas=new ArrayList<>();
        for(var r:replacements){
            var p=require(r.key);if(pending.putIfAbsent(r.key,r)!=null||r.raw.length!=PAGE_BYTES||
                p.revision!=r.expectedRevision||p.revision==Long.MAX_VALUE)throw new IllegalArgumentException("Native program rebind revision/extent mismatch");
            var mask=mutableBits(r.mutableRanges);masks.put(r.key,mask);
            if(!Arrays.equals(p.raw,r.raw)||!p.mutable.equals(mask)){
                var diff=checkedDifference(p.raw,r.raw,null,-1,-1);
                deltas.add(new Delta(r.key,p.mapId,p.revision,p.revision+1,diff.patches));
            }
        }
        // One exact native bundle; never remove a carrier or publish a stale
        // neighbor program while another new generation is already visible.
        var immutable=List.copyOf(deltas);sink.send(immutable);
        for(var d:immutable){var p=require(d.key);p.raw=pending.get(d.key).raw;p.mutable=masks.get(d.key);p.revision=d.nextRevision;}
        return immutable;
    }

    public synchronized void remove(String key) {
        Page p = pages.remove(key);
        if (p != null) ids.remove(p.mapId);
    }

    public synchronized int mapId(String key) { return require(key).mapId; }
    public synchronized long revision(String key) { return require(key).revision; }

    public synchronized Patch snapshot(String key) {
        return new Patch(0, 0, WIDTH, WIDTH, require(key).raw);
    }

    private Page require(String key) {
        Page p = pages.get(key);
        if (p == null) throw new IllegalArgumentException("Unknown native renderer page: " + key);
        return p;
    }

    /**
     * Publish raw input bytes. Immutable program/atlas/footer bytes cannot
     * change in a live cohort. A pack change is a distinct, explicit lifecycle.
     * Revision mismatch is fail-closed, not a reset or frame recreation.
     */
    public synchronized List<Delta> publish(String expectedPackSha1, List<Update> updates, Sink sink)
            throws Exception {
        if (!packSha1.equals(expectedPackSha1)) throw new IllegalArgumentException("Renderer pack identity mismatch");
        Objects.requireNonNull(sink);
        Set<String> seen = new HashSet<>();
        List<Delta> deltas = new ArrayList<>();
        Map<Page, byte[]> replacements = new HashMap<>();
        for (Update u : updates) {
            if (!seen.add(u.key)) throw new IllegalArgumentException("Duplicate cohort page");
            Page p = require(u.key);
            if (u.expectedRevision != p.revision || u.raw.length != PAGE_BYTES) {
                throw new IllegalArgumentException("Native page revision or extent mismatch");
            }
            Difference diff=checkedDifference(p.raw,u.raw,p.mutable,-1,-1);
            if(diff.changed()==0)continue;
            if (p.revision == Long.MAX_VALUE) throw new IllegalStateException("Native page revision exhausted");
            List<Patch> patches=diff.patches();
            deltas.add(new Delta(u.key, p.mapId, p.revision, p.revision + 1, patches));
            replacements.put(p, u.raw);
        }
        if (deltas.isEmpty()) return List.of();
        List<Delta> immutable = List.copyOf(deltas);
        sink.send(immutable);
        // Actual native sink now accepted. Commit local shadow/revisions together.
        replacements.forEach((p, raw) -> { p.raw = raw.clone(); p.revision++; });
        return immutable;
    }

    /**
     * Fast event path: the source producer already knows dirty raw byte
     * rectangles. Validate just those bytes (not a full map scan) and carry
     * their native rectangles in one cohort. Rectangles must not overlap.
     */
    public synchronized List<Delta> publishSparse(String expectedPackSha1, List<SparseUpdate> updates, Sink sink)
            throws Exception {
        if (!packSha1.equals(expectedPackSha1)) throw new IllegalArgumentException("Renderer pack identity mismatch");
        Objects.requireNonNull(sink);
        Set<String> seen = new HashSet<>();
        List<Delta> deltas = new ArrayList<>();
        for (SparseUpdate u : updates) {
            if (!seen.add(u.key)) throw new IllegalArgumentException("Duplicate cohort page");
            Page p = require(u.key);
            if (u.expectedRevision != p.revision) throw new IllegalArgumentException("Native page revision mismatch");
            BitSet touched = new BitSet(PAGE_BYTES);
            List<Patch> changes = new ArrayList<>();
            for (Patch patch : u.patches) {
                boolean different = false;
                for (int row = 0; row < patch.height; row++) {
                    int at = (patch.y + row) * WIDTH + patch.x;
                    for (int col = 0; col < patch.width; col++) {
                        int i = at + col;
                        if (touched.get(i)) throw new IllegalArgumentException("Overlapping native raw rectangles");
                        touched.set(i);
                        if (p.raw[i] != patch.colors[row * patch.width + col]) {
                            if (!p.mutable.get(i)) throw new IllegalArgumentException("Immutable native program/material byte changed");
                            different = true;
                        }
                    }
                }
                if (different) changes.add(patch);
            }
            if (!changes.isEmpty()) {
                if (p.revision == Long.MAX_VALUE) throw new IllegalStateException("Native page revision exhausted");
                deltas.add(new Delta(u.key, p.mapId, p.revision, p.revision + 1, changes));
            }
        }
        if (deltas.isEmpty()) return List.of();
        List<Delta> immutable = List.copyOf(deltas);
        sink.send(immutable);
        for (Delta delta : immutable) {
            Page p = require(delta.key);
            for (Patch patch : delta.patches) {
                for (int y = 0; y < patch.height; y++) {
                    System.arraycopy(patch.colors, y * patch.width, p.raw,
                            (patch.y + y) * WIDTH + patch.x, patch.width);
                }
            }
            p.revision++;
        }
        return immutable;
    }

    /** One exact difference pass. Whole unchanged rows use the JDK native
     * vectorized mismatch path; changed bytes are checked against the source
     * lease while producing deterministic native rectangles. No second full
     * page scan and no source geometry/material calculation. */
    record Difference(int changed,int observed,List<Patch> patches){}
    static List<Patch> patches(byte[] before,byte[] after){return checkedDifference(before,after,null,-1,-1).patches();}
    static Difference checkedDifference(byte[] before,byte[] after,BitSet mutable,int observedStart,int observedEnd){
        if(before.length!=PAGE_BYTES||after.length!=PAGE_BYTES||observedStart < -1||observedEnd < -1||observedEnd>PAGE_BYTES||observedStart>observedEnd)throw new IllegalArgumentException("Native map page extent");
        int changed=0,observed=0;
        List<Rect> rows = new ArrayList<>();
        Rect all = null;
        for (int y = 0; y < WIDTH; y++) {
            int base=y*WIDTH,min=Arrays.mismatch(before,base,base+WIDTH,after,base,base+WIDTH),max=-1;
            if(min<0)continue;
            for(int x=min;x<WIDTH;x++)if(before[base+x]!=after[base+x]){
                int i=base+x;if(mutable!=null&&!mutable.get(i))throw new IllegalArgumentException("Immutable native program/material byte changed");
                changed++;if(i>=observedStart&&i<observedEnd)observed++;max=x;
            }
            Rect row = new Rect(min, y, max + 1, y + 1);
            all = all == null ? row : all.union(row);
            if (!rows.isEmpty()) {
                Rect prior = rows.getLast(), merged = prior.union(row);
                if (merged.cost() <= prior.cost() + row.cost()) {
                    rows.set(rows.size() - 1, merged);
                    continue;
                }
            }
            rows.add(row);
        }
        if(all==null)return new Difference(0,0,List.of());
        int sum = rows.stream().mapToInt(Rect::cost).sum();
        if (all.cost() <= sum) rows = List.of(all);
        List<Patch> result = new ArrayList<>(rows.size());
        for (Rect r : rows) {
            int w = r.x1 - r.x0, h = r.y1 - r.y0;
            byte[] colors = new byte[w * h];
            for (int y = 0; y < h; y++) {
                System.arraycopy(after, (r.y0 + y) * WIDTH + r.x0, colors, y * w, w);
            }
            result.add(new Patch(r.x0, r.y0, w, h, colors));
        }
        return new Difference(changed,observed,List.copyOf(result));
    }
}
