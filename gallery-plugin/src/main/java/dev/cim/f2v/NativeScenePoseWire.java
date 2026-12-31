package dev.cim.f2v;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Values-only original scene transforms. Source raw binary64 is preserved
 * in the authority graph. Lower only admitted source endpoints to the existing
 * stock native ABI5 row; client applies the source transform to local geometry.
 * No renderer, physics simulation, selected mesh, or per-frame server vertices.
 * The present stock ABI5 proof admits root/current or exact held source poses;
 * parent-local nodes are retained in IR, not mislabeled as root world poses.
 */
public final class NativeScenePoseWire {
    private static final long U32=0xffffffffL;
    private static final int[] GUARD={191,42,157,83,3,179,62,7};
    public enum Operation {SOURCE_HEADLESS_PHYSICAL_F32, SOURCE_RENDER_HELD_F64}
    public enum Space {WORLD_ROOT, PARENT_SOURCE_PLOT}
    public record Vec(double x,double y,double z) {
        public Vec {finite(x);finite(y);finite(z);}
        public double[] values(){return new double[]{x,y,z};}
        public Vec minus(Vec q){return new Vec(x-q.x,y-q.y,z-q.z);}
        public Vec plus(Vec q){return new Vec(x+q.x,y+q.y,z+q.z);}
    }
    public record Quat(double x,double y,double z,double w) {
        public Quat {finite(x);finite(y);finite(z);finite(w);if(Math.abs(x*x+y*y+z*z+w*w-1)>5e-7)throw new IllegalArgumentException("Unqualified original quaternion norm");}
        public double[] values(){return new double[]{x,y,z,w};}
    }
    public record Pose(Vec position,Quat rotation,Vec scale,Vec pivot) {
        public Pose {Objects.requireNonNull(position);Objects.requireNonNull(rotation);Objects.requireNonNull(scale);Objects.requireNonNull(pivot);if(scale.x<=0||scale.y<=0||scale.z<=0)throw new IllegalArgumentException("Singular original scene basis");}
        public byte[] nativeBinary64LE(){var b=ByteBuffer.allocate(104).order(ByteOrder.LITTLE_ENDIAN);for(double[] values:List.of(position.values(),rotation.values(),scale.values(),pivot.values()))for(double v:values)b.putLong(Double.doubleToRawLongBits(v));return b.array();}
    }
    public record Basis(UUID scene,UUID parent,Space space,Vec nativePlotOrigin) {
        public Basis {Objects.requireNonNull(scene);Objects.requireNonNull(space);Objects.requireNonNull(nativePlotOrigin);if((space==Space.WORLD_ROOT)!=(parent==null)||scene.equals(parent))throw new IllegalArgumentException("Original scene ownership mismatch");}
    }
    public record SourcePair(Basis basis,long alias,long geometryRevision,long sourceTick0,long sourceTick1,
                             Operation operation,Pose previous,Pose current,String sourceGenerationSha256,
                             String sourceBindingSha256,String sourceReceiptSha256) {
        public SourcePair {Objects.requireNonNull(basis);Objects.requireNonNull(operation);Objects.requireNonNull(previous);Objects.requireNonNull(current);digest(sourceGenerationSha256);digest(sourceBindingSha256);digest(sourceReceiptSha256);
            if(alias<=0||alias>=U32||geometryRevision<=0||geometryRevision>U32||sourceTick0<0||sourceTick1<sourceTick0||sourceTick1>U32)throw new IllegalArgumentException("Original source pose identity/tick domain");
            if(operation==Operation.SOURCE_RENDER_HELD_F64&&(!Arrays.equals(previous.nativeBinary64LE(),current.nativeBinary64LE())||sourceTick0!=sourceTick1))throw new IllegalArgumentException("Held source pose is not exact same native endpoint");
            if(operation==Operation.SOURCE_HEADLESS_PHYSICAL_F32)for(Pose p:List.of(previous,current))for(double n:p.rotation.values())if((double)(float)n!=n)throw new IllegalArgumentException("Source raw physical F32 provenance mismatch");
        }
    }
    public static long[] lowerRootWords(SourcePair source){
        if(source.basis.space!=Space.WORLD_ROOT)throw new IllegalArgumentException("Stock ABI5 parent-local composition not admitted");
        long[] w=new long[48];w[0]=0x43494d53;w[1]=1;w[2]=source.alias;w[3]=U32;w[4]=source.geometryRevision;w[5]=source.sourceTick0;w[7]=source.sourceTick1;
        w[9]=source.operation==Operation.SOURCE_RENDER_HELD_F64?0xf03:0xa01;w[10]=U32;w[11]=leWord(source.sourceGenerationSha256,0);
        lowerPose(source.previous,source.basis.nativePlotOrigin,w,12);lowerPose(source.current,source.basis.nativePlotOrigin,w,28);
        w[44]=leWord(source.sourceReceiptSha256,0);w[45]=leWord(source.sourceReceiptSha256,4);w[46]=leWord(source.sourceBindingSha256,0);
        if(w[11]==0||w[46]==0)throw new IllegalArgumentException("Unbound source generation or scene");long h=0x811c9dc5L;for(int i=0;i<47;i++)h=((h^w[i])*0x01000193L)&U32;w[47]=h;return w;
    }
    private static void lowerPose(Pose p,Vec origin,long[] w,int off){
        if(p.scale.x!=1||p.scale.y!=1||p.scale.z!=1)throw new IllegalArgumentException("Stock moving unit-scale source capability");
        double[] pos=p.position.values(),pivot=p.pivot.minus(origin).values(),rot=p.rotation.values();
        for(int i=0;i<3;i++){double intPart=Math.floor(pos[i]);double limit=i==1?4096:30000000;if(intPart< -limit||intPart>limit||Math.abs(pivot[i])>32768)throw new IllegalArgumentException("Stock moving coordinate domain");w[off+i]=Integer.toUnsignedLong((int)intPart);w[off+3+i]=f32(pos[i]-intPart);w[off+10+i]=f32(1);w[off+13+i]=f32(pivot[i]);}
        for(int i=0;i<4;i++)w[off+6+i]=f32(rot[i]);
    }
    public static byte[] encodeRoot(SourcePair source,byte[] actualMapPalette){
        if(actualMapPalette.length!=192)throw new IllegalArgumentException("Original stock palette length");boolean[] seen=new boolean[256];for(byte b:actualMapPalette){if(seen[b&255])throw new IllegalArgumentException("Original stock palette not bijective");seen[b&255]=true;}
        long[] w=lowerRootWords(source);byte[] out=new byte[256];for(int i=0;i<8;i++){out[i]=actualMapPalette[GUARD[i]];out[248+i]=actualMapPalette[GUARD[7-i]];}
        for(int i=0;i<48;i++){long v=w[i];for(int j=4;j>=0;j--){out[8+5*i+j]=actualMapPalette[(int)(v%192)];v/=192;}}return out;
    }
    // Native source JOML quaternion rotation matrix uses raw quaternion
    // squared terms (norm² scaling for a widened non-unit source input).
    // Do not normalize native headless physical endpoints or normalize the
    // transformed ray. No server path needs to call this oracle at runtime.
    public static Vec nativePoint(Pose p,Vec v){
        Vec a=v.minus(p.pivot);double x=a.x*p.scale.x,y=a.y*p.scale.y,z=a.z*p.scale.z;
        var q=p.rotation;double xx=q.x*q.x,yy=q.y*q.y,zz=q.z*q.z,ww=q.w*q.w;
        return new Vec((ww+xx-yy-zz)*x+2*(q.x*q.y-q.w*q.z)*y+2*(q.x*q.z+q.w*q.y)*z+p.position.x,
                2*(q.x*q.y+q.w*q.z)*x+(ww-xx+yy-zz)*y+2*(q.y*q.z-q.w*q.x)*z+p.position.y,
                2*(q.x*q.z-q.w*q.y)*x+2*(q.y*q.z+q.w*q.x)*y+(ww-xx-yy+zz)*z+p.position.z);
    }
    private static long f32(double x){float f=(float)x;if(!Float.isFinite(f))throw new IllegalArgumentException("Original source float overflow");return Integer.toUnsignedLong(Float.floatToRawIntBits(f));}
    private static long leWord(String digest,int index){return Integer.toUnsignedLong(ByteBuffer.wrap(HexFormat.of().parseHex(digest),index,4).order(ByteOrder.LITTLE_ENDIAN).getInt());}
    private static void finite(double v){if(!Double.isFinite(v))throw new IllegalArgumentException("Nonfinite source original pose");}
    private static void digest(String s){if(s==null||!s.matches("[0-9a-f]{64}"))throw new IllegalArgumentException("Source pose SHA256 identity");}
}
