package dev.cim.renderir;
import java.util.*;
import static dev.cim.renderir.ResidentScenePage.*;

/** Renderer ownership transition separate from native collision proxies.
 * The old verified fallback stays until source capability, immutable program
 * generation, tracked client carrier and atomic publication all agree.
 * No per-block model decision: capability validation only. A changed source
 * epoch without supported raw inputs is routed to the existing current
 * legacy renderer, never stale resident programs or a blank visual.
 */
public final class ResidentSceneAdoptionGate {
 public enum RenderPath { LEGACY_CURRENT_SOURCE,RESIDENT_PENDING,RESIDENT_ACTIVE }
 public record Admission(Identity identity,String immutableProgramSha,boolean sourceRegistryBound,boolean rawContextComplete,
                         boolean sourceCapabilitiesAdmitted,boolean nativeClientTrackingVerified,boolean packGenerationAcknowledged){
  public Admission {Objects.requireNonNull(identity);Objects.requireNonNull(immutableProgramSha);}
  boolean eligible(){return sourceRegistryBound&&rawContextComplete&&sourceCapabilitiesAdmitted&&nativeClientTrackingVerified&&packGenerationAcknowledged;}
 }
 public record State(RenderPath path,Identity identity,long sourceEpoch,String pageSha,String note) {
  public State {Objects.requireNonNull(path);}
 }
 private State state=new State(RenderPath.LEGACY_CURRENT_SOURCE,null,0,null,"initial source fallback");
 private ResidentScenePage pending,active;
 /** Source change invalidates pending/old revision. Current source fallback
  * must be reconciled using exact existing engine source context, not stale
  * display data. Shulker collision lifecycle is entirely outside this class.
  */
 public synchronized State sourceEpoch(Identity id,long epoch){
  Objects.requireNonNull(id);if(epoch<0||epoch>0xffffffffL)throw new IllegalArgumentException("source epoch domain");
  if(state.identity!=null&&state.identity.equals(id)&&epoch<state.sourceEpoch)throw new IllegalArgumentException("stale source authority");
  if(Objects.equals(state.identity,id)&&state.sourceEpoch==epoch)return state;
  pending=null;active=null;state=new State(RenderPath.LEGACY_CURRENT_SOURCE,id,epoch,null,"current source epoch fallback");return state;
 }
 public synchronized State prepare(ResidentScenePage page,Admission a){
  Objects.requireNonNull(page);Objects.requireNonNull(a);Identity id=page.identity();
  if(!id.equals(a.identity)||!Objects.equals(state.identity,id)||state.sourceEpoch!=page.epoch()||
     !page.immutableSha256().equals(a.immutableProgramSha)||!a.eligible()){
   pending=null;state=new State(RenderPath.LEGACY_CURRENT_SOURCE,state.identity,state.sourceEpoch,null,"unadmitted raw source capability or native tracking");return state;
  }
  pending=page;state=new State(RenderPath.RESIDENT_PENDING,id,page.epoch(),page.sha256(),"resident raw page preparing; current fallback retained");return state;
 }
 /** Fast path for a supported source change: keep the same resident
  * carrier visible while one atomic raw map update is queued. No visual
  * fallback toggle, no respawn, no pack reload. If unsupported, caller
  * reconciles the current legacy source visual before removing resident.
  */
 public synchronized State prepareUpdate(ResidentScenePage next,Admission a){
  Objects.requireNonNull(next);Objects.requireNonNull(a);Identity id=next.identity();
  if(state.path!=RenderPath.RESIDENT_ACTIVE||active==null||!Objects.equals(state.identity,id)||!next.newerThan(active))
   throw new IllegalArgumentException("resident update stale/no active lineage");
  if(!id.equals(a.identity)||!next.immutableSha256().equals(a.immutableProgramSha)||!a.eligible()){
   pending=null;state=new State(RenderPath.LEGACY_CURRENT_SOURCE,id,next.epoch(),null,"unsupported source raw update; reconcile current fallback first");return state;
  }
  pending=next;state=new State(RenderPath.RESIDENT_PENDING,id,next.epoch(),next.sha256(),"same tracked resident carrier retained; atomic source raw update pending");return state;
 }
 /** Only after native per-viewer packet bundle enqueued for the actual tracked
  * carrier lineage. Not an acknowledgement of client display pixels.
  * Owner can atomically suppress legacy visual plane using verified receipt;
  * the existing physical collision proxies are not touched.
  */
 public synchronized State commit(Identity id,long epoch,String rawPageSha,String actualPublishedSha){
  if(pending==null||state.path!=RenderPath.RESIDENT_PENDING||!id.equals(pending.identity())||epoch!=pending.epoch()||
      !Objects.equals(rawPageSha,pending.sha256())||!Objects.equals(rawPageSha,actualPublishedSha))throw new IllegalArgumentException("resident publication stale or unqualified");
  state=new State(RenderPath.RESIDENT_ACTIVE,id,epoch,rawPageSha,"actual tracked resident packet enqueued");active=pending;pending=null;return state;
 }
 public synchronized State lostTracking(){
  pending=null;active=null;state=new State(RenderPath.LEGACY_CURRENT_SOURCE,state.identity,state.sourceEpoch,null,"native recipient tracking lost; current source fallback");return state;
 }
 public synchronized State state(){return state;}
}
