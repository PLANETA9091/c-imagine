package dev.cim.f2v;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.*;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.BoundingBox;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Supplier;

/** Actual Paper source adapter candidate, deliberately no activation or packets.
 * Captures owner state through existing exact original marker mapping, samples
 * the actual original native light worker, then revalidates current world
 * and display identities on main thread. Source registry / shape attestation
 * and recipient atomic native packet transport are separate mandatory gates. */
final class OwnerRawPaperSnapshot {
  private static final NamespacedKey DISPLAY_AT=new NamespacedKey("cim","display_at"),DISPLAY_ID=new NamespacedKey("cim","display_id");
  record LegacyDisplay(int nativeId,UUID uuid,String modId,String blockPosition) {}
  record Captured(List<NativeLightSnapshots.RawCellState> rows,Map<OwnerRawTileGate.At,List<LegacyDisplay>> legacy,
                  Map<OwnerRawTileGate.At,OwnerRawTileGate.Physical> physical) {
    Captured {rows=List.copyOf(rows);legacy=Map.copyOf(legacy);physical=Map.copyOf(physical);}
  }
  record Prepared(OwnerRawTileGate.Plan gate,Map<Integer,UUID> actualLegacyIds,UUID sourceSession) {
    Prepared {actualLegacyIds=Map.copyOf(actualLegacyIds);}
  }
  private OwnerRawPaperSnapshot(){}
  static CompletableFuture<Prepared> prepare(Plugin plugin,World world,OwnerRawTileGate.Tile tile,
            UUID expectedSourceSession,
            Supplier<Map<String,String>> carrierKeys,OwnerRawTileGate gate){
    if(!Bukkit.isPrimaryThread()||!Boolean.getBoolean("cim.rawVoxelOwnerTrial")||!world.getUID().equals(tile.world()))
      return CompletableFuture.failedFuture(new IOException("raw owner trial not active/main world mismatch"));
    int ox=tile.x()-2,oy=tile.y()-2,oz=tile.z()-2;
    var current=NativeLightCoordinator.rawCurrentRevisions(world,ox,oz);
    if(current==null)return CompletableFuture.failedFuture(new IOException("raw current native light revisions unavailable"));
    Captured before;
    try{before=capture(plugin,world,tile,carrierKeys.get());}catch(Exception e){return CompletableFuture.failedFuture(e);}
    // Exact arbitrary cells from the real cached original native lighting field, on its own single worker.
    return NativeLightCoordinator.requestExactRawTileSamples(world,ox,oy,oz,current).thenApply(receipt->{
      if(!Bukkit.isPrimaryThread())throw new CompletionException(new IOException("raw sample receipt not main thread"));
      try{
        var registry=receipt.attestation();
        if(registry==null||!registry.exact()||(expectedSourceSession!=null&&!expectedSourceSession.equals(registry.sourceSession()))||!current.equals(receipt.revisions())||!current.equals(NativeLightCoordinator.rawCurrentRevisions(world,ox,oz)))
          throw new IOException("source session/world revision changed");
        // Defend against a missed mutation hook: re-read exact raw source states and actual entity UUIDs before publication.
        Captured after=capture(plugin,world,tile,carrierKeys.get());
        if(!before.equals(after))throw new IOException("raw source state/display changed while sampling");
        var revisions=new LinkedHashMap<OwnerRawTileGate.Column,OwnerRawTileGate.Revision>();
        for(var e:current.entrySet())revisions.put(new OwnerRawTileGate.Column(e.getKey().x(),e.getKey().z()),new OwnerRawTileGate.Revision(e.getValue(),e.getValue()));
        var rows=new ArrayList<OwnerRawTileGate.Observed>(1728);var actualIds=new LinkedHashMap<Integer,UUID>();
        for(var row:after.rows()){
          var at=new OwnerRawTileGate.At(row.x(),row.y(),row.z());var light=receipt.samples().get(new NativeLightWire.SamplePos(at.x(),at.y(),at.z()));
          var rev=revisions.get(new OwnerRawTileGate.Column(at.x()>>4,at.z()>>4));
          if(light==null||rev==null)throw new IOException("missing actual raw source light sample");
          var ids=new LinkedHashSet<Integer>();for(var e:after.legacy().getOrDefault(at,List.of())){
            var prior=actualIds.put(e.nativeId(),e.uuid());if(prior!=null&&!prior.equals(e.uuid()))throw new IOException("display entity ID reused");
            ids.add(e.nativeId());
          }
          var cert=gate.certificate(row.canonical());
          if(cert==null||cert.wire()!=light.wire())throw new IOException("actual native source state differs from authoritative Paper mapping");
          boolean worldProof=cert.air()?light.shape()==1&& !light.occludes()&&light.emission()==0:cert.opaqueFull()&&light.shape()==2&&light.occludes()&&light.emission()==0;
          rows.add(new OwnerRawTileGate.Observed(at,row.canonical(),light.sky(),light.block(),after.physical().get(at),ids,worldProof,rev.state(),rev.light()));
        }
        var snapshot=new OwnerRawTileGate.Snapshot(tile,registry.registrySha(),revisions,rows);
        return new Prepared(gate.prepare(snapshot,revisions),actualIds,registry.sourceSession());
      }catch(Exception e){throw new CompletionException(e);}
    });
  }
  private static boolean targetFullCollision(Block b){
    List<BoundingBox> boxes=List.copyOf(b.getCollisionShape().getBoundingBoxes());if(boxes.size()!=1)return false;
    var q=boxes.getFirst();return exactBox(q,0,0,0)||exactBox(q,b.getX(),b.getY(),b.getZ());
  }
  private static boolean exactBox(BoundingBox b,double x,double y,double z){
    return b.getMinX()==x&&b.getMinY()==y&&b.getMinZ()==z&&b.getMaxX()==x+1&&b.getMaxY()==y+1&&b.getMaxZ()==z+1;
  }
  static Captured capture(Plugin plugin,World world,OwnerRawTileGate.Tile tile,Map<String,String> carriers)throws IOException{
    int ox=tile.x()-2,oy=tile.y()-2,oz=tile.z()-2;
    var rows=NativeLightSnapshots.captureRawRegion(plugin,world,ox,oy,oz,carriers);
    // Inspect only already-loaded entity chunks; no entity loads or global world scans.
    var display=new LinkedHashMap<OwnerRawTileGate.At,List<LegacyDisplay>>();
    for(var col:tile.columns()){
      if(!world.isChunkLoaded(col.cx(),col.cz()))throw new IOException("raw chunk unloaded");
      Chunk chunk=world.getChunkAt(col.cx(),col.cz());if(!chunk.isEntitiesLoaded())throw new IOException("raw entity chunk unavailable");
      for(Entity e:chunk.getEntities()){
        if(!(e instanceof ItemDisplay d)||!d.isValid())continue;
        String where=d.getPersistentDataContainer().get(DISPLAY_AT,PersistentDataType.STRING),id=d.getPersistentDataContainer().get(DISPLAY_ID,PersistentDataType.STRING);
        if(where==null||id==null)continue;String[] xyz=where.split(",");if(xyz.length!=3)throw new IOException("malformed owned display position");
        int x,y,z;try{x=Integer.parseInt(xyz[0]);y=Integer.parseInt(xyz[1]);z=Integer.parseInt(xyz[2]);}catch(NumberFormatException malformed){throw new IOException("malformed display position",malformed);}
        if(x<ox||x>=ox+12||y<oy||y>=oy+12||z<oz||z>=oz+12)continue;
        var at=new OwnerRawTileGate.At(x,y,z);display.computeIfAbsent(at,k->new ArrayList<>()).add(new LegacyDisplay(d.getEntityId(),d.getUniqueId(),id,where));
      }
    }
    var phys=new LinkedHashMap<OwnerRawTileGate.At,OwnerRawTileGate.Physical>();
    var frozenDisplay=new LinkedHashMap<OwnerRawTileGate.At,List<LegacyDisplay>>();
    for(var row:rows){
      var at=new OwnerRawTileGate.At(row.x(),row.y(),row.z());Block b=world.getBlockAt(at.x(),at.y(),at.z());
      if(!b.getBlockData().getAsString().equals(row.physicalState()))throw new IOException("live physical block changed during capture");
      var ids=new ArrayList<>(display.getOrDefault(at,List.of()));ids.sort(Comparator.comparing(LegacyDisplay::uuid));frozenDisplay.put(at,List.copyOf(ids));
      OwnerRawTileGate.Physical value=OwnerRawTileGate.Physical.UNSUPPORTED;
      if(b.getType().isAir()&&row.storedState()==null&&row.displayId()==null&&ids.isEmpty())value=OwnerRawTileGate.Physical.AIR;
      else if(row.displayId()!=null&&row.doorState()==null&&row.storedState()!=null&&b.getType()==Material.BARRIER&&targetFullCollision(b)
        &&row.displayId().equals(DisplayCarriers.idAt(b))&&!ids.isEmpty()&&ids.stream().allMatch(e->e.modId().equals(row.displayId()))){
        // Authoritative primary PDC UUID must be among the exact live legacy display set.
        var marker=b.getChunk().getPersistentDataContainer().get(new NamespacedKey("cim","disp_"+at.x()+"_"+at.y()+"_"+at.z()),PersistentDataType.STRING);
        if(marker!=null){int bar=marker.indexOf('|');if(bar>=0){
          try{UUID primary=UUID.fromString(marker.substring(bar+1));if(ids.stream().anyMatch(e->e.uuid().equals(primary)))value=OwnerRawTileGate.Physical.INVISIBLE_CUSTOM_DISPLAY;}
          catch(IllegalArgumentException malformed){throw new IOException("malformed primary display identity",malformed);}
        }}
      }else if(row.storedState()==null&&row.displayId()==null&&row.doorState()==null&&ids.isEmpty()&&
         OwnerRawTileGate.normalized(row.canonical()).equals(OwnerRawTileGate.normalized(row.physicalState()))&&b.getType().isOccluding()&&targetFullCollision(b))
        value=OwnerRawTileGate.Physical.ORDINARY_NATIVE_FULL_CUBE;
      phys.put(at,value);
    }
    return new Captured(rows,frozenDisplay,phys);
  }
}
