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
    public enum Kind {DATA_ONLY,PRIVATE_RAW_MATERIAL}
    public static final class Admission {
        private final Expected expected;private final Kind kind;
        private final int bankEnd,vertexCount,triangleCount,materialCount,colorCount;
        private final byte[] nativeMap;
        private Admission(Expected e,Kind k,int end,int vertices,int triangles,int materials,int colors,byte[] nativeMap){
            expected=e;kind=k;bankEnd=end;vertexCount=vertices;triangleCount=triangles;materialCount=materials;colorCount=colors;this.nativeMap=nativeMap.clone();
        }
        public Expected expected(){return expected;}
        public Kind kind(){return kind;}
        public int bankEnd(){return bankEnd;}
        public int vertexCount(){return vertexCount;}
        public int triangleCount(){return triangleCount;}
        public int materialCount(){return materialCount;}
        public int colorCount(){return colorCount;}
        public byte[] nativeMap(){return nativeMap.clone();}
        /** These two admitted modes are immutable—not an updated live source. */
        public int[] mutableRanges(){return new int[0];}
    }
    /** Exact compiler receipt, not a native player-supplied visual claim.
     * Full source identity survives the short wire tags. Private raw material
     * only mode deliberately does not qualify as production visual output. */
    public record DiagnosticExpected(Expected bank,UUID scene,String sourceRegistrySHA256,String sourceResourceSHA256,
                                     String sourceCapabilitySHA256,String rawScopeReceiptSHA256,
                                     String rawContextSHA256,String rawOpticalSHA256,int nativeStatePlusOne){
        public DiagnosticExpected {
            Objects.requireNonNull(bank);Objects.requireNonNull(scene);
            for(String s:List.of(sourceRegistrySHA256,sourceResourceSHA256,sourceCapabilitySHA256,rawScopeReceiptSHA256,
                rawContextSHA256,rawOpticalSHA256))if(s==null||!s.matches("[0-9a-f]{64}"))throw new IllegalArgumentException("Compact full source scope digest");
            if(nativeStatePlusOne<1||nativeStatePlusOne>2_000_000||prefix(sourceResourceSHA256)!=bank.namespacePrefix||
                prefix(rawScopeReceiptSHA256)!=bank.sourceReceiptPrefix||prefix(sourceCapabilitySHA256)!=bank.capabilityPrefix)throw new IllegalArgumentException("Compact original source registry/resource/scope");
        }
    }
    private record Parsed(long[] bank,long[] footer){}
    private NativeCompactIndexedBank(){}
    public static Admission admitDataOnly(byte[] raw,byte[] palette,Expected expected){
        var p=parse(raw,palette,expected);long[] f=p.footer;
        if(f[36]!=0)throw new IllegalArgumentException("Compact data-only page has bound source state");
        for(int i=6;i<=34;i++)if(f[i]!=0)throw new IllegalArgumentException("Unqualified compact native visual footer");
        return admission(raw,expected,Kind.DATA_ONLY,p.bank);
    }
    /** Strict separate private diagnostic gate; no production caller may
     * turn a source capture into a visible page merely using admission(). */
    public static Admission admitRawMaterialDiagnostic(byte[] raw,byte[] palette,DiagnosticExpected expected,
                                                       byte[] originalContext,byte[] originalOptical){
        if(!hash(originalContext).equals(expected.rawContextSHA256)||!hash(originalOptical).equals(expected.rawOpticalSHA256))
            throw new IllegalArgumentException("Original source context/optical bank receipt mismatch");
        var p=parse(raw,palette,expected.bank);long[] f=p.footer;long[] h=p.bank;
        long msb=expected.scene.getMostSignificantBits(),lsb=expected.scene.getLeastSignificantBits();
        if(f[6]!=1||f[7]!=(msb>>>32)||f[8]!=(msb&U32)||f[9]!=(lsb>>>32)||f[10]!=(lsb&U32)||
           f[33]!=1||f[34]!=1||f[36]!=expected.nativeStatePlusOne||
           f[29]>1||f[31]>1||f[32]<1||f[32]>3||f[32]==3&&h[3]!=1)
            throw new IllegalArgumentException("Compact original scene/mode/layer/state admission");
        for(int i=14;i<=28;i++)if(!Float.isFinite(Float.intBitsToFloat((int)f[i])))throw new IllegalArgumentException("Nonfinite compact source transform");
        for(int i=14;i<=16;i++){float v=Float.intBitsToFloat((int)f[i]);if(v<0||v>=1)throw new IllegalArgumentException("Original compact fractional origin");}
        double[] m=new double[9];for(int i=0;i<9;i++)m[i]=Float.intBitsToFloat((int)f[i+17]);
        double determinant=m[0]*(m[4]*m[8]-m[7]*m[5])-m[3]*(m[1]*m[8]-m[7]*m[2])+m[6]*(m[1]*m[5]-m[4]*m[2]);
        float cutoff=Float.intBitsToFloat((int)f[30]);
        if(!Double.isFinite(determinant)||Math.abs(determinant)<1e-10||!Float.isFinite(cutoff)||cutoff<0||cutoff>1)
            throw new IllegalArgumentException("Unqualified compact source transform or alpha rule");
        return admission(raw,expected.bank,Kind.PRIVATE_RAW_MATERIAL,h);
    }
    private static Admission admission(byte[] raw,Expected expected,Kind kind,long[] h){
        return new Admission(expected,kind,(int)h[22],exactCount(h[2]),exactCount(h[3]),exactCount(h[4]),exactCount(h[10]),raw);
    }
    private static Parsed parse(byte[] raw,byte[] palette,Expected expected){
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
           f[35]!=expected.attributesMask||f[37]!=expected.sourceReceiptPrefix||f[38]!=0)
            throw new IllegalArgumentException("Compact original source binding mismatch");
        for(int i=(int)h[22];i<FOOTER;i++)if(symbols[i]!=0)throw new IllegalArgumentException("Compact original bank padding");
        for(int i=FOOTER_END;i<symbols.length;i++)if(symbols[i]!=0)throw new IllegalArgumentException("Unexpected compact native sidecar");
        return new Parsed(h,f);
    }
    private static long prefix(String s){return Long.parseUnsignedLong(s.substring(0,8),16);}
    private static int exactCount(long n){if(n<1||n>65536)throw new IllegalArgumentException("Compact original bank count");return (int)n;}
    private static long[] words(byte[] src,int off,int count){
        long[] v=new long[count];
        for(int i=0;i<count;i++){for(int j=0;j<5;j++)v[i]=v[i]*192+(src[off+i*5+j]&255);if(v[i]>U32)throw new IllegalArgumentException("Compact native word overflow");}
        return v;
    }
    private static long fnv(long[] words,int n){long h=0x811c9dc5L;for(int i=0;i<n;i++)h=((h^words[i])*0x01000193L)&U32;return h;}
    private static String hash(byte[] bytes){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));}catch(NoSuchAlgorithmException e){throw new AssertionError(e);}}
}
