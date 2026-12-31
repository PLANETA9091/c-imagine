#!/usr/bin/env python3
"""Source-only additive private fresh-full blocked cohort recovery.

Inputs: exact previous runtime/controller and exact prior sparse publisher.
No source authority, provisional deadline, teleport or Shulker change.
"""
import pathlib,sys,hashlib
T=pathlib.Path(sys.argv[1]);out=pathlib.Path(sys.argv[2])
A=T/'arch-requalify-exact/candidate/dev/cim/f2v'; B=T/'omega-carriers/dual/private-target-integration/dev/cim/f2v'
inputs={
'NativeRawTrialRuntime':(A,'22b62e61b4887b7db8018557063c58017a10be90882f12d31d2762b57ff3bf59'),
'NativeRawCommitController':(A,'b100137549336047aaf4ab13d1da2ef10f4c13f35cbc8b47b8c802eae2fae3b6'),
'NativeRawTilePublisher':(B,'a634221dfcfafe596c43af875000bda58a967c69db80a971ff5c6ef1eedef830')}
def load(n):
 p,expected=inputs[n];z=(p/(n+'.java')).read_bytes();assert hashlib.sha256(z).hexdigest()==expected,(n,'foreign input source');return z.decode()
def rep(s,a,b):
 assert s.count(a)==1,(a[:120],s.count(a));return s.replace(a,b)
def save(n,s): (out/(n+'.java')).write_text(s)
# Controller: explicit blocked-only guard plus fresh complete exact replacement.
n='NativeRawCommitController';s=load(n)
needle=' FastRawBatchPlanner.Cohort cohort(Player p)'
insert=''' /** A blocked cohort is deliberately not returned by cohort().  Only a single
  * previously selected tile may be replaced by an independently fresh full
  * exact receipt.  No expired page or missed delta can be resurrected. */
 boolean requalificationBlocked(Player p,OwnerRawTileGate.Tile tile){
  main();var v=active.get(p.getUniqueId());
  return RawBlockedFreshPolicy.request(Boolean.getBoolean("cim.rawExactBlockedReplacementTrial"),v!=null&&v.player==p,
   blockedViews.contains(p.getUniqueId()),v!=null&&v.cohort.active().size()==1&&v.cohort.active().containsKey(tile),
   v!=null&&v.cohort.world().equals(tile.world())&&p.getWorld().getUID().equals(tile.world())&&active.values().stream().noneMatch(peer->peer!=v&&peer.cohort.world().equals(tile.world())),
   transaction==null&&repairs.isEmpty());
 }
 NativeRawTilePublisher.Outcome replaceBlocked(Player p,FastRawBatchPlanner.FastTilePage fresh){
  main();var tile=fresh.encoded().tile();
  if(!requalificationBlocked(p,tile)||!NativePackSingleLedger.rawReady(p)||!cameraAndPickingProven(p)||!clientLightProfileProven(p)||
     fresh.lighting()!=FastRawBatchPlanner.Lighting.EXACT||fresh.provisionalDeadlineTick()!=0||fresh.stateGeneration()!=0||
     !Objects.equals(runtime.sourceSession(p.getWorld()),fresh.encoded().sourceSession())||!runtime.initial(p,fresh))
   return NativeRawTilePublisher.Outcome.no("fresh blocked cohort scope/source receipt missing");
  var prior=active.get(p.getUniqueId());var old=prior.cohort.active().get(tile);
  var replaced=publisher.replaceBlockedExact(p,old,fresh);
  if(!replaced.ok())return replaced;
  active.put(p.getUniqueId(),new Viewer(p,new FastRawBatchPlanner.Cohort(tile.world(),fresh.encoded().sourceSession(),0,Map.of(tile,fresh))));
  blockedViews.remove(p.getUniqueId());return replaced;
 }
'''
s=rep(s,needle,insert+needle)
# Diagnostic only: ordinary exact expiry/fallback check unchanged.
s=rep(s,'''    blockedViews.add(v.player.getUniqueId());fallback(v);continue;}''','''    if(blockedViews.add(v.player.getUniqueId())&&Boolean.getBoolean("cim.rawExactBlockedReplacementTrial"))plugin.getLogger().info("CIM_RAW_BLOCKED viewer="+v.player.getName()+" tick="+runtime.serverTick()+" expired="+planner.expired(v.cohort,runtime.serverTick())+" camera="+cameraAndPickingProven(v.player)+" light="+clientLightProfileProven(v.player)+" pack="+NativePackSingleLedger.rawReady(v.player));
    fallback(v);continue;}''')
save(n,s)
# Publisher: full canonical current page, same map slot, fresh carrier election,
# verified complete original current display identities and no unrelated reveal.
n='NativeRawTilePublisher';s=load(n)
needle='    boolean hideActualLateLegacy(Player p,OwnerRawTileGate.Tile tile,int id,UUID uuid)'
insert='''    /** Replace a blocked private singleton ONLY from a new complete exact
     * source + physical receipt.  A prior expired page may provide slot and
     * visibility ownership only, never raw values, lighting or delta history.
     * Suspend the old packet-only frames first; fresh full native page is
     * sent before fresh safe carrier elected at actual eye and current display
     * removal in one bundle.  No stale hidden display is intentionally shown.
     */
    Outcome replaceBlockedExact(Player p,FastRawBatchPlanner.FastTilePage old,FastRawBatchPlanner.FastTilePage fresh){
        main();var page=fresh.encoded();Viewer v=viewers.get(p.getUniqueId());
        if(!Boolean.getBoolean("cim.rawExactBlockedReplacementTrial")||!Boolean.getBoolean("cim.rawRendererPrivateTrial")||
           !Boolean.getBoolean("cim.rawTrialSparseFaces")||!Boolean.getBoolean("cim.rawTrialAnchorElection")||!Boolean.getBoolean("cim.rawTrialConeAnchors")||
           v==null||v.player!=p||v.world!=level(p)||v.tiles.size()!=1||!old.encoded().tile().equals(page.tile())||
           fresh.lighting()!=FastRawBatchPlanner.Lighting.EXACT||fresh.provisionalDeadlineTick()!=0||fresh.stateGeneration()!=0||
           page.legacy().isEmpty()||page.legacy().size()>MAX_LEGACY||!ready(p,page)||!authority.exactInitialFastState(p,fresh))
            return Outcome.no("fresh exact blocked tile not certified");
        Binding b=v.tiles.get(page.tile());
        if(b==null||!b.active||b.fast!=old||!v.far.contains(b.slot.id))return Outcome.no("blocked prior binding no longer owns exact map slot");
        // Current complete page must cover every still-live old hidden entity.
        // Deleted UUIDs may drop; an unrelated/moved survivor is NOT guessed.
        if(!RawBlockedFreshPolicy.hiddenCovered(b.hidden,page.legacy(),(id,uuid)->currentEntity(v,id,uuid)))
            return Outcome.no("still-live old hidden display outside fresh certified page");
        var toHide=new ArrayList<org.bukkit.entity.Entity>();
        for(var e:page.legacy().entrySet()){
            var ent=entity(v,e.getKey(),e.getValue());if(ent==null)return Outcome.no("fresh original display incarnation missing");
            boolean owned=Objects.equals(b.hidden.get(e.getKey()),e.getValue());
            if(owned&&!p.canSee(ent))continue; // existing exact per-plugin visibility ownership
            if(!paired(p,ent))return Outcome.no("fresh original display does not have confirmed client pairing");
            toHide.add(ent);
        }
        byte[] bytes=page.nativePacked();
        if(bytes[VISIBILITY]!=planner.visibilityNative(true)||bytes.length!=PAGE)return Outcome.no("fresh complete active page extent/visibility");
        try{
            if(!v.far.suspendFaces())return Outcome.no("old packet-only carrier suspension refused");
            if(!ready(p,page)||!authority.exactInitialFastState(p,fresh))return Outcome.no("new full source receipt changed before send");
            // Do not calculate a diff from expired source bytes. Fresh full
            // page always overwrites canonical data, preserving footer rules.
            var full=new MapPatch(0,0,128,128,bytes.clone());
            var wire=v.far.prepareWire(b.slot.id,page.page().symbols(),bytes,full);
            sync(b.slot,bytes);
            int[] remove=toHide.stream().mapToInt(org.bukkit.entity.Entity::getEntityId).toArray();
            connection(p).send(transportHandoff(v.far.packets(b.slot.id,wire),remove));v.far.commitWire(b.slot.id,wire);
            // Keep each newly acquired visibility ownership even if a later
            // Paper hide fails; then next fresh attempt/fallback knows it.
            for(var ent:toHide){p.hideEntity(plugin,ent);var owned=new LinkedHashMap<>(b.hidden);owned.put(ent.getEntityId(),ent.getUniqueId());b.hidden=Map.copyOf(owned);}
            // All potentially refusing transport/visibility work is finished.
            // Diagnostic failure must not invalidate an already committed page.
            b.hidden=Map.copyOf(page.legacy());b.page=page;b.published=bytes.clone();b.fast=fresh;
            v.fastSession=page.sourceSession();v.fastSequence=0;v.lastBatchSession=null;v.lastBatchSequence=-1;
            try{diagnostic(b,page,bytes,"requalify-exact");}catch(RuntimeException ignored){}
            return Outcome.yes();
        }catch(RuntimeException refused){
            // Do not give the old expired cohort fresh authority upon failure.
            // Retire only packet-only frames, retain actual per-view hidden IDs.
            try{v.far.abortPending(b.slot.id);}catch(RuntimeException ignored){}
            try{v.far.suspendFaces();}catch(RuntimeException ignored){}
            return Outcome.no("fresh blocked exact bundle refused: "+refused);
        }
    }
'''
s=rep(s,needle,insert+needle);save(n,s)
# Runtime: request fresh full source even while exact fallback is pending, only
# within existing single private selected tile and explicit independent opt-in.
n='NativeRawTrialRuntime';s=load(n)
s=rep(s,' private boolean preparing,repairing;', ' private final Map<UUID,String> lastFallbackRefusal=new HashMap<>();\n private boolean preparing,repairing;')
s=rep(s,'selectedTiles.remove(id);requalifyAfter.remove(id);}', 'selectedTiles.remove(id);requalifyAfter.remove(id);lastFallbackRefusal.remove(id);}')
needle='   initial.put(tile,page);var stage=control.publisher().stage(p,page.encoded());'
insert='''   if(Boolean.getBoolean("cim.rawExactBlockedReplacementTrial")&&tile.equals(selectedTiles.get(p.getUniqueId()))&&control.requalificationBlocked(p,tile)){
    initial.put(tile,page);
    try{var replaced=control.replaceBlocked(p,page);
     if(!replaced.ok()){initial.remove(tile,page);plugin.getLogger().warning("CIM_RAW_BLOCKED_FRESH_REFUSED "+replaced.reason());return;}
     requalifyAfter.remove(p.getUniqueId());lastFallbackRefusal.remove(p.getUniqueId());plugin.getLogger().info("CIM_RAW_BLOCKED_FRESH_ACTIVE "+tile);
    }finally{preparing=false;}return;
   }
'''
s=rep(s,needle,insert+needle)
s=rep(s,'''   if(!RawExactRequalifyPolicy.request(profile,active,control.requalificationVacant(p),ready))continue;
   plugin.getLogger().info("CIM_RAW_REQUALIFY_FRESH_REQUEST "+tile);''','''   boolean replaceBlocked=Boolean.getBoolean("cim.rawExactBlockedReplacementTrial")&&control.requalificationBlocked(p,tile);
   if(!RawExactRequalifyPolicy.request(profile,active,control.requalificationVacant(p)||replaceBlocked,ready))continue;
   plugin.getLogger().info((replaceBlocked?"CIM_RAW_BLOCKED_FRESH_REQUEST ":"CIM_RAW_REQUALIFY_FRESH_REQUEST ")+tile);''')
# Diagnostics only, continue fail-closed when exact fallback has no current receipt.
s=rep(s,'''    Block b=p.getWorld().getBlockAt(at.x(),at.y(),at.z());if(NativeRenderQuery.runtime(b,row.canonical())==null)return null;''','''    Block b=p.getWorld().getBlockAt(at.x(),at.y(),at.z());if(NativeRenderQuery.runtime(b,row.canonical())==null){fallbackRefusal(p,"missing exact current legacy runtime receipt at "+at+" state="+row.canonical());return null;}''')
s=rep(s,'''   }}return Map.copyOf(out);
  }catch(Exception refused){return null;}
 }''','''   }}lastFallbackRefusal.remove(p.getUniqueId());return Map.copyOf(out);
  }catch(Exception refused){fallbackRefusal(p,"source physical/context fallback refused: "+refused);return null;}
 }
 private void fallbackRefusal(Player p,String why){
  if(Boolean.getBoolean("cim.rawExactBlockedReplacementTrial")&&!Objects.equals(lastFallbackRefusal.put(p.getUniqueId(),why),why))
   plugin.getLogger().info("CIM_RAW_EXACT_FALLBACK_PENDING viewer="+p.getName()+" "+why);
 }''')
save(n,s)
