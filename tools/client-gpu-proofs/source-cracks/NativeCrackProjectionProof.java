import com.mojang.blaze3d.vertex.*;
import net.minecraft.core.Direction;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import com.google.gson.Gson;
/** Reads actual immutable original native baked quad bank and invokes the
 * actual original 1.21.1 SheetedDecalTextureGenerator for every vertex.
 * Identity local pose, world-context/BER geometry separately gated. */
public class NativeCrackProjectionProof {
 static class Capture implements VertexConsumer {
    float u,v;boolean uv;int color;
    public VertexConsumer addVertex(float x,float y,float z){uv=false;return this;}
    public VertexConsumer setColor(int r,int g,int b,int a){color=(a<<24)|(r<<16)|(g<<8)|b;return this;}
    public VertexConsumer setUv(float a,float b){u=a;v=b;uv=true;return this;}
    public VertexConsumer setUv1(int a,int b){return this;}
    public VertexConsumer setUv2(int a,int b){return this;}
    public VertexConsumer setNormal(float a,float b,float c){return this;}
 }
 static float[] oldApprox(float x,float y,float z,float nx,float ny,float nz){
    float ax=Math.abs(nx),ay=Math.abs(ny),az=Math.abs(nz);
    if(ay>=ax&&ay>=az)return new float[]{x,ny>=0?z:-z};
    if(ax>=az)return new float[]{nx>=0?z:-z,-y};
    return new float[]{nz>=0?x:-x,-y};
 }
 static int texel(float f){return Math.min(15,Math.max(0,(int)Math.floor((f-Math.floor(f))*16)));}
 public static void main(String[] args)throws Exception{
    Path input=Path.of(args[0]),out=Path.of(args[1]);Files.createDirectories(out);
    var face=Direction.values();var cap=new Capture();var pose=new PoseStack();
    var nativeDecal=new SheetedDecalTextureGenerator(cap,pose.last(),1f);
    int quad=0,verts=0,approxTexelMismatch=0,approxUvMismatch=0,checks=0;
    float max=0;var seen=new HashSet<String>();
    try(var in=new DataInputStream(new BufferedInputStream(Files.newInputStream(input)));
        var raw=new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(out.resolve("native-crack-uv.f32bits"))))){
        while(in.available()>0){
            in.readInt();in.readUnsignedByte();int dir=in.readUnsignedByte();in.readUnsignedByte();in.readUnsignedByte();in.readInt();
            for(int j=0;j<4;j++)in.readInt(); // original atlas bounds, irrelevant decal projection
            int[] p=new int[32];for(int j=0;j<p.length;j++)p[j]=in.readInt();
            StringBuilder key=new StringBuilder();
            for(int j=0;j<4;j++){
                int k=j*8;float x=Float.intBitsToFloat(p[k]),y=Float.intBitsToFloat(p[k+1]),z=Float.intBitsToFloat(p[k+2]);
                int n=p[k+7];byte nx=(byte)n,ny=(byte)(n>>8),nz=(byte)(n>>16);
                // Exact native NeoForge IVertexConsumerExtension.applyBakedNormals rule.
                float ax=nx/127f,ay=ny/127f,az=nz/127f;
                if(nx==0&&ny==0&&nz==0){ax=face[dir].getStepX();ay=face[dir].getStepY();az=face[dir].getStepZ();}
                nativeDecal.addVertex(x,y,z).setColor(0,0,0,0).setUv(0,0).setNormal(ax,ay,az);
                if(!cap.uv||cap.color!=0xffffffff||!Float.isFinite(cap.u)||!Float.isFinite(cap.v))
                    throw new AssertionError("native decal result missing/invalid");
                int a=Float.floatToRawIntBits(cap.u),b=Float.floatToRawIntBits(cap.v);
                raw.writeInt(a);raw.writeInt(b);key.append(Integer.toHexString(a)).append(':').append(Integer.toHexString(b)).append(';');
                // Existing projected shader sign/permutation as comparative diagnostic only.
                float[] approx=oldApprox(x,y,z,ax,ay,az);
                float diff=Math.max(Math.abs(approx[0]-cap.u),Math.abs(approx[1]-cap.v));max=Math.max(max,diff);
                if(diff>1e-5)approxUvMismatch++;
                if(texel(approx[0])!=texel(cap.u)||texel(approx[1])!=texel(cap.v))approxTexelMismatch++;
                verts++;checks+=4;
            }
            seen.add(key.toString());quad++;
        }
    }
    var r=Map.of("actualNativeOriginalQuads",quad,"actualNativeDecalVertices",verts,"exactNativeInputOutputChecks",checks,"uniqueProjectedQuadUVs",seen.size(),"priorApproxUvMismatch",approxUvMismatch,"priorApproxTexelMismatch",approxTexelMismatch,"priorApproxMaxAbsoluteUvError",max,"scope","Actual source native decal projection in identity local pose; per-quad source geometry base data; real world pose, texture addressing and gameplay break state still require native proof.");
    Files.writeString(out.resolve("native-crack-projection-proof.json"),new Gson().toJson(r));System.out.println(new Gson().toJson(r));
 }
}
