package dev.cim.hud;
import com.google.gson.*;
import java.util.*;

/** Trusted target native packet listener maps only real native packets to
 * original source actor capability. Tutorial alternative is a target-local
 * UI/content open, never a fake source key, source filesystem access or
 * unnegotiated source mod packet. */
public final class NativeMenuControlRouter {
 public interface PrivateActorAdapter {
  /** Exact original source bridge only; source qualifies no-prediction correction. */
  JsonObject submitQualifiedCorrection(UUID caller,long sourceInputSequence,NativeStockMenuProjection.SourceClickIntent click)throws Exception;
  JsonObject submitOriginalNativeButton(UUID caller,long sourceInputSequence,NativeStockMenuProjection.SourceButtonIntent button)throws Exception;
  /** Trusted source-native provider constructs original typed payload; it is
   * not reconstructed from the target button number. */
  JsonObject submitOriginalNegotiatedControl(UUID caller,long sourceInputSequence,NativeStockMenuProjection.SourceButtonIntent button)throws Exception;
  JsonObject submitOriginalClose(UUID caller,long sourceInputSequence,NativeStockMenuProjection.SourceCloseIntent close)throws Exception;
 }
 public record TutorialSelection(String originalProviderControlIdentity,int originalSourceSlot,String originalSourceItem,
    String originalSourceRegistryEvidenceSHA256,String originalProgramEvidenceSHA256,List<String> sourceRegisteredSceneKeys){
  public TutorialSelection {
   Objects.requireNonNull(originalProviderControlIdentity);Objects.requireNonNull(originalSourceItem);
   if(originalSourceSlot<0||!NativeMenuCohortProjection.shaValid(originalSourceRegistryEvidenceSHA256)||!NativeMenuCohortProjection.shaValid(originalProgramEvidenceSHA256))throw new IllegalArgumentException("Unproved original tutorial source binding");
   sourceRegisteredSceneKeys=List.copyOf(sourceRegisteredSceneKeys);if(sourceRegisteredSceneKeys.isEmpty()||sourceRegisteredSceneKeys.stream().anyMatch(x->x==null||x.isBlank()))throw new IllegalArgumentException("No original registered source tutorial");
  }
 }
 public interface OriginalTutorialProvider {
  /** Trusted exact source content provider for a particular registered item.
   * May use source-native captured Ponder registration and actual retained
   * source program, not guessed subject→scene or hand-authored replacement. */
  TutorialSelection resolve(NativeStockMenuProjection.SourceButtonIntent sourceControl,NativeMenuCohortProjection.Snapshot sourceMenu);
  /** Target existing modal UI host opens exactly the proved original content.
   * No source native menu/actor mutation claimed. */
  void openLocalTutorial(UUID authenticatedViewer,TutorialSelection originalSelection)throws Exception;
 }
 private final NativeMenuCohortProjection cohort;
 private final PrivateActorAdapter actor;
 private final OriginalTutorialProvider tutorials;
 public NativeMenuControlRouter(NativeMenuCohortProjection actualPrivateCohort,PrivateActorAdapter actualPrivateActor,OriginalTutorialProvider sourceQualifiedTutorials){
  cohort=Objects.requireNonNull(actualPrivateCohort);actor=Objects.requireNonNull(actualPrivateActor);tutorials=Objects.requireNonNull(sourceQualifiedTutorials);
 }
 public JsonObject click(UUID caller,long sourceInputSequence,NativeStockMenuProjection currentBoundProjection,Object nativeStockPacket)throws Exception{
  var current=cohort.authoritativeInputSnapshot(caller);var intent=currentBoundProjection.mapClick(caller,current.lease(),NativeStockMenuProjection.decode26_3Click(nativeStockPacket));
  // Original old source predictions were not available from HashedStack. The
  // source channel itself must refuse correction absent independently proved
  // original native runtime, even when the target adapter asks for it.
  return actor.submitQualifiedCorrection(caller,sourceInputSequence,intent);
 }
 public JsonObject close(UUID caller,long sourceInputSequence,NativeStockMenuProjection currentBoundProjection,Object nativeStockPacket)throws Exception{
  var current=cohort.authoritativeInputSnapshot(caller);return actor.submitOriginalClose(caller,sourceInputSequence,currentBoundProjection.mapClose(caller,current.lease(),NativeStockMenuProjection.decode26_3Close(nativeStockPacket)));
 }
 public JsonObject button(UUID caller,long sourceInputSequence,NativeStockMenuProjection currentBoundProjection,Object realNativeStockButtonPacket)throws Exception{
  var current=cohort.authoritativeInputSnapshot(caller);var intent=currentBoundProjection.mapButton(caller,current.lease(),NativeStockMenuProjection.decode26_3Button(realNativeStockButtonPacket));
  return switch(intent.control().kind()){
   case ORIGINAL_NATIVE_MENU_BUTTON->actor.submitOriginalNativeButton(caller,sourceInputSequence,intent);
   case ORIGINAL_NEGOTIATED_MOD_PAYLOAD->actor.submitOriginalNegotiatedControl(caller,sourceInputSequence,intent);
   case ORIGINAL_LOCAL_CLIENT_CALLBACK->{
    var t=tutorials.resolve(intent,current);
    // Client-local callback is explicitly limited to independently qualified
    // original tutorial open. Folder/local upload and arbitrary callbacks refused.
    if(t==null||!t.originalProviderControlIdentity().equals(intent.control().sourceProviderControlIdentity())||
       !t.originalSourceRegistryEvidenceSHA256().equals(cohort.scope().registrySHA256())||
       !t.originalProgramEvidenceSHA256().equals(intent.control().originalControlEvidenceSHA256()))
      throw new IllegalArgumentException("Original source local callback has no qualified tutorial mapping");
    var slots=current.nativeMenu().getAsJsonArray("slots");
    if(t.originalSourceSlot()>=slots.size())throw new IllegalArgumentException("Original tutorial slot stale");
    var slot=slots.get(t.originalSourceSlot()).getAsJsonObject();var stack=slot.get("stack");
    if(!slot.get("active").getAsBoolean()||!stack.isJsonObject()||!stack.getAsJsonObject().has("id")||!t.originalSourceItem().equals(stack.getAsJsonObject().get("id").getAsString()))
      throw new IllegalArgumentException("Original source tutorial subject no longer present");
    tutorials.openLocalTutorial(caller,t);
    var r=new JsonObject();r.addProperty("status","qualified-original-tutorial-open-requested-in-target-local-ui");r.addProperty("sourceNativeActionInvoked",false);r.addProperty("sourceOriginalItem",t.originalSourceItem());yield r;
   }
  };
 }
}
