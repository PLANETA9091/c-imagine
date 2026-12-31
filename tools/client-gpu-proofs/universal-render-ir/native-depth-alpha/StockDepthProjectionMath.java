import com.google.gson.Gson;
import org.joml.Matrix4f;
import java.nio.file.*;
import java.util.*;
public class StockDepthProjectionMath{
 public static void main(String[] args)throws Exception{
  // Exactly stock Projection.getMatrix invokes setPerspective(fovRadians,
  // width/height,zFar,zNear,device.isZZeroToOne()). Use actual stock JOML
  // with observed original private source 70deg,720x405,.05–128 control.
  Map<String,Object> m=new LinkedHashMap<>();
  for(boolean z:new boolean[]{false,true}){
   Matrix4f p=new Matrix4f().setPerspective(70f*0.017453292f,720f/405f,128f,.05f,z);
   float[] a=p.get(new float[16]);int[] v=new int[16];for(int i=0;i<16;i++)v[i]=Float.floatToRawIntBits(a[i]);m.put(z?"zeroToOne":"minusOneToOne",v);
  }
  Files.writeString(Path.of(args[0]),new Gson().toJson(m));
 }
}
