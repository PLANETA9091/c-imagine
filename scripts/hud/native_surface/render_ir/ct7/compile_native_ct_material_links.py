#!/usr/bin/env python3
"""Bind each immutable native neutral leaf q to original fallback material and
original static CT shift sheet using actual original sprite+face shift recipe.
No chosen CT tile or source world quad supplied. Current source q bounds/
source pixel digest matched independent original source native atlas."""
import pathlib,json,collections,hashlib,sys
import argparse
P=argparse.ArgumentParser(description=__doc__)
for n in ('native-run','root-profile','shift-proof','native-atlas','out'):
 P.add_argument('--'+n,type=pathlib.Path,required=True)
a=P.parse_args();R=a.native_run;G=a.root_profile;C=a.shift_proof;U=a.native_atlas;OUT=a.out;OUT.mkdir(exist_ok=False)
read=lambda p:json.load(open(p));rows=lambda p:[json.loads(s)for s in p.open()];sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
roots=read(G/'source-root-program-directory.json');resources=read(C/'source-live-ct-static-shift-resources.json');shifts=resources['sourceStaticOriginalShiftResources'];recipes={r['sourceRecipeIndex']:{(x['sourceOriginalSprite'],x['sourceNominalDirection']):x['sourceShiftResourceIndex']for x in r['sourceStaticOriginalSpriteDirectionResources']}for r in resources['sourceQualifiedStaticOriginalShiftRecipes']}
leaves={x['sourceChildId']:x for x in rows(R/'source-current-original-ct-inner-leaves.jsonl')};atlas=rows(U/'atlas.jsonl')
from PIL import Image
import struct
atlasBy={x['id']:x for x in atlas if x.get('type')=='sprite'};materialCache={}
def verify_original(q):
 name=q['sprite'];a=atlasBy[name];k=(name,q['sourceSpriteResourceIdentity'])
 if k not in materialCache:
  p=U/'sprites'/(a['sheetSha256']+'.png');assert sha(p)==a['sheetSha256']
  assert struct.unpack('<4I',struct.pack('<4f',*a['bounds']))==tuple(q['atlasBoundsBits'])
  with Image.open(p)as im:
   rgba=im.convert('RGBA');assert rgba.size==(a['sheetWidth'],a['sheetHeight'])
   if len(a['uniqueNativeFrames'])!=1 or len(q['sourceNativeFrameIndices'])!=1: raise ValueError('animated native source sprite requires shared animation program')
   assert hashlib.sha256(rgba.tobytes()).hexdigest()==next(iter(q['sourceNativeFrameRGBAHashes'].values()))
  materialCache[k]=True
 return a
def target(s,q):
 a=atlasBy[s['sourceTargetSprite']['resource']];p=U/'sprites'/(a['sheetSha256']+'.png');assert sha(p)==a['sheetSha256']==s['sourceOriginalTargetPriorNativeAtlasResourceSHA256'];assert struct.unpack('<4I',struct.pack('<4f',*a['bounds']))==tuple(s['sourceTargetSprite']['boundsBits'])
 if len(a['uniqueNativeFrames'])!=1 or max(a['sheetWidth'],a['sheetHeight'])>128:raise ValueError('original target animated or beyond source page material profile')
 assert a['sheetWidth']==a['sheetHeight'] and a['sheetWidth']%s['sourceOriginalSheetSize']==0
 assert tuple(q['atlasBoundsBits'])==tuple(s['sourceOriginalSprite']['boundsBits'])
 return a
programs={};good=[];bad=[]
for r in roots:
 if not r['mode']or not r['recipe']:continue
 try:
  recipe=recipes[r['recipe']];leafIDs=[]
  for leafid in r['leafIDs']:
   key=(leafid,r['recipe'])
   if key not in programs:
    l=leaves[leafid];mats=[];mi={};qrows=[]
    def mat(key,row):
     if key not in mi:mi[key]=len(mats);mats.append(row)
     return mi[key]
    for b in sorted(l['sourceNeutralBuckets'],key=lambda x:6 if x['sourceDirectionOrdinal']<0 else x['sourceDirectionOrdinal']):
     for q in b['quads']:
      if q['tintIndex']!=-1:raise ValueError('original native tint requires separate source color program')
      a=verify_original(q);f=mat(('base',q['sprite']),{'kind':'ordinary','sprite':q['sprite'],'sourcePriorNativeAtlasSHA256':a['sheetSha256'],'width':a['sheetWidth'],'height':a['sheetHeight']})
      m=f;idx=recipe.get((q['sprite'],q['face']))
      if idx:
       s=shifts[idx-1];assert s['sourceOriginalSprite']['resource']==q['sprite'];tt=target(s,q);m=mat(('shift',idx),{'kind':'original_ct_shift_sheet','sprite':tt['id'],'sourcePriorNativeAtlasSHA256':tt['sheetSha256'],'width':tt['sheetWidth'],'height':tt['sheetHeight'],'sourceNativeCTSheetSize':s['sourceOriginalSheetSize']})
      qrows.append({'sourceOriginalQuadIdentity':q['sourceQuadResourceIdentity'],'sourceOrdinal':len(qrows),'sourceNativeBucket':q['bucket'],'sourceNominalFace':q['face'],'sourceOriginalFallbackLocalMatQ46':f,'sourceCTEligibleLocalMatQ44':m})
    if len(mats)>192:raise ValueError('original leaf material count beyond generic resident bank')
    programs[key]={'sourceLeafIdentity':leafid,'sourceShiftRecipeIndex':r['recipe'],'sourceNativeMaterialRows':mats,'sourceQMaterialBinding':qrows,'sourceNeutralOriginalLeafAO':l['sourceModelAmbientOcclusion'],'sourceOriginalLayerPolicy':l['sourceRenderLayerPolicy']}
   leafIDs.append(key)
  good.append({'sourceRawState':r['raw'],'sourceRoot':r['root'],'sourceMode':r['mode'],'sourceLeafProgramKeys':[list(x)for x in leafIDs]})
 except (AssertionError,ValueError,KeyError)as e:bad.append({'sourceRawState':r['raw'],'reason':str(e)or 'original source resource digest/geometry crosswalk mismatch'})
used={tuple(x)for r in good for x in r['sourceLeafProgramKeys']};programs={k:v for k,v in programs.items()if k in used};dest=OUT/'source-neutral-leaf-material-programs.jsonl';dest.write_text(''.join(json.dumps(programs[k],separators=(',',':'))+'\n'for k in sorted(programs)));(OUT/'source-root-material-bindings.json').write_text(json.dumps(good,separators=(',',':')));(OUT/'source-refusals.json').write_text(json.dumps(bad,indent=2))
proof={'sourceRegistrySHA256':'a1b1eddc6f9a308cd1581daec40f0d7a2b654c352a90c910b609767cd96131f5','sourceCurrentNeutralLeafRowsSHA256':sha(R/'source-current-original-ct-inner-leaves.jsonl'),'sourceOriginalQualifiedStaticRecipeSHA256':sha(C/'source-live-ct-static-shift-resources.json'),'sourceActualRawRootsMaterialProgramsLinked':len(good),'sourceDistinctNativeLeafRecipePrograms':len(programs),'sourceOriginalNeutralQMaterialBindings':sum(len(v['sourceQMaterialBinding'])for v in programs.values()),'sourceOriginalShiftedQBindings':sum(q['sourceCTEligibleLocalMatQ44']!=q['sourceOriginalFallbackLocalMatQ46']for v in programs.values()for q in v['sourceQMaterialBinding']),'sourceOriginalCurrentSpriteDigestsVerified':len(materialCache),'sourceRefusedRoots':len(bad),'sourceNoCurrentSelectedOutputTransported':True,'sourceProgramsSHA256':sha(dest)}
(OUT/'proof.json').write_text(json.dumps(proof,indent=2));print(proof);print(collections.Counter(x['reason']for x in bad))
