package dev.cim.f2v;
import java.security.*;
import java.util.*;

/** Original typed actor/body/attachment source operand program (CIGX mode6).
 * No original object type name is consulted for a render decision; exact
 * original source pose operations, immutable model/texture bank and raw
 * actor/attachment fields are validated independently. Private visual
 * material/lighting proof only until real full fixture native qualification. */
public final class NativeGikExtendedActorAdmission {
    private static final long U32=0xffffffffL;
    public record Expected(NativeCompactActorCohort.Actor actor,int part,int attachmentKind,int sourceFrame,
                           String nativeMapSHA256,String originalNeutralBankSHA256,int geometryEnd,String immutableTypedProgramSHA256,
                           String originalRawFieldsSHA256,long[] sourceClientClock,int rawStart,int rawEnd){
        public Expected{Objects.requireNonNull(actor);
            for(String s:List.of(nativeMapSHA256,originalNeutralBankSHA256,immutableTypedProgramSHA256,originalRawFieldsSHA256))
                if(s==null||!s.matches("[0-9a-f]{64}"))throw new IllegalArgumentException("Invalid extended original actor source digest");
            if(part<0||part>=16||attachmentKind<0||attachmentKind>2||sourceFrame<0||sourceFrame==Integer.MAX_VALUE||geometryEnd<170||geometryEnd>10000||
                sourceClientClock.length!=4||rawStart<=10160||rawEnd!=rawStart+665||rawEnd>15000)throw new IllegalArgumentException("Original extended actor raw scope");
            sourceClientClock=sourceClientClock.clone();
        }
        @Override public long[] sourceClientClock(){return sourceClientClock.clone();}
    }
    public static final class Frame{
        private final Expected expected;private final byte[] raw;private final int[] mutable;private final int partCount;private final long layerItemId;
        private Frame(Expected e,byte[] raw,int n,long item){expected=e;this.raw=raw.clone();partCount=n;layerItemId=item;
            mutable=new int[]{10130,10135,10150,10160,e.rawStart,e.rawEnd,15630,15635,15785,15790,15795,15800};}
        public Expected expected(){return expected;}
        public int partCount(){return partCount;}
        public long originalLayerItemId(){return layerItemId;}
        public byte[] snapshot(){return raw.clone();}
        public int[] mutableRanges(){return mutable.clone();}
    }
    private NativeGikExtendedActorAdmission(){}
    public static Frame admit(byte[] raw,byte[] palette,byte[] neutral,Expected e){
        if(raw.length!=16384||neutral.length!=16384||palette.length!=192||!hash(raw).equals(e.nativeMapSHA256)||
            !hash(neutral).equals(e.originalNeutralBankSHA256)||!Arrays.equals(raw,0,e.geometryEnd,neutral,0,e.geometryEnd))
            throw new IllegalArgumentException("Original extended actor neutral mesh receipt");
        int[] inv=new int[256];Arrays.fill(inv,-1);for(int i=0;i<palette.length;i++){int b=palette[i]&255;if(inv[b]!=-1)throw new IllegalArgumentException("Source actor palette duplicate");inv[b]=i;}
        for(byte b:raw)if(inv[b&255]<0)throw new IllegalArgumentException("Source extended actor raw symbol invalid");
        long[] mh=words(raw,inv,0,34),f=words(raw,inv,15600,40),h=words(raw,inv,10000,32);
        if(mh[0]!=0x43494a31L||mh[1]!=1||mh[22]!=e.geometryEnd||mh[33]!=fnv(mh,33)||
            f[0]!=0x4349474bL||f[1]!=6||f[33]!=6||f[34]!=1||f[38]!=10000||f[39]!=fnv(f,39)||
            f[2]!=mh[23]||f[3]!=mh[26]||f[4]!=mh[24]||f[5]!=mh[25]||f[6]!=(long)e.sourceFrame+1||
            f[37]!=Long.parseUnsignedLong(e.originalRawFieldsSHA256.substring(0,8),16)||f[29]!=(e.attachmentKind==0?0:1)||f[31]!=1||f[32]!=2)
            throw new IllegalArgumentException("Original extended source actor GIK6 footer");
        for(int i=11;i<29;i++)if(f[i]!=0)throw new IllegalArgumentException("Server solved extended actor pose forbidden");
        if(h[0]!=0x43494758L||h[1]!=1||h[31]!=fnv(h,31)||h[2]!=e.part||h[3]<1||h[3]>16||h[2]>=h[3]||
            h[4]!=10160||h[5]!=h[4]+h[3]*45||h[6]<1||h[6]>64||h[14]!=h[5]+h[6]*60||h[8]!=h[14]+120||
            h[9]!=96||h[10]!=h[8]+480||h[11]!=h[10]+75||h[12]!=h[11]+110||h[12]>15000||
            h[8]!=e.rawStart||h[12]!=e.rawEnd||h[13]>1||h[15]!=e.attachmentKind||
            h[24]!=(long)e.actor.nativeTypeId()+1||h[24]!=f[36]||h[26]!=f[6]||h[27]!=f[4]||h[28]==0||h[29]==0||h[30]!=f[37]||
            !uuid(h,16).equals(e.actor.sourceLifetime())||!uuid(f,7).equals(e.actor.sourceLifetime())||!uuid(h,20).equals(e.actor.sourceUUID()))
            throw new IllegalArgumentException("Original extended actor raw typed header");
        if(!hash(Arrays.copyOfRange(raw,(int)h[4],(int)h[8])).equals(e.immutableTypedProgramSHA256))throw new IllegalArgumentException("Original source typed pose/attachment program changed");
        long[] rest=words(raw,inv,(int)h[4],(int)h[3]*9),ops=words(raw,inv,(int)h[5],(int)h[6]*12),att=words(raw,inv,(int)h[14],24),
            st=words(raw,inv,(int)h[8],96),dirs=words(raw,inv,(int)h[10],15),env=words(raw,inv,(int)h[11],22);
        if(fnv(rest,rest.length)!=h[25]||fnv(ops,ops.length)!=h[7]||fnv(att,23)!=att[23]||fnv(st,95)!=st[95]||fnv(dirs,14)!=dirs[14]||fnv(env,21)!=env[21]||
            !uuid(st,66).equals(e.actor.sourceUUID())||!uuid(st,70).equals(e.actor.sourceLifetime())||st[74]!=h[30]||
            !uuid(dirs,2).equals(e.actor.sourceLifetime())||dirs[13]!=env[19]||!Arrays.equals(Arrays.copyOf(st,4),e.sourceClientClock))
            throw new IllegalArgumentException("Original source actor typed program/raw state/light checksum");
        if(att[0]!=0x43494749L||att[1]!=1||att[2]!=e.attachmentKind||att[3]>1||att[4]>1||att[17]>1||
            (e.attachmentKind==0&&att[18]!=0)||(e.attachmentKind!=0&&att[18]==0))
            throw new IllegalArgumentException("Original typed source attachment operation");
        long argCount=st[32];if(argCount<1||argCount>32)throw new IllegalArgumentException("Original source operand count");
        float partial=Float.intBitsToFloat((int)st[3]);if(!Float.isFinite(partial)||partial<0||partial>1)throw new IllegalArgumentException("Original source raw partial");
        // Generic original source operation bounds. Semantics remain in the
        // client VM; this does not evaluate source pose or selected geometry.
        for(int i=0;i<ops.length;i+=12){
            long k=ops[i],a=ops[i+1],b=ops[i+2];
            if(k<1||k>6)throw new IllegalArgumentException("Unknown original model operation");
            if(k==1&&(a>=h[3]*9||a%9<3||a%9>5||b>=argCount)||
               k==2&&(a>=h[3]*9||a%9!=0||b>=argCount||ops[i+3]>=argCount)||
               k==3&&(a>=h[3]||b>=h[3])||
               k==4&&(a>=h[3]||b>=argCount||ops[i+3]==0||ops[i+4]>1)||
               k==5&&(a>=h[3]||b>=argCount||ops[i+3]>=argCount||ops[i+4]>1||st[33+(int)b]!=0)||
               k==6&&a>=h[3])throw new IllegalArgumentException("Original extended actor raw VM operand out of scope");
        }
        return new Frame(e,raw,(int)h[3],att[18]);
    }
    private static UUID uuid(long[] w,int i){return new UUID((w[i]<<32)|w[i+1],(w[i+2]<<32)|w[i+3]);}
    private static long[] words(byte[] raw,int[] inv,int at,int n){if(at<0||n<0||at+n*5>raw.length)throw new IllegalArgumentException("Extended actor word extent");long[] out=new long[n];
        for(int i=0;i<n;i++){for(int j=0;j<5;j++){int d=inv[raw[at+5*i+j]&255];if(d<0)throw new IllegalArgumentException("Unknown actor symbol");out[i]=out[i]*192+d;}if(out[i]>U32)throw new IllegalArgumentException("Actor source word overflow");}return out;}
    private static long fnv(long[] w,int n){long h=0x811c9dc5L;for(int i=0;i<n;i++)h=((h^w[i])*0x1000193L)&U32;return h;}
    private static String hash(byte[] b){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}catch(NoSuchAlgorithmException e){throw new AssertionError(e);}}
}
