#!/usr/bin/env python3
"""Native context source oracle: raw world optical facts and unlit BakedQuad
operands only; emitted native mesh is read separately as verification."""
import sys,json,hashlib,struct,pathlib,collections
P=pathlib.Path
F=lambda n:struct.unpack('<f',struct.pack('<I',int(n)&0xffffffff))[0]
U=lambda n:int(n)&0xffffffff
def load(name,p):
 import importlib.util
 spec=importlib.util.spec_from_file_location(name,p);m=importlib.util.module_from_spec(spec);sys.modules[name]=m;spec.loader.exec_module(m);return m
W=P(sys.argv[1]); run=P(sys.argv[2]); out=P(sys.argv[3])
gkl=load('gkl',W/'native-generic-indexed-kernel/source-light-extension-v1/compile_gkl_context.py')
ao=load('ao',W/'native-light-ops/native_light_lowering.py')
fields=collections.Counter(); examples=[]; rows=[]
for f in sorted(run.glob('*-native-context.json')):
 frame=json.loads(f.read_text()); sha=hashlib.sha256(f.read_bytes()).hexdigest()
 shade=frame['sourceDimensionShade']
 for i,s in enumerate(frame['samples']):
  center,dictionary,cells,ids=gkl.source_context(s)
  ctx={tuple((x-2,y-2,z-2)):gkl.opt(cells[(y*5+z)*5+x],ao)for y in range(5)for z in range(5)for x in range(5)}
  # Single local page is independent of geometry selection/order and phase.
  # Raw dictionary and cell map, then original dimension directional shade.
  raw=gkl.word(len(dictionary))+b''.join(gkl.tuplewire(x)for x in dictionary)+ids+gkl.words(shade['shadedF32Bits']+[shade['unshadedF32Bits'][0]])
  fields['rawOpticalCellCount']+=125
  for l in s['sourceLayers']:
   mesh=(run/l['meshFile']).read_bytes()
   assert hashlib.sha256(mesh).hexdigest()==l['meshSha256']
   assert l['vertexCount']==4*len(l['sourceBakedQuads'])
   for qi,q in enumerate(l['sourceBakedQuads']):
    r=[U(x)for x in q['rawPackedVertices']]
    positions=[[F(r[k*8+j])for j in range(3)]for k in range(4)]
    colors=[[(r[k*8+3]>>(8*j))&255 for j in range(4)]for k in range(4)]
    lights=[r[k*8+6]for k in range(4)]
    face=q['face']; bucket=q['bucket']; shadeFactor=F(shade['shadedF32Bits'][ao.NAMES.index(face)] if q['shade'] else shade['unshadedF32Bits'][0])
    hasAO=l['modelAmbientTriState']=='TRUE' or (l['modelAmbientTriState']=='DEFAULT' and ctx[(0,0,0)].emission==0)
    useAO=l['sourceGlobalAO'] and hasAO and q['quadHasAO']
    # Native flat sample depends on center state at sample position: verify exact
    # raw facts first, not uploaded oracle UV2.
    _,offset,_=ao.quad_shape(positions,face,ctx[(0,0,0)].fullCollision)
    nextpos=ao.N[face] if bucket!='unculled' or offset else (0,0,0)
    sf=ctx[nextpos]; cf=ctx[(0,0,0)]
    flat=0xf000f0 if cf.emissiveRendering else (sf.sky<<20)|(max(sf.block,cf.emission)<<4)
    if not useAO:
     expect=q['flatAdjacentPacked'] if nextpos!=(0,0,0) else q['flatCenterPacked']
     if flat!=expect:fields['flatRawMismatch']+=1
    tint=[(q['tintRGB']>>shift)&255 for shift in (16,8,0)]
    pred=ao.shade_quad(ctx,(0,0,0),face,positions,shadeFactor=shadeFactor,mode='terrain',quadHasAO=q['quadHasAO'],modelHasAO=hasAO,sourceAOEnabled=l['sourceGlobalAO'],bakedRGBA=colors,bakedLight=lights,tintRGB=tint,flatSamplePacked=flat)
    fields['sourceVisibleQuadCount']+=1
    fields['sourceAOQuadCount' if useAO else 'sourceFlatQuadCount']+=1
    for k,e in enumerate(pred):
     pos=(qi*4+k)*32; observed=(list(mesh[pos+12:pos+16]),struct.unpack_from('<I',mesh,pos+24)[0]); want=(e['rgba'],e['packedUV2'])
     match=observed==want; fields['exactSourceRGBAUV2' if match else 'mismatch']+=1
     if not match and len(examples)<10:examples.append([f.name,i,qi,k,observed,want])
  name=f'{frame["phase"]}-root{i}.symbols'
  (out/name).write_bytes(raw)
  rows.append(dict(file=name,bytes=len(raw),dictionary=len(dictionary),sourceContextSHA256=sha,sourcePosition=s['sourcePosition'],sourceState=s['sourceState']))
receipt=dict(counts=dict(fields),examples=examples,sourceLightmapRecipePresent=all('sourceLightmapRecipeInput' in json.loads(f.read_text())for f in run.glob('*-native-context.json')),rawPageTransportContainsEmittedColorOrUV2=False,rows=rows)
(out/'receipt.json').write_text(json.dumps(receipt,indent=2));print(json.dumps({k:v for k,v in receipt.items()if k!='rows'},indent=2))
