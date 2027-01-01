#!/usr/bin/env python3
"""From actual rank-transcoded neutral source geometric pages, crosswalk exact
face/bucket/winding/position/baked color+light to original visible source quads,
then evaluate raw local optics against independent emitted native source mesh."""
import sys,pathlib,json,struct,hashlib,collections
P=pathlib.Path; Q=P(sys.argv[1]);D=P(__file__).parent
W=Q/'cim-client-gpu-source-integration-worktree/tools/client-gpu-proofs/universal-render-ir'
import importlib.util
def mod(name,p):
 s=importlib.util.spec_from_file_location(name,p);m=importlib.util.module_from_spec(s);sys.modules[name]=m;s.loader.exec_module(m);return m
ao=mod('ao',W/'native-light-ops/native_light_lowering.py')
gkl=mod('gkl',W/'native-generic-indexed-kernel/source-light-extension-v1/compile_gkl_context.py')
rank=json.load(open(Q/'client-random-render-audit-20261231/gik-ct-rank-palette-source-stage-v1/rank-palette.json'));inv={x:i for i,x in enumerate(rank['packetBytes'])}
run=Q/'client-random-render-audit-20261231/native-multi-root-cohort-v1/run-20261231-175321';cohort=D/'native-nine-root-rank-cohort-v1';r=json.loads((cohort/'receipt.json').read_text())
count=collections.Counter()
for ph in r['phases']:
 source=json.loads((run/(ph['phase']+'-native-context.json')).read_text())
 for row in ph['rootPages']:
  sample=next(s for s in source['samples']if s['sourcePosition']==row['root']);p=(cohort/row['nativeMapFile']).read_bytes();assert hashlib.sha256(p).hexdigest()==row['sha256']
  b=bytes(inv[x]for x in p[:15800]);h=[gkl.rd(b,i*5)for i in range(34)]
  dc=gkl.rd(b,14510);start=14515
  d=[(gkl.rd(b,start+12*i,4),gkl.rd(b,start+12*i+4,3),gkl.rd(b,start+12*i+7,5))for i in range(dc)]
  start+=12*dc;cells=[d[x]for x in b[start:start+125]];start+=125
  shade=[gkl.rd(b,start+5*i)for i in range(7)]
  ctx={(x-2,y-2,z-2):gkl.opt(cells[(y*5+z)*5+x],ao)for y in range(5)for z in range(5)for x in range(5)}
  assert cells==gkl.source_context(sample)[2]
  dictionary=[gkl.rd(b,h[13]+5*i)for i in range(h[5])]
  verts=[[dictionary[gkl.rd(b,h[14]+h[6]*(v*9+i),h[6])]for i in range(9)]for v in range(h[2])]
  indices=[gkl.rd(b,h[15]+h[7]*i,h[7])for i in range(h[3]*3)]
  quads={}
  for k in range(h[3]//2):
   fc=b[h[22]+80+6*k]; face=fc&7; bucket=fc>>3
   ix=indices[k*6:k*6+6]; assert ix[3]==ix[2] and ix[5]==ix[0]
   vv=[verts[i]for i in (ix[0],ix[1],ix[2],ix[4])]
   key=(face,bucket,tuple(tuple(v[:3])for v in vv))
   assert key not in quads;quads[key]=vv
  for l in sample['sourceLayers']:
   mesh=(run/l['meshFile']).read_bytes()
   for qi,quad in enumerate(l['sourceBakedQuads']):
    rr=[gkl.U(x)for x in quad['rawPackedVertices']];face=ao.NAMES.index(quad['face']);bucket=6 if quad['bucket']=='unculled'else ao.NAMES.index(quad['bucket'])
    key=(face,bucket,tuple(tuple(rr[8*k:8*k+3])for k in range(4)))
    vv=quads[key]; count['pageExactVisibleQuads']+=1
    assert all(v[3]==rr[8*k+3] and v[7]==rr[8*k+6] for k,v in enumerate(vv))
    pred=ao.shade_quad(ctx,(0,0,0),quad['face'],[[gkl.F(x)for x in v[:3]]for v in vv],shadeFactor=gkl.F(shade[face]),mode='terrain',quadHasAO=True,modelHasAO=True,sourceAOEnabled=True,bakedRGBA=[[(v[3]>>(8*j))&255 for j in range(4)]for v in vv],bakedLight=[v[7]for v in vv],tintRGB=[255]*3)
    for k,e in enumerate(pred):
     pos=(qi*4+k)*32;assert list(mesh[pos+12:pos+16])==e['rgba'] and struct.unpack_from('<I',mesh,pos+24)[0]==e['packedUV2']
     count['rankPageExactOriginalRGBAUV2']+=1
(D/'rank-page-crosswalk-receipt.json').write_text(json.dumps(dict(count),indent=2));print(count)
