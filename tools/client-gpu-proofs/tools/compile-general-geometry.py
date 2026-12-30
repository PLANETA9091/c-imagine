#!/usr/bin/env python3
"""Lossless immutable native BakedQuad bank and ordered prototype programs.
No world meshes or per-frame server rendering; geometry input is actual source
base program. Contextual/BER/fluid/special-layer data remains separately gated.
"""
import collections,hashlib,json,math,struct
from pathlib import Path
import argparse
arg=argparse.ArgumentParser();arg.add_argument('run',type=Path);arg.add_argument('--texture-manifest',type=Path,required=True);a=arg.parse_args();w=a.run.resolve();atlas=json.loads(a.texture_manifest.read_text())
sprites={x['name']:x['spriteId'] for x in atlas}
out=w/'general-geometry';out.mkdir(exist_ok=True)
BASE=192
face_names=['down','up','north','south','west','east']
buckets=['unculled',*face_names]
layers=['solid','cutout','cutout_mipped','translucent']
def d(v,n):
    if not 0<=v<BASE**n:raise ValueError((v,n))
    a=bytearray(n)
    for i in range(n-1,-1,-1):a[i]=v%BASE;v//=BASE
    return bytes(a)
def ud(a):
    x=0
    for b in a:
        if b>=BASE:raise ValueError('bad base192 symbol')
        x=x*BASE+b
    return x
def bits(x):return struct.unpack('>I',struct.pack('>f',x))[0]
def f(v):return struct.unpack('>f',struct.pack('>I',v))[0]
fmt=struct.Struct('>I4Bi36I')
quadids={}; words={}; models=[];counts=collections.Counter();materials=collections.Counter();max_quad=0;occurrences=0
def pack(q):
    sprite=sprites[q['sprite']];b=buckets.index(q['bucket']);face=face_names.index(q['direction']);layer=layers.index(q['layer']);shade=int(q['shade'])
    vals=[bits(x) for x in q['sourceAtlasBounds']]+[x&0xffffffff for x in q['rawPackedVertices']]
    return fmt.pack(sprite,b,face,layer,shade,q['tint'],*vals)
def classify(vals):
    # q native vertex order and position data exact. This is classification, not a ray test.
    ps=[tuple(f(vals[4+i+j]) for j in range(3)) for i in range(0,32,8)]
    if any(v<0 or v>1 for p in ps for v in p):counts['extends_outside_own_cell']+=1
    axes=[j for j in range(3) if max(p[j] for p in ps)-min(p[j] for p in ps)<=1e-6]
    if len(axes)==1:
        rem=[j for j in range(3) if j not in axes];cross={(round(p[rem[0]],7),round(p[rem[1]],7)) for p in ps}
        if len(cross)==4 and len({p[0] for p in cross})==2 and len({p[1] for p in cross})==2:counts['axis_rectangle']+=1
        else:counts['axis_non_rectangle']+=1
    elif axes:counts['degenerate_axis']+=1
    else:counts['non_axis_quad']+=1
with (out/'quad-raw.bin').open('wb') as bank,(out/'model-quad-ids.symbols').open('wb') as refs,(w/'base-geometry-bank.jsonl').open() as source:
    for line in source:
        rec=json.loads(line);sha=rec['sha256'];g=rec['geometry'];qs=g['quads'];off=refs.tell();max_quad=max(max_quad,len(qs))
        for q in qs:
            raw=pack(q);key=hashlib.sha256(raw).digest();i=quadids.get(key)
            if i is None:
                i=len(quadids);quadids[key]=i;bank.write(raw)
                sprite,bucket,face,layer,shade,tint,*vals=fmt.unpack(raw)
                for v in vals:
                    if v not in words:words[v]=len(words)
                classify(vals);materials[layers[layer]]+=1
                counts['tinted' if tint>=0 else 'untinted']+=1
            refs.write(d(i,3));occurrences+=1
        models.append(dict(geometrySha=sha,ambientOcclusion=g['ambientOcclusion'],quadIndexOffset=off,quadCount=len(qs)))
assert len(models)==json.loads((w/'complete.json').read_text())['uniqueGeometry']
word_digits=1 if len(words)<=BASE else 2 if len(words)<=BASE**2 else 3
word_list=list(words)
(out/'word-palette.symbols').write_bytes(b''.join(d(v,5) for v in word_list))
record_symbols=8+36*word_digits
checks=0
with (out/'quad-raw.bin').open('rb') as raw,(out/'quad-programs.symbols').open('wb') as qout:
    while (b:=raw.read(fmt.size)):
        assert len(b)==fmt.size
        sprite,bucket,face,layer,shade,tint,*vals=fmt.unpack(b)
        row=d(sprite,2)+d(bucket,1)+d(face,1)+d(layer,1)+d(shade,1)+d(tint+1,2)+b''.join(d(words[v],word_digits) for v in vals)
        assert len(row)==record_symbols;qout.write(row)
        decoded=[word_list[ud(row[8+i*word_digits:8+(i+1)*word_digits])] for i in range(36)]
        assert fmt.pack(ud(row[:2]),row[2],row[3],row[4],row[5],ud(row[6:8])-1,*decoded)==b
        checks+=36+6
ids=(out/'model-quad-ids.symbols').read_bytes()
assert len(ids)==occurrences*3
# Validate every original occurrence against immutable quad hash and reference order.
with (w/'base-geometry-bank.jsonl').open() as source:
    for m,line in zip(models,source,strict=True):
        rec=json.loads(line);assert m['geometrySha']==rec['sha256'] and m['ambientOcclusion']==rec['geometry']['ambientOcclusion']
        for j,q in enumerate(rec['geometry']['quads']):
            i=ud(ids[m['quadIndexOffset']+3*j:m['quadIndexOffset']+3*j+3])
            assert quadids[hashlib.sha256(pack(q)).digest()]==i
            checks+=1
(out/'models.json').write_text(json.dumps(models,separators=(',',':'),sort_keys=True))
proof=dict(sourceGeometryCount=len(models),nativeQuadOccurrences=occurrences,uniqueQuadPrograms=len(quadids),sourceAttributeWordPalette=len(words),wordDigits=word_digits,quadRecordSymbols=record_symbols,maxQuadsPerModel=max_quad,exactChecks=checks,uniqueGeometryClassifications=dict(counts),uniqueNativeLayers=dict(materials),rawQuadBytes=(out/'quad-raw.bin').stat().st_size,encodedQuadSymbols=(out/'quad-programs.symbols').stat().st_size,modelReferenceSymbols=len(ids),paletteSymbols=len(words)*5,scope='Lossless actual original source immutable base geometry. No contextual/BER/fluid/special-layer claims. GPU world intersection, cull features and out-of-cell geometry pending.')
(out/'proof.json').write_text(json.dumps(proof,indent=2,sort_keys=True)+'\n')
print(json.dumps(proof,indent=2))
