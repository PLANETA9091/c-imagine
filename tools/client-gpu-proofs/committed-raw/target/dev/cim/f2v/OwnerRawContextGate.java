package dev.cim.f2v;
import java.io.*;import java.nio.file.*;import java.util.*;import com.google.gson.*;
/** Tag54 source semantic admission; actual packet/hide transport deliberately absent. */
final class OwnerRawContextGate {
 static final int UNKNOWN=8192,FACE_MASK=63,SOLID_RENDER=16384;
 enum Physical { AIR,NATIVE_FULL,NATIVE_PARTIAL,CUSTOM_FULL,CUSTOM_COPYCAT,UNSUPPORTED }
 record Source(int wire,String canonical,boolean air,boolean full,boolean copycat,boolean ordinaryPartial,boolean drawFull,String expectedCollisionMarker){}
 record Row(OwnerRawTileGate.At at,String canonical,Physical physical,Set<Integer> legacy,UUID primary,String currentEntitySha,NativeLightCoordinator.RawEntityBinding nativeEntity,NativeRawWitnessWire.ContextWitness nativeContext,long stateRevision,long lightRevision){Row{legacy=Set.copyOf(legacy);}}
 record Cell(int wire,int sky,int block,int aux,int materialWire,int shapeFlags){}
 record Snapshot(OwnerRawTileGate.Tile tile,UUID sourceSession,Map<OwnerRawTileGate.Column,OwnerRawTileGate.Revision> revisions,List<Row> rows){Snapshot{revisions=Map.copyOf(revisions);rows=List.copyOf(rows);}}
 record Plan(boolean eligible,String reason,List<Cell> raw,Set<Integer> hideOldDisplays,UUID sourceSession,Map<OwnerRawTileGate.Column,OwnerRawTileGate.Revision> revisions){Plan{raw=List.copyOf(raw);hideOldDisplays=Set.copyOf(hideOldDisplays);revisions=Map.copyOf(revisions);}static Plan no(String m){return new Plan(false,m,List.of(),Set.of(),null,Map.of());}}
 private final Map<String,Source> sources;
 private OwnerRawContextGate(Map<String,Source> s){sources=Map.copyOf(s);}
 static boolean copycat(int wire){return (wire&1)!=0&&wire>=48307&&wire<=48333;}
 static Source sourceForTest(int wire,String canonical,boolean air,boolean full,boolean copycat,boolean partial,boolean drawable,String shape){return new Source(wire,canonical,air,full,copycat,partial,drawable,shape);}
 static OwnerRawContextGate forTest(Map<String,Source> s){return new OwnerRawContextGate(s);}
 // CarrierCollision rounded an exact native rotated edge to "-0"; signed zero is numerically identical. No other coordinate is changed.
 static String canonicalCollisionMarker(String marker){if(marker==null)return null;String[] values=marker.split(",",-1);for(int i=0;i<values.length;i++)if(values[i].equals("-0"))values[i]="0";return String.join(",",values);}
 static String expectedCollisionMarker(int wire){
  if(!copycat(wire))return null;double[] lo={0,0,0},hi={1,1,1};int axis,sign;
  if(wire<=48321){int facing=(wire-48307)/4;axis=facing<2?2:0;sign=(facing==0||facing==2)?-1:1;if(sign>0)lo[axis]=.5;else hi[axis]=.5;boolean top=(((wire-48307)/2)&1)==0;if(top)lo[1]=.5;else hi[1]=.5;}
  else{int facing=(wire-48323)/2;axis=facing==0||facing==2?2:facing==1||facing==3?0:1;sign=facing==0||facing==3||facing==5?-1:1;if(sign>0)hi[axis]=3./16.;else lo[axis]=13./16.;}
  var join=new StringJoiner(",");for(double d:new double[]{lo[0],lo[1],lo[2],hi[0],hi[1],hi[2]}){String s=String.format(Locale.ROOT,"%.3f",d).replaceAll("0+$","").replaceAll("\\.$","");join.add(s);}return join.toString();
 }
 static OwnerRawContextGate load(Path registry,Path shapes,OwnerRawTileGate old)throws Exception{
  if(!OwnerRawTileGate.sha(registry).equals(OwnerRawTileGate.REGISTRY_SHA))throw new IOException("source registry identity");var ids=JsonParser.parseString(Files.readString(registry)).getAsJsonObject().getAsJsonObject("byNativeId");if(ids.size()!=77600)throw new IOException("source registry count");
  var out=new HashMap<String,Source>();int rows=0;try(var stream=Files.lines(shapes)){var it=stream.iterator();var head=JsonParser.parseString(it.next()).getAsJsonObject();if(!OwnerRawTileGate.REGISTRY_SHA.equals(head.get("registrySha256").getAsString()))throw new IOException("source shape registry identity");while(it.hasNext()){var j=JsonParser.parseString(it.next()).getAsJsonObject();if(!"state".equals(j.get("type").getAsString()))continue;int n=j.get("nativeId").getAsInt();String canonical=j.get("canonical").getAsString();if(!canonical.equals(ids.get(Integer.toString(n)).getAsString()))throw new IOException("source canonical id mismatch");rows++;var previous=old.certificate(canonical);boolean air=previous!=null&&previous.air(),full=previous!=null&&previous.opaqueFull(),drawable=previous!=null&&previous.drawable();boolean cc=copycat(n+1);if(cc&&(!canonical.startsWith("create:copycat_")||!canonical.contains("waterlogged=false")||!j.get("blockEntity").getAsBoolean()))throw new IOException("source copycat identity");boolean partial=!air&&!full&&!cc&&!j.get("blockEntity").getAsBoolean()&&!j.get("hasFluid").getAsBoolean()&&!j.get("hasOffsetFunction").getAsBoolean();if(air||full||cc||partial){var src=new Source(n+1,canonical,air,full,cc,partial,drawable,expectedCollisionMarker(n+1));if(out.put(OwnerRawTileGate.normalized(canonical),src)!=null)throw new IOException("ambiguous source state");}}}
  if(rows!=77600)throw new IOException("incomplete source shape map");return new OwnerRawContextGate(out);
 }
 Source source(String canonical){return sources.get(OwnerRawTileGate.normalized(canonical));}
 static boolean exactEntity(Row r){return r.currentEntitySha!=null&&r.nativeEntity!=null&&r.currentEntitySha.equals(r.nativeEntity.nativeEntitySha())&&OwnerRawTileGate.normalized(r.canonical).equals(OwnerRawTileGate.normalized(r.nativeEntity.canonical()))&&r.nativeEntity.actionNonce()!=null;}
 Plan prepare(Snapshot s,UUID expectedSession,Map<OwnerRawTileGate.Column,OwnerRawTileGate.Revision> current){
  if(expectedSession==null||!expectedSession.equals(s.sourceSession))return Plan.no("original source session mismatch");if(s.rows.size()!=1728||!s.revisions.keySet().equals(s.tile.columns())||!s.revisions.equals(current))return Plan.no("incomplete/stale 12^3 source context");
  var raw=new ArrayList<Cell>(1728);var hide=new LinkedHashSet<Integer>();
  for(int i=0;i<1728;i++){var r=s.rows.get(i);var at=s.tile.at(i);if(!at.equals(r.at))return Plan.no("ordered context row mismatch");var rev=s.revisions.get(new OwnerRawTileGate.Column(at.x()>>4,at.z()>>4));if(rev==null||r.stateRevision!=rev.state()||r.lightRevision!=rev.light())return Plan.no("source context revision changed");var src=source(r.canonical);var w=r.nativeContext;if(src==null||w==null||!w.known()||w.base().wire()!=src.wire||w.base().sky()<0||w.base().sky()>15||w.base().block()<0||w.base().block()>15||w.base().emission()!=0)return Plan.no("unknown/stale source state, light or native context "+r.canonical);
   int aux,flags=w.flags(),material=w.materialWire();boolean core=s.tile.core(i);
   if(src.air){if(r.physical!=Physical.AIR||!r.legacy.isEmpty()||material!=0||w.base().shape()!=1||flags!=0)return Plan.no("source air mismatch");aux=3;}
   else if(src.full){if(w.base().shape()!=2||!w.base().occludes()||(flags&FACE_MASK)!=FACE_MASK||(flags&SOLID_RENDER)==0||material!=0)return Plan.no("source full opaque shape mismatch");if(r.physical==Physical.NATIVE_FULL&&r.legacy.isEmpty())aux=2;else if(r.physical==Physical.CUSTOM_FULL&&r.primary!=null&&!r.legacy.isEmpty()){if(core&&!src.drawFull)return Plan.no("uncertified source full program");aux=core?1:2;}else return Plan.no("source full physical carrier mismatch");}
   else if(src.copycat){if(r.physical!=Physical.CUSTOM_COPYCAT||r.primary==null||r.legacy.isEmpty()||(material!=45903&&material!=48305)||w.base().shape()!=0||w.base().emission()!=0||!exactEntity(r)||(flags&(64|128|SOLID_RENDER))!=0||((flags>>8)&15)!=0)return Plan.no("unsupported source copycat material/BE/shape or carrier");aux=core?5:6;}
   else if(src.ordinaryPartial){if(r.physical!=Physical.NATIVE_PARTIAL||!r.legacy.isEmpty()||material!=0)return Plan.no("ordinary partial target physical mismatch");aux=7;}
   else return Plan.no("unsupported source model/shape");
   if(aux==1||aux==5)for(int id:r.legacy){if(id<=0||!hide.add(id))return Plan.no("duplicate legacy display ownership");}
   raw.add(new Cell(src.wire,w.base().sky(),w.base().block(),aux,material,flags));
  }
  if(hide.isEmpty())return Plan.no("no certified raw display in core");return new Plan(true,"",raw,hide,s.sourceSession,s.revisions);
 }
}
