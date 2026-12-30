package dev.cim.itemparticleproof;

import com.google.gson.Gson;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.metadata.animation.AnimationMetadataSection;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.fml.common.Mod;
import java.nio.file.*;
import java.util.*;
import java.io.BufferedWriter;
import java.security.MessageDigest;

/** Original 1.21.1 actual private ClientLevel, exact BreakingItemParticle's double
 * override path. No first-face/layer0 heuristic; unsupported contexts explicit. */
@Mod("cim_item_particle_proof")
public final class NativeItemParticleProof {
 private static final Gson JSON=new Gson();
 private final String output=System.getProperty("cim.nativeItemParticleCensus");
 private final String registry=System.getProperty("cim.nativeItemParticleRegistry");
 private Path out;private BufferedWriter manifest,spritesWriter;private List<Item> items;
 private final IdentityHashMap<TextureAtlasSprite,Map<String,Object>> captured=new IdentityHashMap<>();
 private final HashSet<String> spriteIds=new HashSet<>();private boolean done;
 private int index,exact,missing,empty,gaps,contextDiff,contextProbeGap,foods,custom;
 public NativeItemParticleProof(){
  if(output!=null&&registry!=null&&net.neoforged.fml.loading.FMLEnvironment.dist.isClient())NeoForge.EVENT_BUS.addListener(this::tick);
 }
 private static String hash(byte[] b)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}
 private static String components(ItemStack s)throws Exception{return hash(s.getComponentsPatch().toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));}
 private static void write(BufferedWriter w,Object r)throws Exception{w.write(JSON.toJson(r));w.newLine();}
 record Resolved(TextureAtlasSprite sprite,String model,String resolved,String overrideClass,int bakedOverrideCount,boolean customRenderer){}
 private static Resolved resolve(Minecraft mc,ItemStack stack,ClientLevel level,LivingEntity entity,int seed){
  // Verified patched source bytecode BreakingItemParticle(int...): getModel then native getOverrides.resolve twice.
  var model=mc.getItemRenderer().getModel(stack,level,entity,seed);
  if(model==null)throw new IllegalStateException("native getModel null");
  var overrides=model.getOverrides();if(overrides==null)throw new IllegalStateException("native getOverrides null");
  var resolved=overrides.resolve(model,stack,level,entity,seed);
  if(resolved==null)throw new IllegalStateException("native second override resolution null");
  var sprite=resolved.getParticleIcon(ModelData.EMPTY);
  if(sprite==null)throw new IllegalStateException("native particle sprite null");
  return new Resolved(sprite,model.getClass().getName(),resolved.getClass().getName(),overrides.getClass().getName(),overrides.getOverrides().size(),resolved.isCustomRenderer());
 }
 private Map<String,Object> sprite(Minecraft mc,TextureAtlasSprite s)throws Exception{
  var known=captured.get(s);if(known!=null)return known;
  var c=s.contents();var atlas=mc.getModelManager().getAtlas(InventoryMenu.BLOCK_ATLAS);
  var nativeSprite=atlas.getTextures().get(c.name());
  byte[] png=c.getOriginalImage().asByteArray();String sha=hash(png);
  boolean stitched=nativeSprite==s;
  if(!stitched&&nativeSprite!=null)stitched=sha.equals(hash(nativeSprite.contents().getOriginalImage().asByteArray()))&&s.atlasLocation().equals(nativeSprite.atlasLocation())&&Arrays.equals(new float[]{s.getU0(),s.getV0(),s.getU1(),s.getV1()},new float[]{nativeSprite.getU0(),nativeSprite.getV0(),nativeSprite.getU1(),nativeSprite.getV1()});
  var r=new LinkedHashMap<String,Object>();r.put("type","sprite");r.put("sprite",c.name().toString());r.put("atlas",s.atlasLocation().toString());r.put("sourceImageSha256",sha);r.put("stitchedNativeIdentity",stitched);r.put("sameNativeAtlasObject",nativeSprite==s);
  r.put("sheet",List.of(c.getOriginalImage().getWidth(),c.getOriginalImage().getHeight()));r.put("frame",List.of(c.width(),c.height()));r.put("spriteBounds",List.of(s.getU0(),s.getV0(),s.getU1(),s.getV1()));r.put("uniqueNativeFrames",c.getUniqueFrames().boxed().toList());
  c.metadata().getSection(AnimationMetadataSection.SERIALIZER).ifPresent(a->{var frames=new ArrayList<Map<String,Integer>>();a.forEachFrame((frame,time)->frames.add(Map.of("index",frame,"time",time)));r.put("animation",Map.of("defaultFrameTime",a.getDefaultFrameTime(),"interpolate",a.isInterpolatedFrames(),"explicitFrames",frames));});
  Path dest=out.resolve("sprites").resolve(sha+".png");if(!Files.exists(dest))Files.write(dest,png,StandardOpenOption.CREATE_NEW);else if(!Arrays.equals(Files.readAllBytes(dest),png))throw new IllegalStateException("sprite SHA collision");
  captured.put(s,r);spriteIds.add(c.name().toString()+"@"+sha);write(spritesWriter,r);return r;
 }
 private static Map<String,Object> identity(Resolved r){
  return Map.of("sprite",r.sprite.contents().name().toString(),"modelClass",r.model,"resolvedModelClass",r.resolved,"overrideClass",r.overrideClass,"bakedOverrideCount",r.bakedOverrideCount,"customRenderer",r.customRenderer);
 }
 private void observe(Minecraft mc,Item item)throws Exception{
  String id=BuiltInRegistries.ITEM.getKey(item).toString();var row=new LinkedHashMap<String,Object>();
  row.put("type","item");row.put("item",id);row.put("nativeId",BuiltInRegistries.ITEM.getId(item));row.put("defaultStack",true);
  ItemStack stack=item.getDefaultInstance();
  if(stack.isEmpty()){empty++;row.put("status","empty_default_not_particle");write(manifest,row);return;}
  row.put("defaultComponentsPatchHash",components(stack));var food=stack.get(DataComponents.FOOD);
  if(food!=null){foods++;row.put("food",Map.of("nutrition",food.nutrition(),"saturation",food.saturation(),"alwaysEat",food.canAlwaysEat(),"eatDurationTicks",food.eatDurationTicks()));}
  try{
   var base=resolve(mc,stack,mc.level,null,0);var nativeSprite=sprite(mc,base.sprite);
   row.putAll(identity(base));for(var e:nativeSprite.entrySet())if(!e.getKey().equals("type"))row.put(e.getKey(),e.getValue());
   if(base.customRenderer)custom++;
   String status;
   if(!Boolean.TRUE.equals(nativeSprite.get("stitchedNativeIdentity"))||!base.sprite.atlasLocation().equals(InventoryMenu.BLOCK_ATLAS)){status="source_non_block_atlas_or_unstitched";gaps++;}
   else if(base.sprite.contents().name().toString().equals("minecraft:missingno")){status="source_missing_sprite";missing++;}
   else {status="captured";exact++;}
   row.put("status",status);
   // Explicitly observe alternative native contexts, not arbitrary stack states. The actual source path above remains seed0+null entity+real level.
   var contexts=new LinkedHashMap<String,Object>();boolean differs=false,probeGap=false;
   for(String context:List.of("same_path_repeat","actual_level_seed1","actual_player_seed0","null_level_seed0")){
    try{
     var r=resolve(mc,item.getDefaultInstance(),context.equals("null_level_seed0")?null:mc.level,context.equals("actual_player_seed0")?mc.player:null,context.equals("actual_level_seed1")?1:0);
     var x=new LinkedHashMap<String,Object>(identity(r));boolean different=r.sprite!=base.sprite;
     if(different){var candidate=sprite(mc,r.sprite);x.put("sourceImageSha256",candidate.get("sourceImageSha256"));different=!Objects.equals(candidate.get("sourceImageSha256"),nativeSprite.get("sourceImageSha256"))||!r.sprite.contents().name().equals(base.sprite.contents().name());}
     x.put("differentSpriteIdentity",different);differs|=different;contexts.put(context,x);
    }catch(Exception|LinkageError failure){probeGap=true;contexts.put(context,Map.of("gap",failure.toString()));}
   }
   if(differs)contextDiff++;if(probeGap)contextProbeGap++;
   row.put("contextProbes",contexts);row.put("observedDifferentSpriteContext",differs);row.put("contextProbeGap",probeGap);
   row.put("possibleContextSensitive",differs||probeGap||base.bakedOverrideCount>0||!base.overrideClass.equals(ItemOverrides.class.getName())||base.customRenderer);
   row.put("arbitraryStackComponentsProven",false);
  }catch(Exception|LinkageError failure){gaps++;row.put("status","source_gap");row.put("gap",failure.toString());}
  write(manifest,row);
 }
 private void tick(ClientTickEvent.Post event){
  if(done||output==null)return;Minecraft mc=Minecraft.getInstance();
  if(mc.level==null||mc.player==null||mc.getOverlay()!=null||!com.mojang.blaze3d.systems.RenderSystem.isOnRenderThread())return;
  try{
   if(items==null){
    out=Path.of(output).toAbsolutePath();Files.createDirectory(out);Files.createDirectory(out.resolve("sprites"));
    byte[] registryBytes=Files.readAllBytes(Path.of(registry));var expected=new TreeSet<String>();
    for(var x:JsonParser.parseString(new String(registryBytes,java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("items"))expected.add(x.getAsString());
    items=new ArrayList<>();var actual=new TreeSet<String>();for(Item item:BuiltInRegistries.ITEM){items.add(item);actual.add(BuiltInRegistries.ITEM.getKey(item).toString());}
    if(!actual.equals(expected)||items.size()!=expected.size())throw new IllegalStateException("original item registry mismatch");
    items.sort(Comparator.comparingInt(BuiltInRegistries.ITEM::getId));
    manifest=Files.newBufferedWriter(out.resolve("items.jsonl"),StandardOpenOption.CREATE_NEW);spritesWriter=Files.newBufferedWriter(out.resolve("sprites.jsonl"),StandardOpenOption.CREATE_NEW);
    write(manifest,Map.of("type","open","count",items.size(),"sourceRegistrySha256",hash(registryBytes),"context","actual_private_original_ClientLevel","dimension",mc.level.dimension().location().toString(),"sourcePath","ItemRenderer.getModel(default,actual level,null,0)->getOverrides.resolve(model,default,actual level,null,0)->getParticleIcon(ModelData.EMPTY)"));
   }
   int end=Math.min(items.size(),index+48);while(index<end)observe(mc,items.get(index++));manifest.flush();spritesWriter.flush();
   if(index==items.size()){
    var result=new LinkedHashMap<String,Object>();result.put("observed",index);result.put("registrySize",items.size());result.put("captured",exact);result.put("missingSprite",missing);result.put("emptyDefault",empty);result.put("sourceGaps",gaps);result.put("contextDifferent",contextDiff);result.put("contextProbeGap",contextProbeGap);result.put("foods",foods);result.put("customRenderer",custom);result.put("uniqueSpriteIdentities",spriteIds.size());result.put("allRuntimeComponentsProven",false);
    write(manifest,Map.of("type","end","result",result));manifest.close();spritesWriter.close();Files.writeString(out.resolve("complete.json"),JSON.toJson(result),StandardOpenOption.CREATE_NEW);done=true;
   }
  }catch(Exception|LinkageError e){done=true;try{if(manifest!=null)manifest.close();if(spritesWriter!=null)spritesWriter.close();}catch(Exception ignored){}org.slf4j.LoggerFactory.getLogger("cim-item-particle-proof").warn("Native item particle census failed",e);}
 }
}
