package dev.cim.f2v;
import java.security.*;
import java.util.*;

/** Original source GIK4/CGT4-v3 raw neighbor update transport. Immutable
 * source mesh/material/selector/property relations never change; only the
 * raw original source 5³ halo and source revision/receipt hashes can change.
 * All affected pages publish one atomic native cohort, with no server
 * selected connected texture, no pack reload or entity replacement.
 * Current admitted source scope is private opaque material diagnostic. */
public final class NativeGikConnectedContextCohort {
    private static final long U32=0xffffffffL;
    public record Identity(UUID sourceLifetime,String sourceRegistryGeneration,int sourceRoot){
        public Identity{Objects.requireNonNull(sourceLifetime);if(sourceRegistryGeneration==null||!sourceRegistryGeneration.matches("[0-9a-f]{64}")||sourceRoot<1||sourceRoot>131071)
            throw new IllegalArgumentException("Invalid original CT source scope");}
    }
    public record Expected(Identity identity,String nativeMapSHA256,String rawContextSHA256,String immutablePrefixSHA256,
                           long sourceRevision,int staticBankEnd,int runtimeEnd,int rawHaloOffset){
        public Expected{Objects.requireNonNull(identity);
            for(String s:List.of(nativeMapSHA256,rawContextSHA256,immutablePrefixSHA256))if(s==null||!s.matches("[0-9a-f]{64}"))throw new IllegalArgumentException("Original source CT receipt digest");
            if(sourceRevision<1||sourceRevision>U32||staticBankEnd<170||runtimeEnd>15600||rawHaloOffset<staticBankEnd+100||rawHaloOffset+125>runtimeEnd)
                throw new IllegalArgumentException("Original CT source extent/revision");}
    }
    public static final class Frame{
        private final Expected expected;private final byte[] raw;private final int[] mutable;private final int halo;
        private Frame(Expected e,byte[] raw,int gkt,int halo){expected=e;this.raw=raw.clone();this.halo=halo;
            mutable=new int[]{gkt+80,gkt+90,gkt+95,gkt+100,halo,halo+125,15600+30,15600+35,15600+185,15600+190,15600+195,15800};}
        public Expected expected(){return expected;}
        public byte[] snapshot(){return raw.clone();}
        public int[] mutableRanges(){return mutable.clone();}
    }
    public record Input(String key,Frame frame){public Input{Objects.requireNonNull(key);Objects.requireNonNull(frame);if(key.isEmpty())throw new IllegalArgumentException("Empty original CT page key");}}
    public record Result(int pages,int rawHaloChanges,int changedSymbols,int nativeRectangles,int nativePatchBytes,long sourceRevision){}
    @FunctionalInterface public interface Sink{long[] publish(String pack,String[] keys,long[] revisions,int[][] rectangles,byte[][][] bytes)throws Exception;}
    private final String pack;
    private final Thread owner=Thread.currentThread();
    private final LinkedHashMap<String,Frame> current=new LinkedHashMap<>();
    private final Map<String,Long> revisions=new HashMap<>();
    private boolean publishing,uncertain,retired;
    public NativeGikConnectedContextCohort(String pack,List<Input> initial){
        if(pack==null||!pack.matches("[0-9a-f]{40}")||initial.isEmpty()||initial.size()>256)throw new IllegalArgumentException("Original CT group pack/extent");
        this.pack=pack;completeScope(initial);
        for(var i:initial){if(current.putIfAbsent(i.key,i.frame)!=null)throw new IllegalArgumentException("Duplicate original CT source page");revisions.put(i.key,0L);}
    }
    public Map<String,Frame> frames(){live();return Collections.unmodifiableMap(new LinkedHashMap<>(current));}
    public void retire(){if(Thread.currentThread()!=owner||publishing)throw new IllegalStateException("Cannot release source CT group during publication");retired=true;}
    private void live(){if(Thread.currentThread()!=owner||publishing||uncertain||retired)throw new IllegalStateException("Original CT group inactive or needs exact source resync");}
    private static void completeScope(List<Input> rows){
        var a=rows.getFirst().frame.expected;
        for(var i:rows){var b=i.frame.expected;if(a.sourceRevision!=b.sourceRevision||!a.identity.sourceLifetime.equals(b.identity.sourceLifetime)||
            !a.identity.sourceRegistryGeneration.equals(b.identity.sourceRegistryGeneration))throw new IllegalArgumentException("Mixed source CT revision/lifetime/registry");}
    }
    public Result publish(List<Input> next,Sink sink)throws Exception{
        live();Objects.requireNonNull(sink);
        if(next.isEmpty()||next.size()!=current.size())throw new IllegalArgumentException("Incomplete affected original CT native cohort");
        var rows=List.copyOf(next);completeScope(rows);Set<String> seen=new HashSet<>();
        List<String> keys=new ArrayList<>();List<Long> prior=new ArrayList<>();List<int[]> rectangles=new ArrayList<>();List<byte[][]> bytes=new ArrayList<>();
        int changed=0,rawHalo=0,patchCount=0,patchBytes=0;
        for(var i:rows){
            var before=current.get(i.key);var a=i.frame.expected;
            if(before==null||!seen.add(i.key)||!before.expected.identity.equals(a.identity)||a.sourceRevision<=before.expected.sourceRevision||
                !before.expected.immutablePrefixSHA256.equals(a.immutablePrefixSHA256)||!Arrays.equals(before.mutable,i.frame.mutable))
                throw new IllegalArgumentException("Original CT immutable source bank or revision changed");
            BitSet mutable=new BitSet(16384);for(int j=0;j<before.mutable.length;j+=2)mutable.set(before.mutable[j],before.mutable[j+1]);
            for(int j=0;j<16384;j++)if(before.raw[j]!=i.frame.raw[j]){
                if(!mutable.get(j))throw new IllegalArgumentException("Original CT source immutable data changed; explicit rebind required");changed++;
                if(j>=before.halo&&j<before.halo+125)rawHalo++;
            }
            List<NativeRenderPageSession.Patch> patch=NativeRenderPageSession.patches(before.raw,i.frame.raw);
            if(patch.isEmpty())throw new IllegalArgumentException("Advancing original source revision with no raw receipt changes");
            int[] coords=new int[patch.size()*4];byte[][] raw=new byte[patch.size()][];
            for(int j=0;j<patch.size();j++){var p=patch.get(j);coords[4*j]=p.x();coords[4*j+1]=p.y();coords[4*j+2]=p.width();coords[4*j+3]=p.height();raw[j]=p.colors();patchBytes+=raw[j].length;}
            keys.add(i.key);prior.add(revisions.get(i.key));rectangles.add(coords);bytes.add(raw);patchCount+=patch.size();
        }
        publishing=true;
        try{
            long[] expected=prior.stream().mapToLong(Long::longValue).toArray();
            long[] ack=sink.publish(pack,keys.toArray(String[]::new),expected,rectangles.toArray(int[][]::new),bytes.toArray(byte[][][]::new));
            if(ack==null||ack.length!=keys.size())throw new IllegalStateException("Original CT atomic native ACK extent");
            for(int i=0;i<ack.length;i++)if(ack[i]!=expected[i]+1)throw new IllegalStateException("Original CT atomic native ACK revision");
            for(int i=0;i<ack.length;i++){current.put(keys.get(i),rows.get(i).frame);revisions.put(keys.get(i),ack[i]);}
            return new Result(keys.size(),rawHalo,changed,patchCount,patchBytes,rows.getFirst().frame.expected.sourceRevision);
        }catch(Exception e){uncertain=true;throw e;}finally{publishing=false;}
    }
    /** Strict original source compiler map receipt, source static mesh and
     * per-root immutable raw relation/catalog/halo extent. No source-selected
     * tile or render geometry is received from the current source edit. */
    public static Frame admit(byte[] raw,byte[] palette,Expected e){
        if(raw.length!=16384||palette.length!=192||!hash(raw).equals(e.nativeMapSHA256))throw new IllegalArgumentException("Original source CT map digest");
        int[] inv=new int[256];Arrays.fill(inv,-1);for(int i=0;i<palette.length;i++){int b=palette[i]&255;if(inv[b]!=-1)throw new IllegalArgumentException("Original CT palette duplicate");inv[b]=i;}
        for(byte b:raw)if(inv[b&255]<0)throw new IllegalArgumentException("Original CT outside actual native palette");
        byte[] prefixSymbols=new byte[e.staticBankEnd];for(int i=0;i<prefixSymbols.length;i++)prefixSymbols[i]=(byte)inv[raw[i]&255];
        if(!hash(prefixSymbols).equals(e.immutablePrefixSHA256))throw new IllegalArgumentException("Original source logical CT immutable prefix digest");
        var h=words(raw,inv,0,34);var f=words(raw,inv,15600,40);
        if(h[0]!=0x43494a31L||h[1]!=1||h[33]!=fnv(h,33)||h[22]<170||h[22]+80>e.staticBankEnd||h[3]%2!=0||f[0]!=0x4349474bL||f[1]!=4||f[33]!=4||f[34]!=1||f[32]!=1||f[29]!=1||
            f[39]!=fnv(f,39)||f[2]!=h[23]||f[3]!=h[26]||f[4]!=h[24]||f[5]!=h[25]||
            f[2]!=prefix(e.identity.sourceRegistryGeneration)||f[6]!=e.sourceRevision||f[36]!=e.identity.sourceRoot||
            f[37]!=prefix(e.rawContextSHA256)||f[38]!=e.staticBankEnd||!uuid(f,7).equals(e.identity.sourceLifetime))
            throw new IllegalArgumentException("Original CT source CIJ1/GIK4 header/scope");
        int start=e.staticBankEnd;long[] a=words(raw,inv,start,20),b=words(raw,inv,(int)h[22],16);
        if(a[0]!=0x43475434L||a[1]!=3||a[2]!=h[22]||a[3]!=start||a[4]!=f[36]||a[5]<1||a[5]>16||a[6]!=1||
            a[8]!=start+100||a[9]<19||a[9]>64||a[10]!=a[8]+a[9]||a[11]!=a[10]+48||a[12]<40||a[12]>4000||
            a[13]!=a[11]+a[12]||a[13]!=e.rawHaloOffset||a[14]!=a[13]+125||a[15]!=e.runtimeEnd||a[14]>=a[15]||
            a[16]!=f[37]||a[17]!=f[6]||a[18]<=a[14]||a[18]>=a[15]||a[19]!=fnv(a,19)||
            b[0]!=0x43495443L||b[1]!=2||b[2]==0||b[5]*2!=h[3]||b[6]!=h[22]+80||b[7]!=b[6]+6*b[5]||b[8]>=192||
            b[9]!=start||b[7]+25*b[8]>b[9]||b[10]!=f[3]||b[11]==0||b[12]!=0||b[13]!=0||b[14]!=0||b[15]!=fnv(b,15))
            throw new IllegalArgumentException("Original source CT static rule/halo extent");
        int factAt=(int)a[11],halo=(int)a[13];
        long[] facts=words(raw,inv,factAt,8);
        if(facts[0]!=0x434643L||facts[1]!=1||facts[2]<1||facts[2]>=191||facts[5]!=40+12*facts[2]||facts[6]!=facts[5]+4*facts[3]||
            facts[7]!=facts[6]+18*facts[4]||facts[7]!=a[12])throw new IllegalArgumentException("Original CT packed source fact table");
        int center=inv[raw[halo+62]&255];
        for(int i=0;i<125;i++){int k=inv[raw[halo+i]&255];if(k>=facts[2]&&k!=191)throw new IllegalArgumentException("Original raw CT halo state not admitted; must rebind new fact");}
        if(center>=facts[2]||(words(raw,inv,factAt+40+12*center,1)[0]&131071)!=e.identity.sourceRoot)throw new IllegalArgumentException("Original CT source root fact mismatch");
        return new Frame(e,raw,start,halo);
    }
    private static long prefix(String s){return Long.parseUnsignedLong(s.substring(0,8),16);}
    private static UUID uuid(long[] w,int i){return new UUID((w[i]<<32)|w[i+1],(w[i+2]<<32)|w[i+3]);}
    private static long[] words(byte[] raw,int[] inv,int at,int n){
        if(at<0||n<0||at+n*5>raw.length)throw new IllegalArgumentException("Original CT word extent");
        long[] out=new long[n];for(int i=0;i<n;i++){for(int j=0;j<5;j++){int d=inv[raw[at+5*i+j]&255];if(d<0)throw new IllegalArgumentException("Invalid original CT symbol");out[i]=out[i]*192+d;}if(out[i]>U32)throw new IllegalArgumentException("Original CT source word overflow");}return out;
    }
    private static long fnv(long[] w,int n){long h=0x811c9dc5L;for(int i=0;i<n;i++)h=((h^w[i])*0x1000193L)&U32;return h;}
    private static String hash(byte[] b){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}catch(NoSuchAlgorithmException e){throw new AssertionError(e);}}
}
