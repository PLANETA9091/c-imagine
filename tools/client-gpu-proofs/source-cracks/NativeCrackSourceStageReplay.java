import java.nio.file.*;
import java.util.*;
import com.google.gson.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.maps.*;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData.MapPatch;

/** Replay the exact prior original native source stage receipt into the
 * real stock 26.3 native map codec; this is not a new live mining session. */
public class NativeCrackSourceStageReplay {
 public static void main(String[] args)throws Exception{
  net.minecraft.SharedConstants.tryDetectVersion();net.minecraft.server.Bootstrap.bootStrap();
  var reg=JsonParser.parseString(Files.readString(Path.of(args[0]))).getAsJsonObject();
  NativeCrackEventWireProof.check(reg.get("registryCount").getAsInt()==77600&&reg.getAsJsonArray("gaps").isEmpty(),"complete source registry");
  var lines=Files.readAllLines(Path.of(args[1]));var rows=lines.stream().filter(s->!s.isBlank()).map(s->JsonParser.parseString(s).getAsJsonObject()).toList();
  NativeCrackEventWireProof.check(rows.size()==11,"real ten source stages and terminal abort");
  String state=rows.getFirst().get("state").getAsString();int wire=-1;
  for(var e:reg.getAsJsonObject("byNativeId").entrySet())if(e.getValue().getAsString().equals(state)){NativeCrackEventWireProof.check(wire<0,"unique canonical source");wire=Integer.parseInt(e.getKey())+1;}
  NativeCrackEventWireProof.check(wire>1,"real source registry wire");
  var pos=rows.getFirst().getAsJsonArray("pos");int x=pos.get(0).getAsInt(),y=pos.get(1).getAsInt(),z=pos.get(2).getAsInt();
  int ox=Math.floorDiv(x,8)*8,oy=Math.floorDiv(y,8)*8,oz=Math.floorDiv(z,8)*8;
  int cell=NativeCrackEventWireProof.coreIndex(x-ox,y-oy,z-oz);int[] raw=new int[512];Arrays.fill(raw,1);raw[cell]=wire;
  var palette=new NativeCrackEventWireProof.Palette();var sender=new NativeCrackEventWireProof.Sender(palette,raw,7);
  palette.put(sender.published,12,4,ox+64000000L);palette.put(sender.published,16,4,oy+64000000L);palette.put(sender.published,20,4,oz+64000000L);
  var id=new MapId(2150553);var receiver=MapItemSavedData.createForClient((byte)0,true,Level.OVERWORLD);
  NativeCrackEventWireProof.transmit(id,receiver,new MapPatch(0,0,128,128,sender.published));
  var sizes=new ArrayList<Integer>();var intervals=new ArrayList<Long>();long last=-1;
  for(int i=0;i<rows.size();i++){var row=rows.get(i);long ms=row.get("ms").getAsLong();if(last>=0){NativeCrackEventWireProof.check(ms>last,"monotonic original event time");intervals.add(ms-last);}last=ms;
   NativeCrackEventWireProof.check(state.equals(row.get("state").getAsString()),"original target state");
   int st=row.get("stage").getAsInt();boolean terminal=i==10;
   NativeCrackEventWireProof.check(terminal?st==-1&&row.get("stop").getAsBoolean():st==i&&row.getAsJsonArray("pos").equals(pos),"original source event stage and target");
   var next=sender.update(terminal?List.of():List.of(new NativeCrackEventWireProof.Target(cell,wire,7,st)));
   int bytes=NativeCrackEventWireProof.transmit(id,receiver,NativeCrackEventWireProof.diff(sender.published,next));sender.commit(next);sizes.add(bytes);
   NativeCrackEventWireProof.check(palette.stage(receiver.colors,raw).equals(terminal?Map.of():Map.of(cell,st)),"actual native map client stage");
   NativeCrackEventWireProof.check(palette.get(receiver.colors,12,4)==ox+64000000L&&palette.get(receiver.colors,16,4)==oy+64000000L&&palette.get(receiver.colors,20,4)==oz+64000000L,"world tile origin preserved");
   if(i>0)NativeCrackEventWireProof.check(bytes==1,"one symbol original source stage");
  }
  var out=new JsonObject();out.addProperty("checks",NativeCrackEventWireProof.checks);out.addProperty("sourceState",state);out.addProperty("globalWireId",wire);out.addProperty("cell",cell);
  out.add("sourcePosition",pos);out.add("nativePatchBytes",new Gson().toJsonTree(sizes));out.add("originalIntervalsMs",new Gson().toJsonTree(intervals));
  out.addProperty("sourceRecordedGameplay",true);out.addProperty("targetNativeCodecReplay",true);out.addProperty("newLiveTargetGameplay",false);
  Files.writeString(Path.of(args[2]),new GsonBuilder().setPrettyPrinting().create().toJson(out)+"\n");System.out.println(out);
 }
}
