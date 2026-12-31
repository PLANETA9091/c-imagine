package dev.cim.f2v;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.HexFormat;

/** Optional exact immutable CIJ1 wire encoder. Authenticate canonical source
 * ABI1 before conversion. This never selects visible geometry, source state,
 * pose, color or light; all original source admission remains ABI1. Rank
 * generation RGB/table authority stays in NativeGikRankPaletteTransport.
 * Encoded immutable geometry is reversible to the exact original source SHA.
 */
public final class NativeGikEndpointGeometryAdmission {
    private static final int MAP=16384, PREFIX=15800, END=16120, BASE=192;
    private static final long U32=0xffffffffL, MAGIC=0x43494a31L;
    private NativeGikEndpointGeometryAdmission(){}
    private static void need(boolean b,String m){if(!b)throw new IllegalArgumentException(m);}
    private static long word(byte[] src,int at,int digits){
        need(digits>0&&digits<=5&&at>=0&&at<=src.length-digits,"CIJ1 source word span");long w=0;
        for(int i=0;i<digits;i++){int d=src[at+i]&255;need(d<BASE,"CIJ1 noncanonical source symbol");w=w*BASE+d;}
        need(w<=U32,"CIJ1 source word overflow");return w;
    }
    private static void put(byte[] dst,int at,int digits,long w){
        need(at>=0&&at<=dst.length-digits&&w>=0&&w<=U32,"CIJ1 output word span");
        for(int i=digits-1;i>=0;i--){dst[at+i]=(byte)(w%BASE);w/=BASE;}need(w==0,"CIJ1 output word width");
    }
    private static long[] words(byte[] src,int at,int n){long[] w=new long[n];for(int i=0;i<n;i++)w[i]=word(src,at+5*i,5);return w;}
    private static long fnv(long[] w,int n){long h=0x811c9dc5L;for(int i=0;i<n;i++)h=((h^w[i])*0x01000193L)&U32;return h;}
    private static String hash(byte[] b){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}catch(NoSuchAlgorithmException e){throw new AssertionError(e);}}
    private static int[] inverse(byte[] p){need(p.length==BASE,"CIJ1 exact original palette extent");int[] r=new int[256];Arrays.fill(r,-1);for(int i=0;i<p.length;i++){int v=p[i]&255;need(r[v]<0,"CIJ1 duplicate palette symbol");r[v]=i;}return r;}
    private static byte[] symbols(byte[] raw,byte[] palette){need(raw.length==MAP,"CIJ1 source map length");int[] inv=inverse(palette);byte[] s=new byte[MAP];for(int i=0;i<MAP;i++){int d=inv[raw[i]&255];need(d>=0,"CIJ1 source original palette identity");s[i]=(byte)d;}return s;}
    private static byte[] packet(byte[] s,byte[] palette){byte[] b=new byte[s.length];for(int i=0;i<s.length;i++){int d=s[i]&255;need(d<BASE,"CIJ1 source symbol");b[i]=palette[d];}return b;}
    private static float fl(long a){return Float.intBitsToFloat((int)a);}
    private static boolean range(long n,long lo,long hi){return n>=lo&&n<=hi;}
    private static long[] header(byte[] s,int abi){
        need(s.length==MAP,"CIJ1 native logical map length");long[] h=words(s,0,34);
        need(h[0]==MAGIC&&h[1]==abi&&range(abi,1,3)&&h[33]==fnv(h,33),"CIJ1 original geometry ABI/FNV");
        need(range(h[2],3,384)&&range(h[3],1,128)&&range(h[4],1,192)&&range(h[5],1,3456)&&range(h[6],1,2)&&range(h[7],1,2)&&h[8]==1&&range(h[9],1,3)&&range(h[10],1,65536)&&range(h[11],1,2*h[3]-1)&&h[12]==h[3]&&h[13]==192&&h[22]<=15600,"CIJ1 native geometry header bounds");
        for(int i=13;i<22;i++)need(h[i]<h[i+1],"CIJ1 native geometry offset order");
        need(h[14]-h[13]==5*h[5]&&h[15]-h[14]==9*h[2]*h[6]&&h[16]-h[15]==3*h[3]*h[7]&&h[17]-h[16]==h[3]*h[8]&&h[18]-h[17]==40*h[4]&&h[19]-h[18]==5*h[10]&&(h[20]-h[19])%h[9]==0&&h[21]-h[20]==35*h[11]&&h[22]-h[21]==h[12],"CIJ1 native geometry field spans");
        for(int k=0;k<3;k++)need(Float.isFinite(fl(h[27+k]))&&Float.isFinite(fl(h[30+k]))&&fl(h[27+k])<=fl(h[30+k]),"CIJ1 original finite source root bounds");
        if(abi==3)need(h[2]<=32*h[11],"CIJ1 endpoint vertex storage span");
        return h;
    }
    private static long[] originalNode(byte[] s,long[] h,int i){return words(s,(int)h[20]+35*i,7);}
    private static long[] endpointNode(byte[] s,long[] h,int i){
        long code=word(s,(int)h[20]+3*i,3);need(code<65536,"CIJ1 endpoint node code width");long[] w=new long[7];
        for(int k=0;k<6;k++)w[k]=h[((code&(1L<<k))!=0?30:27)+k%3];
        if((code&64)!=0)w[6]=0x80000000L|(((code>>>7)&3)<<24)|((code>>>9)&127);
        else{need(code<32768,"CIJ1 endpoint internal reserved bit");w[6]=(code>>>7)&255;}
        return w;
    }
    private static int packedNode(long[] w,long[] h){
        int mask=0;for(int k=0;k<6;k++){if(w[k]==h[27+k%3])continue;if(w[k]==h[30+k%3])mask|=1<<k;else return -1;}
        long m=w[6];if((m&0x80000000L)!=0){int count=(int)((m>>>24)&3),first=(int)(m&0xffffff);need(m==(0x80000000L|((long)count<<24)|first),"CIJ1 native leaf canonical metadata");if(first>=128)return -1;return mask|64|(count<<7)|(first<<9);}
        if(m>=256)return -1;return mask|((int)m<<7);
    }
    private static long position(byte[] s,long[] h,int vertex,int axis){
        need(vertex>=0&&vertex<h[2]&&range(axis,0,2),"CIJ1 original source vertex index");int width=(int)h[6];
        long d=word(s,(int)h[14]+width*(9*vertex+axis),width);need(d<h[5],"CIJ1 original native attribute dictionary index");return word(s,(int)(h[13]+5*d),5);
    }
    private static int positionCode(byte[] s,long[] h,int vertex){int code=0;for(int k=0;k<3;k++){long w=position(s,h,vertex,k);if(w==h[27+k])continue;if(w==h[30+k])code|=1<<k;else return -1;}return code;}
    private static void verifyTree(byte[] s,long[] h,long[][] nodes){
        int count=(int)h[11],tris=(int)h[3];boolean[] seen=new boolean[count],tri=new boolean[tris];int nc=0,tc=0;ArrayDeque<Integer> stack=new ArrayDeque<>();stack.push(0);
        while(!stack.isEmpty()){
            int i=stack.pop();need(i>=0&&i<count&&!seen[i],"CIJ1 exact source forward tree node");seen[i]=true;nc++;long[] w=nodes[i];
            for(int k=0;k<3;k++)need(Float.isFinite(fl(w[k]))&&Float.isFinite(fl(w[k+3]))&&fl(w[k])<=fl(w[k+3]),"CIJ1 exact original node bounds");long m=w[6];
            if((m&0x80000000L)!=0){int n=(int)((m>>>24)&3)+1,first=(int)(m&0xffffff);need(m==(0x80000000L|((long)(n-1)<<24)|first)&&first<tris&&n<=tris-first,"CIJ1 exact source leaf");
                for(int j=0;j<n;j++){int t=(int)word(s,(int)h[21]+first+j,1);need(t<tris&&!tri[t],"CIJ1 exact original triangle ordinal");tri[t]=true;tc++;}}
            else{need(i+1<m&&m<count&&stack.size()+2<=16,"CIJ1 original source forward-child limits");stack.push((int)m);stack.push(i+1);}
        }
        need(nc==count&&tc==tris,"CIJ1 exact source node and original triangle coverage");
    }
    private static byte[] compactLogical(byte[] canonical){
        long[] h=header(canonical,1);int count=(int)h[11],verts=(int)h[2];long[][] nodes=new long[count][];int[] code=new int[count];boolean eligible=true;
        for(int i=0;i<count;i++){nodes[i]=originalNode(canonical,h,i);code[i]=packedNode(nodes[i],h);eligible&=code[i]>=0;}verifyTree(canonical,h,nodes);if(!eligible)return canonical.clone();
        int[] vertexCode=new int[verts];boolean endpointVertices=verts<=32*count;
        if(endpointVertices)for(int i=0;i<verts;i++){vertexCode[i]=positionCode(canonical,h,i);endpointVertices&=vertexCode[i]>=0;}
        byte[] s=canonical.clone();Arrays.fill(s,(int)h[20],(int)h[21],(byte)0);for(int i=0;i<count;i++)put(s,(int)h[20]+3*i,3,code[i]);
        if(endpointVertices)for(int i=0;i<verts;i++)s[(int)h[20]+3*count+i]=(byte)vertexCode[i];
        h[1]=endpointVertices?3:2;h[33]=fnv(h,33);for(int i=0;i<34;i++)put(s,5*i,5,h[i]);return s;
    }
    private static byte[] restoreLogical(byte[] source){
        int abi=(int)word(source,5,5);long[] h=header(source,abi);if(abi==1)return source.clone();int count=(int)h[11],verts=(int)h[2];long[][] nodes=new long[count][];
        for(int i=0;i<count;i++)nodes[i]=endpointNode(source,h,i);verifyTree(source,h,nodes);int tail=(int)h[20]+3*count;
        if(abi==3){for(int i=0;i<verts;i++){
            int code=(int)word(source,tail+i,1);need(code<8,"CIJ1 endpoint source vertex selector");
            for(int k=0;k<3;k++)need(position(source,h,i,k)==h[((code&(1<<k))!=0?30:27)+k],"CIJ1 endpoint vertex differs from original immutable native XYZ");
        }tail+=verts;}
        for(int i=tail;i<h[21];i++)need(source[i]==0,"CIJ1 endpoint unused node symbols altered");
        byte[] restored=source.clone();for(int i=0;i<count;i++)for(int k=0;k<7;k++)put(restored,(int)h[20]+35*i+5*k,5,nodes[i][k]);
        h[1]=1;h[33]=fnv(h,33);for(int i=0;i<34;i++)put(restored,5*i,5,h[i]);
        // Canonical encoder roundtrip refuses alternate representation or
        // extra payload in immutable endpoint region. SHA check follows.
        need(Arrays.equals(compactLogical(restored),source),"CIJ1 endpoint wire is not canonical lossless encoding");return restored;
    }
    public static final class Qualified{
        private final byte[] original,originalPalette,logical;private final String originalHash;private final int abi,immutableEnd;
        private Qualified(byte[] original,byte[] palette,byte[] logical,String sourceHash,int abi,int immutableEnd){this.original=original.clone();originalPalette=palette.clone();this.logical=logical.clone();originalHash=sourceHash;this.abi=abi;this.immutableEnd=immutableEnd;}
        public String originalMapSHA256(){return originalHash;}
        public int geometryABI(){return abi;}
        public int immutableGeometryEnd(){return immutableEnd;}
        public byte[] logicalWire(){return logical.clone();}
        private void rankPalette(byte[] rank,byte[] tail){int[] inv=inverse(originalPalette);inverse(rank);need(tail.length==END-PREFIX,"CIJ1 exact rank table extent");for(byte b:rank)need(inv[b&255]>=0,"CIJ1 same original native rank palette domain");}
        /** The caller must qualify the exact rank RGB generation before this
         * method; rank encodes identical base192 digits, never source colors. */
        public byte[] rankWire(byte[] rank,byte[] tail){rankPalette(rank,tail);byte[] out=new byte[MAP];for(int i=0;i<PREFIX;i++)out[i]=rank[logical[i]&255];System.arraycopy(tail,0,out,PREFIX,tail.length);Arrays.fill(out,END,MAP,rank[0]);return out;}
        /** Page-specific patch conversion. A dirty rectangle may span unchanged
         * immutable source cells; preserve their exact encoded wire bytes.
         * Broader source semantic/mutable-range admission is still external. */
        public byte[] rankPatch(int x,int y,int width,int height,byte[] colors,byte[] rank,byte[] tail){
            rankPalette(rank,tail);need(width>0&&height>0&&x>=0&&y>=0&&width<=128&&height<=128&&x<=128-width&&y<=128-height&&colors.length==width*height,"CIJ1 exact native patch extent");
            int[] inv=inverse(originalPalette);byte[] out=new byte[colors.length];int at=0;
            for(int j=0;j<height;j++)for(int i=0;i<width;i++){int pos=(y+j)*128+x+i;byte c=colors[at];
                if(pos<immutableEnd){need(c==original[pos],"CIJ1 original source mutation touches immutable geometry bank");out[at]=rank[logical[pos]&255];}
                else if(pos>=PREFIX){need(c==originalPalette[0],"CIJ1 source mutation touches immutable rank table");out[at]=pos<END?tail[pos-PREFIX]:rank[0];}
                else{int d=inv[c&255];need(d>=0,"CIJ1 original patch symbol outside exact palette");out[at]=rank[d];}at++;
            }return out;
        }
    }
    /** Source canonical SHA already authenticated by callers' source-specific
     * admission. Check it again here before reversible immutable encoding. */
    public static Qualified qualify(byte[] canonicalOriginal,byte[] originalPalette,String expectedOriginalSHA256){
        need(canonicalOriginal.length==MAP&&hash(canonicalOriginal).equals(expectedOriginalSHA256),"CIJ1 canonical original source digest");byte[] canonical=symbols(canonicalOriginal,originalPalette);for(int i=PREFIX;i<MAP;i++)need(canonical[i]==0,"CIJ1 source owns reserved native rank tail");
        long[] h=header(canonical,1);byte[] encoded=compactLogical(canonical);need(Arrays.equals(restoreLogical(encoded),canonical),"CIJ1 exact original source reversible geometry wire");
        return new Qualified(canonicalOriginal,originalPalette,encoded,expectedOriginalSHA256,(int)word(encoded,5,5),(int)h[22]);
    }
    /** Restore actual canonical source map from a qualified rank wire, then
     * verify full original source map digest. No reverse of selected outputs. */
    public static byte[] reverseRank(byte[] wire,byte[] originalPalette,byte[] rank,byte[] tail,String expectedOriginalSHA256){
        need(wire.length==MAP&&tail.length==END-PREFIX,"CIJ1 rank wire/tail extent");int[] oi=inverse(originalPalette),ri=inverse(rank);for(byte b:rank)need(oi[b&255]>=0,"CIJ1 rank domain mismatch");
        need(Arrays.equals(wire,PREFIX,END,tail,0,tail.length),"CIJ1 immutable rank tail mismatch");for(int i=END;i<MAP;i++)need(wire[i]==rank[0],"CIJ1 immutable rank padding mismatch");
        byte[] logical=new byte[MAP];for(int i=0;i<PREFIX;i++){int d=ri[wire[i]&255];need(d>=0,"CIJ1 unknown rank symbol");logical[i]=(byte)d;}
        byte[] original=packet(restoreLogical(logical),originalPalette);need(hash(original).equals(expectedOriginalSHA256),"CIJ1 exact original full source SHA after reverse");return original;
    }
}
