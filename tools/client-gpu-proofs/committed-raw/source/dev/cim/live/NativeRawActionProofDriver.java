package dev.cim.live;
import java.nio.file.*;import java.util.*;import java.io.*;
import net.minecraft.core.BlockPos;import net.minecraft.core.Direction;import net.minecraft.core.registries.BuiltInRegistries;import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
/** Private isolated actual original use-on test. Does not connect to,
 * write or query the user's Paper server/world. Test JAR only. */
final class NativeRawActionProofDriver{
 static final UUID WORLD=UUID.fromString("12345678-1000-4000-8000-000000000054");
 static void install(){if(System.getProperty("cim.rawActionProofDirectory")!=null)NeoForge.EVENT_BUS.addListener(NativeRawActionProofDriver::run);}
 record Action(UUID nonce,String result){}
 static Action use(UUID player,BlockPos clicked,String clickedId,String knownState,String kept,String item,BlockPos ground,boolean omit){
  UUID nonce=UUID.randomUUID();BlockPos target=clicked.above();var states=new LinkedHashMap<BlockPos,String>();
  for(var c:List.of(clicked,target))for(int x=-1;x<=1;x++)for(int y=-1;y<=1;y++)for(int z=-1;z<=1;z++){
   var p=c.offset(x,y,z);states.put(p,p.equals(clicked)?knownState:p.equals(ground)?"minecraft:stone":"minecraft:air");
  }
  if(omit)states.remove(clicked.relative(Direction.EAST));
  var in=new StringBuilder(String.join("\t","use-on",player.toString(),"CIMRawActionProof",Integer.toString(clicked.getX()),Integer.toString(clicked.getY()),Integer.toString(clicked.getZ()),"up",clickedId,"0",Double.toString(clicked.getX()+.5),Double.toString(clicked.getY()+1.),Double.toString(clicked.getZ()+.5),Double.toString(clicked.getX()+.5),Double.toString(clicked.getY()+1.),Double.toString(clicked.getZ()+2.5),"180","45",WORLD.toString(),nonce.toString()));
  states.forEach((p,state)->in.append("\nnb\t").append(p.getX()).append('\t').append(p.getY()).append('\t').append(p.getZ()).append('\t').append(state));
  if(kept!=null)in.append("\nclickbe\t").append(kept);
  var stack=new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(item)));if(stack.isEmpty())throw new IllegalStateException("unknown original item "+item);in.append("\ninv\t0\t").append(LiveProtocol.encode(stack));
  return new Action(nonce,LiveProtocol.call(in.toString()));
 }
 static Action breakPanel(UUID player,BlockPos p,String knownState,String kept,BlockPos ground){
  UUID nonce=UUID.randomUUID();var in=new StringBuilder(String.join("\t","break",player.toString(),"CIMRawActionProof","create:copycat_panel",Integer.toString(p.getX()),Integer.toString(p.getY()),Integer.toString(p.getZ())));
  in.append("\nstate\t").append(knownState).append("\nbe\t").append(kept);
  for(int x=-1;x<=1;x++)for(int y=-1;y<=1;y++)for(int z=-1;z<=1;z++){var at=p.offset(x,y,z);in.append("\nnb\t").append(at.getX()).append('	').append(at.getY()).append('	').append(at.getZ()).append('	').append(at.equals(p)?knownState:at.equals(ground)?"minecraft:stone":"minecraft:air");}
  in.append("\nraw-action\t").append(WORLD).append('	').append(nonce);
  in.append("\ninv\t0\t").append(LiveProtocol.encode(new ItemStack(net.minecraft.world.item.Items.DIAMOND_PICKAXE)));
  return new Action(nonce,LiveProtocol.call(in.toString()));
 }
 static String one(Action a,String prefix)throws IOException{var rows=a.result.lines().filter(l->l.startsWith(prefix)).toList();if(rows.size()!=1)throw new IOException("expected one "+prefix+" got "+rows.size());return rows.getFirst();}
 static void checkCanonical(Action a,String expected)throws IOException{
  String[] d=one(a,"native-dynamic-context\t").split("\t",-1);
  if(d.length!=10||!expected.equals(NativeRawNbtCanonical.sha(Base64.getDecoder().decode(d[8]))))throw new IOException("actual original action native NBT semantic digest differs");
 }
 static String[] receipt(Action a,BlockPos expected)throws IOException{
  String[] h=one(a,"native-raw-action\t").split("\t",-1);if(h.length!=5||!WORLD.toString().equals(h[1])||!a.nonce.toString().equals(h[2])||!h[3].equals("1"))throw new IOException("actual source receipt header");
  String row=one(a,"native-raw-action-row\t");if(!NativeRawActionClosure.sha(row+"\n").equals(h[4]))throw new IOException("actual source closure digest");
  String[] p=row.split("\t",-1);if(p.length!=18||Integer.parseInt(p[1])!=expected.getX()||Integer.parseInt(p[2])!=expected.getY()||Integer.parseInt(p[3])!=expected.getZ())throw new IOException("actual source changed cell");return p;
 }
 static void run(ServerStartedEvent ignored){
  Path dir=Path.of(System.getProperty("cim.rawActionProofDirectory"));
  try{
   if(!Files.isRegularFile(dir.resolve("private-source-test-authorization"))||!Boolean.getBoolean("cim.rawCommittedDelta"))throw new IOException("private source proof not authorized");
   UUID player=UUID.randomUUID();var ground=new BlockPos(9700,180,9700);var target=ground.above();
   Action blank=use(player,ground,"-","minecraft:stone",null,"create:copycat_panel",ground,false);Files.writeString(dir.resolve("blank-original-response.txt"),blank.result);
   String[] placed=one(blank,"placed\t").split("\t",6);String kept=one(blank,"placedbe\t").substring("placedbe\t".length());
   if(placed.length!=6||!placed[1].equals("create:copycat_panel")||!Integer.toString(target.getY()).equals(placed[3]))throw new IOException("actual original blank panel placement");
   String[] a=receipt(blank,target);checkCanonical(blank,a[16]);if(!a[4].equals("1")||!a[13].equals("48305")||!a[12].equals(placed[5]))throw new IOException("actual native blank material row");
   Action fill=use(player,target,"create:copycat_panel",placed[5],kept,"create:andesite_casing",ground,false);Files.writeString(dir.resolve("fill-original-response.txt"),fill.result);
   String[] b=receipt(fill,target);checkCanonical(fill,b[16]);if(!b[6].equals("48305")||!b[13].equals("45903")||!b[5].equals(b[12])||!b[9].equals(a[16])||b[9].equals(b[16])||!fill.result.contains("blockacted\t1"))throw new IOException("actual native Copycat material-only commit");
   String filled=one(fill,"usedbe\t").substring("usedbe\t".length());
   Action mine=breakPanel(player,target,placed[5],filled,ground);Files.writeString(dir.resolve("mine-original-response.txt"),mine.result);
   String[] removed=receipt(mine,target);if(!removed[6].equals("45903")||!removed[9].equals(b[16])||!removed[11].equals("1")||!mine.result.contains("broken\ttrue"))throw new IOException("actual original Copycat mining commit");
   var ground2=new BlockPos(9720,180,9700);Action missing=use(UUID.randomUUID(),ground2,"-","minecraft:stone",null,"create:copycat_panel",ground2,true);Files.writeString(dir.resolve("missing-original-response.txt"),missing.result);
   if(missing.result.contains("native-raw-action\t"))throw new IOException("incomplete original source context admitted");
   Files.writeString(dir.resolve("complete.json"),"{\"actualOriginalUseActions\":4,\"genuineBlankPlacement\":true,\"genuineMaterialChange\":true,\"genuineMiningCommit\":true,\"canonicalNativeNBTMatchesIndependentLedger\":true,\"incompleteContextRefused\":true,\"originalBlankMaterialWire\":48305,\"originalFilledMaterialWire\":45903,\"ownerWorldTouched\":false}\n");
  }catch(Throwable failure){try(var out=new PrintWriter(Files.newBufferedWriter(dir.resolve("failure.txt")))){failure.printStackTrace(out);}catch(IOException ignored2){}}
 }
}
