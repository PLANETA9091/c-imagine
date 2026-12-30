import java.nio.file.*;import java.util.*;
public class RawAnchorCenterFooterTest {
 static void ck(boolean ok){if(!ok)throw new AssertionError();}
 static void put(byte[] a,int i,int n){a[i]=(byte)(n/192);a[i+1]=(byte)(n%192);}
 public static void main(String[] args)throws Exception{
  byte[] page;if(args.length>0){page=Files.readAllBytes(Path.of(args[0]));}else{page=new byte[16384];int[] pre={171,23,157,49,82,191,10,66,54,8,2,12};for(int i=0;i<pre.length;i++)page[i]=(byte)pre[i];put(page,124,6000);put(page,126,16128);put(page,132,256);put(page,138,128);}
  byte[] original=page.clone();var rng=new Random(710231);int cases=0;
  for(int i=0;i<10004;i++){
    int x=i==0?-30_000_000:i==1?30_000_000:i==2?-1:i==3?0:rng.nextInt(60_000_001)-30_000_000;
    var c=new RawAnchorCenterFooter.Center(x,i%2==0?x:-x,42);
    byte[] p=RawAnchorCenterFooter.encode(page,c).orElseThrow(), w=page.clone();System.arraycopy(p,0,w,RawAnchorCenterFooter.OFFSET,p.length);ck(RawAnchorCenterFooter.decode(w).orElseThrow().equals(c));ck(Arrays.equals(page,original));Arrays.fill(w,RawAnchorCenterFooter.OFFSET,RawAnchorCenterFooter.OFFSET+p.length,(byte)0);ck(Arrays.equals(w,original));cases++;}
  ck(RawAnchorCenterFooter.decode(page).isEmpty());var c=new RawAnchorCenterFooter.Center(3,8,-2);
  byte[] full=page.clone();put(full,138,16105-(((full[124]&255)*192)+(full[125]&255)));ck(RawAnchorCenterFooter.encode(full,c).isEmpty());
  full=page.clone();full[16110]=1;ck(RawAnchorCenterFooter.encode(full,c).isEmpty());
  full=page.clone();full[126]=0;ck(RawAnchorCenterFooter.encode(full,c).isEmpty());
  byte[] p=RawAnchorCenterFooter.encode(page,c).orElseThrow(),w=page.clone();System.arraycopy(p,0,w,16104,18);w[16110]=(byte)255;ck(RawAnchorCenterFooter.decode(w).isEmpty());
  byte[] nat=RawAnchorCenterFooter.toNativeMapPatch(p,n->255-n);for(int i=0;i<18;i++)ck((nat[i]&255)==255-(p[i]&255));
  ck(RawAnchorCenterFooter.PATCH_X+RawAnchorCenterFooter.PATCH_Y*128==16104); ck(RawAnchorCenterFooter.PATCH_X+18<=128);
  // Every relevant rectangle boundary, outside and inside. Input must remain immutable.
  for(int x:new int[]{0,99,104,109,121,122,127})for(int y:new int[]{0,124,125,126})
   for(int width:new int[]{1,128-x})for(int height:new int[]{1,128-y}){
    byte[] rect=new byte[width*height];Arrays.fill(rect,(byte)3);byte[] desired=rect.clone();
    for(int row=0;row<height;row++)for(int col=0;col<width;col++)
     if(y+row==125&&x+col>=104&&x+col<122)desired[row*width+col]=nat[x+col-104];
    var actual=RawAnchorCenterFooter.overlayExistingPatch(x,y,width,height,rect,nat);
    ck(Arrays.equals(actual.orElse(rect),desired));for(byte g:rect)ck(g==3);
   }
  System.out.println("PASS "+cases+" coordinate roundtrips; immutable canonical bytes; reversible overlay; refusal of occupied/invalid layout and coordinates; mapped native patch");
 }
}
