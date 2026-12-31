package dev.cim.hud;
import com.google.gson.*;
import java.util.*;
import java.nio.file.*;
import net.minecraft.network.protocol.game.*;
import net.minecraft.network.HashedStack;
import net.minecraft.world.inventory.ContainerInput;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;

/** Actual stock 26.3 native packet class controls and genuine historical
 * source-native client visual captures. Source server lease/clock envelopes
 * and target host callbacks below are explicit CPU test control values, not
 * an actual original server session or actual rendered target GUI. */
public class NativeMenuCohortProjectionProof {
 static final UUID VIEWER=new UUID(0,42),WORLD=new UUID(0,43),CHANNEL=new UUID(0,44);
 static final String REG="a".repeat(64),RES="b".repeat(64),MENUS="c".repeat(64);
 static NativeMenuCohortProjection.Scope scope=new NativeMenuCohortProjection.Scope(WORLD,"cpu-control-source",REG,RES,MENUS);
 static JsonObject ident(){
  var j=new JsonObject();j.addProperty("worldUUID",WORLD.toString());j.addProperty("sourceLifetime",scope.sourceLifetime());j.addProperty("registrySHA256",REG);j.addProperty("resourceGenerationSHA256",RES);j.addProperty("viewer",VIEWER.toString());j.addProperty("channel",CHANNEL.toString());return j;
 }
 static JsonObject row(JsonObject actualClientScreen,long seq,long tick,long epoch){
  // Synthetic native lease fields for pure CPU protocol testing. Source slot
  // identities and selected native stack codec are actual client observations.
  var j=new JsonObject();j.addProperty("schema","cim.native-source-menu-state.v1");j.addProperty("actor",VIEWER.toString());j.addProperty("dimension","minecraft:overworld");j.addProperty("sourceMenuEpoch",epoch);j.addProperty("nativeContainerId",0);j.addProperty("nativeStateRevision",2);j.addProperty("sourceMenuRegistrySHA256",MENUS);j.addProperty("isNativePlayerInventory",true);j.addProperty("nativeMenuClass","net.minecraft.world.inventory.InventoryMenu");var slots=new JsonArray();
  for(var v:actualClientScreen.getAsJsonArray("slots")){var s=v.getAsJsonObject();var x=new JsonObject();x.addProperty("slot",s.get("index").getAsInt());x.addProperty("active",s.get("active").getAsBoolean());var n=s.getAsJsonObject("item");x.add("stack",n.has("nativeStackCodec")?n.get("nativeStackCodec").deepCopy():new JsonObject());slots.add(x);}
  j.add("slots",slots);j.add("carried",new JsonObject());j.add("nativeQuickcraft",new JsonObject());j.add("nativeDataSlots",new JsonArray());j.addProperty("contentSHA256",NativeMenuCohortProjection.digest(j));
  var r=ident();r.addProperty("schema","cim.private-native-menu-cohort.v1");r.addProperty("sourceServerTick",tick);r.addProperty("privateSequence",seq);r.add("nativeMenu",j);return r;
 }
 static JsonObject poll(long after,long through,JsonObject... rows){
  var j=ident();j.addProperty("schema","cim.private-native-menu-delta.v1");j.addProperty("after",after);j.addProperty("highWater",after+rows.length);j.addProperty("throughNativeCommitTick",through);var a=new JsonArray();for(var r:rows)a.add(r.deepCopy());j.add("menus",a);return j;
 }
 static void refused(Action action)throws Exception{try{action.run();throw new AssertionError("Expected refusal");}catch(IllegalArgumentException|IllegalStateException expected){}}
 interface Action{void run()throws Exception;}
 public static void main(String[] args)throws Exception{
  JsonObject sourceScreen=null;boolean ponder=false;
  for(String l:Files.readAllLines(Path.of(args[0]))){var j=JsonParser.parseString(l).getAsJsonObject();if("SOURCE_FRAME_BEGIN".equals(j.get("type").getAsString())&&j.get("frame").getAsInt()==38)sourceScreen=j.getAsJsonObject("screen");if("NATIVE_INPUT".equals(j.get("type").getAsString())&&"OPEN".equals(j.get("op").getAsString())&&"net.createmod.ponder.foundation.ui.PonderUI".equals(j.get("screen").getAsString()))ponder=true;}
  var audit=JsonParser.parseString(Files.readString(Path.of(args[1]))).getAsJsonObject();String program=audit.get("originalProgramEvidenceSHA256").getAsString();String subject=audit.get("sourceSubject").getAsString(),scene=audit.get("sourceRegisteredSceneKey").getAsString();
  if(sourceScreen==null||!ponder||!subject.equals(sourceScreen.getAsJsonArray("slots").get(36).getAsJsonObject().getAsJsonObject("item").get("item").getAsString()))throw new AssertionError("Actual source Ponder subject capture");
  var r1=row(sourceScreen,1,7,1);var r2=row(sourceScreen,2,9,2);
  var gate=new NativeMenuCohortProjection(scope,VIEWER,CHANNEL);
  if(gate.prepare(VIEWER,poll(0,7,r1),8,20)!=null)throw new AssertionError("Future private tick gate");
  var plan=gate.prepare(VIEWER,poll(0,9,r1,r2),8,20);if(plan.sequence()!=1||!plan.changed())throw new AssertionError("No future state admitted");
  refused(()->gate.commit(plan,19));refused(()->gate.authoritativeInputSnapshot(VIEWER));if(gate.commit(plan,20)!=1)throw new AssertionError("Committed source cursor");
  var projection=new NativeStockMenuProjection(VIEWER,13,9,gate.authoritativeInputSnapshot(VIEWER).lease(),46,Map.of(4,36),Map.of(17,new NativeStockMenuProjection.Control(NativeStockMenuProjection.ControlKind.ORIGINAL_LOCAL_CLIENT_CALLBACK,"original-ponder-component-open",-1,null,program),18,new NativeStockMenuProjection.Control(NativeStockMenuProjection.ControlKind.ORIGINAL_LOCAL_CLIENT_CALLBACK,"source-local-folder",-1,null,program)),program);
  final int[] behavior={0,0};
  var adapter=new NativeMenuControlRouter.PrivateActorAdapter(){
   public JsonObject submitQualifiedCorrection(UUID caller,long seq,NativeStockMenuProjection.SourceClickIntent click){throw new IllegalStateException("No genuine original source correction witness");}
   public JsonObject submitOriginalNativeButton(UUID caller,long seq,NativeStockMenuProjection.SourceButtonIntent button){throw new AssertionError("No fabricated source native menu button");}
   public JsonObject submitOriginalNegotiatedControl(UUID caller,long seq,NativeStockMenuProjection.SourceButtonIntent button){throw new AssertionError("No fabricated source mod payload");}
   public JsonObject submitOriginalClose(UUID caller,long seq,NativeStockMenuProjection.SourceCloseIntent close){behavior[0]++;return new JsonObject();}
  };
  var provider=new NativeMenuControlRouter.OriginalTutorialProvider(){
   public NativeMenuControlRouter.TutorialSelection resolve(NativeStockMenuProjection.SourceButtonIntent b,NativeMenuCohortProjection.Snapshot m){return b.control().sourceProviderControlIdentity().equals("original-ponder-component-open")?new NativeMenuControlRouter.TutorialSelection("original-ponder-component-open",36,subject,REG,program,List.of(scene)):null;}
   public void openLocalTutorial(UUID v,NativeMenuControlRouter.TutorialSelection selection){if(!v.equals(VIEWER)||!selection.sourceRegisteredSceneKeys().equals(List.of(scene)))throw new AssertionError();behavior[1]++;}
  };
  var router=new NativeMenuControlRouter(gate,adapter,provider);
  var local=router.button(VIEWER,1,projection,new ServerboundContainerButtonClickPacket(13,17));if(local.get("sourceNativeActionInvoked").getAsBoolean()||behavior[1]!=1)throw new AssertionError("Only target tutorial callback");
  refused(()->router.button(VIEWER,1,projection,new ServerboundContainerButtonClickPacket(13,18)));
  refused(()->router.click(VIEWER,1,projection,new ServerboundContainerClickPacket(13,9,(short)4,(byte)0,ContainerInput.PICKUP,new Int2ObjectOpenHashMap<HashedStack>(),HashedStack.EMPTY)));
  router.close(VIEWER,1,projection,new ServerboundContainerClosePacket(13));if(behavior[0]!=1)throw new AssertionError("Original native close intent only");
  var next=gate.prepare(VIEWER,poll(1,9,r2),9,22);gate.commit(next,22);refused(()->router.button(VIEWER,2,projection,new ServerboundContainerButtonClickPacket(13,17)));
  var foreign=poll(0,7,r1);foreign.addProperty("viewer",UUID.randomUUID().toString());refused(()->new NativeMenuCohortProjection(scope,VIEWER,CHANNEL).prepare(VIEWER,foreign,7,10));
  var tampered=poll(0,7,r1);tampered.getAsJsonArray("menus").get(0).getAsJsonObject().getAsJsonObject("nativeMenu").addProperty("nativeStateRevision",999);refused(()->new NativeMenuCohortProjection(scope,VIEWER,CHANNEL).prepare(VIEWER,tampered,7,10));
  System.out.println("PASS private source commit watermark, future menu buffering, stale lease, wrong viewer, wrong world-through, digest tamper, gated correction. Actual native stock button maps exact actual original Ponder subject/program to target-local provider control only; typed close intent only. Synthetic protocol control clock/actor and target callback, no original native source server action or target GUI rendering.");
 }
}
