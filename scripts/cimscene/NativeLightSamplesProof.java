package dev.cim.f2v;
import java.util.*;
public class NativeLightSamplesProof{
 public static void main(String[] args){
  Random r=new Random(1221);int checks=0;
  for(int sy=-5;sy<21;sy++){
   byte[] bytes=new byte[2048];r.nextBytes(bytes);
   List<NativeLightWire.Layer> layers=List.of(new NativeLightWire.Layer(sy,2,bytes));
   for(int y=0;y<16;y++)for(int z=0;z<16;z++)for(int x=0;x<16;x++){
    int i=(y*16+z)*16+x;int expected=(i%2==0?bytes[i/2]&15:(bytes[i/2]&0xff)>>4);
    if(NativeLightSamples.value(layers,x-32,sy*16+y,z+48)!=expected)throw new AssertionError("source nibble mismatch");checks++;
   }
   if(NativeLightSamples.value(layers,0,(sy+1)*16,0)!=null)throw new AssertionError("missing as zero");checks++;
   if(NativeLightSamples.value(List.of(new NativeLightWire.Layer(sy,1,new byte[0])),0,sy*16,0)!=0)throw new AssertionError("explicit zero");checks++;
  }
  System.out.println("Original display light nibble proof "+checks+" checks passed");
 }
}
