import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.MipmapGenerator;
import java.nio.file.*;
import java.util.*;
import java.io.*;
import java.security.*;

/** Exact original installed native source SpriteContents mip recipe (1.21.1).
 * Original source asset bytes are user-local private inputs; output is private
 * original data, no publishing. No GL/client/game launch.
 */
public class NativeOriginalMipBank {
 static String sha(byte[] b)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}
 static byte[] rgba(NativeImage img){
  byte[] b=new byte[img.getWidth()*img.getHeight()*4];int i=0;
  for(int y=0;y<img.getHeight();y++)for(int x=0;x<img.getWidth();x++){
   int c=img.getPixelRGBA(x,y);
   b[i++]=(byte)c;b[i++]=(byte)(c>>>8);b[i++]=(byte)(c>>>16);b[i++]=(byte)(c>>>24);
  }
  return b;
 }
 public static void main(String[] args)throws Exception{
  Path list=Path.of(args[0]),dir=Path.of(args[1]),out=Path.of(args[2]);Files.createDirectory(out);
  long offset=0;int count=0;var seen=new HashSet<String>();
  try(var meta=Files.newBufferedWriter(out.resolve("native-mip-rows.tsv"));var data=new BufferedOutputStream(Files.newOutputStream(out.resolve("native-mips.rgba")))){
   for(String line:Files.readAllLines(list)){
    String[] r=line.split("\\t");String h=r[0];int w=Integer.parseInt(r[1]),hg=Integer.parseInt(r[2]);
    if(!seen.add(h)||w%16!=0||hg%16!=0)throw new IllegalStateException("source sheet dimensions/identity");
    Path png=dir.resolve(h+".png");byte[] src=Files.readAllBytes(png);if(!sha(src).equals(h))throw new IllegalStateException("source sheet SHA");
    try(var img=NativeImage.read(new ByteArrayInputStream(src))){
     if(img.getWidth()!=w||img.getHeight()!=hg)throw new IllegalStateException("native source image size");
     var levels=MipmapGenerator.generateMipLevels(new NativeImage[]{img},4);
     if(levels.length!=5||levels[0]!=img)throw new IllegalStateException("native source level count/identity");
     try{
      for(int l=0;l<=4;l++){
       NativeImage m=levels[l];if(m.getWidth()!=w>>l||m.getHeight()!=hg>>l)throw new IllegalStateException("native mip dims");
       byte[] b=rgba(m);
       meta.write(h+"\t"+l+"\t"+m.getWidth()+"\t"+m.getHeight()+"\t"+(l==0?-1:offset)+"\t"+b.length+"\t"+sha(b));meta.newLine();
       if(l>0){data.write(b);offset+=b.length;}
      }
     }finally{for(int l=1;l<levels.length;l++)levels[l].close();}
    }
    count++;
   }
  }
  System.out.printf("Native original SpriteContents MipmapGenerator PASS sheets=%d levels=%d bytes=%d%n",count,count*5,offset);
  System.out.println(MipmapGenerator.class.getProtectionDomain().getCodeSource().getLocation());
 }
}
