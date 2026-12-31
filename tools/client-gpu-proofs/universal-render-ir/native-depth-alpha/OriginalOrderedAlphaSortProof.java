import com.google.gson.*;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.system.MemoryUtil;
import java.nio.*;
import java.nio.file.*;
import java.util.*;
import java.security.MessageDigest;
public class OriginalOrderedAlphaSortProof{
 static String hex(byte[] b)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}
 static void need(boolean b,String why){if(!b)throw new AssertionError(why);}
 public static void main(String[] args)throws Exception{
   net.minecraft.SharedConstants.tryDetectVersion();net.minecraft.server.Bootstrap.bootStrap();Path dir=Path.of(args[0]);JsonArray frames=JsonParser.parseString(Files.readString(dir.resolve("actual-source-entity-frames.json"))).getAsJsonArray();
   List<Object> out=new ArrayList<>();
   RenderType nativeRT=RenderType.entityTranslucentCull(ResourceLocation.parse("minecraft:textures/atlas/blocks.png"));
   need(nativeRT==net.minecraft.client.renderer.Sheets.translucentCullBlockSheet()&&nativeRT.sortOnUpload()&&nativeRT.format()==DefaultVertexFormat.NEW_ENTITY&&nativeRT.mode()==VertexFormat.Mode.QUADS,"exact source original translucent native descriptor");
   int changed=0,equal=0;
   for(var e:frames){var j=e.getAsJsonObject();for(var v:j.getAsJsonArray("actualNativeSourceRendererOracles")){var b=v.getAsJsonObject();
     if(!b.get("sourceRenderType").getAsString().startsWith("RenderType[entity_translucent_cull:"))continue;
     int count=b.get("sourceRawVertexCount").getAsInt();need(b.get("sourceRawVertexStride").getAsInt()==36,"native stride");
     byte[] raw=Files.readAllBytes(dir.resolve(b.get("sourceActualRendererOracleMeshFile").getAsString()));
     need(raw.length==count*36&&hex(raw).equals(b.get("sourceActualRendererOracleMeshSha256").getAsString()),"actual source raw bytes");
     try(ByteBufferBuilder bb=new ByteBufferBuilder(raw.length+count*12)){
        long ptr=bb.reserve(raw.length);MemoryUtil.memByteBuffer(ptr,raw.length).put(raw);
        var draw=new MeshData.DrawState(DefaultVertexFormat.NEW_ENTITY,count,count/4*6,VertexFormat.Mode.QUADS,VertexFormat.IndexType.SHORT);
        try(MeshData mesh=new MeshData(bb.build(),draw)){
          mesh.sortQuads(bb,VertexSorting.DISTANCE_TO_ORIGIN);ByteBuffer ix=mesh.indexBuffer().order(ByteOrder.nativeOrder());
          List<Integer> order=new ArrayList<>();
          for(int i=0;i<count/4;i++){
             int q=Short.toUnsignedInt(ix.getShort(i*12))/4;order.add(q);
             int[] expected={4*q,4*q+1,4*q+2,4*q+2,4*q+3,4*q};
             for(int k=0;k<6;k++)need(Short.toUnsignedInt(ix.getShort(i*12+2*k))==expected[k],"original native primitive index order");
             if(q!=i)changed++;
          }
          // Independent old native bytecode arithmetic: diagonal endpoints0,2;
          // JOML distanceSquared uses source native Math.fma configuration.
          ByteBuffer r=ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);float[] d=new float[count/4];
          Integer[] ix2=new Integer[d.length];
          for(int i=0;i<d.length;i++){
             int p0=i*4*36,p2=p0+2*36;float x=(r.getFloat(p0)+r.getFloat(p2))*.5f,y=(r.getFloat(p0+4)+r.getFloat(p2+4))*.5f,z=(r.getFloat(p0+8)+r.getFloat(p2+8))*.5f;
             d[i]=org.joml.Math.fma(x,x,org.joml.Math.fma(y,y,z*z));ix2[i]=i;
          }
          Arrays.sort(ix2,(x,y)->Float.compare(d[y],d[x]));
          need(order.equals(Arrays.asList(ix2)),"independent source centroid/sort mismatch");
          equal+=order.size();
          out.add(Map.of("sourceUUID",j.get("sourceUUID").getAsString(),"sourceFrame",j.get("sourceFrame").getAsInt(),"sourceBufferOrdinal",b.get("sourceOracleBufferOrdinal").getAsInt(),"sourceNativeGeometrySHA256",hex(raw),"actualOriginalNativeSortedQuadIndices",order,"sourceNativeSortOnUpload",true,"sourceNativeDistanceF32Bits",java.util.stream.IntStream.range(0,d.length).map(i->Float.floatToRawIntBits(d[i])).boxed().toList()));
        }
     }
   }}
   need(out.size()==6&&changed>0,"source alpha coverage");
   Files.writeString(Path.of(args[1]),new Gson().toJson(Map.of("actualSourceAlphaBuffers",out,"actualNativeSortedQuadControls",equal,"nonSubmissionOrderQuads",changed,"wholeRendererFlushOrderCaptured",false,"productionAdmission",false)));
   System.out.println("PASS "+out.size()+" actual source alpha meshes, "+equal+" exact native sorted quad indexes, "+changed+" differ from raw submission order");
 }
}
