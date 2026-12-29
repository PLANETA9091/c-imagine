package dev.cim.f2v;

import java.io.*;
import java.util.*;
import java.util.function.Function;

/**
 * Opt-in binary seam to the headless original NeoForge light engine.
 * Call with immutable authoritative source state palettes from a dedicated
 * bounded worker, never block the gameplay thread on an initial solve.
 * Result represents source light, not a Paper carrier approximation.
 */
final class NativeLightWire {
    static final String KEY="cim.native.light";
    private static final int MAGIC=0x43494d42,VERSION=1,MAX_REQUEST=16*1024*1024;
    private static final int FULL=0,DELTA=1,DROP=2,SAMPLE=3,FULL_CONTEXT=4,DELTA_CONTEXT=5,FULL_ACTION_CONTEXT=6,DELTA_ACTION_CONTEXT=7;
    record Field(String world,int centerX,int centerZ,int minY,int height,boolean skylight){}
    record ContextCell(int x,int y,int z,byte[] nativeEntityNbt){
        ContextCell{nativeEntityNbt=nativeEntityNbt.clone();}
        @Override public byte[] nativeEntityNbt(){return nativeEntityNbt.clone();}
    }
    record ColumnContext(boolean complete,List<ContextCell> cells,byte[] nativeAuxCompoundNbt){
        ColumnContext{cells=List.copyOf(cells);nativeAuxCompoundNbt=nativeAuxCompoundNbt==null?null:nativeAuxCompoundNbt.clone();if(!complete&&(!cells.isEmpty()||nativeAuxCompoundNbt!=null))throw new IllegalArgumentException("incomplete source context cannot carry data");}
        @Override public byte[] nativeAuxCompoundNbt(){return nativeAuxCompoundNbt==null?null:nativeAuxCompoundNbt.clone();}
    }
    record Column(int cx,int cz,List<byte[]> sections,ColumnContext context){
        Column(int cx,int cz,List<byte[]> sections){this(cx,cz,sections,new ColumnContext(false,List.of(),null));}
    }
    /** Exact committed per-cell original action observations; the source
     * backend combines original auxiliary rows, never the target. Complete
     * must be based on the authoritative snapshot, not receipt count alone. */
    record ActionColumn(Column column,boolean complete,List<NativeDynamicActionReceipt.Observation> observations){
        ActionColumn{observations=List.copyOf(observations);if(!complete&&!observations.isEmpty())throw new IllegalArgumentException("incomplete original action context");}
    }
    record Change(int cx,int cz,int sectionY,byte[] palette){}
    record SamplePos(int x,int y,int z){}
    record Sample(int block,int sky,boolean occludes,int emission){}
    /** mode 1 source native zero; mode 2 original exact 2048-byte nibble array. */
    record Layer(int sectionY,int mode,byte[] bytes){}
    record Result(long revision,int minLightSection,int maxLightSectionExclusive,
                  int changedStates,int nativeUpdates,double elapsedMs,List<Layer> sky,List<Layer> block){}
    @SuppressWarnings("unchecked")
    private static Function<byte[],byte[]> entry(){
        Object bridge=System.getProperties().get(KEY);
        return bridge instanceof Function<?,?> f?(Function<byte[],byte[]>)f:null;
    }
    static boolean available(){return entry()!=null;}
    static boolean contextAvailable(){return available()&&"1".equals(System.getProperty("cim.native.light.context.version"));}
    static boolean actionContextAvailable(){return contextAvailable()&&"1".equals(System.getProperty("cim.native.light.action.context.version"));}
    private static void header(DataOutputStream d,Field f,int op,long revision,long prior)throws IOException{
        if(f.world().isBlank()||f.world().length()>128||f.height()<16||f.height()>1024||f.height()%16!=0||f.minY()%16!=0)throw new IOException("invalid bounded original source world");
        d.writeInt(MAGIC);d.writeInt(VERSION);d.writeByte(op);d.writeUTF(f.world());d.writeInt(f.centerX());d.writeInt(f.centerZ());d.writeLong(revision);d.writeLong(prior);
        if(op!=DROP){d.writeInt(f.minY());d.writeInt(f.height());d.writeBoolean(f.skylight());}
    }
    private static void blob(DataOutputStream d,byte[] b)throws IOException{
        if(b.length<16||b.length>2_500_000)throw new IOException("invalid palette extent");d.writeInt(b.length);d.write(b);
    }
    static Result full(Field field,long revision,List<Column> columns)throws IOException{
        if(columns.size()!=9)throw new IOException("source field needs full 3x3 columns");
        var b=new ByteArrayOutputStream();try(var d=new DataOutputStream(b)){
            boolean dynamic=columns.stream().anyMatch(c->c.context.complete);if(dynamic&&!contextAvailable())throw new IOException("original source context protocol unavailable");
            header(d,field,dynamic?FULL_CONTEXT:FULL,revision,-1);d.writeInt(columns.size());
            var coords=new HashSet<String>();
            for(var c:columns){
                if(Math.abs(c.cx()-field.centerX())>1||Math.abs(c.cz()-field.centerZ())>1||!coords.add(c.cx()+":"+c.cz())||c.sections().size()!=field.height()/16)throw new IOException("incomplete authoritative source column");
                d.writeInt(c.cx());d.writeInt(c.cz());d.writeInt(c.sections().size());for(var s:c.sections())blob(d,s);if(dynamic)context(d,field,c);
            }
        }return call(b.toByteArray(),revision);
    }
    private static void nativeTag(DataOutputStream d,byte[] original)throws IOException{
        if(original==null||original.length<=0||original.length>262144)throw new IOException("bounded original native context NBT");
        d.writeInt(original.length);d.write(original);
    }
    private static void context(DataOutputStream d,Field field,Column col)throws IOException{
        var c=col.context;d.writeBoolean(c.complete);if(!c.complete)return;
        if(c.cells.size()>4096)throw new IOException("original dynamic context capacity");
        var seen=new HashSet<SamplePos>();d.writeInt(c.cells.size());
        for(var e:c.cells){var pos=new SamplePos(e.x,e.y,e.z);if(e.x>>4!=col.cx||e.z>>4!=col.cz||e.y<field.minY||e.y>=field.minY+field.height||!seen.add(pos))throw new IOException("original dynamic context outside source column");
            d.writeInt(e.x);d.writeInt(e.y);d.writeInt(e.z);nativeTag(d,e.nativeEntityNbt);}
        d.writeBoolean(c.nativeAuxCompoundNbt!=null);if(c.nativeAuxCompoundNbt!=null)nativeTag(d,c.nativeAuxCompoundNbt);
    }
    /** Full original auxiliary+BE context per column, even when only receipt
     * metadata changed. No partial data guessed from original material name. */
    static Result deltaWithContext(Field field,long prior,long revision,List<Change> changes,List<Column> columns)throws IOException{
        if(!contextAvailable())throw new IOException("original source context protocol unavailable");
        if(revision<=prior||changes.size()>9*field.height()/16||columns.size()!=9)throw new IOException("invalid source context delta");
        var b=new ByteArrayOutputStream();try(var d=new DataOutputStream(b)){
            header(d,field,DELTA_CONTEXT,revision,prior);d.writeInt(changes.size());
            var coords=new HashSet<String>();
            for(var c:changes){
                if(Math.abs(c.cx()-field.centerX())>1||Math.abs(c.cz()-field.centerZ())>1||c.sectionY()<(field.minY()>>4)||c.sectionY()>=(field.minY()+field.height())>>4||!coords.add(c.cx()+":"+c.cz()+":"+c.sectionY()))throw new IOException("invalid source section change");
                d.writeInt(c.cx());d.writeInt(c.cz());d.writeInt(c.sectionY());blob(d,c.palette());
            }
            d.writeInt(columns.size());coords.clear();
            for(var c:columns){if(Math.abs(c.cx-field.centerX)>1||Math.abs(c.cz-field.centerZ)>1||!coords.add(c.cx+":"+c.cz))throw new IOException("invalid original context boundary");d.writeInt(c.cx);d.writeInt(c.cz);context(d,field,c);}
        }return call(b.toByteArray(),revision);
    }
    private static void actionContext(DataOutputStream d,Field field,ActionColumn c)throws IOException{
        var col=c.column;
        if(col.context.complete())throw new IOException("cannot mix aggregate and per-cell original context");
        d.writeBoolean(c.complete);if(!c.complete)return;
        if(c.observations.size()>4096)throw new IOException("original action context capacity");
        var seen=new HashSet<SamplePos>();d.writeInt(c.observations.size());
        for(var e:c.observations){
            var p=e.cell();var pos=new SamplePos(p.x(),p.y(),p.z());
            if(!e.world().toString().equals(field.world)||p.x()>>4!=col.cx||p.z()>>4!=col.cz||
                    p.y()<field.minY||p.y()>=field.minY+field.height||!seen.add(pos))
                throw new IOException("foreign/stale original action position");
            d.writeInt(p.x());d.writeInt(p.y());d.writeInt(p.z());nativeTag(d,e.nativeEntityNbt());
            byte[] aux=e.nativeCellAuxNbt();d.writeBoolean(aux!=null);if(aux!=null)nativeTag(d,aux);
        }
    }
    private static void actionColumns(DataOutputStream d,Field field,List<ActionColumn> columns,boolean sections)throws IOException{
        if(columns.size()!=9)throw new IOException("complete original action boundary required");
        d.writeInt(columns.size());var seen=new HashSet<String>();
        for(var c:columns){
            var col=c.column;
            if(Math.abs(col.cx-field.centerX)>1||Math.abs(col.cz-field.centerZ)>1||!seen.add(col.cx+":"+col.cz)||col.sections.size()!=field.height/16)
                throw new IOException("invalid source action column boundary");
            d.writeInt(col.cx);d.writeInt(col.cz);
            if(sections){d.writeInt(col.sections.size());for(byte[] s:col.sections)blob(d,s);}
            actionContext(d,field,c);
        }
    }
    static Result fullActionContext(Field field,long revision,List<ActionColumn> columns)throws IOException{
        if(!actionContextAvailable())throw new IOException("original per-cell action context unavailable");
        var b=new ByteArrayOutputStream();try(var d=new DataOutputStream(b)){
            header(d,field,FULL_ACTION_CONTEXT,revision,-1);actionColumns(d,field,columns,true);
        }return call(b.toByteArray(),revision);
    }
    static Result deltaActionContext(Field field,long prior,long revision,List<Change> changes,List<ActionColumn> columns)throws IOException{
        if(!actionContextAvailable()||revision<=prior||changes.size()>9*field.height/16)
            throw new IOException("invalid original action context delta");
        var b=new ByteArrayOutputStream();try(var d=new DataOutputStream(b)){
            header(d,field,DELTA_ACTION_CONTEXT,revision,prior);d.writeInt(changes.size());var seen=new HashSet<String>();
            for(var c:changes){
                if(Math.abs(c.cx-field.centerX)>1||Math.abs(c.cz-field.centerZ)>1||c.sectionY<(field.minY>>4)||c.sectionY>=(field.minY+field.height)>>4||!seen.add(c.cx+":"+c.cz+":"+c.sectionY))
                    throw new IOException("invalid original action context section");
                d.writeInt(c.cx);d.writeInt(c.cz);d.writeInt(c.sectionY);blob(d,c.palette());
            }
            actionColumns(d,field,columns,false);
        }return call(b.toByteArray(),revision);
    }
    static Result delta(Field field,long prior,long revision,List<Change> changes)throws IOException{
        if(revision<=prior||changes.size()>9*field.height()/16)throw new IOException("invalid source delta revision/extent");
        var b=new ByteArrayOutputStream();try(var d=new DataOutputStream(b)){
            header(d,field,DELTA,revision,prior);d.writeInt(changes.size());
            var coords=new HashSet<String>();
            for(var c:changes){
                if(Math.abs(c.cx()-field.centerX())>1||Math.abs(c.cz()-field.centerZ())>1||c.sectionY()<(field.minY()>>4)||c.sectionY()>=(field.minY()+field.height())>>4||!coords.add(c.cx()+":"+c.cz()+":"+c.sectionY()))throw new IOException("invalid source section change");
                d.writeInt(c.cx());d.writeInt(c.cz());d.writeInt(c.sectionY());blob(d,c.palette());
            }
        }return call(b.toByteArray(),revision);
    }
    static void drop(Field field,long revision)throws IOException{
        var b=new ByteArrayOutputStream();try(var d=new DataOutputStream(b)){header(d,field,DROP,revision,-1);}
        if(call(b.toByteArray(),revision)!=null)throw new IOException("unexpected drop result");
    }
    static Map<SamplePos,Sample> samples(Field field,long revision,List<SamplePos> positions)throws IOException{
        if(positions.size()>65536)throw new IOException("source sample capacity");
        if(positions.isEmpty()||!"2".equals(System.getProperty("cim.native.light.sample.version")))return Map.of();
        var out=new ByteArrayOutputStream();try(var d=new DataOutputStream(out)){
            header(d,field,SAMPLE,revision,revision);d.writeInt(positions.size());
            for(var p:positions){if(p.x>>4!=field.centerX||p.z>>4!=field.centerZ||p.y<field.minY||p.y>=field.minY+field.height)throw new IOException("sample outside certified source column");d.writeInt(p.x);d.writeInt(p.y);d.writeInt(p.z);}
        }
        var e=entry();if(e==null)throw new IOException("original source lighting bridge unavailable");byte[] reply=e.apply(out.toByteArray());
        if(reply==null||reply.length>1024*1024)throw new IOException("invalid source sample reply");
        try(var d=new DataInputStream(new ByteArrayInputStream(reply))){
            if(d.readInt()!=MAGIC||d.readInt()!=VERSION)throw new IOException("source sample wire mismatch");int status=d.readUnsignedByte();if(d.readLong()!=revision)throw new IOException("stale source sample reply");if(status==0)throw new IOException("original sample gap: "+d.readUTF());if(status!=1||d.readInt()!=positions.size())throw new IOException("invalid source sample response");
            var result=new LinkedHashMap<SamplePos,Sample>();for(var p:positions){int b=d.readUnsignedByte(),s=d.readUnsignedByte(),occ=d.readUnsignedByte(),emission=d.readUnsignedByte();if(b>15||s>15||occ>1||emission>15||result.put(p,new Sample(b,s,occ==1,emission))!=null)throw new IOException("bad original sample");}
            if(d.read()!=-1)throw new IOException("unexpected source sample tail");return Map.copyOf(result);
        }
    }
    private static Result call(byte[] payload,long revision)throws IOException{
        if(payload.length>MAX_REQUEST)throw new IOException("source light request too large");
        var e=entry();if(e==null)throw new IOException("original source lighting bridge unavailable");
        byte[] response=e.apply(payload);return decode(response,revision);
    }
    static Result decode(byte[] response,long expected)throws IOException{
        if(response==null||response.length>1024*1024)throw new IOException("invalid source light reply");
        try(var d=new DataInputStream(new ByteArrayInputStream(response))){
            if(d.readInt()!=MAGIC||d.readInt()!=VERSION)throw new IOException("source light wire mismatch");
            int status=d.readUnsignedByte();long revision=d.readLong();if(revision!=expected)throw new IOException("stale source light reply");
            if(status==0)throw new IOException("original source light gap: "+d.readUTF());
            if(status!=1)throw new IOException("unknown source light status");
            if(!d.readBoolean()){if(d.read()!=-1)throw new IOException("unexpected drop reply tail");return null;}
            int lo=d.readInt(),hi=d.readInt(),changed=d.readInt(),updates=d.readInt();double ms=d.readDouble();
            if(hi<=lo||hi-lo>66||changed<0||updates<0||!Double.isFinite(ms)||ms<0)throw new IOException("invalid source light metrics/extent");
            var sky=layers(d,lo,hi);var block=layers(d,lo,hi);
            if(d.read()!=-1)throw new IOException("unexpected source light tail");
            return new Result(revision,lo,hi,changed,updates,ms,sky,block);
        }
    }
    private static List<Layer> layers(DataInputStream d,int lo,int hi)throws IOException{
        int count=d.readInt();if(count<0||count>hi-lo)throw new IOException("source light layer count");
        var layers=new ArrayList<Layer>();var seen=new BitSet();
        for(int i=0;i<count;i++){
            int y=d.readInt(),mode=d.readUnsignedByte();
            if(y<lo||y>=hi||seen.get(y-lo)||mode<1||mode>2)throw new IOException("source light layer identity");
            seen.set(y-lo);byte[] bytes=mode==2?d.readNBytes(2048):new byte[0];
            if(mode==2&&bytes.length!=2048)throw new EOFException("short native light layer");
            layers.add(new Layer(y,mode,bytes));
        }
        return List.copyOf(layers);
    }
}
