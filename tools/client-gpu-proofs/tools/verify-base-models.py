#!/usr/bin/env python3
"""Verify deduplicated native baked base geometry; classify certifiable shape data.
Never certify context-dependent world behavior from ModelData.EMPTY."""
import collections, hashlib, json, math, struct, sys
from pathlib import Path
import argparse
arg=argparse.ArgumentParser();arg.add_argument('run',type=Path);arg.add_argument('--registry',type=Path,required=True);arg.add_argument('--atlas',type=Path,required=True);a=arg.parse_args();r=a.run.resolve();source=a.registry.resolve()
native_registry=json.loads(source.read_text())
source_sha=hashlib.sha256(source.read_bytes()).hexdigest()
atlas=a.atlas.resolve()
sprites={x['id']:x for line in atlas.read_text().splitlines() if (x:=json.loads(line))['type']=='sprite'}
rows=[json.loads(line) for line in (r/'states.jsonl').read_text().splitlines()]
result=json.loads((r/'complete.json').read_text())
assert rows[0]['type']=='open' and rows[0]['registrySha256']==source_sha and rows[-1]['type']=='end'
assert result==rows[-1]['result'] and result['observed']==len(rows)-2==len(native_registry['byNativeId'])
bank=set(); issues=collections.Counter();faces=collections.Counter();missing_sprites=collections.Counter();quad_count=0;geometry_cases={}
decoder=json.JSONDecoder()
def f32(bits):return struct.unpack('>f',struct.pack('>I',bits&0xffffffff))[0]
def is_full_cube(quads):
    if len(quads)!=6:return False
    axes={'down':(1,0),'up':(1,1),'north':(2,0),'south':(2,1),'west':(0,0),'east':(0,1)}
    seen=set()
    for q in quads:
        d=q['bucket']
        if d not in axes or q['direction']!=d or d in seen:return False
        axis,v=axes[d];seen.add(d)
        vertices=q['rawPackedVertices'];p=[tuple(f32(j) for j in vertices[i:i+3]) for i in range(0,32,8)]
        if any(abs(a[axis]-v)>1e-6 for a in p):return False
        others=[j for j in range(3) if j!=axis]
        if {tuple(round(a[j],6) for j in others) for a in p}!={(0,0),(0,1),(1,0),(1,1)}:return False
    return True
with (r/'base-geometry-bank.jsonl').open() as f:
    for line in f:
        line=line.rstrip('\n')
        record=json.loads(line);sha=record['sha256']
        # Java hash is over exact bytes Gson emitted for geometry, not a Python re-serialization.
        marker='"geometry":';start=line.index(marker)+len(marker);_,end=decoder.raw_decode(line,start)
        assert hashlib.sha256(line[start:end].encode('utf-8')).hexdigest()==sha and sha not in bank
        g=record['geometry'];quads=g['quads'];bank.add(sha);quad_count+=len(quads)
        for q in quads:
            assert len(q['rawPackedVertices'])==32
            faces[q['layer']]+=1
            if q['sprite'] not in sprites:missing_sprites[q['sprite']]+=1
            v=q['rawPackedVertices']
            for i in range(0,32,8):
                if not all(math.isfinite(f32(v[i+j])) for j in (0,1,2,4,5)):issues['nonfinite_original_quad']+=1
        geometry_cases[sha]=dict(fullCube=is_full_cube(quads),quadCount=len(quads),sprites=sorted({q['sprite'] for q in quads}),opaque=all(q['layer']=='solid' for q in quads),tinted=any(q['tint']>=0 for q in quads))
assert len(bank)==result['uniqueGeometry']
seen=set();classes=collections.Counter();gaps=collections.Counter();classification=collections.Counter();full_cube_rows=[]
for row in rows[1:-1]:
    id=row['nativeId'];assert id not in seen;seen.add(id)
    assert native_registry['byNativeId'][str(id)]==row['canonical']
    if 'gap' in row:gaps[row['gap']]+=1;continue
    if not row.get('baseModel'):classification['non_model_shape']+=1;continue
    classes[row['modelClass']]+=1
    a,b=row['baseGeometry0'],row['baseGeometry1']
    assert a in bank and b in bank and row['differsBetweenSeeds']==(a!=b)
    g=geometry_cases[a]
    if row['blockEntity']:classification['has_block_entity']+=1
    if row['fluid']:classification['has_fluid']+=1
    if a!=b:classification['observed_seed_dependent']+=1
    if g['fullCube'] and a==b and not row['blockEntity'] and not row['fluid']:
        classification['base_full_cube_two_sample_candidate']+=1
        full_cube_rows.append(dict(nativeId=id,canonical=row['canonical'],modelClass=row['modelClass'],geometrySha=a,opaque=g['opaque'],tinted=g['tinted'],sprites=g['sprites']))
    else:classification['other_base_shape_or_context']+=1
assert set(seen)==set(range(len(native_registry['byNativeId'])))
assert sum(gaps.values())==result['gaps']
assert not issues
out=dict(nativeRegistrySha256=source_sha,nativeStates=len(seen),nativeModelRows=result['baseRows'],nonModel=result['nonModel'],nativeGaps=result['gaps'],uniqueGeometry=len(bank),uniqueGeometryQuads=quad_count,layerQuads=dict(faces),sourceSpriteMissing=dict(missing_sprites),classification=dict(classification),modelClasses=dict(classes),gapReasons=dict(gaps),scope='Actual title-screen native baked original base data, ModelData.EMPTY, two seed samples: never claim dynamic/custom contextual world behavior. Native source registry exact. Full cube candidates require source world cross-check.')
(r/'verified-base-coverage.json').write_text(json.dumps(out,indent=2,sort_keys=True)+'\n')
(r/'base-full-cube-candidates.json').write_text(json.dumps(full_cube_rows,separators=(',',':')))
print(json.dumps({k:v for k,v in out.items() if isinstance(v,int) or k=='classification'},indent=2))
