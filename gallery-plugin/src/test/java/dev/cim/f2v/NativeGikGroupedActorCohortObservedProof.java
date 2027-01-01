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
 public static void main(String[] args)throws Exception{
  Path d=Path.of(args[0]);byte[] strict=Files.readAllBytes(d.resolve("strict-original-source-admission.json"));JsonObject s=json(d.resolve("strict-original-source-admission.json"));String sh=sha(strict),cx=s.get("sourceNativeContextReceiptSHA256").getAsString(),mf=s.get("sourceFixtureManifestSHA256").getAsString();
  var p=json(Path.of(args[1])).getAsJsonArray("packetBytes");byte[] palette=new byte[p.size()];for(int i=0;i<palette.length;i++)palette[i]=(byte)p.get(i).getAsInt();
  String pack="1".repeat(40);UUID w=UUID.randomUUID(),v=UUID.randomUUID();TreeMap<Integer,List<NativeGikGroupedActorCohort.Frame>> frames=new TreeMap<>();
  int controls=0,anchors=0;for(var e:json(d.resolve("receipt.json")).getAsJsonArray("rows")){var row=e.getAsJsonObject();UUID id=UUID.fromString(row.get("sourceUUID").getAsString());int frame=row.get("sourceFrame").getAsInt();byte[] raw=Files.readAllBytes(d.resolve(row.get("nativeMapFile").getAsString()));var expected=new NativeGikGroupedActorCohort.Expected(id.toString(),pack,w,v,id,frame,sh,cx,mf);var a=NativeGikGroupedActorCohort.admit(raw,palette,strict,expected);need(Arrays.equals(a.snapshot(),raw)&&!a.liveAdaptiveClockAdmitted(),"source bytes mismatch");frames.computeIfAbsent(frame,k->new ArrayList<>()).add(a);anchors+=a.anchors().size();for(int at:new int[]{0,15050,15600}){byte[] corrupt=raw.clone();corrupt[at]^=1;try{NativeGikGroupedActorCohort.admit(corrupt,palette,strict,expected);throw new AssertionError("corrupt source admitted");}catch(IllegalArgumentException ex){controls++;}}}
  need(frames.size()==6&&frames.firstEntry().getValue().size()==2&&anchors==84,"original grouping census");var initial=frames.firstEntry().getValue();var cohort=new NativeGikGroupedActorCohort(pack,initial);var session=new NativeRenderPageSession(pack);int id=1;for(var a:initial)session.register(a.expected().key(),id++,a.snapshot(),a.mutableRanges());
  int count=0,symbols=0,rectangles=0,bytes=0;
  for(int n=1;n<6;n++){var next=frames.get(n);var result=cohort.prepare(next).publish((pk,keys,rev,rect,payload)->{List<NativeRenderPageSession.SparseUpdate> updates=new ArrayList<>();for(int i=0;i<keys.length;i++){List<NativeRenderPageSession.Patch> patches=new ArrayList<>();for(int j=0;j<payload[i].length;j++)patches.add(new NativeRenderPageSession.Patch(rect[i][4*j],rect[i][4*j+1],rect[i][4*j+2],rect[i][4*j+3],payload[i][j]));updates.add(new NativeRenderPageSession.SparseUpdate(keys[i],rev[i],patches));}session.publishSparse(pk,updates,x->{});return Arrays.stream(rev).map(x->x+1).toArray();});count+=result.pages();symbols+=result.changedSymbols();rectangles+=result.nativeRectangles();bytes+=result.nativePatchBytes();for(var a:next)need(Arrays.equals(session.snapshot(a.expected().key()).colors(),a.snapshot()),"actual native host bytes mismatch");}
  System.out.printf("PASS 12 source pages, %d exact original carrier anchors from 2 shared maps, %d stable page revisions, %d changed symbols, %d rectangles, %d bytes; %d corruption refusals; source-only no native game claim%n",anchors,count,symbols,rectangles,bytes,controls);
 }
}
