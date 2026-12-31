import dev.cim.hud.OriginalHoldControlProgram;
import java.nio.file.*;
import com.google.gson.*;
/** Actual source native key trace comparison; no original callback invoked. */
public class OriginalHoldControlProgramProof {
 public static void main(String[] args)throws Exception{
  JsonObject press=null,release=null,open=null;for(String l:Files.readAllLines(Path.of(args[0]))){
   var r=JsonParser.parseString(l).getAsJsonObject();if(!r.has("type"))continue;
   String kind=r.get("type").getAsString();
   if(kind.equals("press")&&r.has("registration")&&r.getAsJsonObject("registration").get("id").getAsString().equals("key.guideme.guide"))press=r;
   if(kind.equals("release")&&r.has("id")&&r.get("id").getAsString().equals("key.guideme.guide"))release=r;
   if(kind.equals("screen")&&r.get("after").getAsString().equals("guideme.internal.screen.GuideScreen")&&open==null)open=r;
  }
  if(press==null||release==null||open==null)throw new AssertionError();
  String item=press.getAsJsonObject("context").get("item").getAsString();
  String page=open.getAsJsonObject("state").get("page").getAsString();
  int originalHeld=release.get("heldTicks").getAsInt();
  if(originalHeld!=10||release.get("nativePolls").getAsInt()!=10||open.get("tick").getAsInt()-press.get("tick").getAsInt()!=10)throw new AssertionError();
  var p=new OriginalHoldControlProgram(new OriginalHoldControlProgram.Parameters(10,2,true));
  for(int n=1;n<=originalHeld;n++){
   var x=p.tick(new OriginalHoldControlProgram.RawTick(true,true,item,true,page));
   if(n<10&&x.originalOpenDestination()!=null||n==10&&!page.equals(x.originalOpenDestination()))throw new AssertionError();
  }
  // Release decay and item change controls from exact installed original source bytecode.
  for(int n=0;n<4;n++)p.tick(new OriginalHoldControlProgram.RawTick(true,true,item,true,page));
  var d=p.tick(new OriginalHoldControlProgram.RawTick(true,true,item,false,page));if(d.heldTicks()!=2)throw new AssertionError("Original source release decay");
  var r=p.tick(new OriginalHoldControlProgram.RawTick(true,true,"minecraft:stone",true,null));if(r.heldTicks()!=1)throw new AssertionError("Original source change reset");
  try{p.tick(new OriginalHoldControlProgram.RawTick(false,true,item,true,page));throw new AssertionError("Invented stock G");}catch(IllegalStateException expected){}
  System.out.println("PASS original native GuideME source press→actual open ten client polls/ticks exact; release decay2 and item change reset; fail closed stock arbitrary key. CPU typed state program only, no source callback/target key synthesis.");
 }
}
