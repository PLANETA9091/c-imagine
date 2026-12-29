package dev.cim.f2v;

import java.util.*;

/** Pure all-subset original source section projection proof. */
public class NativeLightLayerProjectionProof {
    public static void main(String[] args){
        final int lo=-5,hi=5;var source=new ArrayList<NativeLightWire.Layer>();
        for(int i=0;i<hi-lo;i++){
            byte[] v=i%3==0?new byte[0]:new byte[2048];Arrays.fill(v,(byte)(i*19));
            source.add(new NativeLightWire.Layer(lo+i,v.length==0?1:2,v));
        }
        int checks=0;
        for(int mask=0;mask<1<<(hi-lo);mask++){
            var p=BitSet.valueOf(new long[]{mask});var e=new BitSet();
            for(int i=p.nextSetBit(0);i>=0;i=p.nextSetBit(i+1))if(i%2==0){p.clear(i);e.set(i);}
            var rows=NativeLightLayerProjection.select(lo,hi,source,p,e);int k=0;
            if(rows.size()!=Integer.bitCount(mask))throw new AssertionError("section count");
            for(int i=0;i<hi-lo;i++)if((mask&(1<<i))!=0){
                var expected=source.get(i);var actual=rows.get(k++);
                if(expected.sectionY()!=actual.sectionY()||expected.mode()!=actual.mode()||!Arrays.equals(expected.bytes(),actual.bytes())||expected.bytes()==actual.bytes())throw new AssertionError("source identity");
                checks++;
            }
            var incomplete=new ArrayList<>(source);incomplete.remove(3);
            boolean gap=(mask&(1<<3))!=0;
            if((NativeLightLayerProjection.select(lo,hi,incomplete,p,e)==null)!=gap)throw new AssertionError("unknown source fallback");
            checks++;
        }
        try{NativeLightLayerProjection.select(lo,hi,source,BitSet.valueOf(new long[]{1}),BitSet.valueOf(new long[]{1}));throw new AssertionError("overlap");}catch(IllegalArgumentException expected){checks++;}
        try{NativeLightLayerProjection.select(lo,hi,source,BitSet.valueOf(new long[]{1<<10}),new BitSet());throw new AssertionError("extent");}catch(IllegalArgumentException expected){checks++;}
        System.out.println("Native source light projection "+checks+" checks passed");
    }
}
