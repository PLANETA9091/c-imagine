#!/usr/bin/env python3
"""Actual live original CT source resource directory. Direct native neutral
inner geometry crosswalk and raw-state/direction static source shift policy.
Unresolved current RNG, nested model and source world context remain explicit.
"""
import argparse,json,pathlib,hashlib,collections,struct
from PIL import Image
P=argparse.ArgumentParser(description=__doc__)
for n in ('native-run','base-model-evidence','native-atlas','ct-proof','helper-proof','out'):P.add_argument('--'+n,type=pathlib.Path,required=True)
a=P.parse_args();R=a.native_run;B=a.base_model_evidence;AT=a.native_atlas;D=a.ct_proof;OUT=a.out;OUT.mkdir(exist_ok=False)
sha=lambda b:hashlib.sha256(b).hexdigest();fsha=lambda p:sha(p.read_bytes());bits=lambda x:struct.unpack('<I',struct.pack('<f',x))[0];load=lambda p:json.load(open(p))
roots=[json.loads(l)for l in (R/'ct/original-ct-roots.jsonl').open()];leaves={r['sourceChildId']:r for l in (R/'ct/original-ct-neutral-leaves.jsonl').open()if (r:=json.loads(l))};recipes={r['sourceShiftRecipeSHA256']:r for l in (R/'ct/original-ct-shift-recipes.jsonl').open()if (r:=json.loads(l))};summary=load(R/'ct/complete.json')
assert len(roots)==summary['sourceOriginalCTRoots'] and len(leaves)==summary['sourceActualInnerResourceIdentities']and len(recipes)==summary['sourceUniqueShiftRecipes']
census=load(D/'source-installed-ct-behavior-census.json');behaviors={r['sourceBehaviorClass'].replace('/','.'):r for r in census['sourceBehaviors']};methods={(r['owner'].replace('/','.'),r['name'],r['descriptor']):r for r in census['sourceOriginalMethods']}
types={r['sourceClass']:r for r in load(D/'source-original-eight-ct-kernels.json')['sourceOriginalTypes']}
atlas={r['id']:r for l in (AT/'atlas.jsonl').open()if (r:=json.loads(l)).get('type')=='sprite' and r.get('atlas')=='minecraft:textures/atlas/blocks.png'}
ids={r['nativeStatePlusOne']-1 for r in roots}; old={r['nativeId']:r for l in (B/'states.jsonl').open()if (r:=json.loads(l)).get('nativeId')in ids};assert set(old)==ids
key={r['baseGeometry0']for r in old.values()if r.get('baseGeometry0')};geo={r['sha256']:r['geometry']for l in (B/'base-geometry-bank.jsonl').open()if (r:=json.loads(l))['sha256']in key};assert set(geo)==key
spriteChecked=set();sourceSpriteChecks=0
def checkSprite(sprite):
 global sourceSpriteChecks
 n=sprite['resource'];a=atlas[n];assert tuple(map(bits,a['bounds']))==tuple(x&0xffffffff for x in sprite['boundsBits']);sourceSpriteChecks+=1;return a
stable={};shiftResources={};shiftRows=[];recipeRows={}
for sig,r in sorted(recipes.items()):
 rr=[];stableHere=True
 for x in r['sourceNeutralSpriteDirectionQueries']:
  a=checkSprite(x['originalNativeSprite']);z=x['sourceShiftSeedZero'];one=x['sourceShiftSeedOne'];assert x['sameShiftUnderMeasuredSeeds']==(z==one)
  if z!=one:stableHere=False
  if not z['shift'] or not z['originalMatchesQueriedSprite']:continue
  assert z['original']==x['originalNativeSprite'];orig=checkSprite(z['original']);target=checkSprite(z['target']);t=types[z['sourceType']['class']];assert t['sourceClassSHA256']==z['sourceType']['classSha256'] and t['sourceOriginalSheetSize']==z['sheetSize'];assert target['frameWidth']==orig['frameWidth']*z['sheetSize'] and target['frameHeight']==orig['frameHeight']*z['sheetSize']
  akey=(z['source']['id'],z['sourceType']['id']);sid=shiftResources.setdefault(akey,len(shiftResources)+1)
  if sid>len(shiftRows):shiftRows.append({'sourceShiftResourceId':z['source']['id'],'sourceShiftTypeResourceId':z['sourceType']['id'],'sourceOriginalSprite':z['original'],'sourceTargetSprite':z['target'],'sourceOriginalShiftSheetTypeOrdinal':t['sourceOriginalEnumOrdinal'],'sourceOriginalSheetSize':z['sheetSize'],'sourceOriginalTargetPriorNativeAtlasResourceSHA256':target['sheetSha256'],'sourceOriginalOriginalPriorNativeAtlasResourceSHA256':orig['sheetSha256']})
  rr.append({'sourceOriginalSprite':z['original']['resource'],'sourceNominalDirection':x['nominalDirection'],'sourceShiftResourceIndex':sid})
 stable[sig]=stableHere;recipeRows[sig]=rr
# Source direct static getShift policy closure is intentionally conservative:
# exact source base overload ignores RandomSource; nonrandom source hook can
# use only native raw-state property/direction, source immutable sprite getter,
# or direct superclass hook already independently qualified.
safeCalls={'net/minecraft/core/Direction.getAxis()Lnet/minecraft/core/Direction$Axis;','net/minecraft/core/Direction.getAxisDirection()Lnet/minecraft/core/Direction$AxisDirection;','net/minecraft/core/Direction$Axis.isVertical()Z','net/minecraft/core/Direction$Axis.isHorizontal()Z','net/minecraft/world/level/block/state/BlockState.getValue(Lnet/minecraft/world/level/block/state/properties/Property;)Ljava/lang/Comparable;','net/minecraft/world/level/block/state/BlockState.hasProperty(Lnet/minecraft/world/level/block/state/properties/Property;)Z','net/minecraft/world/level/block/state/BlockState.getBlock()Lnet/minecraft/world/level/block/Block;','java/lang/Boolean.booleanValue()Z','com/simibubi/create/foundation/block/connected/CTSpriteShiftEntry.getOriginal()Lnet/minecraft/client/renderer/texture/TextureAtlasSprite;'}
helperProof=load(a.helper_proof);assert len(helperProof['sourceOriginalMethods'])==9
safeCalls.update({'net/createmod/catnip/data/Couple.get(Z)Ljava/lang/Object;','com/simibubi/create/content/contraptions/chassis/LinearChassisBlock.getGlueableSide(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/Direction;)Lnet/minecraft/world/level/block/state/properties/BooleanProperty;','com/tterrag/registrate/util/entry/BlockEntry.has(Lnet/minecraft/world/level/block/state/BlockState;)Z','com/simibubi/create/content/logistics/vault/ItemVaultBlock.getVaultBlockAxis(Lnet/minecraft/world/level/block/state/BlockState;)Lnet/minecraft/core/Direction$Axis;','com/simibubi/create/content/logistics/vault/ItemVaultBlock.isLarge(Lnet/minecraft/world/level/block/state/BlockState;)Z'})
def shiftProof(behavior,seen=None):
 b=behaviors[behavior]; sigs=[s for s in b['sourceVirtualMethodEntries']if s['name']=='getShift' and 'RandomSource'not in s['desc']];assert len(sigs)==1
 m=methods[(sigs[0]['owner'].replace('/','.'),'getShift',sigs[0]['desc'])]
 if m['dynamicCalls']or m['monitorOps']:return False
 seen=set()if seen is None else set(seen)
 if behavior in seen:return False
 seen.add(behavior)
 for x in m['calls']:
  if x in safeCalls:continue
  if '.getShift('in x:
   owner=x.split('.getShift(')[0].replace('/','.')
   if owner in behaviors and shiftProof(owner,seen):continue
  return False
 return True
direct=collections.Counter();shifts=collections.Counter();rows=[];recIndex={};wordChecks=0;qChecks=0;actualPixelChecks=0
# Crossvalidate current original neutral material pixel digests against previous
# actual original native atlas. No source-selected render outputs at runtime.
for leaf in leaves.values():
 if not leaf['sourceNeutralLeafComplete']:continue
 for b in leaf['sourceNeutralBuckets']:
  for q in b['quads']:
   n=q['sprite']; a=atlas[n]; assert tuple(map(bits,a['bounds']))==tuple(x&0xffffffff for x in q['atlasBoundsBits'])
   k=(n,tuple(q['sourceNativeFrameRGBAHashes'].items()))
   if k in spriteChecked:continue
   if q['sourceNativeFramePixelDigestsComplete'] and len(q['sourceNativeFrameRGBAHashes'])==1 and a['frameWidth']==a['sheetWidth']and a['frameHeight']==a['sheetHeight']:
    with Image.open(AT/'sprites'/(a['sheetSha256']+'.png'))as im:assert sha(im.convert('RGBA').tobytes())==next(iter(q['sourceNativeFrameRGBAHashes'].values()))
    actualPixelChecks+=1;spriteChecked.add(k)
wire=bytearray();behaviorIds={n:i+1 for i,n in enumerate(sorted(set(x['sourceBehavior']['class']for x in roots)))}
for r in sorted(roots,key=lambda x:x['nativeStatePlusOne']):
 raw=r['nativeStatePlusOne'];c=r['sourceBehavior']['class'];facts=behaviors[c];assert facts['sourceBehaviorClassSHA256']==r['sourceBehavior']['classSha256'];leaf=leaves[r['sourceActualInnerChild']['id']];assert leaf['sourceModelClass']==r['sourceActualInnerChild']['class']and leaf['sourceModelClassSha256']==r['sourceActualInnerChild']['classSha256'];historical=old[raw-1];sig=r['sourceShiftRecipeSHA256'];direct[c]+=leaf['sourceNeutralLeafComplete'];randomSig=[s for s in facts['sourceVirtualMethodEntries']if s['name']=='getShift'and 'RandomSource'in s['desc']][0];m=methods[(randomSig['owner'].replace('/','.'),'getShift',randomSig['desc'])];assert m['classSha256']==r['sourceShiftMethodOwnerSha256'];rng=any(x['descriptor']=='Lnet/minecraft/util/RandomSource;'and x['directlyLoaded']for x in m['directNativeArgumentLoads'])
 candidate=not rng and stable[sig]and shiftProof(c);shifts[c]+=candidate; ref=recIndex.setdefault(sig,len(recIndex)+1)if candidate else 0
 matched=False
 if leaf['sourceNeutralLeafComplete']:
  oldq=geo[historical['baseGeometry0']]['quads']; by=collections.defaultdict(list)
  for q in oldq:by[q['bucket']].append(q)
  count=0
  for b in leaf['sourceNeutralBuckets']:
   a=by[b['sourceBucket']];bb=b['quads'];assert len(a)==len(bb),(raw,c,b['sourceBucket'],len(a),len(bb))
   for x,y in zip(a,bb):
    assert x['sprite']==y['sprite']and x['direction']==y['face']and x['tint']==y['tintIndex']and x['shade']==y['shade']and x['rawPackedVertices']==y['rawPackedVertices'],(raw,c,x['sprite'],y['sprite'])
    wordChecks+=32;count+=1
  assert count==len(oldq);qChecks+=count;matched=True
 flags=int(candidate)|(int(matched)<<1)|(int(rng)<<2)
 wire.extend(struct.pack('<6I',raw,behaviorIds[c],r['sourceActualInnerChild']['id'],ref,flags,r['sourceModel']['id']))
 rows.append({'sourceRawStatePlusOne':raw,'sourceOriginalCanonical':historical['canonical'],'sourceOriginalBehavior':c,'sourceOriginalBehaviorIndex':behaviorIds[c],'sourceOriginalInnerModelClass':r['sourceActualInnerChild']['class'],'sourceOriginalInnerModelId':r['sourceActualInnerChild']['id'],'sourceActualNeutralOriginalGeometryCrosswalkExact':matched,'sourceActualHistoricalNeutralGeometrySHA256':historical.get('baseGeometry0'),'sourceRawStaticShiftResourceQualified':candidate,'sourceShiftRecipeIndex':ref,'sourceShiftRandomInputRequired':rng,'sourceOriginalSound':r['originalSourceSound'],'sourceContextTypeAndNeighborPredicateStillRequireOriginalBehaviorRule':True})
# Do not transport unbound/random source recipe choices. Source resource rows
# are static original sprite shift assets, never selected CT tile index.
validRecipes=[{'sourceRecipeIndex':v,'sourceRecipeSHA256':k,'sourceStaticOriginalSpriteDirectionResources':recipeRows[k]}for k,v in sorted(recIndex.items(),key=lambda x:x[1])]
out={'sourceRegistrySHA256':summary['sourceRegistrySHA256'],'sourceOriginalActualRootStates':len(rows),'sourceOriginalActualDirectInnerStates':sum(direct.values()),'sourceStaticShiftQualifiedStates':sum(shifts.values()),'sourceCurrentNeutralOriginalHistoricalQuadChecks':qChecks,'sourceCurrentNeutralOriginalHistoricalPackedWordChecks':wordChecks,'sourceCurrentOriginalNativeSpritePixelDigestChecks':actualPixelChecks,'sourceCurrentOriginalNativeSpriteAtlasBoundChecks':sourceSpriteChecks,'sourceUniqueOriginalShiftResources':len(shiftRows),'sourceStaticShiftRecipes':len(validRecipes),'sourceActualRuntimeRandomShiftStateRefusals':sum(x['sourceShiftRandomInputRequired']for x in rows),'sourceOriginalStaticShiftInputOtherRefusals':sum(not x['sourceRawStaticShiftResourceQualified']and not x['sourceShiftRandomInputRequired']for x in rows),'sourceStaticDirectRootsByOriginalBehavior':dict(direct),'sourceStaticShiftRootsByOriginalBehavior':dict(shifts),'sourceStaticWireRecordBytes':24,'sourceStaticRawWireSHA256':sha(wire),'sourceOriginalNativeRootRowsSHA256':fsha(R/'ct/original-ct-roots.jsonl'),'sourceOriginalNativeLeafRowsSHA256':fsha(R/'ct/original-ct-neutral-leaves.jsonl'),'sourceOriginalNativeShiftRowsSHA256':fsha(R/'ct/original-ct-shift-recipes.jsonl'),'sourceCurrentWorldOutputTransported':False}
(OUT/'source-live-ct-raw-directory.bin').write_bytes(wire);(OUT/'source-live-ct-raw-directory-index.json').write_text(json.dumps(rows,separators=(',',':')));(OUT/'source-live-ct-static-shift-resources.json').write_text(json.dumps({'sourceStaticOriginalShiftResources':shiftRows,'sourceQualifiedStaticOriginalShiftRecipes':validRecipes},separators=(',',':')));(OUT/'proof.json').write_text(json.dumps(out,indent=2));print({k:v for k,v in out.items()if k not in ('sourceStaticDirectRootsByOriginalBehavior','sourceStaticShiftRootsByOriginalBehavior')})
