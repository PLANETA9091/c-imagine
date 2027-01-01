#!/usr/bin/env python3
import sys,pathlib,json,hashlib,subprocess,re
from concurrent.futures import ThreadPoolExecutor
P=pathlib.Path; Q=P(sys.argv[1]); stage=P(sys.argv[2]); D=P(__file__).parent
rank=json.load(open(Q/'client-random-render-audit-20261231/gik-ct-rank-palette-source-stage-v1/rank-palette.json'))
pal=rank['packetBytes']; perm=rank['originalPalettePermutation']; old=[pal[perm.index(i)]for i in range(len(pal))]; inv={v:i for i,v in enumerate(old)}; ni={v:i for i,v in enumerate(pal)}
tail=bytes(rank['displacementPacketBytes']+rank['keyTablePacketBytes'])
sha=lambda b:hashlib.sha256(b).hexdigest()
for family in ('casing','crop'):
 olddir=D/(family+'-resident-pages-lit'); newdir=D/(family+'-resident-pages-lit-rank');newdir.mkdir(exist_ok=True)
 receipt=json.loads((olddir/'receipt.json').read_text())
 for rr in receipt['rootResults']:
  prev=None
  for phase in rr['phases']:
   name=phase['nativeMapFile']; d=(olddir/name).read_bytes(); assert sha(d)==phase['sha256']
   sym=bytes(inv[x]for x in d);assert not any(sym[15800:])
   data=bytearray(pal[x]for x in sym);data[15800:16120]=tail
   assert bytes(ni[x]for x in data[:15800])==sym[:15800]
   changed=[] if prev is None else [i for i,(x,y)in enumerate(zip(prev,data))if x!=y]
   assert all(any(a<=i<b for a,b in rr['mutableRanges'])for i in changed)
   (newdir/name).write_bytes(data);phase['sha256']=sha(data);phase['rankChangedRawSymbols']=len(changed);prev=data
 (newdir/'receipt.json').write_text(json.dumps(receipt,indent=2))
links=D/'offline-links';links.mkdir(exist_ok=True)
def one(n):
 v=links/f'text-{n}.vert'; f=links/f'text-{n}.frag'
 v.write_bytes((stage/v.name).read_bytes());s=(stage/f.name).read_text()
 assert s.count('uniform sampler2D Sampler2;')==1
 s=s.replace('uniform sampler2D Sampler2;','').replace('uniform sampler2D Sampler0;','uniform sampler2D Sampler0;\nuniform sampler2D Sampler2;',1)
 token='bool cimGenericFragment(out vec4 color,out float sourceDepth){'
 assert token in s
 s=s.replace(token,'#ifndef OIT_ALPHA_ONLY\n'+(D/'terrain_context_bridge.glsl').read_text()+'\n#endif\n'+token,1)
 token='    if(layer==1u&&color.a!=1.)return false;'
 assert token in s
 s=s.replace(token,'#ifndef OIT_ALPHA_ONLY\n    if((gk2.w==4u||gk2.w==8u)&&!cimTerrainContextLight(h,hit,color))return false;\n#endif\n'+token,1)
 f.write_text(s);r=subprocess.run(['glslangValidator','-l',str(v),str(f)],text=True,capture_output=True)
 (links/f'text-{n}.log').write_text(r.stdout+r.stderr);return n,r.returncode
with ThreadPoolExecutor(max_workers=2)as ex:result=list(ex.map(one,range(13)))
recipe={'offlineLinks':result,'rankPages':54,'rankTailSHA256':sha(tail),'packSHA256':sha((D/'terrain-light-candidate.zip').read_bytes())}
(D/'stage_receipt.json').write_text(json.dumps(recipe,indent=2)); print(recipe); assert all(x[1]==0 for x in result)
