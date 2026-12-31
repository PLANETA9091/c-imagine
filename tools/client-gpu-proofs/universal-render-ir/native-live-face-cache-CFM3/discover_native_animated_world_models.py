#!/usr/bin/env python3
"""Automatically discover original static native world model resources using
actual native atlas animated sprites/ticker schedules. No per-mod rendering
rules. Candidate selection is not actual source world acceptance; fresh
private original source fixture must bind runtime model and ticker phase.
"""
import argparse,collections,hashlib,json,math,struct
from pathlib import Path
Q=struct.Struct('>I4Bi36I')
BASE=192
def L(p):return json.loads(Path(p).read_text())
def fh(p):
 h=hashlib.sha256()
 with Path(p).open('rb') as f:
  for b in iter(lambda:f.read(1<<20),b''):h.update(b)
 return h.hexdigest()
def need(x,m):
 if not x:raise ValueError(m)
def main():
 a=argparse.ArgumentParser()
 for k in ('baseRaw','baseStates','baseBank','shapeCensus','atlas','tickerRun','spriteSchedules','nativeStaticModelProof','out'):a.add_argument(k,type=Path)
 p=a.parse_args();manifest=L(p.baseBank/'manifest.json')
 need(fh(p.baseRaw/'quad-raw.bin')==manifest['sourceReceipt']['quad-raw.bin'],'original native base raw geometry hash')
 sprites={s['nativeSpriteId']:s for s in L(p.baseBank/'sprites.json')}
 schedule={x['sourceSprite']:x for x in L(p.spriteSchedules)}
 atlas={}
 for line in p.atlas.open():
  x=json.loads(line)
  if x.get('type')=='sprite' and x['atlas']=='minecraft:textures/atlas/blocks.png':atlas[x['id']]=x
 # Actual native ticker source schedule captured in original native renderer;
 # only authentic source sprite instances with exact verified atlas GPU pixels
 # and original original material sheet identity admitted.
 tickerProof=L(p.tickerRun/'verification/proof.json');bad={x['sourceSprite']for x in tickerProof['sourceMismatchingFrames']}
 nativeTicker={}
 for f in sorted(p.tickerRun.glob('frame-*.json')):
  d=L(f)
  for r in d['actualSourceRows']:
   if 'refusal'in r or r['sourceSprite']in bad:continue
   n=r['sourceSprite'];rec={k:r[k]for k in ('sourceSprite','sourceAtlas','sourceNativeSequence','sourceInterpolate','sourceFrameRowSize','sourceFrameSize','sourceOriginalSheetSha256')}
   need(nativeTicker.setdefault(n,rec)==rec,'actual original source native schedule changed')
 animated={}
 for i,s in sprites.items():
  n=s['name'];t=nativeTicker.get(n);e=atlas.get(n);b=schedule.get(n)
  if not t or not e or not b or b['scheduleId']==0 or len({q['index']for q in t['sourceNativeSequence']})<=1:continue
  need(t['sourceOriginalSheetSha256']==e['sheetSha256']==b['sourceSheetSha256'] and t['sourceFrameSize']==[e['frameWidth'],e['frameHeight']]==b['frameSize'],'original source material schedule sheet mismatch')
  animated[i]=dict(t,sourceNativeSpriteId=i,sourceDenseMaterialSlot=s['denseSlot'],sourceScheduleId=b['scheduleId'],sourceAtlasBoundsBits=s['originalAtlasBoundsBits'],sourceCycleTicks=sum(x['time']for x in t['sourceNativeSequence']),sourceUniqueNativeFrameIndices=sorted({x['index']for x in t['sourceNativeSequence']}))
 raw=(p.baseRaw/'quad-raw.bin').read_bytes();refs=(p.baseRaw/'model-quad-ids.symbols').read_bytes()
 quads=list(Q.iter_unpack(raw));animatedQuad={i for i,q in enumerate(quads)if q[0]in animated};modelCandidates={}
 for m in L(p.baseRaw/'models.json'):
  n=m['quadCount']
  if not 0<n<=64:continue
  ids=[]
  for j in range(n):
   a0,b0,c0=refs[m['quadIndexOffset']+3*j:m['quadIndexOffset']+3*(j+1)];ids.append(a0*BASE*BASE+b0*BASE+c0)
  a=[i for i in ids if i in animatedQuad]
  if not a:continue
  if not all(quads[i][3] in (0,1,2)and quads[i][5]==-1 for i in ids):continue
  bySprite=collections.Counter(quads[i][0]for i in a)
  modelCandidates[m['geometrySha']]={'geometrySha':m['geometrySha'],'neutralQuadIds':ids,'sourceNeutralQuadCount':n,'animatedQuads':len(a),'animatedNativeSpriteIds':dict(bySprite),'sourceNativeLayerOrdinals':sorted({quads[i][3]for i in ids})}
 classes={x['sourceRuntimeModelClass']:x['sourceModelClassSha256']for x in L(p.nativeStaticModelProof)}
 candidates={}
 for line in p.baseStates.open():
  s=json.loads(line)
  if s.get('type')!='state' or not s.get('baseModel')or s['shape']!='MODEL' or s['blockEntity']or s['fluid']or s['modelClass']not in classes or s['differsBetweenSeeds']or s['baseGeometry0']!=s['baseGeometry1']:continue
  m=modelCandidates.get(s['baseGeometry0'])
  if m:candidates[s['nativeId']]=dict(m,sourceState=s['canonical'],sourceNativeId=s['nativeId'],sourceNativeModelClass=s['modelClass'],sourceNativeModelClassSha256=classes[s['modelClass']])
 # Actual original native base shape/optical facts are candidates only;
 # their current live world shape/state must be read back in source fixture.
 for line in p.shapeCensus.open():
  q=json.loads(line);i=q.get('nativeId')
  if i not in candidates:continue
  c=candidates[i];c.update({k:q[k]for k in ('air','blockEntity','hasFluid','hasOffsetFunction','canOcclude','fullCollision','lightEmission','shadeBrightnessBits','lightBlock')})
 candidates=[c for c in candidates.values()if 'air'in c and not c['air']and not c['blockEntity']and not c['hasFluid']and not c['hasOffsetFunction']]
 # Automatic deterministic ranking: complete animated face coverage, few
 # native quads, ordinary nonemissive full collision, distinguish original
 # interpolated versus discrete native schedule. Non-vanilla prioritized,
 # not per-mod rendering. Prefer one sprite/material per candidate.
 def score(c,interp):
  aspr=[animated[int(k)]for k in c['animatedNativeSpriteIds']]
  return (0 if c['sourceState'].split(':',1)[0]!='minecraft'else 1,
          0 if all(x['sourceInterpolate']==interp for x in aspr)else 1,
          0 if c['fullCollision']else 1,
          0 if c['lightEmission']==0 else 1,
          c['sourceNeutralQuadCount']-c['animatedQuads'],
          len(aspr),c['sourceNeutralQuadCount'],
          min(x['sourceCycleTicks']for x in aspr),c['sourceNativeId'])
 chosen=[];names=set()
 for interp in (False,True):
  ranked=sorted((c for c in candidates if any(animated[int(i)]['sourceInterpolate']==interp for i in c['animatedNativeSpriteIds'])),key=lambda c:score(c,interp))
  for c in ranked:
   ns=c['sourceState'].split('[',1)[0];sp=set(c['animatedNativeSpriteIds'])
   if ns in names or any(sp&set(z['animatedNativeSpriteIds'])for z in chosen):continue
   chosen.append(c);names.add(ns);break
 need(chosen,'original actual animated source native static model candidates unavailable')
 for c in chosen:c['sourceAnimatedSpriteFacts']=[animated[int(i)]for i in sorted(c['animatedNativeSpriteIds'])]
 result={'schema':'cim.native-source-animated-world-discovery.v1','sourceRegistrySHA256':manifest['nativeRegistry'],'sourceBaseGeometrySha256':manifest['files']['geometry.u24'],'sourceNativeQuadBankSHA256':manifest['sourceReceipt']['quad-raw.bin'],'sourceNativeTickerProofSHA256':fh(p.tickerRun/'verification/proof.json'),'sourceNativeSpriteScheduleSHA256':fh(p.spriteSchedules),'sourceNativeStaticClassProofSHA256':fh(p.nativeStaticModelProof),'actualNativeAnimatedSpritesWithBaseQuads':len(animated),'sourceNativeAnimatedQuadIds':len(animatedQuad),'originalNeutralModelCandidates':len(modelCandidates),'nativeStaticBlockStateCandidates':len(candidates),'sourceRuntimeWorldVerificationRequired':True,'chosen':chosen,'rankedCandidatesSummary':[dict(c,sourceAnimatedSpriteFacts=[animated[int(i)]['sourceSprite']for i in c['animatedNativeSpriteIds']])for c in sorted(candidates,key=lambda c:score(c,False))[:60]]}
 p.out.write_text(json.dumps(result,indent=2)+'\n')
 print(json.dumps({k:v for k,v in result.items()if k!='rankedCandidatesSummary'},indent=2))
if __name__=='__main__':main()
