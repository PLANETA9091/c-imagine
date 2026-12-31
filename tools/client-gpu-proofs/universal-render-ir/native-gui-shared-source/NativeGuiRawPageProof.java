import dev.cim.hud.NativeGuiRawPage;
import java.nio.file.*;
import java.util.*;
import com.google.gson.*;
public class NativeGuiRawPageProof {
 public static void main(String[] args)throws Exception{
  var m=JsonParser.parseString(Files.readString(Path.of(args[0]))).getAsJsonObject();
  var pal=JsonParser.parseString(Files.readString(Path.of(args[1]))).getAsJsonObject().getAsJsonArray("packetBytes");byte[] p=new byte[pal.size()];for(int i=0;i<p.length;i++)p[i]=(byte)pal.get(i).getAsInt();
  byte[] bank=Files.readAllBytes(Path.of(args[2]));var ids=new HashMap<String,Integer>();m.getAsJsonObject("rawItemRegistryTags").entrySet().forEach(x->ids.put(x.getKey(),x.getValue().getAsInt()));
  var c=new NativeGuiRawPage(p,Arrays.copyOfRange(bank,0,16384),m.get("resourceGenerationPrefix24").getAsInt(),m.getAsJsonArray("programs").size(),ids);
  int phase=0;for(var q:m.getAsJsonArray("phaseRows")){
   var row=q.getAsJsonObject();var h=row.getAsJsonArray("headerWords");var sf=row.getAsJsonArray("rawSourceStackFacts");var stacks=new NativeGuiRawPage.StackFact[sf.size()];int j=0;for(var x:sf){var s=x.getAsJsonObject();stacks[j++]=new NativeGuiRawPage.StackFact(s.get("identity").getAsString(),s.get("count").getAsInt(),!s.getAsJsonObject("rawComponents").entrySet().isEmpty());}
   byte[] out=c.encode(new NativeGuiRawPage.SourceFacts(h.get(3).getAsInt(),h.get(4).getAsLong(),h.get(5).getAsInt(),h.get(6).getAsInt(),h.get(7).getAsInt(),h.get(8).getAsInt(),true,false,stacks));
   if(!Arrays.equals(out,Arrays.copyOfRange(bank,phase*16384,(phase+1)*16384)))throw new AssertionError("Actual raw CIMG source phase "+phase);
   byte[] inactive=c.setActive(out,false);if(c.isActive(inactive)||!c.isActive(out)||!Arrays.equals(out,c.setActive(inactive,true)))throw new AssertionError("Inactive lifecycle");phase++;
  }
  System.out.println("PASS "+phase+" actual original raw source map pages regenerated exactly; inactive/active round trips preserving immutable tail");
 }
}
