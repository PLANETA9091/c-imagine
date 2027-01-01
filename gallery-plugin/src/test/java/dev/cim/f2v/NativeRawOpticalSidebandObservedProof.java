package dev.cim.f2v;
import com.google.gson.*;
import java.util.*;
import java.nio.file.*;
import java.security.*;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.material.MapColor;

public final class NativeRawOpticalSidebandObservedProof{
 static JsonObject read(Path p)throws Exception{return JsonParser.parseString(Files.readString(p)).getAsJsonObject();}
 static byte[] bytes(JsonArray a){byte[] b=new byte[a.size()];for(int i=0;i<b.length;i++)b[i]=(byte)a.get(i).getAsInt();return b;}
 static long[] longs(JsonArray a){long[] b=new long[a.size()];for(int i=0;i<b.length;i++)b[i]=a.get(i).getAsLong();return b;}
 static int[] ints(JsonArray a){int[] b=new int[a.size()];for(int i=0;i<b.length;i++)b[i]=a.get(i).getAsInt();return b;}
 static String sha(byte[] b)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}
 static NativeRawNeighborOperation.SourceTick state(JsonObject frame,JsonObject ops,NativeAuthenticatedRawOperationCohort.Scope scope,int rev,byte[] receipt)throws Exception{
  Map<NativeRawNeighborOperation.Position,Integer> mats=new HashMap<>();
  for(var op0:ops.getAsJsonArray("roots")){var op=op0.getAsJsonObject();var slots=op.getAsJsonArray("materialSlotPositions");var materials=op.getAsJsonArray("phaseOperands").get(rev).getAsJsonObject().getAsJsonArray("rawMaterialSourceStatePlusOne");for(int k=0;k<slots.size();k++){int[] pos=ints(slots.get(k).getAsJsonArray());if(!materials.get(k).isJsonNull()){var p=new NativeRawNeighborOperation.Position(pos[0],pos[1],pos[2]);int m=materials.get(k).getAsInt();var old=mats.putIfAbsent(p,m);if(old!=null&&old!=m)throw new AssertionError("Conflicting original overlapped material");}}}
  Map<NativeRawNeighborOperation.Position,NativeRawNeighborOperation.Fact> facts=new HashMap<>();for(var v:frame.getAsJsonArray("cells")){var c=v.getAsJsonObject();int[] xy=ints(c.getAsJsonArray("pos"));var p=new NativeRawNeighborOperation.Position(xy[0],xy[1],xy[2]);facts.put(p,new NativeRawNeighborOperation.Fact(c.get("wireNativeId").getAsInt()+1,mats.get(p)));}
  return new NativeRawNeighborOperation.SourceTick(scope.sourceLifetime(),scope.registrySHA256(),rev,frame.get("tick").getAsLong(),sha(receipt),facts);
 }
 static NativeRawOpticalSidebandOperation.Tick optical(JsonObject frame,NativeRawNeighborOperation.SourceTick state)throws Exception{
  Map<NativeRawNeighborOperation.Position,NativeRawOpticalSidebandOperation.Fact> facts=new HashMap<>();
  for(var v:frame.getAsJsonArray("samples")){var sample=v.getAsJsonObject();int[] root=ints(sample.getAsJsonArray("sourcePosition"));
   for(var e:sample.getAsJsonArray("sourceOpticalContext")){var cell=e.getAsJsonObject();int[] off=ints(cell.getAsJsonArray("offset"));var f=cell.getAsJsonObject("facts");var pos=new NativeRawNeighborOperation.Position(root[0]+off[0],root[1]+off[1],root[2]+off[2]);
    var optic=new NativeRawOpticalSidebandOperation.Fact(f.get("nativeStatePlusOne").getAsInt(),f.get("sky").getAsInt(),f.get("block").getAsInt(),f.get("shadeBrightnessBits").getAsInt(),f.get("lightBlock").getAsInt(),f.get("lightEmission").getAsInt(),f.get("flags").getAsInt());
    var old=facts.putIfAbsent(pos,optic);if(old!=null&&!old.equals(optic))throw new AssertionError("Conflicting overlapped native source optical fields");
   }
  }
  var shade=frame.getAsJsonObject("sourceDimensionShade");List<Integer> shades=new ArrayList<>();for(var e:shade.getAsJsonArray("shadedF32Bits"))shades.add(e.getAsInt());int us=shade.getAsJsonArray("unshadedF32Bits").get(0).getAsInt();for(var e:shade.getAsJsonArray("unshadedF32Bits"))if(e.getAsInt()!=us)throw new AssertionError("Direction-dependent unshaded source");shades.add(us);
  return new NativeRawOpticalSidebandOperation.Tick(state.lifetime(),state.registrySHA256(),state.revision(),state.nativeTick(),state.actualContextSHA256(),facts,shades);
 }
 static long[] send(NativeRenderPageSession session,String pack,String[] keys,long[] rev,int[][] rect,byte[][][] bytes)throws Exception{
  List<NativeRenderPageSession.SparseUpdate> updates=new ArrayList<>();int active=0;for(int i=0;i<keys.length;i++){List<NativeRenderPageSession.Patch> patch=new ArrayList<>();for(int j=0;j<bytes[i].length;j++)patch.add(new NativeRenderPageSession.Patch(rect[i][j*4],rect[i][j*4+1],rect[i][j*4+2],rect[i][j*4+3],bytes[i][j]));if(!patch.isEmpty())active++;updates.add(new NativeRenderPageSession.SparseUpdate(keys[i],rev[i],patch));}
  final int count=active;Map<String,byte[]> nativeViews=new HashMap<>();session.publishSparse(pack,updates,d->{if(d.size()!=count)throw new AssertionError("Source optical unchanged lease emitted or changed lease omitted");
   var fit=NativeBundlePatchPlanner.fit(d,Math.max(1,count),session::snapshot);if(fit.stream().mapToInt(x->x.patches().size()).sum()>Math.max(1,count))throw new AssertionError("Native bundle bound");
   for(var delta:fit){byte[] page=session.snapshot(delta.key()).colors();for(var p:delta.patches()){byte[] raw=p.colors();for(int y=0;y<p.height();y++)System.arraycopy(raw,y*p.width(),page,(p.y()+y)*128+p.x(),p.width());}nativeViews.put(delta.key(),page);}
  });for(var e:nativeViews.entrySet())if(!Arrays.equals(e.getValue(),session.snapshot(e.getKey()).colors()))throw new AssertionError("Native bounded packet coalescing changed raw state");return Arrays.stream(keys).mapToLong(session::revision).toArray();
 }
 public static void main(String[] args)throws Exception{
  SharedConstants.tryDetectVersion();Bootstrap.bootStrap();Path root=Path.of(args[0]),lit=Path.of(args[1]),cohort=lit.resolve("native-nine-root-rank-cohort-v1");byte[] receipt=Files.readAllBytes(cohort.resolve("receipt.json"));var manifest=read(cohort.resolve("receipt.json"));var orig=read(root.resolve("independent-native-source-proof.json"));var r=read(Path.of(args[2]));var p=read(Path.of(args[3]));byte[] rank=bytes(r.getAsJsonArray("packetBytes")),old=bytes(p.getAsJsonArray("packetBytes")),disp=bytes(r.getAsJsonArray("displacementPacketBytes")),keys=bytes(r.getAsJsonArray("keyTablePacketBytes")),tail=new byte[320];System.arraycopy(disp,0,tail,0,64);System.arraycopy(keys,0,tail,64,256);int[] colors=new int[256];for(int i=0;i<256;i++)colors[i]=MapColor.getColorFromPackedId(i);var generation=NativeGikRankPaletteTransport.qualify(old,rank,disp,keys,longs(r.getAsJsonArray("occupancyMasks")),ints(r.getAsJsonArray("occupancyPrefixes")),colors,sha(rank),sha(tail));
  var scope=new NativeAuthenticatedRawOperationCohort.Scope(UUID.fromString(orig.get("sourceFixtureLifetime").getAsString()),orig.get("sourceRegistrySha256").getAsString(),"182e01ddf6bca2c514dcc760e4a9bf1b7c201918",sha(rank),sha(tail),UUID.randomUUID(),UUID.randomUUID());Map<String,int[]> ranges=new HashMap<>();
  for(String bank:List.of("casing-resident-pages-lit-rank","crop-resident-pages-lit-rank"))for(var rr:read(lit.resolve(bank).resolve("receipt.json")).getAsJsonArray("rootResults")){var row=rr.getAsJsonObject();var arr=row.getAsJsonArray("mutableRanges");int[] flat=new int[arr.size()*2];for(int i=0;i<arr.size();i++){flat[i*2]=arr.get(i).getAsJsonArray().get(0).getAsInt();flat[i*2+1]=arr.get(i).getAsJsonArray().get(1).getAsInt();}ranges.put(row.getAsJsonArray("root").toString(),flat);}
  List<List<NativeAuthenticatedRawOperationCohort.Frame>> frames=new ArrayList<>();Map<String,String> imm=new HashMap<>();int n=0;for(var pp:manifest.getAsJsonArray("phases")){var rows=new ArrayList<NativeAuthenticatedRawOperationCohort.Frame>();var phase=pp.getAsJsonObject();for(var v:phase.getAsJsonArray("rootPages")){var page=v.getAsJsonObject();String key=page.get("root").toString();byte[] raw=Files.readAllBytes(cohort.resolve(page.get("nativeMapFile").getAsString()));int[] mutable=ranges.get(key);String digest=NativeAuthenticatedRawOperationCohort.immutableDigest(raw,mutable);if(imm.putIfAbsent(key,digest)!=null&&!imm.get(key).equals(digest))throw new AssertionError("source immutable program changed");var expected=new NativeAuthenticatedRawOperationCohort.Expected(scope,key,phase.get("revision").getAsLong(),page.get("sha256").getAsString(),digest,sha(receipt),mutable);rows.add(NativeAuthenticatedRawOperationCohort.admit(expected,raw,receipt,generation));n++;}frames.add(rows);}
  var ops=read(root.resolve("raw-cohort-cfc-operands.json"));
  var c=new NativeAuthenticatedRawOperationCohort(frames.getFirst());var s=new NativeRenderPageSession(scope.packSHA1());int id=100;for(var f:frames.getFirst())s.register(f.expected().key(),id++,f.snapshot(),f.mutableRanges());Map<String,NativeAuthenticatedRawOperationCohort.Frame> priorRows=new HashMap<>();for(var f:frames.getFirst())priorRows.put(f.expected().key(),f);int lowered=0,active=0,unchanged=0,wire=0,rawOpticalCellFacts=0;
  for(int ph=1;ph<frames.size();ph++){
   var phase=manifest.getAsJsonArray("phases").get(ph).getAsJsonObject();byte[] sourceReceipt=Files.readAllBytes(root.resolve(phase.get("phase").getAsString()+"-native-context.json"));var source=JsonParser.parseString(new String(sourceReceipt,java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();var rawState=state(source,ops,scope,ph,sourceReceipt);var rawOptics=optical(source,rawState);rawOpticalCellFacts+=rawOptics.facts().size();
   List<NativeAuthenticatedRawOperationCohort.Frame> actual=new ArrayList<>();for(var expected:frames.get(ph)){var prior=priorRows.get(expected.expected().key());var got=NativeRawOpticalSidebandOperation.lower(prior,rawState,rawOptics,sourceReceipt,generation);if(!Arrays.equals(got.snapshot(),expected.snapshot())){byte[] a=got.snapshot(),b=expected.snapshot();int off=Arrays.mismatch(a,b);throw new AssertionError("Live optical source lowering differs from independent source rank page at "+ph+" "+prior.expected().key()+" offset "+off);}actual.add(got);priorRows.put(got.expected().key(),got);lowered++;}
   var result=c.prepare(actual).publish((pack,k,rev,rect,raw)->send(s,pack,k,rev,rect,raw));active+=result.changedPages();unchanged+=result.pages()-result.changedPages();wire+=result.bytes();for(var f:actual)if(!Arrays.equals(s.snapshot(f.expected().key()).colors(),f.snapshot()))throw new AssertionError("actual source raw native map mismatch");
  }
  if(lowered!=45||n!=54)throw new AssertionError("Original native raw optical context coverage");
  System.out.printf("PASS %d actual original rank-native pages, %d complete live optical+state/material lowerings, %d actual source union raw optical cells, 9 stable maps, %d changed and %d unchanged source leases, %d exact payload bytes across 5 transactions. No source-selected output transport or GPU claim.%n",n,lowered,rawOpticalCellFacts,active,unchanged,wire);
 }
}
