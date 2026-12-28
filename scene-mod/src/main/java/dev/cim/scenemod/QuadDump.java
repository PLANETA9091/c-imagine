package dev.cim.scenemod;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.util.FastColor;
import org.lwjgl.opengl.GL11;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.metadata.animation.AnimationMetadataSection;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.FoliageColor;
import net.minecraft.world.level.GrassColor;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Vector3f;
import org.slf4j.Logger;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.time.Instant;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;

/**
 * Ask the real client what each wall cell draws. A static pack model cannot
 * know a dynamic model's answer (connected textures, neighbour-aware meshes),
 * so {@code -Dcim.quaddump=<scenes dir>} reads every block manifest at the
 * first tick after loading, rebuilds each page's neighbourhood and dumps the real baked
 * of every cell through the real block renderer. No mod is special-cased:
 * whatever a model does, this captures what it finally draws.
 *
 * <p>Writes, beside the manifests: {@code gallery-<ns>-p<p>.ctx.tsv} rows
 * {@code x y z q<hash>}; {@code quads/<hash>.tsv}, one quad per line (sprite,
 * shade, tint, x y z u v per vertex, then r g b per vertex; model units,
 * sprite-local 0..16 UVs, colour = native diffuse x ambient occlusion x tint x baked color; a sprite prefixed
 * with @ is an exact PNG resource such as @mekanism:render/jetpack.png;
 * ~hash names a decoded custom-atlas sprite under quads/textures/hash.png;
 * optional four vertex-alpha multipliers follow the twelve RGB fields, and
 * native liquid rows append their registered homogeneous chunk material);
 * {@code quads/rows.tsv}, the distinct {@code state#q<hash>} manifest rows.
 */
final class QuadDump {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Pattern MANIFEST = Pattern.compile("gallery-(.+)-p(\\d+)\\.tsv");
    /** The bottom wall row stands on this floor (GALLERY_Y0 - 1). */
    private static final int FLOOR_Y = -61;
    /** DefaultVertexFormat.BLOCK: 8 ints per vertex; position at 0, uv at 4. */
    private static final int STRIDE = 8;
    private static final int UV = 4;

    private static final int JOIN_TICKS = 600;
    private static boolean started;
    private static int berDrawn;
    private static int berNotRendered;
    private static int berFailed;
    private static int berForeign;
    private static int berNoLevel;
    private static int waited;
    private static Path capturedTextures;
    // 14-e55: the capture diagnostics' dedicated sink — the 26.3 dump client's
    // log4j routes the mod's INFO lines where no artifact reaches (the e54
    // honest negative: the e53 latest.log upload carried ZERO [cimscene]
    // lines), so both diag lanes write the file beside the quad dump; the
    // wall-ours-meta upload already carries srv-wall/c-imagine/scenes/.
    private static Path diagFile;
    private static final Map<TextureAtlasSprite, String> capturedSpriteNames = new IdentityHashMap<>();
    private static final Map<String, String> spriteAliases = new java.util.TreeMap<>();
    // 14-dg: the runtime-registered textures the replay cannot know (the font
    // glyph atlases — the nixie text quads' texture) read back once to a
    // captured png and every consumer row references it by the ~hash name.
    private static final Map<AbstractTexture, String> capturedTextureNames = new IdentityHashMap<>();

    private QuadDump() {
    }

    static void register() {
        NeoForge.EVENT_BUS.addListener(QuadDump::onTick);
    }

    /**
     * 14-bj GATED DUMP: when {@code cim.quaddump.waitFor} names a file, the
     * dump stands by until that file EXISTS. The seed walk needs this
     * client's player IN the world BEFORE it runs — the player ticket keeps
     * the wall chunks entity-ticking, exactly like the truth walk's client
     * does — so BlockEntity-driven blocks (Create doors, pipes, shafts)
     * settle the wall identically on both legs. Measured #158 without the
     * player: the seed's doors never ticked (page 16: mutated=0 dissolved=0)
     * while the truth's did (10 dissolved + silent powered/open flips) — the
     * two legs' manifests diverged on 43 cells in shard 0 alone and every
     * such cell compared DIFFERENT states. The client boots before the walk;
     * the workflow touches the file when the manifests are final.
     */
    private static Path waitForFile() {
        String p = System.getProperty("cim.quaddump.waitFor");
        return p == null || p.isEmpty() ? null : Path.of(p);
    }

    /** Models are ready once the loading overlay is gone, whichever screen follows it. */
    private static void onTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (started || mc.getOverlay() != null) {
            return;
        }
        Path trigger = waitForFile();
        if (trigger != null) {
            // gated mode: the dump MUST ride a joined client (the player
            // ticket is the point) and MUST NOT run before the walk touched
            // the trigger — no JOIN_TICKS fall-through, the client just waits.
            if (mc.player == null || !Files.exists(trigger)) {
                return;
            }
        }
        // some item renderers read the local player: give a reachable server time to admit it
        if (mc.player == null && ++waited < JOIN_TICKS) {
            return;
        }
        started = true;
        Path scenes = Path.of(System.getProperty("cim.quaddump"));
        try {
            run(scenes);
            Files.writeString(scenes.resolve("quads").resolve("done"), "ok\n");
        } catch (Throwable t) {
            LOGGER.error("[cimscene] quad dump failed", t);
        }
        Runtime.getRuntime().halt(0);
    }

    /** Receipt for the actual virtual-world renderer, in block-local coordinates.
     * The caller observes the native entity and light, never creates a substitute BE. */
    record SourceEntityMesh(String renderer, String mesh, int quads, long unresolved, String status) {}
    record SourceGuiItem(String item,boolean gui3d,boolean usesBlockLight,SourceEntityMesh geometry) {}
    /** Capture the original GUI model context, including native item model
     * selection and custom renderer output. Coordinates are normalized
     * model-space, not an icon screenshot. No GPU state changes required. */
    static SourceGuiItem captureGuiItem(ItemStack stack,Path directory)throws Exception{
        var model=Minecraft.getInstance().getItemRenderer().getModel(stack,null,null,0);
        return captureGuiItem(stack,model,directory);
    }
    /** For real GUI calls use the actual observed BakedModel instance, including
     * context-sensitive native overrides; never reselect with a guessed seed. */
    static SourceGuiItem captureGuiItem(ItemStack stack,net.minecraft.client.resources.model.BakedModel model,Path directory)throws Exception{
        if(stack.isEmpty()||model==null)throw new IllegalArgumentException("empty GUI item or native model");
        if(System.getProperty("cim.quaddump")!=null)throw new IllegalStateException("isolated GUI observer");
        Path textures=directory.resolve("textures");
        if(!textures.equals(capturedTextures)){
            capturedTextures=textures;
            capturedSpriteNames.clear();capturedTextureNames.clear();spriteAliases.clear();
        }
        var client=Minecraft.getInstance();
        var atlas=client.getModelManager().getAtlas(InventoryMenu.BLOCK_ATLAS);
        var renderer=client.getItemRenderer();
        ItemCapture buffer=new ItemCapture(new ArrayList<>(atlas.getTextures().values()),.5f);
        renderer.render(stack,ItemDisplayContext.GUI,false,new PoseStack(),buffer,
                LightTexture.FULL_BRIGHT,OverlayTexture.NO_OVERLAY,model);
        buffer.flush();
        String content=buffer.out.toString(),identity="";
        if(!content.isEmpty()){
            identity=java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(content.getBytes(StandardCharsets.UTF_8)));
            Files.createDirectories(directory);
            Path output=directory.resolve(identity+".tsv");
            if(!Files.exists(output))Files.writeString(output,content,StandardCharsets.UTF_8);
            else if(!Files.readString(output).equals(content))throw new IllegalStateException("source GUI mesh identity collision");
        }
        if(!spriteAliases.isEmpty()){
            StringBuilder aliases=new StringBuilder();
            spriteAliases.forEach((name,value)->aliases.append(name).append('\t').append(value).append('\n'));
            Files.createDirectories(directory);
            Path index=directory.resolve("sprite-aliases.tsv");
            if(!Files.exists(index)||!Files.readString(index).contentEquals(aliases))
                Files.writeString(index,aliases,StandardCharsets.UTF_8);
        }
        int count=(int)content.lines().count();
        return new SourceGuiItem(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(),
                model.isGui3d(),model.usesBlockLight(),
                new SourceEntityMesh(renderer.getClass().getName(),identity,count,buffer.foreign,
                        buffer.foreign!=0?"unresolved_quads":count==0?"empty":"captured"));
    }
    static SourceEntityMesh captureSourceEntity(BlockEntity entity, BlockAndTintGetter world,
                                                 Path directory, float partialTick) throws Exception {
        Minecraft client = Minecraft.getInstance();
        BlockEntityRenderer<BlockEntity> renderer = client.getBlockEntityRenderDispatcher().getRenderer(entity);
        if (renderer == null) return new SourceEntityMesh("", "", 0, 0, "no_renderer");
        if (System.getProperty("cim.quaddump") != null)
            throw new IllegalStateException("virtual entity capture is isolated from gallery capture");
        Path textures = directory.resolve("textures");
        if (!textures.equals(capturedTextures)) {
            capturedTextures = textures;
            capturedSpriteNames.clear();
            capturedTextureNames.clear();
            spriteAliases.clear();
        }
        var atlas = client.getModelManager().getAtlas(InventoryMenu.BLOCK_ATLAS);
        ItemCapture buffer = new ItemCapture(new ArrayList<>(atlas.getTextures().values()), 0, true);
        renderer.render(entity, partialTick, new PoseStack(), buffer,
                net.minecraft.client.renderer.LevelRenderer.getLightColor(world, entity.getBlockPos()),
                OverlayTexture.NO_OVERLAY);
        buffer.flush();
        String content = buffer.out.toString();
        int count = (int) content.lines().count();
        // A named atlas entry may be replaced by a mod at runtime. Preserve
        // its observed native sprite identity; never overwrite vanilla assets.
        if (!spriteAliases.isEmpty()) {
            Files.createDirectories(directory);
            StringBuilder aliases = new StringBuilder();
            spriteAliases.forEach((name, value) -> aliases.append(name).append('\t')
                    .append(value).append('\n'));
            Path index = directory.resolve("sprite-aliases.tsv");
            if (!Files.exists(index) || !Files.readString(index).contentEquals(aliases))
                Files.writeString(index, aliases, StandardCharsets.UTF_8);
        }
        String identity = "";
        if (!content.isEmpty()) {
            identity = java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(content.getBytes(StandardCharsets.UTF_8)));
            Path mesh = directory.resolve(identity + ".tsv");
            Files.createDirectories(directory);
            if (!Files.exists(mesh)) Files.writeString(mesh, content, StandardCharsets.UTF_8);
            else if (!Files.readString(mesh, StandardCharsets.UTF_8).equals(content))
                throw new IllegalStateException("source geometry identity collision");
        }
        return new SourceEntityMesh(renderer.getClass().getName(), identity, count,
                buffer.foreign, buffer.foreign != 0 ? "unresolved_quads" : count == 0 ? "empty" : "captured");
    }

    /** Capture the actual source block-model provider at a loaded client cell.
     * Keep each cull bucket and render layer distinct; unlike chunk tessellation
     * this includes hidden faces, allowing later neighbour-aware selection.
     * Vertex tint/AO and block-entity passes are separate, explicit receipts. */
    record LiveBakedBucket(String layer, String nativeLayer, String cull, String mesh, int faces,
                           boolean tinted, boolean visibleInObservedWorld) {}
    static List<LiveBakedBucket> captureLiveBaked(BlockAndTintGetter world, BlockPos pos,
                                                  BlockState state, Path directory) throws Exception {
        return captureLiveBakedSeed(world,pos,state,directory,state.getSeed(pos));
    }

    /** Test original model provider under an explicitly recorded alternative
     * source-native RNG seed. This is coverage, not a proof of all seeds. */
    static List<LiveBakedBucket> captureLiveBakedSeed(BlockAndTintGetter world, BlockPos pos,
                                             BlockState state, Path directory,long seed) throws Exception {
        if (System.getProperty("cim.quaddump") != null)
            throw new IllegalStateException("isolated live baked observer");
        if (state.getRenderShape()!=net.minecraft.world.level.block.RenderShape.MODEL)
            return List.of();
        Path textures=directory.resolve("textures");
        if (!textures.equals(capturedTextures)) {
            capturedTextures=textures;
            capturedSpriteNames.clear();capturedTextureNames.clear();spriteAliases.clear();
        }
        var atlas=Minecraft.getInstance().getModelManager().getAtlas(InventoryMenu.BLOCK_ATLAS);
        var sprites=new ArrayList<>(atlas.getTextures().values());
        var model=Minecraft.getInstance().getBlockRenderer().getBlockModel(state);
        ModelData data=captureModelData(model,world,pos,state);
        RandomSource random=RandomSource.create(seed);
        var result=new ArrayList<LiveBakedBucket>();
        var directions=new ArrayList<Direction>();
        directions.add(null);directions.addAll(List.of(Direction.values()));
        for (RenderType type:model.getRenderTypes(state,random,data)) {
            String material,nativeLayer;
            if(type==RenderType.solid())material=nativeLayer="solid";
            else if(type==RenderType.cutout())material=nativeLayer="cutout";
            else if(type==RenderType.cutoutMipped()){material="cutout";nativeLayer="cutout_mipped";}
            else if(type==RenderType.translucent())material=nativeLayer="translucent";
            else throw new IllegalStateException("unsupported native render type "+type);
            for(Direction side:directions) {
                random.setSeed(seed);
                StringBuilder rows=new StringBuilder();boolean tinted=false;
                var quads=model.getQuads(state,side,random,data,type);
                for(BakedQuad q:quads) {
                    int[] v=q.getVertices();if(v.length!=4*STRIDE)throw new IllegalStateException("unknown baked vertex layout");
                    float[][] xyz=new float[4][3],uv=new float[4][2],rgba=new float[4][4];
                    Vec3 offset=state.getOffset(world,pos);
                    for(int j=0;j<4;j++) {
                        int k=j*STRIDE;
                        xyz[j][0]=Float.intBitsToFloat(v[k])+(float)offset.x;
                        xyz[j][1]=Float.intBitsToFloat(v[k+1])+(float)offset.y;
                        xyz[j][2]=Float.intBitsToFloat(v[k+2])+(float)offset.z;
                        uv[j][0]=Float.intBitsToFloat(v[k+UV]);uv[j][1]=Float.intBitsToFloat(v[k+UV+1]);
                        bakedColor(rgba[j],v[k+3],1f,1f,1f,1f,1f,true);
                    }
                    tinted|=q.isTinted();
                    if(!writeQuad(rows,q.getSprite(),sprites,q.isShade(),q.getTintIndex(),xyz,uv,rgba,false,-1,material))
                        throw new IllegalStateException("unresolved actual baked sprite");
                }
                if(rows.isEmpty())continue;
                String content=rows.toString(),identity=java.util.HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(content.getBytes(StandardCharsets.UTF_8)));
                Files.createDirectories(directory);
                Path path=directory.resolve(identity+".tsv");
                if(!Files.exists(path))Files.writeString(path,content,StandardCharsets.UTF_8);
                else if(!Files.readString(path).equals(content))throw new IllegalStateException("native mesh identity collision");
                boolean visible=side==null||net.minecraft.world.level.block.Block.shouldRenderFace(state,world,pos,side,pos.relative(side));
                result.add(new LiveBakedBucket(material,nativeLayer,side==null?"unculled":side.getName(),identity,quads.size(),tinted,visible));
            }
        }
        StringBuilder aliases=new StringBuilder();
        spriteAliases.forEach((name,value)->aliases.append(name).append('\t').append(value).append('\n'));
        if(!aliases.isEmpty())Files.writeString(directory.resolve("sprite-aliases.tsv"),aliases,StandardCharsets.UTF_8);
        return List.copyOf(result);
    }

    /** Native Ponder's real baked-buffer observer. The source provider uses
     * the original section mask and its own mesh tessellator; the capture
     * only reads emitted vertices and returns the virtual level to its
     * previous state. No synthetic source model or screenshot is involved. */
    static SourceEntityMesh capturePonderBaked(net.minecraft.world.level.Level world, Object selection,
                                              BlockPos pos, Path directory) throws Exception {
        return capturePonderBakedBuffers(world,selection,List.of(pos),pos,directory);
    }

    /** Observe the same entire native section tessellation used by Ponder,
     * instead of reconstructing it as a collection of guessed block models. */
    static SourceEntityMesh capturePonderSection(net.minecraft.world.level.Level world,Object selection,
                                                 List<BlockPos> positions,BlockPos origin,Path directory)throws Exception{
        if(positions.isEmpty()||positions.size()>8192)throw new IllegalArgumentException("native section position bound");
        return capturePonderBakedBuffers(world,selection,positions,origin,directory);
    }

    /**
     * Observe the native section's second, diffuse-shading stage rather than
     * independently guessing the source shader. Positions stay in section
     * model space; only the normal matrix uses the native scene viewpoint.
     * This is a separate, opt-in receipt, not a replacement for raw geometry.
     */
    static SourceEntityMesh capturePonderShadedSection(net.minecraft.world.level.Level world,
            Object element,Object sceneTransform,BlockPos origin,int packedLight,Path directory)throws Exception{
        if(System.getProperty("cim.quaddump")!=null)throw new IllegalStateException("isolated source observer");
        Path textures=directory.resolve("textures");
        if(!textures.equals(capturedTextures)){
            capturedTextures=textures;
            capturedSpriteNames.clear();capturedTextureNames.clear();spriteAliases.clear();
        }
        var atlas=Minecraft.getInstance().getModelManager().getAtlas(InventoryMenu.BLOCK_ATLAS);
        ItemCapture capture=new ItemCapture(new ArrayList<>(atlas.getTextures().values()),
                new Vec3(-origin.getX(),-origin.getY(),-origin.getZ()),true);
        Class<?> levelApi=Class.forName("net.createmod.ponder.api.level.PonderLevel");
        Class<?> selectApi=Class.forName("net.createmod.ponder.api.scene.Selection");
        Class<?> impl=Class.forName("net.createmod.ponder.foundation.element.WorldSectionElementImpl");
        Class<?> bufferApi=Class.forName("net.createmod.catnip.render.SuperByteBuffer");
        Class<?> ui=Class.forName("net.createmod.ponder.foundation.ui.PonderUI");
        Class<?> accessor=Class.forName("net.createmod.ponder.mixin.client.accessor.RenderSystemAccessor");
        var maskField=levelApi.getDeclaredField("mask");
        var lightField=levelApi.getDeclaredField("overrideLight");
        var builder=impl.getDeclaredMethod("buildStructureBuffer",levelApi,RenderType.class);
        var light0=ui.getDeclaredField("DIFFUSE_LIGHT_0");
        var light1=ui.getDeclaredField("DIFFUSE_LIGHT_1");
        for(var f:List.of(maskField,lightField,light0,light1))
            if(!f.trySetAccessible())throw new IllegalStateException("source renderer field unavailable");
        if(!builder.trySetAccessible())throw new IllegalStateException("source section builder unavailable");
        Object priorMask=maskField.get(world);
        int priorLight=lightField.getInt(world);
        var directions=(Vector3f[])accessor.getMethod("catnip$getShaderLightDirections").invoke(null);
        Vector3f original0=directions[0],original1=directions[1];
        PoseStack view=new PoseStack();
        sceneTransform.getClass().getMethod("apply",PoseStack.class,float.class)
                .invoke(sceneTransform,view,1f);
        impl.getMethod("transformMS",PoseStack.class,float.class).invoke(element,view,1f);
        // The native normal transform is retained, independently of position.
        // Never project the output geometry into screen pixels.
        view.last().pose().identity();
        try{
            com.mojang.blaze3d.systems.RenderSystem.setupLevelDiffuseLighting(
                    new Vector3f((Vector3f)light0.get(null)),new Vector3f((Vector3f)light1.get(null)));
            for(RenderType type:RenderType.chunkBufferLayers()){
                Object buffer=builder.invoke(element,world,type);
                try{
                    if(!(Boolean)bufferApi.getMethod("isEmpty").invoke(buffer)){
                        bufferApi.getMethod("light",int.class).invoke(buffer,packedLight);
                        bufferApi.getMethod("renderInto",PoseStack.class,VertexConsumer.class)
                                .invoke(buffer,view,capture.getBuffer(type));
                    }
                }finally{bufferApi.getMethod("delete").invoke(buffer);}
            }
        }finally{
            try{
                com.mojang.blaze3d.systems.RenderSystem.setShaderLights(original0,original1);
            }finally{
                if(priorLight==-1)levelApi.getMethod("popLight").invoke(world);
                else levelApi.getMethod("pushFakeLight",int.class).invoke(world,priorLight);
                if(priorMask==null)levelApi.getMethod("clearMask").invoke(world);
                else levelApi.getMethod("setMask",selectApi).invoke(world,priorMask);
            }
        }
        if(maskField.get(world)!=priorMask||lightField.getInt(world)!=priorLight)
            throw new IllegalStateException("native shaded context failed to restore");
        capture.flush();
        String content=capture.out.toString(),identity="";
        if(!content.isEmpty()){
            identity=java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(content.getBytes(StandardCharsets.UTF_8)));
            Files.createDirectories(directory);
            Path output=directory.resolve(identity+".tsv");
            if(!Files.exists(output))Files.writeString(output,content,StandardCharsets.UTF_8);
            else if(!Files.readString(output).equals(content))throw new IllegalStateException("shaded mesh identity collision");
        }
        if(!spriteAliases.isEmpty()){
            StringBuilder aliases=new StringBuilder();
            spriteAliases.forEach((name,value)->aliases.append(name).append('\t').append(value).append('\n'));
            Files.createDirectories(directory);
            Path index=directory.resolve("sprite-aliases.tsv");
            if(!Files.exists(index)||!Files.readString(index).contentEquals(aliases))
                Files.writeString(index,aliases,StandardCharsets.UTF_8);
        }
        int count=(int)content.lines().count();
        return new SourceEntityMesh("native:SuperByteBuffer.renderInto",identity,count,capture.foreign,
                capture.foreign!=0?"unresolved_quads":count==0?"empty":"captured");
    }
    private static SourceEntityMesh capturePonderBakedBuffers(net.minecraft.world.level.Level world,Object selection,
                                                             List<BlockPos> positions,BlockPos pos,Path directory)throws Exception{
        if (System.getProperty("cim.quaddump") != null)
            throw new IllegalStateException("virtual baked capture is isolated from gallery capture");
        Path textures = directory.resolve("textures");
        if (!textures.equals(capturedTextures)) {
            capturedTextures = textures;
            capturedSpriteNames.clear();capturedTextureNames.clear();spriteAliases.clear();
        }
        var atlas = Minecraft.getInstance().getModelManager().getAtlas(InventoryMenu.BLOCK_ATLAS);
        var sprites = new ArrayList<>(atlas.getTextures().values());
        Class<?> levelApi = Class.forName("net.createmod.ponder.api.level.PonderLevel");
        Class<?> selectApi = Class.forName("net.createmod.ponder.api.scene.Selection");
        Class<?> consumerApi = Class.forName("net.createmod.catnip.client.render.model.ShadeSeparatedResultConsumer");
        Class<?> bufferer = Class.forName("net.createmod.catnip.client.render.model.BakedModelBufferer");
        var maskField=levelApi.getDeclaredField("mask");
        var lightField=levelApi.getDeclaredField("overrideLight");
        if(!maskField.trySetAccessible()||!lightField.trySetAccessible())
            throw new IllegalStateException("native virtual level context unavailable");
        // The first native render may not have cleared its initial light
        // override yet. This is a read-only observation of the original
        // single render thread: save the *exact* prior state, temporarily
        // install the native section context, and restore in finally.
        Object priorMask=maskField.get(world);
        int priorLight=lightField.getInt(world);
        StringBuilder rows=new StringBuilder();
        long[] unresolved={0};
        Object consumer=java.lang.reflect.Proxy.newProxyInstance(consumerApi.getClassLoader(),
                new Class<?>[]{consumerApi},(proxy,method,args)->{
            if(!method.getName().equals("accept")||args.length!=3)
                throw new IllegalStateException("unknown native mesh callback "+method);
            try(var mesh=(com.mojang.blaze3d.vertex.MeshData)args[2]){
                var state=mesh.drawState();var format=state.format();
                if(state.mode()!=com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS||state.vertexCount()%4!=0
                        ||!format.equals(com.mojang.blaze3d.vertex.DefaultVertexFormat.BLOCK))
                    throw new IllegalStateException("unsupported native buffer: "+state);
                String material;
                RenderType type=(RenderType)args[0];
                if(type==RenderType.solid())material="solid";
                else if(type==RenderType.cutout()||type==RenderType.cutoutMipped())material="cutout";
                else if(type==RenderType.translucent())material="translucent";
                else throw new IllegalStateException("unsupported source material "+type);
                boolean shade=(Boolean)args[1];
                var bytes=mesh.vertexBuffer().duplicate().order(java.nio.ByteOrder.nativeOrder());
                int stride=format.getVertexSize();
                int p=format.getOffset(com.mojang.blaze3d.vertex.VertexFormatElement.POSITION);
                int c=format.getOffset(com.mojang.blaze3d.vertex.VertexFormatElement.COLOR);
                int t=format.getOffset(com.mojang.blaze3d.vertex.VertexFormatElement.UV0);
                int l=format.getOffset(com.mojang.blaze3d.vertex.VertexFormatElement.UV2);
                for(int face=0;face<state.vertexCount();face+=4){
                    float[][] xyz=new float[4][3],uv=new float[4][2],rgba=new float[4][4];
                    int[] packed=new int[4];
                    for(int i=0;i<4;i++){
                        int base=bytes.position()+(face+i)*stride;
                        xyz[i][0]=bytes.getFloat(base+p)-pos.getX();
                        xyz[i][1]=bytes.getFloat(base+p+4)-pos.getY();
                        xyz[i][2]=bytes.getFloat(base+p+8)-pos.getZ();
                        uv[i][0]=bytes.getFloat(base+t);uv[i][1]=bytes.getFloat(base+t+4);
                        for(int k=0;k<4;k++)rgba[i][k]=(bytes.get(base+c+k)&255)/255f;
                        packed[i]=(bytes.getShort(base+l)&65535)|((bytes.getShort(base+l+2)&65535)<<16);
                    }
                    boolean gradient=packed[0]!=packed[1]||packed[0]!=packed[2]||packed[0]!=packed[3];
                    if(!writeQuad(rows,null,sprites,shade,-1,xyz,uv,rgba,false,packed[0],material,
                            gradient?packed:null))unresolved[0]++;
                }
            }
            return null;
        });
        boolean masked=false,lit=false;
        try{
            levelApi.getMethod("setMask",selectApi).invoke(world,selection);masked=true;
            levelApi.getMethod("pushFakeLight",int.class).invoke(world,0);lit=true;
            bufferer.getMethod("bufferBlocks",java.util.Iterator.class,BlockAndTintGetter.class,
                    PoseStack.class,boolean.class,consumerApi).invoke(null,positions.iterator(),world,null,true,consumer);
        }finally{
            try{
                if(lit){
                    if(priorLight==-1)levelApi.getMethod("popLight").invoke(world);
                    else levelApi.getMethod("pushFakeLight",int.class).invoke(world,priorLight);
                }
            }finally{
                if(masked){
                    if(priorMask==null)levelApi.getMethod("clearMask").invoke(world);
                    else levelApi.getMethod("setMask",selectApi).invoke(world,priorMask);
                }
            }
        }
        if(maskField.get(world)!=priorMask||lightField.getInt(world)!=priorLight)
            throw new IllegalStateException("native source context failed to restore");
        String content=rows.toString(),identity="";
        if(!content.isEmpty()){
            identity=java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(content.getBytes(StandardCharsets.UTF_8)));
            Files.createDirectories(directory);
            Path path=directory.resolve(identity+".tsv");
            if(!Files.exists(path))Files.writeString(path,content,StandardCharsets.UTF_8);
            else if(!Files.readString(path,StandardCharsets.UTF_8).equals(content))
                throw new IllegalStateException("native baked geometry identity collision");
        }
        if(!spriteAliases.isEmpty()){
            StringBuilder aliases=new StringBuilder();
            spriteAliases.forEach((name,value)->aliases.append(name).append('\t').append(value).append('\n'));
            Path index=directory.resolve("sprite-aliases.tsv");
            if(!Files.exists(index)||!Files.readString(index).contentEquals(aliases))
                Files.writeString(index,aliases,StandardCharsets.UTF_8);
        }
        return new SourceEntityMesh(bufferer.getName(),identity,(int)content.lines().count(),unresolved[0],
                unresolved[0]>0?"unresolved_quads":content.isEmpty()?"empty":"captured");
    }

    private static void run(Path scenes) throws Exception {
        diagFile = scenes.resolve("capture-diag.log");
        diag("=== capture-diag open at " + Instant.now() + " scenes=" + scenes);
        // Instanced geometry never reaches our VertexConsumer. Require the
        // optional Flywheel backend's supported ordinary-renderer fallback.
        try {
            Class<?> backend = Class.forName("dev.engine_room.flywheel.api.backend.BackendManager");
            boolean active = (boolean) backend.getMethod("isBackendOn").invoke(null);
            LOGGER.info("[cimscene] quad dump flywheel backend active={}", active);
            if (active) {
                throw new IllegalStateException("Quad capture requires Flywheel backend=flywheel:off");
            }
        } catch (ClassNotFoundException absent) {
            LOGGER.info("[cimscene] quad dump flywheel absent");
        }
        Path out = scenes.resolve("quads");
        Files.createDirectories(out);
        capturedTextures = out.resolve("textures");
        capturedSpriteNames.clear();
        spriteAliases.clear();
        Minecraft mc = Minecraft.getInstance();
        // Like LevelRenderer immediately before entities/BERs. Tick capture
        // otherwise inherits the last GUI pass's CPU diffuse-light state.
        setupCaptureLighting(mc.level != null && mc.level.effects().constantAmbientLight());
        TextureAtlas atlas = mc.getModelManager().getAtlas(InventoryMenu.BLOCK_ATLAS);
        List<TextureAtlasSprite> sprites = new ArrayList<>(atlas.getTextures().values());
        TreeSet<String> rows = new TreeSet<>();
        int cells = 0;
        int dumped = 0;
        int failed = 0;
        List<Path> manifests;
        try (Stream<Path> s = Files.list(scenes)) {
            manifests = s.filter(p -> MANIFEST.matcher(p.getFileName().toString()).matches()).sorted().toList();
        }
        for (Path mf : manifests) {
            List<String> lines = Files.readAllLines(mf, StandardCharsets.UTF_8);
            boolean fluidPage = !lines.isEmpty() && lines.get(0).startsWith("cell\tx\ty\tz\tfluid");
            if (lines.isEmpty() || (!fluidPage && !lines.get(0).startsWith("cell\tx\ty\tz\tstate"))) {
                continue;
            }
            Page page = new Page();
            Path lightFile = mf.resolveSibling(mf.getFileName().toString().replaceAll("\\.tsv$", ".light"));
            if (Files.exists(lightFile)) {
                page.light = CaptureLightData.parse(Files.readString(lightFile, StandardCharsets.UTF_8));
            } else {
                LOGGER.warn("[cimscene] quad dump legacy page without settled light {}", mf.getFileName());
            }
            page.requireSnapshot = fluidPage;
            Map<BlockPos, String> names = new HashMap<>();
            Map<BlockPos, BlockState> targets = new HashMap<>();
            java.util.Set<BlockPos> liquids = new java.util.HashSet<>();
            for (String line : lines.subList(1, lines.size())) {
                String[] c = line.split("\t");
                if (c.length < 5 || !c[0].equals("cell") || c[1].equals("x")) {
                    continue;
                }
                if (fluidPage) {
                    if (c.length < 8 || !(c[6].equals("mod-tank") || c[6].equals("block"))) continue;
                    c[4] = c[7].split("\\|", 2)[0];
                }
                BlockPos pos = new BlockPos(Integer.parseInt(c[1]), Integer.parseInt(c[2]), Integer.parseInt(c[3]));
                try {
                    // The manifest uses Property.getName, exactly as the native
                    // parser expects. Mod-defined serialized values can be case-sensitive.
                    page.cells.put(pos, BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(),
                                    c[4], false)
                            .blockState());
                    names.put(pos, c[4]);
                    targets.put(pos, page.cells.get(pos));
                    if (fluidPage && c[6].equals("block")) {
                        liquids.add(pos);
                    }
                } catch (Exception bad) {
                    failed++;
                    LOGGER.info("[cimscene] quad dump skip {}: {}", c[4], bad.toString());
                }
            }
            StringBuilder ctx = new StringBuilder();
            // 14-bn: the walk's settled BE NBT (the sibling .benbt file — the
            // manifest's own schema stays 7-column). Loaded into the capture
            // BE so runtime-only state (the gearshift's shifted flag, the
            // fluid pipe's flow data) renders as the wall settled it, not as
            // a fresh BE's defaults.
            Map<BlockPos, String> beTags = new HashMap<>();
            Path benbt = mf.resolveSibling(
                    mf.getFileName().toString().replaceAll("\\.tsv$", ".benbt"));
            if (Files.exists(benbt)) {
                // never let a sibling file kill the dump: a malformed .benbt
                // costs its cells' BE fidelity (fresh-BE fallback), not the run
                try {
                    for (String line : Files.readAllLines(benbt, StandardCharsets.UTF_8)) {
                        String[] c = line.split("\t");
                        // the header row ("cell x y z nbt") rides the same shape
                        // as a data row's prefix — skip it like the manifest
                        // parser skips its own
                        if (c.length >= 5 && c[0].equals("cell") && !c[1].equals("x")) {
                            beTags.put(new BlockPos(Integer.parseInt(c[1]), Integer.parseInt(c[2]),
                                    Integer.parseInt(c[3])), c[4]);
                        }
                    }
                    LOGGER.info("[cimscene] quad dump be nbt rows {}: {}", benbt.getFileName(), beTags.size());
                } catch (Throwable bad) {
                    LOGGER.info("[cimscene] quad dump be nbt unusable {}: {}",
                            benbt.getFileName(), bad.toString());
                    beTags.clear();
                }
            }
            page.beTags.putAll(beTags);
            // Rebuild the same sealed six-face cases as CimSceneMod; support
            // blocks are context, not additional capture targets.
            for (BlockPos pos : liquids) {
                for (Direction face : Direction.values()) {
                    BlockPos shell = pos.relative(face);
                    if (shell.getY() >= FLOOR_Y + 1) {
                        page.cells.putIfAbsent(shell, Blocks.GLASS.defaultBlockState());
                    }
                }
            }
            for (Map.Entry<BlockPos, BlockState> e : targets.entrySet()) {
                cells++;
                if (fluidPage && !liquids.contains(e.getKey()) && !page.beTags.containsKey(e.getKey())) {
                    failed++;
                    LOGGER.info("[cimscene] quad dump fluid tank missing real BE snapshot {} at {}",
                            names.get(e.getKey()), e.getKey());
                    continue;
                }
                try {
                    if (fluidPage && !liquids.contains(e.getKey()) && page.getBlockEntity(e.getKey()) == null) {
                        throw new IllegalStateException("native tank BE unavailable");
                    }
                    long priorBerFailures = berFailed;
                    long priorBerForeign = berForeign;
                    String mesh = liquids.contains(e.getKey())
                            ? liquidMeshFor(page, e.getKey(), e.getValue(), sprites)
                            : meshFor(page, e.getKey(), e.getValue(), sprites);
                    if (berFailed != priorBerFailures || berForeign != priorBerForeign) {
                        throw new IllegalStateException("native block entity renderer failed or lost geometry");
                    }
                    if (mesh == null) {
                        continue;
                    }
                    if (mesh.isEmpty()) mesh = "# cimscene native empty mesh v1\n";
                    String hash = sha(mesh);
                    Path file = out.resolve(hash + ".tsv");
                    if (!Files.exists(file)) {
                        Files.writeString(file, mesh, StandardCharsets.UTF_8);
                    }
                    BlockPos p = e.getKey();
                    ctx.append(p.getX()).append('\t').append(p.getY()).append('\t').append(p.getZ())
                            .append("\tq").append(hash).append('\n');
                    rows.add(names.get(p) + "#q" + hash);
                    dumped++;
                } catch (Throwable t) {
                    failed++;
                    LOGGER.info("[cimscene] quad dump skip {}: {}", names.get(e.getKey()), t.toString());
                }
            }
            if (ctx.length() > 0) {
                String name = mf.getFileName().toString();
                Files.writeString(mf.resolveSibling(name.substring(0, name.length() - 4) + ".ctx.tsv"),
                        ctx.toString(), StandardCharsets.UTF_8);
            }
        }
        Files.write(out.resolve("rows.tsv"), rows, StandardCharsets.UTF_8);
        dumpItems(scenes, out, sprites);
        StringBuilder aliases = new StringBuilder("# native sprite\tdecoded capture\n");
        spriteAliases.forEach((name, capture) -> aliases.append(name).append('\t').append(capture).append('\n'));
        Files.writeString(out.resolve("sprite-aliases.tsv"), aliases, StandardCharsets.UTF_8);
        LOGGER.info("[cimscene] quad dump captured_atlas_sprites={} captured_textures={}",
                capturedSpriteNames.size(), capturedTextureNames.size());
        LOGGER.info("[cimscene] quad dump done cells={} dumped={} distinct={} failed={} "
                        + "block_entities drawn={} failed={} foreign={} no_level={} not_rendered={}",
                cells, dumped, rows.size(), failed, berDrawn, berFailed, berForeign, berNoLevel, berNotRendered);
    }

    /** Native liquid vertices use chunk-local coordinates on each axis. */
    static Vec3 liquidCaptureOrigin(BlockPos pos) {
        return new Vec3(-(pos.getX() & 15), -(pos.getY() & 15), -(pos.getZ() & 15));
    }

    private static String liquidMeshFor(Page page, BlockPos pos, BlockState state,
                                        List<TextureAtlasSprite> sprites) {
        return liquidMeshFor(page, pos, state, sprites, true);
    }

    private static String liquidMeshFor(Page page, BlockPos pos, BlockState state,
                                        List<TextureAtlasSprite> sprites, boolean requireGeometry) {
        FluidState fluid = state.getFluidState();
        // A flowing registry entry may genuinely settle to air in the sealed
        // rig. The settled manifest replays that exact vanilla air state.
        if (fluid.isEmpty()) return null;
        Minecraft mc = Minecraft.getInstance();
        ItemCapture capture = new ItemCapture(sprites, liquidCaptureOrigin(pos));
        VertexConsumer consumer = capture.bufferFor("liquid",
                "texture[Optional[minecraft:textures/atlas/blocks.png]]", false);
        mc.getBlockRenderer().renderLiquid(pos, page, consumer, state, fluid);
        capture.flush();
        if (capture.foreign != 0 || (requireGeometry && capture.out.length() == 0)) {
            throw new IllegalStateException("native liquid renderer produced missing/unbound geometry");
        }
        // Preserve the real registered chunk material, not a guessed alpha mode.
        RenderType layer = net.minecraft.client.renderer.ItemBlockRenderTypes.getRenderLayer(fluid);
        String material;
        if (layer == RenderType.translucent()) material = "translucent";
        else if (layer == RenderType.solid()) material = "solid";
        else if (layer == RenderType.cutout()) material = "cutout";
        else throw new IllegalStateException("unsupported native liquid layer: " + layer);
        return withLiquidMaterial(capture.out.toString(), material);
    }

    static String withLiquidMaterial(String mesh, String material) {
        StringBuilder out = new StringBuilder();
        for (String line : mesh.lines().toList()) {
            String[] row = line.split("\t", -1);
            // 15-e61b THE SHAPE LAW WIDENED: the capture stream's rows ride
            // 39 (no light), 41 (the vertex-0 light tail) or 47 (the
            // per-vertex gradient tail, 15-e61) columns BEFORE the material
            // tag lands; the rebuild emits 40/42/48 — the pack reader's own
            // material shapes. The e61 flight's fresh dump lost 8,330 cells
            // HERE: this validator threw "unexpected liquid vertex row: 47"
            // on every mesh carrying a gradient-tail row and the per-cell
            // catch skipped the WHOLE cell (the instrument's own census:
            // cells=39997 dumped=31645 failed=8330, every sampled skip the
            // same throw).
            if (row.length != 39 && row.length != 41 && row.length != 47) {
                throw new IllegalArgumentException("unexpected liquid vertex row: " + row.length);
            }
            // Material precedes the optional BLOCK/SKY tail in both producer and reader.
            out.append(String.join("\t", java.util.Arrays.copyOf(row, 39))).append('\t').append(material);
            if (row.length >= 41) out.append('\t').append(row[39]).append('\t').append(row[40]);
            if (row.length == 47) {
                for (int i = 41; i < 47; i++) {
                    out.append('\t').append(row[i]);
                }
            }
            out.append('\n');
        }
        return out.toString();
    }

    /** Keep the native chunk alpha mode for the layers the replay can name. */
    static <T> String withBlockMaterial(String mesh, T layer, T solid, T cutout, T translucent) {
        if (layer == solid) return withLiquidMaterial(mesh, "solid");
        if (layer == translucent) return withLiquidMaterial(mesh, "translucent");
        if (layer == cutout) return withLiquidMaterial(mesh, "cutout");
        // Mipped cutout and custom layers retain the existing legacy encoding:
        // the replay format cannot express their complete pipeline state yet.
        return mesh;
    }

    static void setupCaptureLighting(boolean constantAmbientLight) {
        if (constantAmbientLight) Lighting.setupNetherLevel();
        else Lighting.setupLevel();
    }

    /**
     * The cell through the real block renderer: its checkSides culling, its
     * ambient occlusion, its tint and offset, all captured at the one point
     * they reach the vertex buffer. Null when the renderer draws nothing.
     */
    private static String meshFor(Page page, BlockPos pos, BlockState state, List<TextureAtlasSprite> sprites) {
        Minecraft mc = Minecraft.getInstance();
        Capture capture = new Capture(sprites, state.getOffset(page, pos));
        // SectionCompiler renders fluid independently of RenderShape, including
        // waterlogged MODEL blocks and liquid blocks with no static model.
        // Fully occluded fluid can legitimately emit no faces on a block page.
        if (!state.getFluidState().isEmpty()) {
            capture.out.append(liquidMeshFor(page, pos, state, sprites, false));
        }
        // Native SectionCompiler only submits static geometry for MODEL states.
        // ENTITYBLOCK_ANIMATED still reaches its BER, without a phantom static panel.
        if (state.getRenderShape() == net.minecraft.world.level.block.RenderShape.MODEL) {
            BakedModel model = mc.getBlockRenderer().getBlockModel(state);
            ModelData data = captureModelData(model, page, pos, state);
            RandomSource random = RandomSource.create();
            long seed = state.getSeed(pos);
            random.setSeed(seed);
            PoseStack pose = new PoseStack();
            for (RenderType type : model.getRenderTypes(state, random, data)) {
                Capture layer = new Capture(sprites, state.getOffset(page, pos));
                mc.getBlockRenderer().getModelRenderer().tesselateBlock(page, model, state, pos, pose, layer, true,
                        random, seed, OverlayTexture.NO_OVERLAY, data, type);
                capture.out.append(withBlockMaterial(layer.out.toString(), type,
                        RenderType.solid(), RenderType.cutout(), RenderType.translucent()));
            }
        }
        if (state.hasBlockEntity()) {
            appendBlockEntity(page, pos, state, sprites, capture.out);
        }
        return capture.out.toString();
    }

    static ModelData captureModelData(BakedModel model, BlockAndTintGetter page,
                                      BlockPos pos, BlockState state) {
        return model.getModelData(page, pos, state, page.getModelData(pos));
    }

    /**
     * What the cell's BlockEntityRenderer draws on top of its block model: for
     * a Create door that is the whole door. The capture BE is the wall's OWN
     * settled state when the manifest's sibling .benbt file carries it (14-bn:
     * the walk saves each settled tile's real NBT server-side); only a cell
     * without a row falls back to a fresh block entity, so state a mod only
     * sets at runtime renders as the wall holds it, not as the type default.
     * Mod code can fail here in any way; that costs this cell its renderer,
     * never the dump, and the final log line counts it.
     */
    private static void appendBlockEntity(Page page, BlockPos pos, BlockState state,
                                          List<TextureAtlasSprite> sprites, StringBuilder out) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            berNoLevel++;
            return;
        }
        try {
            // Static model data and the BER observe the same restored BE.
            BlockEntity be = page.getBlockEntity(pos);
            if (be == null) {
                // 14-e57: the door-head receipt — the upper door halves carry
                // no BE (the bytecode read: SlidingDoorBlock.newBlockEntity
                // returns null for upper), so the BER walk exits here
                // silently and the pair ledger's upper side (the 44
                // upper-only heads at y=-60, the e57 global ledger) stays
                // unseen. The below= read receipts the head's partner
                // presence from the head cell itself (below=none(air block)
                // = the no-pair head class, the lower state = the paired
                // class), completing what the e56 upper= read (lower side
                // only) cannot see. A failed read costs the line, never the
                // dump (the appendBlockEntity law).
                if (isDoorState(state)) {
                    diag("14-e57 door-head diag " + state + " @" + pos.toShortString()
                            + ": below=" + doorBelow(page, pos, state));
                }
                return;
            }
            BlockEntityRenderer<BlockEntity> renderer = mc.getBlockEntityRenderDispatcher().getRenderer(be);
            if (renderer == null) {
                if (isNixieRenderer(be)) {
                    diag("14-dn text-quads diag " + state + " @" + pos.toShortString()
                            + ": no renderer registered");
                }
                return;
            }
            // Match BlockEntityRenderDispatcher's eligibility checks. Some
            // renderers require a formed structure, nonempty fluid, or active
            // portal before their render method can safely be called.
            if (!be.getType().isValid(state)
                    || !renderer.shouldRender(be, mc.gameRenderer.getMainCamera().getPosition())) {
                berNotRendered++;
                if (isDoorBER(be)) {
                    diag("14-e51 door-BER diag " + state + " @" + pos.toShortString()
                            + ": not rendered (typeValid="
                            + be.getType().isValid(state) + " shouldRender="
                            + renderer.shouldRender(be, mc.gameRenderer.getMainCamera().getPosition()) + ")"
                            + " anim=" + doorAnim(be) + " upper=" + doorUpper(page, pos, state));
                }
                if (isNixieRenderer(be)) {
                    diag("14-dn text-quads diag " + state + " @" + pos.toShortString()
                            + ": not rendered (typeValid="
                            + be.getType().isValid(state) + " shouldRender="
                            + renderer.shouldRender(be, mc.gameRenderer.getMainCamera().getPosition()) + ")");
                }
                return;
            }
            ItemCapture capture = new ItemCapture(sprites, 0, true);
            renderer.render(be, 0, new PoseStack(), capture,
                    net.minecraft.client.renderer.LevelRenderer.getLightColor(page, pos), OverlayTexture.NO_OVERLAY);
            capture.flush();
            out.append(capture.out);
            berForeign += capture.foreign;
            if (capture.out.length() > 0) {
                berDrawn++;
            }
            if (isNixieRenderer(be)) {
                diag("14-dn text-quads diag " + state + " @" + pos.toShortString()
                        + ": renderer=" + renderer.getClass().getName()
                        + " buffers=" + capture.bufferStates()
                        + " outLen=" + capture.out.length() + " foreign=" + capture.foreign);
            }
            if (isDoorBER(be)) {
                diag("14-e51 door-BER diag " + state + " @" + pos.toShortString()
                        + ": renderer=" + renderer.getClass().getName()
                        + " outLen=" + capture.out.length()
                        + " foreign=" + capture.foreign
                        + " anim=" + doorAnim(be) + " upper=" + doorUpper(page, pos, state));
            }
        } catch (Throwable t) {
            berFailed++;
            LOGGER.info("[cimscene] quad dump block entity skip {}: {}", state.getBlock(), t.toString());
        }
    }

    /** 14-dn: the where-do-text-quads-go diagnostic targets the nixie text-gap
     *  class — every nixie-family BER's capture stream lands in the boot log
     *  (the renderer class, the RenderType buffer stream, the emitted length
     *  and the foreign count), so the next run answers whether the capture rig
     *  ever sees the glyph quads and in which RenderType. */
    private static boolean isNixieRenderer(BlockEntity be) {
        String type = String.valueOf(be.getType());
        String cls = be.getClass().getName().toLowerCase();
        return cls.contains("nixie") || type.toLowerCase().contains("nixie");
    }

    /** 14-e51: the door-BER diagnostic — the create door family's capture
     *  stream lands in the capture-diag sink (the renderer class, the emitted
     *  length, the foreign count, the shouldRender verdict) so the next run
     *  answers whether the isolated-BE invocation is the swung-leaf pose
     *  source. */
    private static boolean isDoorBER(BlockEntity be) {
        String type = String.valueOf(be.getType());
        String cls = be.getClass().getName().toLowerCase();
        return cls.contains("door") || type.toLowerCase().contains("door");
    }

    /** 14-e56: the door BE's animation field read via reflection (create's
     *  client classes stay a non-dependency) — the constructor-animation vs
     *  shot-state discriminator the 14:15Z bytecode guard requires: the field
     *  starts at OPEN?1:0 in the constructor, so a value disagreeing with the
     *  blockstate's open property names the capture-side pose bug. A failed
     *  read costs the field, never the dump (the appendBlockEntity law).
     *  14-e57f bytecode fix: the field is create's LerpedFloat, which does
     *  NOT override toString (the upstream source read), so the raw
     *  f.get(be) printed the object hash — useless. The hop now invokes the
     *  public getValue(float) on the field's object (pt=1 = the value field
     *  exactly, the interpolator's lerp(1, prev, value) = value) and prints
     *  the float; the chase law = 0.15/tick linear toward open?1:0, the
     *  fresh-restore law = animation == open?1:0 (no NBT persistence: the
     *  door BE has no write override and addBehaviours is empty, so every
     *  client restore re-runs the constructor). */
    private static String doorAnim(BlockEntity be) {
        for (Class<?> c = be.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (String name : new String[] {"animation", "anim", "Anim", "animPos"}) {
                try {
                    java.lang.reflect.Field f = c.getDeclaredField(name);
                    f.setAccessible(true);
                    Object v = f.get(be);
                    if (v == null) {
                        return name + "=null";
                    }
                    try {
                        java.lang.reflect.Method g = v.getClass().getMethod("getValue", float.class);
                        Object r = g.invoke(v, 1.0f);
                        return name + "=" + String.format("%.3f", ((Number) r).floatValue());
                    } catch (ReflectiveOperationException inner) {
                        // not a lerped float (or the method hid): fall back to
                        // the value field hop, then the raw toString
                        try {
                            java.lang.reflect.Field vf = v.getClass().getDeclaredField("value");
                            vf.setAccessible(true);
                            return name + "=v" + vf.get(v);
                        } catch (ReflectiveOperationException inner2) {
                            return name + "=" + v;
                        }
                    }
                } catch (ReflectiveOperationException ignored) {
                    // try the next name, then the superclass
                } catch (Throwable t) {
                    return name + "=ERR(" + t.getClass().getSimpleName() + ")";
                }
            }
        }
        return "?";
    }

    /** 14-e57: the blockstate below the door cell — the upper halves carry
     *  no BE, so the e56 upper= read (which fires only from the lower BEs)
     *  cannot see them; the below= read receipts the head's partner presence
     *  from the head cell itself (the e57 pair ledger: below=none(air block)
     *  = the no-pair head class at the grid floor, the lower state = the
     *  paired class). Mirrors doorUpper(). */
    private static String doorBelow(Page page, BlockPos pos, BlockState state) {
        try {
            BlockState below = page.getBlockState(pos.below());
            if (below.getBlock() == state.getBlock()) {
                return below.toString().replaceAll("^Block\\{[^}]+\\}\\[", "").replaceAll("]$", "");
            }
            return "none(" + below.getBlock() + ")";
        } catch (Throwable t) {
            return "ERR(" + t.getClass().getSimpleName() + ")";
        }
    }

    /** 14-e57: the state-side door check — the head cells have no BE, so
     *  isDoorBER's type/class read cannot fire; the registry path's _door
     *  suffix is the state-side twin (create's five door families, no
     *  doormat — the doormat rides a different block id). */
    private static boolean isDoorState(BlockState state) {
        try {
            return BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath().endsWith("_door");
        } catch (Throwable t) {
            return false;
        }
    }

    /** 14-e56: the blockstate above the door BE — the paired-context receipt
     *  (the renderer renders both halves from the lower BE; the magnitude
     *  classes measured type-constant, so the upper presence must be read,
     *  not inferred). */
    private static String doorUpper(Page page, BlockPos pos, BlockState state) {
        try {
            BlockState above = page.getBlockState(pos.above());
            if (above.getBlock() == state.getBlock()) {
                return above.toString().replaceAll("^Block\\{[^}]+\\}\\[", "").replaceAll("]$", "");
            }
            return "none(" + above.getBlock() + ")";
        } catch (Throwable t) {
            return "ERR(" + t.getClass().getSimpleName() + ")";
        }
    }

    /** 14-e55: the capture-diag sink (both the 14-dn and 14-e51 lanes) — one
     *  self-contained line appended to {@code <scenes>/capture-diag.log}
     *  beside the quad dump, the path the wall-ours-meta artifact already
     *  uploads. A sink failure costs the diag line, never the dump (the
     *  appendBlockEntity law). */
    private static void diag(String line) {
        if (diagFile == null) {
            return;
        }
        try {
            Files.writeString(diagFile, line + "\n", StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (Throwable t) {
            LOGGER.info("[cimscene] capture-diag sink failed: {}", t.toString());
        }
    }

    /** Records each quad the renderer emits; everything per-vertex arrives in putBulkData. */
    private static final class Capture implements VertexConsumer {
        final StringBuilder out = new StringBuilder();
        final List<TextureAtlasSprite> sprites;
        final Vec3 offset;

        Capture(List<TextureAtlasSprite> sprites, Vec3 offset) {
            this.sprites = sprites;
            this.offset = offset;
        }

        @Override
        public void putBulkData(PoseStack.Pose pose, BakedQuad q, float[] brightness, float r, float g, float b,
                                float a, int[] light, int overlay, boolean readAlpha) {
            // 14-cy: the quad's packed light (block<<4|sky<<20 — LevelRenderer
            // getLightColor layout) rides the row so the pack can split the
            // composite into the scene-lit and the fullbright (mod-forced
            // light override) quad groups, and the replay can pin each
            // group's display to the light the truth actually rendered with.
            //
            // 15-e61 THE PER-VERTEX LIGHT TAIL: the renderer hands putBulkData
            // the smooth-light law's own samples — int[4], one packed (block,
            // sky) lightmap per VERTEX (ModelBlockRenderer's AoFaceData
            // lightmap; the flat path passes int[1]). Only vertex 0 rode the
            // row before, so the WITHIN-quad light gradient — the dig's REAL
            // rebuild residual, the light axis (one sample per quad vs the
            // truth's 4 per-vertex smooth samples) — died at the capture.
            // Each vertex's scene sample merges with that vertex's OWN baked
            // UV2 nibbles (the mergePackedLight law per vertex; the baked
            // quad's stride-8 layout: pos 3 + color 1 + uv 2 + light). Flat
            // rows (all four merged samples equal) keep the 41/42 bytes
            // byte-identical; a gradient row appends vertices 1..3's pairs
            // (the 47/48 shapes; every consumer treats the tail as optional).
            int[] v = q.getVertices();
            int n = light == null ? 0 : light.length;
            int[] packed = new int[4];
            for (int i = 0; i < 4; i++) {
                int scene = n > 0 ? light[Math.min(i, n - 1)] : -1;
                int baked = v.length > i * STRIDE + 6 ? v[i * STRIDE + 6] : (v.length > 6 ? v[6] : -1);
                packed[i] = scene >= 0 && baked >= 0 ? mergePackedLight(scene, baked) : -1;
            }
            boolean gradient = packed[0] >= 0
                    && (packed[1] != packed[0] || packed[2] != packed[0] || packed[3] != packed[0]);
            appendQuad(out, q, sprites, offset, brightness, r, g, b, a, readAlpha,
                    packed[0], gradient ? packed : null);
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            return this;
        }
    }

    /** Native applyBakedLighting takes the unsigned maximum of each UV2 channel. */
    private static int mergePackedLight(int scene, int baked) {
        return Math.max(scene & 0xffff, baked & 0xffff)
                | (Math.max((scene >>> 16) & 0xffff, (baked >>> 16) & 0xffff) << 16);
    }

    private static void appendQuad(StringBuilder sb, BakedQuad q, List<TextureAtlasSprite> sprites, Vec3 off,
                                   float[] brightness, float r, float g, float b, float a, boolean readColor,
                                   int packedLight, int[] gradientPacked) {
        int[] v = q.getVertices();
        float[][] pos = new float[4][3];
        float[][] uv = new float[4][2];
        float[][] rgb = new float[4][4];
        for (int i = 0; i < 4; i++) {
            int o = i * STRIDE;
            pos[i][0] = Float.intBitsToFloat(v[o]) + (float) off.x;
            pos[i][1] = Float.intBitsToFloat(v[o + 1]) + (float) off.y;
            pos[i][2] = Float.intBitsToFloat(v[o + 2]) + (float) off.z;
            uv[i][0] = Float.intBitsToFloat(v[o + UV]);
            uv[i][1] = Float.intBitsToFloat(v[o + UV + 1]);
            bakedColor(rgb[i], v[o + 3], brightness[i], r, g, b, a, readColor);
        }
        // Chunk shaders consume the renderer's already-shaded RGB directly.
        // Replaying q.isShade here would add the item shader's unrelated light.
        if (!writeQuad(sb, q.getSprite(), sprites, false, q.getTintIndex(), pos, uv, rgb, false, packedLight,
                null, gradientPacked)) {
            throw new IllegalStateException("native block quad texture unavailable");
        }
    }

    /** Match the native BLOCK byte layout and VertexConsumer's final byte quantization. */
    private static void bakedColor(float[] out, int packed, float brightness,
                                   float r, float g, float b, float a, boolean readColor) {
        // Native VertexConsumer reads bytes from a native-order IntBuffer.
        int rgba = java.nio.ByteOrder.nativeOrder() == java.nio.ByteOrder.LITTLE_ENDIAN
                ? packed : Integer.reverseBytes(packed);
        out[0] = (int) (readColor ? (rgba & 255) * brightness * r : brightness * r * 255f) / 255f;
        out[1] = (int) (readColor ? ((rgba >>> 8) & 255) * brightness * g : brightness * g * 255f) / 255f;
        out[2] = (int) (readColor ? ((rgba >>> 16) & 255) * brightness * b : brightness * b * 255f) / 255f;
        out[3] = (readColor ? (int) ((a * ((rgba >>> 24) & 255) / 255f) * 255)
                : (int) (a * 255)) / 255f;
    }

    /** Positions in 0..1 block space, UVs in atlas space; a null sprite is looked up by UV. */
    private static boolean writeQuad(StringBuilder sb, TextureAtlasSprite hint, List<TextureAtlasSprite> sprites,
                                     boolean shade, int tint, float[][] pos, float[][] uv, float[][] rgb) {
        return writeQuad(sb, hint, sprites, shade, tint, pos, uv, rgb, false, -1);
    }

    private static boolean writeQuad(StringBuilder sb, TextureAtlasSprite hint, List<TextureAtlasSprite> sprites,
                                     boolean shade, int tint, float[][] pos, float[][] uv, float[][] rgb,
                                     boolean capturePixels) {
        return writeQuad(sb, hint, sprites, shade, tint, pos, uv, rgb, capturePixels, -1);
    }

    private static boolean writeQuad(StringBuilder sb, TextureAtlasSprite hint, List<TextureAtlasSprite> sprites,
                                     boolean shade, int tint, float[][] pos, float[][] uv, float[][] rgb,
                                     boolean capturePixels, int packedLight) {
        return writeQuad(sb, hint, sprites, shade, tint, pos, uv, rgb, capturePixels, packedLight, null);
    }

    private static boolean writeQuad(StringBuilder sb, TextureAtlasSprite hint, List<TextureAtlasSprite> sprites,
                                     boolean shade, int tint, float[][] pos, float[][] uv, float[][] rgb,
                                     boolean capturePixels, int packedLight, String material) {
        return writeQuad(sb, hint, sprites, shade, tint, pos, uv, rgb, capturePixels, packedLight, material, null);
    }

    /** 15-e61 the full form: {@code gradientPacked} != null appends the
     * per-vertex light pairs (the 47/48 shapes); null keeps the flat bytes. */
    private static boolean writeQuad(StringBuilder sb, TextureAtlasSprite hint, List<TextureAtlasSprite> sprites,
                                     boolean shade, int tint, float[][] pos, float[][] uv, float[][] rgb,
                                     boolean capturePixels, int packedLight, String material,
                                     int[] gradientPacked) {
        float cu = (uv[0][0] + uv[1][0] + uv[2][0] + uv[3][0]) / 4;
        float cv = (uv[0][1] + uv[1][1] + uv[2][1] + uv[3][1]) / 4;
        // a sprite-shifted quad keeps its original sprite field: find the real owner of its UVs
        // 14-ea1 THE WHOLE-ATLAS HINT: a baked quad whose sprite field is a
        // FAKE whole-atlas sprite (the moonlight BakedQuadBuilder contract —
        // supplementaries' book piles bake every book quad with
        // DummySprite.INSTANCE and setUv(sprite.getU(...)) passes the atlas
        // coordinates straight through) "contains" every UV by construction,
        // so the hint short-circuits the owner scan and the rows recorded
        // atlas coordinates labeled with a fully transparent 1x1 sprite —
        // the pack baked them into the dummy's empty pixels and the whole
        // book-pile family (19 cells on supplementaries-p21, run
        // 43391147872) rendered EMPTY in ours while the truth showed the
        // books. A hint that spans the atlas is not an owner: fall through
        // to the window scan, which resolves the REAL book sprite the UVs
        // land in (the same law the null-hint path already runs); when no
        // other sprite contains the UVs the hint keeps the row (zero
        // behavior change for every normal capture).
        TextureAtlasSprite sprite = hint;
        if (sprite != null && coversWholeAtlas(sprite)) {
            TextureAtlasSprite owner = null;
            for (TextureAtlasSprite s : sprites) {
                if (contains(s, cu, cv)) {
                    owner = s;
                    break;
                }
            }
            if (owner != null) {
                sprite = owner;
            }
        }
        if (sprite == null || !contains(sprite, cu, cv)) {
            for (TextureAtlasSprite s : sprites) {
                if (contains(s, cu, cv)) {
                    sprite = s;
                    break;
                }
            }
        }
        if (sprite == null) {
            return false;
        }
        float[][] local = new float[4][2];
        for (int i = 0; i < 4; i++) {
            local[i][0] = (uv[i][0] - sprite.getU0()) / (sprite.getU1() - sprite.getU0());
            local[i][1] = (uv[i][1] - sprite.getV0()) / (sprite.getV1() - sprite.getV0());
        }
        String name = sprite.contents().name().toString();
        String decoded = capturedSprite(sprite);
        // A main-atlas sprite may be generated by a mod's runtime resource pack.
        // Preserve its semantic name; the replay can use these native pixels
        // when no physical PNG exists in the supplied jars.
        if (!capturePixels) spriteAliases.put(name, decoded);
        appendRow(sb, capturePixels ? decoded : name, shade, tint, pos, local, rgb, packedLight, material,
                gradientPacked);
        return true;
    }

    /** Persist the decoded pixels, including generated atlas sources, without guessing a jar path. */
    private static String capturedSprite(TextureAtlasSprite sprite) {
        String existing = capturedSpriteNames.get(sprite);
        if (existing != null) {
            return existing;
        }
        try {
            var contents = sprite.contents();
            byte[] png = contents.getOriginalImage().asByteArray();
            JsonObject metadata = new JsonObject();
            contents.metadata().getSection(AnimationMetadataSection.SERIALIZER).ifPresent(animation -> {
                JsonObject a = new JsonObject();
                a.addProperty("width", contents.width());
                a.addProperty("height", contents.height());
                a.addProperty("frametime", animation.getDefaultFrameTime());
                a.addProperty("interpolate", animation.isInterpolatedFrames());
                JsonArray frames = new JsonArray();
                animation.forEachFrame((index, time) -> {
                    JsonObject frame = new JsonObject();
                    frame.addProperty("index", index);
                    frame.addProperty("time", time);
                    frames.add(frame);
                });
                if (!frames.isEmpty()) {
                    a.add("frames", frames);
                }
                metadata.add("animation", a);
            });
            String meta = metadata.toString();
            String hash = sha(Base64.getEncoder().encodeToString(png) + meta);
            Files.createDirectories(capturedTextures);
            Files.write(capturedTextures.resolve(hash + ".png"), png);
            if (!metadata.isEmpty()) {
                Files.writeString(capturedTextures.resolve(hash + ".png.mcmeta"), meta, StandardCharsets.UTF_8);
            }
            String name = "~" + hash;
            capturedSpriteNames.put(sprite, name);
            return name;
        } catch (Exception failure) {
            throw new IllegalStateException("Cannot capture atlas sprite " + sprite.contents().name(), failure);
        }
    }

    /**
     * 14-dg: read a runtime-registered texture back from the GL — the font
     * glyph atlases exist ONLY on the GPU (FontTexture uploads each glyph via
     * SheetGlyphInfo and keeps no NativeImage), so no object graph can reach
     * their pixels. The readback lands as a captured png under the ~hash name
     * (the capturedSprite convention the pack already hosts). An intensity
     * (single-channel) atlas carries the glyph COVERAGE in red: it ships as a
     * white RGBA texture with the coverage in alpha, so the replay's shader
     * (texture x vertexColor) reproduces the font shader's coverage alpha —
     * the nixie text renders the per-character color the renderer recorded.
     * Colored atlases pass through unchanged. Null (the honest drop, counted
     * foreign) when the readback fails for any reason.
     */
    private static String capturedTexture(AbstractTexture texture) {
        String existing = capturedTextureNames.get(texture);
        if (existing != null) {
            return existing;
        }
        if (texture == MissingTextureAtlasSprite.getTexture()) {
            return null;
        }
        try {
            boolean colored = coloredTexture(texture);
            texture.bind();
            int width = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH);
            int height = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
            if (width <= 0 || height <= 0 || width > 4096 || height > 4096) {
                throw new IllegalStateException("bad texture size " + width + "x" + height);
            }
            java.nio.ByteBuffer pixels = java.nio.ByteBuffer.allocateDirect(
                    width * height * (colored ? 4 : 1)).order(java.nio.ByteOrder.nativeOrder());
            GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0,
                    colored ? GL11.GL_RGBA : GL11.GL_RED, GL11.GL_UNSIGNED_BYTE, pixels);
            pixels.rewind();
            NativeImage image = new NativeImage(width, height, false);
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    if (colored) {
                        int r = pixels.get() & 255;
                        int g = pixels.get() & 255;
                        int b = pixels.get() & 255;
                        int a = pixels.get() & 255;
                        image.setPixelRGBA(x, y, FastColor.ABGR32.color(a, b, g, r));
                    } else {
                        int coverage = pixels.get() & 255;
                        image.setPixelRGBA(x, y, FastColor.ABGR32.color(coverage, 255, 255, 255));
                    }
                }
            }
            // 14-ds forensics: one line per captured runtime texture — the
            // channel decision, the texture's real class and its mean RGBA,
            // so a white-mask regression names itself in the seed log
            // (the globe's mask read [255,255,255,106] with 0 non-white px).
            long rs = 0, gs = 0, bs = 0, as = 0, n = (long) width * height;
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    int p = image.getPixelRGBA(x, y);
                    rs += FastColor.ABGR32.red(p);
                    gs += FastColor.ABGR32.green(p);
                    bs += FastColor.ABGR32.blue(p);
                    as += FastColor.ABGR32.alpha(p);
                }
            }
            LOGGER.info("[cimscene] 14-ds runtime texture {}x{} class={} colored={} meanRGBA=[{},{},{},{}]",
                    width, height, texture.getClass().getName(), colored,
                    n == 0 ? -1 : rs / n, n == 0 ? -1 : gs / n,
                    n == 0 ? -1 : bs / n, n == 0 ? -1 : as / n);
            byte[] png = image.asByteArray();
            image.close();
            String hash = sha(Base64.getEncoder().encodeToString(png));
            Files.createDirectories(capturedTextures);
            Files.write(capturedTextures.resolve(hash + ".png"), png);
            String name = "~" + hash;
            capturedTextureNames.put(texture, name);
            LOGGER.info("[cimscene] captured runtime texture {}x{} colored={} -> {}",
                    width, height, colored, name);
            return name;
        } catch (Throwable t) {
            LOGGER.info("[cimscene] texture capture failed {}: {}", texture, t.toString());
            return null;
        }
    }

    /**
     * 14-ds: the readback channel — a WHITE COVERAGE MASK (RED channel)
     * only for the glyph atlases (the {@code colored} marker, false on
     * fonts), FULL RGBA for every other runtime texture. The old
     * default-false painted every marker-less runtime texture white:
     * the supplementaries globe's DynamicTexture map captured as
     * mean RGBA [255,255,255,106] and its 75 cells measured 18.45M ae
     * (41% of the whole red mass) while every other capture stage was
     * correct. The law lives in CaptureTexture (headless-testable).
     */
    private static boolean coloredTexture(AbstractTexture texture) {
        return !CaptureTexture.isCoverageMaskReadback(texture);
    }

    /** One quad row; {@code uv} is 0..1 across the named sprite or texture. */
    private static void appendRow(StringBuilder sb, String sprite, boolean shade, int tint,
                                  float[][] pos, float[][] uv, float[][] rgb) {
        appendRow(sb, sprite, shade, tint, pos, uv, rgb, -1);
    }

    private static void appendRow(StringBuilder sb, String sprite, boolean shade, int tint,
                                  float[][] pos, float[][] uv, float[][] rgb, int packedLight) {
        appendRow(sb, sprite, shade, tint, pos, uv, rgb, packedLight, null);
    }

    private static void appendRow(StringBuilder sb, String sprite, boolean shade, int tint,
                                  float[][] pos, float[][] uv, float[][] rgb, int packedLight,
                                  String material) {
        appendRow(sb, sprite, shade, tint, pos, uv, rgb, packedLight, material, null);
    }

    /**
     * One quad row with the 14-dv material tag: {@code material} != null writes
     * the named-chunk-shape column BEFORE the optional light tail (the native
     * 40/42 layout — the pack reader reads the material at c[39] and the light
     * pair at the last two columns on every shape). The tag rides AT EMIT TIME
     * — the streaming contract keeps every row landing in its stream in order.
     * 15-e61 THE PER-VERTEX LIGHT TAIL: {@code gradientPacked} != null appends
     * vertices 1..3's merged (block, sky) pairs after vertex 0's pair (the
     * 47/48 shapes) — the WITHIN-quad gradient the flat tail could not carry.
     */
    private static void appendRow(StringBuilder sb, String sprite, boolean shade, int tint,
                                  float[][] pos, float[][] uv, float[][] rgb, int packedLight,
                                  String material, int[] gradientPacked) {
        sb.append(sprite).append('\t').append(shade ? 1 : 0).append('\t').append(tint);
        for (int i = 0; i < 4; i++) {
            sb.append(String.format(Locale.ROOT, "\t%.4f\t%.4f\t%.4f\t%.4f\t%.4f",
                    pos[i][0] * 16, pos[i][1] * 16, pos[i][2] * 16, uv[i][0] * 16, uv[i][1] * 16));
        }
        for (int i = 0; i < 4; i++) {
            sb.append(String.format(Locale.ROOT, "\t%.3f\t%.3f\t%.3f", rgb[i][0], rgb[i][1], rgb[i][2]));
        }
        if (rgb[0].length >= 4) {
            for (int i = 0; i < 4; i++) {
                sb.append(String.format(Locale.ROOT, "\t%.6f", rgb[i][3]));
            }
        }
        if (material != null) {
            sb.append('\t').append(material);
        }
        if (packedLight >= 0) {
            // 14-cy: the captured scene light — block and sky nibbles of the
            // renderer's packed light (the LevelRenderer getLightColor layout:
            // block = bits 4-7, sky = bits 20-23). Absent (-1) = the legacy
            // row shape; every consumer treats the tail as optional.
            sb.append('\t').append((packedLight >> 4) & 15).append('\t').append((packedLight >> 20) & 15);
            if (gradientPacked != null) {
                // 15-e61: vertices 1..3's merged pairs ride after vertex 0's
                // pair — the 47/48 shapes; the flat quads keep the 41/42
                // bytes byte-identical (the tail stays optional everywhere).
                for (int i = 1; i < 4; i++) {
                    int p = gradientPacked[i];
                    sb.append('\t').append((p >> 4) & 15).append('\t').append((p >> 20) & 15);
                }
            }
        }
        sb.append('\n');
    }

    /**
     * Every item of every item page through the real ItemRenderer. Item colours,
     * layered models and whatever a custom renderer draws all arrive here.
     * Geometry on a texture outside the block atlas (entity model parts) is
     * recorded against that texture with whole-texture UVs: the pack hosts any
     * readable PNG. Its UVs mean nothing in block-atlas space — looked up there
     * they land on unrelated sprites (measured: mekanism:flamethrower came out
     * wearing ae2 monitors and a shulker box).
     */
    private static void dumpItems(Path scenes, Path out, List<TextureAtlasSprite> sprites) throws Exception {
        List<Path> manifests;
        try (Stream<Path> s = Files.list(scenes)) {
            manifests = s.filter(p -> p.getFileName().toString().matches("gallery-item-.+-p\\d+\\.tsv")).sorted().toList();
        }
        StringBuilder rows = new StringBuilder();
        int items = 0;
        int empty = 0;
        int failed = 0;
        long foreign = 0;
        for (Path mf : manifests) {
            for (String line : Files.readAllLines(mf, StandardCharsets.UTF_8)) {
                String[] c = line.split("\t");
                if (c.length < 5 || !c[0].equals("cell") || c[1].equals("x")) {
                    continue;
                }
                items++;
                try {
                    ResourceLocation id = ResourceLocation.parse(c[4]);
                    ItemCapture capture = new ItemCapture(sprites, 0.5f);
                    Minecraft.getInstance().getItemRenderer().renderStatic(
                            new ItemStack(BuiltInRegistries.ITEM.get(id)), ItemDisplayContext.NONE,
                            LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, new PoseStack(), capture, null, 0);
                    capture.flush();
                    foreign += capture.foreign;
                    if (capture.out.length() == 0) {
                        empty++;
                        continue;
                    }
                    String mesh = capture.out.toString();
                    String hash = sha(mesh);
                    Path file = out.resolve(hash + ".tsv");
                    if (!Files.exists(file)) {
                        Files.writeString(file, mesh, StandardCharsets.UTF_8);
                    }
                    rows.append(c[4]).append('\t').append(hash).append('\n');
                } catch (Throwable t) {
                    failed++;
                    LOGGER.info("[cimscene] quad dump item skip {}: {}", c[4], t.toString());
                }
            }
        }
        Files.writeString(out.resolve("items.tsv"), rows.toString(), StandardCharsets.UTF_8);
        LOGGER.info("[cimscene] quad dump items={} empty={} failed={} foreign_quads={}", items, empty, failed, foreign);
    }

    private static final class Discard implements VertexConsumer {
        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            return this;
        }
    }

    /** Independent buffers retain their own material and partially recorded quad. */
    private static final class ItemCapture implements MultiBufferSource {
        final StringBuilder out = new StringBuilder();
        final List<TextureAtlasSprite> sprites;
        final Vec3 origin;
        final boolean blockEntity;
        long foreign;
        private final Map<Object, RecordingBuffer> buffers = new java.util.LinkedHashMap<>();
        private final VertexConsumer discard = new Discard();
        ItemCapture(List<TextureAtlasSprite> sprites, float origin) {
            this(sprites, origin, false);
        }

        ItemCapture(List<TextureAtlasSprite> sprites, float origin, boolean blockEntity) {
            this(sprites, new Vec3(origin, origin, origin), blockEntity);
        }

        ItemCapture(List<TextureAtlasSprite> sprites, Vec3 origin) {
            this(sprites, origin, false);
        }

        ItemCapture(List<TextureAtlasSprite> sprites, Vec3 origin, boolean blockEntity) {
            this.sprites = sprites;
            this.origin = origin;
            this.blockEntity = blockEntity;
        }

        @Override
        public VertexConsumer getBuffer(RenderType type) {
            // Standard chunk materials consume already-lit vertex RGB;
            // their native shaders do not call minecraft_mix_light.
            boolean shaderDiffuse = type != RenderType.solid() && type != RenderType.cutout()
                    && type != RenderType.cutoutMipped() && type != RenderType.translucent();
            String material = null;
            if (blockEntity) {
                if (type == RenderType.solid()) material = "solid";
                else if (type == RenderType.cutout() || type == RenderType.cutoutMipped()) material = "cutout";
                else if (type == RenderType.translucent()) material = "translucent";
            }
            String state = type.toString();
            return bufferFor(type, state, shaderDiffuse, material != null ? material : entityMaterial(state));
        }

        private VertexConsumer bufferFor(Object key, String state, boolean shaderDiffuse) {
            return bufferFor(key, state, shaderDiffuse, entityMaterial(state));
        }

        private VertexConsumer bufferFor(Object key, String state, boolean shaderDiffuse, String material) {
            if (state.contains("glint")) {
                return discard;
            }
            return buffers.computeIfAbsent(key, ignored -> new RecordingBuffer(state, shaderDiffuse, material));
        }

        void flush() {
            for (RecordingBuffer buffer : buffers.values()) {
                buffer.flush();
            }
        }

        /** The replay material for the entity layers the pack can name; null = legacy encoding.
         *  14-dv: minecraft:entity_translucent_cull / minecraft:entity_translucent name the
         *  translucent layer — the 40/42 material shapes the pack reader already honors (the
         *  14-dr law's own reading: an explicit captured material proves the alpha semantics).
         *  The measured class: the supplementaries hourglass sand (renderSand draws through
         *  ModMaterials buffer(RenderType::entityTranslucentCull)) rode the legacy encoding,
         *  the replay defaulted it on the BLOCK channel and never read the per-vertex alpha
         *  — the ghost-glass fidelity red. Text/glyph buffers, custom mod layers and the
         *  liquid probe's fake state keep the legacy encoding byte-for-byte. */
        static String entityMaterial(String state) {
            // Native 1.21.1 CompositeRenderType includes its pipeline state.
            String name = state;
            if (state.startsWith("RenderType[")) {
                int end = state.indexOf(':', 11);
                if (end < 0 || !state.startsWith("CompositeState[", end + 1)) return null;
                name = state.substring(11, end);
            } else if (state.startsWith("minecraft:")) {
                name = state.substring(10); // retained fixture/legacy spelling
            } else {
                return null; // unknown/custom render-state grammar
            }
            if ("entity_translucent_cull".equals(name) || "entity_translucent".equals(name)) {
                return "translucent";
            }
            return null;
        }

        /** 14-dn: the RenderType stream a BER asked for (one string per
         *  RecordingBuffer, in request order) — the text-quads diagnostic's
         *  payload for the where-do-text-quads-go question. */
        java.util.List<String> bufferStates() {
            java.util.List<String> out = new java.util.ArrayList<>();
            for (RecordingBuffer buffer : buffers.values()) {
                out.add(buffer.state);
            }
            return out;
        }

        private final class RecordingBuffer implements VertexConsumer {
            final List<TextureAtlasSprite> boundSprites;
            final boolean captureAtlasPixels;
            final String texture;
            final boolean rawShade;
            /** The RenderType's toString (14-dn: the text-quads diagnostic names
             *  every buffer the BER asked for, so the where-do-text-quads-go
             *  question is answered per page in the boot log). */
            final String state;
            /** 14-dv: the buffer's replay material, tagged AT EMIT TIME (the
             *  streaming contract: rows land in {@code out} as they are
             *  emitted — the CaptureBufferTest pins a putBulkData after a
             *  flush landing in the same stream; a per-buffer re-merge would
             *  lose it and reorder interleaved batches). */
            final String material;
            final float[][] pos = new float[4][3];
            final float[][] uv = new float[4][2];
            final float[][] rgb = new float[4][4];
            int n = -1;
            int packedLight = -1;

            RecordingBuffer(String state, boolean shaderDiffuse, String material) {
                this.state = state;
                this.material = material;
                rawShade = shaderDiffuse;
                String direct = CaptureTexture.fromRenderState(state);
                List<TextureAtlasSprite> atlasSprites = sprites;
                boolean customAtlas = false;
                String resource = CaptureTexture.resourceFromRenderState(state);
                if (resource != null && !resource.equals(InventoryMenu.BLOCK_ATLAS.toString())) {
                    var bound = Minecraft.getInstance().getTextureManager()
                            .getTexture(ResourceLocation.parse(resource), null);
                    if (bound instanceof TextureAtlas atlas) {
                        direct = null;
                        atlasSprites = new ArrayList<>(atlas.getTextures().values());
                        customAtlas = true;
                    }
                } else if (direct == null) {
                    // 14-dg: the text render types name their glyph atlas WITHOUT a
                    // .png suffix (FontSet.stitch registers minecraft:<font>/<n>),
                    // the TEXTURE regex misses it, and the incremental glyph quads
                    // dropped at the sprite search (the nixie text-gap class). The
                    // atlas exists only on the GPU — read it back once to a ~png.
                    String loc = CaptureTexture.optionalLocation(state);
                    if (loc != null && !loc.endsWith(".png")) {
                        var bound = Minecraft.getInstance().getTextureManager()
                                .getTexture(ResourceLocation.parse(loc), null);
                        if (bound instanceof TextureAtlas atlas) {
                            direct = null;
                            atlasSprites = new ArrayList<>(atlas.getTextures().values());
                            customAtlas = true;
                        } else {
                            direct = capturedTexture(bound);
                        }
                    }
                }
                texture = direct;
                boundSprites = atlasSprites;
                captureAtlasPixels = customAtlas;
            }

            @Override
            public void putBulkData(PoseStack.Pose pose, BakedQuad q, float[] brightness, float r, float g, float b,
                                    float a, int[] light, int overlay, boolean readAlpha) {
                int[] v = q.getVertices();
                // Match native applyBakedLighting's unsigned channel maxima.
                // The quad format carries one pair, as for static block capture.
                int quadLight = -1;
                if (light != null && light.length > 0) {
                    quadLight = mergePackedLight(light[0], v[6]);
                }
                float[][] p = new float[4][3];
                float[][] t = new float[4][2];
                float[][] c = new float[4][4];
                Vector3f at = new Vector3f();
                for (int i = 0; i < 4; i++) {
                    int o = i * STRIDE;
                    pose.pose().transformPosition(Float.intBitsToFloat(v[o]), Float.intBitsToFloat(v[o + 1]),
                            Float.intBitsToFloat(v[o + 2]), at);
                    p[i][0] = at.x + (float) origin.x;
                    p[i][1] = at.y + (float) origin.y;
                    p[i][2] = at.z + (float) origin.z;
                    t[i][0] = Float.intBitsToFloat(v[o + UV]);
                    t[i][1] = Float.intBitsToFloat(v[o + UV + 1]);
                    bakedColor(c[i], v[o + 3], brightness[i], r, g, b, a, readAlpha);
                }
                if (texture != null) {
                    appendRow(out, texture, rawShade && q.isShade(), q.getTintIndex(), p, t, c,
                            texture.startsWith("~") ? LightTexture.FULL_BRIGHT : quadLight, material);
                } else {
                    if (!writeQuad(out, captureAtlasPixels ? null : q.getSprite(), boundSprites,
                            rawShade && q.isShade(), q.getTintIndex(), p, t, c, captureAtlasPixels, quadLight,
                            material)) {
                        foreign++;
                    }
                }
            }

            @Override
            public VertexConsumer addVertex(float x, float y, float z) {
                flush();
                n++;
                if (n == 0) packedLight = -1;
                pos[n][0] = x + (float) origin.x;
                pos[n][1] = y + (float) origin.y;
                pos[n][2] = z + (float) origin.z;
                rgb[n][0] = 1;
                rgb[n][1] = 1;
                rgb[n][2] = 1;
                rgb[n][3] = 1;
                return this;
            }

            /** Vertices only complete a quad on the next one, so the last needs a push. */
            void flush() {
                if (n == 3) {
                    if (texture != null) {
                        // 14-dg: the readback textures (the font glyph atlases —
                        // the ~ names) serve ONLY the text render types, and the
                        // font shader ignores the lightmap (flat color x coverage).
                        // The (15,15) tail routes the rows into the pack's
                        // fullbright companion group — the replay pins them
                        // Brightness(15,15) and the text renders flat-bright like
                        // the truth, at the per-character color the renderer set.
                        appendRow(out, texture, rawShade, -1, pos, uv, rgb,
                                texture.startsWith("~") ? LightTexture.FULL_BRIGHT : packedLight, material);
                    } else if (!writeQuad(out, null, boundSprites, rawShade, -1, pos, uv, rgb,
                            captureAtlasPixels, packedLight, material)) {
                        foreign++;
                    }
                    n = -1;
                }
            }

            @Override
            public VertexConsumer setColor(int r, int g, int b, int a) {
                if (n >= 0) {
                    rgb[n][0] = r / 255f;
                    rgb[n][1] = g / 255f;
                    rgb[n][2] = b / 255f;
                    rgb[n][3] = a / 255f;
                }
                return this;
            }

            @Override
            public VertexConsumer setUv(float u, float v) {
                if (n >= 0) {
                    uv[n][0] = u;
                    uv[n][1] = v;
                }
                return this;
            }

            @Override
            public VertexConsumer setUv1(int u, int v) {
                return this;
            }

            @Override
            public VertexConsumer setUv2(int u, int v) {
                if (n == 0) packedLight = (u & 0xffff) | ((v & 0xffff) << 16);
                return this;
            }

            @Override
            public VertexConsumer setNormal(float x, float y, float z) {
                return this;
            }
        }
    }

    private static boolean contains(TextureAtlasSprite s, float u, float v) {
        return u >= s.getU0() && u <= s.getU1() && v >= s.getV0() && v <= s.getV1();
    }

    /** 14-ea1: the fake whole-atlas sprite shape (the moonlight DummySprite
     *  contract: u0=v0=0, u1=v1=1 — a "window" equal to the entire atlas).
     *  A sprite this size owns no pixels; its quads carry atlas coordinates. */
    private static boolean coversWholeAtlas(TextureAtlasSprite s) {
        return (s.getU1() - s.getU0()) >= 0.999f && (s.getV1() - s.getV0()) >= 0.999f;
    }

    private static String sha(String s) throws Exception {
        byte[] d = MessageDigest.getInstance("SHA-1").digest(s.getBytes(StandardCharsets.UTF_8));
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < 8; i++) {
            out.append(String.format("%02x", d[i]));
        }
        return out.toString();
    }

    /** A page's wall on its floor; the truth world holds nothing else near it. */
    private static final class Page implements BlockAndTintGetter {
        final Map<BlockPos, BlockState> cells = new HashMap<>();
        final Map<BlockPos, String> beTags = new HashMap<>();
        boolean requireSnapshot;
        CaptureLightData light;
        final Map<BlockPos, BlockEntity> blockEntities = new HashMap<>();

        @Override
        public BlockState getBlockState(BlockPos pos) {
            BlockState s = cells.get(pos);
            if (s != null) {
                return s;
            }
            return pos.getY() == FLOOR_Y ? Blocks.SMOOTH_STONE.defaultBlockState() : Blocks.AIR.defaultBlockState();
        }

        @Override
        public FluidState getFluidState(BlockPos pos) {
            return getBlockState(pos).getFluidState();
        }

        @Override
        public BlockEntity getBlockEntity(BlockPos pos) {
            BlockEntity cached = blockEntities.get(pos);
            if (cached != null) {
                return cached;
            }
            Minecraft mc = Minecraft.getInstance();
            BlockState state = cells.get(pos);
            // 14-e278 THE REAL-BE LAW (the joined capture): the truth client's
            // BERs render the JOINED LEVEL's own synced block entities — the
            // dump must host THOSE, not a fabricated default. The measured
            // disease: every EntityBlock cell without a .benbt row got a
            // fresh default BE whose type-default output rode the dumped mesh
            // (the crystal_display east cells rendered the default crystal
            // where the truth renders the power-driven state — one-sided mass
            // 0.28-0.66, the supp-display lane). Pull the real BE first; the
            // fresh-BE fallback (+ the .benbt restore below) stays for the
            // cells the client has not synced.
            if (mc.level != null) {
                BlockEntity real = mc.level.getBlockEntity(pos);
                if (real != null && !real.isRemoved()) {
                    blockEntities.put(pos.immutable(), real);
                    return real;
                }
            }
            // Keep worldless static capture's original fallback. Joined
            // capture supplies real BEs to model.getModelData as well as BERs.
            if (mc.level == null || state == null || !(state.getBlock() instanceof EntityBlock block)) {
                return null;
            }
            BlockEntity be = block.newBlockEntity(pos, state);
            if (be == null) {
                return null;
            }
            be.setLevel(mc.level);
            blockEntities.put(pos.immutable(), be);
            String b64 = beTags.get(pos);
            if (b64 != null) {
                try {
                    CaptureBlockEntityData.restore(NbtIo.readCompressed(
                            new ByteArrayInputStream(Base64.getDecoder().decode(b64)),
                            NbtAccounter.unlimitedHeap()),
                            tag -> be.loadWithComponents(tag, mc.level.registryAccess()),
                            tag -> be.handleUpdateTag(tag, mc.level.registryAccess()));
                } catch (Throwable bad) {
                    if (requireSnapshot) throw new IllegalStateException("native tank snapshot could not load", bad);
                    LOGGER.info("[cimscene] quad dump be nbt load skip {}: {}",
                            state.getBlock(), bad.toString());
                }
            }
            return be;
        }

        @Override
        public ModelData getModelData(BlockPos pos) {
            // ModelDataManager snapshots the actual BE's data for SectionCompiler.
            // Use the restored scene BE here rather than the joined client's
            // unrelated last-page snapshot. Null data is a native contract error.
            BlockEntity be = getBlockEntity(pos);
            if (be == null || be.isRemoved()) return ModelData.EMPTY;
            ModelData data = be.getModelData();
            if (data == null) throw new NullPointerException("Null scene ModelData at " + pos);
            return data;
        }

        @Override
        public float getShade(Direction side, boolean shade) {
            return Minecraft.getInstance().level.getShade(side, shade);
        }

        @Override
        public float getShade(float normalX, float normalY, float normalZ, boolean shade) {
            // NeoForge's lighter supports non-axis normals; the real level
            // applies its dimension's shading rather than nearest-face rounding.
            return Minecraft.getInstance().level.getShade(normalX, normalY, normalZ, shade);
        }

        @Override
        public LevelLightEngine getLightEngine() {
            return null;
        }

        // The live world holds the last walked page when the dump runs.
        // Native AO and BER lighting must read this page's settled snapshot.
        // Older captures without a sidecar retain their explicit legacy path.
        @Override
        public int getBrightness(LightLayer layer, BlockPos pos) {
            if (light != null) return light.brightness(layer, pos);
            Minecraft mc = Minecraft.getInstance();
            return mc.level != null ? mc.level.getBrightness(layer, pos) : 15;
        }

        @Override
        public int getRawBrightness(BlockPos pos, int darkening) {
            if (light != null) return light.rawBrightness(pos, darkening);
            Minecraft mc = Minecraft.getInstance();
            return mc.level != null ? mc.level.getRawBrightness(pos, darkening) : 15;
        }

        @Override
        public int getBlockTint(BlockPos pos, ColorResolver resolver) {
            // the gallery world is flat plains: temperature 0.8, downfall 0.4
            if (resolver == BiomeColors.GRASS_COLOR_RESOLVER) {
                return GrassColor.get(0.8, 0.4);
            }
            if (resolver == BiomeColors.FOLIAGE_COLOR_RESOLVER) {
                return FoliageColor.get(0.8, 0.4);
            }
            return resolver == BiomeColors.WATER_COLOR_RESOLVER ? 0x3F76E4 : -1;
        }

        @Override
        public int getHeight() {
            return 384;
        }

        @Override
        public int getMinBuildHeight() {
            return -64;
        }
    }
}
