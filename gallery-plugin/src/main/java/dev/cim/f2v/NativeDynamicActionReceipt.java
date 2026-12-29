package dev.cim.f2v;

import java.io.IOException;
import java.util.*;

/** Provisional original-source observation from one use-on action.
 * This is not a complete column or a committed world snapshot. The caller
 * must commit the same action, state and revision before publishing it.
 * The native entity/auxiliary NBT is deliberately opaque on the target.
 */
final class NativeDynamicActionReceipt {
    static final String PREFIX="native-dynamic-context\t";
    private static final int MAX_TAG=262144,MAX_ROWS=64,MAX_RESPONSE=4*1024*1024;
    record Cell(int x,int y,int z){}
    record Observation(UUID world,UUID nonce,Cell cell,String state,int emission,
                       byte[] nativeEntityNbt,byte[] nativeCellAuxNbt){
        Observation {nativeEntityNbt=nativeEntityNbt.clone();nativeCellAuxNbt=nativeCellAuxNbt==null?null:nativeCellAuxNbt.clone();}
        @Override public byte[] nativeEntityNbt(){return nativeEntityNbt.clone();}
        @Override public byte[] nativeCellAuxNbt(){return nativeCellAuxNbt==null?null:nativeCellAuxNbt.clone();}
        NativeLightWire.ContextCell entityCell(){return new NativeLightWire.ContextCell(cell.x,cell.y,cell.z,nativeEntityNbt);}
    }
    private NativeDynamicActionReceipt(){}
    private static byte[] nativeTag(String text,boolean optional)throws IOException{
        if(optional&&text.equals("-"))return null;
        if(text.isEmpty()||text.length()>((MAX_TAG+2)/3)*4)throw new IOException("bounded original action NBT");
        try{
            byte[] bytes=Base64.getDecoder().decode(text);
            if(bytes.length==0||bytes.length>MAX_TAG||!Base64.getEncoder().encodeToString(bytes).equals(text))
                throw new IOException("noncanonical original source action NBT");
            return bytes;
        }catch(IllegalArgumentException ex){throw new IOException("invalid original action NBT encoding",ex);}
    }
    /** Parse only optional native observations for the known authoritative
     * post-action candidate cells. Missing data remains a gap. On any wrong
     * binding, malformed row or duplicate, refuse the entire receipt batch.
     */
    static Map<Cell,Observation> parse(String reply,UUID world,UUID nonce,Map<Cell,String> expected)throws IOException{
        Objects.requireNonNull(world);Objects.requireNonNull(nonce);Objects.requireNonNull(expected);
        if(reply.length()>MAX_RESPONSE||expected.size()>MAX_ROWS)throw new IOException("bounded action response");
        var out=new LinkedHashMap<Cell,Observation>();
        for(String line:reply.split("\n",-1)){
            if(!line.startsWith(PREFIX))continue;
            String[] p=line.split("\t",-1);
            if(p.length!=10||out.size()>=MAX_ROWS)throw new IOException("invalid original action receipt extent");
            try{
                if(!world.toString().equals(p[1])||!nonce.toString().equals(p[2]))
                    throw new IOException("stale or foreign original action receipt");
                var pos=new Cell(Integer.parseInt(p[3]),Integer.parseInt(p[4]),Integer.parseInt(p[5]));
                String state=p[6];int emission=Integer.parseInt(p[7]);
                if(state.isEmpty()||state.length()>4096||!state.equals(expected.get(pos))||emission<0||emission>15)
                    throw new IOException("wrong original action cell/state/emission");
                var row=new Observation(world,nonce,pos,state,emission,nativeTag(p[8],false),nativeTag(p[9],true));
                if(out.putIfAbsent(pos,row)!=null)throw new IOException("duplicate original action receipt");
            }catch(IllegalArgumentException failure){throw new IOException("malformed original action receipt",failure);}
        }
        return Map.copyOf(out);
    }
}
