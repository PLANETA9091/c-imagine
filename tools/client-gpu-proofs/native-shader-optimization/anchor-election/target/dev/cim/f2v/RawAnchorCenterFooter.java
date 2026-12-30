package dev.cim.f2v;
import java.util.Arrays;
import java.util.Optional;
import java.util.function.IntUnaryOperator;

/** Isolated reference codec. Takes a validated, immutable canonical tag-54 symbol page.
 * The optional patch is private per viewer/map and does not change canonical bytes/digest.
 * Call only for the exact 80 SOUTH, rotation-zero, radius-18 relay profile. */
public final class RawAnchorCenterFooter {
    public static final int OFFSET=16104, SIZE=18, PATCH_X=104, PATCH_Y=125;
    private static final int EPOCH_START=16128, BASE=192, BIAS=64_000_000;
    private static final int MAGIC0=6_463_350, MAGIC1=4_129_362;
    private static final int[] PREFIX={171,23,157,49,82,191,10,66,54};
    private RawAnchorCenterFooter() {}
    public record Center(int x, int y, int z){
        public Center{for(int q:new int[]{x,y,z})if(q< -30_000_000||q>30_000_000)throw new IllegalArgumentException("coordinate outside supported world envelope");}
    }
    private static int read(byte[] b,int at,int n){
        int v=0; for(int i=0;i<n;i++){int a=b[at+i]&255;if(a>=BASE)return -1;v=v*BASE+a;}return v;
    }
    private static void write(byte[] b,int at,int n,int value){
        for(int i=n-1;i>=0;i--){b[at+i]=(byte)(value%BASE);value/=BASE;}
        if(value!=0)throw new IllegalArgumentException("base-192 field overflow");
    }
    private static boolean layout(byte[] page){
        if(page==null||page.length!=128*128)return false;
        for(int i=0;i<PREFIX.length;i++)if((page[i]&255)!=PREFIX[i])return false;
        int texture=read(page,124,2), used=read(page,138,2);
        return (page[9]&255)==8&&(page[10]&255)==2&&(page[11]&255)==12&&
            read(page,126,2)==EPOCH_START&&read(page,132,2)==256&&
            texture>=3600&&used>=80&&texture+used<=OFFSET;
    }
    /** Returns an independent 18-symbol patch; never mutates or aliases page. */
    public static Optional<byte[]> encode(byte[] canonical,Center c){
        if(c==null||!layout(canonical))return Optional.empty();
        for(int i=0;i<SIZE;i++)if(canonical[OFFSET+i]!=0)return Optional.empty();
        byte[] p=new byte[SIZE];write(p,0,3,MAGIC0);write(p,3,3,MAGIC1);
        write(p,6,4,c.x+BIAS);write(p,10,4,c.y+BIAS);write(p,14,4,c.z+BIAS);return Optional.of(p);
    }
    public static Optional<Center> decode(byte[] wireSymbols){
        if(!layout(wireSymbols)||read(wireSymbols,OFFSET,3)!=MAGIC0||read(wireSymbols,OFFSET+3,3)!=MAGIC1)return Optional.empty();
        int x=read(wireSymbols,OFFSET+6,4),y=read(wireSymbols,OFFSET+10,4),z=read(wireSymbols,OFFSET+14,4);
        if(x<0||y<0||z<0)return Optional.empty();
        try{return Optional.of(new Center(x-BIAS,y-BIAS,z-BIAS));}catch(IllegalArgumentException ex){return Optional.empty();}
    }
    /** Preserve the exact canonical patch + rectangle; return a separate native copy only
     * when some part of this patch overlaps the active per-view footer and changes bytes. */
    public static Optional<byte[]> overlayExistingPatch(int x,int y,int width,int height,
            byte[] canonicalPatch,byte[] nativeFooter) {
        if(width<1||height<1||width>128||height>128||x<0||y<0||x>128-width||y>128-height||
                canonicalPatch.length!=width*height||nativeFooter.length!=SIZE)
            throw new IllegalArgumentException("invalid map patch");
        if(PATCH_Y<y||PATCH_Y>=y+height)return Optional.empty();
        int lo=Math.max(PATCH_X,x),hi=Math.min(PATCH_X+SIZE,x+width);
        byte[] result=null; for(int col=lo;col<hi;col++){
            int idx=(PATCH_Y-y)*width+col-x;byte value=nativeFooter[col-PATCH_X];
            if(canonicalPatch[idx]!=value){if(result==null)result=canonicalPatch.clone();result[idx]=value;}
        }
        return Optional.ofNullable(result);
    }
    /** Caller passes the installed protocol's palette (symbol -> native map byte) as unsigned int. */
    public static byte[] toNativeMapPatch(byte[] symbols,IntUnaryOperator toNative){
        if(symbols.length!=SIZE)throw new IllegalArgumentException("footer patch must be exactly 18 symbols");
        byte[] out=new byte[SIZE];for(int i=0;i<SIZE;i++){int sym=symbols[i]&255;if(sym>=BASE)throw new IllegalArgumentException("unknown symbol");int value=toNative.applyAsInt(sym);if(value<0||value>255)throw new IllegalArgumentException("unknown native map byte");out[i]=(byte)value;}return out;
    }
}
