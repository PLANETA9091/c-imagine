package dev.cim.f2v;

import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;

/**
 * Source-authoritative native renderer ABI4/5 raw tile values publisher.
 *
 * The source adapter supplies original registry state IDs (+1), exact native
 * sky/block, light-block/emission/optical flags and raw source shade float
 * bits. This class does NOT invoke a renderer, select a source model, evaluate
 * connected textures or compute final light/color/geometry. Static source
 * program/material bytes are immutable, authenticated at construction.
 *
 * Prepare builds only dirty raw-native MapPatch rectangles without scanning
 * the complete page; commit only after the actual Gallery sparse-cohort
 * transport acknowledges. Unknown raw cells are explicitly zero, and an
 * unbound original root state is reported to caller for native fallback or a
 * newly admitted immutable resource tile (never retain old selected geometry).
 */
public final class NativeRawTileEncoder {
    public static final int PAGE_BYTES = 16384, MAP_WIDTH = 128, BASE = 192;
    private static final long U32 = 0xffffffffL;
    private static final int MAGIC = 0x43494d43, RESIDENT = 0x43495253, POSE_MAGIC = 0x43494d53;
    private static final int[] POSE_GUARDS={191,42,157,83,3,179,62,7};
    private static final int MAX_RECTANGLES = 128;

    public record Identity(String worldUuid, String dimension, String sourceLifetime,
                           String registrySha256, int sourceRegistryStateCount, String resourceGenerationSha256,
                           String logicalKey) {
        public Identity {
            requireText(worldUuid); requireText(dimension); requireText(sourceLifetime);
            requireDigest(registrySha256); requireDigest(resourceGenerationSha256);
            if(sourceRegistryStateCount<1||sourceRegistryStateCount>2_000_000)fail("Original source registry state count outside supported optical domain");
            requireText(logicalKey);
        }
    }

    /** Exact raw original source optical field; zero state is unknown, not air. */
    public record Cell(int statePlusOne, int sky, int block, int lightBlock,
                       int emission, int flags, int shadeBrightnessBits) {
        public Cell {
            if (statePlusOne < 0 || statePlusOne > NativeWideOpticalCell.MAX_STATE_PLUS_ONE
                    || !nibble(sky) || !nibble(block) || !nibble(lightBlock)
                    || !nibble(emission) || flags < 0 || flags > 255
                    || !Float.isFinite(Float.intBitsToFloat(shadeBrightnessBits))) {
                throw new IllegalArgumentException("Invalid authoritative raw source optical cell");
            }
            if (statePlusOne == 0 && (sky | block | lightBlock | emission
                    | flags | shadeBrightnessBits) != 0) {
                throw new IllegalArgumentException("Unknown source cell must be explicit all-zero");
            }
        }
        public static Cell unknown() { return new Cell(0,0,0,0,0,0,0); }
        long a() { if(statePlusOne>0x1ffff)fail("Original source state exceeds legacy native17 optical ABI");return statePlusOne | (sky << 17) | (block << 21); }
        long a(boolean wide) { return wide? (statePlusOne | ((long)sky<<22) | ((long)block<<26)):a(); }
        static Cell decodeWide(long a,long b,long c){var w=NativeWideOpticalCell.decode(a,b,c);return new Cell(w.statePlusOne(),w.sky(),w.block(),w.lightBlock(),w.emission(),w.flags(),w.shadeBrightnessBits());}
        long b() { return lightBlock | (emission << 4) | (flags << 8); }
        long c() { return Integer.toUnsignedLong(shadeBrightnessBits); }
        static Cell decode(long a, long b, long c) {
            if (a >= 0x2000000L || b >= 65536L || c > U32) throw new IllegalArgumentException("Native optical tuple extent");
            return new Cell((int)(a&0x1ffffL),(int)((a>>17)&15),(int)((a>>21)&15),
                    (int)(b&15),(int)((b>>4)&15),(int)(b>>8),(int)c);
        }
    }
    public record Pos(int x, int y, int z) { }
    public record Extent(Pos origin,int width,int height,int depth) { }
    public Extent extent(){return new Extent(new Pos(ox,oy,oz),nx,ny,nz);}
    public record CellUpdate(Pos position, Cell cell) {
        public CellUpdate { Objects.requireNonNull(position); Objects.requireNonNull(cell); }
    }

    /**
     * A compiler-declared ORIGINAL source raw-data channel, not a selected
     * source material/mesh. Each value is one unsigned raw field word encoded
     * using native base192 digits. The checksum group, if any, consists of
     * fixed-width u32 source words followed by a native FNV32 word at offset.
     * E.g. original LightTexture raw fields: offset16015, 16 words, width5,
     * checksumStart16000, checksumWordCount21, checksumOffset16105.
     * Source compiler and authority bridge own exact field/type semantics.
     */
    public record Channel(String name, int offset, int words, int digits,
                          int checksumStart, int checksumWordCount, int checksumOffset) {
        public Channel {
            requireText(name);
            if (offset < 0 || words <= 0 || digits < 1 || digits > 5
                    || (long)offset + (long)words * digits > PAGE_BYTES) {
                throw new IllegalArgumentException("Invalid original raw channel extent");
            }
            if (checksumWordCount == 0) {
                if (checksumStart != 0 || checksumOffset != 0) throw new IllegalArgumentException("Raw channel checksum declaration");
            } else if (checksumWordCount < 1 || checksumStart < 0 || digits != 5
                    || (long)checksumStart + 5L * checksumWordCount != checksumOffset
                    || checksumOffset + 5 > PAGE_BYTES || offset < checksumStart
                    || offset + words * digits > checksumOffset) {
                throw new IllegalArgumentException("Raw channel checksum extent");
            }
        }
    }
    public record ChannelUpdate(String name, long[] rawWords) {
        public ChannelUpdate { requireText(name); rawWords = rawWords.clone(); }
        @Override public long[] rawWords() { return rawWords.clone(); }
    }
    public record UnboundRoot(Pos position, int rawSourceStatePlusOne) { }

    public static final class RepartitionRequired extends IllegalStateException {
        public RepartitionRequired(String reason) { super(reason); }
    }

    /** A prepared but not committed native sparse update. */
    public static final class Plan {
        private final NativeRawTileEncoder owner;
        private final long priorEpoch, nextEpoch, expectedTransportRevision;
        private final int[][] rectangleRows;
        private final byte[][] rectangleBytes;
        private final Map<Integer,Byte> writes;
        private final List<Cell> appended;
        private final Map<Integer,Integer> cellIndexes;
        private final List<UnboundRoot> unbound;
        private final int nextCount;
        private final long[] nextPose;
        private Plan(NativeRawTileEncoder owner, long old, long next, long rev,
                     List<Rect> rectangles, Map<Integer,Byte> writes, List<Cell> appended,
                     Map<Integer,Integer> indexes, List<UnboundRoot> unbound, int nextCount, long[] pose) {
            this.owner=owner;priorEpoch=old;nextEpoch=next;expectedTransportRevision=rev;
            this.writes=Map.copyOf(writes);this.appended=List.copyOf(appended);
            cellIndexes=Map.copyOf(indexes);this.unbound=List.copyOf(unbound);this.nextCount=nextCount;nextPose=pose==null?null:pose.clone();
            rectangleRows=new int[rectangles.size()][4];rectangleBytes=new byte[rectangles.size()][];
            for(int i=0;i<rectangles.size();i++){Rect r=rectangles.get(i);rectangleRows[i]=new int[]{r.x,r.y,r.w,r.h};rectangleBytes[i]=r.bytes.clone();}
        }
        public long priorSourceEpoch() {return priorEpoch;}
        public long nextSourceEpoch() {return nextEpoch;}
        public long expectedTransportRevision() {return expectedTransportRevision;}
        public List<UnboundRoot> unboundRoots(){return unbound;}
        public int changedNativeBytes(){return writes.size();}
        public int rectangleCount(){return rectangleRows.length;}
        public int[] rectangles() {
            int[] flat=new int[4*rectangleRows.length];for(int i=0;i<rectangleRows.length;i++)System.arraycopy(rectangleRows[i],0,flat,4*i,4);return flat;
        }
        public byte[][] rawRectangles(){
            byte[][] b=new byte[rectangleBytes.length][];for(int i=0;i<b.length;i++)b[i]=rectangleBytes[i].clone();return b;
        }
    }
    private record Rect(int x,int y,int w,int h,byte[] bytes) { }
    private record Span(int x,int y,int w,int h) { }

    private final Identity identity;
    private final byte[] palette, raw;
    private final int[] inverse = new int[256], ranges;
    private final BitSet mutable = new BitSet(PAGE_BYTES);
    private final long[] header = new long[25];
    private final int ox,oy,oz,nx,ny,nz,cellCount,dictStart,dictCapacity,staticStart,staticEnd;
    private final int[] indexes;
    private int poseOffset=-1;
    private long[] lastPose;
    private final List<Cell> dictionary = new ArrayList<>();
    private final Map<Cell,Integer> dictionaryIds = new HashMap<>();
    private final Map<Integer,Set<Integer>> roots = new HashMap<>();
    private final Map<String,Channel> channels = new HashMap<>();
    private long epoch, transportRevision;
    private final boolean wideOptical;
    private final NativeMovingSourceScope.Validated genericScope;
    private Plan pending;

    public NativeRawTileEncoder(Identity identity, byte[] baselineNativeBytes, byte[] nativePalette,
                                int[] mutableRanges, String expectedStaticProgramSha256,
                                List<Channel> compilerRawChannels, long initialTransportRevision) {
        this(identity,baselineNativeBytes,nativePalette,mutableRanges,expectedStaticProgramSha256,compilerRawChannels,initialTransportRevision,null);
    }
    /** Generic ABI6 moving bank requires FULL independently authenticated source/compiler scope.
     * Legacy ABI4/5 unchanged; no implicit generation admission. */
    public NativeRawTileEncoder(Identity identity,byte[] baselineNativeBytes,byte[] nativePalette,
                                int[] mutableRanges,String expectedStaticProgramSha256,
                                List<Channel> compilerRawChannels,long initialTransportRevision,
                                NativeMovingSourceScope.Expected compilerVerifiedScope) {
        this.identity=Objects.requireNonNull(identity);requireDigest(expectedStaticProgramSha256);
        Objects.requireNonNull(baselineNativeBytes);Objects.requireNonNull(nativePalette);
        if(baselineNativeBytes.length!=PAGE_BYTES||nativePalette.length!=BASE||initialTransportRevision<0) fail("Native ABI4/5 page/palette/revision extent");
        palette=nativePalette.clone();raw=baselineNativeBytes.clone();
        Arrays.fill(inverse,-1);for(int i=0;i<BASE;i++){int b=palette[i]&255;if(inverse[b]>=0)fail("Native palette not bijective");inverse[b]=i;}
        for(byte b:raw)if(inverse[b&255]<0)fail("Unknown native packet palette byte");
        if(mutableRanges.length%2!=0)fail("Invalid raw mutable ranges");ranges=mutableRanges.clone();
        int last=0;for(int i=0;i<ranges.length;i+=2){int a=ranges[i],b=ranges[i+1];if(a<last||a<0||b<=a||b>PAGE_BYTES)fail("Invalid raw mutable ranges order");mutable.set(a,b);last=b;}
        for(int i=0;i<25;i++)header[i]=decode(raw,5*i,5);
        if(header[0]!=MAGIC||(header[1]!=4&&header[1]!=5&&header[1]!=6)||header[10]!=1||header[2]==0||header[24]!=fnv(header,24))fail("Native ABI4/5/6 header/checksum/index width");
        wideOptical=header[1]==6;
        if(wideOptical){
            if(compilerVerifiedScope==null||compilerVerifiedScope.sourceRegistryCount()!=identity.sourceRegistryStateCount()
               ||!compilerVerifiedScope.registrySHA256().equals(identity.registrySha256())||!compilerVerifiedScope.resourceSHA256().equals(identity.resourceGenerationSha256()))
                fail("Generic ABI6 requires full compiler-pinned original source scope");
            genericScope=NativeMovingSourceScope.validate(raw,palette,compilerVerifiedScope);
            int next=mutable.nextSetBit(NativeMovingSourceScope.OFFSET);
            if(next>=0&&next<NativeMovingSourceScope.FOOTER)fail("Mutable range overlaps immutable generic source scope");
        }else{
            genericScope=null;
            if(compilerVerifiedScope!=null||identity.sourceRegistryStateCount()>0x1ffff)fail("Legacy native17 page cannot bind generic source scope or wide registry");
        }
        epoch=header[2];transportRevision=initialTransportRevision;
        ox=(int)header[3];oy=(int)header[4];oz=(int)header[5];
        nx=dimension(header[6]);ny=dimension(header[7]);nz=dimension(header[8]);
        long total=(long)nx*ny*nz;if(total<=0||total>PAGE_BYTES-128)fail("Native source tile cell extent");cellCount=(int)total;
        dictStart=bound(header[14]);staticStart=bound(header[15]);staticEnd=bound(header[23]);
        if(dictStart<128+cellCount||staticStart<=dictStart||(staticStart-dictStart)%12!=0||staticEnd<=staticStart||staticEnd>16000)fail("Native raw/static bank boundary");
        dictCapacity=(staticStart-dictStart)/12;
        if(dictCapacity>BASE||header[11]==0||header[11]>dictCapacity)fail("Native source optical dictionary extent");
        if(!expectedStaticProgramSha256.equals(sha(Arrays.copyOfRange(raw,staticStart,staticEnd))))fail("Immutable source program bank SHA256 mismatch");
        if(mutable.nextSetBit(staticStart)>=0&&mutable.nextSetBit(staticStart)<staticEnd)fail("Mutable range overlaps original immutable program bank");
        requireMutable(10,15);requireMutable(55,60);requireMutable(120,125);requireMutable(128,128+cellCount);requireMutable(dictStart,staticStart);
        for(int i=0;i<(int)header[11];i++){
            int n=dictStart+12*i;long a=decode(raw,n,4),b=decode(raw,n+4,3),cword=decode(raw,n+7,5);Cell c=wideOptical?Cell.decodeWide(a,b,cword):Cell.decode(a,b,cword);
            if(c.statePlusOne()>identity.sourceRegistryStateCount()||(i==0&&!c.equals(Cell.unknown()))||dictionaryIds.put(c,i)!=null)fail("Native raw optical dictionary identity");
            dictionary.add(c);
        }
        indexes=new int[cellCount];for(int i=0;i<cellCount;i++){int id=inverse[raw[128+i]&255];if(id>=dictionary.size())fail("Unknown raw source cell dictionary index");indexes[i]=id;}
        for(Channel ch:compilerRawChannels){
            if(ch.offset()<staticEnd||channels.put(ch.name(),ch)!=null)fail("Original raw channel overlaps native static program or duplicate name");
            requireMutable(ch.offset(),ch.offset()+ch.words()*ch.digits());
            if(ch.checksumWordCount()>0){
                requireMutable(ch.checksumOffset(),ch.checksumOffset()+5);
                long h=0x811c9dc5L;
                for(int k=0;k<ch.checksumWordCount();k++)h=((h^decode(raw,ch.checksumStart()+5*k,5))*0x01000193L)&U32;
                if(h!=decode(raw,ch.checksumOffset(),5))fail("Initial original raw channel checksum mismatch");
            }
        }
        var channelList=new ArrayList<>(channels.values());
        for(int i=0;i<channelList.size();i++)for(int j=i+1;j<channelList.size();j++){
            Channel x=channelList.get(i),y=channelList.get(j);
            if(x.offset()<y.offset()+y.words()*y.digits()&&y.offset()<x.offset()+x.words()*x.digits())fail("Original raw channel overlap");
            if(x.checksumWordCount()>0&&y.checksumWordCount()>0&&x.checksumOffset()==y.checksumOffset()
                    &&(x.checksumStart()!=y.checksumStart()||x.checksumWordCount()!=y.checksumWordCount()))fail("Conflicting original raw checksum group");
            if(x.checksumWordCount()>0&&x.checksumOffset()<y.offset()+y.words()*y.digits()&&y.offset()<x.checksumOffset()+5)fail("Original raw field overlaps checksum");
            if(y.checksumWordCount()>0&&y.checksumOffset()<x.offset()+x.words()*x.digits()&&x.offset()<y.checksumOffset()+5)fail("Original raw field overlaps checksum");

        }
        parseResidentRoots();
    }

    private void parseResidentRoots(){
        int dispatch=bound(decode(raw,125,3));boolean moving=header[1]==5||header[1]==6;int words=moving?16:13;
        if(dispatch<staticStart||dispatch+5*words>staticEnd)fail("Native resident dispatch extent");
        long[] r=new long[words];for(int i=0;i<words;i++)r[i]=decode(raw,dispatch+i*5,5);
        if(r[0]!=RESIDENT||r[1]!=(moving?3:2)||r[words-1]!=fnv(r,words-1)||r[2]<1||r[2]>6||r[3]<1||r[3]>192||r[10]!=staticEnd)fail("Native resident table identity/extent");
        if(moving){poseOffset=bound(r[12]);if(poseOffset%128!=0||poseOffset<128+cellCount||poseOffset+256>dictStart||r[13]==0||r[14]==0)fail("Native scene pose row extent/binding");
            // Fixed guards and the full source pose row are transport data;
            // immutable program identity separately binds this scene lifetime.
            requireMutable(poseOffset+8,poseOffset+248);lastPose=decodePose(Arrays.copyOfRange(raw,poseOffset,poseOffset+256));
            if(lastPose[46]!=r[13]||lastPose[11]!=r[14])fail("Native scene pose generation/binding differs from immutable program bank");
        }
        int inst=bound(r[6]),variants=bound(r[7]);if(inst!=dispatch+5*words||variants!=inst+25*(int)r[2]||variants+25*(int)r[3]>staticEnd)fail("Native resident row extent");
        for(int i=0;i<(int)r[2];i++){
            int at=inst+25*i;Pos p=new Pos((int)decode(raw,at,5),(int)decode(raw,at+5,5),(int)decode(raw,at+10,5));
            int first=(int)decode(raw,at+15,5),n=(int)decode(raw,at+20,5);if(first<0||n<=0||first+n>r[3])fail("Native resident variant extent");
            Set<Integer> states=new HashSet<>();
            for(int j=0;j<n;j++){int a=variants+25*(first+j);long st=decode(raw,a+5,5);if(st<1||st>identity.sourceRegistryStateCount())fail("Native resident raw state identity");states.add((int)st);}
            if(roots.put(cellIndex(p),Set.copyOf(states))!=null)fail("Duplicate native source resident root position");
        }
    }
    public Identity identity(){return identity;}
    public boolean wideOptical(){return wideOptical;}
    public NativeMovingSourceScope.Validated genericScope(){return genericScope;}
    public synchronized long sourceEpoch(){return epoch;}
    public synchronized long transportRevision(){return transportRevision;}
    public synchronized byte[] rawSnapshot(){return raw.clone();}
    public int[] mutableRanges(){return ranges.clone();}
    public boolean contains(Pos p){long x=(long)p.x-ox,y=(long)p.y-oy,z=(long)p.z-oz;return x>=0&&x<nx&&y>=0&&y<ny&&z>=0&&z<nz;}
    public int cellCount(){return cellCount;}
    public Pos coordinate(int i){if(i<0||i>=cellCount)fail("Source tile cell ordinal");return position(i);}
    public synchronized Cell rawCell(Pos p){return dictionary.get(indexes[cellIndex(p)]);}

    public synchronized int opticalDictionarySize(){return dictionary.size();}
    public boolean moving(){return poseOffset>=0;}
    public int poseOffset(){return poseOffset;}
    public synchronized long[] rawPoseWords(){if(lastPose==null)throw new IllegalStateException("Not a moving source page");return lastPose.clone();}
    // Current stock moving shader explicitly admits native headless physical
    // endpoints and exact held original rendered endpoints, not an invented
    // clock or arbitrary nested parent transform. New live interpolating ABI
    // must be separately capability-admitted.
    private long[] decodePose(byte[] b){
        if(b.length!=256)fail("Native moving pose extent");
        for(int i=0;i<8;i++)if(inverse[b[i]&255]!=POSE_GUARDS[i]||inverse[b[248+i]&255]!=POSE_GUARDS[7-i])fail("Native moving pose guards");
        long[] q=new long[48];for(int i=0;i<48;i++)q[i]=decode(b,8+5*i,5);
        if(q[0]!=POSE_MAGIC||q[1]!=1||q[2]==0||q[2]==U32||q[3]!=U32||q[4]==0||q[6]!=0||q[8]!=0||q[5]>q[7]||q[10]!=U32||q[11]==0||q[46]==0||q[47]!=fnv(q,47))fail("Native moving pose identity/clock/checksum");
        if(q[9]!=0xa01&&q[9]!=0xf03)fail("Unsupported native moving pose operation");
        if(q[9]==0xf03)for(int i=0;i<16;i++)if(q[12+i]!=q[28+i])fail("Native held source pose endpoints differ");
        for(int off:new int[]{12,28}){
            int x=(int)q[off],y=(int)q[off+1],z=(int)q[off+2];if(x< -30000000||x>30000000||y< -4096||y>4096||z< -30000000||z>30000000)fail("Native source absolute position domain");
            for(int i=3;i<6;i++){float f=Float.intBitsToFloat((int)q[off+i]);if(!Float.isFinite(f)||f<0||f>1)fail("Native source position fraction");}
            double norm=0;for(int i=6;i<10;i++){float f=Float.intBitsToFloat((int)q[off+i]);if(!Float.isFinite(f))fail("Native source quaternion");norm+=(double)f*f;}
            if(Math.abs(norm-1)>5e-7)fail("Native source quaternion norm domain");
            for(int i=10;i<13;i++)if(q[off+i]!=Float.floatToRawIntBits(1f))fail("Unqualified moving source scale");
            for(int i=13;i<16;i++){float f=Float.intBitsToFloat((int)q[off+i]);if(!Float.isFinite(f)||Math.abs(f)>32768)fail("Native source rebased pivot domain");}
        }
        return q;
    }
    /** All resident source raw state candidate IDs, not currently selected programs. */
    public Map<Pos,Set<Integer>> residentStateCandidates(){
        Map<Pos,Set<Integer>> out=new LinkedHashMap<>();roots.forEach((i,set)->out.put(position(i),set));return Collections.unmodifiableMap(out);
    }

    public synchronized Plan prepare(Identity sourceAuthority,long expectedSourceEpoch,long nextSourceEpoch,
                                     List<CellUpdate> sourceCells,List<ChannelUpdate> sourceRawInputs) {
        return prepare(sourceAuthority,expectedSourceEpoch,nextSourceEpoch,sourceCells,sourceRawInputs,null);
    }
    /** Raw source pose bytes use exact authenticated ABI5 original scene
     * generation, root alias and original endpoint inputs. Pose-only changes
     * keep the raw geometry revision, yet advance the native map transport. */
    public synchronized Plan prepare(Identity sourceAuthority,long expectedSourceEpoch,long nextSourceEpoch,
                                     List<CellUpdate> sourceCells,List<ChannelUpdate> sourceRawInputs,byte[] nativePose) {
        if(pending!=null)throw new IllegalStateException("Native raw source cohort already prepared");
        if(!identity.equals(sourceAuthority))fail("Source world/lifetime/registry/resource identity mismatch");
        Objects.requireNonNull(sourceCells);Objects.requireNonNull(sourceRawInputs);
        boolean poseOnly=nextSourceEpoch==epoch&&nativePose!=null&&sourceCells.isEmpty();
        if(expectedSourceEpoch!=epoch||(!poseOnly&&nextSourceEpoch<=epoch)||nextSourceEpoch>U32)fail("Stale/nonmonotonic native source epoch");
        if(nativePose!=null&&lastPose==null)fail("Source pose outside admitted moving native tile");
        if(lastPose!=null&&nativePose==null)fail("Moving native tile requires one atomic current raw pose receipt");
        long[] q=null;if(nativePose!=null){q=decodePose(nativePose);
            if(q[2]!=lastPose[2]||q[3]!=lastPose[3]||q[11]!=lastPose[11]||q[46]!=lastPose[46]||q[9]!=lastPose[9])fail("Moving source lifetime/root/operation changed");
            if(q[4]<lastPose[4]||q[7]<lastPose[7]||(poseOnly&&q[7]==lastPose[7])||q[5]<lastPose[5])fail("Stale movement source revision/tick");
            if(poseOnly&&q[4]!=lastPose[4])fail("Moving geometry changed without source raw epoch");
        }
        Objects.requireNonNull(sourceCells);Objects.requireNonNull(sourceRawInputs);
        // Sort by native cell order: deterministic dictionary append even if
        // source events arrive in arbitrary position order.
        TreeMap<Integer,Cell> changed=new TreeMap<>();
        for(CellUpdate cellUpdate:sourceCells){int i=cellIndex(cellUpdate.position);if(changed.put(i,cellUpdate.cell)!=null)fail("Duplicate source cell update");}
        TreeMap<Integer,Byte> writes=new TreeMap<>();
        if(nativePose!=null)for(int i=8;i<248;i++)putByte(writes,poseOffset+i,nativePose[i]);
        Map<Cell,Integer> newIds=new HashMap<>();
        List<Cell> appended=new ArrayList<>();Map<Integer,Integer> indexWrites=new HashMap<>();List<UnboundRoot> unbound=new ArrayList<>();
        for(var e:changed.entrySet()){
            int i=e.getKey();Cell c=e.getValue();if(c.statePlusOne()>identity.sourceRegistryStateCount())fail("Source raw state outside authenticated original registry");Integer id=dictionaryIds.get(c);
            if(id==null)id=newIds.get(c);
            if(id==null){
                int n=dictionary.size()+appended.size();if(n>=dictCapacity)throw new RepartitionRequired("Actual native raw optical dictionary full; new certified tile required");
                id=n;newIds.put(c,id);appended.add(c);
                int at=dictStart+12*id;putWord(writes,at,4,c.a(wideOptical));putWord(writes,at+4,3,c.b());putWord(writes,at+7,5,c.c());
            }
            if(indexes[i]!=id){putByte(writes,128+i,palette[id]);indexWrites.put(i,id);}
            Set<Integer> allowed=roots.get(i);if(allowed!=null&&!allowed.contains(c.statePlusOne))unbound.add(new UnboundRoot(position(i),c.statePlusOne));
        }
        // Only compiler-declared original raw data fields. Unknown channels
        // fail, rather than silently treating server-selected data as input.
        Set<String> seen=new HashSet<>();Set<Channel> checksums=new HashSet<>();
        for(ChannelUpdate u:sourceRawInputs){
            Channel ch=channels.get(u.name);if(ch==null||!seen.add(u.name)||u.rawWords.length!=ch.words())fail("Unknown/duplicate source raw-data channel or wrong word extent");
            for(int j=0;j<ch.words();j++)putWord(writes,ch.offset()+j*ch.digits(),ch.digits(),u.rawWords[j]);
            if(ch.checksumWordCount()>0)checksums.add(ch);
        }
        // Compute checksums only over declared source raw channel groups.
        Set<Integer> writtenChecksums=new HashSet<>();
        for(Channel ch:checksums)if(writtenChecksums.add(ch.checksumOffset())){
            long h=0x811c9dc5L;
            for(int i=0;i<ch.checksumWordCount();i++){long v=decodeOverlay(writes,ch.checksumStart()+i*5,5);h=((h^v)*0x01000193L)&U32;}
            putWord(writes,ch.checksumOffset(),5,h);
        }
        long[] h=header.clone();h[2]=nextSourceEpoch;h[11]=dictionary.size()+appended.size();h[24]=fnv(h,24);
        putWord(writes,10,5,h[2]);putWord(writes,55,5,h[11]);putWord(writes,120,5,h[24]);
        List<Rect> rects=rectangles(writes);
        pending=new Plan(this,epoch,nextSourceEpoch,transportRevision,rects,writes,appended,indexWrites,unbound,(int)h[11],q);return pending;
    }

    /** Only call after successful exact native Gallery sparse cohort acknowledgement. */
    public synchronized void commit(Plan p,long actualTransportRevision){
        if(p==null||p!=pending||p.owner!=this||p.priorEpoch!=epoch||p.expectedTransportRevision!=transportRevision)fail("Native raw source plan ownership/revision");
        long expected=p.writes.isEmpty()?transportRevision:transportRevision+1;
        if(actualTransportRevision!=expected)fail("Native raw transport acknowledgement revision mismatch");
        for(var e:p.writes.entrySet())raw[e.getKey()]=e.getValue();
        for(Cell c:p.appended){dictionaryIds.put(c,dictionary.size());dictionary.add(c);}
        p.cellIndexes.forEach((i,v)->indexes[i]=v);
        epoch=p.nextEpoch;transportRevision=actualTransportRevision;header[2]=epoch;header[11]=p.nextCount;header[24]=fnv(header,24);if(p.nextPose!=null)lastPose=p.nextPose.clone();pending=null;
    }
    public synchronized void abort(Plan p){if(p!=pending||p==null||p.owner!=this)fail("Native raw source plan ownership");pending=null;}

    private void putByte(Map<Integer,Byte> writes,int at,byte value){
        if(at<0||at>=PAGE_BYTES||!mutable.get(at))fail("Source attempted immutable native resource mutation");
        if(raw[at]==value)writes.remove(at);else writes.put(at,value);
    }
    private void putWord(Map<Integer,Byte> writes,int at,int digits,long value){
        if(value<0||value>U32||digits<1||digits>5)fail("Raw source word unsigned extent");
        byte[] b=new byte[digits];for(int i=digits-1;i>=0;i--){b[i]=palette[(int)(value%BASE)];value/=BASE;}
        if(value!=0)fail("Raw source value overflows declared native word digits");
        for(int i=0;i<digits;i++)putByte(writes,at+i,b[i]);
    }
    private long decode(byte[] b,int at,int digits){
        if(at<0||digits<1||digits>5||at+digits>b.length)fail("Native raw packet word extent");
        long v=0;for(int i=0;i<digits;i++){int x=inverse[b[at+i]&255];if(x<0)fail("Invalid native palette word");v=v*BASE+x;if(v>U32)fail("Native raw uint32 overflow");}return v;
    }
    private long decodeOverlay(Map<Integer,Byte> writes,int at,int digits){
        long v=0;for(int i=0;i<digits;i++){int k=at+i;if(k<0||k>=PAGE_BYTES)fail("Raw source checksum word extent");int x=inverse[writes.getOrDefault(k,raw[k])&255];if(x<0)fail("Native source checksum palette");v=v*BASE+x;if(v>U32)fail("Native raw uint32 overflow");}return v;
    }
    private List<Rect> rectangles(TreeMap<Integer,Byte> writes){
        List<Span> spans=new ArrayList<>();int start=-1,last=-1;
        for(int at:writes.keySet()){
            if(start<0){start=last=at;continue;}
            // Moving pose/environment words have scattered base192 digits.
            // Merge only short gaps inside an admitted raw range; a native
            // patch header costs at least several bytes, so this avoids
            // dozens of tiny native map packets per source motion cohort.
            // Preserve exact single-byte static raw ABI4 behavior.
            boolean near=at==last+1||(moving()&&at-last-1<=12&&mutable.nextClearBit(last+1)>=at);
            if(near&&at/MAP_WIDTH==start/MAP_WIDTH){last=at;continue;}
            spans.add(new Span(start%MAP_WIDTH,start/MAP_WIDTH,last-start+1,1));start=last=at;
        }
        if(start>=0)spans.add(new Span(start%MAP_WIDTH,start/MAP_WIDTH,last-start+1,1));
        spans=mergeVertical(spans);
        if(spans.size()>MAX_RECTANGLES){
            // Bounded fallback spans only changed rows within each certified
            // mutable range. Never span original immutable geometry/material
            // bank or combine with unrelated raw channel sections.
            List<Span> coarse=new ArrayList<>();
            for(int j=0;j<ranges.length;j+=2){
                int a=ranges[j],b=ranges[j+1];
                var sub=writes.subMap(a,true,b,false);if(sub.isEmpty())continue;
                int first=sub.firstKey(),end=sub.lastKey();
                for(int y=first/MAP_WIDTH;y<=end/MAP_WIDTH;y++){
                    int lo=Math.max(a,y*MAP_WIDTH),hi=Math.min(b,(y+1)*MAP_WIDTH);
                    var row=sub.subMap(lo,true,hi,false);if(row.isEmpty())continue;
                    int x=row.firstKey(),z=row.lastKey();coarse.add(new Span(x%MAP_WIDTH,y,z-x+1,1));
                }
            }
            spans=mergeVertical(coarse);
        }
        if(spans.size()>MAX_RECTANGLES)throw new RepartitionRequired("Native source raw change requires too many sparse rectangles for one atomic tile");
        List<Rect> result=new ArrayList<>();BitSet covered=new BitSet(PAGE_BYTES);
        for(Span s:spans){
            byte[] b=new byte[s.w*s.h];
            for(int y=0;y<s.h;y++)for(int x=0;x<s.w;x++){int at=(s.y+y)*MAP_WIDTH+s.x+x;if(covered.get(at)||!mutable.get(at))fail("Native source patch overlaps raw authority range");covered.set(at);b[y*s.w+x]=writes.getOrDefault(at,raw[at]);}
            result.add(new Rect(s.x,s.y,s.w,s.h,b));
        }
        return result;
    }
    private static List<Span> mergeVertical(List<Span> spans){
        // Rows with the same x/width can be joined without including any
        // other raw bytes. Existing flat run order may contain several runs
        // per row, so index by x,width and previous bottom.
        Map<Long,Integer> last=new HashMap<>();List<Span> result=new ArrayList<>();
        for(Span s:spans){long key=((long)s.x<<32)|Integer.toUnsignedLong(s.w);Integer i=last.get(key);
            if(i!=null){Span p=result.get(i);if(p.y+p.h==s.y){result.set(i,new Span(p.x,p.y,p.w,p.h+s.h));continue;}}
            last.put(key,result.size());result.add(s);
        }
        return result;
    }
    private int cellIndex(Pos p){long x=(long)p.x-ox,y=(long)p.y-oy,z=(long)p.z-oz;if(x<0||x>=nx||y<0||y>=ny||z<0||z>=nz)fail("Source update outside native tile dependency closure");return (int)((y*nz+z)*nx+x);}
    private Pos position(int i){int x=i%nx,z=(i/nx)%nz,y=i/(nx*nz);return new Pos(ox+x,oy+y,oz+z);}
    private void requireMutable(int a,int b){if(a<0||b<a||b>PAGE_BYTES||mutable.nextClearBit(a)<b)fail("Source raw range not authorized by immutable compiler catalog");}
    private static long fnv(long[] w,int n){long h=0x811c9dc5L;for(int i=0;i<n;i++)h=((h^w[i])*0x01000193L)&U32;return h;}
    private static int dimension(long d){if(d<=0||d>128)fail("Native source tile dimension");return(int)d;}
    private static int bound(long n){if(n<0||n>=PAGE_BYTES)fail("Native page address extent");return(int)n;}
    private static boolean nibble(int x){return x>=0&&x<=15;}
    private static void requireText(String s){if(s==null||s.isEmpty()||s.length()>512||!s.equals(s.strip()))fail("Source identity/text invalid");}
    private static void requireDigest(String s){if(s==null||!s.matches("[0-9a-f]{64}"))fail("Source SHA256 identity");}
    private static String sha(byte[] b){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}catch(Exception e){throw new IllegalStateException(e);}}
    private static void fail(String s){throw new IllegalArgumentException(s);}
}
