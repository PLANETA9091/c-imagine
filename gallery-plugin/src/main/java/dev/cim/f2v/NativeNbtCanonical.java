package dev.cim.f2v;

import java.io.*;
import java.security.*;
import java.util.*;

/** Typed, bounded native binary NBT identity. Canonicalize ONLY compound
 * key order; preserve names, root, every payload byte, tag type, list order,
 * arrays and numeric bit patterns. No material-specific rewriting and no
 * position removal. This is a private exact source/client variant key,
 * not a claim that position-independent rendering has been verified.
 */
final class NativeNbtCanonical {
    private static final int LIMIT=262144,MAX_DEPTH=64;
    private NativeNbtCanonical(){}
    private static byte[] read(DataInputStream d,int n)throws IOException{
        if(n<0||n>LIMIT)throw new IOException("native NBT extent");
        byte[] raw=d.readNBytes(n);if(raw.length!=n)throw new EOFException("original native tag truncated");return raw;
    }
    private static byte[] utf(DataInputStream d)throws IOException{
        int n=d.readUnsignedShort();return read(d,n);
    }
    private static void writeUtf(DataOutputStream d,byte[] raw)throws IOException{d.writeShort(raw.length);d.write(raw);}
    private static int count(DataInputStream d,int width)throws IOException{
        int n=d.readInt();if(n<0||n>LIMIT/Math.max(1,width))throw new IOException("original native collection extent");return n;
    }
    private record Child(byte[] name,int type,byte[] payload){}
    private static void payload(DataInputStream in,DataOutputStream out,int type,int depth)throws IOException{
        if(depth>MAX_DEPTH)throw new IOException("original native nesting bound");
        switch(type){
            case 1->out.write(read(in,1));case 2->out.write(read(in,2));case 3,5->out.write(read(in,4));case 4,6->out.write(read(in,8));
            case 7,11,12->{int width=type==7?1:type==11?4:8;int n=count(in,width);out.writeInt(n);out.write(read(in,n*width));}
            case 8->writeUtf(out,utf(in));
            case 9->{int id=in.readUnsignedByte(),n=count(in,1);if(id>12||id==0&&n!=0)throw new IOException("original native list element type");
                out.writeByte(id);out.writeInt(n);for(int i=0;i<n;i++)payload(in,out,id,depth+1);}
            case 10->{
                var children=new TreeMap<byte[],Child>(Arrays::compareUnsigned);
                for(;;){
                    int id=in.readUnsignedByte();if(id==0)break;if(id>12)throw new IOException("original native compound tag type");
                    byte[] name=utf(in);var bytes=new ByteArrayOutputStream();try(var d=new DataOutputStream(bytes)){payload(in,d,id,depth+1);}
                    if(children.putIfAbsent(name,new Child(name,id,bytes.toByteArray()))!=null)throw new IOException("duplicate native compound key");
                }
                for(var c:children.values()){out.writeByte(c.type);writeUtf(out,c.name);out.write(c.payload);}out.writeByte(0);
            }
            default->throw new IOException("unknown original native tag type "+type);
        }
    }
    static byte[] ordered(byte[] raw)throws IOException{
        if(raw==null||raw.length<4||raw.length>LIMIT)throw new IOException("bounded original native compound");
        var b=new ByteArrayOutputStream();try(var in=new DataInputStream(new ByteArrayInputStream(raw));var out=new DataOutputStream(b)){
            int id=in.readUnsignedByte();if(id!=10)throw new IOException("original native root must be compound");
            out.writeByte(id);writeUtf(out,utf(in));payload(in,out,id,0);if(in.read()!=-1)throw new IOException("original native NBT tail");
        }
        byte[] result=b.toByteArray();if(result.length!=raw.length)throw new IOException("native tag canonical byte cardinality");return result;
    }
    /** Separate geometry key: verify all three actual top-level entity
     * coordinates before normalizing only their values. Never use this for
     * gameplay receipts. A renderer catalog must independently certify
     * equivalent original geometry at distinct positions before using it. */
    static String visualIdentity(byte[] raw,int x,int y,int z)throws IOException{
        byte[] canonical=ordered(raw);var bytes=new ByteArrayOutputStream();
        int seen=0;
        try(var in=new DataInputStream(new ByteArrayInputStream(canonical));var out=new DataOutputStream(bytes)){
            out.writeByte(in.readUnsignedByte());writeUtf(out,utf(in));
            for(;;){
                int type=in.readUnsignedByte();out.writeByte(type);if(type==0)break;
                byte[] name=utf(in);writeUtf(out,name);
                int axis=name.length==1?switch(name[0]){case 'x'->0;case 'y'->1;case 'z'->2;default->-1;}: -1;
                if(axis>=0){
                    if(type!=3||(seen&(1<<axis))!=0)throw new IOException("invalid original entity coordinate");
                    int actual=in.readInt(),expected=axis==0?x:axis==1?y:z;
                    if(actual!=expected)throw new IOException("source entity coordinate mismatch");
                    seen|=1<<axis;out.writeInt(0);
                }else payload(in,out,type,1);
            }
            if(in.read()!=-1||seen!=7)throw new IOException("incomplete original entity coordinates");
        }
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes.toByteArray()));}
        catch(NoSuchAlgorithmException impossible){throw new AssertionError(impossible);}
    }
    static String sha256(byte[] raw)throws IOException{
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(ordered(raw)));}
        catch(NoSuchAlgorithmException impossible){throw new AssertionError(impossible);}
    }
}
