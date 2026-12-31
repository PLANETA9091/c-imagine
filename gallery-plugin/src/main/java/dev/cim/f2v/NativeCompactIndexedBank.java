package dev.cim.f2v;

import java.security.*;
import java.util.*;

/** Host admission for the compact CIJ1/GIK1 immutable native primitive bank.
 * The compiler supplies an authenticated digest of the original bank and the
 * source admission tuple. This verifier never selects geometry or light and
 * the data-only footer MUST NOT become a renderable carrier just because it
 * passed byte validation. Runtime footer admission is a separate capability. */
public final class NativeCompactIndexedBank {
    public static final int BANK_LIMIT=15600,FOOTER=15600,FOOTER_END=15800;
    private static final long U32=0xffffffffL;
    public record Expected(String immutableBankSha256,String initialMapSha256,long namespacePrefix,long capabilityPrefix,
                           int attributesMask,long sourceReceiptPrefix){
        public Expected{
            for(String s:List.of(immutableBankSha256,initialMapSha256))if(s==null||!s.matches("[0-9a-f]{64}"))throw new IllegalArgumentException("Compact native source receipt digest");
            if(namespacePrefix<=0||namespacePrefix>U32||capabilityPrefix<=0||capabilityPrefix>U32||attributesMask<=0||sourceReceiptPrefix<=0||sourceReceiptPrefix>U32)
                throw new IllegalArgumentException("Invalid compact source receipt");
        }
    }
    public record Admission(Expected expected,int bankEnd,int vertexCount,int triangleCount,int materialCount,int colorCount,byte[] nativeMap){
        public Admission{nativeMap=nativeMap.clone();}
        @Override public byte[] nativeMap(){return nativeMap.clone();}
        /** A data-only bank is immutable until a qualified runtime source
         * adapter explicitly binds an authenticated original scene. */
        public int[] mutableRanges(){return new int[0];}
    }
    private NativeCompactIndexedBank(){}
    public static Admission admitDataOnly(byte[] raw,byte[] palette,Expected expected){
        Objects.requireNonNull(expected);
        if(raw.length!=16384||palette.length!=192||!hash(raw).equals(expected.initialMapSha256))throw new IllegalArgumentException("Compact original native map receipt mismatch");
        int[] inverse=new int[256];Arrays.fill(inverse,-1);
        for(int i=0;i<palette.length;i++){int b=palette[i]&255;if(inverse[b]!=-1)throw new IllegalArgumentException("Compact native palette duplicate");inverse[b]=i;}
        byte[] symbols=new byte[raw.length];
        for(int i=0;i<raw.length;i++){int s=inverse[raw[i]&255];if(s<0)throw new IllegalArgumentException("Compact native map noncanonical palette");symbols[i]=(byte)s;}
        long[] h=words(symbols,0,34),f=words(symbols,FOOTER,40);
        if(h[0]!=0x43494a31L||h[1]!=1||h[33]!=fnv(h,33)||f[0]!=0x4349474bL||f[1]!=1||f[39]!=fnv(f,39))throw new IllegalArgumentException("Compact original native ABI checksum");
        if(h[22]<170||h[22]>BANK_LIMIT||!hash(Arrays.copyOfRange(symbols,0,(int)h[22])).equals(expected.immutableBankSha256))throw new IllegalArgumentException("Compact original immutable bank mismatch");
        if(h[23]!=expected.namespacePrefix||h[26]!=expected.capabilityPrefix||
           f[2]!=h[23]||f[3]!=h[26]||f[4]!=h[24]||f[5]!=h[25]||
           f[35]!=expected.attributesMask||f[36]!=0||f[37]!=expected.sourceReceiptPrefix||f[38]!=0)
            throw new IllegalArgumentException("Compact original source binding mismatch");
        for(int i=6;i<=34;i++)if(f[i]!=0)throw new IllegalArgumentException("Unqualified compact native visual footer");
        for(int i=(int)h[22];i<FOOTER;i++)if(symbols[i]!=0)throw new IllegalArgumentException("Compact original bank padding");
        for(int i=FOOTER_END;i<symbols.length;i++)if(symbols[i]!=0)throw new IllegalArgumentException("Unexpected compact native sidecar");
        return new Admission(expected,(int)h[22],exactCount(h[2]),exactCount(h[3]),exactCount(h[4]),exactCount(h[10]),raw);
    }
    private static int exactCount(long n){if(n<1||n>65536)throw new IllegalArgumentException("Compact original bank count");return (int)n;}
    private static long[] words(byte[] src,int off,int count){
        long[] v=new long[count];
        for(int i=0;i<count;i++){for(int j=0;j<5;j++)v[i]=v[i]*192+(src[off+i*5+j]&255);if(v[i]>U32)throw new IllegalArgumentException("Compact native word overflow");}
        return v;
    }
    private static long fnv(long[] words,int n){long h=0x811c9dc5L;for(int i=0;i<n;i++)h=((h^words[i])*0x01000193L)&U32;return h;}
    private static String hash(byte[] bytes){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));}catch(NoSuchAlgorithmException e){throw new AssertionError(e);}}
}
