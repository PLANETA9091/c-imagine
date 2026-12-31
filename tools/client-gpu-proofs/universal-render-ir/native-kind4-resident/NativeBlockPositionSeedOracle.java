import java.nio.file.*;import java.util.*;import java.io.*;import java.security.*;
import net.minecraft.util.Mth;
import com.google.gson.Gson;
/** Exact original source default position seed vs authored GLSL330 uint limbs.
 * Actual source native Mth.getSeed original CPU method; no source game launch. */
public final class NativeBlockPositionSeedOracle {
 record U(int lo,int hi){}
 static U sign(int n){return new U(n,n<0?-1:0);}
 static U mul32(int a,int b){int a0=a&65535,a1=a>>>16,b0=b&65535,b1=b>>>16,p00=a0*b0,p01=a0*b1,p10=a1*b0,p11=a1*b1,mid=(p00>>>16)+(p01&65535)+(p10&65535);return new U((p00&65535)|(mid<<16),p11+(p01>>>16)+(p10>>>16)+(mid>>>16));}
 static U mul(U a,U b){U p=mul32(a.lo,b.lo);return new U(p.lo,p.hi+a.lo*b.hi+a.hi*b.lo);}
 static U add(U a,U b){int lo=a.lo+b.lo;return new U(lo,a.hi+b.hi+(Integer.compareUnsigned(lo,a.lo)<0?1:0));}
 static U xor(U a,U b){return new U(a.lo^b.lo,a.hi^b.hi);}
 static long shader(int x,int y,int z){U l=xor(xor(sign(x*3129871),mul(sign(z),new U(116129781,0))),sign(y));U r=add(mul(mul(l,l),new U(42317861,0)),mul(l,new U(11,0)));return ((long)(r.hi>>16)<<32)|Integer.toUnsignedLong((r.lo>>>16)|(r.hi<<16));}
 static void check(int x,int y,int z){long exp=Mth.getSeed(x,y,z),act=shader(x,y,z);if(exp!=act)throw new IllegalStateException("original position seed mismatch "+x+","+y+","+z+" native "+exp+" shader "+act);}
 static String sourceHash(Class<?> c)throws Exception{try(var in=c.getResourceAsStream("/"+c.getName().replace('.','/')+".class")){return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(in.readAllBytes()));}}
 public static void main(String[] args)throws Exception{Random r=new Random(0x43494dL);int checks=0;int[] coords={Integer.MIN_VALUE,Integer.MAX_VALUE,-30000000,30000000,-4096,4096,-1,0,1,2,3};for(int x:coords)for(int y:coords)for(int z:coords){check(x,y,z);checks++;}for(int i=0;i<131072;i++){check(r.nextInt(),r.nextInt(),r.nextInt());checks++;}for(int i=0;i<131072;i++){check(r.nextInt(60000001)-30000000,r.nextInt(8193)-4096,r.nextInt(60000001)-30000000);checks++;}
  check(5,100,-12);check(9,100,-12);checks+=2;var j=new LinkedHashMap<String,Object>();j.put("scope","Actual original source Mth.getSeed CPU method and authored GLSL330 exact uint limb emulation; only default source seed recipe, virtual block seed overrides remain unbound until source class dispatch qualified. No target GPU or world rendering claim.");j.put("sourceDefaultPositionSeedControls",checks);j.put("sourceMthClassSHA256",sourceHash(Mth.class));j.put("sourceDefaultBlockBehaviourClassSHA256",sourceHash(net.minecraft.world.level.block.state.BlockBehaviour.class));j.put("sourceFixturePositionSeedWall",Long.toString(Mth.getSeed(5,100,-12)));j.put("sourceFixturePositionSeedAsurine",Long.toString(Mth.getSeed(9,100,-12)));j.put("graphicsInvocations",0);Files.writeString(Path.of(args[0]),new Gson().toJson(j));System.out.println("actual original position seed controls "+checks);}
}
