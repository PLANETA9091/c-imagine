package dev.cim.f2v;
import java.util.Arrays;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.function.IntUnaryOperator;

/** Optional private wire overlay, never canonical page storage or digest.
 * Direct carrier piece 0..3, disjoint from the anchor-center footer and epoch bank. */
public final class RawFacePieceFooter {
    public static final int OFFSET=16122,SIZE=6,PATCH_X=122,PATCH_Y=125;
    static final int RESERVED_START=16104,EPOCH_START=16128,BASE=192;
    static final int[] PREFIX={171,23,157,49,82,191,10,66,54};
    private static final byte[] MAGIC={(byte)173,61,(byte)147,29,111};
    private RawFacePieceFooter(){}
    static int read(byte[] b,int at,int n){
        if(b==null||at<0||n<1||at>b.length-n)return -1;
        int v=0;for(int j=0;j<n;j++){int a=b[at+j]&255;if(a>=BASE)return -1;v=v*BASE+a;}return v;
    }
    static boolean layout(byte[] b){
        if(b==null||b.length!=16384)return false;
        for(int i=0;i<PREFIX.length;i++)if((b[i]&255)!=PREFIX[i])return false;
        int cap=read(b,120,2),g=read(b,122,2),t=read(b,124,2),used=read(b,134,2),gu=read(b,136,2),tu=read(b,138,2);
        return (b[9]&255)==8&&(b[10]&255)==2&&(b[11]&255)==12&&(b[140]&255)==10&&((b[143]&255)==0||(b[143]&255)==1)&&
            cap>=32&&cap<=1729&&used>=1&&used<=cap&&g==3600+10*cap&&gu>=96&&t>=g+gu&&tu>=80&&t+tu<=RESERVED_START&&read(b,126,2)==EPOCH_START&&read(b,132,2)==256;
    }
    static boolean canonical(byte[] b){if(!layout(b))return false;for(int p=RESERVED_START;p<EPOCH_START;p++)if(b[p]!=0)return false;return true;}
    public static Optional<byte[]> encode(byte[] canonical,int piece){
        if(piece<0||piece>3||!canonical(canonical))return Optional.empty();
        byte[] patch=new byte[SIZE];patch[0]=(byte)piece;System.arraycopy(MAGIC,0,patch,1,MAGIC.length);return Optional.of(patch);
    }
    public static OptionalInt decode(byte[] wireSymbols){
        if(!layout(wireSymbols))return OptionalInt.empty();int piece=wireSymbols[OFFSET]&255;if(piece>3)return OptionalInt.empty();
        for(int j=0;j<MAGIC.length;j++)if(wireSymbols[OFFSET+1+j]!=MAGIC[j])return OptionalInt.empty();return OptionalInt.of(piece);
    }
    public static byte[] toNativeMapPatch(byte[] symbols,IntUnaryOperator toNative){
        if(symbols.length!=SIZE)throw new IllegalArgumentException("piece footer length");byte[] out=new byte[SIZE];for(int i=0;i<SIZE;i++){int a=symbols[i]&255;if(a>=BASE)throw new IllegalArgumentException("symbol");int b=toNative.applyAsInt(a);if(b<0||b>255)throw new IllegalArgumentException("map byte");out[i]=(byte)b;}return out;
    }
    /** Overlay only an independent outgoing native-color rectangle, preserving its extent. */
    public static Optional<byte[]> overlayExistingPatch(int x,int y,int width,int height,byte[] canonicalPatch,byte[] nativeFooter){
        if(width<1||height<1||width>128||height>128||x<0||y<0||x>128-width||y>128-height||canonicalPatch.length!=width*height||nativeFooter.length!=SIZE)throw new IllegalArgumentException("map patch");
        if(PATCH_Y<y||PATCH_Y>=y+height)return Optional.empty();int lo=Math.max(PATCH_X,x),hi=Math.min(PATCH_X+SIZE,x+width);byte[] copy=null;
        for(int col=lo;col<hi;col++){int idx=(PATCH_Y-y)*width+col-x;byte value=nativeFooter[col-PATCH_X];if(canonicalPatch[idx]!=value){if(copy==null)copy=canonicalPatch.clone();copy[idx]=value;}}
        return Optional.ofNullable(copy);
    }
}
