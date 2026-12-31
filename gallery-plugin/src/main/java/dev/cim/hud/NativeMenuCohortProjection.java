package dev.cim.hud;

import com.google.gson.*;
import java.util.*;
import java.security.*;
import java.nio.charset.StandardCharsets;

/** Private source menu commit consumer. The local trusted source actor adapter
 * authenticates the source channel and same stock viewer; shared world poll
 * never contains raw inventory. Prepare against an actually authenticated
 * complete native world tick, commit only after target world/page transaction.
 * Missing private watermarks wait/refuse, never silently reuse stale source. */
public final class NativeMenuCohortProjection {
 public record Scope(UUID worldUUID,String sourceLifetime,String registrySHA256,String resourceGenerationSHA256,String menuRegistrySHA256) {
  public Scope {
   Objects.requireNonNull(worldUUID);if(sourceLifetime==null||sourceLifetime.isBlank()||sourceLifetime.length()>128||!shaValid(registrySHA256)||!shaValid(resourceGenerationSHA256)||!shaValid(menuRegistrySHA256))throw new IllegalArgumentException("Unproved exact source menu scope");
  }
  void check(JsonObject j){if(!worldUUID.toString().equals(j.get("worldUUID").getAsString())||!sourceLifetime.equals(j.get("sourceLifetime").getAsString())||!registrySHA256.equals(j.get("registrySHA256").getAsString())||!resourceGenerationSHA256.equals(j.get("resourceGenerationSHA256").getAsString()))throw new IllegalArgumentException("Foreign original source scope");}
 }
 public record Snapshot(NativeStockMenuProjection.SourceLease lease,JsonObject nativeMenu) {
  public Snapshot { nativeMenu=nativeMenu.deepCopy(); }
  @Override public JsonObject nativeMenu(){return nativeMenu.deepCopy();}
 }
 public record Plan(long sequence,long sourceServerTick,long sharedWorldThrough,Snapshot snapshot,boolean changed) {}
 private final Scope scope;
 private final UUID viewer,channel;
 private long cursor,appliedTick=-1,appliedWorldThrough;
 private Snapshot current;
 private Plan pending;
 private boolean invalid;
 public NativeMenuCohortProjection(Scope authenticatedSource,UUID authenticatedViewer,UUID authenticatedPrivateSourceChannel){
  scope=Objects.requireNonNull(authenticatedSource);viewer=Objects.requireNonNull(authenticatedViewer);channel=Objects.requireNonNull(authenticatedPrivateSourceChannel);
 }
 private void identify(JsonObject row){scope.check(row);if(!viewer.toString().equals(row.get("viewer").getAsString())||!channel.toString().equals(row.get("channel").getAsString()))throw new IllegalArgumentException("Foreign source actor/private channel");}
 /** Must be supplied by target's verified NativeBehaviorIngress at its
  * actual offered world cohort (not by target remote player or menu packet).
  * null return means no private observation yet for that exact original tick.
  * Poll must be complete up to highWater; cap16 private source queue. */
 public Plan prepare(UUID authenticatedViewer,JsonObject rawPrivatePoll,long actualOfferedSourceServerTick,long actualOfferedWorldThrough){
  if(!viewer.equals(authenticatedViewer)||invalid||pending!=null||actualOfferedSourceServerTick<=appliedTick||actualOfferedWorldThrough<=appliedWorldThrough)throw new IllegalStateException("Private menu transaction not ready");
  try{
   if(rawPrivatePoll==null||rawPrivatePoll.toString().getBytes(StandardCharsets.UTF_8).length>3*1024*1024)throw new IllegalArgumentException("Private source extent");
   identify(rawPrivatePoll);if(!"cim.private-native-menu-delta.v1".equals(rawPrivatePoll.get("schema").getAsString())||rawPrivatePoll.get("after").getAsLong()!=cursor)throw new IllegalArgumentException("Private menu cursor");
   long high=rawPrivatePoll.get("highWater").getAsLong(),watermark=rawPrivatePoll.get("throughNativeCommitTick").getAsLong();var rows=rawPrivatePoll.getAsJsonArray("menus");
   if(high<cursor||high-cursor>16||rows.size()!=high-cursor||watermark<appliedTick)throw new IllegalArgumentException("Incomplete/gapped private source snapshot");
   Snapshot candidate=current;long consumed=cursor,priorTick=appliedTick,n=cursor;
   for(var e:rows){var row=e.getAsJsonObject();identify(row);
    long seq=row.get("privateSequence").getAsLong(),tick=row.get("sourceServerTick").getAsLong();
    if(!"cim.private-native-menu-cohort.v1".equals(row.get("schema").getAsString())||seq!=++n||tick<=priorTick||tick>watermark)throw new IllegalArgumentException("Invalid private native menu ordering");priorTick=tick;
    var candidateRow=decodeSnapshot(row.getAsJsonObject("nativeMenu"));
    if(tick<=actualOfferedSourceServerTick){candidate=candidateRow;consumed=seq;}
   }
   if(watermark<actualOfferedSourceServerTick)return null;
   if(candidate==null)throw new IllegalArgumentException("Source actor has no original menu snapshot at this commit");
   pending=new Plan(consumed,actualOfferedSourceServerTick,actualOfferedWorldThrough,candidate,consumed!=cursor);return pending;
  }catch(RuntimeException refused){invalid=true;pending=null;current=null;throw refused;}
 }
 private Snapshot decodeSnapshot(JsonObject input){
  var j=input.deepCopy();String reported=j.remove("contentSHA256").getAsString();
  if(!"cim.native-source-menu-state.v1".equals(j.get("schema").getAsString())||!viewer.toString().equals(j.get("actor").getAsString())||!scope.menuRegistrySHA256().equals(j.get("sourceMenuRegistrySHA256").getAsString())||!digest(j).equals(reported))throw new IllegalArgumentException("Original source menu digest/actor/registry mismatch");
  String key=j.get("isNativePlayerInventory").getAsBoolean()?"@source-player-inventory":j.get("registeredMenuKey").getAsString();
  var slots=j.getAsJsonArray("slots");if(slots.size()>4096)throw new IllegalArgumentException("Original native menu slot extent");
  for(int n=0;n<slots.size();n++){var row=slots.get(n).getAsJsonObject();if(row.get("slot").getAsInt()!=n||!row.has("stack"))throw new IllegalArgumentException("Invalid native slot authority");}
  if(!j.has("carried")||!j.has("nativeQuickcraft")||!j.has("nativeDataSlots"))throw new IllegalArgumentException("Incomplete native menu state");
  var lease=new NativeStockMenuProjection.SourceLease(viewer,j.get("dimension").getAsString(),j.get("sourceMenuEpoch").getAsLong(),j.get("nativeContainerId").getAsInt(),j.get("nativeStateRevision").getAsInt(),key,reported);return new Snapshot(lease,input);
 }
 /** Call only after verified actual world and viewer-private page application. */
 public long commit(Plan exactPlan,long actuallyAppliedWorldThrough){
  if(invalid||pending==null||pending!=exactPlan||actuallyAppliedWorldThrough!=pending.sharedWorldThrough())throw new IllegalStateException("No matching complete native world/menu application");
  current=pending.snapshot();cursor=pending.sequence();appliedTick=pending.sourceServerTick();appliedWorldThrough=pending.sharedWorldThrough();pending=null;return cursor;
 }
 public void abort(Plan exactPlan){if(pending!=exactPlan)throw new IllegalStateException("Wrong private plan");pending=null;}
 public Snapshot authoritativeInputSnapshot(UUID caller){
  if(!viewer.equals(caller)||invalid||pending!=null||current==null)throw new IllegalStateException("Source menu action lacks committed private lease");
  return current;
 }
 public long cursor(){return cursor;}
 public long appliedSourceServerTick(){return appliedTick;}
 public Scope scope(){return scope;}
 public UUID viewer(){return viewer;}
 public UUID channel(){return channel;}
 public void close(){invalid=true;pending=null;current=null;}
 static boolean shaValid(String x){return x!=null&&x.matches("[0-9a-f]{64}");}
 static String digest(JsonElement x){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(canonical(x).getBytes(StandardCharsets.UTF_8)));}catch(Exception e){throw new IllegalStateException(e);}}
 static String canonical(JsonElement x){
  if(x.isJsonObject()){var o=x.getAsJsonObject();var a=new StringJoiner(",","{","}");for(String k:new TreeSet<>(o.keySet()))a.add(new JsonPrimitive(k).toString()+":"+canonical(o.get(k)));return a.toString();}
  if(x.isJsonArray()){var a=new StringJoiner(",","[","]");for(var e:x.getAsJsonArray())a.add(canonical(e));return a.toString();}return x.toString();
 }
}
