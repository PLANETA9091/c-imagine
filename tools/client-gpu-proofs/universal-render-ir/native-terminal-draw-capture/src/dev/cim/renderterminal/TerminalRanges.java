package dev.cim.renderterminal;

import java.util.*;

/** Exact per-native-vertex ownership; never assign an unobserved shared
 * vertex to a capture scope. Connected or explicitly sorted shared primitive
 * streams cannot be split into independently renderable draws by assumption. */
public final class TerminalRanges {
    public record Range(long scope,int first,int count){public Range{if(scope<1||first<0||count<1)throw new IllegalArgumentException("Invalid native terminal range");}}
    private final List<Range> ranges=new ArrayList<>();
    public void add(long scope,int nativeIndex){
        if(scope<1||nativeIndex<0)throw new IllegalArgumentException("Invalid native vertex ownership");
        if(!ranges.isEmpty()){Range p=ranges.getLast();int end=Math.addExact(p.first,p.count);if(nativeIndex<end)throw new IllegalArgumentException("Duplicate/out-of-order original vertex index");if(end==nativeIndex&&p.scope==scope){ranges.set(ranges.size()-1,new Range(scope,p.first,Math.addExact(p.count,1)));return;}}
        if(ranges.size()>=65536)throw new IllegalStateException("Original terminal range bound");ranges.add(new Range(scope,nativeIndex,1));
    }
    public List<Range> checked(int vertices){if(vertices<0)throw new IllegalArgumentException("Invalid native draw count");for(Range r:ranges)if(Math.addExact(r.first,r.count)>vertices)throw new IllegalArgumentException("Original native terminal ownership exceeds mesh");return List.copyOf(ranges);}
    public static boolean entire(List<Range> rows,int vertices){int next=0;for(Range r:rows){if(r.first!=next)return false;next=Math.addExact(next,r.count);}return vertices>0&&next==vertices;}
    public static boolean singleScope(List<Range> rows){return !rows.isEmpty()&&rows.stream().allMatch(r->r.scope==rows.getFirst().scope);}
    public static boolean splitPrimitiveAligned(List<Range> rows,int vertices,int primitiveLength,int primitiveStride,boolean connected,boolean explicitIndices){
        if(primitiveLength<1||primitiveStride<1)throw new IllegalArgumentException("Original primitive layout unavailable");
        if(connected||explicitIndices)return entire(rows,vertices)&&singleScope(rows);
        if(primitiveLength!=primitiveStride)return false;
        return !rows.isEmpty()&&rows.stream().allMatch(r->r.first%primitiveStride==0&&r.count%primitiveLength==0);
    }
    public static void validateExplicitIndices(byte[] exact,int width,java.nio.ByteOrder order,int indexCount,int nativeVertexCount){
        if(width!=2&&width!=4||indexCount<0||nativeVertexCount<1||exact.length!=Math.multiplyExact(width,indexCount))throw new IllegalArgumentException("Original explicit source index extent");var data=java.nio.ByteBuffer.wrap(exact).order(order);for(int i=0;i<indexCount;i++){long v=width==2?Short.toUnsignedInt(data.getShort()):Integer.toUnsignedLong(data.getInt());if(v>=nativeVertexCount)throw new IllegalArgumentException("Original source index outside native vertices");}
    }

}
