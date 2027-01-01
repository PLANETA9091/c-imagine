#!/usr/bin/env python3
"""Merge separately qualified source-authored renderer lanes against the
same exact base pack. Any unequal overlapping change/deletion refuses;
never silently overwrite another native render path. Output compressed
resource transport only; exact final native compiler admission stays separate."""
import argparse,pathlib,zipfile,hashlib,json,copy,io
P=pathlib.Path
def sha(x,alg='sha256'):return hashlib.new(alg,x).hexdigest()
def load(path,expected):
 payload=path.read_bytes();assert sha(payload,'sha1')==expected, 'wrong exact pack source'
 with zipfile.ZipFile(io.BytesIO(payload)) as z:
  names=z.namelist();assert len(names)==len(set(names)), 'duplicate pack resource'
  return {i.filename:(copy.copy(i),z.read(i.filename))for i in z.infolist()}
def main():
 a=argparse.ArgumentParser(description=__doc__);a.add_argument('base',type=P);a.add_argument('base_sha1');a.add_argument('out',type=P);a.add_argument('--lane',nargs=2,action='append',required=True,metavar=('PACK','SHA1'));v=a.parse_args()
 assert not v.out.exists()
 base=load(v.base,v.base_sha1);overlay={};receipts=[]
 for name,digest in v.lane:
  lane=load(P(name),digest);removed=set(base)-set(lane);assert not removed,'source lane dropped existing resource '+str(list(removed)[:5])
  changed=[]
  for key,(info,data) in lane.items():
   if key in base and base[key][1]==data:continue
   if key in overlay and overlay[key][1]!=data:raise ValueError('conflicting source lanes: '+key)
   overlay[key]=(info,data);changed.append(key)
  receipts.append({'sourcePackSHA1':digest,'changedEntries':len(changed),'changedEntryNames':changed})
 final=base|overlay;v.out.parent.mkdir(parents=True,exist_ok=True)
 packed=io.BytesIO()
 with zipfile.ZipFile(packed,'w',zipfile.ZIP_DEFLATED,compresslevel=6)as z:
  for key,(info,data) in final.items():z.writestr(info,data,compress_type=zipfile.ZIP_DEFLATED,compresslevel=6)
 payload=packed.getvalue();v.out.write_bytes(payload);h=hashlib.sha256()
 with zipfile.ZipFile(io.BytesIO(payload))as z:
  assert z.namelist()==list(final)
  for n in z.namelist():
   b=z.read(n);assert b==final[n][1],n;h.update(n.encode()+b'\0'+hashlib.sha256(b).digest())
 r={'schema':'cim.native-pack-disjoint-source-lanes-v1','baseSHA1':v.base_sha1,'packSHA1':sha(payload,'sha1'),'packSHA256':sha(payload),'allExactEntryCount':len(final),'uniqueChangedEntries':len(overlay),'canonicalEntrySHA256':h.hexdigest(),'transportBytes':v.out.stat().st_size,'laneReceipts':receipts,'actualNativeCompilerVerified':False,'nativeVisualParityVerified':False}
 (v.out.parent/'merge-receipt.json').write_text(json.dumps(r,indent=2));print(json.dumps({k:x for k,x in r.items()if k!='laneReceipts'}))
if __name__=='__main__':main()
