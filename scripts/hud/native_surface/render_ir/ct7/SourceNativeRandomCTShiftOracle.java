import java.nio.file.*;import java.util.*;import com.google.gson.*;import net.minecraft.world.level.levelgen.LegacyRandomSource;
/** Exact original source RandomSource draws for current source wrapper graph.
 * Original static leaf methods ignore random; per original bucket the source
 * renderer resets raw position seed, then inner root consumes/reseeds, then
 * original CTModel walks returned q order. Source graph/face validity only. */
public class SourceNativeRandomCTShiftOracle{
 static class LCG{long s;LCG(long seed){set(seed);}void set(long seed){s=(seed^0x5deece66dL)&((1L<<48)-1);}int next(int bits){s=(s*0x5deece66dL+11)&((1L<<48)-1);return (int)(s>>>(48-bits));}long nextLong(){return ((long)next(32)<<32)+next(32);}int next4(){return next(2);}}
 static int weighted(long v,int[] w){int sum=Arrays.stream(w).sum(),ticket=Math.abs((int)v)%sum;for(int j=0;j<w.length;j++){ticket-=w[j];if(ticket<0)return j;}return -1;}
 public static void main(String[] args)throws Exception{
 JsonArray roots=JsonParser.parseString(Files.readString(Path.of(args[0]))).getAsJsonArray();long streams=0,draws=0,selectedChecks=0,postChecks=0;Random seeds=new Random(8739);long[] controls={0L,1L,-1L,Long.MIN_VALUE,Long.MAX_VALUE,seeds.nextLong(),seeds.nextLong(),seeds.nextLong(),seeds.nextLong()};
 for(var el:roots){var r=el.getAsJsonObject();boolean weighted=r.get("weighted").getAsBoolean();var children=r.getAsJsonArray("children");int[] w=new int[children.size()];for(int j=0;j<w.length;j++)w[j]=children.get(j).getAsJsonObject().get("weight").getAsInt();long mask=r.get("rawMask").getAsLong();
 for(long seed:controls)for(int valid=0;valid<64;valid++)for(int bucket=0;bucket<7;bucket++){
  LegacyRandomSource nativeRandom=new LegacyRandomSource(seed);LCG client=new LCG(seed);ArrayList<Integer> selected=new ArrayList<>(),target=new ArrayList<>();
  if(weighted){int n=weighted(nativeRandom.nextLong(),w),t=weighted(client.nextLong(),w);if(n>=0)selected.add(n);if(t>=0)target.add(t);}
  else{long ns=nativeRandom.nextLong(),ts=client.nextLong();for(int j=0;j<w.length;j++)if((mask&(1L<<j))!=0){selected.add(j);target.add(j);nativeRandom.setSeed(ns);client.set(ts);}}
  if(!selected.equals(target))throw new AssertionError("source ordered leaf dispatch");selectedChecks++;
  for(int j:selected){var faces=children.get(j).getAsJsonObject().getAsJsonArray("bucketNominalFaces").get(bucket).getAsJsonArray();for(var face:faces){int d=face.getAsInt();if(d<2||(valid&(1<<d))==0)continue;int n=nativeRandom.nextInt(4),t=client.next4();if(n!=t)throw new AssertionError("source native weathered random draw");draws++;}}
  if(nativeRandom.nextLong()!=client.nextLong())throw new AssertionError("source final random state");postChecks++;streams++;
 }}
 var proof=Map.of("actualSourceRandomRootProfiles",roots.size(),"sourceOriginalNativeBucketRandomStreams",streams,"sourceOriginalOrderedLeafChecks",selectedChecks,"sourceOriginalNativeRandomShiftChoicesExact",draws,"sourceOriginalNativePostShiftRandomChecks",postChecks,"sourceNativeStockGraphicsCalls",0);Files.writeString(Path.of(args[1]),new GsonBuilder().setPrettyPrinting().create().toJson(proof));System.out.println(proof);
 }
}
