import com.mojang.blaze3d.platform.NativeImage;
import java.nio.file.*;
import java.util.Arrays;
import java.security.MessageDigest;
import java.util.HexFormat;
/** Actual stock NativeImage opaque PNG decode and full v2-v3 re-expansion. */
public class NativePackedStateReadback {
 static int word(byte[] b,int i){int p=i*3;return (b[p]&255)|((b[p+1]&255)<<8)|((b[p+2]&255)<<16);}
 static void require(boolean v,String m){if(!v)throw new AssertionError(m);}
 public static void main(String[] args)throws Exception{
  byte[] expected=Files.readAllBytes(Path.of(args[1])), prior=Files.readAllBytes(Path.of(args[2]));
  require(word(expected,0)==0xc14955&&word(prior,0)==0xc14954,"ABI");
  int count=word(expected,2),models=word(expected,3),row=word(expected,4),alt=word(expected,5),nalt=word(expected,6);
  int end=word(expected,7),sentinel=word(expected,8),oldrow=word(prior,5),oldalt=word(prior,6);
  require(end*3==expected.length&&row==12&&alt==row+count&&end==alt+nalt*2&&word(prior,2)==count&&word(prior,4)==models,"header");
  try(NativeImage img=NativeImage.read(Files.readAllBytes(Path.of(args[0])))){
   int w=img.getWidth(),h=img.getHeight();int[] abgr=img.getPixelsABGR();
   require(w==256&&h==(end+255)/256&&abgr.length==w*h,"extent");
   byte[] got=new byte[abgr.length*3];
   for(int i=0;i<abgr.length;i++){
    int p=abgr[i];require((p>>>24)==255,"nonopaque "+i);
    for(int j=0;j<3;j++)got[i*3+j]=(byte)(p>>>(8*j));
   }
   require(Arrays.equals(Arrays.copyOf(got,expected.length),expected),"native RGB bytes changed");
   for(int i=expected.length;i<got.length;i++)require(got[i]==0,"padding");
   int found=0;
   for(int state=0;state<count;state++){
    int p=word(got,row+state),g=p&sentinel,f=p>>>17;
    int old=word(prior,oldrow+state*3),pack=word(prior,oldrow+state*3+1);
    require((g==sentinel?0xffffff:g)==old&&f==(pack&255)&&word(prior,oldrow+state*3+2)==0xffffff,"state "+state);
    if((f&8)!=0){
      require(found<nalt && word(got,alt+found*2)==state && word(got,alt+found*2+1)==word(prior,oldalt+(pack>>>8)),"alt "+state);
      found++;
    }else require((pack>>>8)==65535,"unexpected variant");
   }
   require(found==nalt,"sparse size");
   System.out.println("NativeImage exact: "+w+"x"+h+", "+expected.length+" payload bytes, "+count+" state candidates, "+found+" alternate samples; SHA256 "+HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(expected)));
  }
 }
}
