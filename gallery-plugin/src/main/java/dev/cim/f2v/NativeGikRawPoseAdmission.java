package dev.cim.f2v;
import java.nio.*;
import java.security.*;
import java.util.*;

/** Original-source GKP binary64 moving pose receipt admission. Source
 * captured-frame diagnostics only, not a live adaptive clock mapping.
 * Preserve original CIJ1 immutable geometry and authenticated GKL raw
 * optical/light input. No server solved affine matrix may enter GKP mode. */
public final class NativeGikRawPoseAdmission{
    private static final long U32=0xffffffffL;
    public record Expected(UUID scene,int sourceFrame,long logicalTick0,long logicalTick1,long phaseF32,
                           String originalGklPageSha256,String sourceGkpPageSha256,String sourcePoseProofSha256,
                           String rawEndpointsSha256,int gkpOffset,int geometryEnd,String packSha1){
        public Expected{Objects.requireNonNull(scene);
            for(String s:List.of(originalGklPageSha256,sourceGkpPageSha256,sourcePoseProofSha256,rawEndpointsSha256))
                if(s==null||!s.matches("[0-9a-f]{64}"))throw new IllegalArgumentException("Invalid authoritative original GKP digest");
            if(packSha1==null||!packSha1.matches("[0-9a-f]{40}")||sourceFrame<0||logicalTick0<0||logicalTick1!=logicalTick0+1||
                phaseF32<0||phaseF32>U32||gkpOffset<170||gkpOffset+385>15600||geometryEnd<170||geometryEnd>=gkpOffset)
                throw new IllegalArgumentException("Invalid original GKP source extent/clock");
            float phase=Float.intBitsToFloat((int)phaseF32);if(!Float.isFinite(phase)||phase<0||phase>1)throw new IllegalArgumentException("Invalid raw source partial phase");
        }
    }
    public static final class Frame{
        private final Expected expected;private final byte[] raw;
        private Frame(Expected e,byte[] raw){expected=e;this.raw=raw.clone();}
        public Expected expected(){return expected;}
        public byte[] nativeMap(){return raw.clone();}
        public int[] mutableRanges(){return new int[0];}
        public boolean liveAdaptiveClockAdmitted(){return false;}
    }
    private NativeGikRawPoseAdmission(){}
    public static Frame admit(byte[] old,byte[] raw,byte[] palette,byte[] rawEndpointBytes,byte[] originalPoseProof,Expected e){
        if(old.length!=16384||raw.length!=16384||palette.length!=192||rawEndpointBytes.length!=208||
            !hash(old).equals(e.originalGklPageSha256)||!hash(raw).equals(e.sourceGkpPageSha256)||
            !hash(originalPoseProof).equals(e.sourcePoseProofSha256)||!hash(rawEndpointBytes).equals(e.rawEndpointsSha256))
            throw new IllegalArgumentException("Original source GKP complete source scope digest");
        int[] inv=new int[256];Arrays.fill(inv,-1);for(int i=0;i<palette.length;i++){int b=palette[i]&255;if(inv[b]!=-1)throw new IllegalArgumentException("Original GKP palette duplicate");inv[b]=i;}
        for(byte b:raw)if(inv[b&255]<0)throw new IllegalArgumentException("Original GKP noncanonical map symbol");
        var mesh=words(raw,inv,0,34);
        if(mesh[0]!=0x43494a31L||mesh[1]!=1||mesh[33]!=fnv(mesh,33)||mesh[22]!=e.geometryEnd||
            !Arrays.equals(old,0,e.geometryEnd,raw,0,e.geometryEnd))throw new IllegalArgumentException("Original source immutable CIJ1 mesh changed");
        var f0=words(old,inv,15600,40);var f=words(raw,inv,15600,40);
        if(f0[0]!=0x4349474bL||f[0]!=f0[0]||f[1]!=2||f0[1]!=2||f0[33]!=2||f[33]!=2||f0[39]!=fnv(f0,39)||f[39]!=fnv(f,39)||
            !uuid(f,7).equals(e.scene)||f[2]!=mesh[23]||f[3]!=mesh[26]||f[4]!=mesh[24]||f[5]!=mesh[25])
            throw new IllegalArgumentException("Original GKP source GKL footer scope");
        for(int i=0;i<39;i++)if(i>=11&&i<29){if(f[i]!=0)throw new IllegalArgumentException("Source GKP cannot contain server solved affine");}
            else if(f0[i]!=f[i])throw new IllegalArgumentException("Original GKP modified source GKL identity");
        int gkl=(int)f[38];var h0=words(old,inv,gkl,16);var h=words(raw,inv,gkl,16);
        if(h0[14]!=7||h[14]!=15||h0[15]!=fnv(h0,15)||h[15]!=fnv(h,15)||
            h0[13]!=e.gkpOffset||h[13]!=e.gkpOffset+385||h0[13]!=h0[12]+100||h0[8]<gkl+80||h0[8]>e.gkpOffset)
            throw new IllegalArgumentException("Original source GKP sidecar range");
        for(int i=0;i<13;i++)if(h[i]!=h0[i])throw new IllegalArgumentException("Original source GKP altered GKL raw optics");
        for(int i=0;i<raw.length;i++){
            boolean allowed=(i>=gkl+65&&i<gkl+80)||(i>=e.gkpOffset&&i<e.gkpOffset+385)||
                (i>=15600+55&&i<15600+145)||(i>=15600+195&&i<15800);
            if(!allowed&&raw[i]!=old[i])throw new IllegalArgumentException("Original GKP mutated unqualified original source data");
        }
        for(int i=e.gkpOffset;i<e.gkpOffset+385;i++)if(inv[old[i]&255]!=0)throw new IllegalArgumentException("Original GKP extension overwrote admitted source data");
        long[] w=words(raw,inv,e.gkpOffset,77);
        if(w[0]!=0x43494750L||w[1]!=1||w[2]!=f[2]||w[3]!=f[6]||w[4]!=f[37]||w[5]!=f[4]||
            !uuid(w,6).equals(e.scene)||u64(w,10)!=e.logicalTick0||u64(w,12)!=e.logicalTick1||w[14]!=e.phaseF32||
            w[15]!=1||w[16]!=1||w[17]==0||w[76]!=fnv(w,76))
            throw new IllegalArgumentException("Original GKP raw clock/scene/endpoint scope");
        ByteBuffer b=ByteBuffer.allocate(208).order(ByteOrder.LITTLE_ENDIAN);
        for(int i=24;i<76;i++)b.putInt((int)w[i]);
        if(!Arrays.equals(b.array(),rawEndpointBytes))throw new IllegalArgumentException("Original GKP raw binary64 endpoint differs");
        var doubles=ByteBuffer.wrap(rawEndpointBytes).order(ByteOrder.LITTLE_ENDIAN);
        for(int i=0;i<26;i++){
            double v=doubles.getDouble();
            if(!Double.isFinite(v)||((i%13)>=7&&(i%13)<10)&&v<=0)throw new IllegalArgumentException("Original GKP nonfinite or singular raw source pose");
        }
        return new Frame(e,raw);
    }
    private static UUID uuid(long[] w,int i){return new UUID((w[i]<<32)|w[i+1],(w[i+2]<<32)|w[i+3]);}
    private static long u64(long[] w,int i){return w[i]|(w[i+1]<<32);}
    private static long[] words(byte[] raw,int[] inv,int at,int n){
        if(at<0||n<0||at+n*5>raw.length)throw new IllegalArgumentException("Original GKP word extent");
        long[] out=new long[n];for(int i=0;i<n;i++){for(int j=0;j<5;j++){int d=inv[raw[at+5*i+j]&255];if(d<0)throw new IllegalArgumentException("Invalid original GKP symbol");out[i]=out[i]*192+d;}if(out[i]>U32)throw new IllegalArgumentException("Original GKP word overflow");}return out;
    }
    private static long fnv(long[] w,int n){long h=0x811c9dc5L;for(int i=0;i<n;i++)h=((h^w[i])*0x1000193L)&U32;return h;}
    private static String hash(byte[] b){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}catch(NoSuchAlgorithmException x){throw new AssertionError(x);}}
}
