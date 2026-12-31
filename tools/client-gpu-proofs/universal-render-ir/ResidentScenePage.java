package dev.cim.renderir;

import java.util.*;
import java.security.*;

/**
 * Generic online raw scene state transport for a stable resident source-program
 * page. No geometry selection/rendering, source shaders, pack edits or final
 * color computation. Source native world/scene lifetime + resource generation
 * admitted by coordinator; native packet bridge sends prepared rectangles in
 * one actual packet bundle. Immutable source page bytes never change.
 */
public final class ResidentScenePage {
 public static final int BASE=192,SIZE=16384,MAGIC=0x43494d43;
 public record Cell(int x,int y,int z){}
 public record Optical(int packedStateSkyBlock,int packedProperties,int shadeBits){
  public Optical {
   int id=packedStateSkyBlock&0x1ffff;
   if(packedStateSkyBlock<0||packedStateSkyBlock>=0x2000000||packedProperties<0||packedProperties>=65536||
      (id==0&&(packedStateSkyBlock!=0||packedProperties!=0||shadeBits!=0))||
      (id!=0&&!Float.isFinite(Float.intBitsToFloat(shadeBits))))throw new IllegalArgumentException("invalid raw original optical fact");
  }
  int statePlusOne(){return packedStateSkyBlock&0x1ffff;}
 }
 public record Identity(UUID world,UUID scene,String sourceGeneration,int tileX,int tileY,int tileZ){
  public Identity {Objects.requireNonNull(world);Objects.requireNonNull(scene);if(sourceGeneration==null||sourceGeneration.isBlank())throw new IllegalArgumentException("source generation absent");}
 }
 public record Patch(int x,int y,int width,int height,byte[] rawMapSymbols){
  public Patch {if(x<0||y<0||width<1||height<1||x+width>128||y+height>128||rawMapSymbols.length!=width*height)throw new IllegalArgumentException("invalid native map rectangle");rawMapSymbols=rawMapSymbols.clone();}
  @Override public byte[] rawMapSymbols(){return rawMapSymbols.clone();}
 }
 public record Update(Cell position,Optical facts){public Update{Objects.requireNonNull(position);Objects.requireNonNull(facts);}}
 private final Identity id;private final byte[] raw,palette;private final int[] inverse=new int[256],symbols=new int[SIZE],h=new int[25];
 private final List<Optical> dictionary;private final Map<Optical,Integer> dictIds;
 private final Cell origin;private final int sx,sy,sz,width,capacity,count,stateLimit;
 private final String rawSha,immutableSha;
 private final int poseOffset;private final int[] poseWords;
 private ResidentScenePage(Identity id,byte[] raw,byte[] palette,int stateLimit){
  this.id=Objects.requireNonNull(id);this.raw=raw.clone();this.palette=palette.clone();this.stateLimit=stateLimit;
  require(raw.length==SIZE&&palette.length==BASE&&stateLimit>0&&stateLimit<=0x1ffff,"invalid native map/state domain");
  Arrays.fill(inverse,-1);for(int i=0;i<BASE;i++){int b=palette[i]&255;require(inverse[b]<0,"duplicate actual native palette");inverse[b]=i;}
  for(int i=0;i<SIZE;i++){int v=inverse[raw[i]&255];require(v>=0,"unknown native map symbol");symbols[i]=v;}
  for(int i=0;i<25;i++)h[i]=word(i*5,5);
  require(h[0]==MAGIC&&(h[1]==1||h[1]==3||h[1]==4||h[1]==5)&&h[24]==checksum(h,24),"native resident header");
  require(h[23]>h[22]&&h[23]<=SIZE,"invalid used range");
  for(int i=14;i<23;i++)require(h[i]>=128&&h[i]<h[i+1],"invalid page table ordering");
  origin=new Cell(h[3],h[4],h[5]);sx=h[6];sy=h[7];sz=h[8];width=h[10];capacity=(h[15]-h[14])/12;
  require(sx>0&&sy>0&&sz>0&&sx<=128&&sy<=128&&sz<=128&&width>=1&&width<=2,"raw scene grid");
  count=Math.multiplyExact(Math.multiplyExact(sx,sy),sz);
  require(count<=(h[14]-128)/width&&capacity>0&&capacity<=BASE*BASE&&h[11]>0&&h[11]<=capacity&&h[11]<=(width==1?BASE:BASE*BASE),"raw scene capacity");
  var d=new ArrayList<Optical>();var di=new HashMap<Optical,Integer>();
  for(int i=0;i<h[11];i++){int off=h[14]+12*i;Optical cell=new Optical(word(off,4),word(off+4,3),word(off+7,5));require(cell.statePlusOne()<=stateLimit,"raw state outside admitted source registry");require(di.put(cell,i)==null,"duplicate source optical dictionary cell");d.add(cell);}
  require(d.get(0).equals(new Optical(0,0,0)),"zero unknown optical row");
  for(int i=0;i<count;i++)require(word(128+i*width,width)<d.size(),"unbound raw optical dictionary index");
  int po=-1;int[] pw=null;
  if(h[1]>=3){int tail=word(125,3);require(tail>=h[22]&&tail+60<=h[23]&&word(tail,5)==0x43495253,"invalid resident dispatch pointer");
   if(h[1]==5){
    require(word(tail+5,5)==3&&tail+80<=h[23],"invalid moving dispatch ABI");
    int[] dh=new int[16];for(int i=0;i<16;i++)dh[i]=word(tail+5*i,5);
    require(dh[15]==checksum(dh,15),"moving dispatch checksum");
    po=dh[12];require(po>=128+count*width&&po+256<=h[14],"moving pose overlaps raw context/program");
    pw=poseAt(symbols,po);require(pw[46]==dh[13]&&pw[11]==dh[14],"moving pose lifetime/generation bind");
   }
  }
  poseOffset=po;poseWords=pw;
  dictionary=List.copyOf(d);dictIds=Map.copyOf(di);
  rawSha=sha(raw);immutableSha=sha(Arrays.copyOfRange(raw,h[15],SIZE));
 }
 public static ResidentScenePage read(Identity id,byte[] raw,byte[] actualMapPalette,int admittedSourceStateLimit){return new ResidentScenePage(id,raw,actualMapPalette,admittedSourceStateLimit);}
 public Identity identity(){return id;}public long epoch(){return Integer.toUnsignedLong(h[2]);}
 public String sha256(){return rawSha;}public String immutableSha256(){return immutableSha;}
 public byte[] rawBytes(){return raw.clone();}public Cell origin(){return origin;}public int count(){return count;}
 public Cell coordinate(int i){require(i>=0&&i<count,"raw grid index");return new Cell(origin.x()+i%sx,origin.y()+i/(sx*sz),origin.z()+(i/sx)%sz);}
 public boolean contains(Cell p){long x=(long)p.x()-origin.x(),y=(long)p.y()-origin.y(),z=(long)p.z()-origin.z();return x>=0&&x<sx&&y>=0&&y<sy&&z>=0&&z<sz;}
 private int index(Cell p){require(contains(p),"outside source optical tile");return ((p.y()-origin.y())*sz+(p.z()-origin.z()))*sx+p.x()-origin.x();}
 public Optical optical(Cell p){return dictionary.get(word(128+index(p)*width,width));}
 private int word(int off,int n){require(off>=0&&n>=1&&off+n<=SIZE,"symbol read range");long v=0;for(int i=0;i<n;i++)v=v*BASE+symbols[off+i];require(v<=0xffffffffL,"unsigned native word overflow");return (int)v;}
 private static void set(int[] a,int off,int n,int value){long v=Integer.toUnsignedLong(value);for(int i=n-1;i>=0;i--){a[off+i]=(int)(v%BASE);v/=BASE;}require(v==0,"native word insufficient digits");}
 private static int[] poseAt(int[] syms,int off){
  int[] guard={191,42,157,83,3,179,62,7};
  for(int i=0;i<8;i++)require(syms[off+i]==guard[i]&&syms[off+248+i]==guard[7-i],"moving native pose row guard");
  int[] w=new int[48];for(int j=0;j<48;j++){long x=0;for(int i=0;i<5;i++)x=x*BASE+syms[off+8+5*j+i];require(x<=0xffffffffL,"moving pose word overflow");w[j]=(int)x;}
  require(w[0]==0x43494d53&&w[1]==1&&w[47]==checksum(w,47),"moving native pose row checksum");
  return w;
 }
 public Optional<byte[]> rawPoseRow(){return poseOffset<0?Optional.empty():Optional.of(Arrays.copyOfRange(raw,poseOffset,poseOffset+256));}
 public boolean newerThan(ResidentScenePage old){
  if(!id.equals(old.id)||!immutableSha.equals(old.immutableSha))return false;
  return epoch()>old.epoch()||(epoch()==old.epoch()&&poseWords!=null&&old.poseWords!=null&&Long.compareUnsigned(tick(poseWords,7),tick(old.poseWords,7))>0);
 }
 private static long tick(int[] w,int lo){return Integer.toUnsignedLong(w[lo])|(Integer.toUnsignedLong(w[lo+1])<<32);}
 private static int checksum(int[] a,int n){int v=0x811c9dc5;for(int i=0;i<n;i++)v=(v^a[i])*0x01000193;return v;}
 private static void require(boolean v,String info){if(!v)throw new IllegalArgumentException(info);}
 private static String sha(byte[] b){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}catch(Exception e){throw new IllegalStateException(e);}}
 public ResidentScenePage update(long sourceEpoch,Collection<Update> changes){return update(sourceEpoch,changes,null);}
 public ResidentScenePage update(long sourceEpoch,Collection<Update> changes,byte[] newPoseRow){
  boolean poseOnly=sourceEpoch==epoch()&&newPoseRow!=null&&changes.isEmpty();
  require((sourceEpoch>epoch()||poseOnly)&&sourceEpoch<=0xffffffffL,"stale/rebound source epoch");
  var ordered=new TreeMap<Integer,Optical>();
  for(Update u:changes){require(u.facts.statePlusOne()<=stateLimit,"raw state outside admitted registry");require(ordered.put(index(u.position),u.facts)==null,"duplicate source raw change");}
  int[] n=symbols.clone(),header=h.clone();
  if(newPoseRow!=null){
   require(poseOffset>=0&&newPoseRow.length==256,"moving raw pose outside admitted source scene");
   for(int i=0;i<256;i++){int v=inverse[newPoseRow[i]&255];require(v>=0,"unknown native pose palette symbol");n[poseOffset+i]=v;}
   int[] next=poseAt(n,poseOffset);
   require(next[2]==poseWords[2]&&next[3]==poseWords[3]&&next[11]==poseWords[11]&&next[46]==poseWords[46],"moving pose source entity/generation/lifetime changed");
   require(Integer.compareUnsigned(next[4],poseWords[4])>=0&&Long.compareUnsigned(tick(next,7),tick(poseWords,7))>=0&&(!poseOnly||Long.compareUnsigned(tick(next,7),tick(poseWords,7))>0)&&Long.compareUnsigned(tick(next,7),tick(next,5))>=0,"stale/reversed source native pose");
  }
  var ids=new HashMap<>(dictIds);var values=new ArrayList<>(dictionary);
  for(var e:ordered.entrySet()){
   Optical v=e.getValue();Integer slot=ids.get(v);
   if(slot==null){require(values.size()<capacity,"raw optical page full: split/rebind tile, retain old generation");slot=values.size();values.add(v);ids.put(v,slot);int at=h[14]+12*slot;set(n,at,4,v.packedStateSkyBlock);set(n,at+4,3,v.packedProperties);set(n,at+7,5,v.shadeBits);}
   set(n,128+e.getKey()*width,width,slot);
  }
  header[2]=(int)sourceEpoch;header[11]=values.size();header[24]=checksum(header,24);
  for(int j=0;j<25;j++)set(n,j*5,5,header[j]);
  byte[] next=new byte[SIZE];for(int i=0;i<SIZE;i++)next[i]=palette[n[i]];
  require(Arrays.equals(raw,h[15],SIZE,next,h[15],SIZE)&&Arrays.equals(raw,125,128,next,125,128),"immutable resident generation changed");
  ResidentScenePage p=read(id,next,palette,stateLimit);
  require(p.dictionary.subList(0,dictionary.size()).equals(dictionary),"optical dictionary renumbered");
  return p;
 }
 public static List<Patch> patches(byte[] before,byte[] after){
  require(before.length==SIZE&&after.length==SIZE,"native page size");
  var rect=new ArrayList<int[]>();
  for(int y=0;y<128;y++){int lo=128,hi=-1;for(int x=0;x<128;x++)if(before[y*128+x]!=after[y*128+x]){lo=Math.min(lo,x);hi=x;}
   if(hi<lo)continue;int w=hi-lo+1;int[] p=rect.isEmpty()?null:rect.get(rect.size()-1);
   if(p!=null&&p[0]==lo&&p[2]==w&&p[1]+p[3]==y)p[3]++;else rect.add(new int[]{lo,y,w,1});
  }
  var out=new ArrayList<Patch>();for(int[] r:rect){byte[] b=new byte[r[2]*r[3]];for(int j=0;j<r[3];j++)System.arraycopy(after,(r[1]+j)*128+r[0],b,j*r[2],r[2]);out.add(new Patch(r[0],r[1],r[2],r[3],b));}
  return List.copyOf(out);
 }
 /** Independent exact reconstruction of actual packet rectangle payloads. */
 public static byte[] applyPatches(byte[] base,List<Patch> patches){
  require(base.length==SIZE,"native page size");byte[] out=base.clone();
  for(Patch p:patches)for(int j=0;j<p.height;j++)System.arraycopy(p.rawMapSymbols,j*p.width,out,(p.y+j)*128+p.x,p.width);
  return out;
 }
 /** Prepare all constituent tile changes atomically from a single authoritative
  * source epoch. Overlapping world raw positions must agree before/after. */
 public static Map<Identity,ResidentScenePage> cohort(Collection<ResidentScenePage> tiles,long epoch,Collection<Update> sourceChanges){
  var all=new HashMap<Cell,Optical>();var delta=new HashMap<Cell,Optical>();var ids=new HashSet<Identity>();
  for(Update u:sourceChanges)require(delta.put(u.position,u.facts)==null,"duplicate cohort source change");
  UUID world=null,scene=null;String gen=null;
  for(ResidentScenePage p:tiles){
   if(world==null){world=p.id.world;scene=p.id.scene;gen=p.id.sourceGeneration;}else require(world.equals(p.id.world)&&scene.equals(p.id.scene)&&gen.equals(p.id.sourceGeneration),"cohort source generation/lifetime mismatch");
   require(ids.add(p.id),"duplicate tile identity");
   for(int i=0;i<p.count;i++){Cell c=p.coordinate(i);Optical fact=p.optical(c);if(fact.statePlusOne()==0)continue;Optical old=all.putIfAbsent(c,fact);require(old==null||old.equals(fact),"inconsistent overlapping known source tile raw facts");}
  }
  for(Cell c:delta.keySet())require(all.containsKey(c),"change outside resident source cohort");
  var out=new LinkedHashMap<Identity,ResidentScenePage>();
  for(ResidentScenePage p:tiles){var changes=new ArrayList<Update>();for(var e:delta.entrySet())if(p.contains(e.getKey())&&p.optical(e.getKey()).statePlusOne()!=0)changes.add(new Update(e.getKey(),e.getValue()));out.put(p.id,p.update(epoch,changes));}
  return Collections.unmodifiableMap(out);
 }
 /** Per viewer stable map lineage, advance only after native bundle send succeeds.
  * Caller must bind actual native map id/frame UUID to this identity. */
 public static final class Publication {
  public record Plan(Identity identity,UUID frameUuid,int nativeMapId,String previousSha,ResidentScenePage next,List<Patch> patches){}
  private final Identity identity;private final UUID frameUuid;private final int nativeMapId;private ResidentScenePage last;
  public Publication(Identity identity,UUID frameUuid,int nativeMapId){this.identity=Objects.requireNonNull(identity);this.frameUuid=Objects.requireNonNull(frameUuid);this.nativeMapId=nativeMapId;}
  public synchronized Plan prepare(ResidentScenePage next){
   require(identity.equals(next.id),"publication source tile identity changed");
   if(last!=null)require(next.newerThan(last),"stale/changed publication generation");
   List<Patch> patches=last==null?List.of(new Patch(0,0,128,128,next.raw)):patches(last.raw,next.raw);
   return new Plan(identity,frameUuid,nativeMapId,last==null?null:last.rawSha,next,patches);
  }
  public synchronized boolean admits(Plan p){
   return p!=null&&identity.equals(p.identity)&&frameUuid.equals(p.frameUuid)&&nativeMapId==p.nativeMapId&&Objects.equals(last==null?null:last.rawSha,p.previousSha)&&identity.equals(p.next.id)&&(last==null||p.next.newerThan(last));
  }
  public synchronized void commit(Plan p){
   require(admits(p),"publication superseded/wrong viewer lineage");
   last=p.next;
  }
  public synchronized String publishedSha(){return last==null?null:last.rawSha;}
 }
}
