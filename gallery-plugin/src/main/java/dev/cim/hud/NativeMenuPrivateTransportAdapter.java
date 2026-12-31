package dev.cim.hud;

import com.google.gson.*;
import dev.cim.behavior.transport.PrivateMenuWireTransport;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Objects;
import java.util.UUID;

/** Trusted target same-viewer native session adapter. Run network calls on
 * the existing target IO worker, not Bukkit's main thread. The remote native
 * game client does not get the endpoint/credential/cross-JVM wire.
 * No global reader, automatic retry, arbitrary source packet, or unqualified
 * source mod callback. Actual target/native source auth handoff is a separate
 * prerequisite: the target must independently authenticate same viewer and
 * exact source channel identity, not derive identity from their packet. */
public final class NativeMenuPrivateTransportAdapter implements AutoCloseable,NativeMenuControlRouter.PrivateActorAdapter {
 private final UUID viewer;
 private final PrivateMenuWireTransport.Client client;
 public NativeMenuPrivateTransportAdapter(UUID independentlyAuthenticatedTargetViewer,
        NativeMenuCohortProjection exactVerifiedPrivateCohort,
        Path ownerPrivateEndpointDirectory)throws IOException{
  var scope=Objects.requireNonNull(exactVerifiedPrivateCohort).scope();viewer=Objects.requireNonNull(independentlyAuthenticatedTargetViewer);
  if(!viewer.equals(exactVerifiedPrivateCohort.viewer()))throw new IllegalArgumentException("Wrong private target viewer");
  var identity=new PrivateMenuWireTransport.Identity(scope.worldUUID(),UUID.fromString(scope.sourceLifetime()),scope.registrySHA256(),scope.resourceGenerationSHA256(),scope.menuRegistrySHA256(),viewer,exactVerifiedPrivateCohort.channel());
  client=new PrivateMenuWireTransport.Client(ownerPrivateEndpointDirectory,identity);
 }
 private void owns(UUID caller){if(!viewer.equals(caller))throw new IllegalArgumentException("Foreign authenticated target actor");}
 private PrivateMenuWireTransport.Lease wireLease(NativeStockMenuProjection.SourceLease source){
  if(!viewer.equals(source.viewer()))throw new IllegalArgumentException("Foreign source lease actor");
  return new PrivateMenuWireTransport.Lease(source.sourceDimension(),source.sourceEpoch(),source.sourceContainerId(),source.sourceStateRevision(),source.sourceMenuKey(),source.sourceContentSHA256());
 }
 private JsonObject query(PrivateMenuWireTransport.Request r)throws IOException{
  try{return JsonParser.parseString(client.query(r)).getAsJsonObject();}
  catch(JsonParseException|IllegalStateException refused){throw new IOException("Private source actor response invalid",refused);}
 }
 /** Apply via NativeBehaviorIngress.preparePrivateMenu, then ACK only after
  * actual target source world/page transaction commits its private cursor. */
 public JsonObject poll(UUID authenticatedCaller,long actualPrivateCursor)throws IOException{
  owns(authenticatedCaller);return query(new PrivateMenuWireTransport.Poll(actualPrivateCursor,16));
 }
 public void acknowledge(UUID authenticatedCaller,long committedPrivateCursor)throws IOException{
  owns(authenticatedCaller);var r=query(new PrivateMenuWireTransport.Acknowledge(committedPrivateCursor));
  if(!r.has("status")||!"private-menu-acknowledged".equals(r.get("status").getAsString())||r.get("through").getAsLong()!=committedPrivateCursor)
   throw new IOException("Private source cursor acknowledgment refused");
 }
 @Override public JsonObject submitQualifiedCorrection(UUID caller,long sourceInputSequence,NativeStockMenuProjection.SourceClickIntent click)throws IOException{
  owns(caller);if(click.exactOriginalSourcePredictionsAvailable())throw new IllegalArgumentException("This wire only admits the original no-prediction correction gate");
  return query(new PrivateMenuWireTransport.CorrectedClick(sourceInputSequence,wireLease(click.lease()),click.originalSourceSlot(),click.button(),PrivateMenuWireTransport.Input.valueOf(click.input().name())));
 }
 @Override public JsonObject submitOriginalNativeButton(UUID caller,long sourceInputSequence,NativeStockMenuProjection.SourceButtonIntent button)throws IOException{
  owns(caller);if(button.control().kind()!=NativeStockMenuProjection.ControlKind.ORIGINAL_NATIVE_MENU_BUTTON)throw new IllegalArgumentException("Not a source-qualified original native server button");
  return query(new PrivateMenuWireTransport.NativeButton(sourceInputSequence,wireLease(button.lease()),button.control().originalNativeButtonId()));
 }
 @Override public JsonObject submitOriginalNegotiatedControl(UUID caller,long sourceInputSequence,NativeStockMenuProjection.SourceButtonIntent button){
  owns(caller);throw new IllegalArgumentException("Original source custom negotiated payload has no qualified private wire decoder");
 }
 @Override public JsonObject submitOriginalClose(UUID caller,long sourceInputSequence,NativeStockMenuProjection.SourceCloseIntent close)throws IOException{
  owns(caller);return query(new PrivateMenuWireTransport.CloseMenu(sourceInputSequence,wireLease(close.lease())));
 }
 @Override public void close(){client.close();}
}
