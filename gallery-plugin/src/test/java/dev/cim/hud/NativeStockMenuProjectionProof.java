import dev.cim.hud.NativeStockMenuProjection;
import java.nio.file.*;
import java.util.*;
import com.google.gson.*;
import java.security.*;
import net.minecraft.network.HashedStack;
import net.minecraft.network.protocol.game.*;
import net.minecraft.world.inventory.ContainerInput;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;

/** Actual stock 26.3 packet classes, pure projection controls. The proof
 * does not claim a live target input or original source server action. */
public class NativeStockMenuProjectionProof {
 static void refused(Runnable r){try{r.run();throw new AssertionError("expected fail-closed");}catch(IllegalArgumentException expected){}}
 static String sha(String s)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(java.nio.charset.StandardCharsets.UTF_8)));}
 public static void main(String[] args)throws Exception{
  JsonObject frame=null;int frames=0;for(String l:Files.readAllLines(Path.of(args[0]))){var j=JsonParser.parseString(l).getAsJsonObject();if("frame".equals(j.get("type").getAsString())){frames++;if(frame==null)frame=j;}}
  if(frames!=250||!"create:schematic_table".equals(frame.get("menu").getAsString()))throw new AssertionError("Actual source menu corpus");
  int slots=frame.getAsJsonArray("slots").size();if(slots!=38)throw new AssertionError();
  // Actual original source slot order from native source capture. Target
  // container/lease below are deliberately CPU unit-control values, not a
  // reported actual native source server lease or stock client's container.
  Map<Integer,Integer> map=new HashMap<>();
  for(var v:frame.getAsJsonArray("slots")){int i=v.getAsJsonObject().get("index").getAsInt();map.put(slots-1-i,i);}
  UUID viewer=new UUID(0,42);
  var lease=new NativeStockMenuProjection.SourceLease(viewer,"minecraft:overworld",3,1,7,"create:schematic_table",sha("CPU control lease"));
  var c=new NativeStockMenuProjection.Control(NativeStockMenuProjection.ControlKind.ORIGINAL_LOCAL_CLIENT_CALLBACK,
      "com.simibubi.create.content.schematics.table.SchematicTableScreen/folderButton", -1,null,sha(frame.get("nativeChrome").toString()));
  var bridge=new NativeStockMenuProjection(viewer,13,9,lease,slots,map,Map.of(17,c),sha(frame.get("slots").toString()));
  int n=0;
  for(ContainerInput input:ContainerInput.values()){
   var packet=new ServerboundContainerClickPacket(13,9,(short)0,(byte)1,input,new Int2ObjectOpenHashMap<HashedStack>(),HashedStack.EMPTY);
   var p=NativeStockMenuProjection.decode26_3Click(packet);
   var x=bridge.mapClick(viewer,lease,p);
   if(x.originalSourceSlot()!=37||!x.input().name().equals(input.name())||x.button()!=1||x.exactOriginalSourcePredictionsAvailable())throw new AssertionError("Actual native input semantic mapping");
   n++;
  }
  var out=NativeStockMenuProjection.decode26_3Click(new ServerboundContainerClickPacket(13,9,(short)-999,(byte)0,ContainerInput.PICKUP,new Int2ObjectOpenHashMap<HashedStack>(),HashedStack.EMPTY));
  if(bridge.mapClick(viewer,lease,out).originalSourceSlot()!=-999)throw new AssertionError("Native outside click sentinel");
  var btn=bridge.mapButton(viewer,lease,NativeStockMenuProjection.decode26_3Button(new ServerboundContainerButtonClickPacket(13,17)));
  if(btn.control().kind()!=NativeStockMenuProjection.ControlKind.ORIGINAL_LOCAL_CLIENT_CALLBACK)throw new AssertionError("No pretend native server button");
  bridge.mapClose(viewer,lease,NativeStockMenuProjection.decode26_3Close(new ServerboundContainerClosePacket(13)));
  refused(()->bridge.mapClick(viewer,lease,new NativeStockMenuProjection.StockClick(13,8,0,1,NativeStockMenuProjection.Input.PICKUP,0,false)));
  refused(()->bridge.mapClick(viewer,lease,new NativeStockMenuProjection.StockClick(13,9,-2,1,NativeStockMenuProjection.Input.PICKUP,0,false)));
  refused(()->bridge.mapClick(viewer,lease,new NativeStockMenuProjection.StockClick(13,9,38,1,NativeStockMenuProjection.Input.PICKUP,0,false)));
  refused(()->bridge.mapButton(viewer,lease,new NativeStockMenuProjection.StockButton(13,18)));
  refused(()->bridge.mapClose(new UUID(0,99),lease,new NativeStockMenuProjection.StockClose(13)));
  var stale=new NativeStockMenuProjection.SourceLease(viewer,lease.sourceDimension(),4,1,7,lease.sourceMenuKey(),lease.sourceContentSHA256());
  refused(()->bridge.mapClick(viewer,stale,out));
  System.out.println("PASS "+n+" actual stock26.3 native ContainerInput packet types, outside sentinel, actual native source control intent, close; 6 stale/unknown refusals. Original Create source capture 250 frames / 38 original slots used as layout evidence. No actual source action invoked, no reconstructed source predictions.");
 }
}
