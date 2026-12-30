import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import com.google.gson.*;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.common.*;
import net.minecraft.network.protocol.common.ServerboundResourcePackPacket.Action;

/** Per-connection pack identity proof using native stock common protocol
 * codecs. Controlled status sequences, not an actual client download. */
public class NativePackStackStateProof {
 static int checks;
 static void check(boolean b,String why){checks++;if(!b)throw new AssertionError(why);}
 enum State { NOT_OFFERED, OFFERED, ACCEPTED, DOWNLOADED, LOADED, FAILED }
 static UUID id(String hash,UUID connection,UUID nonce){return UUID.nameUUIDFromBytes(("cim-overlay:"+hash+":"+connection+":"+nonce).getBytes(StandardCharsets.UTF_8));}
 static final class Stack {
  final UUID connection,baseId;final String baseHash;
  UUID overlayId;String overlayHash;State base=State.OFFERED,overlay=State.NOT_OFFERED;
  Stack(UUID connection,UUID baseId,String baseHash){this.connection=connection;this.baseId=baseId;this.baseHash=baseHash;}
  boolean legacy(){return base==State.LOADED;}
  boolean raw(){return legacy()&&overlay==State.LOADED;}
  UUID offerOverlay(String hash,UUID nonce){
   if(!legacy()||overlay==State.OFFERED||overlay==State.ACCEPTED||overlay==State.DOWNLOADED||overlay==State.LOADED)throw new IllegalStateException("pack order");
   UUID next=id(hash,connection,nonce);if(next.equals(overlayId))throw new IllegalStateException("same offer nonce reused");
   overlayId=next;overlayHash=hash;overlay=State.OFFERED;return next;
  }
  void event(UUID pack,Action action){
   if(baseId.equals(pack)){base=advance(base,action);if(base==State.FAILED){overlay=State.FAILED;}}
   else if(overlayId!=null&&overlayId.equals(pack)&&legacy()){overlay=advance(overlay,action);}
  }
  static State advance(State before,Action action){
   if(action==Action.ACCEPTED)return before==State.OFFERED?State.ACCEPTED:before;
   if(action==Action.DOWNLOADED)return before==State.ACCEPTED?State.DOWNLOADED:before;
   if(action==Action.SUCCESSFULLY_LOADED)return before==State.ACCEPTED||before==State.DOWNLOADED||before==State.LOADED?State.LOADED:before;
   if(action.isTerminal())return State.FAILED;
   return before;
  }
  void popOverlay(UUID expected){if(!Objects.equals(expected,overlayId))throw new IllegalArgumentException("unrelated pop");overlay=State.FAILED;}
 }
 static ClientboundResourcePackPushPacket push(UUID id,String hash,String url,boolean required){
  var orig=new ClientboundResourcePackPushPacket(id,url,hash,required,Optional.empty());
  var buf=Unpooled.buffer();try{ClientboundResourcePackPushPacket.STREAM_CODEC.encode(buf,orig);var q=ClientboundResourcePackPushPacket.STREAM_CODEC.decode(buf);check(buf.readableBytes()==0&&orig.equals(q),"exact native push packet");return q;}finally{buf.release();}
 }
 static void receive(Stack stack,UUID id,Action a){var buf=new FriendlyByteBuf(Unpooled.buffer());try{var p=new ServerboundResourcePackPacket(id,a);ServerboundResourcePackPacket.STREAM_CODEC.encode(buf,p);var q=ServerboundResourcePackPacket.STREAM_CODEC.decode(buf);check(buf.readableBytes()==0&&p.equals(q),"exact native status packet");stack.event(q.id(),q.action());}finally{buf.release();}}
 static void pop(Stack stack,UUID id){var buf=new FriendlyByteBuf(Unpooled.buffer());try{var p=new ClientboundResourcePackPopPacket(Optional.of(id));ClientboundResourcePackPopPacket.STREAM_CODEC.encode(buf,p);var q=ClientboundResourcePackPopPacket.STREAM_CODEC.decode(buf);check(buf.readableBytes()==0&&q.id().orElseThrow().equals(id),"exact native specific pack pop");stack.popOverlay(q.id().orElseThrow());}finally{buf.release();}}
 static void refuses(Runnable r){try{r.run();throw new AssertionError("invalid accepted");}catch(IllegalStateException|IllegalArgumentException ex){checks++;}}
 public static void main(String[] args)throws Exception{
  var proof=JsonParser.parseString(Files.readString(Path.of(args[0]))).getAsJsonObject();String base=proof.get("baseSha1").getAsString(),overlay=proof.get("overlaySha1").getAsString();
  UUID conn=new UUID(8,9),baseId=UUID.nameUUIDFromBytes(("cim-audio:"+base).getBytes(StandardCharsets.UTF_8));var stack=new Stack(conn,baseId,base);
  push(baseId,base,"http://127.0.0.1:25594/base.zip",true);check(!stack.legacy()&&!stack.raw(),"preload gate");
  refuses(()->stack.offerOverlay(overlay,new UUID(1,1)));
  receive(stack,baseId,Action.SUCCESSFULLY_LOADED);check(!stack.legacy(),"unsequenced success refused");
  receive(stack,UUID.randomUUID(),Action.ACCEPTED);check(stack.base==State.OFFERED,"foreign packet ignored");
  receive(stack,baseId,Action.ACCEPTED);receive(stack,baseId,Action.DOWNLOADED);receive(stack,baseId,Action.SUCCESSFULLY_LOADED);check(stack.legacy()&&!stack.raw(),"base-only legacy");
  UUID oid=stack.offerOverlay(overlay,new UUID(1,1));push(oid,overlay,"http://127.0.0.1:25594/overlay.zip",false);
  receive(stack,oid,Action.ACCEPTED);check(stack.legacy()&&!stack.raw(),"overlay load preserves legacy");
  receive(stack,oid,Action.DOWNLOADED);check(stack.legacy()&&!stack.raw(),"download not render-ready");
  receive(stack,oid,Action.SUCCESSFULLY_LOADED);check(stack.legacy()&&stack.raw(),"both actual native protocol successes");
  receive(stack,baseId,Action.SUCCESSFULLY_LOADED);check(stack.raw(),"duplicate base success no new offer");
  receive(stack,oid,Action.FAILED_RELOAD);check(stack.legacy()&&!stack.raw(),"overlay failure legacy fallback");
  refuses(()->stack.offerOverlay(overlay,new UUID(1,1)));
  UUID retry=stack.offerOverlay(overlay,new UUID(1,2));check(!retry.equals(oid),"connection offer nonce");
  receive(stack,oid,Action.SUCCESSFULLY_LOADED);check(!stack.raw(),"stale success ignored");
  receive(stack,retry,Action.ACCEPTED);receive(stack,retry,Action.SUCCESSFULLY_LOADED);check(stack.raw(),"cached immediate accepted+success");
  pop(stack,retry);check(stack.legacy()&&!stack.raw(),"specific overlay pop preserves base");
  UUID retry2=stack.offerOverlay(overlay,new UUID(1,3));receive(stack,retry2,Action.ACCEPTED);receive(stack,retry2,Action.DECLINED);check(stack.legacy()&&!stack.raw(),"decline optional legacy fallback");
  UUID retry3=stack.offerOverlay(overlay,new UUID(1,4));receive(stack,retry3,Action.ACCEPTED);receive(stack,retry3,Action.SUCCESSFULLY_LOADED);check(stack.raw(),"recovered overlay");
  receive(stack,baseId,Action.DISCARDED);check(!stack.legacy()&&!stack.raw(),"base pop invalidates raw");
  receive(stack,retry3,Action.SUCCESSFULLY_LOADED);check(!stack.raw(),"late overlay cannot bypass absent base");
  var out=new JsonObject();out.addProperty("checks",checks);out.addProperty("actualNativePushPopStatusCodecs",true);out.addProperty("controlledStatusSequence",true);out.addProperty("actualClientDownload",false);out.addProperty("baseSha1",base);out.addProperty("overlaySha1",overlay);Files.writeString(Path.of(args[1]),new GsonBuilder().setPrettyPrinting().create().toJson(out)+"\n");System.out.println(out);
 }
}
