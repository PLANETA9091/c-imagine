import com.mojang.blaze3d.platform.NativeImage;
import java.nio.file.*;
import java.util.Arrays;
import java.security.MessageDigest;
import java.util.HexFormat;
/** Actual stock 26.3 native PNG decode, no GL context or GPU claim. */
public class NativeDictionaryReadback {
 public static void main(String[] args)throws Exception{
  byte[] expected=Files.readAllBytes(Path.of(args[1]));
  try(NativeImage img=NativeImage.read(Files.readAllBytes(Path.of(args[0])))){
   int w=img.getWidth(),h=img.getHeight();int[] abgr=img.getPixelsABGR();
   if(w!=256||h!=429||abgr.length!=w*h||expected.length!=329250)throw new AssertionError("extent");
   byte[] decoded=new byte[abgr.length*3];
   for(int i=0;i<abgr.length;i++){
    int p=abgr[i];if((p>>>24)!=255)throw new AssertionError("nonopaque texel "+i);
    for(int j=0;j<3;j++)decoded[i*3+j]=(byte)(p>>>(8*j));
   }
   if(!Arrays.equals(Arrays.copyOf(decoded,expected.length),expected))throw new AssertionError("native RGB bytes changed");
   for(int i=expected.length;i<decoded.length;i++)if(decoded[i]!=0)throw new AssertionError("padding changed");
   String hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(expected));
   System.out.println("NativeImage exact RGB dictionary readback: "+w+"x"+h+", "+abgr.length+" opaque texels, "+expected.length+" payload bytes, "+(decoded.length-expected.length)+" zero padding, SHA256 "+hash);
  }
 }
}
