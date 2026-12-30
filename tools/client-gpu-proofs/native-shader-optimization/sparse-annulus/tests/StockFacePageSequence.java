import java.nio.file.*;import java.util.*;import java.security.MessageDigest;
import net.minecraft.world.level.material.MapColor;import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;import net.minecraft.world.level.saveddata.maps.MapItemSavedData.MapPatch;
import net.minecraft.world.entity.decoration.ItemFrame;import net.minecraft.core.Direction;import net.minecraft.core.BlockPos;import net.minecraft.world.phys.AABB;import io.netty.buffer.Unpooled;

/** Runs only against authorized, captured canonical source action fixtures and stock 26.3 classes.
 * Actual native MapPatch codec + client map mutation; actual native ItemFrame AABB/isPickable.
 * Doesn't launch a world or claim full packet-only client entity/picking integration. */
public class StockFacePageSequence {
 static int checks=0;static void ck(boolean ok,String msg){checks++;if(!ok)throw new AssertionError(msg);}
 static String hash(byte[] b)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}
 static int transmit(MapItemSavedData live,MapPatch patch){var buffer=Unpooled.buffer();try{MapPatch.STREAM_CODEC.encode(buffer,Optional.of(patch));int n=buffer.readableBytes();MapPatch decoded=MapPatch.STREAM_CODEC.decode(buffer).orElseThrow();ck(buffer.readableBytes()==0,"native trailing payload");decoded.applyToMap(live);return n;}finally{buffer.release();}}
 static MapPatch diff(byte[] before,byte[] now,byte[] footer){int xmin=128,ymin=128,xmax=-1,ymax=-1;for(int i=0;i<16384;i++)if(before[i]!=now[i]){int x=i&127,y=i>>7;xmin=Math.min(xmin,x);xmax=Math.max(xmax,x);ymin=Math.min(ymin,y);ymax=Math.max(ymax,y);}if(xmax<xmin)return null;int w=xmax-xmin+1,h=ymax-ymin+1;byte[] sub=new byte[w*h];for(int y=0;y<h;y++)System.arraycopy(now,(y+ymin)*128+xmin,sub,y*w,w);return new MapPatch(xmin,ymin,w,h,RawFacePieceFooter.overlayExistingPatch(xmin,ymin,w,h,sub,footer).orElse(sub));}
 static <T>T alloc(Class<T> c)throws Exception{var f=sun.misc.Unsafe.class.getDeclaredField("theUnsafe");f.setAccessible(true);return c.cast(((sun.misc.Unsafe)f.get(null)).allocateInstance(c));}
 static double distance(AABB b,double x,double y,double z){double dx=Math.max(0,Math.max(b.minX-x,x-b.maxX)),dy=Math.max(0,Math.max(b.minY-y,y-b.maxY)),dz=Math.max(0,Math.max(b.minZ-z,z-b.maxZ));return Math.sqrt(dx*dx+dy*dy+dz*dz);}
 public static void main(String[] args)throws Exception{
  net.minecraft.SharedConstants.tryDetectVersion();net.minecraft.server.Bootstrap.bootStrap();ck(args.length==5,"palette list plus four actual source symbol pages");
  int[] rgb=Files.lines(Path.of(args[0])).mapToInt(Integer::parseInt).toArray(), toNative=new int[192],toSymbol=new int[256];Arrays.fill(toNative,-1); Arrays.fill(toSymbol,-1);
  for(int n=0;n<256;n++){int c=MapColor.getColorFromPackedId(n);if((c>>>24)==0)continue;for(int s=0;s<192;s++)if((c&0xffffff)==rgb[s]){if(toNative[s]==-1)toNative[s]=n;toSymbol[n]=s;}}for(int v:toNative)ck(v>=0,"missing stock palette color");
  Map<Integer,MapItemSavedData> live=new TreeMap<>();byte[] priorBytes=null,finalCanonical=null;int patches=0,newMaps=0,retired=0;long wireBytes=0;
  var eye=new RawFaceCarrierPlan.Eye(19.5,100.5,.5,5,true);RawFaceCarrierPlan.Plan prior=null;
  // Native frame AABB and positive pickability: position must remain outside reach.
  var itemFrame=alloc(ItemFrame.class);ck(itemFrame.isPickable(),"stock item frame actually pickable");var nativeBox=ItemFrame.class.getDeclaredMethod("createBoundingBox",BlockPos.class,Direction.class,boolean.class);nativeBox.setAccessible(true);
  var rand=new Random(725820);double minDist=Double.POSITIVE_INFINITY;int reachSamples=0;
  for(int step=0;step<4;step++){
   Path file=Path.of(args[step+1]);byte[] symbols=Files.readAllBytes(file),canonical=Files.readAllBytes(Path.of(file.toString().replace(".symbols",".native")));String sHash=hash(symbols),cHash=hash(canonical);finalCanonical=canonical.clone();
   for(int i=0;i<16384;i++){int sym=symbols[i]&255,n=canonical[i]&255;ck(toSymbol[n]==sym,"actual native palette symbol mismatch");toNative[sym]=n;}
   var plan=RawFaceCarrierPlan.choose(symbols,eye,prior!=null&&prior.direct());ck(plan.direct(),"actual page not safe in medium annulus");var delta=RawFaceCarrierPlan.delta(prior,plan);
   for(var f:plan.faces()){
    var pos=new BlockPos(f.x(),f.y(),f.z());var box=(AABB)nativeBox.invoke(itemFrame,pos,Direction.values()[f.direction()],true);
    ck(box.minX>=f.x()&&box.maxX<=f.x()+1&&box.minY>=f.y()&&box.maxY<=f.y()+1&&box.minZ>=f.z()&&box.maxZ<=f.z()+1,"frame AABB escapes source cell");
    for(int k=0;k<200;k++){double x,y,z;do{x=rand.nextDouble()*2.5-1.25;y=rand.nextDouble()*2.5-1.25;z=rand.nextDouble()*2.5-1.25;}while(x*x+y*y+z*z>1.25*1.25);double d=distance(box,eye.x()+x,eye.y()+y,eye.z()+z);ck(d>=12&&d>eye.actualMaxReach(),"native frame enters reach");minDist=Math.min(minDist,d);reachSamples++;}
   }
   // Retiring a direct piece is ordered after its carriers have been removed.
   for(int piece:delta.retirePieces()){
    var m=live.remove(piece);ck(m!=null,"retire piece unknown");wireBytes+=transmit(m,new MapPatch(0,0,128,128,canonical.clone()));patches++;ck(Arrays.equals(m.colors,canonical),"retire restores exact canonical data");retired++;
   }
   for(int piece:plan.pieces()){
    byte[] symbolFooter=RawFacePieceFooter.encode(symbols,piece).orElseThrow(),footer=RawFacePieceFooter.toNativeMapPatch(symbolFooter,i->toNative[i]);byte[] expected=canonical.clone();System.arraycopy(footer,0,expected,RawFacePieceFooter.OFFSET,6);
    var m=live.get(piece);
    if(m==null){
      m=MapItemSavedData.createForClient((byte)0,true,Level.OVERWORLD);live.put(piece,m);newMaps++;
      // Initial page transparent: source cell data and piece marker are already available, but visibility false.
      byte[] stage=canonical.clone();stage[143]=(byte)toNative[0];byte[] staged=RawFacePieceFooter.overlayExistingPatch(0,0,128,128,stage,footer).orElseThrow();wireBytes+=transmit(m,new MapPatch(0,0,128,128,staged));patches++;
      ck(toSymbol[m.colors[143]&255]==0,"stage unexpectedly visible");wireBytes+=transmit(m,new MapPatch(15,1,1,1,new byte[]{canonical[143]}));patches++;
    }else{
      var patch=diff(priorBytes,canonical,footer);if(patch!=null){wireBytes+=transmit(m,patch);patches++;}
    }
    ck(Arrays.equals(m.colors,expected),"native canonical source event mismatch step="+step+" piece="+piece);
    // Force independent full-map resend and dedicated marker update at fill, proving overlap and exact codec extent.
    if(step==2){byte[] decorated=RawFacePieceFooter.overlayExistingPatch(0,0,128,128,canonical,footer).orElseThrow();wireBytes+=transmit(m,new MapPatch(0,0,128,128,decorated));patches++;
      int n=transmit(m,new MapPatch(122,125,6,1,footer));ck(n==11,"six symbol native wire extent");wireBytes+=n;patches++;ck(Arrays.equals(m.colors,expected),"full resend footer mismatch");}
    byte[] decoded=symbols.clone();for(int i=RawFacePieceFooter.OFFSET;i<RawFacePieceFooter.OFFSET+6;i++)decoded[i]=(byte)toSymbol[m.colors[i]&255];ck(RawFacePieceFooter.decode(decoded).orElseThrow()==piece,"native direct mode marker decode");
   }
   ck(live.keySet().equals(new TreeSet<>(plan.pieces())),"wrong per-piece map ownership");ck(hash(symbols).equals(sHash)&&hash(canonical).equals(cHash),"immutable canonical SHA");
   System.out.printf("STEP %d actual source %s carriers %d pieceMaps %s add %d remove %d%n",step,file.getFileName(),plan.faces().size(),live.keySet(),delta.add().size(),delta.remove().size());prior=plan;priorBytes=canonical;
  }
  for(var m:live.values()){wireBytes+=transmit(m,new MapPatch(122,125,6,1,Arrays.copyOfRange(finalCanonical,16122,16128)));patches++;ck(Arrays.equals(m.colors,finalCanonical),"final native marker rollback");}
  System.out.printf(Locale.US,"PASS %d checks including %d native reach samples minimum %.5f blocks with 1.25 drift; %d native patch packets %d payload bytes; %d new map pages, %d retired; exact immutable source digests and final canonical restore%n",checks,reachSamples,minDist,patches,wireBytes,newMaps,retired);
 }
}
