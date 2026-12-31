package dev.cim.f2v;
import java.security.*;
import java.util.*;

/** Cross-domain GIK page wire palette migration. Original logical base192
 * words, FNVs, model/pose/source state and all semantic identities remain
 * exact. Only native packet color symbols change, plus an immutable fixed
 * tail giving the client generic direct RGB inverse lookup. No old ABI5/6
 * moving-terrain pages, no per-edit pack generation and no server renderer. */
public final class NativeGikRankPaletteTransport {
    public static final int PREFIX=15800,KEY_TABLE=15864,END=16120,MAP=16384;
    private static final long U32=0xffffffffL;
    public static final class Generation{
        private final byte[] original,rank,tail;
        private final int[] oldInverse,newInverse;
        private final String rankSha256,tailSha256;
        private Generation(byte[] old,byte[] newPalette,byte[] fixedTail,String rankSha,String tailSha){
            original=old.clone();rank=newPalette.clone();tail=fixedTail.clone();
            oldInverse=inverse(original);newInverse=inverse(rank);rankSha256=rankSha;tailSha256=tailSha;
        }
        public String rankPaletteSHA256(){return rankSha256;}
        public String fixedTailSHA256(){return tailSha256;}
        public byte[] rankPalette(){return rank.clone();}
        /** Strict complete original source map receipt, one-time conversion
         * at source-program admission, not a server-side visual calculation. */
        /** Optional immutable source endpoint wire encoding. Preserve the
         * canonical original source ABI1 identity and checks; no source visual
         * operation is performed. Use Page.transcodePatch for this page. */
        public Page transcodeEndpoint(byte[] source,String trustedOriginalMapSha){
            if(source.length!=MAP||!hash(source).equals(trustedOriginalMapSha))throw new IllegalArgumentException("Canonical source GIK endpoint receipt digest");
            verifyGik(source,oldInverse);
            var endpoint=NativeGikEndpointGeometryAdmission.qualify(source,original,trustedOriginalMapSha);
            byte[] out=endpoint.rankWire(rank,tail);
            if(!Arrays.equals(source,NativeGikEndpointGeometryAdmission.reverseRank(out,original,rank,tail,trustedOriginalMapSha)))
                throw new IllegalArgumentException("Canonical source endpoint wire reverse mismatch");
            return new Page(this,trustedOriginalMapSha,out,endpoint);
        }
        public byte[] reverseEndpoint(byte[] wire,String expectedOriginalSha){
            byte[] canonical=NativeGikEndpointGeometryAdmission.reverseRank(wire,original,rank,tail,expectedOriginalSha);
            verifyGik(canonical,oldInverse);return canonical;
        }
        public Page transcode(byte[] source,String trustedOriginalMapSha){
            if(source.length!=MAP||!hash(source).equals(trustedOriginalMapSha))throw new IllegalArgumentException("Compact original GIK source receipt digest");
            for(int i=PREFIX;i<MAP;i++)if(source[i]!=original[0])throw new IllegalArgumentException("Original source page already owns reserved rank-palette tail");
            verifyGik(source,oldInverse);
            byte[] out=new byte[MAP];
            for(int i=0;i<PREFIX;i++){int digit=oldInverse[source[i]&255];if(digit<0)throw new IllegalArgumentException("Noncanonical original GIK optical symbol");out[i]=rank[digit];}
            System.arraycopy(tail,0,out,PREFIX,tail.length);Arrays.fill(out,END,MAP,rank[0]);
            verifyGik(out,newInverse);
            return new Page(this,trustedOriginalMapSha,out);
        }
        /** Convert only native patch bytes; positions in immutable tail remain
         * byte-exact even if merging dirty rectangles crossed the tail. */
        public NativeRenderPageSession.Patch transcodePatch(NativeRenderPageSession.Patch p){
            byte[] src=p.colors(),out=new byte[src.length];int at=0;
            for(int y=0;y<p.height();y++)for(int x=0;x<p.width();x++){
                int pos=(p.y()+y)*128+p.x()+x;byte b=src[at];
                if(pos>=PREFIX){
                    if(b!=original[0])throw new IllegalArgumentException("Source mutation touches immutable GIK rank tail");
                    out[at]=pos<END?tail[pos-PREFIX]:rank[0];
                }else{int digit=oldInverse[b&255];if(digit<0)throw new IllegalArgumentException("Noncanonical original GIK patch symbol");out[at]=rank[digit];}
                at++;
            }
            return new NativeRenderPageSession.Patch(p.x(),p.y(),p.width(),p.height(),out);
        }
        public byte[] reverse(byte[] wire,String expectedOriginalSha){
            if(wire.length!=MAP||!Arrays.equals(wire,PREFIX,END,tail,0,tail.length))throw new IllegalArgumentException("Invalid immutable rank tail");
            verifyGik(wire,newInverse);
            byte[] raw=new byte[MAP];
            for(int i=0;i<PREFIX;i++){int digit=newInverse[wire[i]&255];if(digit<0)throw new IllegalArgumentException("Noncanonical GIK rank symbol");raw[i]=original[digit];}
            for(int i=END;i<MAP;i++)if(wire[i]!=rank[0])throw new IllegalArgumentException("Invalid immutable GIK rank padding");
            Arrays.fill(raw,PREFIX,MAP,original[0]);if(!hash(raw).equals(expectedOriginalSha))throw new IllegalArgumentException("Original source map roundtrip digest mismatch");
            return raw;
        }
    }
    public static final class Page{
        private final Generation generation;private final String originalMapSha;private final byte[] nativeMap;private final NativeGikEndpointGeometryAdmission.Qualified endpoint;
        private Page(Generation g,String source,byte[] wire){this(g,source,wire,null);}
        private Page(Generation g,String source,byte[] wire,NativeGikEndpointGeometryAdmission.Qualified endpoint){generation=g;originalMapSha=source;nativeMap=wire.clone();this.endpoint=endpoint;}
        public int geometryABI(){return endpoint==null?1:endpoint.geometryABI();}
        /** Page-specific conversion is mandatory for endpoint-encoded pages.
         * Even unchanged original source cells in a dirty rectangle must
         * preserve this page's immutable endpoint wire bytes. */
        public NativeRenderPageSession.Patch transcodePatch(NativeRenderPageSession.Patch p){
            if(endpoint==null)return generation.transcodePatch(p);
            return new NativeRenderPageSession.Patch(p.x(),p.y(),p.width(),p.height(),endpoint.rankPatch(p.x(),p.y(),p.width(),p.height(),p.colors(),generation.rank,generation.tail));
        }
        public Generation generation(){return generation;}
        public String originalMapSHA256(){return originalMapSha;}
        public byte[] nativeMap(){return nativeMap.clone();}
    }
    private NativeGikRankPaletteTransport(){}
    /** Validate exact rank generation with original native MapColor readback:
     * all 192 original symbols, rank/table slot occupancy, displacements and
     * per-key RGB identity. RGB outside selected domain cannot be admitted
     * (shader does exact raw RGB key comparison). */
    public static Generation qualify(byte[] original,byte[] rank,byte[] displacement,byte[] keys,long[] masks,int[] prefixes,
                                      int[] nativeArgb,String expectedRankSha,String expectedTailSha){
        if(original.length!=192||rank.length!=192||displacement.length!=64||keys.length!=256||masks.length!=8||prefixes.length!=8||nativeArgb.length!=256)
            throw new IllegalArgumentException("Invalid native rank generation extent");
        int[] oi=inverse(original),ri=inverse(rank);Set<Integer> rgb=new HashSet<>();
        for(byte b:rank){int code=b&255;if(oi[code]<0||nativeArgb[code]>>>24!=255||!rgb.add(nativeArgb[code]&0xffffff))throw new IllegalArgumentException("Rank palette is not the exact original opaque symbol set");}
        byte[] tail=new byte[320];System.arraycopy(displacement,0,tail,0,64);System.arraycopy(keys,0,tail,64,256);
        if(!hash(rank).equals(expectedRankSha)||!hash(tail).equals(expectedTailSha))throw new IllegalArgumentException("Exact source rank generation digest mismatch");
        int occupied=0;boolean[] visited=new boolean[256];
        for(int i=0;i<8;i++){if(masks[i]<0||masks[i]>U32||prefixes[i]!=occupied)throw new IllegalArgumentException("Invalid native rank occupancy prefix");occupied+=Integer.bitCount((int)masks[i]);}
        if(occupied!=192)throw new IllegalArgumentException("Invalid native rank occupied key count");
        for(int i=0;i<rank.length;i++){
            int c=nativeArgb[rank[i]&255]&0xffffff;
            int b=((c*(int)3299126473L)^(c>>>12))&63;
            int dc=displacement[b]&255,drgb=nativeArgb[dc]&0xffffff;
            if(nativeArgb[dc]>>>24!=255)throw new IllegalArgumentException("Nonopaque native rank displacement");
            int d=((drgb*57)^(drgb>>>9))&63;
            int slot=((((c*256696997)^(c>>>18))&255)+d)&255;
            int mask=(int)masks[slot>>>5],bit=slot&31;
            int k=keys[slot]&255;
            if(visited[slot]||(mask&(1<<bit))==0||nativeArgb[k]>>>24!=255||(nativeArgb[k]&0xffffff)!=c||ri[k]!=i||
                prefixes[slot>>>5]+Integer.bitCount(mask&((1<<bit)-1))!=i)
                throw new IllegalArgumentException("Invalid native rank table key/RGB/rank witness");
            visited[slot]=true;
        }
        return new Generation(original,rank,tail,expectedRankSha,expectedTailSha);
    }
    private static int[] inverse(byte[] p){int[] r=new int[256];Arrays.fill(r,-1);for(int i=0;i<p.length;i++){int k=p[i]&255;if(r[k]>=0)throw new IllegalArgumentException("Duplicate exact native palette");r[k]=i;}return r;}
    private static long[] words(byte[] raw,int[] inverse,int at,int n){
        long[] out=new long[n];for(int i=0;i<n;i++){for(int j=0;j<5;j++){int d=inverse[raw[at+5*i+j]&255];if(d<0)throw new IllegalArgumentException("Unknown source GIK optical word");out[i]=out[i]*192+d;}if(out[i]>U32)throw new IllegalArgumentException("Source GIK optical word overflow");}return out;
    }
    private static void verifyGik(byte[] raw,int[] inverse){
        var h=words(raw,inverse,0,34);var f=words(raw,inverse,15600,40);
        if(h[0]!=0x43494a31L||h[1]!=1||h[22]<170||h[22]>15600||h[33]!=fnv(h,33)||
            f[0]!=0x4349474bL||f[1]<1||f[1]>6||f[33]>6||(f[33]!=0&&f[33]!=f[1])||f[39]!=fnv(f,39)||
            f[2]!=h[23]||f[3]!=h[26]||f[4]!=h[24]||f[5]!=h[25])
            throw new IllegalArgumentException("Not a qualified original CIJ1/GIK page; older independent ABIs refused");
    }
    private static long fnv(long[] w,int count){long h=0x811c9dc5L;for(int i=0;i<count;i++)h=((h^w[i])*0x1000193L)&U32;return h;}
    private static String hash(byte[] b){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}catch(NoSuchAlgorithmException e){throw new AssertionError(e);}}
}
