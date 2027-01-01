package dev.cim.renderterminal;

import com.google.gson.Gson;
import com.mojang.blaze3d.shaders.Uniform;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import org.joml.Matrix4f;
import java.io.*;
import java.lang.reflect.Field;
import java.nio.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.concurrent.*;

/** Generic original native final mesh input observer. The originating source
 * boundary explicitly owns a scope; emitted actual BufferBuilder vertices
 * retain it through deferred MeshData upload/draw. No renderer substitution,
 * no per-mod model oracle, no screen pixels, no source visibility assertion.
 * This private observer is entirely disabled unless explicitly enabled. */
public final class NativeTerminalMeshCapture {
    private static final long BYTE_CAP=64L*1024*1024;private static final int DRAW_CAP=4096,OBJECT_CAP=8192;
    private static final Gson JSON=new Gson();private static final Path OUTPUT=output();
    private static Path output(){if(!Boolean.getBoolean("cim.nativeTerminalMeshPrivateCapture"))return null;String x=System.getProperty("cim.nativeTerminalMeshPrivateOutput"),g=System.getProperty("cim.nativeTerminalMeshPrivateGame");if(x==null||x.isBlank()||g==null||g.isBlank())return null;try{Path marker=Path.of(g).toAbsolutePath().normalize().resolve("cim-private-terminal-mesh-capture");if(!Files.isRegularFile(marker)||!Files.readString(marker).strip().equals("CIM-PRIVATE-TERMINAL-MESH-V1"))return null;return Path.of(x).toAbsolutePath().normalize();}catch(IOException|RuntimeException unavailable){return null;}}
    public record Identity(UUID sourceLifetime,String sourceRegistrySHA256,String resourceGenerationSHA256,long sourceEpoch,String sourceKind,String sourceKey){
        public Identity{Objects.requireNonNull(sourceLifetime);if(!digest(sourceRegistrySHA256)||!digest(resourceGenerationSHA256)||sourceEpoch<0||sourceKind==null||sourceKind.isBlank()||sourceKind.length()>256||sourceKey==null||sourceKey.isBlank()||sourceKey.length()>1024)throw new IllegalArgumentException("Unbound source capture identity");}
    }
    private record Scope(long id,Identity identity){}
    private static final ThreadLocal<ArrayDeque<Scope>> SCOPES=ThreadLocal.withInitial(ArrayDeque::new);
    private static final IdentityHashMap<Object,TerminalRanges> BUILDERS=new IdentityHashMap<>();
    private record MeshOwner(List<TerminalRanges.Range> ranges,Map<Long,Identity> identityByScope,RenderType type){}
    private static final IdentityHashMap<MeshData,MeshOwner> MESHES=new IdentityHashMap<>();
    private static final Map<Long,Identity> IDENTITIES=new HashMap<>();
    private record Slice(TerminalRanges.Range range,byte[] nativeBytes){}
    private static final class Upload {
        final long id;final MeshOwner owner;final List<Slice> slices;final Map<String,Object> inputs;byte[] index;boolean first=true;
        Upload(long id,MeshOwner owner,List<Slice>slices,Map<String,Object>inputs,byte[] index){this.id=id;this.owner=owner;this.slices=slices;this.inputs=inputs;this.index=index;}
    }
    private static final IdentityHashMap<VertexBuffer,Upload> UPLOADS=new IdentityHashMap<>();
    private static final ThreadLocal<VertexBuffer> SHADER_DRAW=new ThreadLocal<>();
    private static long nextScope,nextUpload,nextDraw,bytes;private static long resourceBytes;
    private static final Map<String,Map<String,Object>> RESOURCE_RECEIPTS=new HashMap<>();private static volatile boolean refused;
    private static final ThreadPoolExecutor WRITER=new ThreadPoolExecutor(1,1,0,TimeUnit.MILLISECONDS,new ArrayBlockingQueue<>(128),r->{Thread t=new Thread(r,"cim-native-terminal-receipt-writer");t.setDaemon(true);return t;},new ThreadPoolExecutor.AbortPolicy());
    private NativeTerminalMeshCapture(){}
    private static boolean digest(String s){return s!=null&&s.matches("[0-9a-f]{64}");}
    public static boolean configured(){return OUTPUT!=null&&!refused;}
    public static boolean enabled(){return configured()&&RenderSystem.isOnRenderThread();}
    /** Scope registration only on an original selected client renderer entry.
     * The same source scope object identifies deferred native draws. */
    public static synchronized AutoCloseable beginScope(Identity identity){
        if(!configured())return ()->{};
        if(IDENTITIES.size()>=OBJECT_CAP){gap("source scope capacity");return ()->{};}
        var scope=new Scope(++nextScope,identity);IDENTITIES.put(scope.id,identity);SCOPES.get().push(scope);
        return ()->{var stack=SCOPES.get();if(stack.peek()!=scope){gap("source scope lineage mismatch");stack.clear();}else stack.pop();};
    }
    public static synchronized void vertexStarted(Object builder,int nativeIndex){
        if(!configured())return;var scope=SCOPES.get().peek();if(scope==null)return;
        try{if(!BUILDERS.containsKey(builder)&&BUILDERS.size()>=OBJECT_CAP)throw new IllegalStateException("native buffer owner capacity");BUILDERS.computeIfAbsent(builder,b->new TerminalRanges()).add(scope.id,nativeIndex);}catch(RuntimeException failure){gap(failure.toString());}
    }
    public static synchronized void meshCompleted(Object builder,MeshData mesh){
        if(!configured())return;var ranges=BUILDERS.remove(builder);if(ranges==null||mesh==null)return;
        try{if(MESHES.size()>=OBJECT_CAP)throw new IllegalStateException("native mesh owner capacity");var checked=ranges.checked(mesh.drawState().vertexCount());Map<Long,Identity> identities=new LinkedHashMap<>();for(var r:checked){Identity id=IDENTITIES.get(r.scope());if(id==null)throw new IllegalStateException("native mesh source scope lost");identities.put(r.scope(),id);}MESHES.put(mesh,new MeshOwner(checked,Map.copyOf(identities),null));}catch(RuntimeException failure){gap(failure.toString());}
    }
    /** At original RenderType.draw before native render state is applied. */
    public static synchronized void renderType(MeshData mesh,RenderType type){if(!enabled())return;var o=MESHES.get(mesh);if(o!=null)MESHES.put(mesh,new MeshOwner(o.ranges,o.identityByScope,type));}
    private static byte[] copy(ByteBuffer source,int offset,int len){if(offset<0||len<0||Math.addExact(offset,len)>source.remaining())throw new IllegalArgumentException("Native GPU byte range outside buffer");var q=source.asReadOnlyBuffer();int p=q.position();q.position(p+offset).limit(p+offset+len);byte[] bytes=new byte[len];q.get(bytes);return bytes;}
    private static void reserve(long n){if(n<0||Math.addExact(bytes,n)>BYTE_CAP)throw new IllegalStateException("Private raw native GPU receipt byte capacity");bytes+=n;}
    public static synchronized void upload(VertexBuffer target,MeshData mesh){
        if(!enabled())return;UPLOADS.remove(target);MeshOwner owner=MESHES.remove(mesh);if(owner==null)return;
        try{
            if(UPLOADS.size()>=OBJECT_CAP)throw new IllegalStateException("Native uploaded mesh capacity");var draw=mesh.drawState();var format=draw.format();int stride=format.getVertexSize(),count=draw.vertexCount();if(stride<1||stride>512||count<1)throw new IllegalArgumentException("Native vertex format/count bound");ByteBuffer nativeVertex=mesh.vertexBuffer();if(nativeVertex.remaining()!=Math.multiplyExact(stride,count))throw new IllegalArgumentException("Native vertex buffer extent differs from draw state");
            var slices=new ArrayList<Slice>();for(var r:owner.ranges){int len=Math.multiplyExact(r.count(),stride);reserve(len);slices.add(new Slice(r,copy(nativeVertex,Math.multiplyExact(r.first(),stride),len)));}
            var f=new ArrayList<Map<String,Object>>();for(var e:format.getElementMapping().entrySet()){var v=e.getValue();f.add(map("semantic",e.getKey(),"nativeElementId",v.id(),"nativeElementIndex",v.index(),"type",v.type().name(),"usage",v.usage().name(),"count",v.count(),"byteOffset",format.getOffset(v),"byteExtent",v.byteSize()));}
            var mode=draw.mode();boolean entire=TerminalRanges.entire(owner.ranges,count);ByteBuffer ix=mesh.indexBuffer();byte[] exactIndex=null;if(ix!=null&&entire){int length=Math.multiplyExact(draw.indexCount(),draw.indexType().bytes);if(ix.remaining()!=length)throw new IllegalArgumentException("Native explicit index extent differs");reserve(length);exactIndex=copy(ix,0,length);TerminalRanges.validateExplicitIndices(exactIndex,draw.indexType().bytes,ix.order(),draw.indexCount(),count);}
            var inputs=map("nativeVertexCount",count,"nativeVertexStrideBytes",stride,"nativeByteOrder",nativeVertex.order().toString(),"nativeVertexFormat",f,"nativePrimitiveMode",mode.name(),"nativePrimitiveLength",mode.primitiveLength,"nativePrimitiveStride",mode.primitiveStride,"nativeConnectedPrimitives",mode.connectedPrimitives,"nativeIndexType",draw.indexType().name(),"nativeIndexCount",draw.indexCount(),"nativeIndexByteOrder",ix==null?"NATIVE_SEQUENTIAL":ix.order().toString(),"nativeIndexAuthority",ix==null?"ORIGINAL_NATIVE_SEQUENTIAL_MODE":entire?"ORIGINAL_NATIVE_EXPLICIT_BUFFER":"UNRESOLVED_SHARED_EXPLICIT_NATIVE_INDEX_ORDER","sourceOwnsEntireNativeVertexBuffer",entire,"sourceSingleScope",TerminalRanges.singleScope(owner.ranges),"independentPrimitiveRangesStructurallyQualified",TerminalRanges.splitPrimitiveAligned(owner.ranges,count,mode.primitiveLength,mode.primitiveStride,mode.connectedPrimitives,ix!=null),"nativeRenderType",renderTypeIdentity(owner.type),"sourceComputedVisibility",false);
            if(ix==null){var sequential=NativeSequentialIndexProgram.observe(mode,count,draw.indexCount(),owner.ranges);inputs.put("actualOriginalSequentialIndexProgram",sequential);if(!Boolean.TRUE.equals(sequential.get("known")))inputs.put("independentPrimitiveRangesStructurallyQualified",false);}
            UPLOADS.put(target,new Upload(++nextUpload,owner,List.copyOf(slices),inputs,exactIndex));
        }catch(RuntimeException failure){gap(failure.toString());}
    }
    /** Native sorted index buffer replacement; never invent sorted order. */
    public static synchronized void indexUpload(VertexBuffer target,ByteBufferBuilder.Result result){
        if(!enabled())return;Upload u=UPLOADS.get(target);if(u==null)return;
        try{if(!Boolean.TRUE.equals(u.inputs.get("sourceOwnsEntireNativeVertexBuffer"))){u.index=null;u.inputs.put("nativeIndexAuthority","UNRESOLVED_SHARED_EXPLICIT_NATIVE_INDEX_ORDER");u.inputs.put("independentPrimitiveRangesStructurallyQualified",false);return;}var data=result.byteBuffer();int expected=(Integer)u.inputs.get("nativeIndexCount")*("SHORT".equals(u.inputs.get("nativeIndexType"))?2:4);if(data.remaining()!=expected)throw new IllegalArgumentException("Native replacement index extent differs");reserve(data.remaining());u.index=copy(data,0,data.remaining());TerminalRanges.validateExplicitIndices(u.index,"SHORT".equals(u.inputs.get("nativeIndexType"))?2:4,data.order(),(Integer)u.inputs.get("nativeIndexCount"),(Integer)u.inputs.get("nativeVertexCount"));u.inputs.put("nativeIndexByteOrder",data.order().toString());u.inputs.put("nativeIndexAuthority","ORIGINAL_NATIVE_EXPLICIT_REPLACEMENT_BUFFER");u.inputs.put("independentPrimitiveRangesStructurallyQualified",Boolean.TRUE.equals(u.inputs.get("sourceSingleScope")));u.first=true;}catch(RuntimeException failure){gap(failure.toString());}
    }
    public static synchronized void closeBuffer(VertexBuffer buffer){if(OUTPUT!=null)UPLOADS.remove(buffer);}
    public static void beginShaderDraw(VertexBuffer buffer){if(enabled())SHADER_DRAW.set(buffer);}
    public static void endShaderDraw(){SHADER_DRAW.remove();}
    public static boolean isShaderDraw(VertexBuffer buffer){return SHADER_DRAW.get()==buffer;}
    /** Called only after successful native draw return. Shader path captures
     * actual uniforms after vanilla setDefaultUniforms and ShaderInstance.apply. */
    public static synchronized void drawCompleted(VertexBuffer buffer,ShaderInstance shader,Matrix4f modelView,Matrix4f projection,boolean declaredShaderAuthority){
        if(!enabled())return;Upload u=UPLOADS.get(buffer);if(u==null)return;
        try{
            if(++nextDraw>DRAW_CAP)throw new IllegalStateException("Native draw receipt capacity");long drawId=nextDraw;boolean first=u.first;u.first=false;
            var state=shaderState(shader,modelView,projection,declaredShaderAuthority);var row=map("kind","actualOriginalTerminalNativeDrawReturn","nativeUploadSequence",u.id,"nativeDrawSequence",drawId,"originalVertexInputMetadata",new LinkedHashMap<>(u.inputs),"actualNativeDrawState",state,"sourceScopeIdentities",u.owner.identityByScope,"sourceComputedVisibility",false,"targetVisualAdmitted",false);
            var files=new LinkedHashMap<String,byte[]>();var ranges=new ArrayList<Map<String,Object>>();for(int i=0;i<u.slices.size();i++){Slice s=u.slices.get(i);String name="upload-"+u.id+"-scope-"+s.range.scope()+"-range-"+i+".bin";ranges.add(map("sourceScope",s.range.scope(),"originalFirstVertex",s.range.first(),"originalVertexCount",s.range.count(),"nativeVertexBinaryFile",name,"nativeVertexSHA256",sha(s.nativeBytes)));if(first)files.put(name,s.nativeBytes);}
            row.put("originalOwnedVertexRanges",ranges);if(u.index!=null){String digest=sha(u.index);String name="upload-"+u.id+"-index-"+digest+".bin";row.put("nativeExplicitIndexBinaryFile",name);row.put("nativeExplicitIndexSHA256",digest);if(first)files.put(name,u.index.clone());}
            var generations=u.owner.identityByScope.values().stream().map(Identity::resourceGenerationSHA256).distinct().toList();
            var resources=generations.size()==1?resourceFiles(state):Map.<String,Optional<Resource>>of();row.put("sourceResourceFileEvidenceGenerationBound",generations.size()==1);
            enqueue(row,files,resources,generations.size()==1?generations.getFirst():null);
        }catch(RuntimeException failure){gap(failure.toString());}
    }
    private static Map<String,Object> renderTypeIdentity(RenderType type){if(type==null)return map("known",false);return map("known",true,"actualClass",type.getClass().getName(),"actualName",type.toString(),"nativeBufferSize",type.bufferSize(),"sortOnUpload",type.sortOnUpload(),"affectsCrumbling",type.affectsCrumbling(),"outlinePresent",type.outline().isPresent(),"descriptorIsNotShaderSemantics",true);}
    private static int[] matrix(Matrix4f m){float[] f=new float[16];m.get(f);int[] bits=new int[16];for(int i=0;i<16;i++)bits[i]=Float.floatToRawIntBits(f[i]);return bits;}
    private static int[] bits(float[] values){int[] words=new int[values.length];for(int i=0;i<values.length;i++)words[i]=Float.floatToRawIntBits(values[i]);return words;}
    private static Map<String,Object> shaderState(ShaderInstance shader,Matrix4f modelView,Matrix4f projection,boolean declared){
        var row=map("nativeShaderAuthority",declared&&shader!=null,"nativeModelViewF32Bits",matrix(modelView),"nativeProjectionF32Bits",matrix(projection),"nativeTextureMatrixF32Bits",matrix(RenderSystem.getTextureMatrix()),"nativeShaderColorF32Bits",bits(RenderSystem.getShaderColor()),"nativeFogColorF32Bits",bits(RenderSystem.getShaderFogColor()),"nativeFogStartF32Bits",Float.floatToRawIntBits(RenderSystem.getShaderFogStart()),"nativeFogEndF32Bits",Float.floatToRawIntBits(RenderSystem.getShaderFogEnd()),"nativeFogShape",RenderSystem.getShaderFogShape().name(),"nativeLineWidthF32Bits",Float.floatToRawIntBits(RenderSystem.getShaderLineWidth()),"nativeGameTimeF32Bits",Float.floatToRawIntBits(RenderSystem.getShaderGameTime()),"actualGlobalGlStateComplete",false);
        try{
            var textures=texturePaths();var installed=new ArrayList<Map<String,Object>>();for(int i=0;i<12;i++){int local=RenderSystem.getShaderTexture(i);installed.add(map("slot",i,"localTextureId",local,"actualRegisteredResourcePaths",textures.getOrDefault(local,List.of()),"resourceIdentityQualified",textures.containsKey(local)));}row.put("nativeTextureSlots",installed);
            if(shader!=null){row.put("actualShaderClass",shader.getClass().getName());row.put("actualShaderName",shader.getName());row.put("nativeLocalProgramId",shader.getId());var uniforms=new ArrayList<Map<String,Object>>();var field=ShaderInstance.class.getDeclaredField("uniforms");field.setAccessible(true);var actual=(List<?>)field.get(shader);if(actual.size()>256)throw new IllegalStateException("Native shader uniform extent");for(Object object:actual){Uniform u=(Uniform)object;int count=u.getCount();if(count<0||count>4096)throw new IllegalStateException("Native uniform count bound");var entry=map("name",u.getName(),"nativeType",u.getType(),"nativeCount",count);if(u.getFloatBuffer()!=null){var b=u.getFloatBuffer().asReadOnlyBuffer();if(b.limit()<count)throw new IllegalStateException("Native float uniform extent");int[] data=new int[count];for(int i=0;i<count;i++)data[i]=Float.floatToRawIntBits(b.get(i));entry.put("rawF32Bits",data);}else if(u.getIntBuffer()!=null){var b=u.getIntBuffer().asReadOnlyBuffer();if(b.limit()<count)throw new IllegalStateException("Native int uniform extent");int[] data=new int[count];for(int i=0;i<count;i++)data[i]=b.get(i);entry.put("rawInt32",data);}else throw new IllegalStateException("Native uniform backing unavailable");uniforms.add(entry);}row.put("actualDeclaredNativeUniformValues",uniforms);row.put("actualDeclaredUniformValuesCaptured",true);
                var samplerField=ShaderInstance.class.getDeclaredField("samplerMap");samplerField.setAccessible(true);var samplers=(Map<?,?>)samplerField.get(shader);var values=new ArrayList<Map<String,Object>>();for(var e:samplers.entrySet()){Object x=e.getValue();if(x instanceof Integer t)values.add(map("name",e.getKey().toString(),"localTextureId",t,"actualRegisteredResourcePaths",textures.getOrDefault(t,List.of()),"qualified",textures.containsKey(t)));else values.add(map("name",e.getKey().toString(),"bindingClass",x==null?"null":x.getClass().getName(),"qualified",false));}row.put("actualDeclaredNativeSamplers",values);
            }
        }catch(Exception|LinkageError unavailable){row.put("nativePipelineReadGap",unavailable.getClass().getName());row.put("actualDeclaredUniformValuesCaptured",false);}
        return row;
    }
    /** Read actual TextureManager/AbstractTexture backing fields; never call
     * getId(), which can lazily allocate a new GL object. */
    private static Map<Integer,List<String>> texturePaths()throws ReflectiveOperationException{
        Field paths=TextureManager.class.getDeclaredField("byPath"),id=AbstractTexture.class.getDeclaredField("id");paths.setAccessible(true);id.setAccessible(true);var registered=(Map<?,?>)paths.get(Minecraft.getInstance().getTextureManager());Map<Integer,List<String>> out=new HashMap<>();if(registered.size()>65536)throw new IllegalStateException("Native texture registry bound");for(var e:registered.entrySet())if(e.getKey() instanceof ResourceLocation name&&e.getValue() instanceof AbstractTexture tex){int local=id.getInt(tex);if(local>0)out.computeIfAbsent(local,k->new ArrayList<>()).add(name.toString());}for(var names:out.values())Collections.sort(names);return out;
    }
    private static Map<String,Object> map(Object... args){Map<String,Object> out=new LinkedHashMap<>();for(int i=0;i<args.length;i+=2)out.put((String)args[i],args[i+1]);return out;}
    private static String sha(byte[] b){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}catch(NoSuchAlgorithmException e){throw new AssertionError(e);}}
    /** Local native ResourceManager lookup only. No getTexture() call (which
     * could allocate or load a texture), no GL pixel read, no external fetch. */
    private static Map<String,Optional<Resource>> resourceFiles(Map<String,Object> state){
        var paths=new TreeSet<String>();for(String k:List.of("nativeTextureSlots","actualDeclaredNativeSamplers")){Object rows=state.get(k);if(rows instanceof List<?> list)for(Object x:list)if(x instanceof Map<?,?> m&&m.get("actualRegisteredResourcePaths") instanceof List<?> names)for(Object name:names)if(name instanceof String path&&paths.size()<64)paths.add(path);}
        var out=new LinkedHashMap<String,Optional<Resource>>();var resources=Minecraft.getInstance().getResourceManager();for(String path:paths)try{out.put(path,resources.getResource(ResourceLocation.parse(path)));}catch(RuntimeException unavailable){out.put(path,Optional.empty());}return out;
    }
    private static Map<String,Object> sourceResource(String generation,String path,Optional<Resource> resource){
        String key=generation+"/"+path;var known=RESOURCE_RECEIPTS.get(key);if(known!=null)return known;
        Map<String,Object> result=map("actualNativeRegisteredTexturePath",path,"resourceGenerationSHA256",generation,"nativeGpuTextureContentsProven",false);try{
            if(resource.isEmpty())throw new IOException("No exact local source resource; runtime atlas/dynamic/target texture requires separate source evidence");var r=resource.get();result.put("actualSourcePackId",r.sourcePackId());byte[] raw;try(var stream=r.open()){raw=stream.readNBytes(8_388_609);}if(raw.length>8_388_608||Math.addExact(resourceBytes,raw.length)>32L*1024*1024)throw new IOException("Private source texture resource bound");String sha=sha(raw);String name="source-texture-resource-"+sha+".bin";Path f=OUTPUT.resolve(name);if(!Files.exists(f)){Files.write(f,raw,StandardOpenOption.CREATE_NEW);resourceBytes+=raw.length;}else if(!Arrays.equals(Files.readAllBytes(f),raw))throw new IOException("Native source resource hash collision");result.put("sourceLocalResourceSHA256",sha);result.put("sourceLocalResourceBinaryFile",name);result.put("sourceLocalResourceBytes",raw.length);result.put("sourceLocalResourceQualified",true);
        }catch(Exception unavailable){result.put("sourceLocalResourceQualified",false);result.put("reason",unavailable.getMessage()==null?unavailable.getClass().getName():unavailable.getMessage());}if(RESOURCE_RECEIPTS.size()<4096)RESOURCE_RECEIPTS.put(key,result);return result;
    }
    private static void enqueue(Map<String,Object> row,Map<String,byte[]> files,Map<String,Optional<Resource>> resources,String generation){try{WRITER.execute(()->{try{Files.createDirectories(OUTPUT);for(var e:files.entrySet()){Path f=OUTPUT.resolve(e.getKey());if(!Files.exists(f))Files.write(f,e.getValue(),StandardOpenOption.CREATE_NEW);else if(!Arrays.equals(Files.readAllBytes(f),e.getValue()))throw new IOException("Native terminal binary name collision");}var evidence=new ArrayList<Map<String,Object>>();if(generation!=null)for(var e:resources.entrySet())evidence.add(sourceResource(generation,e.getKey(),e.getValue()));row.put("actualSourceTextureResourceEvidence",evidence);Files.writeString(OUTPUT.resolve("draws.jsonl"),JSON.toJson(row)+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);}catch(Exception failure){refused=true;System.err.println("[cim-terminal] receipt refused: "+failure);}});}catch(RejectedExecutionException full){gap("Native terminal receipt writer bound");}}
    private static void gap(String reason){refused=true;System.err.println("[cim-terminal] source capture refused: "+reason);}
    public static boolean receiptIdle(){return WRITER.getActiveCount()==0&&WRITER.getQueue().isEmpty();}
    public static boolean refused(){return refused;}
}
