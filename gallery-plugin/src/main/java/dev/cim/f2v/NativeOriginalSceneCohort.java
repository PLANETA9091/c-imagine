package dev.cim.f2v;
import java.util.*;

/** One authenticated original source scene frame across multiple different
 * compiled object render contracts. No per-object-type dispatch: admission
 * adapters prove the original wire, then every model and attachment follows
 * this shared immutable-program + raw-state native transport. Private visible
 * geometry diagnostics until actual original layer/light coverage is proven. */
public final class NativeOriginalSceneCohort {
    public static final class Page{
        private final NativeCompactActorCohort.Actor actor;private final int part,partCount,attachmentKind,frame;private final long layerItem;
        private final long[] sourceClock;private final byte[] raw;private final int[] mutable;private final String digest;
        private Page(NativeCompactActorCohort.Actor a,int p,int count,int kind,long item,int f,long[] clock,byte[] raw,int[] mut,String digest){
            actor=a;part=p;partCount=count;attachmentKind=kind;layerItem=item;frame=f;sourceClock=clock.clone();this.raw=raw.clone();mutable=mut.clone();this.digest=digest;
        }
        public NativeCompactActorCohort.Actor actor(){return actor;}
        public int sourceFrame(){return frame;}
        public String originalMapSHA256(){return digest;}
        public byte[] snapshot(){return raw.clone();}
        public int[] mutableRanges(){return mutable.clone();}
    }
    public static Page originalPart(NativeCompactActorCohort.Frame f){
        var e=f.expected();return new Page(e.actor(),e.part(),f.partCount(),0,0,e.sourceFrame(),e.sourceClientClock(),f.snapshot(),f.mutableRanges(),e.nativeMapSHA256());
    }
    public static Page originalTypedPart(NativeGikExtendedActorAdmission.Frame f){
        var e=f.expected();return new Page(e.actor(),e.part(),f.partCount(),e.attachmentKind(),f.originalLayerItemId(),e.sourceFrame(),e.sourceClientClock(),f.snapshot(),f.mutableRanges(),e.nativeMapSHA256());
    }
    public record Input(String key,Page page){public Input{Objects.requireNonNull(key);Objects.requireNonNull(page);if(key.isEmpty())throw new IllegalArgumentException("Empty original scene page key");}}
    public record Result(int pages,int changedSymbols,int rectangles,int nativePatchBytes,int sourceFrame){}
    @FunctionalInterface public interface Sink{long[] publish(String pack,String[] keys,long[] revisions,int[][] rectangles,byte[][][] bytes)throws Exception;}
    private final String pack;
    private final Map<NativeCompactActorCohort.Actor,Integer> attachmentCounts;
    private final Thread owner=Thread.currentThread();
    private final LinkedHashMap<String,Page> pages=new LinkedHashMap<>();
    private final Map<String,Long> revisions=new HashMap<>();
    private boolean publishing,retired,uncertain;
    public NativeOriginalSceneCohort(String pack,List<Input> initial,Map<NativeCompactActorCohort.Actor,Integer> exactOriginalAttachmentCounts){
        if(pack==null||!pack.matches("[0-9a-f]{40}")||initial.isEmpty()||initial.size()>256)throw new IllegalArgumentException("Original source scene group extent");
        this.pack=pack;attachmentCounts=Map.copyOf(exactOriginalAttachmentCounts);complete(initial);
        for(var i:initial){if(pages.putIfAbsent(i.key,i.page)!=null)throw new IllegalArgumentException("Duplicate source scene key");revisions.put(i.key,0L);}
    }
    public Map<String,Page> frames(){live();return Collections.unmodifiableMap(new LinkedHashMap<>(pages));}
    public void retire(){if(Thread.currentThread()!=owner||publishing)throw new IllegalStateException("Cannot release source scene during publication");retired=true;}
    private void live(){if(Thread.currentThread()!=owner||retired||uncertain||publishing)throw new IllegalStateException("Original source scene needs fresh exact source bind");}
    private record Layer(int kind,int parent,long item){}
    private void complete(List<Input> rows){
        var first=rows.getFirst().page;
        Map<NativeCompactActorCohort.Actor,BitSet> body=new HashMap<>();
        Map<NativeCompactActorCohort.Actor,Integer> bodyCount=new HashMap<>();
        Map<NativeCompactActorCohort.Actor,Set<Layer>> layers=new HashMap<>();
        for(var i:rows){
            Page p=i.page;
            if(p.frame!=first.frame||!p.actor.sourceLifetime().equals(first.actor.sourceLifetime())||
                !Arrays.equals(p.sourceClock,1,4,first.sourceClock,1,4))throw new IllegalArgumentException("Mixed original scene frame/source clock/lifetime");
            var n=bodyCount.putIfAbsent(p.actor,p.partCount);if(n!=null&&n!=p.partCount)throw new IllegalArgumentException("Mixed original model part count");
            if(p.attachmentKind==0){var seen=body.computeIfAbsent(p.actor,k->new BitSet());if(seen.get(p.part))throw new IllegalArgumentException("Duplicate original body part");seen.set(p.part);}
            else if(!layers.computeIfAbsent(p.actor,k->new HashSet<>()).add(new Layer(p.attachmentKind,p.part,p.layerItem)))throw new IllegalArgumentException("Duplicate original attached render layer");
        }
        if(!attachmentCounts.keySet().equals(bodyCount.keySet()))throw new IllegalArgumentException("Missing original source object(s)");
        for(var e:bodyCount.entrySet()){
            var b=body.get(e.getKey());int n=attachmentCounts.get(e.getKey());
            if(b==null||b.cardinality()!=e.getValue()||n<0||layers.getOrDefault(e.getKey(),Set.of()).size()!=n)throw new IllegalArgumentException("Missing original source model/attachment page(s)");
        }
    }
    public Result publish(List<Input> input,Sink sink)throws Exception{
        live();Objects.requireNonNull(sink);
        if(input.size()!=pages.size()||input.isEmpty())throw new IllegalArgumentException("Original scene source frame incomplete");
        var rows=List.copyOf(input);complete(rows);
        Set<String> seen=new HashSet<>();List<String> keys=new ArrayList<>();List<Long> prior=new ArrayList<>();List<int[]> coords=new ArrayList<>();List<byte[][]> bytes=new ArrayList<>();
        int changed=0,patches=0,wire=0;
        for(var i:rows){
            Page a=pages.get(i.key),b=i.page;
            if(a==null||!seen.add(i.key)||!a.actor.equals(b.actor)||a.part!=b.part||a.partCount!=b.partCount||a.attachmentKind!=b.attachmentKind||
                a.layerItem!=b.layerItem||b.frame<=a.frame||!Arrays.equals(a.mutable,b.mutable))throw new IllegalArgumentException("Original source scene geometry identity or clock changed");
            BitSet mutable=new BitSet(16384);for(int j=0;j<a.mutable.length;j+=2)mutable.set(a.mutable[j],a.mutable[j+1]);
            for(int j=0;j<16384;j++)if(a.raw[j]!=b.raw[j]){
                if(!mutable.get(j))throw new IllegalArgumentException("Original source immutable model/texture/program changed; explicit bank admission required");changed++;
            }
            var p=NativeRenderPageSession.patches(a.raw,b.raw);if(p.isEmpty())throw new IllegalArgumentException("Original scene advancing frame has no source raw change");
            int[] c=new int[p.size()*4];byte[][] raw=new byte[p.size()][];
            for(int j=0;j<p.size();j++){var x=p.get(j);c[j*4]=x.x();c[j*4+1]=x.y();c[j*4+2]=x.width();c[j*4+3]=x.height();raw[j]=x.colors();wire+=raw[j].length;}
            keys.add(i.key);prior.add(revisions.get(i.key));coords.add(c);bytes.add(raw);patches+=p.size();
        }
        publishing=true;try{
            long[] expected=prior.stream().mapToLong(Long::longValue).toArray();
            long[] ack=sink.publish(pack,keys.toArray(String[]::new),expected,coords.toArray(int[][]::new),bytes.toArray(byte[][][]::new));
            if(ack==null||ack.length!=keys.size())throw new IllegalStateException("Original scene atomic frame ACK extent");
            for(int i=0;i<ack.length;i++)if(ack[i]!=expected[i]+1)throw new IllegalStateException("Original source scene ACK revision");
            for(int i=0;i<ack.length;i++){pages.put(keys.get(i),rows.get(i).page);revisions.put(keys.get(i),ack[i]);}
            return new Result(keys.size(),changed,patches,wire,rows.getFirst().page.frame);
        }catch(Exception e){uncertain=true;throw e;}finally{publishing=false;}
    }
}
