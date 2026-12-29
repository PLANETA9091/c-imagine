package dev.cim.f2v;
import java.io.*;
import java.util.*;
import java.util.function.Function;

/** Wire bounds and exact response validation; actual source values require a live source test. */
public class NativeLightSampleWireProof {
    private static int mode;
    private static byte[] reply(byte[] body){
        try(var in=new DataInputStream(new ByteArrayInputStream(body));var bytes=new ByteArrayOutputStream();var out=new DataOutputStream(bytes)){
            if(in.readInt()!=0x43494d42||in.readInt()!=1||in.readUnsignedByte()!=3||!in.readUTF().equals("world")||in.readInt()!=-2||in.readInt()!=3||in.readLong()!=19||in.readLong()!=19||in.readInt()!=-64||in.readInt()!=384||!in.readBoolean())throw new AssertionError("sample identity header");
            int n=in.readInt();out.writeInt(0x43494d42);out.writeInt(1);out.writeByte(mode==2?0:1);out.writeLong(mode==1?18:19);
            if(mode==2){out.writeUTF("stale sample");return bytes.toByteArray();}
            out.writeInt(mode==3?n+1:n);
            for(int i=0;i<n;i++){int x=in.readInt(),y=in.readInt(),z=in.readInt();if(x>>4!=-2||z>>4!=3||y< -64||y>=320)throw new AssertionError("sample bounds");out.writeByte(mode==4?16:(i+2)%16);out.writeByte((i+11)%16);out.writeByte(i%2);out.writeByte((i+4)%16);}
            if(in.read()!=-1)throw new AssertionError("request tail");if(mode==5)out.writeByte(0);return bytes.toByteArray();
        }catch(IOException e){throw new UncheckedIOException(e);}
    }
    private static void mustFail(NativeLightWire.Field f,List<NativeLightWire.SamplePos> p)throws IOException{try{NativeLightWire.samples(f,19,p);throw new AssertionError("invalid reply accepted");}catch(IOException expected){}}
    public static void main(String[] args)throws Exception{
        var f=new NativeLightWire.Field("world",-2,3,-64,384,true);var positions=List.of(new NativeLightWire.SamplePos(-32,-64,48),new NativeLightWire.SamplePos(-18,319,63));int checks=0;
        Object old=System.getProperties().put(NativeLightWire.KEY,(Function<byte[],byte[]>)NativeLightSampleWireProof::reply);String oldV=System.getProperty("cim.native.light.sample.version");
        try{
            System.clearProperty("cim.native.light.sample.version");if(!NativeLightWire.samples(f,19,positions).isEmpty())throw new AssertionError("old bridge not guarded");checks++;
            System.setProperty("cim.native.light.sample.version","2");var samples=NativeLightWire.samples(f,19,positions);
            if(!samples.get(positions.get(0)).equals(new NativeLightWire.Sample(2,11,false,4))||!samples.get(positions.get(1)).equals(new NativeLightWire.Sample(3,12,true,5)))throw new AssertionError("exact sample values");checks++;
            for(mode=1;mode<=5;mode++){mustFail(f,positions);checks++;}
            mode=0;mustFail(f,List.of(new NativeLightWire.SamplePos(-17,5,64)));checks++;
            mustFail(f,List.of(positions.get(0),positions.get(0)));checks++;
        }finally{if(old==null)System.getProperties().remove(NativeLightWire.KEY);else System.getProperties().put(NativeLightWire.KEY,old);if(oldV==null)System.clearProperty("cim.native.light.sample.version");else System.setProperty("cim.native.light.sample.version",oldV);}
        System.out.println("Source sample wire proof "+checks+" checks passed");
    }
}
