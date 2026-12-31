#!/usr/bin/env python3
"""Bind a source-generated client selector index to actual immutable source
neutral BakedQuad corners and one original source atlas sheet; no captured
per-world quad/material variant used as a rendering input.
"""
import argparse,json,struct,hashlib
from pathlib import Path
Q=struct.Struct('>I4Bi36I')
def l(p):return json.loads(Path(p).read_text())
def f32(x):return struct.unpack('>f',struct.pack('>f',x))[0]
def F(b):return struct.unpack('>f',struct.pack('>I',b&0xffffffff))[0]
def B(f):return struct.unpack('>I',struct.pack('>f',f))[0]
def need(c,m):
 if not c:raise ValueError(m)
def sha(p):return hashlib.sha256(Path(p).read_bytes()).hexdigest()
def local(uv,lo,hi):return f32(f32(uv-lo)/f32(hi-lo))
def transform(uv,original,target,tile,sheet,axis):
 v=local(uv,original[axis],original[axis+2]);t=tile%sheet if axis==0 else tile//sheet
 q=f32(f32(v+f32(t))/f32(sheet))
 return f32(target[axis]+f32(f32(target[axis+2]-target[axis])*q)),q
def main():
 a=argparse.ArgumentParser()
 for name in ('run','selectorReceipt','uvMethodFacts','baseRaw','stateCensus','nativeSprites','atlasCensus','materialSlots','out'):a.add_argument(name,type=Path)
 p=a.parse_args();sel=l(p.selectorReceipt);facts=l(p.uvMethodFacts);grid=facts['sheetSize']
 phases=('baseline','state-edit','neighbor-edit','diagonal-edit','restore')
 states=[];scene=None
 for name in phases:
  x=l(p.run/(name+'-native-context.json'));states.append(x)

 # Source resource/runtime binding is already the actual selector proof;
 # identify original sample by source caller class SHA, no mod/block name.
 cs=sel['actualSourceVisibilityGateProof']['sourceCallerClassSha256'];matches=[s for s in states[0]['samples']if s['sourceLayers'] and s['sourceLayers'][0]['actualSourceModelBinding']['sourceClassResourceSha256']==cs]
 # Other models sharing source caller may exist; require actual native
 # resource snapshot enum/type/shift raw source class witness for same root.
 binding=l(p.run/'baseline-resource-snapshot.json')
 ids=[]
 for x in binding['actualSourceResourceGraphs']:
  g=x['sourceResourceGraph'];ob=g['objects']
  if not g['roots']:continue
  if any(v['sourceClassResourceSha256']==facts['sourceShiftClassSha256']for v in ob.values()) and any(v['sourceClassResourceSha256']==facts['sourceTypeRuntimeClassSha256']for v in ob.values()):ids.append(x['sourceNativeId'])
 matches=[s for s in matches if s['sourceNativeId']in ids];need(len(matches)==1,'ambiguous actual source caller/material binding')
 s0=matches[0];pos=tuple(s0['sourcePosition']);nid=s0['sourceNativeId']
 state=next(x for x in map(json.loads,p.stateCensus.open())if x.get('nativeId')==nid)
 need(state['baseModel'] and not state['differsBetweenSeeds'] and state['baseGeometry0']==state['baseGeometry1'],'source neutral seed binding unsupported')
 models=l(p.baseRaw/'models.json');ms=[(i,x)for i,x in enumerate(models)if x['geometrySha']==state['baseGeometry0']];need(len(ms)==1,'unknown original source neutral model')
 modelslot,model=ms[0];raw=(p.baseRaw/'quad-raw.bin').read_bytes();refs=(p.baseRaw/'model-quad-ids.symbols').read_bytes();sprites={x['nativeSpriteId']:x for x in l(p.nativeSprites)}
 base=[]
 for i in range(model['quadCount']):
  a,b,c=refs[model['quadIndexOffset']+i*3:model['quadIndexOffset']+i*3+3];qi=a*192**2+b*192+c;q=Q.unpack_from(raw,qi*Q.size);base.append({'quad':qi,'sprite':sprites[q[0]],'bucket':q[1],'face':q[2],'layer':q[3],'shade':bool(q[4]),'tint':q[5],'atlasBoundsBits':q[6:10],'words':q[10:]})
 atlas=[x for x in map(json.loads,p.atlasCensus.open())if x.get('type')=='sprite'];mat=l(p.materialSlots);D=['down','up','north','south','west','east']
 target=None;rows=[];comp=0;bad=0;allCornerSourceUv=[]
 for phase,x,stage in zip(phases,states,sel['perStage']):
  sam=next(s for s in x['samples']if tuple(s['sourcePosition'])==pos);computed=stage['clientComputedOriginalCallerResult'];used=set()
  for layer in sam['sourceLayers']:
   for q in layer['sourceBakedQuads']:
    face=D.index(q['face']);tile=computed[face];need(tile>=0,'visible native quad not selected by actual raw caller')
    ws=q['rawPackedVertices'];mask=lambda w:w&0xffffffff
    candidates=[]
    for b in base:
     if b['quad']in used or b['face']!=face or b['sprite']['name']!=q['sprite']or list(b['atlasBoundsBits'])!=q['atlasBoundsBits'] or b['shade']!=q['shade'] or b['tint']!=q['tintIndex']:continue
     for sh in range(4):
      if all(mask(ws[((i+sh)%4)*8+j])==mask(b['words'][i*8+j]) for i in range(4)for j in (0,1,2,3,6,7)):
       candidates.append((b,sh))
    need(len(candidates)==1,'source contextual native quad lacks one immutable neutral source corner match')
    b,sh=candidates[0];used.add(b['quad']);original=tuple(F(z)for z in b['atlasBoundsBits'])
    actualUV=[(F(ws[i*8+4]),F(ws[i*8+5]))for i in range(4)]
    sheets=[sp for sp in atlas if all(sp['bounds'][0]<=u<sp['bounds'][2] and sp['bounds'][1]<=v<sp['bounds'][3]for u,v in actualUV)]
    need(len(sheets)==1,'source effective target atlas resource not unique')
    sp=sheets[0];need(sp['id']!=q['sprite'],'source shifted target resource not distinct')
    if target is None:target=sp
    need(sp['id']==target['id'] and sp['sheetSha256']==target['sheetSha256'],'multiple dynamic target resources not qualified')
    vals=[]
    for i in range(4):
     row=[]
     for j in (0,1):
      value,luv=transform(F(b['words'][i*8+4+j]),original,sp['bounds'],tile,grid,j);exp=mask(ws[((i+sh)%4)*8+4+j]);need(B(value)==exp,f'source exact UV f32 mismatch {phase} {q["face"]} {i} {j} {B(value)} vs {exp}')
      comp+=1;row.append({'baseOriginalUVBits':mask(b['words'][i*8+4+j]),'clientSourceLocalUVBits':B(luv),'clientSourceAtlasUVBits':B(value),'sourceNativeOracleUVBits':exp})
     vals.append(row)
    rows.append({'phase':phase,'sourceFaceOrdinal':face,'sourceBaseQuadProgramId':b['quad'],'clientComputedTileIndex':tile,'actualNativeShiftedCorners':vals})
  need(set(D.index(q['face'])for l0 in sam['sourceLayers']for q in l0['sourceBakedQuads'])=={i for i,v in enumerate(computed)if v>=0},'actual source visibility set mismatch')
 need(target is not None,'source target sheet identity absent')
 matches=[x for x in mat if x.get('name')==target['id'] and x.get('sourceSheetSha')==target['sheetSha256']]
 need(len(matches)==1,'source target immutable material bank slot ambiguous')
 slot=matches[0]
 receipt={'schema':'cim.native-source-selector-uv-tile-binding.v1','sourceCenterNativeId':nid,'sourceBaseModelSlot':modelslot,'sourceBaseGeometrySha256':model['geometrySha'],'sourceBaseQuadProgramIds':[b['quad']for b in base],'sourceBaseModelFaceCount':len(base),'sourceOriginalSpriteIds':sorted({b['sprite']['nativeSpriteId']for b in base}),'sourceOriginalSpriteBoundsBits':list(base[0]['atlasBoundsBits']),'sourceTargetSprite':target['id'],'sourceTargetSheetSha256':target['sheetSha256'],'sourceTargetSpriteBounds':target['bounds'],'sourceTargetMaterialSlot':slot['slot'],'sourceTargetMaterialRect':slot['rect'],'sourceTargetMaterialRGBAHash':slot['rgbaSha'],'sourceSheetSize':grid,'actualIndependentNativeQuadMatches':len(rows),'actualNativeCornerUVComponentsBitExact':comp,'sourceDerivedOutputsOnlyOracle':True,'uvFormula':'sourceTileLocalUV=(originalSpriteLocalUV+vec2(index%sheet,index/sheet))/sheet; source native atlas float32 lerp verified','sourceUvMethodProofSha256':sha(p.uvMethodFacts),'sourceMaterialBankSha256':sha(p.materialSlots),'sourceAtlasCensusSha256':sha(p.atlasCensus),'rows':rows}
 p.out.write_text(json.dumps(receipt,indent=2)+'\n');print({k:v for k,v in receipt.items()if k!='rows'})
if __name__=='__main__':main()
