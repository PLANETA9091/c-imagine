#!/usr/bin/env python3
"""Exact original native base source face shape coverage compiler for all
source states. Source static base shape resources only; actual source dynamic
shape/resource/skip/hide callback admission is separate. Independent original
native JVM ONLY_FIRST pairs verify the exact coordinate subset comparator.
"""
import argparse,pathlib,json,struct,hashlib,collections
import numpy as np
sha=lambda x:hashlib.sha256(x).hexdigest()
DIRECTIONS=('west','east','down','up','north','south')
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('source',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);p.add_argument('--native-oracle',type=pathlib.Path);a=p.parse_args();a.out.mkdir(parents=True,exist_ok=True)
 bank={r['sha256']:r['boxesRawDoubleBits']for l in (a.source/'shape-bank.jsonl').open()if(r:=json.loads(l))};rows=[r for l in(a.source/'state-shapes.jsonl').open()if(r:=json.loads(l)).get('type')=='state'];assert [r['nativeId']for r in rows]==list(range(len(rows)));gr=[sorted({r['occlusion_'+d]for r in rows for d in DIRECTIONS[2*i:2*i+2]})for i in range(3)];ids=[{h:j for j,h in enumerate(g)}for g in gr];spans=[];native_input=['3'];matrices=[];sourceMap=[]
 for axis,group in enumerate(gr):
  native_input.append(str(len(group)));coords=[set(),set()];raw=[];tangent=[k for k in range(3)if k!=axis]
  for h in group:
   native_input.append(str(len(bank[h])));rect=[]
   for b in bank[h]:
    bits=[v&((1<<64)-1)for v in b];native_input.extend(map(str,bits));x=struct.unpack('<6d',struct.pack('<6Q',*bits));assert x[axis]==0 and x[axis+3]==1;z=(x[tangent[0]],x[tangent[1]],x[tangent[0]+3],x[tangent[1]+3]);assert z[0]<z[2]and z[1]<z[3];coords[0].update((z[0],z[2]));coords[1].update((z[1],z[3]));rect.append(z)
   raw.append(rect)
  c=[sorted(v)for v in coords];idx=[{v:i for i,v in enumerate(x)}for x in c];nx,ny=len(c[0])-1,len(c[1])-1;occupancy=[]
  for rect in raw:
   mask=0
   for x0,y0,x1,y1 in rect:
    x,xhi=idx[0][x0],idx[0][x1];stripe=(1<<(xhi-x))-1
    for y in range(idx[1][y0],idx[1][y1]):mask|=stripe<<(y*nx+x)
   occupancy.append(mask)
  arr=np.empty((len(group),len(group)),dtype='u1')
  for i,left in enumerate(occupancy):
   for j,right in enumerate(occupancy):arr[i,j]=int(bool(left&~right))
  matrices.append(arr.reshape(-1));spans.append({'sourceAxis':axis,'uniqueSourceFaceShapes':len(group),'exactCoordinateGrid':[nx,ny],'pairControls':len(group)**2})
  (a.out/f'source-face-shape-ids-axis{axis}.json').write_text(json.dumps(group))
 for r in rows:
  sourceMap.extend(ids[axis][r['occlusion_'+d]]for axis in range(3)for d in DIRECTIONS[2*axis:2*axis+2])
 sourceMap=np.array(sourceMap,dtype='<u2');(a.out/'native-state-face-shape-ids.u16').write_bytes(sourceMap.tobytes());oracleInput=' '.join(native_input).encode();(a.out/'original-native-face-oracle-input.txt').write_bytes(oracleInput);expected=np.concatenate(matrices);(a.out/'coordinate-exact-face-pairs.u8').write_bytes(expected.tobytes())
 proof={'scope':'All original source base-face geometry resources grouped and exact directional shape subset matrix. Static EmptyBlockGetter source resource only, arbitrary dynamic source callback access/state shape qualification remains separate.','sourceStates':len(rows),'sourceFaceStateBindings':len(sourceMap),'sourceShapeBankSha256':sha((a.source/'shape-bank.jsonl').read_bytes()),'sourceStateShapeSha256':sha((a.source/'state-shapes.jsonl').read_bytes()),'axisProfiles':spans,'coordinatePairChecks':len(expected),'sourceNativeOracleInputSha256':sha(oracleInput)}
 if a.native_oracle:
  actual=np.fromfile(a.native_oracle,dtype='u1');assert len(actual)==len(expected)and np.all(actual<=1);mismatch=actual!=expected;proof['actualSourceNativeJvmOnlyFirstPairs']=len(actual);proof['coordinateSubsetMatchesNativeOriginal']=int((~mismatch).sum());proof['coordinateSubsetDiffersNativeOriginal']=int(mismatch.sum());proof['sourceNativeOracleSha256']=sha(actual.tobytes());# if original native epsilon semantics differ, authoritative original JVM relation, not assumed coordinate math
  # Universal static shape-pair bit table, exact original source native method.
  packed=np.packbits(actual,bitorder='little').tobytes();(a.out/'native-original-face-relation.bits').write_bytes(packed);proof['nativeRelationBytes']=len(packed);proof['nativeRelationSha256']=sha(packed)
 (a.out/'proof.json').write_text(json.dumps(proof,indent=2));print(json.dumps(proof,indent=2))
if __name__=='__main__':main()
