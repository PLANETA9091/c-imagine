package dev.cim.f2v;
import com.google.gson.*;
import java.nio.file.*;
/** Actual source original optical values and native palette plus explicit
 * synthetic wider state-ID boundary controls; no ABI6 shader/visual claim. */
public final class NativeWideOpticalCellProof{
 public static void main(String[] args)throws Exception{
    var p=JsonParser.parseString(Files.readString(Path.of(args[0]))).getAsJsonObject().getAsJsonArray("packetBytes");byte[] palette=new byte[p.size()];for(int i=0;i<p.size();i++)palette[i]=(byte)p.get(i).getAsInt();
    int actual=0;
    for(String line:Files.readAllLines(Path.of(args[1]))){
      var e=JsonParser.parseString(line).getAsJsonObject();if(!"scene-optical-halo".equals(e.get("event").getAsString()))continue;
      for(var value:e.getAsJsonArray("rows")){
        var r=value.getAsJsonObject();var cell=new NativeWideOpticalCell(r.get("statePlusOne").getAsInt(),r.get("sky").getAsInt(),r.get("block").getAsInt(),r.get("lightBlock").getAsInt(),r.get("emission").getAsInt(),r.get("flags").getAsInt(),(int)r.get("shadeBrightnessBits").getAsLong());
        if(!cell.equals(NativeWideOpticalCell.decode(cell.encode(palette),palette,65593))||!cell.equals(NativeWideOpticalCell.fromLegacy(cell.toLegacy())))throw new AssertionError("Original source optical row changed");
        actual++;
      }
    }
    int controls=0;for(int id:new int[]{1,65593,131071,131072,2000000,NativeWideOpticalCell.MAX_STATE_PLUS_ONE})for(int sky=0;sky<16;sky++)for(int block=0;block<16;block++){
        var c=new NativeWideOpticalCell(id,sky,block,15,15,255,Float.floatToRawIntBits(1.0f));
        byte[] raw=c.encode(palette);
        if(raw.length!=12||!c.equals(NativeWideOpticalCell.decode(raw,palette,NativeWideOpticalCell.MAX_STATE_PLUS_ONE)))throw new AssertionError("Wide optical boundary");
        controls++;
    }
    var wide=new NativeWideOpticalCell(131072,0,0,0,0,0,0);boolean refused=false;
    try{wide.toLegacy();}catch(IllegalArgumentException ex){refused=true;}if(!refused)throw new AssertionError("Wide state accepted by old ABI");
    refused=false;try{NativeWideOpticalCell.decode(wide.encode(palette),palette,65593);}catch(IllegalArgumentException ex){refused=true;}
    if(!refused||actual!=81)throw new AssertionError("Wider source registry domain failed");
    System.out.printf("PASS %d actual original known/unknown optical rows, %d synthetic wider state/light controls, same 12 actual native palette symbols, old/source-registry refusals%n",actual,controls);
 }
}
