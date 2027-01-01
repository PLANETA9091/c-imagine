package dev.cim.nativelightingfixture;
import com.google.gson.*;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.*;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.util.RandomSource;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.model.data.ModelData;
import dev.cim.renderir.NativeOpticalContextFacts;
import java.nio.*;
import java.nio.file.*;
import java.util.*;
import java.security.*;
import java.nio.charset.StandardCharsets;

@Mod("cim_native_lighting_fixture")
public final class NativeLightingFixture {
    private static final Gson JSON=new GsonBuilder().setPrettyPrinting().create();
    private final String output=System.getProperty("cim.nativeLightingFixture"),registry=System.getProperty("cim.sourceMaterialRegistry");
    private Path out;private int stage=-1,delay;private volatile boolean serverReady;private volatile Throwable failure;private boolean done,ready;
    private static final UUID FIXTURE_LIFETIME=UUID.randomUUID();
    private static final List<BlockPos> SAMPLE=List.of(new BlockPos(2,100,1),new BlockPos(2,100,2),new BlockPos(2,100,4),new BlockPos(2,100,5),new BlockPos(2,101,2),new BlockPos(2,101,3),new BlockPos(2,101,4),new BlockPos(3,100,2),new BlockPos(3,101,3));
    private static final List<BlockPos> NEIGHBOR=List.of();
    private static BlockState casing(){return BuiltInRegistries.BLOCK.get(ResourceLocation.parse("create:andesite_casing")).defaultBlockState();}
    private static BlockState panel(){return BuiltInRegistries.BLOCK.get(ResourceLocation.parse("create:copycat_panel")).defaultBlockState().setValue(BlockStateProperties.FACING,Direction.NORTH);}
    public NativeLightingFixture(){if(output!=null&&registry!=null&&net.neoforged.fml.loading.FMLEnvironment.dist.isClient()){NeoForge.EVENT_BUS.addListener(this::tick);NeoForge.EVENT_BUS.addListener(this::frame);}}
    private static String sha(byte[] b)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}
    private static int[] xyz(BlockPos p){return new int[]{p.getX(),p.getY(),p.getZ()};}
    private static BlockState material(net.minecraft.world.level.Level l, BlockPos p){var be=l.getBlockEntity(p);if(be==null)return null;try{var method=be.getClass().getMethod("getMaterial");if(method.getReturnType()!=BlockState.class)return null;return (BlockState)method.invoke(be);}catch(NoSuchMethodException absent){return null;}catch(Exception e){throw new IllegalStateException("native raw material getter",e);}}
    private static void setMaterial(net.minecraft.world.level.Level l,BlockPos p,BlockState material){var be=l.getBlockEntity(p);if(be==null)throw new IllegalStateException("missing native material BE");try{be.getClass().getMethod("setMaterial",BlockState.class).invoke(be,material);be.getClass().getMethod("notifyUpdate").invoke(be);}catch(Exception e){throw new IllegalStateException("native raw material setter",e);}}
    private void verifyRegistry()throws Exception{
        byte[] raw=Files.readAllBytes(Path.of(registry));String sha=sha(raw);
        if(!sha.equals("a1b1eddc6f9a308cd1581daec40f0d7a2b654c352a90c910b609767cd96131f5"))throw new IllegalStateException("source registry manifest SHA mismatch");
        var ids=JsonParser.parseString(new String(raw,StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonObject("byNativeId");int n=0;
        for(BlockState state:Block.BLOCK_STATE_REGISTRY){int id=Block.BLOCK_STATE_REGISTRY.getId(state);if(!BlockStateParser.serialize(state).equals(ids.get(Integer.toString(id)).getAsString()))throw new IllegalStateException("source registry mismatch "+id);n++;}
        if(n!=77600||n!=ids.size())throw new IllegalStateException("source registry count mismatch "+n);
        Files.writeString(out.resolve("registry-verified.json"),JSON.toJson(Map.of("registrySha256",sha,"states",n,"originalSourceSessionMatched",true)));
    }
    private ServerPlayer player(Minecraft mc){var p=mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());if(p==null)throw new IllegalStateException("source player not ready");return p;}
    private void launchServer(Minecraft mc,Runnable task){serverReady=false;mc.getSingleplayerServer().execute(()->{try{task.run();}catch(Throwable e){failure=e;}finally{serverReady=true;}});}
    private void setup(Minecraft mc)throws Exception{
      out=Path.of(output).toAbsolutePath();Files.createDirectory(out);verifyRegistry();mc.options.hideGui=true;mc.options.setCameraType(CameraType.FIRST_PERSON);mc.options.fov().set(70);mc.options.fovEffectScale().set(0.0);mc.options.bobView().set(false);mc.options.cloudStatus().set(CloudStatus.OFF);mc.options.ambientOcclusion().set(true);
      launchServer(mc,()->{var p=player(mc);var l=p.serverLevel();p.setGameMode(GameType.SPECTATOR);l.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false,l.getServer());l.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false,l.getServer());l.setDayTime(6000);l.setWeatherParameters(6000,0,false,false);
      for(int y=97;y<=104;y++)for(int z=-2;z<=8;z++)for(int x=-1;x<=6;x++){var q=new BlockPos(x,y,z);l.setBlockAndUpdate(q,y==99?Blocks.STONE.defaultBlockState():Blocks.AIR.defaultBlockState());}
      for(int i=0;i<7;i++)l.setBlockAndUpdate(SAMPLE.get(i),casing());for(int i=7;i<9;i++)l.setBlockAndUpdate(SAMPLE.get(i),panel());p.teleportTo(l,7,101.4,0.5,65,10);});stage=0;delay=70;
    }
    private List<Map<String,Object>> descriptors(Minecraft mc,net.minecraft.world.level.BlockAndTintGetter view,BlockPos pos,BlockState s,net.minecraft.client.resources.model.BakedModel model,ModelData md,RenderType layer,long seed){
        var l=mc.level;var out=new ArrayList<Map<String,Object>>();var dirs=new ArrayList<Direction>(Arrays.asList(Direction.values()));dirs.add(null);
        for(Direction bucket:dirs){
            if(bucket!=null&&!Block.shouldRenderFace(s,view,pos,bucket,pos.relative(bucket)))continue;
            var quads=model.getQuads(s,bucket,RandomSource.create(seed),md,layer);
            for(BakedQuad q:quads){
                var r=new LinkedHashMap<String,Object>();var sprite=q.getSprite();r.put("bucket",bucket==null?"unculled":bucket.getName());r.put("face",q.getDirection().getName());r.put("shade",q.isShade());r.put("quadHasAO",q.hasAmbientOcclusion());r.put("tintIndex",q.getTintIndex());
                r.put("tintRGB",q.isTinted()?mc.getBlockColors().getColor(s,l,pos,q.getTintIndex())&0xffffff:0xffffff);
                r.put("rawPackedVertices",q.getVertices());r.put("sprite",sprite.contents().name().toString());r.put("atlasBoundsBits",new int[]{Float.floatToRawIntBits(sprite.getU0()),Float.floatToRawIntBits(sprite.getV0()),Float.floatToRawIntBits(sprite.getU1()),Float.floatToRawIntBits(sprite.getV1())});
                // Actual source flat path state emission context at both positions, record
                // raw authoritative inputs separately; native packed source oracle may compare.
                r.put("flatCenterPacked",LevelRenderer.getLightColor(l,s,pos));var adjacent=pos.relative(q.getDirection());r.put("flatAdjacentPacked",LevelRenderer.getLightColor(l,s,adjacent));
                r.put("flatCenterStateEmissionAtSample",s.getLightEmission(l,pos));r.put("flatCenterStateEmissiveAtSample",s.emissiveRendering(l,pos));
                r.put("flatAdjacentCenterStateEmissionAtSample",s.getLightEmission(l,adjacent));r.put("flatAdjacentCenterStateEmissiveAtSample",s.emissiveRendering(l,adjacent));
                out.add(r);
            }
        }
        return out;
    }
    private List<Map<String,Object>> layers(Minecraft mc,BlockPos pos,BlockState s,String prefix)throws Exception{
        var l=mc.level;var model=mc.getBlockRenderer().getBlockModel(s);long seed=s.getSeed(pos);var md=model.getModelData(l,pos,s,l.getModelDataManager().getAt(pos));var rr=model.getRenderTypes(s,RandomSource.create(seed),md);var rows=new ArrayList<Map<String,Object>>();int layerIndex=0;
        for(RenderType layer:rr){
            var descriptors=descriptors(mc,l,pos,s,model,md,layer,seed);var r=new LinkedHashMap<String,Object>();
            r.put("layer",layer.toString());r.put("layerIndex",layerIndex);r.put("modelAmbientOcclusion",model.useAmbientOcclusion());r.put("modelAmbientTriState",model.useAmbientOcclusion(s,md,layer).name());r.put("sourceGlobalAO",Minecraft.useAmbientOcclusion());r.put("sourceSeed",Long.toString(seed));r.put("sourceNativeModel",model.getClass().getName());r.put("sourceBakedQuads",descriptors);r.put("actualSourceModelBinding",RuntimeModelIdentity.model(model,md));
            var offset=s.getOffset(l,pos);r.put("sourceOffset",List.of(offset.x,offset.y,offset.z));
            try(var nativeMemory=new ByteBufferBuilder(65536)){
                var builder=new BufferBuilder(nativeMemory,VertexFormat.Mode.QUADS,DefaultVertexFormat.BLOCK);
                mc.getBlockRenderer().getModelRenderer().tesselateBlock(l,model,s,pos,new PoseStack(),builder,true,RandomSource.create(seed),seed,OverlayTexture.NO_OVERLAY,md,layer);
                var mesh=builder.build();if(mesh==null){if(!descriptors.isEmpty())throw new IllegalStateException("source descriptor/mesh disagreement");continue;}
                try(mesh){
                    ByteBuffer buf=mesh.vertexBuffer().duplicate().order(ByteOrder.nativeOrder());byte[] raw=new byte[buf.remaining()];buf.get(raw);
                    int stride=DefaultVertexFormat.BLOCK.getVertexSize();if(stride!=32||raw.length!=descriptors.size()*4*stride)throw new IllegalStateException("native final buffer/layout does not match descriptors "+pos+" "+raw.length+" vs "+descriptors.size());
                    var payload=prefix+"-layer"+layerIndex+".bin";Files.write(out.resolve(payload),raw);r.put("vertexStride",stride);r.put("vertexCount",raw.length/stride);r.put("meshFile",payload);r.put("meshSha256",sha(raw));r.put("nativeByteOrder",ByteOrder.nativeOrder().toString());
                }
            }
            rows.add(r);layerIndex++;
        }
        return rows;
    }
    private Map<String,Object> observedDependencies(Minecraft mc,BlockPos pos,BlockState state,List<Map<String,Object>> actualLayers)throws Exception{
       var l=mc.level;var model=mc.getBlockRenderer().getBlockModel(state);long seed=state.getSeed(pos);var input=l.getModelDataManager().getAt(pos);
       var id=new ContextDependencyTrace.SourceIdentity("private-original-resource-generation:"+FIXTURE_LIFETIME,"NeoForge21.1.265/Minecraft1.21.1/sourceRegistry-a1b1eddc","private-CimQuery",FIXTURE_LIFETIME.toString(),stage,l.getGameTime(),BlockStateParser.serialize(state),model.getClass().getName(),seed,new ContextDependencyTrace.Cell(pos.getX(),pos.getY(),pos.getZ()));
       var trace=new ContextDependencyTrace(id,10000);var view=new NativeContextReadCapture(l,trace);boolean nativeDone=false,same=false;String refusal="";var observed=new ArrayList<Map<String,Object>>();
       try{
         ModelData md;
         try(var scope=trace.enter(ContextDependencyTrace.Phase.MODEL_DATA)){if(!input.getProperties().isEmpty())trace.opaque("centerIncomingModelData",new ContextDependencyTrace.Cell(pos.getX(),pos.getY(),pos.getZ()),"", "nonempty source input, typed property capture required");md=model.getModelData(view,pos,state,input);scope.complete();}
         net.neoforged.neoforge.client.ChunkRenderTypeSet types;
         try(var scope=trace.enter(ContextDependencyTrace.Phase.RENDER_TYPES)){types=model.getRenderTypes(state,RandomSource.create(seed),md);scope.complete();}
         for(RenderType layer:types){var rr=new LinkedHashMap<String,Object>();rr.put("layer",layer.toString());
           try(var scope=trace.enter(ContextDependencyTrace.Phase.MODEL_QUADS)){rr.put("sourceBakedQuads",descriptors(mc,view,pos,state,model,md,layer,seed));scope.complete();}
           try(var scope=trace.enter(ContextDependencyTrace.Phase.MODEL_AMBIENT)){rr.put("modelAmbientTriState",model.useAmbientOcclusion(state,md,layer).name());scope.complete();}
           if(!((List<?>)rr.get("sourceBakedQuads")).isEmpty())observed.add(rr);
         }
         var oracle=new ArrayList<Map<String,Object>>();for(var a:actualLayers)oracle.add(Map.of("layer",a.get("layer"),"sourceBakedQuads",a.get("sourceBakedQuads"),"modelAmbientTriState",a.get("modelAmbientTriState")));
         // Compare type-independent native ordered geometry JSON; map key order normalized.
         same=JSON.toJsonTree(oracle).equals(JSON.toJsonTree(observed));if(!same)trace.refuse("wrapper original native geometry/flags differ");
         nativeDone=true;
       }catch(Throwable ex){refusal=ex.getClass().getName()+": "+ex.getMessage();trace.refuse("wrapper path refused: "+refusal);}
       var receipt=trace.seal(nativeDone,EnumSet.of(ContextDependencyTrace.Phase.MODEL_DATA,ContextDependencyTrace.Phase.RENDER_TYPES,ContextDependencyTrace.Phase.MODEL_QUADS,ContextDependencyTrace.Phase.MODEL_AMBIENT));
       return Map.of("sourceObservedTrace",receipt,"wrapperMatchesActualNative",same,"wrapperOnly",true,"globalAndLowerObjectEscapeCoverage",false,"refusal",refusal,"runtimeGeometrySelectionCertified",false);
    }
    private void capture(Minecraft mc,String name)throws Exception{
      var l=mc.level;long epoch=l.getGameTime();var union=new LinkedHashSet<BlockPos>();var samples=new ArrayList<Map<String,Object>>();var cells=new ArrayList<Map<String,Object>>();var materials=new LinkedHashSet<BlockState>();var bindings=new ArrayList<Map<String,Object>>();
      for(int i=0;i<SAMPLE.size();i++){var pos=SAMPLE.get(i);if(!l.hasChunkAt(pos))throw new IllegalStateException("missing native source root");var actual=l.getBlockState(pos);var expected=i<7?((stage==3&&i==4)||(stage==4&&i==5)?Blocks.AIR.defaultBlockState():casing()):panel();if(!actual.equals(expected))throw new IllegalStateException("source root state not synchronized "+pos+" "+actual+" expected "+expected);var actualMaterial=material(l,pos);if(i>=7){boolean expectFilled=stage>=i-6&&stage<=4;if(actualMaterial==null || actualMaterial.equals(casing())!=expectFilled)throw new IllegalStateException("source root material not synchronized "+pos+" "+actualMaterial);}var optical=new ArrayList<Map<String,Object>>(125);for(int y=-2;y<=2;y++)for(int z=-2;z<=2;z++)for(int x=-2;x<=2;x++){var q=pos.offset(x,y,z);if(!l.hasChunkAt(q))throw new IllegalStateException("unloaded source halo");union.add(q);optical.add(Map.of("offset",List.of(x,y,z),"facts",NativeOpticalContextFacts.cell(l,q,l::hasChunkAt)));}
       var row=new LinkedHashMap<String,Object>();row.put("sourcePosition",xyz(pos));row.put("sourceState",BlockStateParser.serialize(actual));row.put("sourceNativeId",Block.BLOCK_STATE_REGISTRY.getId(actual));row.put("sourceOpticalContext",optical);var m=material(l,pos);if(m!=null)row.put("material",BlockStateParser.serialize(m));var faceFacts=new ArrayList<Map<String,Object>>();if(!actual.isAir())for(Direction d:Direction.values()){var neighborPos=pos.relative(d);var neighbor=l.getBlockState(neighborPos);faceFacts.add(Map.of("sourceDirection",d.ordinal(),"neighborNativeState",Block.BLOCK_STATE_REGISTRY.getId(neighbor),"visible",Block.shouldRenderFace(actual,l,pos,d,neighborPos)));}row.put("sourceActualFaceVisibility",faceFacts);try{row.put("sourceLayers",actual.isAir()?List.of():layers(mc,pos,actual,name+"-root"+i));row.put("geometryComplete",true);}catch(Throwable e){row.put("geometryComplete",false);row.put("geometryRefusal",e.toString());}samples.add(row);}
      for(var pos:union){var state=l.getBlockState(pos);var row=new LinkedHashMap<String,Object>();row.put("pos",xyz(pos));row.put("id",BlockStateParser.serialize(state));row.put("wireNativeId",Block.BLOCK_STATE_REGISTRY.getId(state));var m=material(l,pos);if(m!=null){row.put("material",BlockStateParser.serialize(m));materials.add(m);}cells.add(row);bindings.add(NativeRawStateBinding.capture(l,pos,state));}
      // Read the actual native LightTexture image (the sole original native writer
      // is observed at method HEAD/RETURN). Match this same-frame palette to
      // method-return bytes and source epoch; native recipe inputs are raw data.
      var field=LightTexture.class.getDeclaredField("lightPixels");field.setAccessible(true);
      var actual=(NativeImage)field.get(mc.gameRenderer.lightTexture());
      var recipe=NativeAnimatedLightRecipeWitness.sameFrame(actual);
      if(!Objects.equals(recipe.get("sourceEpoch"),epoch))throw new IllegalStateException("Original source LightTexture recipe epoch mismatch");
      Path light=out.resolve(name+"-lightmap.png");actual.writeToFile(light);
      recipe.put("sourcePaletteFile",light.getFileName().toString());recipe.put("sourcePaletteSha256",sha(Files.readAllBytes(light)));
      var context=new LinkedHashMap<String,Object>(Map.of("schema","cim.native-multi-root-original-context.v1","phase",name,"sourceFixtureLifetime",FIXTURE_LIFETIME.toString(),"sourceRegistrySha256","a1b1eddc6f9a308cd1581daec40f0d7a2b654c352a90c910b609767cd96131f5","sourceCaptureRevision",stage,"tick",epoch,"cells",cells,"samples",samples,"sourceDimensionShade",NativeOpticalContextFacts.directional(l)));
      context.put("sourceEpoch",epoch);context.put("sourceLightmapRecipeInput",recipe);
      var pairRows=new ArrayList<Map<String,Object>>();var allStates=new LinkedHashSet<BlockState>();for(var pos:union)allStates.add(l.getBlockState(pos));allStates.addAll(materials);for(var materialState:materials)for(var otherState:allStates)for(Direction d:Direction.values())pairRows.add(Map.of("materialNativeId",Block.BLOCK_STATE_REGISTRY.getId(materialState),"otherNativeId",Block.BLOCK_STATE_REGISTRY.getId(otherState),"direction",d.ordinal(),"nativeSkipRendering",materialState.skipRendering(otherState,d),"sourceCallback",NativeRawStateBinding.resolve(materialState.getBlock().getClass(),"skipRendering",BlockState.class,BlockState.class,Direction.class)));Files.writeString(out.resolve(name+"-raw-bindings.json"),JSON.toJson(Map.of("sourceFixtureLifetime",FIXTURE_LIFETIME.toString(),"sourceCaptureRevision",stage,"actualSourceRawStateMethodBindings",bindings,"actualSourceRawMaterialSkipOracle",pairRows)));
      Path shot=out.resolve(name+".png");try(NativeImage img=Screenshot.takeScreenshot(mc.getMainRenderTarget())){img.writeToFile(shot);}
      if(l.getGameTime()!=epoch)throw new IllegalStateException("Actual original source frame changed during capture");
      var same=NativeAnimatedLightRecipeWitness.sameFrame(actual);
      if(!recipe.get("sourceNativeFramePaletteRGBAHash").equals(same.get("sourceNativeFramePaletteRGBAHash"))||!recipe.get("sourceNativeLightUpdateSerial").equals(same.get("sourceNativeLightUpdateSerial")))throw new IllegalStateException("Native source LightTexture changed within render frame");
      context.put("sourceScreenshotFile",shot.getFileName().toString());context.put("sourceScreenshotSha256",sha(Files.readAllBytes(shot)));
      context.put("sourceSameRenderFrame",true);
      Files.writeString(out.resolve(name+"-native-context.json"),JSON.toJson(context),StandardOpenOption.CREATE_NEW);
    }
    private void tick(ClientTickEvent.Post e){
        if(done||output==null)return;Minecraft mc=Minecraft.getInstance();
        if(mc.level==null||mc.player==null||mc.getSingleplayerServer()==null||mc.getOverlay()!=null||!com.mojang.blaze3d.systems.RenderSystem.isOnRenderThread())return;
        try{
            if(failure!=null)throw new RuntimeException(failure);
            if(stage<0){setup(mc);return;}
            if(!serverReady||delay-->0)return;
            ready=true;
        }catch(Throwable ex){fail(ex);}
    }
    private void frame(RenderFrameEvent.Post e){
        if(done||!ready||!serverReady)return;Minecraft mc=Minecraft.getInstance();
        if(mc.level==null||mc.player==null||mc.getOverlay()!=null||!com.mojang.blaze3d.systems.RenderSystem.isOnRenderThread())return;
        try{
            if(failure!=null)throw new RuntimeException(failure);
            if(!NativeAnimatedLightRecipeWitness.readyForEpoch(mc.level.getGameTime()))return;
            ready=false;
            switch(stage){
                case 0 -> {capture(mc,"baseline");launchServer(mc,()->setMaterial(player(mc).serverLevel(),SAMPLE.get(7),casing()));}
                case 1 -> {capture(mc,"first-material");launchServer(mc,()->setMaterial(player(mc).serverLevel(),SAMPLE.get(8),casing()));}
                case 2 -> {capture(mc,"second-material");launchServer(mc,()->player(mc).serverLevel().setBlockAndUpdate(SAMPLE.get(4),Blocks.AIR.defaultBlockState()));}
                case 3 -> {capture(mc,"neighbor-remove");launchServer(mc,()->{var l=player(mc).serverLevel();l.setBlockAndUpdate(SAMPLE.get(4),casing());l.setBlockAndUpdate(SAMPLE.get(5),Blocks.AIR.defaultBlockState());});}
                case 4 -> {capture(mc,"diagonal-remove");launchServer(mc,()->{var l=player(mc).serverLevel();l.setBlockAndUpdate(SAMPLE.get(5),casing());for(int i=7;i<9;i++){l.setBlockAndUpdate(SAMPLE.get(i),Blocks.AIR.defaultBlockState());l.setBlockAndUpdate(SAMPLE.get(i),panel());}});}
                case 5 -> {capture(mc,"restore");Files.writeString(out.resolve("complete.json"),JSON.toJson(Map.of("actualNativeSource",true,"captures",6,"sourceRegistryVerified",true,"ownerWorldModified",false)));done=true;return;}
            }
            stage++;delay=70;
        }catch(Throwable ex){fail(ex);}
    }
    private void fail(Throwable ex){done=true;try{if(out!=null)Files.writeString(out.resolve("failure.txt"),ex.toString());}catch(Exception ignored){}org.slf4j.LoggerFactory.getLogger("cim-native-lighting-fixture").error("private original source fixture failed",ex);}
}
