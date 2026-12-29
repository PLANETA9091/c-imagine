#!/usr/bin/env python3
"""Certify a bounded observed native layer whose raw UV2 equals the world
center light in at least two genuinely different source contexts.
Only identical non-light vertex bytes are grouped. Not a general AO or
every-context claim; source variants outside observed certificate fail closed.
"""
import argparse,json,hashlib,struct,collections,pathlib
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('source',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args()
 groups=collections.defaultdict(list)
 for row in map(json.loads,(a.source/'direct.jsonl').open()):
  ctx=row.get('sourceContext',{});packed=ctx.get('packedCenterLight')
  if not isinstance(packed,int):continue
  expected=(packed&65535,packed>>16&65535)
  for role,key in [('base','baseLayers'),('direct','layers')]:
   for layer in row.get(key,[]):
    if layer.get('vertexStride')!=32 or not layer.get('vertices')or 'atlasGap'in layer or 'materialOrAtlasGap'in layer:continue
    h=layer['vertices'];raw=(a.source/'instance-blobs'/(h+'.bin')).read_bytes();assert hashlib.sha256(raw).hexdigest()==h and len(raw)==32*layer['vertexCount']
    lights=[struct.unpack_from('<2h',raw,i+24)for i in range(0,len(raw),32)];normalized=bytearray(raw)
    for i in range(0,len(raw),32):normalized[i+24:i+28]=b'\0'*4
    identity=(role,row['sourceBlockState'],layer['material']['originalShaderName'],hashlib.sha256(normalized).hexdigest())
    groups[identity].append({'mesh':h,'nativeCenter':list(expected),'matchesCenter':all(x==expected for x in lights),'vertices':len(lights),'gameTime':row['gameTime']})
 certified={}
 for key,observations in groups.items():
  values={tuple(r['nativeCenter'])for r in observations}
  if len(values)<2 or not all(r['matchesCenter']for r in observations):continue
  proof={'role':key[0],'sourceBlockState':key[1],'shader':key[2],'identicalNonLightVertexSha256':key[3],'nativeCenterValues':sorted(values),'observations':observations}
  for r in observations:certified[r['mesh']]=proof
 result={'certifiedMeshes':certified,'observedLayerGroups':len(groups),'certifiedLayerGroups':len({v['identicalNonLightVertexSha256']for v in certified.values()}),'actualTargetDynamicLightMeasured':False}
 a.out.write_text(json.dumps(result,indent=2));print({k:v for k,v in result.items()if k!='certifiedMeshes'});print('certified mesh IDs',len(certified))
if __name__=='__main__':main()
