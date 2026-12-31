package dev.cim.f2v;

import java.util.Objects;

/** Next generic source optical dictionary cell. 22-bit original raw state
 * plus two original 4-bit light values use the same four base-192 symbols
 * as legacy ABI4/5. Mapping is data only; no source selected texture or final
 * color. New page header/version must explicitly admit this cell codec. */
public record NativeWideOpticalCell(int statePlusOne,int sky,int block,int lightBlock,int emission,int flags,int shadeBrightnessBits) {
    public static final int MAX_STATE_PLUS_ONE=0x3fffff,WIDTH=22,ROW_SYMBOLS=12;
    private static final long U32=0xffffffffL;
    public NativeWideOpticalCell{
        if(statePlusOne<0||statePlusOne>MAX_STATE_PLUS_ONE||!nibble(sky)||!nibble(block)||!nibble(lightBlock)||!nibble(emission)||flags<0||flags>255||!Float.isFinite(Float.intBitsToFloat(shadeBrightnessBits)))
            throw new IllegalArgumentException("Invalid wide original source optical field");
        if(statePlusOne==0&&(sky|block|lightBlock|emission|flags|shadeBrightnessBits)!=0)throw new IllegalArgumentException("Unknown source cell must be exact zero");
    }
    private static boolean nibble(int v){return v>=0&&v<16;}
    public long a(){return statePlusOne|((long)sky<<22)|((long)block<<26);}
    public long b(){return lightBlock|(emission<<4)|(flags<<8);}
    public long c(){return Integer.toUnsignedLong(shadeBrightnessBits);}
    public static NativeWideOpticalCell decode(long a,long b,long c){
        if(a<0||a>=1L<<30||b<0||b>65535||c<0||c>U32)throw new IllegalArgumentException("Wide raw original optical word extent");
        return new NativeWideOpticalCell((int)(a&MAX_STATE_PLUS_ONE),(int)(a>>>22&15),(int)(a>>>26&15),
            (int)(b&15),(int)(b>>>4&15),(int)(b>>>8),(int)c);
    }
    public static NativeWideOpticalCell unknown(){return new NativeWideOpticalCell(0,0,0,0,0,0,0);}
    public static NativeWideOpticalCell fromLegacy(NativeRawTileEncoder.Cell c){return new NativeWideOpticalCell(c.statePlusOne(),c.sky(),c.block(),c.lightBlock(),c.emission(),c.flags(),c.shadeBrightnessBits());}
    public NativeRawTileEncoder.Cell toLegacy(){if(statePlusOne>0x1ffff)throw new IllegalArgumentException("Original source state cannot fit legacy native17 codec");return new NativeRawTileEncoder.Cell(statePlusOne,sky,block,lightBlock,emission,flags,shadeBrightnessBits);}
    public byte[] encode(byte[] palette){
        validatePalette(palette);byte[] out=new byte[ROW_SYMBOLS];
        write(out,0,4,a(),palette);write(out,4,3,b(),palette);write(out,7,5,c(),palette);return out;
    }
    public static NativeWideOpticalCell decode(byte[] row,byte[] palette,int authenticatedSourceRegistryCount){
        if(authenticatedSourceRegistryCount<1||authenticatedSourceRegistryCount>MAX_STATE_PLUS_ONE||row.length!=ROW_SYMBOLS)
            throw new IllegalArgumentException("Wide source registry/row extent");
        validatePalette(palette);int[] inv=new int[256];java.util.Arrays.fill(inv,-1);for(int i=0;i<192;i++)inv[palette[i]&255]=i;
        var cell=decode(read(row,0,4,inv),read(row,4,3,inv),read(row,7,5,inv));
        if(cell.statePlusOne>authenticatedSourceRegistryCount)throw new IllegalArgumentException("Raw state outside authenticated original registry");
        return cell;
    }
    private static void validatePalette(byte[] p){Objects.requireNonNull(p);if(p.length!=192)throw new IllegalArgumentException("Actual native palette extent");boolean[] seen=new boolean[256];for(byte v:p){if(seen[v&255])throw new IllegalArgumentException("Native palette not bijective");seen[v&255]=true;}}
    private static void write(byte[] row,int off,int width,long value,byte[] palette){for(int i=width-1;i>=0;i--){row[off+i]=palette[(int)(value%192)];value/=192;}if(value!=0)throw new IllegalArgumentException("Wide native optical encoding overflow");}
    private static long read(byte[] row,int off,int width,int[] inverse){long v=0;for(int i=0;i<width;i++){int digit=inverse[row[off+i]&255];if(digit<0)throw new IllegalArgumentException("Unknown native source optical symbol");v=v*192+digit;}return v;}
}
