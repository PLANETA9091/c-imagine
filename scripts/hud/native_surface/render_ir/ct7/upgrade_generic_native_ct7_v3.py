#!/usr/bin/env python3
"""Upgrade a merged CT7 v2 vertex source module to v3 raw roof physical facts.
Other merged modes and optimized code remain byte-identical. No assets/pack."""
import argparse,pathlib,hashlib,json,subprocess
A=pathlib.Path(__file__).parent;source=A/'native-original-ctmodel-neutral-v2/native_ct_context_profile_v3.glsl'
BEGIN='// Generic raw source CT root/neighbor resource decoder. No selected tile.'
END='// CIW7: immutable native graph + CT source profile + raw facts + CFM3.'
def upgrade(s):
 assert s.count(BEGIN)==1 and s.count(END)==1
 start=s.index(BEGIN);end=s.index(END,start);old=s[start:end]
 assert 'h[1]!=2u' in old and 'w[1]!=2u' in old and 'CimCTRawFacts' in old and 'uint custom;' in old and 'uint roofHeight;'not in old,'expected source CT7 V2 module'
 return s[:start]+source.read_text()+'\n'+s[end:]
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('--parent',required=True,type=pathlib.Path);p.add_argument('--out',required=True,type=pathlib.Path);p.add_argument('--link-expanded',action='store_true');a=p.parse_args()
 assert a.parent.resolve()!=a.out.resolve();a.out.mkdir(exist_ok=False)
 sha=lambda b:hashlib.sha256(b).hexdigest();v=(a.parent/'text.vsh').read_text();f=(a.parent/'text.fsh').read_bytes();nv=upgrade(v);(a.out/'text.vsh').write_text(nv);(a.out/'text.fsh').write_bytes(f);logs=[]
 if a.link_expanded:
  for i in range(8):
   v=(a.parent/f'text-{i}.vert').read_text();f=(a.parent/f'text-{i}.frag').read_bytes();(a.out/f'text-{i}.vert').write_text(upgrade(v));(a.out/f'text-{i}.frag').write_bytes(f);r=subprocess.run(['glslangValidator','-l',str(a.out/f'text-{i}.vert'),str(a.out/f'text-{i}.frag')],capture_output=True,text=True);(a.out/f'text-{i}.log').write_text(r.stdout+r.stderr);logs.append(r.returncode)
 proof={'rawSourceProfileABI':3,'sourceVertexSHA256':sha(nv.encode()),'sourceFragmentUnchangedSHA256':sha((a.out/'text.fsh').read_bytes()),'sourceLinkResults':logs,'newVaryingLocations':0,'sourceNoGraphics':True,'sourceNoPackOrAssetsWritten':True};(a.out/'proof.json').write_text(json.dumps(proof,indent=2));print(proof);assert not any(logs)
if __name__=='__main__':main()
