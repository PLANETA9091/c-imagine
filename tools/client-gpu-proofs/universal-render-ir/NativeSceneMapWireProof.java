import java.nio.*;
import java.nio.file.*;
import java.util.*;
import com.google.gson.*;
import io.netty.buffer.Unpooled;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData.MapPatch;
/** Actual native stock map patch wire and opaque RGB palette verification.
 * Source controls synthetic; native world clock/transport not activated. */
public class NativeSceneMapWireProof {
 static void require(boolean v,String s){if(!v)throw new AssertionError(s);}
 static int crc(int[] words){int h=0x811c9dc5;for(int i=0;i<47;i++)h=(h^words[i])*0x01000193;return h;}
 public static void main(String[] args)throws Exception{
  var p=JsonParser.parseString(Files.readString(Path.of(args[0]))).getAsJsonObject();int[] palette=new int[192],packet=new int[192];int[] reverse=new int[256];Arrays.fill(reverse,-1);
  for(int i=0;i<192;i++){
   palette[i]=p.getAsJsonArray("rgb").get(i).getAsInt();packet[i]=p.getAsJsonArray("packetBytes").get(i).getAsInt();
   require((MapColor.getColorFromPackedId(packet[i])&0xffffff)==palette[i],"palette rgb "+i);require(reverse[packet[i]]==-1,"palette unique");reverse[packet[i]]=i;
  }
  byte[] rows=Files.readAllBytes(Path.of(args[1]));var expected=ByteBuffer.wrap(Files.readAllBytes(Path.of(args[2]))).order(ByteOrder.LITTLE_ENDIAN);
  require(rows.length==256*256&&expected.remaining()==256*48*4,"input count");int checks=0;
  int[] guard={191,42,157,83,3,179,62,7};
  for(int n=0;n<256;n++){
   byte[] input=Arrays.copyOfRange(rows,n*256,n*256+256);MapPatch patch=new MapPatch(0,(n%64)*2,128,2,input);
   var buf=Unpooled.buffer();
   try{
    MapPatch.STREAM_CODEC.encode(buf,Optional.of(patch));MapPatch decoded=MapPatch.STREAM_CODEC.decode(buf).orElseThrow();
    require(buf.readableBytes()==0&&decoded.width()==128&&decoded.height()==2&&decoded.startY()==(n%64)*2&&Arrays.equals(input,decoded.mapColors()),"native patch "+n);
    byte[] data=decoded.mapColors();int[] words=new int[48];
    for(int j=0;j<8;j++){require(reverse[data[j]&255]==guard[j]&&reverse[data[248+j]&255]==guard[7-j],"guard");}
    for(int j=0;j<48;j++){
     long v=0;for(int k=0;k<5;k++){int raw=data[8+j*5+k]&255;int rgb=MapColor.getColorFromPackedId(raw)&0xffffff;int symbol=Arrays.binarySearch(palette,rgb);require(symbol>=0&&symbol==reverse[raw],"symbol");v=v*192+symbol;}
     require(v<=0xffffffffL,"u32 overflow");words[j]=(int)v;require(words[j]==expected.getInt(),"word "+j);checks++;
    }
    require(words[0]==0x43494d53&&words[1]==1&&words[2]==n&&words[10]==-1&&words[47]==crc(words),"header/tgt/checksum");
   }finally{buf.release();}
  }
  require(expected.remaining()==0,"tail");
  System.out.println("PASS "+checks+" exact stock native scene pose words / 256 real MapPatch codec roundtrips / target clock UNBOUND");
 }
}
