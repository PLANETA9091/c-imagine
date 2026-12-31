import com.mojang.blaze3d.platform.NativeImage;
import java.nio.file.*;
import java.util.Arrays;
import java.security.MessageDigest;
import java.util.HexFormat;
/** Unmodified stock NativeImage reads actual original RGBA slices, including alpha. */
public class NativeMaterialReadback {
 static void require(boolean b,String m){if(!b)throw new AssertionError(m);}
 public static void main(String[] args)throws Exception{
  try(NativeImage img=NativeImage.read(Files.readAllBytes(Path.of(args[0])))){
   int w=img.getWidth(),h=img.getHeight();require(w==2048&&h==1024,"atlas");
   int[] abgr=img.getPixelsABGR();
   int n=0;long sum=0;
   for(String line:Files.readAllLines(Path.of(args[1]))){
    String[] t=line.split("\\t");
    int id=Integer.parseInt(t[0]),x=Integer.parseInt(t[1]),y=Integer.parseInt(t[2]),sw=Integer.parseInt(t[3]),sh=Integer.parseInt(t[4]);
    require(id==n&&x>=0&&y>=0&&x+sw<=w&&y+sh<=h,"rect "+id);
    MessageDigest d=MessageDigest.getInstance("SHA-256");
    for(int row=0;row<sh;row++)for(int col=0;col<sw;col++){
      int p=abgr[(y+row)*w+x+col];
      for(int c=0;c<4;c++)d.update((byte)(p>>>(8*c)));
    }
    require(HexFormat.of().formatHex(d.digest()).equals(t[5]),"RGBA source crop mismatch "+id);
    sum+=(long)sw*sh;n++;
   }
   require(n==2469,"source bank size");
   System.out.println("NativeImage exact original RGBA crops: "+n+" native sprite IDs, "+sum+" source pixels, including transparent pixels");
  }
  byte[] expected=Files.readAllBytes(Path.of(args[3]));
  try(NativeImage img=NativeImage.read(Files.readAllBytes(Path.of(args[2])))){
   int[] px=img.getPixelsABGR();require(img.getWidth()==256&&px.length==(expected.length/3+255)/256*256,"metadata extent");
   byte[] got=new byte[px.length*3];
   for(int i=0;i<px.length;i++){require((px[i]>>>24)==255,"metadata alpha");for(int c=0;c<3;c++)got[i*3+c]=(byte)(px[i]>>>(8*c));}
   require(Arrays.equals(Arrays.copyOf(got,expected.length),expected),"metadata mismatch");
   for(int i=expected.length;i<got.length;i++)require(got[i]==0,"metadata pad");
   System.out.println("NativeImage exact material/animation metadata bytes "+expected.length+" SHA256 "+HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(expected)));
  }
 }
}
