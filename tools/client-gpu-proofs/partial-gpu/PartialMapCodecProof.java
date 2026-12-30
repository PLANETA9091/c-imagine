import java.nio.file.*;
import java.util.*;
import io.netty.buffer.Unpooled;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData.MapPatch;
import net.minecraft.world.level.Level;
public class PartialMapCodecProof {
 static int checks;
 static void ck(boolean ok,String msg){checks++;if(!ok)throw new AssertionError(msg);}
 static MapPatch roundTrip(MapPatch p){var b=Unpooled.buffer();try {MapPatch.STREAM_CODEC.encode(b,Optional.of(p));var q=MapPatch.STREAM_CODEC.decode(b).orElseThrow();ck(b.readableBytes()==0,"wire exhausted");ck(q.startX()==p.startX()&&q.startY()==p.startY()&&q.width()==p.width()&&q.height()==p.height()&&Arrays.equals(p.mapColors(),q.mapColors()),"wire exact");return q;}finally{b.release();}}
 static void export(Path p,byte[] map)throws Exception {byte[] out=new byte[map.length*4];for(int i=0;i<map.length;i++){int c=MapColor.getColorFromPackedId(map[i]);out[4*i]=(byte)(c>>16);out[4*i+1]=(byte)(c>>8);out[4*i+2]=(byte)c;out[4*i+3]=(byte)(c>>>24);}Files.write(p,out);}
 public static void main(String[] args)throws Exception{
  net.minecraft.SharedConstants.tryDetectVersion();net.minecraft.server.Bootstrap.bootStrap();
  var colors=new TreeMap<Integer,Integer>();for(int i=0;i<256;i++){int c=MapColor.getColorFromPackedId(i);if((c>>>24)==255)colors.putIfAbsent(c&0xFFFFFF,i);}
  ck(colors.size()>=192,"192 opaque symbols");
  int[] rgb=new int[192],code=new int[192];int n=0;for(var e:colors.entrySet()){if(n==192)break;rgb[n]=e.getKey();code[n++]=e.getValue();}
  Path source=Path.of(args[0]), dest=Path.of(args[1]);Files.createDirectories(dest);Files.writeString(dest.resolve("stock-map-palette.json"),"{\"rgb\":"+Arrays.toString(rgb)+"}");byte[] syms=Files.readAllBytes(source), packed=new byte[16384];
  ck(syms.length==packed.length,"map extent");for(int i=0;i<packed.length;i++){int v=syms[i]&255;ck(v<192,"symbol range");packed[i]=(byte)code[v];}
  var map=MapItemSavedData.createForClient((byte)0,true,Level.OVERWORLD);
  roundTrip(new MapPatch(0,0,128,128,packed)).applyToMap(map);
  for(int i=0;i<packed.length;i++){ck(map.colors[i]==packed[i],"initial map raw");ck(Arrays.binarySearch(rgb,MapColor.getColorFromPackedId(map.colors[i])&0xffffff)==(syms[i]&255),"initial map RGB decode");}
  export(dest.resolve("map-before.rgba"),map.colors);
  int pixel=128+2*((3*12+3)*12+3)+1;
  ck((syms[pixel-1]&255)==0&&(syms[pixel]&255)>1,"original ladder state");
  int before=syms[pixel]&255;byte[] edited=syms.clone();edited[pixel]=1;
  roundTrip(new MapPatch(pixel%128,pixel/128,1,1,new byte[]{(byte)code[1]})).applyToMap(map);
  for(int i=0;i<packed.length;i++){ck(map.colors[i]==(i==pixel?(byte)code[1]:packed[i]),"only one byte changed");ck(Arrays.binarySearch(rgb,MapColor.getColorFromPackedId(map.colors[i])&0xffffff)==(edited[i]&255),"edited map RGB decode");}
  export(dest.resolve("map-after.rgba"),map.colors);Files.write(dest.resolve("map-after.symbols"),edited);
  System.out.println("PASS "+checks+" actual MapPatch codec + RGB checks; full numeric page, same map one-byte edit "+pixel+", dictionary "+before+" -> 1 (air); unchanged program table");
 }
}
