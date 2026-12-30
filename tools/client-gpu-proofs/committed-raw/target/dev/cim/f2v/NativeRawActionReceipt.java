package dev.cim.f2v;
import java.io.IOException;import java.nio.charset.StandardCharsets;import java.security.MessageDigest;import java.util.*;
/** Exact authenticated in-process source action reply, not a render-query
 * response. Only the real accepted target commit adapter may bind a receipt.
 * It must snapshot prior facts and obtain actual current PDC/carrier facts. */
final class NativeRawActionReceipt{
 static final String HEADER="native-raw-action\t",ROW="native-raw-action-row\t";
 record Raw(int wire,String state,int material,int flags,int emission,String entitySha,String opticsSha){
  Raw {if(wire<=0||wire>77600||state.isBlank()||state.length()>4096||material<0||material>77600||flags<0||flags>32767||(flags&8192)!=0||emission!=0||!CommittedRawDelta.sha(opticsSha)||!(entitySha.equals("-")||CommittedRawDelta.sha(entitySha)))throw new IllegalArgumentException("source raw row");}
  boolean matches(CommittedRawDelta.Fact f){return wire==f.wire()&&OwnerRawTileGate.normalized(state).equals(OwnerRawTileGate.normalized(f.canonical()))&&material==f.materialWire()&&flags==f.shapeFlags()&&emission==f.emission()&&Objects.equals(entitySha.equals("-")?null:entitySha,f.physical().nativeEntitySha());}
 }
 record Row(OwnerRawTileGate.At at,Raw before,Raw after){}
 record Receipt(UUID world,UUID nonce,String closureSha,String replySha,List<Row> rows){Receipt{rows=List.copyOf(rows);}}
 static String sha(String value){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));}catch(Exception e){throw new IllegalStateException(e);}}
 static Raw raw(String[] p,int i){return new Raw(Integer.parseInt(p[i]),p[i+1],Integer.parseInt(p[i+2]),Integer.parseInt(p[i+3]),Integer.parseInt(p[i+4]),p[i+5],p[i+6]);}
 static Receipt parse(String answer,UUID world,UUID nonce)throws IOException{
  if(answer.length()>4*1024*1024||world==null||nonce==null)throw new IOException("bounded original action answer");
  String header=null;var rows=new ArrayList<Row>();var body=new StringBuilder();var seen=new HashSet<OwnerRawTileGate.At>();OwnerRawTileGate.At last=null;
  var order=Comparator.comparingInt(OwnerRawTileGate.At::x).thenComparingInt(OwnerRawTileGate.At::y).thenComparingInt(OwnerRawTileGate.At::z);
  try{
   for(String line:answer.split("\n",-1)){
    if(line.startsWith(HEADER)){if(header!=null||!rows.isEmpty())throw new IOException("multiple or misplaced original closure headers");header=line;continue;}
    if(!line.startsWith(ROW))continue;
    if(header==null||rows.size()>=64)throw new IOException("unbound original row");
    String[] p=line.split("\t",-1);if(p.length!=18)throw new IOException("original row extent");
    var at=new OwnerRawTileGate.At(Integer.parseInt(p[1]),Integer.parseInt(p[2]),Integer.parseInt(p[3]));var before=raw(p,4);var after=raw(p,11);
    if(!seen.add(at)||last!=null&&order.compare(last,at)>=0||before.equals(after))throw new IOException("duplicate/unordered/no-op original row");last=at;
    rows.add(new Row(at,before,after));body.append(line).append('\n');
   }
   if(header==null)return null;
   String[] h=header.split("\t",-1);if(h.length!=5||!world.toString().equals(h[1])||!nonce.toString().equals(h[2])||rows.isEmpty()||Integer.parseInt(h[3])!=rows.size()||!sha(body.toString()).equals(h[4]))throw new IOException("original closure identity/count/hash");
   return new Receipt(world,nonce,h[4],sha(answer),rows);
  }catch(IllegalArgumentException ex){throw new IOException("invalid source closure",ex);}
 }
 /** Adapter supplied by accepted Paper commit, not by player input.
  * after facts MUST be observed from live physical carriers/PDC; these are
  * deliberately not reconstructed from arbitrary server visual entity IDs. */
 record Accepted(UUID world,UUID sourceSession,UUID actionNonce,long priorSequence,
  Map<OwnerRawTileGate.At,CommittedRawDelta.Fact> before,Map<OwnerRawTileGate.At,CommittedRawDelta.Fact> after,
  Map<OwnerRawTileGate.Column,Long> columnRevisions){
  Accepted{before=Map.copyOf(before);after=Map.copyOf(after);columnRevisions=Map.copyOf(columnRevisions);}
 }
 static CommittedRawDelta bind(Receipt r,Accepted accepted)throws IOException{
  if(r==null||accepted==null||!r.world.equals(accepted.world)||!r.nonce.equals(accepted.actionNonce)||accepted.priorSequence<0||!accepted.before.keySet().equals(accepted.after.keySet()))throw new IOException("missing actual accepted target transaction");
  var cells=new HashSet<OwnerRawTileGate.At>();for(var row:r.rows)cells.add(row.at);
  if(!cells.equals(accepted.before.keySet()))throw new IOException("original closure vs actual accepted target mutation set differs");
  var edits=new ArrayList<CommittedRawDelta.Edit>();for(var row:r.rows){
   var prev=accepted.before.get(row.at);var next=accepted.after.get(row.at);
   if(!row.before.matches(prev)||!row.after.matches(next))throw new IOException("original before/after state/material/BE vs actual target differs");
   edits.add(new CommittedRawDelta.Edit(row.at,prev,next));
  }
  return new CommittedRawDelta(r.world,accepted.sourceSession,accepted.priorSequence,Math.addExact(accepted.priorSequence,1),r.nonce,r.replySha,r.closureSha,edits,accepted.columnRevisions);
 }
}
