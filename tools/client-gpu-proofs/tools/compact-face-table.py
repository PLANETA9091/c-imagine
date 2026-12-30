#!/usr/bin/env python3
"""Compact native base cube programs. Exact attributes preserved within scope."""
import collections,hashlib,json
from pathlib import Path
import argparse
arg=argparse.ArgumentParser();arg.add_argument('run',type=Path);arg.add_argument('--registry-sha256',required=True);a=arg.parse_args();w=a.run.resolve()
faces=json.loads((w/'native-face-programs.json').read_text())
states=[x for x in json.loads((w/'native-face-state-index.json').read_text()) if x['simpleOpaqueUnlitBakedCandidate']]
geometry=sorted({x['geometrySha'] for x in states})
uvs=sorted({tuple(f['uvAffineFloatBits']) for g in geometry for f in faces[g]['faces']})
ui={x:i for i,x in enumerate(uvs)};gi={x:i+1 for i,x in enumerate(geometry)}
BASE=192
def enc(x,n):
    if not 0<=x<BASE**n:raise ValueError((x,n))
    a=bytearray(n)
    for i in range(n-1,-1,-1):a[i]=x%BASE;x//=BASE
    return bytes(a)
def dec(a):
    x=0
    for v in a:
        if v>=BASE:raise ValueError('bad symbol')
        x=x*BASE+v
    return x
programs=bytearray();state_map=bytearray();checks=0
for key in geometry:
    g=faces[key];programs+=enc(int(g['ambientOcclusion']),1)
    assert [f['face'] for f in g['faces']]==['down','up','north','south','west','east']
    for f in g['faces']:
        assert f['renderLayer']=='solid' and f['tint']<0 and f['whiteVertexColor'] and f['zeroBakedLight']
        programs+=enc(f['spriteId'],2)+enc(ui[tuple(f['uvAffineFloatBits'])],1)+enc(int(f['shade']),1)
for x in sorted(states,key=lambda x:x['wireId']):
    state_map+=enc(x['wireId'],3)+enc(gi[x['geometrySha']],2)
assert len(programs)==25*len(geometry)
assert len(state_map)==5*len(states)
for x in sorted(states,key=lambda x:x['wireId']):
    i=gi[x['geometrySha']];g=faces[x['geometrySha']];p=(i-1)*25
    assert dec(programs[p:p+1])==int(g['ambientOcclusion'])
    checks+=1
    for j,f in enumerate(g['faces']):
        off=p+1+j*4
        assert dec(programs[off:off+2])==f['spriteId']
        assert uvs[programs[off+2]]==tuple(f['uvAffineFloatBits'])
        assert programs[off+3]==int(f['shade'])
        checks+=3
for i,x in enumerate(sorted(states,key=lambda x:x['wireId'])):
    p=i*5
    assert dec(state_map[p:p+3])==x['wireId'] and dec(state_map[p+3:p+5])==gi[x['geometrySha']];checks+=2
out=dict(nativeRegistrySHA256=a.registry_sha256,
    uvTransformBits=uvs,programGeometrySha256=geometry,programRecordSymbols=25,stateMapRecordSymbols=5,sourceFaceOrder=['down','up','north','south','west','east'],
    programSha256=hashlib.sha256(programs).hexdigest(),stateMapSha256=hashlib.sha256(state_map).hexdigest(),
    states=len(states),programs=len(geometry),uvTransforms=len(uvs),exactAttributeChecks=checks,
    scope='Actual native baked simple solid untinted/no baked light candidates only, exact source UV affine bits/texture/shade/AO. Does not certify source-world geometry, collision or contextual state.')
(w/'compact-native-face-programs.symbols').write_bytes(programs)
(w/'compact-native-face-state-map.symbols').write_bytes(state_map)
(w/'compact-native-face-proof.json').write_text(json.dumps(out,indent=2)+'\n')
print(json.dumps({k:v for k,v in out.items() if isinstance(v,int)},indent=2))
