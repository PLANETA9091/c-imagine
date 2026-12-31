package dev.cim.f2v;

import java.security.*;
import java.util.*;

/** Original CIJ1/GIK3 CIGA private actor source frames. Exact source bank
 * and raw VM inputs only; no server solved geometry, pose or light output.
 * Complete actor parts update atomically, on existing native map IDs.
 * GIK3 material-only is not production visual admission. */
public final class NativeCompactActorCohort {
    private static final long U32=0xffffffffL;
    private static final int CIGA=10000,FOOT=15600,MAP=16384;
    public record Actor(UUID sourceUUID,UUID sourceLifetime,int nativeTypeId,int sourceRuntimeId){
        public Actor {Objects.requireNonNull(sourceUUID);Objects.requireNonNull(sourceLifetime);
            if(nativeTypeId<0||nativeTypeId>1_999_999||sourceRuntimeId<0)throw new IllegalArgumentException("Invalid original actor identity");}
    }
    public record Expected(Actor actor,int part,int sourceFrame,long sourceEpoch,String nativeMapSHA256,String originalNeutralBankSHA256,
                           int immutableGeometryBytes,String immutableOriginalPoseProgramsSHA256,long[] sourceClientClock,long rawLightPackedUV2,long sourceBindingPrefix){
        public Expected{Objects.requireNonNull(actor);
            for(String s:List.of(nativeMapSHA256,originalNeutralBankSHA256,immutableOriginalPoseProgramsSHA256))
                if(s==null||!s.matches("[0-9a-f]{64}"))throw new IllegalArgumentException("Original source actor digest");
            if(part<0||part>=8||sourceFrame<0||sourceEpoch<1||sourceEpoch>U32||immutableGeometryBytes<170||immutableGeometryBytes>CIGA||
                sourceClientClock.length!=4||sourceBindingPrefix<=0||sourceBindingPrefix>U32)throw new IllegalArgumentException("Original actor receipt domain");
            sourceClientClock=sourceClientClock.clone();
        }
        @Override public long[] sourceClientClock(){return sourceClientClock.clone();}
    }
    public static final class Frame {
        private final Expected expected;private final byte[] raw;private final long[] header,footer,state;private final int[] mutable;
        private Frame(Expected e,byte[] raw,long[] h,long[] f,long[] s){
            expected=e;this.raw=raw.clone();header=h.clone();footer=f.clone();state=s.clone();
            mutable=new int[]{CIGA+26*5,CIGA+27*5,CIGA+30*5,CIGA+32*5,(int)h[12],(int)h[15],
                FOOT+6*5,FOOT+7*5,FOOT+37*5,FOOT+38*5,FOOT+39*5,FOOT+40*5};
        }
        public Expected expected(){return expected;}
        public int partCount(){return (int)header[3];}
        public byte[] snapshot(){return raw.clone();}
        public int[] mutableRanges(){return mutable.clone();}
    }
    public record Input(String key,Frame frame){public Input{Objects.requireNonNull(key);Objects.requireNonNull(frame);if(key.isEmpty())throw new IllegalArgumentException("Empty original actor page key");}}
    public record Result(int pages,int changedSymbols,int nativeRectangles,int nativePatchBytes,long sourceEpoch){}
    @FunctionalInterface public interface Sink{
        long[] publish(String packSha1,String[] keys,long[] expectedRevisions,int[][] rectangles,byte[][][] bytes)throws Exception;
    }
    private final String pack;
    private final Thread owner=Thread.currentThread();
    private final LinkedHashMap<String,Frame> current=new LinkedHashMap<>();
    private final HashMap<String,Long> revisions=new HashMap<>();
    private boolean uncertain,retired,publishing;
    public NativeCompactActorCohort(String packSha1,List<Input> initial){
        if(packSha1==null||!packSha1.matches("[0-9a-f]{40}")||initial.isEmpty()||initial.size()>256)throw new IllegalArgumentException("Original actor group pack/extent");
        pack=packSha1;
        for(var i:initial){if(current.putIfAbsent(i.key,i.frame)!=null)throw new IllegalArgumentException("Duplicate original actor page");revisions.put(i.key,0L);}
        complete(initial);
    }
    public Map<String,Frame> frames(){live();return Collections.unmodifiableMap(new LinkedHashMap<>(current));}
    public void retire(){if(Thread.currentThread()!=owner||publishing)throw new IllegalStateException("Original actor group cannot retire during publication");retired=true;}
    private void live(){if(Thread.currentThread()!=owner||uncertain||retired||publishing)throw new IllegalStateException("Original actor cohort inactive, busy or requires exact fresh rebind");}
    private static void complete(List<Input> inputs){
        Map<Actor,Frame> origin=new HashMap<>();Map<Actor,BitSet> parts=new HashMap<>();
        for(var i:inputs){
            Frame f=i.frame;Actor a=f.expected.actor;Frame initial=origin.putIfAbsent(a,f);var bits=parts.computeIfAbsent(a,k->new BitSet());
            if(bits.get(f.expected.part)||initial!=null&&(initial.partCount()!=f.partCount()||initial.expected.sourceEpoch!=f.expected.sourceEpoch||
                initial.expected.sourceFrame!=f.expected.sourceFrame||!Arrays.equals(initial.state,f.state)))
                throw new IllegalArgumentException("Partial or mixed original actor state/parts");
            bits.set(f.expected.part);
        }
        for(var e:origin.entrySet())if(parts.get(e.getKey()).cardinality()!=e.getValue().partCount())throw new IllegalArgumentException("Original actor group missing part(s)");
    }
    /** Publish full authenticated new source actor frames as sparse map
     * rectangles. No geometry bytes or immutable VM word may change. The
     * complete acknowledgement is validated before any local revision moves. */
    public Result publish(List<Input> updates,Sink sink)throws Exception{
        live();Objects.requireNonNull(sink);if(updates.isEmpty()||updates.size()>current.size())throw new IllegalArgumentException("Original actor update group extent");
        var list=List.copyOf(updates);complete(list);
        Set<String> seen=new HashSet<>();List<String> keys=new ArrayList<>();List<Long> prior=new ArrayList<>();List<int[]> rectangles=new ArrayList<>();List<byte[][]> bytes=new ArrayList<>();
        long maxEpoch=0;int changed=0,patchCount=0,patchBytes=0;
        for(var i:list){
            var before=current.get(i.key);var next=i.frame;var e=next.expected;
            if(before==null||!seen.add(i.key)||!before.expected.actor.equals(e.actor)||before.expected.part!=e.part||
                e.sourceEpoch<=before.expected.sourceEpoch||e.sourceFrame<=before.expected.sourceFrame||
                !e.originalNeutralBankSHA256.equals(before.expected.originalNeutralBankSHA256)||
                !e.immutableOriginalPoseProgramsSHA256.equals(before.expected.immutableOriginalPoseProgramsSHA256)||!Arrays.equals(before.mutable,next.mutable))
                throw new IllegalArgumentException("Stale/wrong original actor raw program or part");
            BitSet mutable=new BitSet(MAP);for(int j=0;j<before.mutable.length;j+=2)mutable.set(before.mutable[j],before.mutable[j+1]);
            for(int j=0;j<MAP;j++)if(before.raw[j]!=next.raw[j]){
                if(!mutable.get(j))throw new IllegalArgumentException("Original actor immutable bank or source identity changed");changed++;
            }
            List<NativeRenderPageSession.Patch> patches=NativeRenderPageSession.patches(before.raw,next.raw);
            if(patches.isEmpty())throw new IllegalArgumentException("Original actor advancing frame has no raw change");
            int[] coords=new int[patches.size()*4];byte[][] raw=new byte[patches.size()][];
            for(int j=0;j<patches.size();j++){var p=patches.get(j);coords[4*j]=p.x();coords[4*j+1]=p.y();coords[4*j+2]=p.width();coords[4*j+3]=p.height();raw[j]=p.colors();patchBytes+=raw[j].length;}
            keys.add(i.key);prior.add(revisions.get(i.key));rectangles.add(coords);bytes.add(raw);patchCount+=patches.size();maxEpoch=Math.max(maxEpoch,e.sourceEpoch);
        }
        // Every affected actor must update its existing complete group, not
        // substitute a new actor with the same logical map key.
        publishing=true;
        try{
            long[] expected=prior.stream().mapToLong(Long::longValue).toArray();
            long[] ack=sink.publish(pack,keys.toArray(String[]::new),expected,rectangles.toArray(int[][]::new),bytes.toArray(byte[][][]::new));
            if(ack==null||ack.length!=keys.size())throw new IllegalStateException("Original actor map transport acknowledgement extent");
            for(int i=0;i<ack.length;i++)if(ack[i]!=expected[i]+1)throw new IllegalStateException("Original actor map transport acknowledgement revision");
            for(int i=0;i<ack.length;i++){current.put(keys.get(i),list.get(i).frame);revisions.put(keys.get(i),ack[i]);}
            return new Result(keys.size(),changed,patchCount,patchBytes,maxEpoch);
        }catch(Exception e){uncertain=true;throw e;}finally{publishing=false;}
    }
    /** Authenticate one original source part against the compiler's full
     * map receipt plus the actual independently captured neutral bank. */
    public static Frame admit(byte[] raw,byte[] palette,byte[] neutral,Expected expected){
        if(raw.length!=MAP||neutral.length!=MAP||palette.length!=192||!hash(raw).equals(expected.nativeMapSHA256)||
            !hash(neutral).equals(expected.originalNeutralBankSHA256))throw new IllegalArgumentException("Original actor full source map digest");
        if(!Arrays.equals(raw,0,expected.immutableGeometryBytes,neutral,0,expected.immutableGeometryBytes))throw new IllegalArgumentException("Original actor immutable neutral geometry changed");
        int[] inverse=new int[256];Arrays.fill(inverse,-1);
        for(int i=0;i<palette.length;i++){int v=palette[i]&255;if(inverse[v]!=-1)throw new IllegalArgumentException("Original actor duplicate native palette");inverse[v]=i;}
        for(byte b:raw)if(inverse[b&255]<0)throw new IllegalArgumentException("Original actor native map outside palette");
        long[] f=words(raw,inverse,FOOT,40),h=words(raw,inverse,CIGA,32),geometry=words(raw,inverse,0,34);
        if(geometry[0]!=0x43494a31L||geometry[1]!=1||geometry[22]!=expected.immutableGeometryBytes||geometry[33]!=fnv(geometry,33)||
            f[0]!=0x4349474bL||f[1]!=3||f[33]!=3||f[34]!=1||f[38]!=CIGA||f[39]!=fnv(f,39)||f[2]!=geometry[23]||f[3]!=geometry[26]||f[4]!=geometry[24]||f[5]!=geometry[25]||f[6]!=expected.sourceEpoch||f[37]!=expected.sourceBindingPrefix||
            f[29]!=0||f[30]!=Integer.toUnsignedLong(Float.floatToRawIntBits(.1f))||f[31]!=1||f[32]!=2)
            throw new IllegalArgumentException("Original actor source geometry/footer");
        for(int j=11;j<29;j++)if(f[j]!=0)throw new IllegalArgumentException("Server solved actor transform is forbidden");
        if(h[0]!=0x43494741L||h[1]!=1||h[31]!=fnv(h,31)||h[2]!=expected.part||h[3]<1||h[3]>8||h[2]>=h[3]||
            h[4]!=CIGA+160||h[5]!=h[4]+h[3]*45||h[6]<1||h[6]>128||h[8]>=h[6]||h[9]!=h[5]+20*h[6]||
            h[10]<1||h[10]>128||h[12]!=h[9]+20*h[10]||h[13]!=h[12]+405||h[14]!=h[13]+75||h[15]!=h[14]+110||h[15]>15000||
            h[24]!=(long)expected.actor.nativeTypeId+1||h[24]!=f[36]||h[26]!=f[6]||h[27]!=f[4]||h[28]==0||h[29]==0||h[30]!=f[37]||
            !uuid(h,16).equals(expected.actor.sourceLifetime)||!uuid(f,7).equals(expected.actor.sourceLifetime)||!uuid(h,20).equals(expected.actor.sourceUUID))
            throw new IllegalArgumentException("Original actor source header/identity");
        if(!hash(Arrays.copyOfRange(raw,(int)h[4],(int)h[12])).equals(expected.immutableOriginalPoseProgramsSHA256))throw new IllegalArgumentException("Original actor neutral pose program digest");
        long[] rest=words(raw,inverse,(int)h[4],(int)h[3]*9),scalar=words(raw,inverse,(int)h[5],(int)h[6]*4),pose=words(raw,inverse,(int)h[9],(int)h[10]*4),
            state=words(raw,inverse,(int)h[12],81),dir=words(raw,inverse,(int)h[13],15),env=words(raw,inverse,(int)h[14],22);
        if(fnv(rest,rest.length)!=h[25]||fnv(scalar,scalar.length)!=h[7]||fnv(pose,pose.length)!=h[11]||state[80]!=fnv(state,80)||
            !uuid(state,9).equals(expected.actor.sourceUUID)||!uuid(state,13).equals(expected.actor.sourceLifetime)||
            !Arrays.equals(Arrays.copyOf(state,4),expected.sourceClientClock)||state[6]!=expected.rawLightPackedUV2||
            state[0]>0x7fffffffL||state[1]==0||state[2]==0||state[4]>7||(state[4]&4)==0||state[5]==1||state[5]>2||
            state[6]>0x00f000f0L||(state[6]&0xff0fff0fL)!=0||state[7]!=655360||state[8]!=U32||state[38]<1||state[38]>32||
            ((state[4]&1)!=0)!=(state[5]==0)||state[79]>1)
            throw new IllegalArgumentException("Original actor raw state or pose program");
        for(int j=39+(int)state[38];j<75;j++)if(state[j]!=0)throw new IllegalArgumentException("Original actor excess scalar state");
        if(state[5]!=2)for(int j=75;j<78;j++)if(state[j]!=0)throw new IllegalArgumentException("Original actor invalid raw context");
        if(dir[0]!=0x43494c44L||dir[1]!=1||!uuid(dir,2).equals(expected.actor.sourceLifetime)||dir[14]!=fnv(dir,14)||dir[12]==0||dir[13]==0||
            env[0]!=0x43494c4dL||env[1]!=1||env[2]!=1||env[19]!=dir[13]||env[21]!=fnv(env,21))
            throw new IllegalArgumentException("Original actor same-frame original light binding");
        return new Frame(expected,raw,h,f,state);
    }
    private static UUID uuid(long[] w,int at){return new UUID((w[at]<<32)|w[at+1],(w[at+2]<<32)|w[at+3]);}
    private static long[] words(byte[] raw,int[] inverse,int at,int count){if(at<0||count<0||at+count*5>raw.length)throw new IllegalArgumentException("Original actor word extent");long[] out=new long[count];
        for(int i=0;i<count;i++){for(int j=0;j<5;j++)out[i]=out[i]*192+inverse[raw[at+i*5+j]&255];if(out[i]>U32)throw new IllegalArgumentException("Original actor word overflow");}return out;}
    private static long fnv(long[] w,int count){long h=0x811c9dc5L;for(int i=0;i<count;i++)h=((h^w[i])*0x01000193L)&U32;return h;}
    private static String hash(byte[] bytes){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));}catch(NoSuchAlgorithmException e){throw new AssertionError(e);}}
}
