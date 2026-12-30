package dev.cim.f2v;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import java.io.IOException;
import java.util.*;

/** Opt-in main-thread original dynamic context lifecycle. An action receipt
 * remains provisional until the actual Paper placement/BE mutation committed
 * and its original marker/carrier/BE tag match on the committed cell.
 * The original native source still independently validates column completeness.
 */
final class NativeDynamicContextTrial {
    record Candidate(String state,String entity,boolean placed){}
    record Evidence(Candidate candidate,NativeDynamicActionReceipt.Observation observation){}
    record ColumnKey(UUID world,int cx,int cz){}
    record Identity(String state,String carrier,String entity){}
    private static final NativeDynamicContextLedger ledger=new NativeDynamicContextLedger(65536);
    private record Committed(NativeDynamicContextLedger.Marker marker,Map<NativeDynamicActionReceipt.Cell,String> neighborhood){}
    private static final Map<ColumnKey,Map<NativeDynamicActionReceipt.Cell,Committed>> committed=new HashMap<>();
    private static long generation;
    static boolean requested(){return Boolean.getBoolean("cim.nativeDynamicActionContextTrial")&&NativeLightWire.actionContextAvailable();}
    static NativeDynamicActionReceipt.Cell pos(Block b){return new NativeDynamicActionReceipt.Cell(b.getX(),b.getY(),b.getZ());}
    private static ColumnKey column(Block b){return new ColumnKey(b.getWorld().getUID(),b.getX()>>4,b.getZ()>>4);}
    private static String id(String state){int open=state.indexOf('[');return open<0?state:state.substring(0,open);}
    static Map<NativeDynamicActionReceipt.Cell,Evidence> parse(String reply,UUID world,UUID nonce,Map<NativeDynamicActionReceipt.Cell,Candidate> candidates)throws IOException{
        var expected=new HashMap<NativeDynamicActionReceipt.Cell,String>();
        for(var e:candidates.entrySet()){
            var c=e.getValue();if(c.state()==null||c.state().isBlank()||c.entity()==null||c.entity().isBlank())
                throw new IOException("missing actual source placement/BE candidate");
            expected.put(e.getKey(),c.state());
        }
        var result=new LinkedHashMap<NativeDynamicActionReceipt.Cell,Evidence>();
        for(var e:NativeDynamicActionReceipt.parse(reply,world,nonce,expected).entrySet())result.put(e.getKey(),new Evidence(candidates.get(e.getKey()),e.getValue()));
        return Map.copyOf(result);
    }
    static Identity current(Plugin plugin,Block b,String exactState){
        if(!b.getWorld().isChunkLoaded(b.getX()>>4,b.getZ()>>4))return null;
        var pdc=b.getChunk().getPersistentDataContainer();
        String suffix=b.getX()+"_"+b.getY()+"_"+b.getZ();
        String source=LiveBridge.placedState(plugin,b);
        if(!exactState.equals(source))return null;
        String id=id(source);
        String entity=pdc.get(new NamespacedKey(plugin,"be_"+suffix+"_"+id.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9._-]","_")),PersistentDataType.STRING);
        if(entity==null||entity.isBlank())return null;
        String display=pdc.get(Objects.requireNonNull(NamespacedKey.fromString("cim:disp_"+suffix)),PersistentDataType.STRING);
        // Keep exact full physical marker, not a guessed source state.
        String carrier=b.getBlockData().getAsString()+"|"+(display==null?"-":display);
        return new Identity(source,carrier,entity);
    }
    private static String neighborIdentity(Plugin plugin,World w,NativeDynamicActionReceipt.Cell p){
        if(p.y()<w.getMinHeight()||p.y()>=w.getMaxHeight()||!w.isChunkLoaded(p.x()>>4,p.z()>>4))return null;
        var b=w.getBlockAt(p.x(),p.y(),p.z());String state=LiveBridge.placedState(plugin,b);
        String display=b.getChunk().getPersistentDataContainer().get(Objects.requireNonNull(NamespacedKey.fromString("cim:disp_"+p.x()+"_"+p.y()+"_"+p.z())),PersistentDataType.STRING);
        String tag=null;
        if(state!=null){var identity=current(plugin,b,state);if(identity!=null)tag=identity.entity();}
        // Bind native neighbor BE data as well as native state and physical marker.
        return b.getBlockData().getAsString()+"|"+(state==null?"-":state)+"|"+(display==null?"-":display)+"|be="+(tag==null?"-":tag.length()+":"+tag);
    }
    static void invalidate(Block b){
        if(!requested()||!Bukkit.isPrimaryThread())return;
        var key=column(b);var p=pos(b);var cells=committed.get(key);
        if(cells==null||cells.remove(p)==null)return;
        ledger.invalidate(new NativeDynamicContextLedger.Cell(key.world,p));if(cells.isEmpty())committed.remove(key);
        NativeLightCoordinator.originalChanged(b);
    }
    static void acceptedAdoption(Plugin plugin,Block b,String id,String state,String entity,UUID nonce,String answer){
        if(!requested()||!Bukkit.isPrimaryThread()||state==null||entity==null||nonce==null||answer==null||!answer.contains("native-dynamic-context\t"))return;
        try{
            var at=pos(b);
            var parsed=parse(answer,b.getWorld().getUID(),nonce,Map.of(at,new Candidate(state,entity,true)));
            var evidence=parsed.get(at);if(evidence==null)return;
            var center=new org.bukkit.util.BlockVector(b.getX(),b.getY(),b.getZ());
            if(accepted(plugin,b,nonce,evidence,id,List.of(center,center)))plugin.getLogger().info("[cim-light] restored persisted original dynamic context at "+at);
        }catch(IOException|RuntimeException gap){plugin.getLogger().warning("[cim-light] persisted source context refused "+gap);}
    }
    static boolean accepted(Plugin plugin,Block b,UUID nonce,Evidence e,String carriedId,List<org.bukkit.util.BlockVector> centres){
        if(!requested()||!Bukkit.isPrimaryThread()||nonce==null||e==null)return false;
        invalidate(b);
        var p=pos(b);var key=column(b);var v=e.candidate;var live=current(plugin,b,v.state);
        if(live==null||!id(v.state).equals(carriedId)||!live.entity.equals(v.entity))return false;
        var neighborhood=new HashMap<NativeDynamicActionReceipt.Cell,String>();
        if(centres.size()!=2)return false;
        for(var c:centres)for(int dx=-1;dx<=1;dx++)for(int dy=-1;dy<=1;dy++)for(int dz=-1;dz<=1;dz++){
            var at=new NativeDynamicActionReceipt.Cell(c.getBlockX()+dx,c.getBlockY()+dy,c.getBlockZ()+dz);
            String exact=neighborIdentity(plugin,b.getWorld(),at);
            if(exact==null)return false;neighborhood.put(at,exact);
        }
        if(!neighborhood.containsKey(p))return false;
        var marker=new NativeDynamicContextLedger.Marker(live.state,live.carrier,live.entity,++generation);
        var cell=new NativeDynamicContextLedger.Cell(key.world,p);
        if(!ledger.expect(cell,nonce,marker)||!ledger.accept(cell,nonce,marker.generation(),e.observation))return false;
        committed.computeIfAbsent(key,k->new HashMap<>()).put(p,new Committed(marker,Map.copyOf(neighborhood)));
        NativeObservedMaterialVisual.apply(plugin,b,carriedId,e.observation.state(),e.observation.nativeEntityNbt());
        if(NativeDynamicVisualTrial.enabled()&&!NativeDynamicVisualTrial.apply(plugin,b,carriedId,e.observation))
            plugin.getLogger().warning("[cim-dynamic-visual] actual accepted source context has no exact private visual at "+p);
        NativeLightCoordinator.originalChanged(b);
        plugin.getLogger().info("[cim-light] original action context committed world="+key.world+" pos="+p+" emission="+e.observation.emission());
        return true;
    }
    private static final Set<String> nativeNotDynamic=new HashSet<>();
    /** Reconcile displaced/invalidated source-light receipts from the
     * actual current native entity and its current exact neighborhood.
     * Called WITHIN a source column capture; do not mark the light revision
     * dirty recursively, re-adopt an entity, or alter any gameplay state. */
    static void refresh(Plugin plugin,World w,int cx,int cz,Collection<Block> candidates){
        if(!requested()||!Boolean.getBoolean("cim.nativeRenderContext")||!Bukkit.isPrimaryThread())return;
        var k=new ColumnKey(w.getUID(),cx,cz);int budget=32;
        var entry=LiveBridge.entry();if(entry==null)return;
        for(Block b:candidates){
            if(budget<=0)break;
            String state=LiveBridge.placedState(plugin,b);if(state==null||nativeNotDynamic.contains(state))continue;
            var live=current(plugin,b,state);if(live==null)continue;var at=pos(b);
            var prior=committed.getOrDefault(k,Map.of()).get(at);
            var neighbors=new LinkedHashMap<NativeDynamicActionReceipt.Cell,String>();
            StringBuilder rows=new StringBuilder();boolean complete=true;
            for(int dx=-1;dx<=1;dx++)for(int dy=-1;dy<=1;dy++)for(int dz=-1;dz<=1;dz++){
                var n=new NativeDynamicActionReceipt.Cell(b.getX()+dx,b.getY()+dy,b.getZ()+dz);
                var identity=neighborIdentity(plugin,w,n);if(identity==null){complete=false;continue;}
                neighbors.put(n,identity);
                var cell=w.getBlockAt(n.x(),n.y(),n.z());String sent=LiveBridge.placedState(plugin,cell);
                if(sent==null){if(DisplayCarriers.idAt(cell)!=null){complete=false;continue;}sent=cell.getBlockData().getAsString();}
                rows.append("\nnb\t").append(n.x()).append('\t').append(n.y()).append('\t').append(n.z()).append('\t').append(sent);
                if(!n.equals(at)){
                    var nativeNeighbor=LiveBridge.placedState(plugin,cell);
                    if(nativeNeighbor!=null){
                        var keptNeighbor=current(plugin,cell,nativeNeighbor);
                        if(keptNeighbor!=null){
                            String tag=keptNeighbor.entity();
                            if(tag.length()>262144||tag.indexOf('\n')>=0||tag.indexOf('\r')>=0||tag.indexOf('\t')>=0){complete=false;continue;}
                            rows.append("\nnbbe\t").append(n.x()).append('\t').append(n.y()).append('\t').append(n.z()).append('\t').append(tag);
                        }
                    }
                }
            }
            if(!complete||neighbors.size()!=27)continue;
            if(prior!=null&&prior.marker.sourceState().equals(state)&&prior.marker.carrierIdentity().equals(live.carrier)&&prior.marker.entityIdentity().equals(live.entity)&&prior.neighborhood.equals(neighbors))continue;
            budget--;
            UUID nonce=UUID.randomUUID();
            String query="native-dynamic-refresh\t"+w.getUID()+"\t"+nonce+"\t"+at.x()+"\t"+at.y()+"\t"+at.z()+"\t"+state+"\nsource-world\t"+w.getUID()+"\nbe\t"+live.entity+rows;
            try{
                String reply=entry.apply(query);
                if(reply.equals("native-dynamic-none\t"+w.getUID()+"\t"+nonce+"\t"+state+"\n")){
                    if(nativeNotDynamic.size()<8192)nativeNotDynamic.add(state);continue;
                }
                var e=parse(reply,w.getUID(),nonce,Map.of(at,new Candidate(state,live.entity,true))).get(at);
                if(e==null)continue;
                var m=new NativeDynamicContextLedger.Marker(state,live.carrier,live.entity,++generation);
                var cell=new NativeDynamicContextLedger.Cell(w.getUID(),at);
                if(!ledger.expect(cell,nonce,m)||!ledger.accept(cell,nonce,m.generation(),e.observation))continue;
                committed.computeIfAbsent(k,x->new HashMap<>()).put(at,new Committed(m,Map.copyOf(neighbors)));
                NativeRenderQuery.changed(b);
                plugin.getLogger().info("[cim-light] refreshed original dynamic context at "+at);
            }catch(IOException|RuntimeException|LinkageError refused){/* fail closed; next actual mutation can retry */}
        }
    }
    /** Capture only receipts still matching the immutable authoritative
     * boundary marker. The source backend derives all required dynamic cells
     * from the complete native palette and rejects absent ones. */
    static List<NativeDynamicActionReceipt.Observation> capture(Plugin plugin,World w,int cx,int cz)throws IOException{
        if(!requested()||!Bukkit.isPrimaryThread())return List.of();
        var key=new ColumnKey(w.getUID(),cx,cz);var cells=committed.get(key);if(cells==null||cells.isEmpty())return List.of();
        var verified=new HashMap<NativeDynamicActionReceipt.Cell,NativeDynamicContextLedger.Marker>();
        var iter=cells.entrySet().iterator();
        while(iter.hasNext()){
            var entry=iter.next();var p=entry.getKey();var observation=entry.getValue();var m=observation.marker;
            var live=current(plugin,w.getBlockAt(p.x(),p.y(),p.z()),m.sourceState());
            boolean unchanged=live!=null&&live.carrier.equals(m.carrierIdentity())&&live.entity.equals(m.entityIdentity());
            if(unchanged)for(var neighbor:observation.neighborhood.entrySet()){
                if(!Objects.equals(neighbor.getValue(),neighborIdentity(plugin,w,neighbor.getKey()))){unchanged=false;break;}
            }
            if(!unchanged){
                // Native source classifies the exact required dynamic cell and refuses missing context.
                // Never keep a stale detached native load result after any supplied neighborhood state changed.
                iter.remove();ledger.invalidate(new NativeDynamicContextLedger.Cell(w.getUID(),p));continue;
            }
            verified.put(p,m);
        }
        if(cells.isEmpty())committed.remove(key);
        return ledger.snapshot(w.getUID(),cx,cz,verified);
    }
    static void forgetColumn(World w,int cx,int cz){
        var key=new ColumnKey(w.getUID(),cx,cz);committed.remove(key);ledger.forgetColumn(w.getUID(),cx,cz);NativeObservedMaterialVisual.forgetColumn(w,cx,cz);
    }
    static void clear(){for(var key:committed.keySet())ledger.forgetWorld(key.world);committed.clear();nativeNotDynamic.clear();NativeDynamicVisualTrial.clear();NativeObservedMaterialVisual.clear();}
}
