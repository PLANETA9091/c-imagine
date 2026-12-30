package dev.cim.f2v;
import java.nio.file.*;import java.util.*;
import net.minecraft.world.level.material.MapColor;
/** Immutable source registry/program transport preparation; no visibility, map allocation or Bukkit access. */
final class OwnerRawPagePlanner{
 static final String REGISTRY=OwnerRawTileGate.REGISTRY_SHA;
 static final String STOCK_MAP_RGB_SHA="99c6712942a2734f3640ec937751543272bb48f3f0486e5a8ccf9daa1d5ae652";
 private static final Set<Integer> CERTIFIED_AUX=Set.of(1,2,3,5,6,7);
 static final String SOURCE_GEOMETRY="fa6250ef2619e0b3f805eeb03d62ac1e4de43a78efa721f5c5be46ac9554d4ee";
 private final CopycatContextPageEncoder encoder;
 private final int[] nativeColors;
 byte visibilityNative(boolean active){return (byte)nativeColors[active?1:0];}
 byte[] stagedNative(TilePage page){byte[] b=page.nativePacked();b[VISIBILITY_SYMBOL]=visibilityNative(false);return b;}
 OwnerRawPagePlanner(Path here,Path census)throws Exception{
  var e=new VariableProgramPageEncoder(here,census);if(!HexFormat.of().formatHex(e.registry).equals(REGISTRY))throw new SecurityException("wrong source registry");if(!HexFormat.of().formatHex(e.sourceFingerprint).equals(SOURCE_GEOMETRY))throw new SecurityException("wrong source geometry fingerprint");
  var sorted=new TreeMap<Integer,Integer>();for(int i=0;i<256;i++){int c=MapColor.getColorFromPackedId(i);if((c>>>24)==255)sorted.putIfAbsent(c&0xffffff,i);}
  nativeColors=sorted.values().stream().mapToInt(Integer::intValue).limit(192).toArray();if(nativeColors.length!=192)throw new IllegalStateException("source palette domain");var rgb=java.nio.ByteBuffer.allocate(192*4);sorted.keySet().stream().limit(192).forEach(rgb::putInt);if(!HexFormat.of().formatHex(VariableProgramPageEncoder.sha(rgb.array())).equals(STOCK_MAP_RGB_SHA))throw new SecurityException("native stock MapColor palette fingerprint mismatch");encoder=new CopycatContextPageEncoder(e);
 }
 static final int VISIBILITY_SYMBOL=143;
 record TilePage(OwnerRawTileGate.Tile tile,UUID sourceSession,Map<OwnerRawTileGate.Column,OwnerRawTileGate.Revision> revisions,Map<Integer,UUID> legacy,CopycatContextPageEncoder.Page page,byte[] nativePacked,long epoch){
  TilePage{revisions=Map.copyOf(revisions);legacy=Map.copyOf(legacy);nativePacked=nativePacked.clone();}
  @Override public byte[] nativePacked(){return nativePacked.clone();}
 }
 record Result(TilePage page,String fallbackReason){boolean eligible(){return page!=null;}static Result no(String reason){return new Result(null,reason);}}
 Result prepare(OwnerRawTileGate.Tile tile,OwnerRawPaperContextSnapshot.Prepared prepared,TilePage previous,long epoch){
  if(prepared==null||!prepared.gate().eligible())return Result.no(prepared==null?"missing exact prepared source field":prepared.gate().reason());
  var plan=prepared.gate();if(!Objects.equals(plan.sourceSession(),prepared.sourceSession())||!plan.revisions().keySet().equals(tile.columns())||plan.raw().size()!=1728||epoch<1||epoch>=192L*192*192*192)return Result.no("source identity/revision/epoch mismatch");
  if(previous!=null&&(!previous.tile().equals(tile)||!previous.sourceSession().equals(plan.sourceSession())||epoch<previous.epoch()))return Result.no("previous page identity mismatch");
  if(previous!=null)for(var e:previous.revisions().entrySet()){var r=plan.revisions().get(e.getKey());if(r==null||r.state()<e.getValue().state()||r.light()<e.getValue().light())return Result.no("older source field revision");}
  var ids=new LinkedHashMap<Integer,UUID>();for(int id:plan.hideOldDisplays()){UUID uuid=prepared.actualLegacyIds().get(id);if(uuid==null||ids.put(id,uuid)!=null)return Result.no("missing exact legacy incarnation");}
  if(ids.isEmpty())return Result.no("no original legacy display to replace");
  try{
   var raw=new ArrayList<CopycatContextPageEncoder.Context>(1728);for(var r:plan.raw()){
    if(r.wire()<=0||r.sky()<0||r.sky()>15||r.block()<0||r.block()>15||(r.shapeFlags()&8192)!=0||!CERTIFIED_AUX.contains(r.aux()))return Result.no("unqualified raw row");
    raw.add(new CopycatContextPageEncoder.Context(new VariableProgramPageEncoder.Cell(r.wire(),r.sky(),r.block(),r.aux()),r.materialWire(),r.shapeFlags()));
   }
   // No crack publication yet. Empty reserved event lane; stable epoch is independent of ordinary revisions.
   var page=encoder.pack(raw,new int[]{tile.x(),tile.y(),tile.z()},epoch,previous==null?null:previous.page(),256);
   byte[] nativePacked=new byte[16384];for(int i=0;i<nativePacked.length;i++)nativePacked[i]=(byte)nativeColors[page.symbols()[i]&255];
   return new Result(new TilePage(tile,plan.sourceSession(),plan.revisions(),ids,page,nativePacked,epoch),"");
  }catch(RuntimeException ex){return Result.no("exact local source budget or material program: "+ex.getMessage());}
 }

 /** Called only by verified complete committed-batch planner. Exact witness revisions remain
  * last full source witness; independent committed state generation lives in FastTilePage. */
 Result encodeCertifiedFast(TilePage previous,List<OwnerRawContextGate.Cell> raw,Map<Integer,UUID> legacy,long epoch){
  if(previous==null||raw.size()!=1728||epoch<previous.epoch()||epoch>=192L*192*192*192)return Result.no("fast page bounds");
  try{
   var cells=new ArrayList<CopycatContextPageEncoder.Context>(1728);for(var r:raw){
    if(r.wire()<=0||r.sky()<0||r.sky()>15||r.block()<0||r.block()>15||(r.shapeFlags()&8192)!=0||!CERTIFIED_AUX.contains(r.aux()))return Result.no("unqualified fast context");
    cells.add(new CopycatContextPageEncoder.Context(new VariableProgramPageEncoder.Cell(r.wire(),r.sky(),r.block(),r.aux()),r.materialWire(),r.shapeFlags()));
   }
   var tile=previous.tile();var prior=previous.page();CopycatContextPageEncoder.Page page=null;byte[] packed=null;
   // Resident fast path: old program/texture dictionary already contains every new exact fact.
   // Change raw local index symbols only; do not rebuild geometry, materials, texture page or epoch.
   if(epoch==previous.epoch()){
    var index=new HashMap<CopycatContextPageEncoder.Context,Integer>();for(int i=0;i<prior.dictionary().size();i++)index.put(prior.dictionary().get(i),i);
    boolean resident=true;int[] wanted=new int[1728];for(int i=0;i<1728;i++){var cell=cells.get(i);var id=index.get(cell);
      if(id==null||cell.cell().aux()==1&&!prior.full().contains(cell.cell().state())||cell.cell().aux()==5&&!prior.full().contains(45903)){resident=false;break;}wanted[i]=id;
    }
    if(resident){
     byte[] symbols=prior.symbols().clone();packed=previous.nativePacked();for(int i=0;i<1728;i++){int at=144+2*i;
      if(VariableProgramPageEncoder.u(symbols,at,2)!=wanted[i]){VariableProgramPageEncoder.w(symbols,at,wanted[i],2);packed[at]=(byte)nativeColors[symbols[at]&255];packed[at+1]=(byte)nativeColors[symbols[at+1]&255];}
     }
     page=new CopycatContextPageEncoder.Page(symbols,prior.dictionary(),prior.full(),prior.partial());
    }
   }
   // Source-supported new local state/light/material record: local immutable source table only,
   // no original visual query, no GPU/server mesh. Capacity failure refuses this batch.
   if(page==null){page=encoder.pack(cells,new int[]{tile.x(),tile.y(),tile.z()},epoch,prior,256);packed=new byte[16384];for(int i=0;i<packed.length;i++)packed[i]=(byte)nativeColors[page.symbols()[i]&255];}
   return new Result(new TilePage(tile,previous.sourceSession(),previous.revisions(),legacy,page,packed,epoch),"");
  }catch(RuntimeException ex){return Result.no("fast exact source budget/material program: "+ex.getMessage());}
 }
}
