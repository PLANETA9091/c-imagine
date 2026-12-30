#!/usr/bin/env python3
"""Compare original actual native default item particle observations against target V54 model slots.
No source first-face heuristics; target proposal data only; no owner pack write."""
from pathlib import Path
import json,sys,hashlib,zipfile,io,collections
from PIL import Image
R=Path(sys.argv[1]).resolve();assert (R/'complete.json').exists()
A=Path(sys.argv[2]).resolve()
M=Path(sys.argv[3]).resolve()
P=Path(sys.argv[4]).resolve()
OUT=Path(sys.argv[5]).resolve();OUT.mkdir(exist_ok=False)
rows={}
for line in (R/'items.jsonl').open():
 a=json.loads(line)
 if a['type']=='item':
  assert a['item'] not in rows;rows[a['item']]=a
registry=json.load((A/'registry.json').open())['items'];assert set(rows)==set(registry) and len(rows)==len(registry)==3243
atlas={}
for line in (A/'atlas.jsonl').open():
 a=json.loads(line)
 if a['type']=='sprite':atlas[a['id']]=a
def sha(x):return hashlib.sha256(x).hexdigest()
def rgba(b):return Image.open(io.BytesIO(b)).convert('RGBA')
def equal_pixels(a,b):
 x,y=rgba(a),rgba(b);return x.size==y.size and x.tobytes()==y.tobytes()
counts=collections.Counter();gaps=[];verified={}
for l in (R/'sprites.jsonl').open():
 a=json.loads(l);s=a['sprite'];h=a['sourceImageSha256'];p=R/'sprites'/f'{h}.png';raw=p.read_bytes()
 assert sha(raw)==h
 if not a['stitchedNativeIdentity']:counts['not_stitched']+=1;gaps.append(a);continue
 if s not in atlas:counts['not_in_original_atlas']+=1;gaps.append(a);continue
 q=atlas[s];root=(A/'sprites'/f"{q['sheetSha256']}.png").read_bytes()
 if sha(raw)==q['sheetSha256']:counts['originalAtlasPngExact']+=1
 elif equal_pixels(raw,root):counts['originalAtlasDecodedRgbaExact']+=1
 else:counts['sourceAtlasMismatch']+=1;gaps.append({'itemSprite':a,'rootAtlas':q});continue
 assert a['sheet']==[q['sheetWidth'],q['sheetHeight']] and a['frame']==[q['frameWidth'],q['frameHeight']]
 assert a['uniqueNativeFrames']==q['uniqueNativeFrames']
 assert a.get('animation')==q.get('animation')
 verified[(s,h)]=a
status=collections.Counter(a['status'] for a in rows.values())
possible=[i for i,a in rows.items() if a.get('possibleContextSensitive')]
ctx=[i for i,a in rows.items() if a.get('observedDifferentSpriteContext')]
ctxGap=[i for i,a in rows.items() if a.get('contextProbeGap')]
food=[a for a in rows.values() if 'food' in a]
createFood=[a for a in food if a['item'].startswith('create:')]
mapping=json.load(M.open());allmodels=mapping['allItemModelToOriginalIds'];missing=mapping['missingSlotByModel'];missingAtlas=mapping['missingAtlasByModel'];foodmodels=mapping['sourceFoodModels']
def splitid(k):return k.split(':',1) if ':' in k else ('minecraft',k)
def modelname(m):
 n,v=splitid(m);return f'assets/{n}/models/{v}.json'
def texturepath(t):
 n,v=splitid(t);return f'assets/{n}/textures/{v}.png'
z=zipfile.ZipFile(P);names=set(z.namelist());modelcache={}
def model(m):
 path=modelname(m)
 if path not in modelcache:modelcache[path]=json.loads(z.read(path)) if path in names else {}
 return modelcache[path]
def texref(m,slot):
 seen=set();merged={};p=m
 while p and p not in seen:
  seen.add(p);a=model(p);merged={**a.get('textures',{}),**merged};p=a.get('parent')
 x=merged.get(slot);seen=set()
 while isinstance(x,str) and x.startswith('#'):
  if x in seen:return None
  seen.add(x);x=merged.get(x[1:])
 return x
def actual(i):
 a=rows.get(i)
 if not a:return {'status':'not_original_item_id'}
 if a['status']!='captured':return {'status':a['status'],'gap':a.get('gap')}
 k=(a['sprite'],a['sourceImageSha256'])
 if k not in verified:return {'status':'source_original_atlas_not_verified'}
 return {'status':'captured','sprite':a['sprite'],'sourceImageSha256':a['sourceImageSha256'],'possibleContextSensitive':a.get('possibleContextSensitive',False),'observedDifferentSpriteContext':a.get('observedDifferentSpriteContext',False),'frame':a['frame'],'sheet':a['sheet'],'animation':a.get('animation'),'food':a.get('food')}
def target_compare(m,i):
 a=actual(i);direct=model(m).get('textures',{}).get('particle');resolved=texref(m,'particle');out={'model':m,'sourceItem':i,'original':a,'targetDirectParticle':direct,'targetResolvedParticle':resolved}
 if a['status']!='captured':out['comparison']='source_unavailable';return out
 if not direct:out['comparison']='target_explicit_missing_slot';return out
 if not resolved:out['comparison']='target_unresolved_particle_alias';return out
 if texturepath(resolved) not in names:out['comparison']='target_texture_asset_not_in_pack';return out
 t=z.read(texturepath(resolved));src=(R/'sprites'/f"{a['sourceImageSha256']}.png").read_bytes()
 out['targetPngSHA256']=sha(t);out['sourceDecodedSize']=list(rgba(src).size);out['targetDecodedSize']=list(rgba(t).size)
 if sha(src)==sha(t):out['comparison']='exact_png'
 elif equal_pixels(src,t):out['comparison']='exact_decoded_rgba'
 else:
  out['comparison']='different_particle_pixels'
  x,y=rgba(src),rgba(t)
  if x.size==y.size:
   pairs=list(zip(x.getdata(),y.getdata()));out['differentPixels']=sum(u!=v for u,v in pairs);out['totalPixels']=len(pairs)
 return out
missingReport={}
for m,e in missing.items():
 ids=e.get('sourceIds') or [];o=[target_compare(m,i) for i in ids];identities={x['original'].get('sourceImageSha256') for x in o if x['original']['status']=='captured'}
 missingReport[m]={'sourceIds':ids,'observations':o,'singleCertifiedDefaultSprite':len(identities)==1 and len(o)>0 and all(x['original']['status']=='captured' for x in o),'distinctNativeSpriteHashes':len(identities)}
atlasReport={}
for m,e in missingAtlas.items():
 atlasReport[m]={'sourceIds':e.get('sourceIds',[]),'missingAtlasTextures':e.get('missingTextures',[]),'observations':[target_compare(m,i) for i in e.get('sourceIds',[])]}
foodsReport={id:target_compare(m,id) for id,m in foodmodels.items()}
allCreateFoods=[]
for x in createFood:
 i=x['item'];ms=[m for m,ids in allmodels.items() if i in ids]
 allCreateFoods.append({'source':actual(i),'item':i,'targetModels':[target_compare(m,i) for m in ms]})
report={'rows':len(rows),'registryIdsExact':True,'sourceStatuses':status,'sourceAtlasVerification':counts,'sourceAtlasGaps':gaps,'possibleContextSensitiveItems':possible,'observedContextDifferentItems':ctx,'contextProbeGapItems':ctxGap,'foodItems':len(food),'createFoodItems':len(createFood),'mappedMissingParticleSlots':sum(bool(x['sourceIds']) for x in missingReport.values()),'certifiedSingleDefaultSpriteMissingSlots':sum(x['singleCertifiedDefaultSprite'] for x in missingReport.values()),'missingSlots':missingReport,'missingAtlasModels':atlasReport,'fiveFoodComparison':foodsReport,'allNativeCreateFoodComparison':allCreateFoods,'targetPackSHA1':hashlib.sha1(P.read_bytes()).hexdigest(),'actualRuntimeVariantComplete':False}
(OUT/'verified-item-particle-coverage.json').write_text(json.dumps(report,indent=2))
summary={k:report[k] for k in ['rows','registryIdsExact','sourceStatuses','sourceAtlasVerification','foodItems','createFoodItems','mappedMissingParticleSlots','certifiedSingleDefaultSpriteMissingSlots','targetPackSHA1']}
summary['contextDifferent']=len(ctx);summary['contextProbeGap']=len(ctxGap);summary['possibleContextSensitive']=len(possible);summary['fiveFoodComparison']={i:(a['comparison'],a['original'].get('sprite'),a.get('targetResolvedParticle'),a.get('differentPixels')) for i,a in foodsReport.items()};summary['missingAtlasModelCompareCounts']=collections.Counter(x['comparison'] for r in atlasReport.values() for x in r['observations'])
(OUT/'summary.json').write_text(json.dumps(summary,indent=2));print(json.dumps(summary,indent=2))
