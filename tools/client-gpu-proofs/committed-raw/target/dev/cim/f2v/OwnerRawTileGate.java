package dev.cim.f2v;
import com.google.gson.*;
import java.util.*;
import java.io.*;
import java.nio.file.*;
import java.security.*;

/** CPU-only opt-in gate. No owner world, packets, entities or live receipts modified.
 * New occupancy-aware raw ABI is required; tag49 aux semantics must not be reinterpreted. */
final class OwnerRawTileGate {
  static final int SIDE=12, CORE=8, HALO=2, N=SIDE*SIDE*SIDE;
  static final String REGISTRY_SHA="a1b1eddc6f9a308cd1581daec40f0d7a2b654c352a90c910b609767cd96131f5";
  static final String FULL="36794344fc510540e1135c3681ba3f8585618677f6f09f039df4fc6d7513298c";
  static final String[] FACES={"down","up","north","south","west","east"};
  record At(int x,int y,int z){}
  record Column(int cx,int cz){}
  record Tile(UUID world,int x,int y,int z) {
    Tile {Objects.requireNonNull(world);if(Math.floorMod(x,CORE)!=0||Math.floorMod(y,CORE)!=0||Math.floorMod(z,CORE)!=0)throw new IllegalArgumentException("non-grid tile");}
    At at(int i){return new At(x-HALO+i%SIDE,y-HALO+i/(SIDE*SIDE),z-HALO+i/SIDE%SIDE);}
    boolean core(int i){int x=i%SIDE,z=i/SIDE%SIDE,y=i/(SIDE*SIDE);return x>=HALO&&x<HALO+CORE&&y>=HALO&&y<HALO+CORE&&z>=HALO&&z<HALO+CORE;}
    Set<Column> columns(){var r=new LinkedHashSet<Column>();for(int x:new int[]{this.x-HALO,this.x+CORE+HALO-1})for(int z:new int[]{this.z-HALO,this.z+CORE+HALO-1})r.add(new Column(x>>4,z>>4));return Set.copyOf(r);}
  }
  enum Physical { ORDINARY_NATIVE_FULL_CUBE, INVISIBLE_CUSTOM_DISPLAY, AIR, UNSUPPORTED }
  record Certificate(int wire,String canonical,boolean air,boolean opaqueFull,boolean drawable, String shapeFingerprint) {}
  record Observed(At at,String canonical,int sky,int block,Physical physical,Set<Integer> oldDisplayIds,boolean sourceWorldShapeProven,long stateRevision,long lightRevision) {
    Observed {Objects.requireNonNull(at);Objects.requireNonNull(canonical);Objects.requireNonNull(physical);oldDisplayIds=Set.copyOf(oldDisplayIds);}
  }
  record Revision(long state,long light){}
  record Snapshot(Tile tile,String sourceSessionRegistrySha,Map<Column,Revision> revisions,List<Observed> rows) {
    Snapshot {revisions=Map.copyOf(revisions);rows=List.copyOf(rows);}
  }
  record Cell(int wire,int sky,int block,int aux){} // separate future tag: 1=draw full,2=opaque occupancy-only,3=known source air.
  record Plan(boolean eligible,String reason,List<Cell> raw,Set<Integer> hideOldDisplays,Map<Column,Revision> revisions) {
    static Plan no(String reason){return new Plan(false,reason,List.of(),Set.of(),Map.of());}
    Plan {raw=List.copyOf(raw);hideOldDisplays=Set.copyOf(hideOldDisplays);revisions=Map.copyOf(revisions);}
  }
  record Delivery(String packSha,boolean rawActive,long revision,Set<Integer> hiddenOldDisplays){Delivery {hiddenOldDisplays=Set.copyOf(hiddenOldDisplays);}}
  record Transition(String action,Set<Integer> hide,Set<Integer> show,boolean publishRaw,boolean retireRaw,String problem){}
  private final Map<String,Certificate> byCanonical;
  OwnerRawTileGate(Map<String,Certificate> certificates){byCanonical=Map.copyOf(certificates);}
  static String sha(Path p)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(p)));}
  static String normalized(String s){
    int i=s.indexOf('[');if(i<0)return s;if(!s.endsWith("]"))throw new IllegalArgumentException("invalid canonical state");var a=s.substring(i+1,s.length()-1).split(",");Arrays.sort(a);return s.substring(0,i+1)+String.join(",",a)+"]";
  }
  static OwnerRawTileGate load(Path registry,Path shapes,Path materials)throws Exception {
    if(!sha(registry).equals(REGISTRY_SHA))throw new IOException("source registry identity");
    var ids=JsonParser.parseString(Files.readString(registry)).getAsJsonObject().getAsJsonObject("byNativeId");
    if(ids.size()!=77600)throw new IOException("source registry count");
    var draw=new HashSet<Integer>();var mat=JsonParser.parseString(Files.readString(materials)).getAsJsonObject();
    if(!mat.get("sourceRegistrySha256").getAsString().equals(REGISTRY_SHA))throw new IOException("material registry binding");
    for(var r:mat.getAsJsonArray("rows"))draw.add(r.getAsJsonObject().get("wire").getAsInt());
    var out=new HashMap<String,Certificate>();int seen=0;
    try(var lines=Files.lines(shapes)){var it=lines.iterator();var header=JsonParser.parseString(it.next()).getAsJsonObject();
      if(!REGISTRY_SHA.equals(header.get("registrySha256").getAsString()))throw new IOException("shape registry binding");
      while(it.hasNext()){var j=JsonParser.parseString(it.next()).getAsJsonObject();if(!"state".equals(j.get("type").getAsString()))continue;
        int n=j.get("nativeId").getAsInt();String canonical=j.get("canonical").getAsString();if(!ids.get(Integer.toString(n)).getAsString().equals(canonical))throw new IOException("shape state identity "+n);seen++;
        boolean air=j.get("air").getAsBoolean();
        boolean full=!air&&!j.get("blockEntity").getAsBoolean()&&!j.get("hasFluid").getAsBoolean()&&!j.get("hasOffsetFunction").getAsBoolean()
          &&j.get("fullCollision").getAsBoolean()&&j.get("canOcclude").getAsBoolean()&&!j.get("useShapeForLightOcclusion").getAsBoolean()
          &&j.get("lightEmission").getAsInt()==0&&j.get("lightBlock").getAsInt()==15&&!j.get("propagatesSkylight").getAsBoolean()
          &&j.get("shadeBrightnessBits").getAsInt()==Float.floatToIntBits(.2f)&&FULL.equals(j.get("outline").getAsString())&&FULL.equals(j.get("collision").getAsString())&&FULL.equals(j.get("occlusion").getAsString());
        for(String f:FACES)full&=FULL.equals(j.get("occlusion_"+f).getAsString());
        if(draw.contains(n+1)&&!full)throw new IOException("drawable source shape refused "+canonical);
        if(air||full){var c=new Certificate(n+1,canonical,air,full,draw.contains(n+1),air?j.get("occlusion").getAsString():FULL);
          if(out.put(normalized(canonical),c)!=null)throw new IOException("ambiguous canonical state");}
      }
    }
    if(seen!=77600)throw new IOException("incomplete source shape rows "+seen);
    return new OwnerRawTileGate(out);
  }
  Plan prepare(Snapshot s,Map<Column,Revision> current){
    if(!REGISTRY_SHA.equals(s.sourceSessionRegistrySha))return Plan.no("source session registry not authenticated");
    if(s.rows.size()!=N||!s.revisions.keySet().equals(s.tile.columns())||!s.revisions.equals(current))return Plan.no("incomplete/stale 12^3 source snapshot revision");
    var raw=new ArrayList<Cell>(N);var hide=new LinkedHashSet<Integer>();
    for(int i=0;i<N;i++){var r=s.rows.get(i);var at=s.tile.at(i);if(!at.equals(r.at))return Plan.no("ordered raw cell coverage");
      var rev=s.revisions.get(new Column(at.x>>4,at.z>>4));if(rev==null||r.stateRevision!=rev.state||r.lightRevision!=rev.light||r.sky<0||r.sky>15||r.block<0||r.block>15)return Plan.no("unknown/stale source light");
      var c=byCanonical.get(normalized(r.canonical));if(c==null||!r.sourceWorldShapeProven)return Plan.no("uncertified live source state/shape "+r.canonical);
      if(c.air){if(r.physical!=Physical.AIR||!r.oldDisplayIds.isEmpty())return Plan.no("air carrier mismatch");raw.add(new Cell(c.wire,r.sky,r.block,3));continue;}
      if(!c.opaqueFull)return Plan.no("unsupported source shape");
      if(r.physical==Physical.ORDINARY_NATIVE_FULL_CUBE){if(!r.oldDisplayIds.isEmpty())return Plan.no("ordinary physical entity mismatch");raw.add(new Cell(c.wire,r.sky,r.block,2));continue;}
      if(r.physical!=Physical.INVISIBLE_CUSTOM_DISPLAY||r.oldDisplayIds.isEmpty())return Plan.no("unsupported/visible custom physical carrier");
      if(!s.tile.core(i)){raw.add(new Cell(c.wire,r.sky,r.block,2));continue;}
      if(!c.drawable)return Plan.no("source model not certified for this renderer");
      for(int id:r.oldDisplayIds)if(id<=0||!hide.add(id))return Plan.no("legacy display ownership/duplicate ID");
      raw.add(new Cell(c.wire,r.sky,r.block,1));
    }
    if(hide.isEmpty())return Plan.no("no custom cells in core");
    return new Plan(true,"",raw,hide,s.revisions);
  }
  static Transition transition(Delivery before,Plan next,String currentAcceptedPack,String expectedPack,boolean atomicRecipientBundle){
    if(!expectedPack.equals(currentAcceptedPack)||!atomicRecipientBundle||!next.eligible){
      if(!before.rawActive)return new Transition("LEGACY",Set.of(),Set.of(),false,false,!next.eligible?next.reason:"pack/bundle not ready");
      // Must not issue partial packet sequence. Actual native adapter must implement ordered atomic fallback.
      if(!atomicRecipientBundle)return new Transition("BLOCKED_ATOMIC_FALLBACK",Set.of(),Set.of(),false,false,"cannot safely retire active raw without atomic restore");
      return new Transition("RESTORE_LEGACY_ATOMIC",Set.of(),before.hiddenOldDisplays,false,true,!next.eligible?next.reason:"pack changed");
    }
    var hide=new LinkedHashSet<>(next.hideOldDisplays);hide.removeAll(before.hiddenOldDisplays);
    var show=new LinkedHashSet<>(before.hiddenOldDisplays);show.removeAll(next.hideOldDisplays);
    return new Transition(before.rawActive?"UPDATE_ATOMIC":"ACTIVATE_ATOMIC",Set.copyOf(hide),Set.copyOf(show),true,false,"");
  }
  Certificate certificate(String canonical){return byCanonical.get(normalized(canonical));}
  int sourceCandidates(){return byCanonical.size();}
}
