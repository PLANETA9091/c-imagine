import java.nio.file.*;
import java.util.*;
import com.google.gson.*;
import io.netty.buffer.Unpooled;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundMapItemDataPacket;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.maps.*;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData.MapPatch;
import net.minecraft.world.level.material.MapColor;

/** Native same-MapId sparse authoritative crack stage test.
 * Stages in this codec proof are controlled test inputs, not recorded mining.
 * The state IDs come directly from original native immutable source rows. */
public class NativeCrackEventWireProof {
    static final int BASE=192, SIDE=12, CORE=8, COUNT=512, SIZE=16384;
    static final int HEADER_GENERATION=128, HEADER_START=126, HEADER_CAP=132;
    static final int EVENT_HEADER=16, EVENT_BYTES=256, EVENT_START=SIZE-EVENT_BYTES;
    static final int CAP=(EVENT_BYTES-EVENT_HEADER)/6, CLEAR=10;
    static final int[] MAGIC={67,73,77,67,82,65,67,75};
    static int checks;
    static void check(boolean b,String why){checks++;if(!b)throw new AssertionError(why);}
    static final class Palette {
        final int[] colors=new int[BASE],symbols=new int[BASE],reverse=new int[256];
        Palette(){var c=new TreeMap<Integer,Integer>();for(int i=0;i<256;i++){int rgb=MapColor.getColorFromPackedId(i);if((rgb>>>24)==255)c.putIfAbsent(rgb&0xffffff,i);}
            if(c.size()<BASE)throw new IllegalStateException();Arrays.fill(reverse,-1);int i=0;
            for(var e:c.entrySet()){if(i==BASE)break;colors[i]=e.getKey();symbols[i]=e.getValue();reverse[symbols[i]]=i;i++;}}
        void put(byte[] a,int pos,int n,long v){if(v<0)throw new IllegalArgumentException("negative");for(int i=n-1;i>=0;i--){a[pos+i]=(byte)symbols[(int)(v%BASE)];v/=BASE;}if(v!=0)throw new IllegalArgumentException("extent");}
        long get(byte[] a,int pos,int n){long v=0;for(int i=0;i<n;i++){int q=reverse[a[pos+i]&255];if(q<0)throw new IllegalArgumentException("palette");v=v*BASE+q;}return v;}
        byte[] init(long gen){byte[] a=new byte[SIZE];Arrays.fill(a,(byte)symbols[0]);put(a,8,1,52);put(a,HEADER_START,2,EVENT_START);put(a,HEADER_CAP,2,EVENT_BYTES);generation(a,gen);for(int i=0;i<MAGIC.length;i++)put(a,EVENT_START+i,1,MAGIC[i]);put(a,EVENT_START+12,1,1);put(a,EVENT_START+13,2,CAP);for(int j=0;j<CAP;j++)row(a,j,0,0,CLEAR);return a;}
        void generation(byte[] a,long gen){put(a,HEADER_GENERATION,4,gen);put(a,EVENT_START+8,4,gen);}
        void row(byte[] a,int slot,int cell,int wire,int stage){if(slot<0||slot>=CAP||cell<0||cell>COUNT||wire<0||wire>77600||stage<0||stage>CLEAR||(cell==0&&(wire!=0||stage!=CLEAR))||(cell!=0&&wire==0))throw new IllegalArgumentException("row");int p=EVENT_START+EVENT_HEADER+slot*6;put(a,p,2,cell);put(a,p+2,3,wire);put(a,p+5,1,stage);}
        Map<Integer,Integer> stage(byte[] a,int[] raw){
            if(get(a,8,1)!=52||get(a,HEADER_START,2)!=EVENT_START||get(a,HEADER_CAP,2)!=EVENT_BYTES||get(a,HEADER_GENERATION,4)!=get(a,EVENT_START+8,4)||get(a,EVENT_START+12,1)!=1||get(a,EVENT_START+13,2)!=CAP)throw new IllegalArgumentException("page envelope");
            for(int i=0;i<MAGIC.length;i++)if(get(a,EVENT_START+i,1)!=MAGIC[i])throw new IllegalArgumentException("magic");
            Map<Integer,Integer> out=new TreeMap<>();BitSet seen=new BitSet(COUNT);
            for(int slot=0;slot<CAP;slot++){int p=EVENT_START+EVENT_HEADER+slot*6;int cell=(int)get(a,p,2),wire=(int)get(a,p+2,3),stage=(int)get(a,p+5,1);
                if(cell==0){if(wire!=0||stage!=CLEAR)throw new IllegalArgumentException("empty");continue;}
                if(cell>COUNT||wire<1||wire>77600||stage>CLEAR||seen.get(cell-1))throw new IllegalArgumentException("invalid/duplicate cell");
                seen.set(cell-1);if(stage<CLEAR){if(raw[cell-1]!=wire)throw new IllegalArgumentException("raw cell identity mismatch");out.put(cell-1,stage);}
            }return out;
        }
    }
    record Target(int cell,int wire,long generation,int stage){}
    static final class Sender {
        final Palette p;byte[] published;int[] raw;
        long gen;Map<Integer,Integer> slots=new HashMap<>();
        Sender(Palette p,int[] raw,long gen){this.p=p;this.raw=raw.clone();this.gen=gen;published=p.init(gen);}
        byte[] update(List<Target> targets){
            byte[] next=published.clone();var active=new LinkedHashMap<Integer,Target>();
            for(var t:targets){if(t.generation!=gen||t.cell<0||t.cell>=COUNT||t.wire!=raw[t.cell]||t.wire<=1||t.stage<0||t.stage>=CLEAR)throw new IllegalArgumentException("stale/wrong source target");
                active.merge(t.cell,t,(a,b)->a.stage>=b.stage?a:b);}
            if(active.size()>CAP)throw new IllegalArgumentException("event page overflow: fallback");
            var assignment=new HashMap<Integer,Integer>();BitSet used=new BitSet(CAP);
            for(int key:active.keySet())if(slots.containsKey(key)){int slot=slots.get(key);assignment.put(key,slot);used.set(slot);}
            for(int key:active.keySet())if(!assignment.containsKey(key)){int slot=used.nextClearBit(0);used.set(slot);assignment.put(key,slot);}
            for(int i=0;i<CAP;i++) {int q=EVENT_START+EVENT_HEADER+i*6;if(!used.get(i))p.put(next,q+5,1,CLEAR);}
            for(var e:active.entrySet()){var t=e.getValue();p.row(next,assignment.get(e.getKey()),t.cell+1,t.wire,t.stage);}
            // Remove inactive row only when reusing; clear stale cell slots before duplicate detection.
            for(int i=0;i<CAP;i++)if(!used.get(i)){int q=EVENT_START+EVENT_HEADER+i*6;int cell=(int)p.get(next,q,2);
                if(cell!=0&&assignment.containsKey(cell-1))p.row(next,i,0,0,CLEAR);}
            pending=assignment;pendingGeneration=gen;pendingRaw=raw.clone();pendingBytes=next.clone();return next;
        }
        Map<Integer,Integer> pending;long pendingGeneration;int[] pendingRaw;byte[] pendingBytes;
        void commit(byte[] next){if(pending==null||!Arrays.equals(pendingBytes,next))throw new IllegalArgumentException("unprepared/stale packet");published=next.clone();slots=pending;gen=pendingGeneration;raw=pendingRaw;pending=null;pendingRaw=null;pendingBytes=null;}
        byte[] replace(long newGeneration,int[] raw,List<Target> targets){
            if(newGeneration<=gen)throw new IllegalArgumentException("generation reuse");
            // Caller merges actual raw state delta and event generation in same native patch.
            var candidate=new Sender(p,raw,newGeneration);byte[] result=candidate.update(targets);pending=candidate.pending;pendingGeneration=newGeneration;pendingRaw=raw.clone();pendingBytes=result.clone();return result;
        }
    }
    static MapPatch diff(byte[] prev,byte[] next){
        int x0=128,y0=128,x1=-1,y1=-1;
        for(int i=0;i<SIZE;i++)if(prev[i]!=next[i]){int x=i%128,y=i/128;x0=Math.min(x,x0);x1=Math.max(x,x1);y0=Math.min(y,y0);y1=Math.max(y,y1);}
        if(x1<0)return null;int w=x1-x0+1,h=y1-y0+1;byte[] a=new byte[w*h];for(int y=0;y<h;y++)System.arraycopy(next,(y0+y)*128+x0,a,y*w,w);
        return new MapPatch(x0,y0,w,h,a);
    }
    static int transmit(MapId id,MapItemSavedData target,MapPatch patch){
        var packet=new ClientboundMapItemDataPacket(id,(byte)0,true,Optional.empty(),Optional.of(patch));
        var b0=Unpooled.buffer();var b=new RegistryFriendlyByteBuf(b0,RegistryAccess.EMPTY);
        try{ClientboundMapItemDataPacket.STREAM_CODEC.encode(b,packet);var decoded=ClientboundMapItemDataPacket.STREAM_CODEC.decode(b);
            check(decoded.mapId().equals(id)&&decoded.locked()&&decoded.decorations().isEmpty(),"native map identity");check(b.readableBytes()==0,"native packet consumed");decoded.applyToMap(target);return patch.mapColors().length;
        }finally{b0.release();}
    }
    static void rejects(Runnable x){try{x.run();throw new AssertionError("invalid accepted");}catch(IllegalArgumentException ex){checks++;}}
    static int coreIndex(int x,int y,int z){return ((y*8)+z)*8+x;}
    public static void main(String[] args)throws Exception{ try{run(args);}catch(Throwable e){e.printStackTrace(System.err);Files.writeString(Path.of(args[1]+".error"),e.toString()+"\n"+Arrays.toString(e.getStackTrace()));System.exit(1);}}
    static void run(String[] args)throws Exception{
        net.minecraft.SharedConstants.tryDetectVersion();net.minecraft.server.Bootstrap.bootStrap();
        var rows=JsonParser.parseString(Files.readString(Path.of(args[0]))).getAsJsonArray();
        check(rows.size()==1728,"original source raw rows");int[] raw=new int[COUNT];int[] xyz0=rows.get(0).getAsJsonArray().asList().subList(0,3).stream().mapToInt(JsonElement::getAsInt).toArray();
        for(var item:rows){var r=item.getAsJsonArray();int x=r.get(0).getAsInt()-xyz0[0]-2,y=r.get(1).getAsInt()-xyz0[1],z=r.get(2).getAsInt()-xyz0[2]-2;
            if(x>=0&&x<8&&y>=0&&y<8&&z>=0&&z<8)raw[coreIndex(x,y,z)]=r.get(3).getAsInt();}
        check(Arrays.stream(raw).noneMatch(x->x<=0),"actual known 8-cube subvolume all512");
        int cell=-1;for(int i=0;i<COUNT;i++)if(raw[i]>1){cell=i;break;}check(cell>=0,"actual non-air target");final int targetCell=cell;
        var p=new Palette();var s=new Sender(p,raw,1);var id=new MapId(2150552);var receiver=MapItemSavedData.createForClient((byte)0,true,Level.OVERWORLD);
        transmit(id,receiver,new MapPatch(0,0,128,128,s.published));check(p.stage(receiver.colors,raw).isEmpty(),"initial no stage");
        int wire=raw[cell];int first=-1,maxStageBytes=0;
        for(int stage=0;stage<10;stage++){var next=s.update(List.of(new Target(cell,wire,1,stage)));var patch=diff(s.published,next);int n=transmit(id,receiver,patch);
            if(stage==0)first=n;else{check(n==1,"one native map texel each stage");maxStageBytes=Math.max(maxStageBytes,n);}s.commit(next);check(p.stage(receiver.colors,raw).equals(Map.of(cell,stage)),"native stage "+stage);}
        check(diff(s.published,s.update(List.of(new Target(cell,wire,1,9))))==null,"unchanged event no packet");
        var stop=s.update(List.of());int cleared=transmit(id,receiver,diff(s.published,stop));s.commit(stop);
        check(cleared==1&&p.stage(receiver.colors,raw).isEmpty(),"one texel native abort clear");
        var x=s.update(List.of(new Target(cell,wire,1,2),new Target(cell,wire,1,5)));transmit(id,receiver,diff(s.published,x));s.commit(x);check(p.stage(receiver.colors,raw).equals(Map.of(cell,5)),"max stage per cell");
        var next=s.replace(2,raw,List.of());check(s.gen==1,"generation not committed before native send");var patch=diff(s.published,next);int replace=transmit(id,receiver,patch);s.commit(next);check(p.stage(receiver.colors,raw).isEmpty(),"same-state replacement clears old stage atomically");
        rejects(()->s.update(List.of(new Target(targetCell,wire,1,9))));
        rejects(()->s.update(List.of(new Target(targetCell,1,2,4))));
        rejects(()->s.commit(new byte[SIZE]));
        var partial=receiver.colors.clone();p.put(partial,HEADER_GENERATION,4,3);rejects(()->p.stage(partial,raw));
        byte[] bad=receiver.colors.clone();p.row(bad,0,cell+1,wire==1?2:1,4);rejects(()->p.stage(bad,raw));
        int[] denseRaw=raw.clone();Arrays.fill(denseRaw,wire);var denseNext=s.replace(3,denseRaw,List.of());transmit(id,receiver,diff(s.published,denseNext));s.commit(denseNext);var dense=new ArrayList<Target>();for(int i=0;i<CAP+1;i++)dense.add(new Target(i,denseRaw[i],3,5));rejects(()->s.update(dense));
        var many=s.update(dense.subList(0,CAP));transmit(id,receiver,diff(s.published,many));s.commit(many);check(p.stage(receiver.colors,denseRaw).size()==CAP,"full capacity no omission");
        var churn=new ArrayList<Target>();for(int i=20;i<60;i++)churn.add(new Target(i,denseRaw[i],3,i%10));var c=s.update(churn);transmit(id,receiver,diff(s.published,c));s.commit(c);check(p.stage(receiver.colors,denseRaw).size()==CAP,"stable slot churn no duplicate");
        var newcomer=MapItemSavedData.createForClient((byte)0,true,Level.OVERWORLD);transmit(id,newcomer,new MapPatch(0,0,128,128,s.published));check(p.stage(newcomer.colors,denseRaw).equals(p.stage(receiver.colors,denseRaw)),"join exact stage");
        var report=new JsonObject();report.addProperty("checks",checks);report.addProperty("actualNativeSourceRows",rows.size());report.addProperty("actualCoreKnownRows",COUNT);report.addProperty("actualWireId",wire);report.addProperty("syntheticStageInputs",true);report.addProperty("syntheticDenseCapacityTest",true);report.addProperty("eventPageBytes",EVENT_BYTES);report.addProperty("capacity",CAP);report.addProperty("firstPatchBytes",first);report.addProperty("incrementPatchBytes",maxStageBytes);report.addProperty("abortPatchBytes",cleared);report.addProperty("sameStateReplacementPatchBytes",replace);report.addProperty("nativeMapId",id.toString());Files.writeString(Path.of(args[1]),new GsonBuilder().setPrettyPrinting().create().toJson(report)+"\n");System.out.println(report);
    }
}
