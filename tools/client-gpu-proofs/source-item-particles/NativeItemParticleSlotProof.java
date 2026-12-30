import java.nio.file.*;
import java.util.*;
import com.google.gson.*;
import net.minecraft.client.renderer.texture.*;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.client.resources.model.sprite.MaterialBaker;
import net.minecraft.client.particle.SingleQuadParticle;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.renderer.texture.atlas.*;
import net.minecraft.client.resources.metadata.animation.AnimationMetadataSection;
import net.minecraft.resources.Identifier;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.*;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.MultiPackResourceManager;

public class NativeItemParticleSlotProof {
 static int checks;
 static void check(boolean b,String why){checks++;if(!b)throw new AssertionError(why);}
 static PackResources pack(Path p,String id){return (PackResources)new FilePackResources.FileResourcesSupplier(p).openMetadata(new PackLocationInfo(id,Component.literal(id),PackSource.DEFAULT,Optional.empty()));}
 record Run(Set<String> ids,Map<String,String> decoded){}
 static class ProofSprite extends TextureAtlasSprite {
   ProofSprite(Identifier atlas,SpriteContents c){super(atlas,c,Math.max(64,c.width()*2),Math.max(64,c.height()*2),0,0,0);}
 }
 static void nativeMaterialAndParticleLayer(Identifier id,SpriteContents c,String atlas){
   var location=atlas.equals("items")?TextureAtlas.LOCATION_ITEMS:TextureAtlas.LOCATION_BLOCKS;
   var sprite=new ProofSprite(location,c);
   var missing=new ProofSprite(TextureAtlas.LOCATION_BLOCKS,MissingTextureAtlasSprite.create());
   var blank=new SpriteLoader.Preparations(64,64,0,missing,Map.of(),CompletableFuture.completedFuture(null));
   var known=new SpriteLoader.Preparations(64,64,0,missing,Map.of(id,sprite),CompletableFuture.completedFuture(null));
   var before=new MaterialBaker(blank,blank);var after=atlas.equals("items")?new MaterialBaker(blank,known):new MaterialBaker(known,blank);
   check(before.get(new Material(id),()->"old-missing").sprite()==missing,"native missing before");
   check(after.get(new Material(id),()->"new-exact").sprite()==sprite,"native MaterialBaker returns exact decoded sprite");
   check(SingleQuadParticle.Layer.bySprite(sprite).textureAtlasLocation().equals(location),"native particle atlas layer follows actual sprite");
   missing.close();
 }
 static Run run(Path stock,Path userPack,Path addition,String atlas,Set<String> requested){
  var packs=new ArrayList<>(List.of(pack(stock,"stock"),pack(userPack,"actual-cim")));
  if(addition!=null)packs.add(pack(addition,"missing-atlas-proof"));
  var seen=new TreeSet<String>();var decoded=new TreeMap<String,String>();
  try(var resources=new MultiPackResourceManager(PackType.CLIENT_RESOURCES,packs)){
   var loader=SpriteResourceLoader.create(Set.of(AnimationMetadataSection.TYPE));
   var list=SpriteSourceList.load(resources,Identifier.withDefaultNamespace(atlas)).list(resources);
   SpriteResourceLoader observer=(id,r)->{
     String key=id.toString();seen.add(key);
     if(!requested.contains(key))return null;
     String digest;
     try(var stream=r.open()){digest=HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(stream.readAllBytes()));}catch(Exception e){throw new IllegalStateException(e);}
     SpriteContents c=loader.loadSprite(id,r);if(c==null)throw new IllegalStateException("native exact sprite decode refused "+key);
     nativeMaterialAndParticleLayer(id,c,atlas);decoded.put(key,digest+"|"+c.width()+"x"+c.height()+"|animated="+c.isAnimated());return c;
   };
   for(var s:list){var c=s.get(observer);if(c!=null)c.close();}
  }return new Run(seen,decoded);
 }
 public static void main(String[] args)throws Exception{
  net.minecraft.SharedConstants.tryDetectVersion();net.minecraft.server.Bootstrap.bootStrap();SpriteSources.bootstrap();
  if(args.length==4&&args[0].equals("--inventory")){
    var inventory=new JsonObject();for(String atlas:List.of("blocks","items")){var result=run(Path.of(args[1]),Path.of(args[2]),null,atlas,Set.of());var obj=new JsonObject();obj.addProperty("oldIds",result.ids.size());obj.add("oldAtlasIds",new Gson().toJsonTree(result.ids));inventory.add(atlas,obj);}
    Files.writeString(Path.of(args[3]),new GsonBuilder().setPrettyPrinting().create().toJson(inventory)+"\n");return;
  }
  var observed=JsonParser.parseString(Files.readString(Path.of(args[3]))).getAsJsonObject().getAsJsonObject("sourceAssets");
  var out=new JsonObject();var decoded=new JsonObject();int oldCount=0,newCount=0;
  for(String atlas:List.of("blocks","items")){
   var targets=new TreeSet<String>();for(var e:observed.entrySet())if(e.getValue().getAsJsonObject().get("atlas").getAsString().equals(atlas))targets.add(e.getKey());
   var old=run(Path.of(args[0]),Path.of(args[1]),null,atlas,targets);
   var cur=run(Path.of(args[0]),Path.of(args[2]),null,atlas,targets);
   check(Collections.disjoint(old.ids,targets),"actual stock old atlas missing all target IDs");
   var expected=new TreeSet<>(old.ids);expected.addAll(targets);
   check(expected.equals(cur.ids),"existing actual stock atlas IDs preserved plus exact targets");
   check(cur.decoded.keySet().equals(targets),"all actual original sprite decoded");
   for(var e:cur.decoded.entrySet()){check(e.getValue().startsWith(observed.getAsJsonObject(e.getKey()).get("sha256").getAsString()+"|"),"exact resource bytes");decoded.addProperty(e.getKey(),e.getValue());}
   oldCount+=old.ids.size();newCount+=cur.ids.size();var report=new JsonObject();report.addProperty("oldIds",old.ids.size());report.addProperty("newIds",cur.ids.size());report.addProperty("added",targets.size());report.add("oldAtlasIds",new Gson().toJsonTree(old.ids));out.add(atlas,report);
  }
  var bindings=JsonParser.parseString(Files.readString(Path.of(args[3]))).getAsJsonObject().getAsJsonObject("modelBindings");
  int modelChecks=0;
  try(var oldPack=new java.util.zip.ZipFile(args[1]);var newPack=new java.util.zip.ZipFile(args[2])){
    for(var e:bindings.entrySet()){
      String id=e.getKey(),alias=e.getValue().getAsJsonObject().get("alias").getAsString();var split=id.split(":",2);String modelPath="assets/"+split[0]+"/models/"+split[1]+".json";
      net.minecraft.client.resources.model.cuboid.CuboidModel oldModel,newModel;
      try(var rd=new java.io.InputStreamReader(oldPack.getInputStream(oldPack.getEntry(modelPath)),java.nio.charset.StandardCharsets.UTF_8)){oldModel=net.minecraft.client.resources.model.cuboid.CuboidModel.fromStream(rd);}
      try(var rd=new java.io.InputStreamReader(newPack.getInputStream(newPack.getEntry(modelPath)),java.nio.charset.StandardCharsets.UTF_8)){newModel=net.minecraft.client.resources.model.cuboid.CuboidModel.fromStream(rd);}
      var oldSlots=oldModel.textureSlots().values();var changedSlots=new java.util.HashMap<>(newModel.textureSlots().values());check(!oldSlots.containsKey("particle"),"old native explicit particle slot absent "+id);
      check(changedSlots.remove("particle")!=null&&oldSlots.equals(changedSlots),"all other native decoded slots exact "+id);
      var slots=new net.minecraft.client.resources.model.sprite.TextureSlots.Resolver().addLast(newModel.textureSlots()).resolve(()->id);
      var material=slots.getMaterial("particle");check(material!=null&&material.sprite().toString().equals(alias),"native decoded model particle resolves exact alias "+id);
      check(decoded.has(alias),"native material alias actually decoded "+id);modelChecks++;
    }
  }
  out.addProperty("nativeDecodedModelParticleSlots",modelChecks);
  out.addProperty("checks",checks);out.addProperty("totalOldAtlasIds",oldCount);out.addProperty("totalNewAtlasIds",newCount);out.add("decodedExactSprites",decoded);
  out.addProperty("realGpuAtlasStitched",false);out.addProperty("actualStockSpriteSourcesAndNativeDecode",true);Files.writeString(Path.of(args[4]),new GsonBuilder().setPrettyPrinting().create().toJson(out)+"\n");System.out.println("Native stock atlas source proof checks="+checks+" old="+oldCount+" new="+newCount+" exact decoded="+decoded.size());
 }
}
