#!/usr/bin/env python3
"""Bind all original random shift candidates and source neutral q resources.
No source-selected random result. Requires separate source translucent lane."""
import argparse,pathlib,json,hashlib,struct,collections
from PIL import Image
P=argparse.ArgumentParser(description=__doc__)
for n in ('native-run','root-profile','native-atlas','out'):P.add_argument('--'+n,type=pathlib.Path,required=True)
a=P.parse_args();a.out.mkdir(exist_ok=False);Q=a.native_run;L=a.root_profile;U=a.native_atlas;load=lambda p:json.load(open(p));sha=lambda b:hashlib.sha256(b).hexdigest();rows=lambda p:[json.loads(s)for s in p.open()]
G=load(Q/'source-current-original-ct-nested-graph.json');leaves={x['sourceChildId']:x for x in rows(Q/'source-current-original-ct-inner-leaves.jsonl')};types={x['sourceNativeStatePlusOne']:x for x in rows(Q/'source-current-original-ct-type-bindings.jsonl')};lists={x['sourceBehaviorClass']:x for p in Q.glob('source-native-ordered-random-shift-list-*.json')if(x:=load(p))};atlas={x['id']:x for x in rows(U/'atlas.jsonl')if x.get('type')=='sprite'};roots=load(L/'source-root-program-directory.json');programs={};admitted=[];sourceHashes=set();maxq=0;oracleRoots=[]
def atlasrow(sprite):
 n=sprite['resource'];r=atlas[n];assert struct.unpack('<4I',struct.pack('<4f',*r['bounds']))==tuple(sprite['boundsBits']);b=(U/'sprites'/(r['sheetSha256']+'.png')).read_bytes();assert sha(b)==r['sheetSha256']and len(r['uniqueNativeFrames'])==1;return r
for x in roots:
 if x['recipe']:continue
 raw=x['raw'];t=types[raw];rr=lists[t['sourceBehaviorClass']];assert rr['sourceBehaviorClassSHA256']==t['sourceBehaviorClassSHA256']and not rr['sourceRandomSelectionInvoked'];c=rr['sourceOriginalOrderedCandidates'];assert len(c)==4
 src=[v['sourceOriginalSprite']for v in c];assert all(v==src[0]for v in src);assert atlasrow(src[0])
 target=[atlasrow(v['sourceTargetSprite'])for v in c];assert all(v['sourceOriginalShiftEnumOrdinal']==7 for v in c);assert all(z['sheetWidth']==z['sheetHeight']==64 for z in target)
 root=G['sourceObjectNodes'][str(x['root'])];assert root['operator']in('ordered_weighted_child','ordered_selector_children_reseed');st=G['sourceNativeStateRoots'][str(raw)];mask=0 if root['operator']=='ordered_weighted_child'else st['sourceStaticNativeSelectorCacheMasks'][str(x['root'])][0]
 children=[]
 for child in root['orderedChildren']:
  l=leaves[child['sourceChildId']];b=sorted(l['sourceNeutralBuckets'],key=lambda x:6 if x['sourceDirectionOrdinal']<0 else x['sourceDirectionOrdinal']);children.append({'sourceLeafId':child['sourceChildId'],'weight':child.get('weight',0),'bucketNominalFaces':[[v['faceOrdinal']for v in z['quads']]for z in b]})
 oracleRoots.append({'sourceRawState':raw,'weighted':root['operator']=='ordered_weighted_child','rawMask':mask,'children':children})
 qcount=0;keys=[]
 for id in x['leafIDs']:
  l=leaves[id];assert {z['nativeChunkLayerOrdinal']for z in l['sourceRepresentativeNativeLayers']}=={3};qcount+=l['sourceNeutralQuadCount'];key=(id,t['sourceBehaviorClass'])
  if key not in programs:
   mats=[];mi={};qs=[]
   # For dynamic source q, all four ordered target sheets contiguous local refs.
   def material(key,row):
    if key not in mi:mi[key]=len(mats);mats.append(row)
    return mi[key]
   for b in sorted(l['sourceNeutralBuckets'],key=lambda x:6 if x['sourceDirectionOrdinal']<0 else x['sourceDirectionOrdinal']):
    for q in b['quads']:
     assert q['tintIndex']==-1;ar=atlasrow({'resource':q['sprite'],'boundsBits':q['atlasBoundsBits']});assert len(q['sourceNativeFrameIndices'])==1
     if q['sourceSpriteResourceIdentity']not in sourceHashes:
      with Image.open(U/'sprites'/(ar['sheetSha256']+'.png'))as im:assert sha(im.convert('RGBA').tobytes())==next(iter(q['sourceNativeFrameRGBAHashes'].values()))
      sourceHashes.add(q['sourceSpriteResourceIdentity'])
     f=material(('base',q['sprite']),{'kind':'ordinary','sprite':q['sprite'],'sourcePriorNativeAtlasSHA256':ar['sheetSha256'],'width':ar['sheetWidth'],'height':ar['sheetHeight']});m=f;draw=q['faceOrdinal']>=2
     if draw and q['sprite']==src[0]['resource']:
      m=material(('random',0),{'kind':'original_ct_shift_sheet','sprite':target[0]['id'],'sourcePriorNativeAtlasSHA256':target[0]['sheetSha256'],'width':target[0]['sheetWidth'],'height':target[0]['sheetHeight'],'sourceNativeCTSheetSize':4})
      for j in range(1,4):
       idx=material(('random',j),{'kind':'original_ct_shift_sheet','sprite':target[j]['id'],'sourcePriorNativeAtlasSHA256':target[j]['sheetSha256'],'width':target[j]['sheetWidth'],'height':target[j]['sheetHeight'],'sourceNativeCTSheetSize':4});assert idx==m+j
     qs.append({'sourceOriginalQuadIdentity':q['sourceQuadResourceIdentity'],'sourceOrdinal':len(qs),'sourceNativeBucket':q['bucket'],'sourceNominalFace':q['faceOrdinal'],'sourceOriginalFallbackLocalMatQ46':f,'sourceCTRandomCandidateFirstLocalMatQ44':m,'sourceNativeRandomDrawIfCTContextPresent':draw})
   programs[key]={'sourceLeafIdentity':id,'sourceOriginalBehaviorClass':t['sourceBehaviorClass'],'sourceNativeMaterialRows':mats,'sourceQMaterialBinding':qs}
  keys.append(list(key))
 maxq=max(maxq,qcount);admitted.append({'sourceRawState':raw,'sourceRootId':x['root'],'sourceNativeLayerOrdinal':3,'sourceRootOperator':root['operator'],'sourceRawSelectorMask':mask,'sourceOrderedLeafProgramKeys':keys,'sourceAllCandidateQCount':qcount})
assert maxq<=32 # client two-bit choices fit a single pair of flat words
b=''.join(json.dumps(programs[k],separators=(',',':'))+'\n'for k in sorted(programs)).encode();(a.out/'source-neutral-random-leaf-programs.jsonl').write_bytes(b);(a.out/'source-raw-random-root-bindings.json').write_text(json.dumps(admitted,separators=(',',':')))
proof={'sourceActualRandomRootPrograms':len(admitted),'sourceDistinctNativeNeutralRandomLeafPrograms':len(programs),'sourceOriginalNeutralQBindings':sum(len(v['sourceQMaterialBinding'])for v in programs.values()),'sourceNativeRandomShiftEligibleQs':sum(q['sourceOriginalFallbackLocalMatQ46']!=q['sourceCTRandomCandidateFirstLocalMatQ44']for v in programs.values()for q in v['sourceQMaterialBinding']),'sourceMaxAllCandidateQPerRoot':maxq,'sourceClientPackedChoiceBitsMax':2*maxq,'sourceCurrentNativeOriginalSpriteDigestsVerified':len(sourceHashes),'sourceNativeTranslucentLayerOnly':True,'sourceCurrentRandomChoicesTransported':False,'sourceRandomProgramsSHA256':sha(b)}
(a.out/'source-random-ct-graph-input.json').write_text(json.dumps(oracleRoots,separators=(',',':')));(a.out/'proof.json').write_text(json.dumps(proof,indent=2));print(proof)
