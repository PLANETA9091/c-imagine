import java.nio.file.*;
import java.util.*;
import com.google.gson.*;
import net.minecraft.world.level.levelgen.LegacyRandomSource;

/** Actual installed native RandomSource oracle vs compact source selector and schedule. */
public class SourceNativeGikCTRandomOracle {
    static int rd(byte[] b,int at,int n){int v=0;for(int i=0;i<n;i++)v=v*192+(b[at+i]&255);return v;}
    static JsonArray list(Path p)throws Exception{return JsonParser.parseString(Files.readString(p)).getAsJsonArray();}
    static int bucket(String x){return List.of("down","up","north","south","west","east","unculled").indexOf(x);}
    static class LCG {
        long a,b,c;
        LCG(long seed){a=(seed^0x5deece66dL)&65535;b=((seed^0x5deece66dL)>>>16)&65535;c=((seed^0x5deece66dL)>>>32)&65535;}
        int next(){
            long p=a*58989+11,q=a*57068,r=b*58989;
            long y=(q&65535)+(r&65535)+(p>>>16);
            long z=(a*5&65535)+(b*57068&65535)+(c*58989&65535)+(q>>>16)+(r>>>16)+(y>>>16);
            a=p&65535;b=y&65535;c=z&65535;return (int)((c<<16)|b);
        }
        long nextLong(){return ((long)next()<<32)+next();}
    }
    static int choose(long v,int[] w){
        int sum=Arrays.stream(w).sum(),ticket=Math.abs((int)v)%sum;
        for(int i=0;i<w.length;i++){ticket-=w[i];if(ticket<0)return i;}
        return -1;
    }
    static JsonObject obj(Path p)throws Exception{return JsonParser.parseString(Files.readString(p)).getAsJsonObject();}
    static int num(JsonObject x,String key){return x.get(key).getAsInt();}
    public static void main(String[] args)throws Exception{
        Path roots=Path.of(args[0]),sel=Path.of(args[1]),schedule=Path.of(args[2]),graph=Path.of(args[3]);
        byte[] sb=Files.readAllBytes(sel.resolve("source-compact-selector.optical-symbols.u8")),cb=Files.readAllBytes(schedule.resolve("source-random-schedule.optical-symbols.u8"));
        Map<Integer,JsonObject> sd=new HashMap<>(),cd=new HashMap<>();
        for(var e:list(sel.resolve("source-selector-directory.json"))){var o=e.getAsJsonObject();sd.put(num(o,"sourceRawState"),o);}
        for(var e:list(schedule.resolve("source-random-schedule-directory.json"))){var o=e.getAsJsonObject();cd.put(num(o,"sourceRawState"),o);}
        Map<Integer,JsonObject> leafs=new HashMap<>();
        for(String l:Files.readAllLines(roots.resolve("source-neutral-random-leaf-programs.jsonl"))){var q=JsonParser.parseString(l).getAsJsonObject();leafs.put(num(q,"sourceLeafIdentity"),q);}
        JsonObject g=obj(graph),nodes=g.getAsJsonObject("sourceObjectNodes"),states=g.getAsJsonObject("sourceNativeStateRoots");
        int rootCount=0;long stream=0,draws=0,choices=0,postChecks=0;
        var rng=new Random(41231);
        for(var entry:list(roots.resolve("source-raw-random-root-bindings.json"))){
            var root=entry.getAsJsonObject();int state=num(root,"sourceRawState");var sr=states.getAsJsonObject(""+state);
            int rid=num(sr,"sourceRootResourceId");var nativeRoot=nodes.getAsJsonObject(""+rid);
            int so=num(sd.get(state),"offset"),co=num(cd.get(state),"offset");
            int op=rd(sb,so+5,1),children=rd(sb,so+6,1),mask=rd(sb,so+11,3),nq=rd(cb,co+8,1);
            if(rd(sb,so+8,3)!=state||rd(cb,co+5,3)!=state)throw new AssertionError("raw state");
            boolean weighted=nativeRoot.get("operator").getAsString().equals("ordered_weighted_child");
            int[] weights=new int[children],nativeWeights=new int[children],ids=new int[children];
            var sourceChildren=nativeRoot.getAsJsonArray("orderedChildren");
            long nativeMask=weighted?0:sr.getAsJsonObject("sourceStaticNativeSelectorCacheMasks").getAsJsonArray(""+rid).get(0).getAsLong();
            for(int j=0;j<children;j++){
                var ch=sourceChildren.get(j).getAsJsonObject();ids[j]=num(ch,"sourceChildId");
                nativeWeights[j]=weighted?num(ch,"weight"):1;weights[j]=rd(sb,so+18+3*j,1);
                if(rd(sb,so+16+3*j,1)!=j+1||rd(sb,so+17+3*j,1)!=0&&rd(sb,so+17+3*j,1)!=8)throw new AssertionError("source ordered layer");
            }
            if(weighted!=(op==3)||mask!=nativeMask||!Arrays.equals(weights,nativeWeights))throw new AssertionError("original root graph");
            long[] seeds={0,1,-1,Long.MIN_VALUE,Long.MAX_VALUE,rng.nextLong(),rng.nextLong(),rng.nextLong(),rng.nextLong()};
            for(long seed:seeds)for(int valid=0;valid<64;valid++)for(int buck=0;buck<7;buck++){
                LegacyRandomSource nativeRand=new LegacyRandomSource(seed);LCG client=new LCG(seed);
                int active=0,actual=0;
                long ns=nativeRand.nextLong(),cs=client.nextLong();
                if(weighted){actual=1<<choose(ns,nativeWeights);active=1<<choose(cs,weights);}
                else{actual=(int)nativeMask;active=mask;nativeRand.setSeed(ns);client=new LCG(cs);}
                if(active!=actual)throw new AssertionError("source selected root");choices++;
                List<Integer> expected=new ArrayList<>(),got=new ArrayList<>();
                for(int j=0;j<children;j++)if((actual&(1<<j))!=0){
                    var qs=leafs.get(ids[j]).getAsJsonArray("sourceQMaterialBinding");
                    for(int i=0;i<qs.size();i++){var q=qs.get(i).getAsJsonObject();int face=num(q,"sourceNominalFace");
                        if(bucket(q.get("sourceNativeBucket").getAsString())==buck&&face>=2&&(valid&(1<<face))!=0)
                            expected.add((j<<10)|(i<<2)|nativeRand.nextInt(4));
                    }
                }
                for(int i=0;i<nq;i++){
                    int leaf=rd(cb,co+9+3*i,1)-1,face=rd(cb,co+10+3*i,1),q=rd(cb,co+11+3*i,1);
                    int nominal=face&7;
                    if((face>>>3)==buck&&(active&(1<<leaf))!=0&&nominal>=2&&(valid&(1<<nominal))!=0)
                        got.add((leaf<<10)|(q<<2)|(client.next()>>>30));
                }
                if(!got.equals(expected))throw new AssertionError("native source scheduled draws state "+state);draws+=got.size();
                if(nativeRand.nextLong()!=client.nextLong())throw new AssertionError("native original next source state");postChecks++;stream++;
            }
            rootCount++;
        }
        System.out.printf("{\"sourceActualOriginalRoots\":%d,\"nativeSourceBucketStreams\":%d,\"exactSourceSelectedRootChecks\":%d,\"exactSourceRandomChoiceControls\":%d,\"exactPostSourceRNGControls\":%d,\"nativeGraphicsExecuted\":false}%n",rootCount,stream,choices,draws,postChecks);
    }
}
