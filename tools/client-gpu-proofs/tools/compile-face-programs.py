#!/usr/bin/env python3
"""Compile candidate native base cube face programs from real baked quad bits.
No claim of runtime contextual equivalence; source-world witness still required."""
import collections,hashlib,json,math,struct,sys
from pathlib import Path
import argparse
arg=argparse.ArgumentParser();arg.add_argument('run',type=Path);arg.add_argument('--texture-manifest',type=Path,required=True);a=arg.parse_args();r=a.run.resolve()
candidates=json.loads((r/'base-full-cube-candidates.json').read_text())
sprites={x['name']:x['spriteId'] for x in json.loads(a.texture_manifest.read_text())}
want={x['geometrySha'] for x in candidates}
basis={
 'south':((1,0,0),(0,1,0)),
 'north':((-1,0,0),(0,1,0)),
 'east':((0,0,-1),(0,1,0)),
 'west':((0,0,1),(0,1,0)),
 'up':((1,0,0),(0,0,-1)),
 'down':((1,0,0),(0,0,1))}
order=['down','up','north','south','west','east']
def f32(bits):return struct.unpack('>f',struct.pack('>I',bits&0xffffffff))[0]
def fbits(value):return struct.unpack('>I',struct.pack('>f',value))[0]
def cord(p,d):
    v=sum(a*b for a,b in zip(p,d))+int(any(x<0 for x in d))
    assert abs(v-round(v))<=1e-6
    return round(v)
def dot(a,b):return sum(x*y for x,y in zip(a,b))
def lerp(a,b,t):return a+(b-a)*t
programs={};gaps={};counts=collections.Counter();max_affine=0.;max_float32_recon=0.
with (r/'base-geometry-bank.jsonl').open() as f:
    for line in f:
        # Parse only candidate shapes. SHA string is contained in the line.
        rec=json.loads(line);sha=rec['sha256']
        if sha not in want:continue
        g=rec['geometry'];faces=[]
        try:
            for d in order:
                q=next(x for x in g['quads'] if x['bucket']==d)
                spr=sprites[q['sprite']];raw=q['rawPackedVertices'];u0,v0,u1,v1=q['sourceAtlasBounds']
                assert u1>u0 and v1>v0
                corners={}
                for i in range(0,32,8):
                    p=[f32(x) for x in raw[i:i+3]];s,t=cord(p,basis[d][0]),1-cord(p,basis[d][1])
                    u=(f32(raw[i+4])-u0)/(u1-u0);v=(f32(raw[i+5])-v0)/(v1-v0)
                    assert math.isfinite(u) and math.isfinite(v)
                    corners[s,t]=dict(uv=(u,v),uvBits=[raw[i+4]&0xffffffff,raw[i+5]&0xffffffff],color=raw[i+3]&0xffffffff,light=raw[i+6]&0xffffffff,normal=raw[i+7]&0xffffffff)
                assert len(corners)==4
                a=corners[0,0]['uv'];b=corners[1,0]['uv'];c=corners[0,1]['uv'];d1=corners[1,1]['uv']
                # Exact source float inputs at all corners preserved; affine candidate is derived, not approximated source.
                coefficients=[a[0],a[1],b[0]-a[0],b[1]-a[1],c[0]-a[0],c[1]-a[1]]
                affine_error=max(abs((b[k]+c[k]-a[k])-d1[k]) for k in range(2));max_affine=max(max_affine,affine_error)
                coeffbits=[fbits(x) for x in coefficients];cf=[f32(x) for x in coeffbits]
                ferror=max(abs(cf[k]+s*cf[2+k]+t*cf[4+k]-corners[s,t]['uv'][k]) for s,t in corners for k in range(2));max_float32_recon=max(max_float32_recon,ferror)
                # Tangent UV basis is exactly axis aligned or quarter-turn/flip when off-axis derivative is exactly zero within original native precision.
                ux,vy=coefficients[2:4];uy,wx=coefficients[4:6]
                if abs(ux)>1e-6 and abs(wx)>1e-6 and abs(uy)<=1e-6 and abs(vy)<=1e-6:kind='axis'
                elif abs(uy)>1e-6 and abs(vy)>1e-6 and abs(ux)<=1e-6 and abs(wx)<=1e-6:kind='quarter_turn'
                else:kind='other_affine'
                if affine_error>1e-5:kind='non_affine'
                counts[kind]+=1
                faces.append(dict(face=q['bucket'],spriteId=spr,sprite=q['sprite'],renderLayer=q['layer'],tint=q['tint'],shade=q['shade'],
                    sourceAtlasBounds=q['sourceAtlasBounds'],corners=[corners[x] for x in [(0,0),(1,0),(0,1),(1,1)]],uvAffineFloatBits=coeffbits,uvAffineResidual=affine_error,uvMode=kind,
                    whiteVertexColor=all(v['color']==0xffffffff for v in corners.values()),zeroBakedLight=all(v['light']==0 for v in corners.values())))
            payload=dict(nativeGeometrySha=sha,ambientOcclusion=g['ambientOcclusion'],faces=faces)
            programs[sha]=payload
        except Exception as e:gaps[sha]=str(e)
assert set(programs)|set(gaps)==want
states=[]
for x in candidates:
    p=programs.get(x['geometrySha'])
    if p is None:continue
    # Strictly label a *candidate* requiring actual original source map+world checks.
    eligible=x['modelClass']=='net.minecraft.client.resources.model.SimpleBakedModel' and all(f['renderLayer']=='solid' and f['tint']<0 and f['uvMode'] in ('axis','quarter_turn') and f['whiteVertexColor'] and f['zeroBakedLight'] for f in p['faces'])
    states.append(dict(nativeId=x['nativeId'],wireId=x['nativeId']+1,canonical=x['canonical'],modelClass=x['modelClass'],geometrySha=x['geometrySha'],simpleOpaqueUnlitBakedCandidate=eligible))
summary=dict(fullCubeStates=len(candidates),uniqueFullCubeGeometries=len(want),compiledPrograms=len(programs),compileGaps=gaps,uvModes=dict(counts),maxAffineResidual=max_affine,maxFloat32ReconstructionResidual=max_float32_recon,strictSimpleOpaqueCandidates=sum(x['simpleOpaqueUnlitBakedCandidate'] for x in states),scope='Actual source native base full cube face data + exact packed native UV/color/light/normal preserved; two position seed samples. Still requires authoritative source world/context, occlusion, offset, light and GPU tests. Not full rendering parity.')
(r/'native-face-programs.json').write_text(json.dumps(programs,separators=(',',':'),sort_keys=True))
(r/'native-face-state-index.json').write_text(json.dumps(states,separators=(',',':'),sort_keys=True))
(r/'native-face-program-proof.json').write_text(json.dumps(summary,indent=2,sort_keys=True)+'\n')
print(json.dumps(summary,indent=2))
