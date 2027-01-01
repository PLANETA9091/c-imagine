package dev.cim.itemcontext;

import com.google.gson.*;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.*;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.lang.reflect.Field;

/** Bounded, opt-in driver for an explicitly marked PRIVATE cloned integrated
 * source world. Exact immutable original sample is intersected with actual
 * installed runtime registry; absent IDs are retained and never replaced.
 * Waits for the simultaneously running original registry/atlas/base census;
 * exercises actual InventoryScreen and first-person rendered hand, restores
 * the complete private player inventory and game mode. No owner world access. */
public final class NativeItemContextFixtureDriver {
 private static final String MANIFEST=System.getProperty("cim.nativeItemContextDriverManifest"),
  ROOT=System.getProperty("cim.nativeItemContextDriverOutput"),CENSUS=System.getProperty("cim.nativeItemContextDriverCensus"),
  PRIVATE_GAME=System.getProperty("cim.nativeItemContextDriverPrivateGame"),ITEM_REFERENCE=System.getProperty("cim.nativeItemContextDriverItemRegistryReference");
 private static final boolean TERMINAL_REQUIRED=Boolean.getBoolean("cim.nativeItemContextTerminalRequired");
 private static final String SAMPLE_INDICES=System.getProperty("cim.nativeItemContextDriverSampleIndices","");
 private static final boolean HISTORICAL=Boolean.getBoolean("cim.nativeItemContextDriverHistoricalReference");
 private static final String MANIFEST_SHA="ab1083b4cbfbd6ff26e9c56fcdf843d7844bca1d1390d069f3cfab2e2bebb04d";
 private static final Gson JSON=new GsonBuilder().setPrettyPrinting().create();
 private static final int CAP_TEXTURES=128,CAP_PIXELS=4_194_304;
 private static NativeItemContextFixtureDriver active;private static final ThreadLocal<Integer> inventoryScope=ThreadLocal.withInitial(()->0);private record HandScope(long partial,int packedLight){}private static final ThreadLocal<HandScope> handScope=new ThreadLocal<>();
 private static final Map<TextureAtlasSprite,Map<String,Object>> spriteFacts=new IdentityHashMap<>();private static final Map<String,JsonObject> historicalSprites=new HashMap<>();
 private static final Map<String,Sample> samples=new LinkedHashMap<>();
 private static final Map<String,Integer> guiSeen=new HashMap<>(),handSeen=new HashMap<>();
 private record Sample(int index,String id,ItemStack exactDefault){}
 private enum Phase { WAIT, LOAD_INVENTORY, GUI, LOAD_HAND, HAND, RESTORE, DONE }
 private Phase phase=Phase.WAIT;private Path output;private String sourceLife,registrySHA,atlasSHA,baseSHA,itemRegistrySHA,resourceScopeSHA;
 private final List<Map<String,Object>> registryRows=new ArrayList<>(),results=new ArrayList<>();
 private List<Sample> present=List.of();private int installedSamples,terminalDrainFrames;private int handIndex;private long phaseStart,globalStart;private volatile boolean serverReady;private volatile Throwable serverFailure;
 private boolean oldHideGui;private CameraType oldCamera;private List<ItemStack> saved;private int savedSelected;private GameType savedMode;private Object modelGeneration,sourceResources;
 private volatile boolean serverSnapshotMade;private String failure;
 public static boolean configured(){return MANIFEST!=null||ROOT!=null||CENSUS!=null||PRIVATE_GAME!=null;}
 public static void inventoryScope(boolean enter){if(configured()){if(enter)inventoryScope.set(inventoryScope.get()+1);else if(inventoryScope.get()>1)inventoryScope.set(inventoryScope.get()-1);else inventoryScope.remove();}}
 public static void handScope(boolean enter,float partial,int light){if(configured()){if(enter)handScope.set(new HandScope(raw(partial),light));else handScope.remove();}}
 public static boolean shouldObserve(ItemStack stack,ItemDisplayContext context){
  if(!configured())return true;var d=active;if(d==null)return false;var s=samples.get(String.valueOf(BuiltInRegistries.ITEM.getKey(stack.getItem())));if(s==null||stack.getCount()!=1||!ItemStack.isSameItemSameComponents(stack,s.exactDefault))return false;
  if(d.phase==Phase.GUI&&context==ItemDisplayContext.GUI&&inventoryScope.get()>0)return !guiSeen.containsKey(s.id);
  if(d.phase==Phase.HAND&&context.firstPerson()&&handScope.get()!=null&&d.handIndex<d.present.size()&&d.present.get(d.handIndex)==s)return !handSeen.containsKey(s.id);
  return false;
 }
 static void attach(Map<String,Object> row,ItemStack stack){
  var d=active;if(d==null)return;var s=samples.get(String.valueOf(BuiltInRegistries.ITEM.getKey(stack.getItem())));if(s==null)return;
  row.put("privateOriginalSampleIndex",s.index);row.put("sourceFixtureExactNativeDefaultStack",stack.getCount()==1&&ItemStack.isSameItemSameComponents(stack,s.exactDefault));
  row.put("sourceFixtureLifetime",d.sourceLife);row.put("sourceRegistryAtlasBaseCensusHistoricalReference",HISTORICAL);row.put("actualOriginalInventoryScreenRenderScope",inventoryScope.get()>0);var h=handScope.get();if(h!=null){row.put("actualOriginalFirstPersonHandRenderScope",true);row.put("sourceActualHandPartialF32Bits",h.partial);row.put("sourceActualHandPackedLight",Integer.toUnsignedLong(h.packedLight));}row.put("sourceRegistrySHA256",d.registrySHA);row.put("sourceItemRegistrySHA256",d.itemRegistrySHA);row.put("sourceAtlasReceiptSHA256",d.atlasSHA);row.put("sourceBaseModelReceiptSHA256",d.baseSHA);row.put("sourcePrivateResourceGenerationSHA256",d.resourceScopeSHA);
 }
 static void observed(ItemStack stack,ItemDisplayContext display,int submissions,boolean custom,boolean complete){
  var d=active;if(d==null)return;var s=samples.get(String.valueOf(BuiltInRegistries.ITEM.getKey(stack.getItem())));if(s==null)return;
  int result=custom?-1:complete?submissions:-2;
  if(d.phase==Phase.GUI&&display==ItemDisplayContext.GUI)guiSeen.putIfAbsent(s.id,result);
  if(d.phase==Phase.HAND&&display.firstPerson()&&d.handIndex<d.present.size()&&d.present.get(d.handIndex)==s)handSeen.putIfAbsent(s.id,result);
 }
 static boolean terminalRequired(){return TERMINAL_REQUIRED;}
 @SuppressWarnings("unchecked") static AutoCloseable terminalScope(ItemStack stack,ItemDisplayContext display,long context,String callback){
  var d=active;if(!TERMINAL_REQUIRED||d==null)return ()->{};
  var mc=Minecraft.getInstance();var sample=samples.get(String.valueOf(BuiltInRegistries.ITEM.getKey(stack.getItem())));
  must(sample!=null&&mc.level!=null&&stack.getCount()==1&&ItemStack.isSameItemSameComponents(stack,sample.exactDefault),"native terminal item source identity missing");
  var bridge=System.getProperties().get("cim.nativeTerminalMeshScope.v1");must(bridge instanceof java.util.function.Function,"native terminal observer scope bridge unavailable");
  String key=sample.id+"/"+display.name()+"/context-"+context+"/"+callback;
  return ((java.util.function.Function<Map<String,Object>,AutoCloseable>)bridge).apply(Map.of("sourceLifetime",d.sourceLife,"sourceRegistrySHA256",d.registrySHA,"resourceGenerationSHA256",d.resourceScopeSHA,"sourceEpoch",mc.level.getGameTime(),"sourceKind","original_native_item_context","sourceKey",key));
 }
 private static boolean terminalIdle(){if(!TERMINAL_REQUIRED)return true;var bridge=System.getProperties().get("cim.nativeTerminalMeshIdle.v1");return bridge instanceof java.util.function.BooleanSupplier check&&check.getAsBoolean();}
 private static boolean terminalRefused(){if(!TERMINAL_REQUIRED)return false;var bridge=System.getProperties().get("cim.nativeTerminalMeshRefused.v1");return !(bridge instanceof java.util.function.BooleanSupplier check)||check.getAsBoolean();}
 private static void must(boolean v,String m){if(!v)throw new IllegalStateException(m);}
 private static String hash(byte[] b)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}
 private static String hash(Path p)throws Exception{return hash(Files.readAllBytes(p));}
 private static long raw(float f){return Integer.toUnsignedLong(Float.floatToRawIntBits(f));}
 private static JsonObject json(Path p)throws Exception{return JsonParser.parseString(Files.readString(p)).getAsJsonObject();}
 private static Object field(Object parent,String key)throws Exception{Field f=parent.getClass().getDeclaredField(key);f.setAccessible(true);return f.get(parent);}
 private void write(String name,Object v)throws Exception{Files.writeString(output.resolve(name),JSON.toJson(v)+"\n",StandardOpenOption.CREATE_NEW);}
 private static boolean ready(Path p){return Files.isRegularFile(p.resolve("state/complete.json"))&&Files.isRegularFile(p.resolve("atlas/complete.json"))&&Files.isRegularFile(p.resolve("base/complete.json"));}
 private void init(Minecraft mc)throws Exception{
  must(MANIFEST!=null&&ROOT!=null&&CENSUS!=null&&PRIVATE_GAME!=null,"missing explicit private driver paths");
  Path actual=mc.gameDirectory.toPath().toRealPath(),expected=Path.of(PRIVATE_GAME).toRealPath();
  must(actual.equals(expected)&&(Files.isRegularFile(actual.resolve("cim-private-readonly-worker-profile"))||Files.isRegularFile(actual.resolve("cim-private-native-random-item-fixture")))&&Files.isRegularFile(actual.resolve("cim-private-item-context-driver"))&&mc.getSingleplayerServer()!=null,"not exact authorized private integrated source clone");
  must(Files.readString(actual.resolve("cim-private-item-context-driver")).trim().equals(MANIFEST_SHA),"private clone sampling authorization missing");
  Path c=Path.of(CENSUS).toAbsolutePath();must(ready(c),"same-launch original census incomplete");
  Path state=c.resolve("state/registry.json");var st=json(c.resolve("state/complete.json"));registrySHA=hash(state);
  must(st.get("sha256").getAsString().equals(registrySHA)&&st.get("gaps").getAsInt()==0&&st.get("observed").getAsInt()==Block.BLOCK_STATE_REGISTRY.size(),"actual original raw native block registry mismatch");
  if(HISTORICAL){var states=json(state).getAsJsonObject("byNativeId");int n=0;for(var actualState:Block.BLOCK_STATE_REGISTRY){int raw=Block.BLOCK_STATE_REGISTRY.getId(actualState);must(net.minecraft.commands.arguments.blocks.BlockStateParser.serialize(actualState).equals(states.get(Integer.toString(raw)).getAsString()),"current original source native state differs from historical registry "+raw);n++;}must(n==states.size(),"current exact native source state count mismatch");
   try(var lines=Files.lines(c.resolve("atlas/atlas.jsonl"))){for(String line:(Iterable<String>)lines::iterator){var r=JsonParser.parseString(line).getAsJsonObject();if("sprite".equals(r.get("type").getAsString()))historicalSprites.put(r.get("atlas").getAsString()+"/"+r.get("id").getAsString(),r);}}
  }
  atlasSHA=hash(c.resolve("atlas/complete.json"));baseSHA=hash(c.resolve("base/complete.json"));
  must(json(c.resolve("atlas/complete.json")).get("gaps").getAsInt()==0,"original native atlas census has gaps");
  byte[] manifest=Files.readAllBytes(Path.of(MANIFEST));must(hash(manifest).equals(MANIFEST_SHA),"exact original immutable random manifest");
  var ids=JsonParser.parseString(new String(manifest,StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("items").asList().stream().map(JsonElement::getAsString).toList();
  must(ids.size()==20&&new HashSet<>(ids).size()==20,"original random sample extent");
  var selected=new TreeSet<Integer>();if(SAMPLE_INDICES.isBlank()){for(int i=0;i<ids.size();i++)selected.add(i);}else for(String token:SAMPLE_INDICES.split(",")){int i=Integer.parseInt(token);must(i>=0&&i<ids.size()&&selected.add(i),"invalid original subset index");}must(!selected.isEmpty(),"native original capture subset empty");if(TERMINAL_REQUIRED)must(selected.size()<=4&&System.getProperties().get("cim.nativeTerminalMeshScope.v1") instanceof java.util.function.Function,"bounded terminal source scope bridge unavailable");
  output=Path.of(ROOT).toAbsolutePath();Files.createDirectory(output,java.nio.file.attribute.PosixFilePermissions.asFileAttribute(java.nio.file.attribute.PosixFilePermissions.fromString("rwx------")));Files.createDirectory(output.resolve("sprites"),java.nio.file.attribute.PosixFilePermissions.asFileAttribute(java.nio.file.attribute.PosixFilePermissions.fromString("rwx------")));
  sourceLife=UUID.randomUUID().toString();active=this;modelGeneration=field(mc.getModelManager(),"bakedRegistry");sourceResources=mc.getResourceManager();
  var sorted=BuiltInRegistries.ITEM.keySet().stream().sorted(Comparator.comparing(ResourceLocation::toString)).toList();StringBuilder canon=new StringBuilder();Set<Integer> nativeIds=new HashSet<>();
  for(var k:sorted){var item=BuiltInRegistries.ITEM.get(k);int id=BuiltInRegistries.ITEM.getId(item);must(item!=null&&id>=0&&BuiltInRegistries.ITEM.byId(id)==item&&nativeIds.add(id),"actual original item registry not bijective");canon.append(id).append('\t').append(k).append('\n');registryRows.add(Map.of("sourceNativeItemId",id,"sourceItemKey",k.toString()));}
  itemRegistrySHA=hash(canon.toString().getBytes(StandardCharsets.UTF_8));if(HISTORICAL){must(ITEM_REFERENCE!=null,"historical original source item registry reference missing");var ref=json(Path.of(ITEM_REFERENCE));must(ref.get("fixedRandomManifestSha256").getAsString().equals(MANIFEST_SHA),"historical original item sample identity");var names=ref.getAsJsonArray("sourceSortedNativeItemIds").asList().stream().map(JsonElement::getAsString).toList();must(names.equals(sorted.stream().map(ResourceLocation::toString).toList()),"current exact original source item registry names differ from historical broad source");}var packs=mc.getResourceManager().listPacks().map(p->p.packId()).toList();
  resourceScopeSHA=hash(JSON.toJson(List.of(sourceLife,registrySHA,itemRegistrySHA,atlasSHA,baseSHA,HISTORICAL,packs)).getBytes(StandardCharsets.UTF_8));
  if(TERMINAL_REQUIRED){System.getProperties().put("cim.nativeTerminalActualRegistrySHA256.v1",registrySHA);System.getProperties().put("cim.nativeTerminalActualResourceGenerationSHA256.v1",resourceScopeSHA);System.getProperties().put("cim.nativeTerminalActualSourceLifetime.v1",sourceLife);}
  var found=new ArrayList<Sample>();
  for(int i=0;i<ids.size();i++){String key=ids.get(i);var item=BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(key));var r=new LinkedHashMap<String,Object>();r.put("index",i);r.put("requestedOriginalItem",key);r.put("sourceSelectedForThisPass",selected.contains(i));
   if(item.isEmpty()){r.put("actualSourceRegistryPresent",false);r.put("sourceRefusal","exact current original source registry missing sample ID; no replacement");}
   else{var defaultStack=item.get().getDefaultInstance();must(!defaultStack.isEmpty()&&defaultStack.getItem()==item.get(),"original native default stack unavailable");var sample=new Sample(i,key,defaultStack.copyWithCount(1));installedSamples++;if(selected.contains(i)){found.add(sample);samples.put(key,sample);}r.put("actualSourceRegistryPresent",true);r.put("sourceActualNativeItemId",BuiltInRegistries.ITEM.getId(item.get()));r.put("sourceExactNativeDefaultStackNbt",sample.exactDefault.save(mc.level.registryAccess()).toString());}
   results.add(r);
  }
  present=List.copyOf(found);
  write("registry-and-resource-scope.json",Map.of("sourceLifetime",sourceLife,"sourceRegistrySHA256",registrySHA,"sourceItemRegistrySHA256",itemRegistrySHA,"sourceAtlasReceiptSHA256",atlasSHA,"sourceBaseModelReceiptSHA256",baseSHA,"sourcePrivateResourceGenerationSHA256",resourceScopeSHA,"sourceRawPackIds",packs,"sourceNativeItemRegistry",registryRows,"sameOriginalManifestSHA256",MANIFEST_SHA));write("reference-provenance.json",Map.of("historicalReferenceCensus",HISTORICAL,"actualSourceCurrentBlockRegistryExact",true,"sourceHistoricalItemRegistryReferenceSHA256",HISTORICAL?hash(Path.of(ITEM_REFERENCE)):"none","materialAndContextActualCurrentSourceObservedSeparately",true));
  oldHideGui=mc.options.hideGui;oldCamera=mc.options.getCameraType();mc.options.hideGui=false;mc.options.setCameraType(CameraType.FIRST_PERSON);globalStart=System.nanoTime();phaseStart=globalStart;
  if(present.isEmpty()){restore(mc);return;}
  prepareInventory(mc);phase=Phase.LOAD_INVENTORY;
 }
 private void prepareInventory(Minecraft mc){
  var server=mc.getSingleplayerServer();UUID player=mc.player.getUUID();serverReady=false;
  server.execute(()->{try{
   var p=server.getPlayerList().getPlayer(player);must(p!=null,"exact source player absent");var inv=p.getInventory();var list=new ArrayList<ItemStack>();for(int i=0;i<inv.getContainerSize();i++)list.add(inv.getItem(i).copy());saved=List.copyOf(list);savedSelected=inv.selected;savedMode=p.gameMode.getGameModeForPlayer();serverSnapshotMade=true;
   inv.clearContent();for(int i=0;i<present.size();i++)inv.setItem(i,present.get(i).exactDefault.copy());inv.selected=0;p.setGameMode(GameType.SURVIVAL);inv.setChanged();p.containerMenu.broadcastChanges();serverReady=true;
  }catch(Throwable failure){serverFailure=failure;}});
 }
 private void prepareHand(Minecraft mc,Sample s){
  var server=mc.getSingleplayerServer();UUID player=mc.player.getUUID();serverReady=false;phaseStart=System.nanoTime();
  server.execute(()->{try{var p=server.getPlayerList().getPlayer(player);must(p!=null,"exact source player absent");var inv=p.getInventory();inv.selected=0;inv.setItem(0,s.exactDefault.copy());inv.setChanged();p.containerMenu.broadcastChanges();serverReady=true;}catch(Throwable failure){serverFailure=failure;}});
 }
 private void restore(Minecraft mc){
  phase=Phase.RESTORE;phaseStart=System.nanoTime();if(mc.screen instanceof InventoryScreen)mc.setScreen(null);mc.options.hideGui=oldHideGui;mc.options.setCameraType(oldCamera);
  if(!serverSnapshotMade){serverReady=true;return;}
  var server=mc.getSingleplayerServer();UUID player=mc.player.getUUID();serverReady=false;
  server.execute(()->{try{var p=server.getPlayerList().getPlayer(player);must(p!=null,"private source player disappeared before restore");var inv=p.getInventory();inv.clearContent();for(int i=0;i<saved.size();i++)inv.setItem(i,saved.get(i).copy());inv.selected=savedSelected;p.setGameMode(savedMode);inv.setChanged();p.containerMenu.broadcastChanges();serverReady=true;}catch(Throwable failure){serverFailure=failure;}});
 }
 private boolean matchingInventory(Minecraft mc){for(int i=0;i<present.size();i++){var got=mc.player.getInventory().getItem(i);var ex=present.get(i).exactDefault;if(got.getCount()!=1||!ItemStack.isSameItemSameComponents(got,ex))return false;}return true;}
 private boolean equipped(Minecraft mc,Sample s)throws Exception{var hand=mc.getEntityRenderDispatcher().getItemInHandRenderer();var stack=(ItemStack)field(hand,"mainHandItem");float height=(Float)field(hand,"mainHandHeight");return height>=.95f&&mc.player.getMainHandItem().getCount()==1&&ItemStack.isSameItemSameComponents(mc.player.getMainHandItem(),s.exactDefault)&&ItemStack.isSameItemSameComponents(stack,s.exactDefault);}
 private void advanceHand(Minecraft mc){handIndex++;if(handIndex>=present.size()){restore(mc);return;}prepareHand(mc,present.get(handIndex));phase=Phase.LOAD_HAND;}
 private void finish(boolean restored)throws Exception{
  for(var s:present){var r=results.get(s.index);r.put("actualOriginalGuiNativeContextObserved",guiSeen.containsKey(s.id));r.put("actualOriginalFirstPersonNativeContextObserved",handSeen.containsKey(s.id));r.put("actualGuiQuadSubmissionCountOrCustom",guiSeen.get(s.id));r.put("actualHandQuadSubmissionCountOrCustom",handSeen.get(s.id));if(!guiSeen.containsKey(s.id)||!handSeen.containsKey(s.id))r.put("sourceContextRefusal","bounded original context not observed");}
  var result=new LinkedHashMap<String,Object>();result.put("sameOriginalManifestSHA256",MANIFEST_SHA);result.put("sourceActualInstalledSampleCount",installedSamples);result.put("sourceOriginalSampleCount",20);result.put("sourceAbsentCount",20-installedSamples);result.put("sourceSelectedSampleCount",present.size());result.put("actualOriginalGuiContexts",guiSeen.size());result.put("actualOriginalFirstPersonContexts",handSeen.size());result.put("privateSourceInventoryRestored",restored);result.put("sourceFixtureFailure",failure==null?"none":failure);result.put("sourceActualOriginalSampleResults",results);result.put("actualTargetVisualAdmitted",false);result.put("terminalSourceRequired",TERMINAL_REQUIRED);result.put("terminalSourceWriterIdle",terminalIdle());result.put("terminalSourceCaptureRefused",terminalRefused());write("complete.json",result);phase=Phase.DONE;
 }
 public void frame(RenderFrameEvent.Post evt){
  if(!configured()||phase==Phase.DONE||!RenderSystem.isOnRenderThread())return;Minecraft mc=Minecraft.getInstance();if(mc.level==null||mc.player==null||mc.getSingleplayerServer()==null||mc.getOverlay()!=null)return;
  try{
   must(inventoryScope.get()==0&&handScope.get()==null,"native presentation scope remained open at source postframe");
   if(phase==Phase.WAIT){if(CENSUS==null||!ready(Path.of(CENSUS)))return;init(mc);return;}
   if(phase==Phase.RESTORE){if(serverReady){if(!TERMINAL_REQUIRED||(++terminalDrainFrames>=3&&terminalIdle())){finish(true);return;}if(System.nanoTime()-phaseStart>8_000_000_000L){failure="terminal writer drain timeout; inventory restored";finish(true);}return;}if(System.nanoTime()-phaseStart>8_000_000_000L){finish(false);return;}return;}
   must(serverFailure==null,"private source server driver failed: "+serverFailure);
   must(modelGeneration==field(mc.getModelManager(),"bakedRegistry")&&sourceResources==mc.getResourceManager(),"source model/resource generation changed mid-capture");
   if(System.nanoTime()-globalStart>90_000_000_000L){failure="bounded whole source context pass expired";restore(mc);return;}
   long elapsed=System.nanoTime()-phaseStart;
   switch(phase){
    case LOAD_INVENTORY -> {if(serverReady&&matchingInventory(mc)){mc.setScreen(new InventoryScreen(mc.player));phase=Phase.GUI;phaseStart=System.nanoTime();}else if(elapsed>8_000_000_000L){failure="native inventory synchronization timeout";restore(mc);}}
    case GUI -> {if(guiSeen.size()==present.size()||elapsed>5_000_000_000L){mc.setScreen(null);handIndex=0;prepareHand(mc,present.get(0));phase=Phase.LOAD_HAND;}}
    case LOAD_HAND -> {if(serverReady&&mc.screen==null&&equipped(mc,present.get(handIndex))){phase=Phase.HAND;phaseStart=System.nanoTime();}else if(elapsed>5_000_000_000L){advanceHand(mc);}}
    case HAND -> {if(handSeen.containsKey(present.get(handIndex).id)||elapsed>3_000_000_000L){advanceHand(mc);}}
    default -> {}
   }
  }catch(Throwable x){
   failure=x.toString();try{if(output!=null&&phase!=Phase.RESTORE){restore(mc);return;}if(output!=null)finish(false);else{if(ROOT!=null&&PRIVATE_GAME!=null&&mc.gameDirectory.toPath().toRealPath().equals(Path.of(PRIVATE_GAME).toRealPath())){output=Path.of(ROOT).toAbsolutePath();Files.createDirectories(output);write("complete.json",Map.of("sourceFixtureFailure",failure,"actualTargetVisualAdmitted",false,"privateSourceInventoryRestored",!serverSnapshotMade));}phase=Phase.DONE;}}catch(Throwable ignored){phase=Phase.DONE;}
  }
 }
 static Map<String,Object> registration(ItemStack stack,net.minecraft.client.resources.model.BakedModel actual){
  var d=active;if(d==null)return Map.of("sameLaunchRegisteredModelAuthority",false);try{var mc=Minecraft.getInstance();int raw=BuiltInRegistries.ITEM.getId(stack.getItem());var loc=mc.getItemRenderer().getItemModelShaper().shapes.get(raw);if(loc==null)return Map.of("sameLaunchRegisteredModelAuthority",false,"sourceModelRegistrationRefusal","native item has no simple ItemModelShaper registration");var registered=((Map<?,?>)d.modelGeneration).get(loc);if(registered==null)return Map.of("sameLaunchRegisteredModelAuthority",false,"sourceModelRegistrationRefusal","registered source model not present in actual baked registry","sourceRegisteredModelLocation",loc.toString());return Map.of("sameLaunchRegisteredModelAuthority",true,"sourceRegisteredModelLocation",loc.toString(),"originalRegisteredBakedModelClass",registered.getClass().getName(),"actualIncomingModelSameObjectAsRegistered",registered==actual,"sourcePrivateResourceGenerationSHA256",d.resourceScopeSHA);}
  catch(Exception e){return Map.of("sameLaunchRegisteredModelAuthority",false,"sourceModelRegistrationRefusal",e.toString());}
 }
 static Map<String,Object> material(TextureAtlasSprite sprite){
  try{return material0(sprite);}catch(Exception e){var r=Map.<String,Object>of("sameLaunchSourceMaterialAuthority",false,"sourceMaterialRefusal",e.toString());if(spriteFacts.size()<CAP_TEXTURES)spriteFacts.put(sprite,r);return r;}
 }
 private static Map<String,Object> material0(TextureAtlasSprite sprite)throws Exception{
  var d=active;if(d==null)return Map.of("sameLaunchSourceMaterialAuthority",false);
  var known=spriteFacts.get(sprite);if(known!=null)return known;
  must(spriteFacts.size()<CAP_TEXTURES&&sprite.contents().getClass()==net.minecraft.client.renderer.texture.SpriteContents.class,"unknown/unbounded native sprite contents");
  var mc=Minecraft.getInstance();must(d.modelGeneration==field(mc.getModelManager(),"bakedRegistry"),"source generation changed");
  var atlas=mc.getModelManager().getAtlas(sprite.atlasLocation());must(atlas!=null&&atlas.getSprite(sprite.contents().name())==sprite,"actual source atlas live sprite object mismatch");
  var image=sprite.contents().getOriginalImage();int w=image.getWidth(),h=image.getHeight();must(w>0&&h>0&&(long)w*h<=CAP_PIXELS&&image.format()==com.mojang.blaze3d.platform.NativeImage.Format.RGBA,"unadmitted original native RGBA sheet extent");
  ByteBuffer rgba=ByteBuffer.allocate(w*h*4).order(ByteOrder.LITTLE_ENDIAN);for(int y=0;y<h;y++)for(int x=0;x<w;x++)rgba.putInt(image.getPixelRGBA(x,y));byte[] b=rgba.array();String digest=hash(b);
  Path p=d.output.resolve("sprites/"+digest+".rgba");if(!Files.exists(p))Files.write(p,b,StandardOpenOption.CREATE_NEW);else must(hash(p).equals(digest),"actual native source sprite bytes changed");
  var r=new LinkedHashMap<String,Object>(Map.<String,Object>of("sameLaunchSourceMaterialAuthority",true,"sourceNativeImageRGBAHash",digest,"sourceOriginalSheetSize",List.of(w,h),"sourceFrameSize",List.of(sprite.contents().width(),sprite.contents().height()),"sourceOriginalUniqueFrameIndices",sprite.contents().getUniqueFrames().boxed().toList(),"sourceRawMaterialFile","sprites/"+p.getFileName(),"sourcePrivateResourceGenerationSHA256",d.resourceScopeSHA,"sourceOriginalSpriteTickerAuthority",false));
  if(HISTORICAL){var prior=historicalSprites.get(sprite.atlasLocation().toString()+"/"+sprite.contents().name().toString());if(prior!=null){String pngHash=prior.get("sheetSha256").getAsString();Path old=Path.of(CENSUS).resolve("atlas/sprites/"+pngHash+".png");must(hash(old).equals(pngHash),"historical original source sprite reference corrupted");try(var oldImage=com.mojang.blaze3d.platform.NativeImage.read(Files.readAllBytes(old))){if(oldImage.getWidth()==w&&oldImage.getHeight()==h){ByteBuffer oldRGBA=ByteBuffer.allocate(w*h*4).order(ByteOrder.LITTLE_ENDIAN);for(int y=0;y<h;y++)for(int x=0;x<w;x++)oldRGBA.putInt(oldImage.getPixelRGBA(x,y));r.put("historicalSourceSpriteRawRGBAExact",hash(oldRGBA.array()).equals(digest));}else r.put("historicalSourceSpriteRawRGBAExact",false);}r.put("historicalSourceSpritePNGHash",pngHash);}else r.put("historicalSourceSpriteReferenceAbsent",true);}
  spriteFacts.put(sprite,r);return r;
 }
}
