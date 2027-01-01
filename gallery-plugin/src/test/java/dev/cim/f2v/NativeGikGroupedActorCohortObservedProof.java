package dev.cim.f2v;
import com.google.gson.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
/** Source-only exact grouped admission. No target stock visual claim. */
public class NativeGikGroupedActorCohortObservedProof {
 static String sha(byte[] b)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}
 static JsonObject json(Path p)throws Exception{return JsonParser.parseString(Files.readString(p)).getAsJsonObject();}
 static void need(boolean b,String m){if(!b)throw new AssertionError(m);}
 static byte[] bytes(JsonObject j,String k){var a=j.getAsJsonArray(k);byte[] b=new byte[a.size()];for(int i=0;i<b.length;i++)b[i]=(byte)a.get(i).getAsInt();return b;}
 static void exactRank(TreeMap<Integer,List<NativeGikGroupedActorCohort.Frame>> frames,byte[] palette,Path rankPath,Path nativeColors)throws Exception{
  var rank=json(rankPath);int[] colors=new int[256];boolean[] found=new boolean[256];for(String line:Files.readAllLines(nativeColors)){String[] v=line.split(" ");if(v.length==3&&v[0].equals("packet")){int id=Integer.parseInt(v[1]);colors[id]=(int)Long.parseLong(v[2]);found[id]=true;}}for(boolean b:found)need(b,"missing stock native color");
  byte[] np=bytes(rank,"packetBytes"),disp=bytes(rank,"displacementPacketBytes"),keys=bytes(rank,"keyTablePacketBytes"),tail=new byte[320];System.arraycopy(disp,0,tail,0,64);System.arraycopy(keys,0,tail,64,256);
  long[] mask=new long[8];int[] prefix=new int[8];for(int i=0;i<8;i++){mask[i]=rank.getAsJsonArray("occupancyMasks").get(i).getAsLong();prefix[i]=rank.getAsJsonArray("occupancyPrefixes").get(i).getAsInt();}
  var generation=NativeGikRankPaletteTransport.qualify(palette,np,disp,keys,mask,prefix,colors,sha(np),sha(tail));int maps=0,patches=0;
  Map<String,NativeGikGroupedActorCohort.Frame> previous=new HashMap<>();for(var entry:frames.entrySet())for(var f:entry.getValue()){
    var page=generation.transcode(f.snapshot(),f.originalMapSHA256());need(page.geometryABI()==1&&Arrays.equals(generation.reverse(page.nativeMap(),f.originalMapSHA256()),f.snapshot()),"original grouped rank canonical reverse");maps++;
    var before=previous.put(f.expected().key(),f);if(before!=null){var prior=generation.transcode(before.snapshot(),before.originalMapSHA256());byte[] actual=prior.nativeMap();for(var canonical:NativeRenderPageSession.patches(before.snapshot(),f.snapshot())){var patch=prior.transcodePatch(canonical);byte[] raw=patch.colors();for(int y=0;y<patch.height();y++)System.arraycopy(raw,y*patch.width(),actual,(patch.y()+y)*128+patch.x(),patch.width());patches++;}need(Arrays.equals(actual,page.nativeMap()),"original grouped sparse rank exact");}
  }
  System.out.printf("PASS exact native rank wire on %d original forest ABI1 maps and %d sparse native patch conversions; endpoint compression not used%n",maps,patches);
 }
 public static void main(String[] args)throws Exception{
  Path d=Path.of(args[0]);byte[] strict=Files.readAllBytes(d.resolve("strict-original-source-admission.json"));JsonObject s=json(d.resolve("strict-original-source-admission.json"));String sh=sha(strict),cx=s.get("sourceNativeContextReceiptSHA256").getAsString(),mf=s.get("sourceFixtureManifestSHA256").getAsString();
  var p=json(Path.of(args[1])).getAsJsonArray("packetBytes");byte[] palette=new byte[p.size()];for(int i=0;i<palette.length;i++)palette[i]=(byte)p.get(i).getAsInt();
  String pack="1".repeat(40);UUID w=UUID.randomUUID(),v=UUID.randomUUID();TreeMap<Integer,List<NativeGikGroupedActorCohort.Frame>> frames=new TreeMap<>();
  int controls=0,anchors=0;for(var e:json(d.resolve("receipt.json")).getAsJsonArray("rows")){var row=e.getAsJsonObject();UUID id=UUID.fromString(row.get("sourceUUID").getAsString());int frame=row.get("sourceFrame").getAsInt();byte[] raw=Files.readAllBytes(d.resolve(row.get("nativeMapFile").getAsString()));var expected=new NativeGikGroupedActorCohort.Expected(id.toString(),pack,w,v,id,frame,sh,cx,mf);var a=NativeGikGroupedActorCohort.admit(raw,palette,strict,expected);need(Arrays.equals(a.snapshot(),raw)&&!a.liveAdaptiveClockAdmitted(),"source bytes mismatch");frames.computeIfAbsent(frame,k->new ArrayList<>()).add(a);anchors+=a.anchors().size();for(int at:new int[]{0,15050,15600}){byte[] corrupt=raw.clone();corrupt[at]^=1;try{NativeGikGroupedActorCohort.admit(corrupt,palette,strict,expected);throw new AssertionError("corrupt source admitted");}catch(IllegalArgumentException ex){controls++;}}}
  need(frames.size()==6&&frames.firstEntry().getValue().size()==2&&anchors==84,"original grouping census");var initial=frames.firstEntry().getValue();var cohort=new NativeGikGroupedActorCohort(pack,initial);var session=new NativeRenderPageSession(pack);int id=1;for(var a:initial)session.register(a.expected().key(),id++,a.snapshot(),a.mutableRanges());
  int count=0,symbols=0,rectangles=0,bytes=0;
  for(int n=1;n<6;n++){var next=frames.get(n);var result=cohort.prepare(next).publish((pk,keys,rev,rect,payload)->{List<NativeRenderPageSession.SparseUpdate> updates=new ArrayList<>();for(int i=0;i<keys.length;i++){List<NativeRenderPageSession.Patch> patches=new ArrayList<>();for(int j=0;j<payload[i].length;j++)patches.add(new NativeRenderPageSession.Patch(rect[i][4*j],rect[i][4*j+1],rect[i][4*j+2],rect[i][4*j+3],payload[i][j]));updates.add(new NativeRenderPageSession.SparseUpdate(keys[i],rev[i],patches));}session.publishSparse(pk,updates,x->{});return Arrays.stream(rev).map(x->x+1).toArray();});count+=result.pages();symbols+=result.changedSymbols();rectangles+=result.nativeRectangles();bytes+=result.nativePatchBytes();for(var a:next)need(Arrays.equals(session.snapshot(a.expected().key()).colors(),a.snapshot()),"actual native host bytes mismatch");}
  if(args.length==4)exactRank(frames,palette,Path.of(args[2]),Path.of(args[3]));
  System.out.printf("PASS 12 source pages, %d exact original carrier anchors from 2 shared maps, %d stable page revisions, %d changed symbols, %d rectangles, %d bytes; %d corruption refusals; source-only no native game claim%n",anchors,count,symbols,rectangles,bytes,controls);
 }
}
