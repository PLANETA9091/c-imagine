package dev.cim.renderir;
import java.lang.invoke.*;
import java.lang.reflect.*;
import java.nio.file.*;
import java.nio.*;
import java.util.*;
import sun.misc.Unsafe;
/** Original source native interpolation method oracle against portable integer
 * emulation. No original source code/assets in this authored proof. The
 * original private native method has no resource/world object dependencies. */
public final class NativeTextureInterpolationProof {
 static final long ONE=1L<<53;
 static long round53(long x){if(x==0)return 0;int shift=Math.max(0,63-Long.numberOfLeadingZeros(x)-52);if(shift==0)return x;long mask=(1L<<shift)-1,rem=x&mask,half=1L<<(shift-1),q=x>>>shift;if(rem>half||(rem==half&&(q&1)!=0))q++;return q<<shift;}
 static int exact(long q,int a,int b){return(int)(round53(round53(q*a)+round53((ONE-q)*b))>>>53);}
 public static void main(String[] args)throws Throwable{
  Class<?> src=Class.forName("net.minecraft.client.renderer.texture.SpriteContents$InterpolationData",false,NativeTextureInterpolationProof.class.getClassLoader());Field f=Unsafe.class.getDeclaredField("theUnsafe");f.setAccessible(true);Object receiver=((Unsafe)f.get(null)).allocateInstance(src);MethodHandle h=MethodHandles.privateLookupIn(src,MethodHandles.lookup()).findVirtual(src,"mix",MethodType.methodType(int.class,double.class,int.class,int.class)).bindTo(receiver);
  var durations=Arrays.stream(args[1].split(",")).mapToInt(Integer::parseInt).distinct().sorted().toArray();int count=0;for(int d:durations){if(d<=0||d>511)throw new IllegalArgumentException("duration domain");count+=d;}
  ByteBuffer wire=ByteBuffer.allocate(16+8*durations.length+8*count).order(ByteOrder.LITTLE_ENDIAN);wire.putInt(0x43494d42).putInt(1).putInt(durations.length).putInt(count);int offset=0;for(int d:durations){wire.putInt(d).putInt(offset);offset+=d;}
  long checks=0,integerBoundary=0,originalOneLess=0;for(int d:durations){for(int e=0;e<d;e++){
   double weight=1.0-(double)e/(double)d;long q=(long)Math.scalb(weight,53);if(Math.scalb((double)q,-53)!=weight||Math.scalb((double)(ONE-q),-53)!=1.0-weight)throw new AssertionError("source weight not exact denominator2^53");wire.putInt((int)q).putInt((int)(q>>>32));
   for(int a=0;a<256;a++)for(int b=0;b<256;b++){
    int actual=(int)h.invokeExact(weight,a,b);int ideal=(a*(d-e)+b*e)/d;int denom=(a*(d-e)+b*e)%d;int got=denom==0?exact(q,a,b):ideal;if(got!=actual)throw new AssertionError("source native mix mismatch "+d+" "+e+" "+a+" "+b);checks++;if(denom==0)integerBoundary++;if(actual==ideal-1)originalOneLess++;else if(actual!=ideal)throw new AssertionError("source integer deviation");
   }
  }}Files.write(Path.of(args[0]),wire.array());System.out.printf("PASS original native texture interpolation method controls=%d exactIntegerBoundary=%d nativeOneLessThanRational=%d actualDurations=%d exactWeights=%d\n",checks,integerBoundary,originalOneLess,durations.length,count);
 }
}
