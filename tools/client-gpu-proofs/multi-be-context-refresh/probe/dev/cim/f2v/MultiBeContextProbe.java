package dev.cim.f2v;
import org.bukkit.*;
import org.bukkit.plugin.Plugin;
import java.util.*;
import java.util.Base64;
/** Private read-only source proof on an archived world from physical clicks.
 * Does not create, edit, or re-adopt any gameplay block. */
final class MultiBeContextProbe {
 static String run(Plugin plugin){
  if(Bukkit.getPort()!=25580||!Boolean.getBoolean("cim.rawRendererPrivateTrial")||!Boolean.getBoolean("cim.nativeRenderContext")||!Bukkit.isPrimaryThread())return "MultiBE refused";
  var w=Bukkit.getWorld("RawTrialWorld");if(w==null||!w.isChunkLoaded(0,0))return "MultiBE unavailable";
  var a=w.getBlockAt(3,100,2);var b=w.getBlockAt(3,101,3);
  String sa=LiveBridge.placedState(plugin,a),sb=LiveBridge.placedState(plugin,b);
  if(!"create:copycat_panel".equals(DisplayCarriers.idAt(a))||!"create:copycat_panel".equals(DisplayCarriers.idAt(b))||sa==null||sb==null)return "MultiBE actual persisted panels unavailable";
  var ai=NativeDynamicContextTrial.current(plugin,a,sa);var bi=NativeDynamicContextTrial.current(plugin,b,sb);
  if(ai==null||bi==null||!ai.entity().contains("create:andesite_casing")||!bi.entity().contains("create:andesite_casing"))return "MultiBE real persisted materials unavailable";
  try{
   // Explicitly evict the cache only; the two real persisted blocks and source entity tags are not edited.
   NativeDynamicContextTrial.invalidate(a);NativeDynamicContextTrial.invalidate(b);
   var wantedBefore=Set.of(NativeDynamicContextTrial.pos(a),NativeDynamicContextTrial.pos(b));
   long cached=NativeDynamicContextTrial.capture(plugin,w,0,0).stream().filter(r->wantedBefore.contains(r.cell())).count();
   if(cached!=0)return "MultiBE eviction refused "+cached;
   var negative=negativeControls(plugin,w,a,ai.entity(),sa);
   if(negative!=3)return "MultiBE negative controls failed "+negative+"/3";
   NativeDynamicContextTrial.refresh(plugin,w,0,0,List.of(a,b));
   var records=NativeDynamicContextTrial.capture(plugin,w,0,0);
   var wanted=Set.of(NativeDynamicContextTrial.pos(a),NativeDynamicContextTrial.pos(b));
   var rows=new ArrayList<String>();var seen=new HashSet<NativeDynamicActionReceipt.Cell>();
   for(var r:records){if(!wanted.contains(r.cell()))continue;seen.add(r.cell());rows.add(r.cell()+":"+r.state()+":emission="+r.emission()+":nativeBE="+Base64.getEncoder().encodeToString(r.nativeEntityNbt())+":aux="+(r.nativeCellAuxNbt()==null?"-":Base64.getEncoder().encodeToString(r.nativeCellAuxNbt())));}
   Collections.sort(rows);
   return "MultiBE verified="+seen.size()+"/2 cleared=0 negative=3/3 shells="+CarrierCollision.proxyCount(a)+","+CarrierCollision.proxyCount(b)+" exactNativeRows="+String.join(";",rows);
  }catch(Exception e){return "MultiBE gap "+e.getClass().getName()+":"+e.getMessage();}
 }
 static int negativeControls(Plugin plugin,World w,org.bukkit.block.Block center,String centerTag,String state){
  var fn=LiveBridge.entry();if(fn==null)return 0;
  UUID nonce=UUID.randomUUID();var head="native-dynamic-refresh\t"+w.getUID()+"\t"+nonce+"\t"+center.getX()+"\t"+center.getY()+"\t"+center.getZ()+"\t"+state+"\nsource-world\t"+w.getUID()+"\nbe\t"+centerTag;
  var rows=new StringBuilder();var entities=new ArrayList<String>();
  for(int dx=-1;dx<=1;dx++)for(int dy=-1;dy<=1;dy++)for(int dz=-1;dz<=1;dz++){
   var b=center.getRelative(dx,dy,dz);String nativeState=LiveBridge.placedState(plugin,b);
   String sent=nativeState==null?b.getBlockData().getAsString():nativeState;
   rows.append("\nnb\t").append(b.getX()).append('\t').append(b.getY()).append('\t').append(b.getZ()).append('\t').append(sent);
   if((dx!=0||dy!=0||dz!=0)&&nativeState!=null){
    var kept=NativeDynamicContextTrial.current(plugin,b,nativeState);
    if(kept!=null)entities.add("\nnbbe\t"+b.getX()+"\t"+b.getY()+"\t"+b.getZ()+"\t"+kept.entity());
   }
  }
  if(entities.size()!=1)return 0;String neighbor=entities.getFirst();
  String normal=head+rows+neighbor;
  String missing=fn.apply(head+rows);
  String stale=fn.apply(head+rows+neighbor.replace("create:andesite_casing","minecraft:stone"));
  String duplicate=fn.apply(normal+neighbor);
  int passed=0;
  if(missing.equals("gap\tmissing authoritative neighbor entity\n"))passed++;
  if(stale.equals("gap\tstale original entity data\n"))passed++;
  if(duplicate.equals("gap\tforeign or duplicate neighbor BE\n"))passed++;
  if(passed!=3)plugin.getLogger().warning("[cim-multibe-proof] negative receipts missing="+missing.strip()+" stale="+stale.strip()+" duplicate="+duplicate.strip());
  return passed;
 }
}
