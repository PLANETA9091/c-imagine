package dev.cim.f2v;

import java.util.*;

/** Select original source section values for an actual outgoing target
 * light-only packet's requested section identities. Missing source sections
 * are not silently filled. This pure selection layer never reads Bukkit
 * world state and can be used after atomic revision publication. */
final class NativeLightLayerProjection {
    private NativeLightLayerProjection(){}
    static List<NativeLightWire.Layer> select(int lo,int hi,List<NativeLightWire.Layer> source,
                                                 BitSet targetPresent,BitSet targetEmpty){
        if(lo>=hi||hi-lo>66||targetPresent.length()>hi-lo||targetEmpty.length()>hi-lo)
            throw new IllegalArgumentException("target light extent mismatch");
        if(targetPresent.intersects(targetEmpty))throw new IllegalArgumentException("ambiguous target light section");
        var requested=(BitSet)targetPresent.clone();requested.or(targetEmpty);
        var sourceBySection=new HashMap<Integer,NativeLightWire.Layer>();
        for(var row:source){
            if(row.sectionY()<lo||row.sectionY()>=hi||sourceBySection.put(row.sectionY(),row)!=null)
                throw new IllegalArgumentException("ambiguous source light section");
            if(row.mode()!=1&&row.mode()!=2||row.mode()==1&&row.bytes().length!=0||row.mode()==2&&row.bytes().length!=2048)
                throw new IllegalArgumentException("invalid source light layer");
        }
        var selected=new ArrayList<NativeLightWire.Layer>();
        for(int i=requested.nextSetBit(0);i>=0;i=requested.nextSetBit(i+1)){
            var actual=sourceBySection.get(lo+i);
            if(actual==null)return null; // no authoritative value for this exact source layer
            selected.add(new NativeLightWire.Layer(actual.sectionY(),actual.mode(),actual.bytes().clone()));
        }
        return List.copyOf(selected);
    }
}
