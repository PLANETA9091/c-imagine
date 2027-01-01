#!/usr/bin/env python3
"""Generic fast stock geometry leaf route for actual original BakedQuad base
census, not source block-ID-specific. Exact source faces/material and culling
candidate resources are emitted only for representable rectangular programs.
Root wrapper, per-quad AO, particle icon, dynamic tint and native layer
authority remain separate admission gates; no world visual/stock rebake claim.
Unknown leaf resources remain on common GPU source geometry lane."""
import argparse,pathlib,json,hashlib,struct,zipfile,collections
from functools import lru_cache
from native_stock_rectangular_face import rectangular_stock_face,qualify_native_item_vertex_fields
P=pathlib.Path
def sha(x):return hashlib.sha256(x).hexdigest()
def file_sha(p):
 h=hashlib.sha256()
 with p.open('rb') as f:
  for b in iter(lambda:f.read(1024*1024),b''):h.update(b)
 return h.hexdigest()
def need(x,msg):
 if not x:raise ValueError(msg)
def bits(x):return struct.unpack('<I',struct.pack('<f',x))[0]
@lru_cache(maxsize=131072)
def face(raw,d,atlas):
 direction,low,high,found=rectangular_stock_face(raw,d,atlas)
 qualify_native_item_vertex_fields(raw,direction)
 return direction,[float(x*16)for x in low],[float(x*16)for x in high],found
def main():
 a=argparse.ArgumentParser(description=__doc__);a.add_argument('bank',type=P);a.add_argument('expected_bank_sha256');a.add_argument('atlas',type=P);a.add_argument('out',type=P);v=a.parse_args()
 need(file_sha(v.bank)==v.expected_bank_sha256,'actual source base bank digest');v.out.mkdir(parents=True,exist_ok=False)
 atlas={}
 with (v.atlas/'atlas.jsonl').open() as f:
  for l in f:
   r=json.loads(l)
   if r.get('type')=='sprite':need(r['id'] not in atlas,'source native sprite identity duplicate');atlas[r['id']]=r
 stats=collections.Counter();refusal=collections.Counter();textures=set();seen=set()
 @lru_cache(maxsize=8192)
 def sprite(name):
  r=atlas.get(name);need(r is not None,'unknown original source sprite')
  need(r['sheetWidth']==r['frameWidth'] and r['sheetHeight']==r['frameHeight'] and len(r['uniqueNativeFrames'])==1,'original animated sprite requires native animation route')
  p=v.atlas/'sprites'/(r['sheetSha256']+'.png');need(p.is_file() and file_sha(p)==r['sheetSha256'],'actual original native sprite bytes unqualified')
  return r,p
 with zipfile.ZipFile(v.out/'native-stock-block-leaves-data-only.zip','w',zipfile.ZIP_DEFLATED,compresslevel=5) as z, (v.out/'source-leaf-route-index.jsonl').open('w')as index, v.bank.open()as f:
  for line in f:
   r=json.loads(line);g=r['geometry'];key=r['sha256'];need(len(key)==64 and key not in seen,'original source geometry identity');seen.add(key);stats['sourcePrograms']+=1
   qs=g['quads'];stats['sourceProgramQuadUses']+=len(qs)
   try:
    need(qs,'empty original model requires no visual geometry');elements=[];used={};layers=set()
    for q in qs:
     layers.add(q['layer']);need(q['layer'] in ('solid','cutout','cutout_mipped'),'original translucent/custom render layer requires source material lane');need(q['tint']==-1,'original dynamic tint requires exact native source context');need(q['bucket'] in ('unculled',q['direction']),'original cull-bucket differs from native face direction')
     spr,p=sprite(q['sprite']);bounds=tuple(map(bits,q['sourceAtlasBounds']));need(tuple(map(bits,spr['bounds']))==bounds,'source baked atlas UV bounds differ from native atlas source')
     direction,lo,hi,(uv,rotation)=face(tuple(q['rawPackedVertices']),q['direction'],bounds)
     tex='cim_native_leaf:block/'+spr['sheetSha256'];used[tex]=p
     row={'uv':uv,'texture':tex}
     if rotation:row['rotation']=rotation
     if q['bucket']!='unculled':row['cullface']=q['bucket']
     elem={'from':lo,'to':hi,'faces':{direction:row}}
     if not q['shade']:elem['shade']=False
     elements.append(elem)
    need(len(layers)==1,'mixed native layer belongs to common multi-pass rendering lane')
    name='assets/cim_native_leaf/models/block/'+key+'.json'
    # Data-only neutral leaf geometry: actual root's independent original
    # native particle icon, source AO flags and render layer remain a separate
    # qualification step; do not activate this as a rendered target model.
    model={'ambientocclusion':bool(g['ambientOcclusion']),'elements':elements}
    z.writestr(name,json.dumps(model,separators=(',',':')))
    for tex,p in used.items():
     if tex not in textures:z.writestr('assets/cim_native_leaf/textures/block/'+p.name,p.read_bytes());textures.add(tex)
    stats['stockLeafGeometryCandidatePrograms']+=1;stats['stockLeafCandidateQuads']+=len(qs)
    row={'sourceGeometrySHA256':key,'route':'stock_rectangular_leaf_data_only','stockModel':'cim_native_leaf:block/'+key,'sourceOriginalLayer':next(iter(layers)),'sourceQuadCount':len(qs),'nativeWorldAdmission':False,'targetNativeRebakeVerified':False}
   except (ValueError,KeyError,IndexError) as e:
    reason=str(e);refusal[reason]+=1;row={'sourceGeometrySHA256':key,'route':'generic_source_gpu_or_unbound','sourceReason':reason,'nativeWorldAdmission':False}
   index.write(json.dumps(row,separators=(',',':'))+'\n')
 receipt={'schema':'cim.generic-native-stock-block-leaf-route-v1','sourceBaseBankSHA256':v.expected_bank_sha256,'sourceAtlasRowFileSHA256':file_sha(v.atlas/'atlas.jsonl'),'allSourceProgramsAccounted':stats['sourcePrograms'],'sourceProgramQuadUses':stats['sourceProgramQuadUses'],'stockLeafGeometryCandidatePrograms':stats['stockLeafGeometryCandidatePrograms'],'stockLeafCandidateQuads':stats['stockLeafCandidateQuads'],'otherProgramsRequireGenericSourceOperations':stats['sourcePrograms']-stats['stockLeafGeometryCandidatePrograms'],'explicitReasonCounts':dict(refusal),'exactStaticNativeTextureSheets':len(textures),'actualNativeTargetRebakeVerified':False,'nativeRootWorldAdmissionVerified':False,'activation':'NONE: native leaf candidates require native rebake, source wrapper selection, original per-quad AO, particle icon and layer authority','stockAssetZipSHA256':file_sha(v.out/'native-stock-block-leaves-data-only.zip'),'sourceLeafRouteIndexSHA256':file_sha(v.out/'source-leaf-route-index.jsonl')}
 (v.out/'receipt.json').write_text(json.dumps(receipt,indent=2));print(json.dumps(receipt))
if __name__=='__main__':main()
