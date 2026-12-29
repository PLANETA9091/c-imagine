package dev.cim.f2v;

import java.util.List;

/** Exact original native DataLayer nibble address, not target carrier light.
 * Absent source section means unavailable (not assumed zero), mode 1 is
 * the source engine's explicit all-zero layer. */
final class NativeLightSamples {
    private NativeLightSamples(){}
    static Integer value(List<NativeLightWire.Layer> rows,int x,int y,int z){
        int sy=y>>4;
        for(var row:rows){
            if(row.sectionY()!=sy)continue;
            if(row.mode()==1)return 0;
            if(row.mode()!=2||row.bytes().length!=2048)throw new IllegalArgumentException("invalid original light layer");
            int i=((y&15)<<8)|((z&15)<<4)|(x&15);
            return (row.bytes()[i>>1]>>>((i&1)<<2))&15;
        }
        return null;
    }
}
