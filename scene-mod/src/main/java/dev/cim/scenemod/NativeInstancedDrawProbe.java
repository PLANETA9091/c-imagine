package dev.cim.scenemod;

import com.google.gson.Gson;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import org.lwjgl.system.MemoryUtil;
import java.nio.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.function.Consumer;

/** Optional source-engine observer. No block/mod-name switches: consume the
 * actual registered visual, instancer key, native instance writer and mesh API.
 * Crumbling collection is a native ownership witness, NOT a census of all
 * visual instances. Shader/light/environment decoding and target parity remain
 * separate gates. The observer never inserts/updates/deletes original objects. */
final class NativeInstancedDrawProbe {
    private static final String OUTPUT=System.getProperty("cim.nativeInstancedProof");
    private static final String LIVE=System.getProperty("cim.nativeInstancedLive");
    private static final String SESSION=UUID.randomUUID().toString();
    private static final String P="dev.engine_room.flywheel.";
    private static final Gson JSON=new Gson();
    private static int frames,rows,globalFrames;
    private static boolean failed;
    private static List<BlockPos> targets;
    private static final Map<Object,Long> SOURCE_IDS=new IdentityHashMap<>();
    private static long nextSourceId;
    private static final Map<String,Map<String,Object>> ATLAS_BINDINGS=new HashMap<>();
    private static final Map<Object,Map<String,Object>> SPRITE_RECEIPTS=new IdentityHashMap<>();
    private static final Map<Object,Map<Object,Map<String,Object>>> LIVE_REGISTERED_MESHES=new IdentityHashMap<>();
    private static Object liveMeshPool,liveAtlas;
    private NativeInstancedDrawProbe(){}
    private static Class<?> c(String name)throws Exception{return Class.forName(P+name);}
    private static Object call(String contract,Object target,String method,Class<?>[] args,Object... values)throws Exception{
        return c(contract).getMethod(method,args).invoke(target,values);
    }
    private static Object get(String contract,Object target,String method)throws Exception{return call(contract,target,method,new Class<?>[0]);}
    private static int integer(String contract,Object target,String method)throws Exception{return ((Number)get(contract,target,method)).intValue();}
    private static String hash(byte[] bytes)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));}
    private static String blob(Path dir,byte[] bytes)throws Exception{
        Files.createDirectories(dir);String id=hash(bytes);Path target=dir.resolve(id+".bin");
        if(!Files.exists(target))Files.write(target,bytes);else if(!Arrays.equals(Files.readAllBytes(target),bytes))throw new IllegalStateException("native payload collision");
        return id;
    }
    private static List<BlockPos> positions(){
        var out=new LinkedHashSet<BlockPos>();
        for(String text:System.getProperty("cim.nativeWorldEntityPositions","").split(";")){
            String[] p=text.split(",");if(p.length!=3)throw new IllegalArgumentException("explicit source fixture coordinates required");
            out.add(new BlockPos(Integer.parseInt(p[0]),Integer.parseInt(p[1]),Integer.parseInt(p[2])));
        }
        if(out.isEmpty()||out.size()>32)throw new IllegalArgumentException("bounded probe targets required");return List.copyOf(out);
    }
    private static final Class<?>[] LONG={long.class};
    private static final Class<?>[] INT={int.class};
    private static byte[] readGuarded(ByteBuffer buffer,int bytes){
        // Tail canary: the advertised native mesh/layout extent must contain all writes.
        for(int i=bytes;i<buffer.capacity();i++)if(buffer.get(i)!=(byte)0x5a)throw new IllegalStateException("native writer exceeded declared extent");
        byte[] result=new byte[bytes];buffer.get(0,result);return result;
    }
    private static ByteBuffer allocate(int size){
        if(size<=0||size>8*1024*1024)throw new IllegalArgumentException("bounded native writer allocation");
        ByteBuffer b=MemoryUtil.memCalloc(size+64).order(ByteOrder.nativeOrder());
        for(int i=size;i<b.capacity();i++)b.put(i,(byte)0x5a);return b;
    }
    static Map<String,Object> atlasBindings(String texture,String meshId,byte[] vertices,byte[] indices,int vc,int ic,int stride,boolean blur,Path blobs)throws Exception{
        String key=texture+":"+meshId;var prior=ATLAS_BINDINGS.get(key);if(prior!=null)return prior;
        var out=new LinkedHashMap<String,Object>();out.put("atlasTexture",texture);out.put("mesh",meshId);
        Object nativeTexture=Minecraft.getInstance().getTextureManager().getTexture(net.minecraft.resources.ResourceLocation.parse(texture));
        if(!(nativeTexture instanceof net.minecraft.client.renderer.texture.TextureAtlas atlas)){
            out.put("gap","not a native atlas; direct/dynamic material texture capture required");ATLAS_BINDINGS.put(key,out);return out;
        }
        if((stride!=36&&stride!=32)||vc%4!=0||ic!=vc/4*6){out.put("gap","native index/vertex topology is not the certified quad route");ATLAS_BINDINGS.put(key,out);return out;}
        var vb=ByteBuffer.wrap(vertices).order(ByteOrder.nativeOrder());var ib=ByteBuffer.wrap(indices).order(ByteOrder.nativeOrder());
        var faces=new ArrayList<Map<String,Object>>();int gaps=0;
        var sprites=atlas.getTextures().values();
        for(int q=0;q<vc/4;q++){
            int[] canonical={0,1,2,0,2,3};boolean exact=true;for(int j=0;j<6;j++)if(ib.getInt((q*6+j)*4)!=q*4+canonical[j])exact=false;
            if(!exact){gaps++;faces.add(Map.of("face",q,"gap","native index order not canonical quad"));continue;}
            float[] u=new float[4],v=new float[4];float cu=0,cv=0;
            for(int j=0;j<4;j++){int offset=(q*4+j)*stride;u[j]=vb.getFloat(offset+16);v[j]=vb.getFloat(offset+20);cu+=u[j]*.25f;cv+=v[j]*.25f;}
            net.minecraft.client.renderer.texture.TextureAtlasSprite sprite=null;int matches=0;
            for(var candidate:sprites){if(cu<candidate.getU0()||cu>candidate.getU1()||cv<candidate.getV0()||cv>candidate.getV1())continue;boolean inside=true;for(int j=0;j<4;j++)if(u[j]<candidate.getU0()-1e-7||u[j]>candidate.getU1()+1e-7||v[j]<candidate.getV0()-1e-7||v[j]>candidate.getV1()+1e-7)inside=false;if(inside){sprite=candidate;matches++;}}
            if(matches!=1){
                // A genuinely constant original UV can land exactly on 4 sprite
                // boundaries. Do not select an arbitrary owner. For an original
                // nearest-sampled constant UV, read that exact original GPU atlas
                // texel (zero derivatives => base mip); no scene screenshot.
                boolean constant=true;for(int j=1;j<4;j++)constant&=Float.floatToRawIntBits(u[j])==Float.floatToRawIntBits(u[0])&&Float.floatToRawIntBits(v[j])==Float.floatToRawIntBits(v[0]);
                if(constant&&!blur&&u[0]>=0&&u[0]<1&&v[0]>=0&&v[0]<1&&org.lwjgl.opengl.GL.getCapabilities().OpenGL45){
                    int id=atlas.getId(),w=org.lwjgl.opengl.GL45.glGetTextureLevelParameteri(id,0,org.lwjgl.opengl.GL11.GL_TEXTURE_WIDTH),h=org.lwjgl.opengl.GL45.glGetTextureLevelParameteri(id,0,org.lwjgl.opengl.GL11.GL_TEXTURE_HEIGHT);
                    if(w>0&&h>0){int x=(int)Math.floor(u[0]*w),y=(int)Math.floor(v[0]*h);ByteBuffer texel=MemoryUtil.memAlloc(4);byte[] rgba=new byte[4];
                        try{org.lwjgl.opengl.GL45.glGetTextureSubImage(id,0,x,y,0,1,1,1,org.lwjgl.opengl.GL11.GL_RGBA,org.lwjgl.opengl.GL11.GL_UNSIGNED_BYTE,texel);texel.get(0,rgba);}finally{MemoryUtil.memFree((java.nio.Buffer)texel);}
                        var png=new java.awt.image.BufferedImage(1,1,java.awt.image.BufferedImage.TYPE_INT_ARGB);png.setRGB(0,0,(rgba[3]&255)<<24|(rgba[0]&255)<<16|(rgba[1]&255)<<8|(rgba[2]&255));var encoded=new java.io.ByteArrayOutputStream();if(!javax.imageio.ImageIO.write(png,"png",encoded))throw new IllegalStateException("source sampled texel PNG encoder unavailable");String digest=blob(blobs.getParent().resolve("instance-textures"),encoded.toByteArray());
                        faces.add(Map.of("face",q,"pointSample",Map.of("sourceImageSha256",digest,"sheetWidth",1,"sheetHeight",1,"frameWidth",1,"frameHeight",1,"sourceAtlasTexel",List.of(x,y),"sourceAtlasSize",List.of(w,h),"sourceAtlasUv",List.of(u[0],v[0]),"nativeRgba",List.of(rgba[0]&255,rgba[1]&255,rgba[2]&255,rgba[3]&255),"sourceNearestConstantUv",true)));continue;
                    }
                }
                gaps++;faces.add(Map.of("face",q,"gap","native atlas owner not unique","matches",matches));continue;
            }
            var sr=SPRITE_RECEIPTS.get(sprite);
            if(sr==null){var content=sprite.contents();byte[] image=content.getOriginalImage().asByteArray();sr=new LinkedHashMap<>();sr.put("sprite",content.name().toString());sr.put("sourceImageSha256",blob(blobs.getParent().resolve("instance-textures"),image));sr.put("sheetWidth",content.getOriginalImage().getWidth());sr.put("sheetHeight",content.getOriginalImage().getHeight());sr.put("frameWidth",content.width());sr.put("frameHeight",content.height());sr.put("atlasBounds",List.of(sprite.getU0(),sprite.getV0(),sprite.getU1(),sprite.getV1()));
                var animation=content.metadata().getSection(net.minecraft.client.resources.metadata.animation.AnimationMetadataSection.SERIALIZER);if(animation.isPresent()){var a=animation.get();var sequence=new ArrayList<List<Integer>>();a.forEachFrame((index,time)->sequence.add(List.of(index,time)));sr.put("animation",Map.of("frameTime",a.getDefaultFrameTime(),"interpolated",a.isInterpolatedFrames(),"frames",sequence));}
                SPRITE_RECEIPTS.put(sprite,sr);
            }
            var face=new LinkedHashMap<String,Object>();face.put("face",q);face.put("originalSprite",sr);faces.add(face);
        }
        out.put("faces",faces);out.put("quads",vc/4);out.put("unresolved",gaps);out.put("exactOriginalAtlasBinding",gaps==0);
        String bindingId=blob(blobs.getParent().resolve("instance-atlas-bindings"),JSON.toJson(out).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        var receipt=Map.<String,Object>of("bindingSha256",bindingId,"quads",vc/4,"unresolved",gaps,"exactOriginalAtlasBinding",gaps==0,"atlasTexture",texture);ATLAS_BINDINGS.put(key,receipt);return receipt;
    }
    private static Map<String,Object> mesh(Object configured,Path blobs)throws Exception{
        Object material=get("api.model.Model$ConfiguredMesh",configured,"material"),mesh=get("api.model.Model$ConfiguredMesh",configured,"mesh");
        if(LIVE!=null){var prior=LIVE_REGISTERED_MESHES.get(mesh);if(prior!=null&&prior.containsKey(material))return prior.get(material);}
        int vc=integer("api.model.Mesh",mesh,"vertexCount"),ic=integer("api.model.Mesh",mesh,"indexCount");
        if(vc<=0||ic<=0||vc>131072||ic>393216)throw new IllegalStateException("native mesh size outside probe bound");
        Object view=c("lib.vertex.FullVertexView").getConstructor().newInstance();
        int stride=integer("lib.vertex.VertexView",view,"stride"),vs=Math.multiplyExact(vc,stride),is=Math.multiplyExact(ic,4);
        ByteBuffer vb=allocate(vs),ib=allocate(is);
        byte[] vertices,indices;
        try{
            call("lib.vertex.VertexView",view,"ptr",LONG,MemoryUtil.memAddress(vb));
            call("lib.vertex.VertexView",view,"vertexCount",INT,vc);
            call("api.model.Mesh",mesh,"write",new Class<?>[]{c("api.vertex.MutableVertexList")},view);
            Object seq=get("api.model.Mesh",mesh,"indexSequence");
            call("api.model.IndexSequence",seq,"fill",new Class<?>[]{long.class,int.class},MemoryUtil.memAddress(ib),ic);
            for(int i=0;i<ic;i++){int index=ib.getInt(i*4);if(index<0||index>=vc)throw new IllegalStateException("native mesh index invalid");}
            vertices=readGuarded(vb,vs);indices=readGuarded(ib,is);
        }finally{MemoryUtil.memFree((java.nio.Buffer)vb);MemoryUtil.memFree((java.nio.Buffer)ib);}
        var m=new LinkedHashMap<String,Object>();
        m.put("vertexCount",vc);m.put("indexCount",ic);m.put("vertexStride",stride);m.put("vertices",blob(blobs,vertices));m.put("indices",blob(blobs,indices));m.put("format","Flywheel FullVertexView native endian; uint32 indices");
        var mat=new LinkedHashMap<String,Object>();
        for(String name:List.of("texture","blur","mipmap","backfaceCulling","polygonOffset","depthTest","transparency","writeMask","useOverlay","useLight","cardinalLightingMode","ambientOcclusion")){
            Object value=get("api.material.Material",material,name);mat.put(name,value instanceof Boolean?value:String.valueOf(value));
        }
        Object shaders=get("api.material.Material",material,"shaders");
        mat.put("vertexShader",String.valueOf(get("api.material.MaterialShaders",shaders,"vertexSource")));mat.put("fragmentShader",String.valueOf(get("api.material.MaterialShaders",shaders,"fragmentSource")));
        for(String name:List.of("fog","cutout","light")){Object value=get("api.material.Material",material,name);mat.put(name+"Class",value.getClass().getName());String contract="api.material."+Character.toUpperCase(name.charAt(0))+name.substring(1)+"Shader";mat.put(name+"Source",String.valueOf(get(contract,value,"source")));}
        m.put("material",mat);m.put("atlasBinding",atlasBindings(String.valueOf(mat.get("texture")),String.valueOf(m.get("vertices")),vertices,indices,vc,ic,stride,(boolean)mat.get("blur"),blobs));
        if(LIVE!=null){m.put("liveGeometryIdentityScope","native registered mesh object within mesh-pool/atlas epoch");LIVE_REGISTERED_MESHES.computeIfAbsent(mesh,k->new HashMap<>()).put(material,m);}return m;
    }
    private static Map<String,Object> instance(Object instance,Map<?,?> instancers,Path blobs)throws Exception{
        Object handle=get("api.instance.Instance",instance,"handle");
        var row=new LinkedHashMap<String,Object>();row.put("instanceClass",instance.getClass().getName());
        if(!c("backend.engine.InstanceHandleImpl").isInstance(handle)){row.put("gap","unknown native instance handle");return row;}
        boolean visible=(boolean)get("backend.engine.InstanceHandleImpl",handle,"isVisible");row.put("rawNativeHandleVisible",visible);row.put("sourceInstanceId",SOURCE_IDS.computeIfAbsent(instance,k->++nextSourceId));
        Object state=c("backend.engine.InstanceHandleImpl").getField("state").get(handle);
        Object instancer=state;
        if(!c("backend.engine.AbstractInstancer").isInstance(state))instancer=call("backend.engine.indirect.IndirectInstancer",null,"fromState",new Class<?>[]{c("backend.engine.InstanceHandleImpl$State")},state);
        Object key=null;for(var e:instancers.entrySet())if(e.getValue()==instancer){key=e.getKey();break;}
        if(key==null){row.put("gap","instance not in live draw-manager keys");return row;}
        boolean submitted=false;
        if(c("backend.engine.BaseInstancer").isInstance(instancer)){
            Object lock=field("backend.engine.BaseInstancer",instancer,"lock");synchronized(lock){var instances=(List<?>)field("backend.engine.BaseInstancer",instancer,"instances");var handles=(List<?>)field("backend.engine.BaseInstancer",instancer,"handles");int index=c("backend.engine.InstanceHandleImpl").getField("index").getInt(handle);submitted=index>=0&&index<instances.size()&&index<handles.size()&&instances.get(index)==instance&&handles.get(index)==handle;}
        }else if(c("backend.engine.indirect.IndirectInstancer").isInstance(instancer)){
            var valid=(java.util.concurrent.atomic.AtomicInteger)field("backend.engine.indirect.IndirectInstancer$InstancePage",state,"valid");int bits=valid.get();var instances=(Object[])field("backend.engine.indirect.IndirectInstancer$InstancePage",state,"instances");var handles=(Object[])field("backend.engine.indirect.IndirectInstancer$InstancePage",state,"handles");for(int b=0;b<instances.length;b++)if((bits&(1<<b))!=0&&instances[b]==instance&&handles[b]==handle)submitted=true;if(bits!=valid.get())submitted=false;
        }
        row.put("submitted",submitted);row.put("gpuRasterVisibilityMeasured",false);if(!submitted){row.put("gap","native live instancer membership not witnessed");return row;}
        Object type=get("api.instance.Instance",instance,"type"),layout=get("api.instance.InstanceType",type,"layout");
        if(type!=get("backend.engine.InstancerKey",key,"type"))throw new IllegalStateException("native instance type/key mismatch");
        int bytes=integer("api.layout.Layout",layout,"byteSize");
        Object writer=get("api.instance.InstanceType",type,"writer");ByteBuffer buf=allocate(bytes);
        try{call("api.instance.InstanceWriter",writer,"write",new Class<?>[]{long.class,c("api.instance.Instance")},MemoryUtil.memAddress(buf),instance);row.put("instanceBytes",blob(blobs,readGuarded(buf,bytes)));}finally{MemoryUtil.memFree((java.nio.Buffer)buf);}
        row.put("byteSize",bytes);row.put("vertexShader",String.valueOf(get("api.instance.InstanceType",type,"vertexShader")));row.put("cullShader",String.valueOf(get("api.instance.InstanceType",type,"cullShader")));
        var elements=new ArrayList<Map<String,Object>>();for(Object e:(List<?>)get("api.layout.Layout",layout,"elements")){Object et=get("api.layout.Layout$Element",e,"type");elements.add(Map.of("name",get("api.layout.Layout$Element",e,"name"),"type",String.valueOf(et),"typeClass",et.getClass().getName(),"typeSize",integer("api.layout.ElementType",et,"byteSize"),"typeAlignment",integer("api.layout.ElementType",et,"byteAlignment"),"offset",integer("api.layout.Layout$Element",e,"byteOffset"),"paddedSize",integer("api.layout.Layout$Element",e,"paddedByteSize")));}
        row.put("layout",elements);row.put("layoutAlignment",integer("api.layout.Layout",layout,"byteAlignment"));Object environment=get("backend.engine.InstancerKey",key,"environment");row.put("environmentClass",environment.getClass().getName());row.put("environmentMatrixIndex",integer("backend.engine.embed.Environment",environment,"matrixIndex"));row.put("environmentContextShader",String.valueOf(get("backend.engine.embed.Environment",environment,"contextShader")));row.put("bias",integer("backend.engine.InstancerKey",key,"bias"));
        Object model=get("backend.engine.InstancerKey",key,"model");var meshes=new ArrayList<Map<String,Object>>();
        for(Object configured:(List<?>)get("api.model.Model",model,"meshes"))meshes.add(mesh(configured,blobs));row.put("meshes",meshes);return row;
    }
    private static Object field(String contract,Object target,String name)throws Exception{
        var f=c(contract).getDeclaredField(name);f.setAccessible(true);return f.get(target);
    }
    /** World draw-manager census independent of any block position or mod ID.
     * Snapshot registered live instances of both original backends. Count gaps,
     * bound blob sampling separately; no inference from omitted instances. */
    private static void global(Minecraft mc,Map<?,?> instancers,Object origin,Path out)throws Exception{
        if(!Boolean.getBoolean("cim.nativeInstancedGlobal")||globalFrames>=8||frames%30!=0)return;
        if(targets.stream().noneMatch(pos->mc.level.hasChunkAt(pos)&&mc.level.getBlockEntity(pos)!=null))return;
        globalFrames++;
        var census=new ArrayList<Map<String,Object>>();var payloads=new ArrayList<Map<String,Object>>();
        int declared=0,enumerated=0;
        for(var e:new ArrayList<>(instancers.entrySet())){
            Object key=e.getKey(),nativeDraw=e.getValue();int count=integer("backend.engine.AbstractInstancer",nativeDraw,"instanceCount");declared+=count;
            var r=new LinkedHashMap<String,Object>();r.put("backendClass",nativeDraw.getClass().getName());r.put("declaredInstances",count);
            Object type=get("backend.engine.InstancerKey",key,"type");r.put("instanceVertexShader",String.valueOf(get("api.instance.InstanceType",type,"vertexShader")));
            var values=new ArrayList<Object>();
            try{
                if(c("backend.engine.BaseInstancer").isInstance(nativeDraw)){
                    Object lock=field("backend.engine.BaseInstancer",nativeDraw,"lock");
                    synchronized(lock){values.addAll((List<?>)field("backend.engine.BaseInstancer",nativeDraw,"instances"));}
                }else if(c("backend.engine.indirect.IndirectInstancer").isInstance(nativeDraw)){
                    var pages=(java.util.concurrent.atomic.AtomicReference<?>)field("backend.engine.indirect.IndirectInstancer",nativeDraw,"pages");
                    for(Object page:(Object[])pages.get())if(page!=null){
                        var valid=(java.util.concurrent.atomic.AtomicInteger)field("backend.engine.indirect.IndirectInstancer$InstancePage",page,"valid");
                        int bits=valid.get();Object[] nativeInstances=(Object[])field("backend.engine.indirect.IndirectInstancer$InstancePage",page,"instances");
                        var copied=new ArrayList<Object>();for(int b=0;b<nativeInstances.length;b++)if((bits&(1<<b))!=0)copied.add(nativeInstances[b]);
                        if(bits!=valid.get())throw new IllegalStateException("native page changed during observer snapshot");values.addAll(copied);
                    }
                }else r.put("gap","unrecognized native instancer storage");
                values.removeIf(Objects::isNull);r.put("enumeratedInstances",values.size());enumerated+=values.size();
                if(values.size()!=count)r.put("gap","native declared and enumerated counts differ (visibility/deferred mutation)");
                for(Object i:values){if(payloads.size()>=32)break;try{payloads.add(instance(i,instancers,out.getParent().resolve("instance-blobs")));}catch(Exception|LinkageError failure){payloads.add(Map.of("gap",failure.toString()));}}
            }catch(Exception failure){r.put("gap",failure.toString());}
            census.add(r);
        }
        var data=new LinkedHashMap<String,Object>();data.put("frame",frames);data.put("gameTime",mc.level.getGameTime());data.put("renderOrigin",String.valueOf(origin));data.put("declaredInstances",declared);data.put("enumeratedInstances",enumerated);data.put("sampleCap",32);data.put("payloads",payloads);data.put("nativeDrawKeys",census);data.put("fullPayloadCoverage",false);data.put("nativeSourceOnly",true);
        Files.writeString(out,JSON.toJson(data)+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);
    }
    private static Map<String,Object> frameUniforms(Minecraft mc,net.minecraft.client.DeltaTracker delta,Path blobs)throws Exception{
        Object buffer=field("backend.engine.uniform.FrameUniforms",null,"BUFFER"),memory=field("backend.engine.uniform.UniformBuffer",buffer,"clientBuffer");
        long sz=((Number)get("lib.memory.MemoryBlock",memory,"size")).longValue(),pointer=((Number)get("lib.memory.MemoryBlock",memory,"ptr")).longValue();
        if(sz<=0||sz>65536||pointer==0||(boolean)get("lib.memory.MemoryBlock",memory,"isFreed"))throw new IllegalStateException("native frame uniform memory unavailable");
        byte[] raw=new byte[(int)sz];MemoryUtil.memByteBuffer(pointer,(int)sz).get(raw);
        var data=new LinkedHashMap<String,Object>();data.put("rawNativeFrameUniforms",blob(blobs,raw));data.put("size",sz);
        int ticks=((Number)get("backend.mixin.LevelRendererAccessor",mc.levelRenderer,"flywheel$getTicks")).intValue();float partial=delta.getGameTimeDeltaPartialTick(true);float renderTicks=ticks+partial,renderSeconds=renderTicks/20f;
        ByteBuffer view=ByteBuffer.wrap(raw).order(ByteOrder.nativeOrder());var matches=new ArrayList<Integer>();for(int off=0;off+16<=raw.length;off+=4){if(view.getInt(off)==ticks&&view.getInt(off+4)==Float.floatToRawIntBits(partial)&&view.getInt(off+8)==Float.floatToRawIntBits(renderTicks)&&view.getInt(off+12)==Float.floatToRawIntBits(renderSeconds))matches.add(off);}
        data.put("sourceRendererTicks",ticks);data.put("sourcePartialTick",partial);data.put("sourceRenderTicks",renderTicks);data.put("sourceRenderSeconds",renderSeconds);data.put("actualUniformTimeSequenceOffsets",matches);data.put("exactTimeSequenceFound",matches.size()==1);
        // Actual native level-light uniforms (not target vanilla assumptions).
        // Verify the source shader std140 layout against original CPU vectors.
        try{
            Object lb=field("backend.engine.uniform.LevelUniforms",null,"BUFFER"),lm=field("backend.engine.uniform.UniformBuffer",lb,"clientBuffer");
            long ls=((Number)get("lib.memory.MemoryBlock",lm,"size")).longValue(),lp=((Number)get("lib.memory.MemoryBlock",lm,"ptr")).longValue();if(ls<64||ls>65536)throw new IllegalStateException("source level uniform extent");
            byte[] lr=new byte[(int)ls];MemoryUtil.memByteBuffer(lp,(int)ls).get(lr);data.put("rawNativeLevelUniforms",blob(blobs,lr));data.put("levelUniformBytes",ls);
            var lview=ByteBuffer.wrap(lr).order(ByteOrder.nativeOrder());var vectors=new ArrayList<List<Float>>();boolean exact=true;
            for(int i=0;i<2;i++){var dir=(org.joml.Vector3fc)field("backend.engine.uniform.LevelUniforms",null,"LIGHT"+i+"_DIRECTION");int off=32+i*16;float x=lview.getFloat(off),y=lview.getFloat(off+4),z=lview.getFloat(off+8);vectors.add(List.of(x,y,z));exact&=Float.floatToRawIntBits(x)==Float.floatToRawIntBits(dir.x())&&Float.floatToRawIntBits(y)==Float.floatToRawIntBits(dir.y())&&Float.floatToRawIntBits(z)==Float.floatToRawIntBits(dir.z());}
            data.put("sourceNativeLightDirections",vectors);data.put("sourceNativeLightDirectionsExact",exact);
        }catch(Exception|LinkageError gap){data.put("sourceLevelUniformGap",gap.toString());}
        return data;
    }
    /** NeoForge's actual end-of-frame callback, not a synthetic renderer frame. */
    static void frame(Minecraft mc,net.minecraft.client.DeltaTracker delta){
        NativeDirectRendererProbe.frame(mc,delta);
        if(OUTPUT==null||failed||mc.level==null||mc.screen!=null||++frames%(LIVE==null?10:8)!=0||rows>=(LIVE==null?192:1536))return;
        Path out=Path.of(OUTPUT).toAbsolutePath();
        try{
            if(targets==null)targets=positions();Files.createDirectories(out.getParent());
            Object manager=call("api.visualization.VisualizationManager",null,"get",new Class<?>[]{net.minecraft.world.level.LevelAccessor.class},mc.level);
            if(manager==null)return;
            Object bev=get("api.visualization.VisualizationManager",manager,"blockEntities"),storage=get("impl.visualization.VisualManagerImpl",bev,"getStorage");
            Object engine=get("impl.visualization.VisualizationManagerImpl",manager,"getEngineImpl"),draw=get("backend.engine.EngineImpl",engine,"drawManager");
            Map<?,?> instancers=(Map<?,?>)get("backend.engine.DrawManager",draw,"instancers");
            if(LIVE!=null){Object pool=get("backend.engine.DrawManager",draw,"meshPool"),atlas=mc.getModelManager().getAtlas(net.minecraft.world.inventory.InventoryMenu.BLOCK_ATLAS);if(pool!=liveMeshPool||atlas!=liveAtlas){LIVE_REGISTERED_MESHES.clear();ATLAS_BINDINGS.clear();SPRITE_RECEIPTS.clear();liveMeshPool=pool;liveAtlas=atlas;}}
            Object origin=get("api.visualization.VisualizationManager",manager,"renderOrigin");
            global(mc,instancers,origin,out.getParent().resolve("global-instances.jsonl"));
            var frameContext=frameUniforms(mc,delta,out.getParent().resolve("instance-blobs"));
            var liveRows=new ArrayList<Map<String,Object>>();
            for(BlockPos pos:targets){
                if(rows>=(LIVE==null?192:1536))break;if(!mc.level.hasChunkAt(pos))continue;var entity=mc.level.getBlockEntity(pos);if(entity==null)continue;
                Object visual=call("impl.visualization.storage.BlockEntityStorage",storage,"visualAtPos",LONG,pos.asLong());
                var row=new LinkedHashMap<String,Object>();row.put("pos",List.of(pos.getX(),pos.getY(),pos.getZ()));row.put("frame",frames);row.put("time",mc.level.getGameTime());row.put("nativeFrameContext",frameContext);row.put("state",BlockStateParser.serialize(mc.level.getBlockState(pos)));row.put("type",BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(entity.getType()).toString());row.put("renderOrigin",String.valueOf(origin));if(origin instanceof net.minecraft.core.Vec3i v)row.put("renderOriginXYZ",List.of(v.getX(),v.getY(),v.getZ()));row.put("ownershipWitness","native block entity visual crumbling collection; NOT all instances");row.put("totalDrawManagerKeys",instancers.size());
                if(visual!=null){
                    row.put("visualClass",visual.getClass().getName());var collection=new ArrayList<Object>();Consumer<Object> add=collection::add;
                    call("api.visual.BlockEntityVisual",visual,"collectCrumblingInstances",new Class<?>[]{Consumer.class},add);
                    var data=new ArrayList<Map<String,Object>>();Set<Object> seen=Collections.newSetFromMap(new IdentityHashMap<>());
                    for(Object i:collection){if(!seen.add(i))continue;if(data.size()>=64)throw new IllegalStateException("native instance ownership exceeds probe bound");try{data.add(instance(i,instancers,out.getParent().resolve("instance-blobs")));}catch(Exception|LinkageError e){data.add(Map.of("gap",e.toString(),"instanceClass",i.getClass().getName()));}}
                    row.put("nativeOwnedInstances",data);
                }else row.put("gap","no native registered instanced visual at this loaded position");
                Files.writeString(out,JSON.toJson(row)+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);rows++;liveRows.add(row);
            }
            // Live source observer snapshot: ephemeral session + monotonically
            // increasing original frame, atomic replacement (no history replay).
            if(LIVE!=null){Path latest=Path.of(LIVE).toAbsolutePath();Files.createDirectories(latest.getParent());Path temp=latest.resolveSibling(latest.getFileName()+".tmp");var packet=new LinkedHashMap<String,Object>();packet.put("session",SESSION);packet.put("frame",frames);packet.put("wallMillis",System.currentTimeMillis());packet.put("dimension",mc.level.dimension().location().toString());packet.put("sourceFrameContext",frameContext);packet.put("rows",liveRows);packet.put("boundedPositionsOnly",true);Files.writeString(temp,JSON.toJson(packet));Files.move(temp,latest,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
        }catch(ClassNotFoundException absent){failed=true;org.slf4j.LoggerFactory.getLogger("cimscene").info("Instanced engine not present or API incompatible",absent);}
        catch(Exception|LinkageError e){failed=true;try{Files.writeString(out,JSON.toJson(Map.of("error",e.toString()))+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);}catch(Exception ignored){}org.slf4j.LoggerFactory.getLogger("cimscene").warn("Native instancing proof stopped",e);}
    }
}
