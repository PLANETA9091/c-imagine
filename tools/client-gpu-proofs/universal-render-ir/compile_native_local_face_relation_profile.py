#!/usr/bin/env python3
"""Local resident raw source state→original actual native face relation resource.
Pure static original native Shape ONLY_FIRST relation, not selected visibility.
Dynamic source shape/canOcclude/hide/skip callback generation admitted outside.
"""
import argparse,pathlib,json,hashlib,math
import numpy as np
from update_visible_cluster_raw import ClusterRaw
MAGIC=0x434652
sha=lambda x:hashlib.sha256(x).hexdigest()
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('global_relation',type=pathlib.Path);p.add_argument('primitives',type=pathlib.Path);p.add_argument('palette',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);p.add_argument('raw_page_dirs',nargs='+',type=pathlib.Path);a=p.parse_args();a.out.mkdir(parents=True,exist_ok=False)
 proof=json.loads((a.global_relation/'proof.json').read_text());bits=np.unpackbits(np.fromfile(a.global_relation/'native-original-face-relation.bits',dtype='u1'),bitorder='little')[:proof['actualSourceNativeJvmOnlyFirstPairs']];shape=np.fromfile(a.global_relation/'native-state-face-shape-ids.u16',dtype='<u2').reshape(-1,6);assert len(shape)==proof['sourceStates'];globalMat=[];off=0
 for j,r in enumerate(proof['axisProfiles']):assert j==r['sourceAxis'];n=r['uniqueSourceFaceShapes'];globalMat.append(bits[off:off+n*n].reshape(n,n));off+=n*n
 keys=set();packet=json.loads(a.palette.read_text())['packetBytes'];actualPages=0
 for directory in a.raw_page_dirs:
  for f in directory.glob('*.map'):
   raw=ClusterRaw(f.read_bytes(),packet);keys.update(v[0]&0x1ffff for v in raw.cells if v[0]);actualPages+=1
 keys=sorted(keys);assert keys and len(keys)<=256 and max(keys)<=len(shape);rawShapes=shape[np.array(keys)-1];local=[];inv=[]
 for axis in range(3):
  vals=sorted(set(map(int,rawShapes[:,2*axis:2*axis+2].reshape(-1))));assert len(vals)<=511;local.append(vals);inv.append({x:i for i,x in enumerate(vals)})
 prim=json.loads(a.primitives.read_text())['direction'];assert sorted(x['ordinal']for x in prim)==list(range(6));dirSlots=[None]*6
 for d in prim:
  axis='XYZ'.index(d['axis']);sign=int(d['axisDirection']=='POSITIVE');dirSlots[d['ordinal']]=axis*2+sign
 assert sorted(dirSlots)==list(range(6));words=[MAGIC,1,0,len(keys),0,0,0]+dirSlots;axisOffset=len(words);words.extend([0]*6);stateStart=len(words);words.extend(keys);faceStart=len(words)
 for r in rawShapes:
  for axis in range(3):words.append(inv[axis][int(r[2*axis])]|(inv[axis][int(r[2*axis+1])]<<9))
 for axis,vals in enumerate(local):
  flat=globalMat[axis][np.ix_(vals,vals)].reshape(-1);begin=len(words);words[axisOffset+2*axis:axisOffset+2*axis+2]=[len(vals),begin]
  for j in range(0,len(flat),24):words.append(sum(int(x)<<i for i,x in enumerate(flat[j:j+24])))
 words[2]=len(words);words[4]=stateStart;words[5]=faceStart;words[6]=axisOffset;assert all(0<=w<1<<24 for w in words)
 controls=0
 for i,a0 in enumerate(rawShapes):
  for j,b0 in enumerate(rawShapes):
   for slot in dirSlots:
    axis=slot//2;sign=slot&1;v0=(words[faceStart+3*i+axis]>>(9*sign))&511;v1=(words[faceStart+3*j+axis]>>(9*(1-sign)))&511;n,begin=words[axisOffset+2*axis:axisOffset+2*axis+2];q=v0*n+v1;got=(words[begin+q//24]>>(q%24))&1;assert got==globalMat[axis][a0[slot],b0[slot^1]];controls+=1
 payload=b''.join(x.to_bytes(3,'big')for x in words);(a.out/'local-source-face-relation.u24').write_bytes(payload);result={'scope':'Actual local raw native source page states mapped to exact original native JVM static source face coverage resource; no current visibility selected and no runtime dynamic shape admission.','actualSourceRawPages':actualPages,'sourceNativeStateKeys':keys,'localUniqueSourceFaceShapes':[len(x)for x in local],'actualSourceNativePairProfileControls':controls,'u24Words':len(words),'wireBytes':len(payload),'payloadSHA256':sha(payload),'sourceGlobalNativeRelationSHA256':proof['nativeRelationSha256']};(a.out/'proof.json').write_text(json.dumps(result,indent=2));print(json.dumps(result,indent=2))
if __name__=='__main__':main()
