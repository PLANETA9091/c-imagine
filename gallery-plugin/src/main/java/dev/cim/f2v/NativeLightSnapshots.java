package dev.cim.f2v;

import org.bukkit.Bukkit;
import org.bukkit.ChunkSnapshot;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import java.io.*;
import java.util.*;
import java.util.regex.*;

/**
 * Source-state snapshot staging for the opt-in headless native light seam.
 * Capture true Paper world and original CIM state markers together on the
 * main thread, refuse unknown/mismatched carriers, then encode immutable
 * snapshots on a bounded worker. The original source registry will reject
 * unknown target-version vanilla states; do not silently substitute air.
 *
 * Revision ownership and stale check before network send are required at
 * the caller (not provided by this diagnostic snapshot class).
 */
final class NativeLightSnapshots {
    private static final Pattern MARKER=Pattern.compile("(bs|disp|door)_(-?\\d+)_(-?\\d+)_(-?\\d+)");
    private record Pos(int x,int y,int z){}
    private record Column(int cx,int cz,ChunkSnapshot snapshot,Map<Pos,String> states,Map<Pos,String> displays,Map<Pos,String> doors,List<NativeDynamicActionReceipt.Observation> actionObservations){}
    record Encoded(NativeLightWire.Field field,long revision,List<NativeLightWire.Column> columns,List<NativeLightWire.SamplePos> samples,boolean sampleCapacityExceeded,List<NativeLightWire.SamplePos> displayCenters,Map<NativeLightWire.SamplePos,String> barrierDisplayStates,List<NativeLightWire.ActionColumn> actionColumns){}
    static final class Immutable {
        final NativeLightWire.Field field;
        final long revision;
        private final List<Column> columns;
        private final Map<String,String> nativeCarriers;
        private final boolean originalActionContext;
        Immutable(NativeLightWire.Field field,long revision,List<Column> columns,Map<String,String> nativeCarriers,boolean originalActionContext){
            this.field=field;this.revision=revision;this.columns=List.copyOf(columns);this.nativeCarriers=Map.copyOf(nativeCarriers);
            this.originalActionContext=originalActionContext;
        }
        Encoded encode()throws IOException{
            var output=new ArrayList<NativeLightWire.Column>();
            var actionColumns=new ArrayList<NativeLightWire.ActionColumn>();
            for(var c:columns){
                var sections=new ArrayList<byte[]>();
                for(int y=field.minY();y<field.minY()+field.height();y+=16)sections.add(encodeSection(c,y,nativeCarriers));
                var col=new NativeLightWire.Column(c.cx,c.cz,List.copyOf(sections));output.add(col);
                if(originalActionContext)actionColumns.add(new NativeLightWire.ActionColumn(col,!c.actionObservations.isEmpty(),c.actionObservations));
            }
            var samples=new LinkedHashSet<NativeLightWire.SamplePos>();var centers=new LinkedHashSet<NativeLightWire.SamplePos>();
            var barrierDisplayStates=new LinkedHashMap<NativeLightWire.SamplePos,String>();
            // Exact source identities from the same immutable field revision, not a later PDC lookup.
            for(var c:columns)if(c.cx==field.centerX()&&c.cz==field.centerZ())for(var entry:c.states.entrySet()){
                var p=entry.getKey();
                if(c.displays.containsKey(p)&&c.snapshot.getBlockData(p.x&15,p.y,p.z&15).getMaterial()==Material.BARRIER){
                    var exact=original(c,p.x&15,p.y,p.z&15,nativeCarriers);
                    if(exact.equals(entry.getValue()))barrierDisplayStates.put(new NativeLightWire.SamplePos(p.x,p.y,p.z),exact);
                }
            }
            int[][] offsets={{0,0,0},{1,0,0},{-1,0,0},{0,1,0},{0,-1,0},{0,0,1},{0,0,-1}};
            for(var c:columns)for(var p:c.states.keySet())for(var d:offsets){
                int x=p.x+d[0],y=p.y+d[1],z=p.z+d[2];
                if(x>>4==field.centerX()&&z>>4==field.centerZ()&&y>=field.minY()&&y<field.minY()+field.height()){
                    samples.add(new NativeLightWire.SamplePos(x,y,z));
                    if(c.displays.containsKey(p))centers.add(new NativeLightWire.SamplePos(p.x,p.y,p.z));
                }
            }
            // Large fields keep native terrain light even if display sample capacity is exceeded.
            return new Encoded(field,revision,List.copyOf(output),samples.size()<=65536?List.copyOf(samples):List.of(),samples.size()>65536,List.copyOf(centers),Map.copyOf(barrierDisplayStates),List.copyOf(actionColumns));
        }
    }
    static Immutable capture(Plugin plugin,World world,int cx,int cz,boolean originalHasSky,long revision,Map<String,String> allocatedCarrierKeys)throws IOException{
        if(!Bukkit.isPrimaryThread())throw new IOException("authoritative world snapshot must be captured on main thread");
        int lo=world.getMinHeight(),height=world.getMaxHeight()-lo;
        if(lo%16!=0||height<=0||height%16!=0||height>1024)throw new IOException("unknown source world height");
        var field=new NativeLightWire.Field(world.getUID().toString(),cx,cz,lo,height,originalHasSky);
        String namespace=new NamespacedKey(plugin,"native_light").getNamespace();
        var rows=new ArrayList<Column>();
        boolean originalActionContext=NativeDynamicContextTrial.requested();
        for(int z=cz-1;z<=cz+1;z++)for(int x=cx-1;x<=cx+1;x++){
            if(!world.isChunkLoaded(x,z))throw new IOException("source light boundary not loaded: "+x+","+z);
            var chunk=world.getChunkAt(x,z);var pdc=chunk.getPersistentDataContainer();
            var states=new HashMap<Pos,String>();var displays=new HashMap<Pos,String>();var doors=new HashMap<Pos,String>();
            for(var key:pdc.getKeys()){
                var match=MARKER.matcher(key.getKey());if(!match.matches())continue;
                String kind=match.group(1),ns=key.getNamespace();
                if(kind.equals("bs")?!ns.equals(namespace):!ns.equals("cim"))continue;
                var pos=new Pos(Integer.parseInt(match.group(2)),Integer.parseInt(match.group(3)),Integer.parseInt(match.group(4)));
                if(pos.x>>4!=x||pos.z>>4!=z||pos.y<lo||pos.y>=lo+height)throw new IOException("source marker outside chunk: "+pos);
                String value=pdc.get(key,PersistentDataType.STRING);
                if(value==null||value.isBlank())throw new IOException("missing original state marker "+key);
                if(kind.equals("bs"))states.put(pos,value);
                else if(kind.equals("door"))doors.put(pos,value);
                else {int bar=value.indexOf('|');displays.put(pos,bar<0?value:value.substring(0,bar));}
            }
            var actions=originalActionContext?NativeDynamicContextTrial.capture(plugin,world,x,z):List.<NativeDynamicActionReceipt.Observation>of();
            rows.add(new Column(x,z,chunk.getChunkSnapshot(false,false,false),Map.copyOf(states),Map.copyOf(displays),Map.copyOf(doors),actions));
        }
        return new Immutable(field,revision,rows,allocatedCarrierKeys,originalActionContext);
    }
    private static String id(String state){int open=state.indexOf('[');return open<0?state:state.substring(0,open);}
    private static String original(Column c,int x,int y,int z,Map<String,String> carrierKeys)throws IOException{
        var pos=new Pos((c.cx<<4)+x,y,(c.cz<<4)+z);var data=c.snapshot.getBlockData(x,y,z);
        String vanilla=data.getAsString();Material material=data.getMaterial();
        String stored=c.states.get(pos),door=c.doors.get(pos),display=c.displays.get(pos);
        if(door!=null){
            if(material!=Material.LIGHT&&material!=Material.IRON_DOOR)throw new IOException("stale projected door marker "+pos);
            if(stored!=null&&!stored.equals(door))throw new IOException("conflicting source door state "+pos);
            return door;
        }
        // Physical display/partial carriers (barrier, light, vine) have no
        // note/mushroom key. Resolve their original identity from the marker
        // instead of querying an immutable map with a null key.
        String carrierKey=LiveLane.isCarrierType(material)?F2vPack.carrierKeyOf(vanilla):null;
        String allocated=carrierKey==null?null:carrierKeys.get(carrierKey);
        if(display!=null){
            if(material!=Material.BARRIER&&material!=Material.LIGHT&&material!=Material.VINE)throw new IOException("stale display state marker "+pos);
            if(allocated!=null&&!allocated.equals(display))throw new IOException("conflicting native carrier marker "+pos);
            allocated=display;
        }
        if(allocated!=null){
            if(stored==null||!id(stored).equals(allocated))throw new IOException("missing/mismatched exact original source state at "+pos);
            return stored;
        }
        if(stored!=null&&!stored.equals(vanilla))throw new IOException("unresolved original state mapping at "+pos);
        return vanilla;
    }
    private static byte[] encodeSection(Column c,int y,Map<String,String> nativeCarriers)throws IOException{
        var palette=new LinkedHashMap<String,Integer>();short[] ids=new short[4096];int cursor=0;
        for(int ly=0;ly<16;ly++)for(int z=0;z<16;z++)for(int x=0;x<16;x++){
            String state=original(c,x,y+ly,z,nativeCarriers);Integer i=palette.get(state);
            if(i==null){i=palette.size();palette.put(state,i);}ids[cursor++]=(short)(int)i;
        }
        var out=new ByteArrayOutputStream();try(var d=new DataOutputStream(out)){
            d.writeInt(0x43494d53);d.writeInt(1);d.writeShort(palette.size());for(var state:palette.keySet())d.writeUTF(state);for(short i:ids)d.writeShort(i);
        }return out.toByteArray();
    }
    static List<NativeLightWire.Change> changes(Encoded previous,Encoded next)throws IOException{
        if(!previous.field.equals(next.field)||next.revision<=previous.revision||previous.columns.size()!=next.columns.size())throw new IOException("source boundary/revision changed, full snapshot required");
        var changes=new ArrayList<NativeLightWire.Change>();
        for(int i=0;i<next.columns.size();i++){
            var p=previous.columns.get(i);var n=next.columns.get(i);
            if(p.cx()!=n.cx()||p.cz()!=n.cz()||p.sections().size()!=n.sections().size())throw new IOException("source column mapping changed");
            for(int j=0;j<n.sections().size();j++)if(!Arrays.equals(p.sections().get(j),n.sections().get(j)))
                changes.add(new NativeLightWire.Change(n.cx(),n.cz(),(next.field.minY()>>4)+j,n.sections().get(j)));
        }
        return List.copyOf(changes);
    }
}
