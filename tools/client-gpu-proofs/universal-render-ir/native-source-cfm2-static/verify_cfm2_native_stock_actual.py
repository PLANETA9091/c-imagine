#!/usr/bin/env python3
"""Compare actual CFM2 private stock native screenshots, independently
projected source raw ROI masks, and ORIGINAL source temporal repeat control.
Source stable pixels defined exclusively by original source frames and exact
original raw native mesh/context repeats (not target match). No image edits.
"""
import argparse,collections,hashlib,json,struct
from pathlib import Path
import numpy as np
from PIL import Image
PHASES=('baseline','state-edit','neighbor-edit','diagonal-edit','restore')
def sha(b):return hashlib.sha256(b).hexdigest()
def L(p):return json.loads(Path(p).read_text())
def need(x,m):
 if not x:raise ValueError(m)
def inner(m):
 z=m.copy()
 for y in range(-2,3):
  for x in range(-2,3):z &= np.roll(np.roll(m,y,axis=0),x,axis=1)
 z[:2,:]=False;z[-2:,:]=False;z[:,:2]=False;z[:,-2:]=False
 return z
def metric(a,b,m):
 d=np.abs(a-b);return {'pixels':int(m.sum()),'exactPixels':int((m&np.all(d==0,axis=2)).sum()),'MAE':float(d[m].mean())if m.any()else None,'maxChannel':int(d[m].max())if m.any()else None}
def main():
 ap=argparse.ArgumentParser()
 for k in ('sourceRun','pageReceipt','masks','stockRun','out'):ap.add_argument(k,type=Path)
 p=ap.parse_args();d=L(p.pageReceipt);wanted={tuple(x)for x in d['positions']};src={};target={};visual={};stable={};result=[]
 for phase in PHASES:
  sp=p.sourceRun/(phase+'.png');tp=sorted(p.stockRun.glob('*-'+phase+'-settled.png'));need(len(tp)==1,'actual stock settled source phase screenshot missing/ambiguous')
  s=np.asarray(Image.open(sp).convert('RGB')).astype(np.int16);t=np.asarray(Image.open(tp[0]).convert('RGB')).astype(np.int16);need(s.shape==t.shape,'actual source/stock screenshot dimension mismatch')
  ctx=L(p.sourceRun/(phase+'-native-context.json'));rows=ctx['samples']+ctx['vanillaNeighborSamples'];src[phase]=s;target[phase]=t;vis={}
  metrics=[]
  for i,q in enumerate(rows):
   pos=tuple(q['sourcePosition'])
   if pos not in wanted:continue
   mask=np.load(p.masks/(phase+'-instance-'+str(i)+'-mask.npy'));face=np.load(p.masks/(phase+'-source-actual-visible-face.npy'));need(mask.shape==s.shape[:2],'source projected mask dimension')
   # Actual original native vertex source raw payload: ignore ONLY unused high
   # padding byte in packed normal, preserve exact native normal xyz low24.
   native=[]
   for layer in q['sourceLayers']:
    mesh=(p.sourceRun/layer['meshFile']).read_bytes();need(sha(mesh)==layer['meshSha256'],'actual native final source mesh checksum')
    native.extend(tuple(v[:7])+(v[7]&0xffffff,)for v in struct.iter_unpack('<8I',mesh))
   nativeBits=b''.join(struct.pack('<8I',*v)for v in native)
   rawOpt=json.dumps(q['sourceOpticalContext'],sort_keys=True,separators=(',',':')).encode()
   vis[pos]={'mask':mask,'nativeState':q['sourceNativeId'],'nativeMeshSemanticSHA':sha(nativeBits),'rawOpticalSHA':sha(rawOpt),'face':face}
   metrics.append({'position':pos,'sourceNativeStateID':q['sourceNativeId'],'actualSourceVsStock':metric(s,t,mask),'actualSourceVsStockInterior2px':metric(s,t,inner(mask)),'actualNativeFinalMeshSemanticSHA':sha(nativeBits),'sourceRawOpticalSHA':sha(rawOpt),'perNativeFace':[{ 'nominalFace':int(f),**metric(s,t,mask&(face==f))}for f in np.unique(face[mask]) ]})
  visual[phase]=vis
  result.append({'phase':phase,'actualSourceScreenshotSHA256':sha(sp.read_bytes()),'actualStockScreenshotSHA256':sha(tp[0].read_bytes()),'actualSourceVsStockFullFrame':metric(s,t,np.ones(s.shape[:2],bool)),'sourceModelMasks':metrics})
 repeat=[]
 for pos in sorted(wanted):
  same=[k for k in PHASES if (visual[k][pos]['nativeMeshSemanticSHA'],visual[k][pos]['rawOpticalSHA'],visual[k][pos]['nativeState'])==(visual['baseline'][pos]['nativeMeshSemanticSHA'],visual['baseline'][pos]['rawOpticalSHA'],visual['baseline'][pos]['nativeState'])]
  need('restore'in same,'actual original final restore raw native source facts not exact')
  joint=np.logical_and.reduce([visual[k][pos]['mask']for k in same]);sourceStable=joint.copy()
  for k in same:sourceStable &= np.all(src[k]==src['baseline'],axis=2)
  repeat.append({'position':pos,'sourceOriginalRawRepeatPhases':same,'jointOriginalModelMaskPixels':int(joint.sum()),'originalSourceStablePixels':int(sourceStable.sum()),'originalSourceUnstablePixelsExcludedByOriginalOnly':int((joint&~sourceStable).sum()),'actualOriginalBaselineVsRestore':metric(src['baseline'],src['restore'],joint),'actualStockBaselineVsRestore':metric(target['baseline'],target['restore'],joint),'sourceStableActualParityByPhase':[{'phase':k,**metric(src[k],target[k],sourceStable)}for k in same],'sourceVariancePerOriginalNominalFace':[{'nominalFace':int(f),**metric(src['baseline'],src['restore'],joint&(visual['baseline'][pos]['face']==f))}for f in np.unique(visual['baseline'][pos]['face'][joint])]})
  np.save(p.out.with_name('source-stable-'+str(visual['baseline'][pos]['nativeState'])+'.npy'),sourceStable)
 # Exact original raw source candidate masks change only from native source
 # geometry/occluders; report separate target model interior differences.
 updates=[]
 for old,new in zip(PHASES,PHASES[1:]):
  row={'from':old,'to':new,'actualStockChangesByModel':[]}
  for pos in sorted(wanted):
   # Same candidate model ROI union; source geometry physically occluded
   # by unrelated source original cells excluded, no full-scene claim.
   m=visual[old][pos]['mask']|visual[new][pos]['mask']
   row['actualStockChangesByModel'].append({'position':pos,**metric(target[old],target[new],m)})
  updates.append(row)
 rec={'scope':'Actual original native source and stock target screenshot measurements. Source original geometry/alpha mask diagnostic only; conservative nearer unrelated source cells excluded. Original source-stable subset exclusively defined by actual source repeated raw native mesh/optics and original actual screenshots, not stock output. No full scene parity or independent physical gameplay claim.','sourceModelWorldDataTransportScope':'raw source cells + immutable neutral original geometry/resource facts','phases':result,'originalSourceTemporalRepeatControl':repeat,'actualStockVisualPhaseUpdates':updates}
 p.out.write_text(json.dumps(rec,indent=2)+'\n');print({k:v for k,v in rec.items()if k not in ('phases','actualStockVisualPhaseUpdates')})
if __name__=='__main__':main()
