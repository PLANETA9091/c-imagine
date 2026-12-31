package dev.cim.f2v;

import java.util.*;
import java.security.*;

/** Authentic compiler-pinned generic moving ABI6 scope. Cryptographic
 * validation belongs on the trusted source compiler/publisher boundary;
 * shader tag/FNV is only structural consistency, not authentication.
 * Old native ABI4/5 remains a separate codec. */
public final class NativeMovingSourceScope {
    public static final int OFFSET=15616,WORDS=63,END=OFFSET+WORDS*5,FOOTER=16000;
    private static final long U32=0xffffffffL;
    public record Expected(int sourceRegistryCount,int materialSlots,String registrySHA256,String resourceSHA256,
                           String poseGenerationSHA256,String poseBindingSHA256,String materialCatalogSHA256,String normalizedProgramBankSHA256){
        public Expected{if(sourceRegistryCount<1||sourceRegistryCount>2_000_000||materialSlots<1||materialSlots>2_000_000)
            throw new IllegalArgumentException("Unadmitted original source registry/material extent");
            for(String s:List.of(registrySHA256,resourceSHA256,poseGenerationSHA256,poseBindingSHA256,materialCatalogSHA256,normalizedProgramBankSHA256))
                if(!s.matches("[0-9a-f]{64}"))throw new IllegalArgumentException("Expected full original source identity digest");}
    }
    public record Validated(int registryCount,int materialSlots,long scopeTag,int programCount,int poseOffset,long sourceAlias,int dictionaryCount){}
    private NativeMovingSourceScope(){}
    public static Validated validate(byte[] page,byte[] palette,Expected expected){
        if(page.length!=16384||palette.length!=192)throw new IllegalArgumentException("Generic source native page/palette extent");
        int[] inverse=new int[256];Arrays.fill(inverse,-1);for(int i=0;i<192;i++){int b=palette[i]&255;if(inverse[b]>=0)throw new IllegalArgumentException("Native palette not bijective");inverse[b]=i;}
        for(byte b:page)if(inverse[b&255]<0)throw new IllegalArgumentException("Unknown native symbol");
        long[] h=words(page,0,25,inverse),s=words(page,OFFSET,WORDS,inverse);
        if(h[0]!=0x43494d43L||h[1]!=6||h[2]==0||h[10]!=1||h[24]!=fnv(h,24,-1))throw new IllegalArgumentException("Native ABI6 optical header");
        if(s[0]!=0x43494753L||s[1]!=1||s[2]!=7||s[3]!=expected.sourceRegistryCount||s[4]!=22||s[5]!=expected.materialSlots||s[6]!=12||s[7]!=h[9]
           ||s[13]!=1||s[62]!=fnv(s,62,-1)||s[12]!=fnv(s,62,12)||s[12]==0)throw new IllegalArgumentException("Original source CIGS scope/checksum");
        exactDigest(s,14,expected.registrySHA256);exactDigest(s,22,expected.resourceSHA256);exactDigest(s,30,expected.poseGenerationSHA256);exactDigest(s,38,expected.poseBindingSHA256);
        exactDigest(s,46,expected.materialCatalogSHA256);exactDigest(s,54,expected.normalizedProgramBankSHA256);
        if(s[10]!=Integer.toUnsignedLong(Integer.reverseBytes((int)s[38]))||s[11]!=Integer.toUnsignedLong(Integer.reverseBytes((int)s[30])))
            throw new IllegalArgumentException("Original source pose prefix differs from exact full digest");
        for(int i=END;i<FOOTER;i++)if(page[i]!=palette[0])throw new IllegalArgumentException("Invalid immutable source scope padding");
        int dictionary=offset(h[14]),directory=offset(h[15]),geometry=offset(h[16]),residentEnd=offset(h[23]),programs=(int)h[9],dictCount=(int)h[11];
        int nx=dim(h[6]),ny=dim(h[7]),nz=dim(h[8]),cellCount=nx*ny*nz;
        if(dictionary<128+cellCount||directory<=dictionary||geometry<=directory||residentEnd<=geometry||residentEnd>OFFSET
           ||(directory-dictionary)%12!=0||(geometry-directory)%70!=0||programs!=(geometry-directory)/70
           ||programs<1||dictCount<1||dictCount>(directory-dictionary)/12||dictCount>192)
            throw new IllegalArgumentException("Native wide source bank extent");
        for(int i=0;i<cellCount;i++)if(inverse[page[128+i]&255]>=dictCount)throw new IllegalArgumentException("Original source optical index outside dictionary");
        for(int i=0;i<dictCount;i++){
            int p=dictionary+12*i;var cell=NativeWideOpticalCell.decode(Arrays.copyOfRange(page,p,p+12),palette,expected.sourceRegistryCount);
            if(i==0&&!cell.equals(NativeWideOpticalCell.unknown()))throw new IllegalArgumentException("Unknown original native dictionary row");
        }
        byte[] normalized=Arrays.copyOfRange(page,directory,residentEnd);
        for(int i=0;i<programs;i++){
            int p=directory+70*i;
            long rawState=word(page,p+50,5,inverse),tag=word(page,p+65,5,inverse);
            if(rawState>=expected.sourceRegistryCount||tag!=s[12])throw new IllegalArgumentException("Mixed original native source program scope");
            Arrays.fill(normalized,p+65-directory,p+70-directory,palette[0]);
        }
        if(!hash(normalized).equals(expected.normalizedProgramBankSHA256))throw new IllegalArgumentException("Original immutable program bank full digest mismatch");
        int tail=offset(word(page,125,3,inverse));if(tail+80>residentEnd||tail<geometry)throw new IllegalArgumentException("Native ABI6 resident tail extent");
        long[] r=words(page,tail,16,inverse);int pose=offset(s[8]);
        if(r[0]!=0x43495253L||r[1]!=3||r[10]!=residentEnd||r[12]!=pose||r[13]!=s[10]||r[14]!=s[11]||r[15]!=fnv(r,15,-1)
          ||pose%128!=0||pose<128+cellCount||pose+256>dictionary)throw new IllegalArgumentException("Native source pose/tail binding");
        int[] guard={191,42,157,83,3,179,62,7};for(int i=0;i<8;i++)if(inverse[page[pose+i]&255]!=guard[i]||inverse[page[pose+248+i]&255]!=guard[7-i])
            throw new IllegalArgumentException("Native original pose guards");
        long[] q=words(page,pose+8,48,inverse);
        if(q[0]!=0x43494d53L||q[1]!=1||q[2]!=s[9]||q[2]==0||q[2]==U32||q[3]!=U32||q[4]==0||q[5]>q[7]||q[11]!=s[11]||q[46]!=s[10]||q[47]!=fnv(q,47,-1))
            throw new IllegalArgumentException("Original native generic scene pose scope");
        return new Validated(expected.sourceRegistryCount,expected.materialSlots,s[12],programs,pose,s[9],dictCount);
    }
    private static int dim(long n){if(n<1||n>18)throw new IllegalArgumentException("Original native tile dimension");return(int)n;}
    private static int offset(long a){if(a<0||a>=16384)throw new IllegalArgumentException("Original native bank offset");return(int)a;}
    private static long[] words(byte[] p,int offset,int n,int[] inverse){var a=new long[n];for(int i=0;i<n;i++)a[i]=word(p,offset+5*i,5,inverse);return a;}
    private static long word(byte[] p,int at,int n,int[] inverse){if(at<0||at+n>p.length)throw new IllegalArgumentException("Original source word extent");long v=0;for(int i=0;i<n;i++)v=v*192+inverse[p[at+i]&255];if(v>U32)throw new IllegalArgumentException("Original native word overflow");return v;}
    private static long fnv(long[] a,int n,int omit){long h=0x811c9dc5L;for(int i=0;i<n;i++)if(i!=omit)h=((h^a[i])*0x01000193L)&U32;return h;}
    private static void exactDigest(long[] a,int from,String expected){StringBuilder s=new StringBuilder();for(int i=0;i<8;i++)s.append(HexFormat.of().toHexDigits((int)a[from+i]));if(!expected.equals(s.toString()))throw new IllegalArgumentException("Original full source scope digest differs");}
    private static String hash(byte[] b){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}}
}
