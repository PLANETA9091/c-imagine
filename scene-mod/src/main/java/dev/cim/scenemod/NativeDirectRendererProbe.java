package dev.cim.scenemod;

import com.google.gson.Gson;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.entity.BlockEntity;
import java.lang.reflect.*;
import java.nio.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;

/** Optional original direct renderer geometry observer. Keep the actual native
 * BufferBuilder and vertex format: no TSV rounding, discarded normal fields,
 * assumed source triangles, or reconstructed colors. Original instancers are
 * captured independently. Unsupported material/topology is explicit. */
final class NativeDirectRendererProbe {
    private static final String OUTPUT=System.getProperty("cim.nativeDirectRendererProof");
    private static final Gson JSON=new Gson();
    private static int frame,receipts;
    private static List<BlockPos> targets;
    private static boolean failed, registryWritten;
    private static final Set<String> seenContexts=new HashSet<>();
    private static final Set<Integer> recomputedBlockLights=new HashSet<>();
    private static final boolean UNIQUE_CONTEXT=Boolean.getBoolean("cim.nativeDirectUniqueContextOnly");
    private static final int MAX_RECEIPTS=Math.max(1,Math.min(8192,Integer.getInteger("cim.nativeDirectMaxReceipts",384)));
    // A census records declared states, never claims real placement or visual parity.
    private static void writeBlockRegistry(Path out)throws Exception{
        String raw=System.getProperty("cim.nativeDirectRegistryNamespaces","");
        if(raw.isBlank()||registryWritten)return;
        Set<String> namespaces=new HashSet<>(Arrays.asList(raw.split(",")));
        Path census=out.resolveSibling("native-block-registry.jsonl");
        try(var writer=Files.newBufferedWriter(census)){
            for(var block:BuiltInRegistries.BLOCK){
                var id=BuiltInRegistries.BLOCK.getKey(block);
                if(!namespaces.contains("*")&&!namespaces.contains(id.getNamespace()))continue;
                var states=new ArrayList<String>();
                for(var state:block.getStateDefinition().getPossibleStates())states.add(net.minecraft.commands.arguments.blocks.BlockStateParser.serialize(state));
                Collections.sort(states);
                var row=new LinkedHashMap<String,Object>();
                row.put("block",id.toString());row.put("defaultState",net.minecraft.commands.arguments.blocks.BlockStateParser.serialize(block.defaultBlockState()));
                row.put("states",states);row.put("declaredStates",states.size());row.put("actualSourceRendered",false);
                writer.write(JSON.toJson(row));writer.newLine();
            }
        }
        registryWritten=true;
    }
    private static List<Double> box(net.minecraft.world.phys.AABB b){return List.of(b.minX,b.minY,b.minZ,b.maxX,b.maxY,b.maxZ);}
    private static Map<String,Object> context(Minecraft mc,BlockPos pos){
        var level=mc.level;var state=level.getBlockState(pos);
        var neighbors=new LinkedHashMap<String,String>();
        for(var direction:net.minecraft.core.Direction.values())neighbors.put(direction.getName(),net.minecraft.commands.arguments.blocks.BlockStateParser.serialize(level.getBlockState(pos.relative(direction))));
        var row=new LinkedHashMap<String,Object>();
        row.put("neighbors",neighbors);
        row.put("biome",level.getBiome(pos).unwrapKey().map(k->k.location().toString()).orElse("unregistered"));
        row.put("packedCenterLight",LevelRenderer.getLightColor(level,pos));
        row.put("skyLight",level.getBrightness(net.minecraft.world.level.LightLayer.SKY,pos));
        row.put("blockLight",level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK,pos));
        row.put("renderShape",state.getRenderShape().toString());
        try{
            row.put("collision",state.getCollisionShape(level,pos).toAabbs().stream().map(NativeDirectRendererProbe::box).toList());
            row.put("selection",state.getShape(level,pos,net.minecraft.world.phys.shapes.CollisionContext.empty()).toAabbs().stream().map(NativeDirectRendererProbe::box).toList());
        }catch(Exception|LinkageError gap){row.put("shapeGap",gap.toString());}
        return row;
    }
    private NativeDirectRendererProbe(){}
    static void frame(Minecraft mc,net.minecraft.client.DeltaTracker delta){
        if(OUTPUT==null||failed||mc.level==null||mc.screen!=null||++frame%12!=0||receipts>=MAX_RECEIPTS)return;
        NativeWorldParticleProbe.frame(mc);
        try{
            if(targets==null){var p=new ArrayList<BlockPos>();for(var input:System.getProperty("cim.nativeWorldEntityPositions","").split(";")){var xyz=input.split(",");if(xyz.length!=3)throw new IllegalArgumentException("native direct fixture positions");p.add(new BlockPos(Integer.parseInt(xyz[0]),Integer.parseInt(xyz[1]),Integer.parseInt(xyz[2])));}if(p.isEmpty()||p.size()>32)throw new IllegalArgumentException("bounded direct positions");targets=List.copyOf(p);}
            Path out=Path.of(OUTPUT).toAbsolutePath();Files.createDirectories(out.getParent());Path blobs=out.getParent().resolve("instance-blobs");
            writeBlockRegistry(out);
            Map<String,Object> lightmap=null; Map<String,Object> lightColumns=null;
            if(Boolean.getBoolean("cim.nativeDirectLightmapProof")){
                try{lightmap=captureLightmap(mc,delta,out.getParent());}
                catch(Exception|LinkageError gap){lightmap=Map.of("lightmapGap",gap.toString());}
            }
            if(Boolean.getBoolean("cim.nativeDirectSectionLightProof")){
                try{lightColumns=captureLightColumns(mc,targets.getFirst(),out.getParent());}
                catch(Exception|LinkageError gap){lightColumns=Map.of("lightColumnGap",gap.toString());}
            }
            for(var pos:targets){
                // The native base-model route is independent of block entities.
                // A regular mod block uses the same original renderer, model
                // data, source world neighbors, material layer and light.
                if(!mc.level.hasChunkAt(pos))continue;
                var state=mc.level.getBlockState(pos);if(state.isAir())continue;
                var entity=mc.level.getBlockEntity(pos);var renderer=entity==null?null:mc.getBlockEntityRenderDispatcher().getRenderer(entity);
                boolean base=Boolean.getBoolean("cim.nativeDirectBaseModels");if(renderer==null&&!base)continue;
                if(receipts>=MAX_RECEIPTS)break;
                var context=context(mc,pos);
                if(Boolean.getBoolean("cim.nativeDirectExactEntityContext")&&entity!=null){
                    // Authoritative client-side native BE data, not a guessed material or
                    // a state-only census key. Retain the exact source native binary tag.
                    // Distinct actual materials with unchanged blockstate and light must
                    // still trigger original model-data rendering independently.
                    var bytes=new java.io.ByteArrayOutputStream();
                    try(var nativeOut=new java.io.DataOutputStream(bytes)){
                        net.minecraft.nbt.NbtIo.write(entity.saveWithFullMetadata(mc.level.registryAccess()),nativeOut);
                    }
                    byte[] tag=bytes.toByteArray();
                    if(tag.length==0||tag.length>262144)throw new IllegalStateException("bounded actual native client BE context");
                    context.put("sourceOriginalEntityNbtSha256",write(out.getParent().resolve("source-entity-context"),tag));
                    context.put("sourceOriginalEntityType",BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(entity.getType()).toString());
                }
                String stateKey=net.minecraft.commands.arguments.blocks.BlockStateParser.serialize(state);
                // Only optional static census de-duplication, never use for
                // animation or arbitrary dynamic renderer fidelity claims.
                String contextKey=pos.toShortString()+"|"+stateKey+"|"+JSON.toJson(context);
                if(UNIQUE_CONTEXT&&seenContexts.contains(contextKey))continue;
                var r=new LinkedHashMap<String,Object>();r.put("frame",frame);r.put("gameTime",mc.level.getGameTime());r.put("partial",delta.getGameTimeDeltaPartialTick(true));r.put("pos",List.of(pos.getX(),pos.getY(),pos.getZ()));
                r.put("sourceEntityType",entity==null?"none":BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(entity.getType()).toString());r.put("sourceBlockId",BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString());r.put("sourceRenderer",renderer==null?"none":renderer.getClass().getName());r.put("sourceBlockState",stateKey);r.put("sourceContext",context);if(lightmap!=null)r.put("sourceLighting",lightmap);if(lightColumns!=null)r.put("sourceWorldLight",lightColumns);
                if(Boolean.getBoolean("cim.nativeDirectRecomputeLight")&&pos.equals(targets.getFirst())
                    &&context.get("blockLight") instanceof Integer brightness&&brightness>0&&recomputedBlockLights.size()<4
                    &&recomputedBlockLights.add(brightness)){
                    try{
                        if(Boolean.getBoolean("cim.nativeDirectStateColumnProof"))r.put("sourceWorldStates",captureStateColumns(mc,pos,out.getParent()));
                        r.put("sourceNativeLightRecompute",NativeSourceLightRecompute.run(mc.level,pos));
                    }
                    catch(Exception|LinkageError gap){r.put("sourceNativeLightRecomputeGap",gap.toString());}
                }
                try{r.put("layers",renderer==null?List.of():capture(mc,entity,renderer,delta.getGameTimeDeltaPartialTick(true),blobs));}
                catch(Exception|LinkageError gap){r.put("layers",List.of());r.put("directGap",gap.toString());}
                if(base){try{r.put("baseLayers",captureBase(mc,pos,blobs));}catch(Exception|LinkageError gap){r.put("baseGap",gap.toString());}}
                Files.writeString(out,JSON.toJson(r)+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);receipts++;if(UNIQUE_CONTEXT)seenContexts.add(contextKey);
            }
        }catch(Exception|LinkageError e){failed=true;org.slf4j.LoggerFactory.getLogger("cimscene").warn("Native direct raw mesh proof stopped",e);}
    }
    /** Observe the actual native 1.21.1 lightmap after its ordinary update.
     * Raw RGBA bytes are source-produced, not a guessed brightness curve.
     * Optional proof only; per-world daylight and block light remain dynamic.
     */
    private static Map<String,Object> captureLightmap(Minecraft mc,net.minecraft.client.DeltaTracker delta,Path parent)throws Exception{
        var light=mc.gameRenderer.lightTexture();
        var image=(com.mojang.blaze3d.platform.NativeImage)field(light,"lightPixels");
        if(image.getWidth()!=16||image.getHeight()!=16)throw new IllegalStateException("unknown native lightmap extent");
        var raw=new byte[16*16*4];int i=0;
        for(int y=0;y<16;y++)for(int x=0;x<16;x++){
            int abgr=image.getPixelRGBA(x,y);
            for(int shift=0;shift<32;shift+=8)raw[i++]=(byte)(abgr>>>shift);
        }
        String id=write(parent.resolve("source-lightmaps"),raw);
        float partial=delta.getGameTimeDeltaPartialTick(true);
        var r=new LinkedHashMap<String,Object>();
        r.put("sourceLightmapSha256",id);r.put("format","RGBA8, x=block light, y=sky light, native image row order");
        r.put("dayTime",mc.level.getDayTime());r.put("skyDarken",mc.level.getSkyDarken(partial));r.put("gamma",mc.options.gamma().get());
        r.put("blockLightRedFlicker",field(light,"blockLightRedFlicker"));r.put("dimension",mc.level.dimension().location().toString());
        r.put("darkenWorld",mc.gameRenderer.getDarkenWorldAmount(partial));
        return r;
    }
    /** Optional exact world-light transport proof. Capture vanilla's own
     * nibble storage, indexed by source light section, not estimated from
     * model material or visible screen pixels. Absent data is distinct
     * from a native all-zero section. This source client proof does not
     * require GPU readback; the authoritative source server can export the
     * same light engine data structure for headless hosting.
     */
    private static Map<String,Object> captureLightColumns(Minecraft mc,BlockPos center,Path parent)throws Exception{
        var level=mc.level;var engine=level.getLightEngine();
        int lo=engine.getMinLightSection(),hi=engine.getMaxLightSection();
        if(hi<=lo||hi-lo>64)throw new IllegalStateException("unknown source light section extent");
        var columns=new ArrayList<Map<String,Object>>();
        int cx=center.getX()>>4,cz=center.getZ()>>4;
        for(int dz=-1;dz<=1;dz++)for(int dx=-1;dx<=1;dx++){
            int x=cx+dx,z=cz+dz;
            var col=new LinkedHashMap<String,Object>();col.put("chunkX",x);col.put("chunkZ",z);
            if(!level.hasChunk(x,z)){col.put("gap","source chunk not loaded");columns.add(col);continue;}
            for(var layer:List.of(net.minecraft.world.level.LightLayer.SKY,net.minecraft.world.level.LightLayer.BLOCK)){
                var listener=engine.getLayerListener(layer);var sections=new ArrayList<Map<String,Object>>();
                for(int y=lo;y<hi;y++){
                    var data=listener.getDataLayerData(net.minecraft.core.SectionPos.of(x,y,z));
                    var section=new LinkedHashMap<String,Object>();section.put("sectionY",y);
                    if(data==null)section.put("state","absent");
                    else if(data.isEmpty())section.put("state","zero");
                    else{
                        byte[] bytes=data.copy().getData();if(bytes.length!=2048)throw new IllegalStateException("unknown nibble layout");
                        section.put("state","bytes");section.put("sha256",write(parent.resolve("source-light-sections"),bytes));
                    }
                    sections.add(section);
                }
                col.put(layer==net.minecraft.world.level.LightLayer.SKY?"sky":"block",sections);
            }
            columns.add(col);
        }
        var result=new LinkedHashMap<String,Object>();result.put("minLightSection",lo);result.put("maxLightSectionExclusive",hi);result.put("dimension",level.dimension().location().toString());result.put("columns",columns);
        byte[] raw=JSON.toJson(result).getBytes(java.nio.charset.StandardCharsets.UTF_8);
        return Map.of("sourceLightColumnsSha256",write(parent.resolve("source-light-columns"),raw),"sourceLightColumnCount",columns.size());
    }
    /** Full original state columns for the headless engine handoff.
     * Each section uses a lossless palette of actual registered states.
     * Includes exact source dimension/height and reports dynamic emission
     * cells explicitly; do not silently reduce them to static properties.
     */
    private static Map<String,Object> captureStateColumns(Minecraft mc,BlockPos center,Path parent)throws Exception{
        var level=mc.level;
        var columns=new ArrayList<Map<String,Object>>();
        int cx=center.getX()>>4,cz=center.getZ()>>4;
        for(int dz=-1;dz<=1;dz++)for(int dx=-1;dx<=1;dx++){
            int x=cx+dx,z=cz+dz;
            var chunk=level.getChunkSource().getChunk(x,z,net.minecraft.world.level.chunk.status.ChunkStatus.FULL,false);
            if(chunk==null)throw new IllegalStateException("source state boundary missing "+x+","+z);
            var sections=new ArrayList<Map<String,Object>>();
            for(int i=0;i<chunk.getSectionsCount();i++){
                var section=chunk.getSection(i);int y=chunk.getSectionYFromSectionIndex(i);
                var palette=new IdentityHashMap<net.minecraft.world.level.block.state.BlockState,Integer>();
                var names=new ArrayList<String>();short[] ids=new short[4096];int cursor=0,dynamic=0;
                for(int ly=0;ly<16;ly++)for(int lz=0;lz<16;lz++)for(int lx=0;lx<16;lx++){
                    var state=section.getBlockState(lx,ly,lz);
                    Integer id=palette.get(state);
                    if(id==null){id=names.size();palette.put(state,id);names.add(net.minecraft.commands.arguments.blocks.BlockStateParser.serialize(state));}
                    ids[cursor++]=(short)(int)id;if(state.hasDynamicLightEmission())dynamic++;
                }
                var bytes=new java.io.ByteArrayOutputStream();try(var data=new java.io.DataOutputStream(bytes)){
                    data.writeInt(0x43494d53);data.writeInt(1);data.writeShort(names.size());for(String name:names)data.writeUTF(name);for(short id:ids)data.writeShort(id);
                }
                sections.add(Map.of("sectionY",y,"sha256",write(parent.resolve("source-state-sections"),bytes.toByteArray()),"paletteSize",names.size(),"dynamicEmissionCells",dynamic));
            }
            columns.add(Map.of("chunkX",x,"chunkZ",z,"sections",sections));
        }
        var result=new LinkedHashMap<String,Object>();result.put("dimension",level.dimension().location().toString());result.put("minY",level.getMinBuildHeight());result.put("height",level.getHeight());result.put("hasSkyLight",level.dimensionType().hasSkyLight());result.put("columns",columns);
        var raw=JSON.toJson(result).getBytes(java.nio.charset.StandardCharsets.UTF_8);
        return Map.of("sourceStateColumnsSha256",write(parent.resolve("source-state-columns"),raw));
    }
    private static Object field(Object o,String field)throws Exception{for(Class<?> c=o.getClass();c!=null;c=c.getSuperclass())try{var f=c.getDeclaredField(field);f.setAccessible(true);return f.get(o);}catch(NoSuchFieldException ignored){}throw new NoSuchFieldException(field);}
    private static String write(Path dir,byte[] bytes)throws Exception{Files.createDirectories(dir);String h=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));Path p=dir.resolve(h+".bin");if(!Files.exists(p))Files.write(p,bytes);else if(!Arrays.equals(Files.readAllBytes(p),bytes))throw new IllegalStateException("native mesh identity collision");return h;}
    private static byte[] copy(ByteBuffer in){var b=in.duplicate();byte[] raw=new byte[b.remaining()];b.get(raw);return raw;}
    private record Slot(ByteBufferBuilder bytes,BufferBuilder vertices){}
    @SuppressWarnings({"rawtypes","unchecked"})
    private static List<Map<String,Object>> capture(Minecraft mc,BlockEntity entity,BlockEntityRenderer renderer,float partial,Path blobs)throws Exception{
        return captureBuffers(blobs,buffers->renderer.render(entity,partial,new PoseStack(),buffers,LevelRenderer.getLightColor(mc.level,entity.getBlockPos()),net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY));
    }
    private static List<Map<String,Object>> captureBase(Minecraft mc,BlockPos pos,Path blobs)throws Exception{
        var world=mc.level;var state=world.getBlockState(pos);if(state.getRenderShape()!=net.minecraft.world.level.block.RenderShape.MODEL)return List.of();
        var dispatcher=mc.getBlockRenderer();var model=dispatcher.getBlockModel(state);var data=model.getModelData(world,pos,state,world.getModelData(pos));
        long seed=state.getSeed(pos);var random=net.minecraft.util.RandomSource.create(seed);
        return captureBuffers(blobs,buffers->{for(var type:model.getRenderTypes(state,random,data)){random.setSeed(seed);dispatcher.renderBatched(state,pos,world,new PoseStack(),buffers.getBuffer(type),true,random,data,type);}});
    }
    private static List<Map<String,Object>> captureBuffers(Path blobs,java.util.function.Consumer<MultiBufferSource> submission)throws Exception{
        var slots=new LinkedHashMap<RenderType,Slot>();MultiBufferSource buffers=type->{var old=slots.get(type);if(old==null){if(slots.size()>=64)throw new IllegalStateException("native direct material cap");var bytes=new ByteBufferBuilder(4096);old=new Slot(bytes,new BufferBuilder(bytes,type.mode(),type.format()));slots.put(type,old);}return old.vertices;};
        var rows=new ArrayList<Map<String,Object>>();try{
            submission.accept(buffers);
            for(var e:slots.entrySet())try(MeshData mesh=e.getValue().vertices.build()){
                if(mesh==null)continue;var type=e.getKey();var draw=mesh.drawState();var format=draw.format();byte[] v=copy(mesh.vertexBuffer());if(v.length!=draw.vertexCount()*format.getVertexSize()||v.length>8*1024*1024)throw new IllegalStateException("native direct vertex extent");String id=write(blobs,v);
                var r=new LinkedHashMap<String,Object>();r.put("vertices",id);r.put("vertexCount",draw.vertexCount());r.put("indexCount",draw.indexCount());r.put("mode",draw.mode().toString());r.put("vertexStride",format.getVertexSize());r.put("indexType",draw.indexType().toString());r.put("nativeRenderType",type.toString());
                var elements=new ArrayList<Map<String,Object>>();for(var vef:format.getElements())elements.add(Map.of("attribute",format.getElementName(vef),"offset",format.getOffset(vef),"usage",vef.usage().toString(),"type",vef.type().toString(),"count",vef.count(),"bytes",vef.byteSize()));r.put("layout",elements);
                byte[] idx=null;ByteBuffer ib=mesh.indexBuffer();if(ib!=null){idx=copy(ib);r.put("actualIndexBytes",write(blobs,idx));}else r.put("indexMode","native implicit sequential "+draw.mode());
                try{
                    Object state=field(type,"state");var mat=new LinkedHashMap<String,Object>();Object shaderState=field(state,"shaderState");Object shaderRef=field(shaderState,"shader");if(shaderRef instanceof Optional<?> sh&&sh.isPresent()&&sh.get() instanceof java.util.function.Supplier<?> supplier&&supplier.get() instanceof ShaderInstance nativeShader){mat.put("originalShaderName",nativeShader.getName());mat.put("originalVertexProgram",nativeShader.getVertexProgram().getName());mat.put("originalFragmentProgram",nativeShader.getFragmentProgram().getName());}for(String k:List.of("shaderState","transparencyState","depthTestState","cullState","lightmapState","overlayState","layeringState","outputState","texturingState","writeMaskState","colorLogicState"))mat.put(k,String.valueOf(field(state,k)));Object texture=field(state,"textureState");Object tex=field(texture,"texture");if(!(tex instanceof Optional<?> opt)||opt.isEmpty())throw new IllegalStateException("native texture state has no single bound texture");String texName=opt.get().toString();mat.put("texture",texName);boolean blur=(Boolean)field(texture,"blur");mat.put("blur",blur);mat.put("mipmap",field(texture,"mipmap"));r.put("material",mat);
                    // Native BLOCK (32 bytes) and NEW_ENTITY (36 bytes) have the same
                    // actual UV0 offset. Verify it; preserve all other fields.
                    if(draw.mode()!=VertexFormat.Mode.QUADS||(format.getVertexSize()!=36&&format.getVertexSize()!=32)||!format.contains(VertexFormatElement.UV0)||format.getOffset(VertexFormatElement.UV0)!=16||draw.vertexCount()%4!=0||ib!=null){r.put("atlasGap","unsupported direct topology or layout; preserve raw bytes");}
                    else{var ix=ByteBuffer.allocate(draw.vertexCount()/4*6*4).order(ByteOrder.nativeOrder());for(int q=0;q<draw.vertexCount()/4;q++)for(int k:new int[]{0,1,2,0,2,3})ix.putInt(q*4+k);idx=ix.array();if(draw.indexCount()!=idx.length/4)throw new IllegalStateException("native implicit count mismatch");r.put("canonicalEquivalentQuadIndices",write(blobs,idx));r.put("atlasBinding",NativeInstancedDrawProbe.atlasBindings(texName,id,v,idx,draw.vertexCount(),draw.indexCount(),format.getVertexSize(),blur,blobs));}
                }catch(Exception|LinkageError gap){r.put("materialOrAtlasGap",gap.toString());}
                rows.add(r);
            }
        }finally{for(var s:slots.values())s.bytes.close();}
        return rows;
    }
}
